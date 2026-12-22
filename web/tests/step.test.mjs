import test from 'node:test'
import assert from 'node:assert/strict'
import { startGuide, storeGuide } from '../src/guide.ts'
import { matching } from '../src/hand.ts'
import { searchLessons } from '../src/catalog.ts'
import { day, addDays, initial, recordSchema, sentences } from '../src/model.ts'
import {
  labels,
  localProvider,
  localPractice,
  makePractice,
  stepAction,
  nextStep,
  numeric,
  outcome,
  numbers,
  usable,
} from '../src/step-check.ts'
import { ask } from '../src/service.ts'
import {
  scratchKey,
  retiredScratch,
  scratch,
  blankScratch,
  hasScratch,
} from '../src/step-scratch.ts'

test('same source with a different attempt gets a different first prompt and no shared mutation', () => {
  const text = '定积分可能为零。几何面积为正。'
  const input = initial('曲线下的面积怎么求？', { text })
  const ask = (tried) =>
    localPractice(input, { ...startGuide(input), tried }, sentences(text)).guidance[1]
  const add = ask('我把面积直接相加')
  assert.match(add, /相加/)
  assert.match(ask('我先取绝对值再积分'), /积分前还是积分后/)
  assert.match(ask('先算 |x| 再积分'), /积分前还是积分后/)
  assert.match(ask('这是奇函数，所以抵消'), /翻到上面/)
  assert.doesNotMatch(ask('刚画出图'), /相加|翻到上面|绝对值/)
  assert.equal(add, ask('我把面积直接相加'))
})

test('guided loops separate index from overwrite, ignore unsupported forms, and recompute values', () => {
  const ask = (text, tried) => {
    const e = initial('这段程序先做了什么？', { text })
    return localPractice(e, { ...startGuide(e), tried }, sentences(text))
  }
  for (const text of [
    '原程序为 for (int j = 0; j < 5; ++j) { n += books[j]; }。',
    'for i in range(1,7):\n    owed += invoice[i]',
  ]) {
    assert.match(ask(text, '我写的第一轮下标是最后一项').guidance[1], /下标/)
    assert.match(ask(text, '它会覆盖前一项').guidance[1], /更新前/)
  }
  for (const text of [
    'for(i=0;i<3;i++) {x += a[k];}',
    'for i in range(2,2): n += u[i]',
    'for i in range(5): n += u[i]*2',
    'for(i=0;i<3;i++) {x = a[i];}',
  ])
    assert.equal(ask(text, '应该覆盖'), undefined)
  for (let a = 1; a <= 4; a++)
    for (let b = 2; b <= 36; b++) {
      const x = { kind: 'loop', a, b }
      let n = b
      for (let i = a; i < a + 2; i++) n += [9, 4, 7, 3, 8, 5][i]
      assert.deepEqual(numbers(x), [a + 1, n])
      assert.deepEqual(labels(x), ['第二轮读取的下标', '第二轮结束时的累计值'])
    }
})
test('the public, unconfigured client offers a matching local exercise without a gateway', () => {
  for (const [q, text, kind] of [
    ['定积分与面积相同吗？', '定积分按符号累计。面积要分开计算。', 'motion'],
    ['位移可以是负数吗？', '规定向东为正，人的运动方向可能改变。', 'motion'],
    ['路程能否抵消？', '速度积分给出位移，往返时注意方向。', 'area'],
    ['人数越多是否参与率越高？', '参与人数和参与率不能混用。', 'share'],
  ]) {
    const start = initial(q, { text })
    const s = { ...startGuide(start), step: 1, tried: '只看总数', pick: 'topic' }
    const input = storeGuide(start, s)
    const lines = sentences(text)
    const local = recordSchema.parse(makePractice(input, s, lines))
    const c = local.chat[0]
    assert.equal(c.provider, localProvider)
    assert.equal(c.probe.calculation.kind, kind)
    assert.equal(c.probe.guide, s.id)
    assert.ok(!JSON.stringify(c).includes(s.tried))
    for (const bad of [
      local,
      { ...input, local: true },
      { ...input, sourceRevision: 3 },
      { ...input, archived: true },
    ]) {
      assert.throws(() => makePractice(bad, s, lines))
    }
    const due = act(local, { type: 'later' })
    assert.ok(nextStep([due], addDays(day(when), 1)))
  }
})

test('do not send an integral search to the matrix lesson or a calculus overview', () => {
  for (const q of ['曲面积分', '微积分基本公式', '定积分与面积', '不定积分']) {
    assert.equal(searchLessons(q).length, 0, q)
  }
  assert.equal(searchLessons('行列式的面积')[0].t.id, 'lin3')
  assert.equal(searchLessons('线代期末').length, 7)
  assert.equal(matching('定积分')[0].chapters[0].id, 'rcal7')
  assert.equal(matching('微积分基本公式')[0].chapters[0].id, 'rcal7')
  assert.equal(matching('不定积分')[0].chapters[0].id, 'rcal6')
  assert.equal(matching('曲面积分').length, 0)
})

const when = Date.now()
const base = initial('为何为 0？')
const prompt = {
  at: when,
  version: base.version,
  question: base.prompt,
  answer: '符号要不要变？',
  source: 'S1 定积分按方向累加。',
  provider: '本地测试',
  probe: {
    revision: 1,
    prompt: '先右 3 米再左 7 米。',
    reference: '向右为正。',
    calculation: { kind: 'motion', a: 3, b: 7 },
  },
}
const entry = recordSchema.parse({ ...base, chat: [prompt] })
const answer = { type: 'answer', text: '右正左负。', usedHelp: false, values: ['−４', '11'] }
const act = (e, a, t = when) => recordSchema.parse(stepAction(e, e.chat[0], a, t))

