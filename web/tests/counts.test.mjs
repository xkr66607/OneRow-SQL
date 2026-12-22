import test from 'node:test'
import assert from 'node:assert/strict'
import {
  countSheetFor,
  activeRows,
  captureCount,
  checkCount,
  countText,
  countSummary,
  countChanges,
  freezeCount,
  measure,
  validReading,
  validPlan,
} from '../src/counts.ts'
import { sheetFor, benches, noBenches, combineBenches } from '../src/traces.ts'

test('two higher rates can combine to a lower one, and equal exposure reverses the conclusion', () => {
  const d = countSheetFor(true)
  const r = measure(d)
  assert.deepEqual(r.data, [
    [2, 3],
    [9, 10],
    [60 / 9, 48 / 9],
    [5.5, 6.5],
  ])
  assert.equal(r.reversal, true)
  assert.equal(r.result, '更低')
  assert.equal(r.fixed, '更高')
  assert.equal(measure(d, 4, 100).data[3][0], 2)
  assert.throws(() => captureCount({ ...d, condition: 'test', events: '3', seconds: '60' }))
  assert.throws(() => checkCount(d))
})
test('a missed reading blocks the pair until a retake, previous observation is always replayable', () => {
  let d = countSheetFor()
  for (const [events, seconds] of [
    [3, 90],
    [27, 180],
    [9, 180],
    [15, 90],
  ])
    d = captureCount({
      ...d,
      events: String(events),
      seconds: String(seconds),
      condition: '同向进门',
    })
  d = freezeCount({ ...checkCount({ ...d, guess: '更高' }), why: '观察时长的比例不同。' })
  const first = countText(d, 0)
  const summary = countSummary(d, 0)
  assert.equal(freezeCount(d), d)
  d = captureCount({ ...d, skip: true, cell: 0, reason: '大雨中断' })
  assert.ok(!measure(d))
  assert.ok(!validReading({ ...d, seconds: '60', condition: '雨后' }))
  d = captureCount({ ...d, events: '0', seconds: '60', condition: '雨后' })
  const later = freezeCount({ ...checkCount({ ...d, guess: '更低' }), weight: 0, why: '个人笔记' })
  const report = countSummary(later, 1)
  assert.equal(countSummary(later, 0), summary)
  assert.match(report, /补测了甲时段一/)
  assert.match(report, /4\.5 \/ 6\.5/)
  assert.match(report, /9 \/ 10/)
  assert.doesNotMatch(report, /北门|南门|大雨|正向|同向|平峰|雨后|个人笔记|人次/)
  const edited = freezeCount({ ...later, weight: 100, why: '只改假设' })
  assert.match(countChanges(edited, 2), /没有新增有效观察/)
  assert.throws(() => countSummary(edited, 9))
  assert.equal(activeRows(d)[0].events, 0)
  assert.equal(d.revealed, false)
  assert.equal(measure(d).data[0][0], 0)
  assert.equal(countText(d, 0), first)
  const sheet = sheetFor(d)
  const store = benches.parse({ list: [sheet], removed: [] })
  assert.deepEqual(combineBenches(noBenches(), store).list[0], sheet)
  assert.equal(countText(store.list[0].work, 0), first)
})
test('unconfirmed counts and implausible settings do not become data', () => {
  const x = { ...countSheetFor(), events: '2', seconds: '60', condition: '正向' }
  for (const fields of [{ a: x.b }, { early: x.late }, { unit: '' }, { aim: ' ' }])
    assert.ok(!validPlan({ ...x, ...fields }))
  for (const fields of [
    { condition: '' },
    { events: '' },
    { seconds: '9' },
    { seconds: '3601' },
    { events: '10000' },
    { events: '1.1' },
    { skip: true, reason: ' ' },
  ])
    assert.ok(!validReading({ ...x, ...fields }))
  const same = { ...countSheetFor(true) }
  same.history = same.history.map((r, i) => ({ ...r, events: 0, seconds: 10 * (i + 1) }))
  assert.equal(measure(same).fixed, '相同')
  assert.equal(measure(same).reversal, false)
})
