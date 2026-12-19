import test from 'node:test'
import assert from 'node:assert/strict'
import { initial, fresh } from '../src/model.ts'
import {
  blankGrowth,
  createTrail,
  inspect,
  plan,
  patterns,
  putWork,
  removeGrowth,
  putTrail,
  credited,
  joinGrowth,
  toFile,
  portfolio,
  importWorks,
  previewFor,
  sources,
  suggestGoal,
} from '../src/trail.ts'
import { emptyHand, paperFor, subjects, units } from '../src/hand.ts'
const rule = {
  topic: 'portrait',
  goal: '拍人像',
  term: '2026 秋季',
  base: '初学',
  tools: '手机',
  start: '2026-09-01',
  deadline: '2026-09-07',
  daily: 40,
}
const work = () => ({
  id: crypto.randomUUID(),
  title: '侧光对照',
  role: '用同一位置比较三段角度',
  help: '独立完成',
  skill: '构图',
  term: '2026 秋季',
  by: '敏感署名',
  review: '保留复核用细节',
  imported: false,
  revoked: false,
  retained: true,
  ref: null,
  at: 10,
  updated: 20,
})
test('all suggested stages can reach a chapter or a concrete authored task', () => {
  assert.equal(patterns.length, 16)
  for (const shape of patterns)
    for (const s of shape.stages) {
      assert.ok(s.label && s.task && s.check && s.minutes > 0)
      if (s.unit) assert.ok(units.has(s.unit))
    }
  assert.equal(suggestGoal('大一，只有手机，每天四十分钟，一个月学人像摄影').id, 'portrait')
  assert.equal(suggestGoal('我要独立完成一次访谈研究').id, 'interview')
  const custom = createTrail({
    ...rule,
    topic: 'mine',
    custom: '复现实验 | 用不同温度重做测量 | 提供原始数值 | 15',
  })
  assert.equal(custom.steps[0].minutes, 15)
  assert.throws(() => createTrail({ ...rule, topic: 'mine', custom: '需要补步骤' }))
})
test('old evidence survives replan until revoked, short term does not declare victory', () => {
  const w = work()
  const t = createTrail(rule)
  t.steps[0].proof = w.id
  t.steps[0].personal = '三次记录'
  const g = putTrail(putWork(blankGrowth(), w), t)
  assert.deepEqual(credited(t, g, []), [0])
  const p = plan(t, [0], '2026-09-11', '2026-09-11', 30)
  assert.equal(p.trail.steps[0].date, t.steps[0].date)
  assert.equal(p.trail.steps[0].personal, '三次记录')
  assert.equal(p.short, 90)
  assert.equal(p.raise, 120)
  assert.equal(p.extend, '2026-09-14')
  assert.equal(p.late.length, 3)
  const newer = putWork(g, { ...w, revoked: true })
  assert.deepEqual(credited(p.trail, newer, []), [])
  assert.deepEqual(credited(t, removeGrowth(g, w.id), []), [])
  assert.deepEqual(credited(t, putWork(g, { ...w, help: '仅观摩' }), []), [])
  assert.equal(joinGrowth(removeGrowth(g, w.id), g).works.length, 0)
})
test('changed, protected and lost original immediately block reuse and export', () => {
  const e = initial('我用的新原片', { text: '观察到重影' })
  const lib = { ...fresh(), entries: [e] }
  const links = sources(lib)
  const row = { ...work(), ref: links[0].ref, retained: false }
  assert.ok(inspect(row, links).ok)
  for (const entries of [
    [{ ...e, sourceRevision: 2 }],
    [{ ...e, local: true }],
    [{ ...e, archived: true }],
    [],
  ]) {
    const changed = sources({ ...lib, entries })
    assert.equal(inspect(row, changed).ok, false)
    assert.throws(() => toFile([row], changed))
  }
})
test('portable self reports drop private ID pointers and never create verified credits', () => {
  const w = work()
  const exportable = toFile([w], [])
  assert.ok(!JSON.stringify(exportable).includes('"ref"'))
  assert.ok(!portfolio(exportable, true).includes('敏感署名'))
  assert.ok(!portfolio(exportable, true).includes('复核用细节'))
  const { next } = importWorks(blankGrowth(), exportable)
  assert.equal(next.works[0].imported, true)
  assert.equal(inspect(next.works[0], []).ok, false)
  assert.equal(importWorks(next, exportable).duplicates, 1)
  const changed = toFile([{ ...w, role: '其他人修改' }], [])
  assert.equal(importWorks(next, changed).conflicts, 1)
  assert.throws(() => importWorks(next, { ...exportable, extra: 'invalid' }))
  assert.equal(importWorks(removeGrowth(next, w.id), exportable).added, 0)
})
test('preclass self-check prefers a previously wrong question over chapter order', () => {
  const s = subjects[0],
    p = paperFor(s, 'drill', ['rcal1'])
  const generic = previewFor('rcal4', emptyHand())
  assert.equal(generic.item.id, 'rcal3')
  p.rows[0].reply = '有'
  p.rows[0].self = 'retry'
  p.finished = Date.now()
  assert.equal(previewFor('rcal4', { ...emptyHand(), papers: [p] }).item.id, 'rcal1')
})