test('day of first reveal survives interruptions, help is explicit and no mark is written', () => {
  const plan = act(entry, { type: 'later' })
  const due = addDays(day(when), 1)
  assert.equal(nextStep([plan], day(when)), undefined)
  assert.equal(nextStep([plan], due).c.probe.opened, undefined)
  assert.equal(nextStep([act(plan, { type: 'cancel' })], due), undefined)
  assert.throws(() => act(plan, answer))
  const seen = act(plan, { type: 'open' })
  assert.ok(nextStep([seen], day(when)))
  assert.throws(() => act(seen, { type: 'later' }))
  for (const change of [
    { text: ' ' },
    { values: [] },
    { values: ['4', '10m'] },
    { usedHelp: undefined },
  ]) {
    assert.throws(() => act(seen, { ...answer, ...change }))
  }
  const tomorrow = when + 86400000
  const again = act(seen, { type: 'open' }, tomorrow)
  assert.equal(again.chat[0].probe.opened, when)
  const done = act(again, answer, tomorrow)
  const saved = done.chat[0].probe
  assert.equal(saved.submitted, tomorrow)
  assert.equal(saved.usedHelp, false)
  assert.deepEqual(outcome(saved.calculation, saved.values), [
    '位移（米） · 数值相符',
    '路程（米） · 再核对',
  ])
  assert.equal(nextStep([done], due), undefined)
  assert.throws(() => act(done, answer))
  assert.deepEqual({ ...done, chat: entry.chat }, entry)
})

test('unsubmitted scratch is local, revocable, versioned, bounded and distinct from a grade', () => {
  const shown = act(entry, { type: 'open' })
  const key = scratchKey(shown, shown.chat[0])
  assert.ok(key.startsWith('step/'))
  assert.equal(scratchKey(entry, entry.chat[0]), '')
  assert.ok(hasScratch(scratch.parse({ ...blankScratch(), help: false })))
  assert.equal(hasScratch(blankScratch()), false)
  assert.throws(() => scratch.parse({ ...blankScratch(), text: 'a'.repeat(1201) }))
  assert.equal(retiredScratch([shown], [shown]).size, 0)
  for (const change of [
    [],
    [act(shown, answer)],
    [{ ...shown, local: true }],
    [{ ...shown, archived: true }],
    [{ ...shown, sourceRevision: 27 }],
    [{ ...shown, chat: [{ ...shown.chat[0], pending: true }] }],
    [{ ...shown, id: crypto.randomUUID() }],
  ])
    assert.deepEqual([...retiredScratch([shown], change)], [key])
})

test('a pending, private, disputed, stale or changed reply cannot be presented as practice', () => {
  for (const patch of [
    { local: true },
    { verify: true },
    { archived: true },
    { attempts: [{ dispute: true }] },
    { version: 2 },
    { sourceRevision: 3 },
  ]) {
    assert.equal(usable({ ...entry, ...patch }, prompt), false)
  }
  assert.equal(usable(entry, { ...prompt, pending: true }), false)
  assert.throws(() => stepAction(entry, { ...prompt, answer: '改过的内容' }, { type: 'open' }))
  assert.throws(() => act({ ...entry, chat: [prompt, prompt] }, { type: 'open' }))
  const theory = {
    ...entry,
    chat: [{ ...prompt, probe: { ...prompt.probe, calculation: undefined } }],
  }
  const submitted = act(act(theory, { type: 'open' }), { ...answer, usedHelp: true })
  assert.equal(submitted.chat[0].probe.usedHelp, true)
  assert.equal(submitted.chat[0].probe.values, undefined)
})

test('numeric input cannot silently discard a sign, round wrong results or accept units', () => {
  assert.deepEqual(numbers({ kind: 'share', a: 64, b: 124 }), [60, -2])
  assert.deepEqual(numbers({ kind: 'motion', a: 3, b: 7 }), [-4, 10])
  assert.deepEqual(numbers({ kind: 'area', a: 7, b: 3 }), [4, 10])
  assert.equal(numeric('＋６０'), 60)
  assert.equal(numeric('−２.０'), -2)
  for (const v of ['10m', '1e3', '00.0.0', '-2%', '1/2', '2+3', '1234567', ''])
    assert.equal(numeric(v), null)
})

test('the network request includes an attempt only for diagnosis and accepts only valid checked references', async (t) => {
  const payloads = []
  const response = {
    answer: '要核对方向吗？',
    citations: ['S1'],
    provider: 'Ollama / test',
    next: '变向呢？',
    reference: '取负号。',
  }
  t.mock.method(globalThis, 'fetch', async (_, opts) => {
    payloads.push(JSON.parse(opts.body))
    return Response.json(response)
  })
  const submit = (mode, attempt) =>
    ask(
      { url: 'http://127.0.0.1:8787', token: 'a'.repeat(32) },
      mode,
      '问题',
      [{ id: 'S1', text: '证据' }],
      new AbortController().signal,
      attempt,
    )
  await assert.rejects(submit('diagnose', ' '))
  assert.equal(payloads.length, 0)
  await submit('diagnose', '我叠加了')
  assert.equal(payloads[0].attempt, '我叠加了')
  await submit('explain', '不得传这句')
  assert.ok(!('attempt' in payloads[1]))
  response.citations = ['S2']
  await assert.rejects(submit('diagnose', '我叠加了'))
  response.citations = ['S1']
  response.next = '取负号。'
  await assert.rejects(submit('diagnose', '我叠加了'))
})
