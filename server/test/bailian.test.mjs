import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { once } from 'node:events'
import { mkdtempSync, readFileSync, rmdirSync, unlinkSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { createGateway } from '../app.mjs'
import { configuration } from '../configuration.mjs'
import { modelConfig, provider } from '../providers.mjs'
import { setup } from '../setup.mjs'

const random = () => randomBytes(24).toString('hex')
const env = {
  STUDY_PROVIDER: 'bailian',
  DASHSCOPE_API_KEY: random(),
  DEEPSEEK_API_KEY: random(),
  STUDY_TOKEN: random(),
}
const snapshot = 'deepseek-v4.1-flash-1214'
const target = 'DeepSeek / Bailian/' + snapshot
const task = {
  mode: 'explain',
  question: '什么是环比？',
  sources: [{ id: 'S1', text: '和上一期相比。' }],
}
const reply = { answer: '要比较相邻两期。', citations: ['S1'] }
const result = (content = JSON.stringify(reply)) =>
  Response.json({ choices: [{ finish_reason: 'stop', message: { content } }] })

test('Bailian setup only needs one key and never replaces an existing file', (t) => {
  const dir = mkdtempSync(join(tmpdir(), 'shiwen-bailian-'))
  const file = join(dir, '.env')
  assert.equal(setup('bailian', file), true)
  t.after(() => {
    unlinkSync(file)
    rmdirSync(dir)
  })
  assert.throws(() => configuration(file), /DASHSCOPE_API_KEY/)
  const generated = readFileSync(file, 'utf8')
  const edited = generated.replace('DASHSCOPE_API_KEY=', 'DASHSCOPE_API_KEY=' + random())
  writeFileSync(file, edited)
  assert.equal(setup('deepseek', file), false)
  assert.equal(readFileSync(file, 'utf8'), edited)
  const cfg = configuration(file)
  assert.deepEqual(cfg.info, { provider: 'DeepSeek', model: 'Bailian/' + snapshot })
  assert.equal(cfg.env.DEEPSEEK_API_KEY, '')
  assert.equal(cfg.env.BAILIAN_MODEL, snapshot)
  assert.equal(cfg.token.length, 64)
})

test('missing or reused credentials, wrong snapshots and arbitrary hosts fail before sending', () => {
  for (const value of [undefined, '', 'placeholder', env.STUDY_TOKEN, env.DEEPSEEK_API_KEY]) {
    assert.throws(() => provider({ ...env, DASHSCOPE_API_KEY: value }), /API_KEY|API Key/)
  }
  for (const id of ['llm-abc.example.org', 'https://bad.invalid', 'llm-key@bad', 'llm-']) {
    assert.throws(() => modelConfig({ ...env, BAILIAN_WORKSPACE_ID: id }), /WORKSPACE_ID/)
  }
  assert.throws(() => modelConfig({ ...env, BAILIAN_MODEL: 'deepseek-flash' }), /BAILIAN_MODEL/)
  assert.throws(() =>
    modelConfig({ ...env, STUDY_PROVIDER: 'deepseek', DEEPSEEK_MODEL: 'Bailian/' + snapshot }),
  )
  assert.throws(() =>
    modelConfig({ ...env, STUDY_PROVIDER: 'ollama', OLLAMA_MODEL: env.DASHSCOPE_API_KEY }),
  )
})

test('Beijing shared and workspace requests use only the Bailian key and exact model ID', async () => {
  for (const [workspace, host] of [
    ['', 'dashscope.aliyuncs.com'],
    ['llm-abc123', 'llm-abc123.cn-beijing.maas.aliyuncs.com'],
  ]) {
    const ask = provider({ ...env, BAILIAN_WORKSPACE_ID: workspace }, async (url, opts) => {
      assert.equal(url, 'https://' + host + '/compatible-mode/v1/chat/completions')
      assert.equal(opts.method, 'POST')
      assert.equal(opts.redirect, 'error')
      assert.equal(opts.headers.authorization, 'Bearer ' + env.DASHSCOPE_API_KEY)
      const body = JSON.parse(opts.body)
      assert.equal(body.model, snapshot)
      assert.equal(body.stream, false)
      assert.equal(body.enable_thinking, false)
      assert.equal(body.thinking, undefined)
      assert.deepEqual(body.response_format, { type: 'json_object' })
      assert.match(body.messages[0].content, /json/i)
      assert.deepEqual(JSON.parse(body.messages[1].content), {
        question: task.question,
        sources: task.sources,
      })
      for (const s of [env.STUDY_TOKEN, env.DEEPSEEK_API_KEY, env.DASHSCOPE_API_KEY])
        assert.ok(!opts.body.includes(s))
      return result()
    })
    assert.deepEqual(await ask(task), { ...reply, provider: target, next: '', reference: '' })
  }
})

test('Bailian errors never retry with another account or expose upstream text', async () => {
  for (const [status, code] of [
    [400, 'provider_config'],
    [401, 'provider_auth'],
    [403, 'provider_access'],
    [404, 'provider_config'],
    [429, 'provider_busy'],
    [500, 'provider_unavailable'],
  ]) {
    let calls = 0
    const ask = provider(env, async () => {
      calls++
      return new Response(env.DASHSCOPE_API_KEY, { status })
    })
    await assert.rejects(ask(task), (e) => e.code === code && !e.message.includes(env.DASHSCOPE_API_KEY))
    assert.equal(calls, 1)
  }
})

test('the decoded answer cannot expose a key, even in JSON escape form', async () => {
  for (const secret of [env.DASHSCOPE_API_KEY, env.DEEPSEEK_API_KEY, env.STUDY_TOKEN]) {
    const encoded = JSON.stringify({ ...reply, answer: secret }).replace(
      secret,
      '\\u' + secret.charCodeAt(0).toString(16).padStart(4, '0') + secret.slice(1),
    )
    await assert.rejects(provider(env, async () => result(encoded))(task), { code: 'model_format' })
  }
})

test('a missing target or a direct DeepSeek approval cannot spend the Bailian quota', async (t) => {
  let calls = 0
  const gateway = createGateway({
    token: env.STUDY_TOKEN,
    metadata: modelConfig(env),
    limit: 1,
    ask: provider(env, async () => {
      calls++
      return result()
    }),
  }).listen(0, '127.0.0.1')
  await once(gateway, 'listening')
  t.after(() => new Promise((resolve) => gateway.close(resolve)))
  const send = (selection) =>
    fetch('http://127.0.0.1:' + gateway.address().port + '/v1/help', {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: 'Bearer ' + env.STUDY_TOKEN },
      body: JSON.stringify({ ...task, target: selection }),
    })
  for (const selection of [undefined, 'DeepSeek / ' + snapshot]) {
    const stale = await send(selection)
    assert.equal(stale.status, 409)
    assert.deepEqual(await stale.json(), { error: 'model_changed' })
  }
  assert.equal(calls, 0)
  assert.equal((await (await send(target)).json()).provider, target)
  assert.equal(calls, 1)
})
