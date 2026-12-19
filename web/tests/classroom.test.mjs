import test from 'node:test'
import assert from 'node:assert/strict'
import { bounds, lastMinutes } from '../src/classroom.ts'
const gaps = [
  { at: 55000, reason: '切到后台' },
  { at: 100000, reason: '主动暂停' },
]
test('identical effective times distinguish an instant before and after a pause', () => {
  assert.deepEqual(bounds(55000, 200000, gaps, 0), { left: 0, right: 55000, start: 0, end: 55000 })
  assert.deepEqual(bounds(55000, 200000, gaps, 1), {
    left: 55000,
    right: 100000,
    start: 55000,
    end: 85000,
  })
  assert.deepEqual(bounds(88000, 200000, gaps, 1), {
    left: 55000,
    right: 100000,
    start: 55000,
    end: 100000,
  })
})
test('changed windows must include the mark and stay under ten minutes without spanning a gap', () => {
  const safe = bounds(90000, 200000, gaps, 1)
  for (const clip of [
    { start: 1000, end: 91000 },
    { start: 62000, end: 101000 },
    { start: 95000, end: 98000 },
  ])
    assert.deepEqual(bounds(90000, 200000, gaps, 1, clip), safe)
  assert.equal(bounds(90000, 200000, gaps, 1, { start: 70000, end: 92000 }).start, 70000)
  assert.equal(bounds(500000, 800000, [], 0, { start: 0, end: 678000 }).start, 440000)
})
test('five minutes of marks exclude unmarked gaps, board duplicates and future notes', () => {
  const rows = [1, 250000, 500000, 600000].map((at) => ({ lecture: { at } }))
  assert.deepEqual(
    lastMinutes([...rows, { lecture: { at: 300000, side: true } }], 500000),
    rows.slice(1, 3),
  )
})
