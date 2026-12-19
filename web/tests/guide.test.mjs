import test from 'node:test'
import assert from 'node:assert/strict'
import {
  classify,
  suggested,
  askDirection,
  methods,
  terms,
  candidates,
  storeGuide,
  currentGuide,
  startGuide,
} from '../src/guide.ts'
import { initial, sentences, stateSchema, fresh } from '../src/model.ts'
import { probe } from '../src/probe.ts'
import { units } from '../src/hand.ts'
import freshSet from './guide-dec19.json' with { type: 'json' }
import prior from './guide-cases.json' with { type: 'json' }
import challenge from './guide-challenge.json' with { type: 'json' }
import replay from './guide-replay.json' with { type: 'json' }
import plain from './guide-unseen.json' with { type: 'json' }
test('bounded classroom arithmetic uses exact fractions, does not call eval and never grants proof', () => {
  assert.match(probe('(x+1)²=x^2+1').detail, /左边为 4，右边为 2/)
  assert.equal(probe('(x²-9)/(x-3)=x+3').title, '先限定取值范围')
  assert.match(probe('0.2+0.1=0.3').detail, /3\/10/)
  assert.equal(probe('(x+1)²=x²+2x+1').title, '本次试算未见差异')
  assert.equal(probe('−2^2=-4').title, '这一步数值相等')
  assert.equal(probe('0^0=1').title, '先限定取值范围')
  for (const q of [
    '',
    '1=1=1',
    '3foo=3',
    '1 2=12',
    '2^23=1',
    'sin(x)=x',
    '3+(=3',
    '12=12!',
    '1;process.exit(1)=2',
  ])
    assert.equal(probe(q).title, '暂不能检验')
})
test('same public corpus and replayable offline method suggestion metrics', () => {
  assert.equal(methods.flatMap((m) => m.examples).length, 216)
  assert.ok(methods.every((m) => units.has(m.unit)))
  assert.equal(new Set(methods.map((m) => m.unit)).size, 12)
  for (const rows of [prior, challenge.hard, replay, plain]) {
    const ranks = rows.map((r) => classify(r.q))
    const top1 = rows.filter((r, i) => ranks[i][0]?.m.unit === r.expected).length
    const blank = ranks.filter((r) => !r.length).length
    console.log({
      size: rows.length,
      top1,
      top3: rows.filter((r, i) => ranks[i].some((v) => v.m.unit === r.expected)).length,
      blank,
      other: rows.length - top1 - blank,
    })
    if (rows === plain) assert.deepEqual([rows.length, top1, blank], [60, 54, 3])
  }
  assert.deepEqual(suggested('这周考什么？', '', '月度环比计算'), [])
  assert.equal(classify('能用期末考试成绩直接推断补课导致进步吗？')[0].m.unit, 'rsoc5')
  assert.equal(classify('x+2y=8，2x+4y=14 这组怎么做')[0].m.unit, 'rlin4')
  assert.deepEqual(classify('waiting for you'), [])
  assert.ok(challenge.outOfScope.every((q) => classify(q).length === 0))
})
test('ambiguous method retrieval switches to general guidance and keeps choices', () => {
  const scores = freshSet.map((r) => classify(r.q))
  const auto = scores.filter((rows) => rows.length && !askDirection(rows))
  const hit = freshSet.filter((r, i) => r.expected === scores[i][0]?.m.unit)
  const direct = freshSet.filter(
    (r, i) => !askDirection(scores[i]) && scores[i][0]?.m.unit === r.expected,
  )
  assert.deepEqual([scores.length, hit.length, auto.length, direct.length], [72, 44, 40, 36])
  assert.equal(askDirection(classify('我想换一个变量')), true)
  assert.equal(askDirection(classify('同比和环比有什么不同')), false)
})

test('withdrawn, revised or omitted evidence cannot be silently re-selected', () => {
  let e = initial('房间导致出勤率提高吗？', { text: '原房间为单层。出勤率提高后增加晚班车。' })
  const src = sentences(e.text)
  assert.ok(terms('如何解释').size === 0)
  assert.equal(candidates(src, e.prompt)[0].i, 1)
  assert.equal(candidates(src, '为什么').length, 0)
  const s = { ...startGuide(e), segment: 1, checked: true }
  e = storeGuide(e, s)
  assert.equal(currentGuide(e, s), true)
  assert.equal(storeGuide(e, { ...s, next: '待补原始数据' }).guidance.length, 1)
  for (const item of [{ version: 2 }, { sourceRevision: 8 }, { verify: true }, { archived: true }])
    assert.throws(() => storeGuide({ ...e, ...item }, s))
  assert.equal(stateSchema.parse({ ...fresh(), entries: [e] }).entries[0].guidance[0].segment, 1)
})
