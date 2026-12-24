import { cases } from '../learning/cases.mjs'
import { computedQuestion, concept } from '../learning/step.mjs'
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { once } from 'node:events'
import { randomBytes } from 'node:crypto'
import { mkdtempSync, mkdirSync, writeFileSync, readFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { configuration } from '../configuration.mjs'
import { setup } from '../setup.mjs'
import { pairing, staticWeb } from '../local-web.mjs'
import { createGateway } from '../app.mjs'
import { provider, parseResult, modelConfig } from '../providers.mjs'

const random = () => randomBytes(32).toString('hex')
const env = { STUDY_PROVIDER: 'deepseek', STUDY_TOKEN: random(), DEEPSEEK_API_KEY: random() }
const task = {
  question: '积分为什么是零？',
  attempt: '我将两个三角形的面积相加。',
  mode: 'diagnose',
  sources: [{ id: 'S2', text: '横轴下方的部分取负号。' }],
}
const result = {
  answer: '两个三角形都在横轴上方吗？',
  citations: ['S2'],
  next: '向东两米再向西一米，位移和路程相同吗？',
  reference: '路程为三米，位移向东一米。',
}
const ok = () =>
  Response.json({
    choices: [
      {
        finish_reason: 'stop',
        message: {
          content: JSON.stringify(result),
          reasoning_content: 'NOT FOR THE CLIENT',
        },
      },
    ],
  })

test('initialization keeps the user file intact and requires two different secrets', () => {
  const file = join(mkdtempSync(join(tmpdir(), 'shiwen-config-')), '.env')
  assert.equal(setup('deepseek', file), true)
  assert.throws(() => configuration(file), /DEEPSEEK_API_KEY/)
  const config = readFileSync(file, 'utf8').replace(
    'DEEPSEEK_API_KEY=',
    'DEEPSEEK_API_KEY=' + random(),
  )
  writeFileSync(file, config)
  assert.equal(setup('ollama', file), false)
  assert.equal(readFileSync(file, 'utf8'), config)
  const { info, limit, token } = configuration(file)
  assert.deepEqual(info, { provider: 'DeepSeek', model: 'deepseek-flash' })
  assert.equal(token.length, 64)
  assert.equal(limit, 20)
  assert.throws(() => modelConfig({ ...env, STUDY_TOKEN: env.DEEPSEEK_API_KEY }))
  assert.throws(() =>
    modelConfig({
      ...env,
      DEEPSEEK_MODEL: env.DEEPSEEK_API_KEY.slice(0, 50),
      DEEPSEEK_API_KEY: env.DEEPSEEK_API_KEY.slice(0, 50),
    }),
  )
})

test('Ollama step requests constrain the reply to selected identifiers and still check the response', async () => {
  const model = provider(
    { STUDY_PROVIDER: 'ollama', OLLAMA_MODEL: 'local-test' },
    async (url, opts) => {
      const body = JSON.parse(opts.body)
      assert.equal(url, 'http://127.0.0.1:11434/api/chat')
      assert.equal(opts.headers.authorization, undefined)
      assert.deepEqual(body.format.required, ['answer', 'citations', 'next', 'reference'])
      assert.deepEqual(body.format.properties.citations.items.enum, ['S2'])
      assert.equal(body.options.temperature, 0)
      return Response.json({
        message: { content: JSON.stringify({ ...result, citations: ['S1'] }) },
        done: true,
      })
    },
  )
  await assert.rejects(model(task), { code: 'unverified_sources' })
})

test('no evidence requires a request for information, not an answer or an endorsement', () => {
  const reply = (answer) =>
    parseResult(JSON.stringify({ answer, citations: [], next: '', reference: '' }), task, 'local')
  assert.throws(() => reply('完全正确。'))
  assert.throws(() => reply('数据不足，但应为 80。'))
  assert.throws(() => reply('你觉得呢？'))
  assert.equal(reply('需要补充全班成绩。').citations.length, 0)
})

test('offline adapter exercises exactly one DeepSeek step, hides provider-only fields', async () => {
  let calls = 0
  const model = provider(env, async (url, opts) => {
    calls++
    assert.equal(url, 'https://api.deepseek.com/chat/completions')
    assert.equal(opts.redirect, 'error')
    assert.equal(opts.headers.authorization, 'Bearer ' + env.DEEPSEEK_API_KEY)
    const body = JSON.parse(opts.body)
    assert.equal(body.response_format.type, 'json_object')
    assert.equal(body.thinking.type, 'disabled')
    assert.equal(body.stream, false)
    assert.ok(body.messages[0].content.includes('attempt'))
    const { question, attempt, sources } = task
    assert.deepEqual(JSON.parse(body.messages[1].content), { question, attempt, sources })
    return ok()
  })
  assert.deepEqual(await model(task), { provider: 'DeepSeek / deepseek-flash', ...result })
  assert.equal(calls, 1)
})

test('provider authentication, balance and throttling errors do not leak responses or retry', async () => {
  for (const [status, code] of [
    [401, 'provider_auth'],
    [402, 'provider_balance'],
    [403, 'provider_access'],
    [400, 'provider_config'],
    [422, 'provider_config'],
    [429, 'provider_busy'],
    [503, 'provider_unavailable'],
  ]) {
    let calls = 0
    const model = provider(env, async () => {
      calls++
      return new Response(env.DEEPSEEK_API_KEY, { status })
    })
    await assert.rejects(model(task), { code, message: code })
    assert.equal(calls, 1)
  }
  for (const [content, finish_reason, code] of [
    ['   ', 'stop', 'model_empty'],
    ['{', 'length', 'model_length'],
    [env.DEEPSEEK_API_KEY, 'stop', 'model_format'],
    ['{}', 'content_filter', 'model_unavailable'],
  ]) {
    const model = provider(env, async () =>
      Response.json({ choices: [{ message: { content }, finish_reason }] }),
    )
    await assert.rejects(model(task), { code })
  }
})

test('no fabricated citation, missing challenge, identical exercise or pasted reference', () => {
  for (const patch of [
    { citations: [] },
    { citations: ['S4'] },
    { next: '' },
    { reference: ' ' },
    { next: task.question },
    { next: '假设一个餐厅，顾客越多，服务越快。' },
    { answer: result.reference },
    { next: '答案：七' },
    { reference: 'S5 写明了它。' },
  ])
    assert.throws(() => parseResult(JSON.stringify({ ...result, ...patch }), task, 'fake'))
  const imperative = { ...result, next: '一人沿直线走三个来回，比较总路程与位移。' }
  assert.equal(parseResult(JSON.stringify(imperative), task, 'fake').next, imperative.next)
  const insufficient = { answer: '请补充积分区间及图形。', citations: [], next: '', reference: '' }
  assert.equal(parseResult(JSON.stringify(insufficient), task, 'fake').next, '')
})

test('do not affirm a learner premise or repeat known conditions as the exercise', () => {
  const run = (id, answer, patch = {}) => {
    const { criterion, ...task } = cases.find((x) => x.id === id)
    return parseResult(
      JSON.stringify({ ...result, citations: ['S1'], answer, ...patch }),
      task,
      'test',
    )
  }
  assert.throws(() => run('lab', '你提到体积没变，这是正确的。现在请看质量。'), {
    code: 'unverified_sources',
  })
  assert.throws(
    () => run('lab', '请检查质量和体积的关系？', { next: '请检查质量和体积的关系？' }),
    { code: 'incomplete_check' },
  )
  assert.throws(() => run('run', '你跑的返程是同一条路吗？'), { code: 'hint_inconsistent' })
  assert.throws(() => run('rate', '你在哪两个月比较了参与率？'), { code: 'hint_inconsistent' })
  assert.equal(run('run', '转身后，回程的符号怎么记？').calculation.kind, 'area')
  assert.equal(run('rate', '参加比例的分母是什么？').calculation.kind, 'share')
  assert.equal(
    run('lab', '哪一句能说明体积没有变？', {
      next: '一块海绵吸水，外形几乎没变，能确定质量不变吗？',
      reference: '需称重，形状不能确定质量。',
    }).citations.length,
    1,
  )
})

test('only a supported source plus a relevant learner attempt enables a programmed question', () => {
  const fixed = {
    ...task,
    sources: [{ id: 'S2', text: '定积分可能正负抵消，两块三角形的几何面积均非负。' }],
  }
  const calc = concept(fixed)
  assert.equal(calc, 'integral')
  assert.equal(concept({ ...fixed, mode: 'hint' }), null)
  assert.equal(concept({ ...fixed, question: '大家的投票率是多少？', attempt: '不知道' }), null)
  assert.equal(concept({ ...fixed, sources: [{ id: 'S1', text: '为什么走直线？' }] }), null)
  assert.equal(
    concept({
      ...fixed,
      sources: [{ id: 'S2', text: '沿直线的速度积分决定了位移。' }],
      question: '路程是不是一样的？',
    }),
    'travel',
  )
  assert.equal(
    concept({
      ...fixed,
      sources: [{ id: 'S2', text: '到课人数增加，到课率下降。' }],
      question: '分母变了吗？',
    }),
    'share',
  )
  const patched = parseResult(
    JSON.stringify({ ...result, next: '面积可以为负。', reference: '此题目须被丢弃' }),
    fixed,
    'fake',
  )
  assert.equal(patched.calculation.kind, 'motion')
  assert.ok(!patched.next.includes('面积'))
  assert.ok(!patched.reference.includes('须被丢弃'))
  for (const answer of [
    '几何面积为负数',
    '所以总面积应该是0。',
    '所以总面积应该是零。',
    '这辆车往返没有变向',
    '位移就是起点到终点的直线距离',
    '请查Ｓ９',
    '见 s3 和 S2',
  ]) {
    assert.throws(() => parseResult(JSON.stringify({ ...result, answer }), fixed, 'fake'))
  }
})

test('all 256 generator paths have a consistent signed key and two distinct measures', () => {
  let count = 0
  for (const topic of ['travel', 'integral']) {
    for (let first = 2; first <= 9; first++) {
      for (let second = 1; second <= 9; second++) {
        let draws = [first, second]
        const { calculation: x, reference, next } = computedQuestion(topic, () => draws.shift())
        assert.equal(x.kind, topic === 'travel' ? 'area' : 'motion')
        assert.notEqual(x.a, x.b)
        assert.ok(x.b > 0)
        assert.deepEqual(next.match(/\d+/g).map(Number), [x.a, x.b])
        assert.ok(reference.includes('= ' + (x.a - x.b)) && reference.includes('= ' + (x.a + x.b)))
        count++
      }
    }
  }
  for (let people = 3; people <= 9; people++)
    for (const sign of [0, 1])
      for (let gap = 2; gap <= 9; gap++) {
        const draws = [people, sign, gap]
        const { calculation: x, reference } = computedQuestion('share', () => draws.shift())
        assert.equal(x.kind, 'share')
        assert.ok(x.a > 0 && x.a < 100 && x.b > x.a && x.b < 200)
        assert.equal(x.b / 2 - x.a, sign ? -gap : gap)
        assert.ok(
          reference.includes('= ' + (x.b - x.a) + ' 人') &&
            reference.includes(x.b / 2 - x.a + ' 个百分点'),
        )
        count++
      }
  assert.equal(count, 256)
  assert.throws(() => computedQuestion('other'))
})

test('pairing codes expire, can be used once, and lock after five failed entries', () => {
  let time = 1
  const pair = pairing(() => time)
  const old = pair.issue()
  time += 300000
  assert.equal(pair.redeem(old), null)
  const code = pair.issue()
  const wrong = code === '00000000' ? '11111111' : '00000000'
  for (let i = 0; i < 5; i++) assert.equal(pair.redeem(wrong), null)
  assert.equal(pair.redeem(code), null)
  const next = pair.issue()
  assert.equal(pair.accepts('Bearer ' + pair.redeem(next)), true)
  assert.equal(pair.redeem(next), null)
})

test('only the built site is served, pairing and status spend no model requests, each valid attempt counts once', async (t) => {
  const folder = mkdtempSync(join(tmpdir(), 'shiwen-preview-'))
  mkdirSync(join(folder, 'pack'))
  for (const file of [
    'index.html',
    'test.log',
    '.env',
    'pack/.env',
    'pack/test.js.map',
    'pack/test.js',
  ])
    writeFileSync(join(folder, file), 'synthetic')
  const link = pairing()
  let calls = 0
  const model = provider(env, async () => {
    calls++
    return ok()
  })
  const local = { web: staticWeb(folder), pairing: link }
  const { createServer } = await import('node:net')
  const probe = createServer().listen(0, '127.0.0.1')
  await once(probe, 'listening')
  const port = probe.address().port
  await new Promise((resolve) => probe.close(resolve))
  const origin = 'http://127.0.0.1:' + port
  const gateway = createGateway({
    token: env.STUDY_TOKEN,
    webOrigin: origin,
    ask: model,
    metadata: modelConfig(env),
    local,
    limit: 1,
  }).listen(port, '127.0.0.1')
  await once(gateway, 'listening')
  t.after(() => new Promise((resolve) => gateway.close(resolve)))
  const post = (path, body, token = '', headers = {}) =>
    fetch(origin + '/v1/' + path, {
      method: 'POST',
      headers: {
        origin,
        'content-type': 'application/json',
        authorization: 'Bearer ' + token,
        ...headers,
      },
      body: JSON.stringify(body),
    })
  assert.equal(await (await fetch(origin)).text(), 'synthetic')
  for (const p of [
    '/.env',
    '/test.log',
    '/pack/.env',
    '/pack/test.js.map',
    '/server/.env',
    '/%2eenv',
  ])
    assert.equal((await fetch(origin + p)).status, 404)
  assert.equal((await fetch(origin + '/pack/test.js')).status, 200)
  const code = link.issue()
  assert.equal((await post('pair', { code }, '', { origin: 'http://localhost:4444' })).status, 403)
  assert.equal((await post('status', {})).status, 401)
  const first = await (await post('pair', { code })).json()
  const token = first.token
  assert.equal(typeof token, 'string')
  assert.notEqual(token, env.STUDY_TOKEN)
  assert.equal(first.provider, 'DeepSeek')
  assert.equal((await post('pair', { code })).status, 401)
  const status = await (await post('status', {}, token)).json()
  assert.equal(status.remaining, 1)
  assert.ok(status.capabilities.includes('diagnose'))
  assert.ok(!JSON.stringify(status).includes(token))
  for (const patch of [
    { attempt: '' },
    { attempt: 'a'.repeat(901) },
    { mode: 'explain' },
    { history: [] },
    { sources: [] },
  ])
    assert.equal((await post('help', { ...task, ...patch }, token)).status, 400)
  assert.equal((await post('help', { ...task, target: 'Ollama / other' }, token)).status, 409)
  assert.equal(calls, 0)
  const answer = await (
    await post('help', { ...task, target: 'DeepSeek / deepseek-flash' }, token)
  ).json()
  assert.equal(answer.answer, result.answer)
  assert.equal((await post('help', task, env.STUDY_TOKEN)).status, 429)
  assert.equal(calls, 1)
  assert.equal((await (await post('status', {}, token)).json()).remaining, 0)
})
