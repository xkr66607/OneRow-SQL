import { readFileSync } from 'node:fs'
import test from 'node:test'
import assert from 'node:assert/strict'
import {
  begin,
  emptyWorkbook,
  follow,
  grading,
  handIn,
  marked,
  questions,
  storeDraft,
  workbookSchema,
  ymd,
} from '../src/workbook.ts'
import { courseAdvisory } from '../src/course-review.ts'
import { courseProofs } from '../src/portfolio-tools.ts'
import { changes } from '../src/course-updates.ts'

const read = (path) => JSON.parse(readFileSync(new URL('../../' + path, import.meta.url), 'utf8'))
const current = read('curriculum/calculus.json')
const bank = questions(current)
const old = workbookSchema.parse(read('tools/fixtures/course-review-beta5.json'))
const [sheet, sort] = old.sheets
const original = sheet.results[0]

function attempt(w, key, right = true) {
  const item = bank.get(key)
  const d = begin(current, [item], item.name, 'review')
  const top = Math.max(0, ...w.sheets.map((s) => s.at))
  d.at = d.started = top + 10000
  d.items[0].pick = right ? item.task.correct : (item.task.correct + 1) % item.task.options.length
  return handIn(storeDraft(w, d), current, d, top + 11000)
}

test('published ambiguous answer is neutral, manual plan and later independent work survive reopening', () => {
  const snapshot = JSON.stringify(old)
  const noPlan = { ...old, dates: [], sheets: [sheet] }
  assert.deepEqual(grading(old, sheet), { score: 0, max: 0, open: 0, held: 1, skipped: 0 })
  assert.deepEqual(follow(noPlan), [])
  assert.deepEqual(courseProofs(noPlan), [])
  const manual = follow(old).find((f) => f.sheet.id === sheet.id)
  assert.equal(manual.due, '2027-01-07')
  assert.ok(manual.paused)
  assert.equal(manual.pending.length, 0)
  assert.match(changes(current, old)[0].reason, /不扣分/)
  assert.match(changes(read('curriculum/structures.json'), old)[0].reason, /重复值/)
  assert.equal(grading(old, sort).open, 1)
  const again = workbookSchema.parse(attempt(old, 't:12.3'))
  assert.deepEqual(again.sheets.slice(1), old.sheets)
  assert.deepEqual(again.dates, old.dates)
  assert.deepEqual(again.notes, old.notes)
  assert.equal(courseProofs(again).find((q) => q.ref.id === again.sheets[0].id).quiz.correct, 1)
  assert.equal(grading(again, again.sheets[0]).score, 1)
  assert.equal(again.sheets[0].results[0].help, false)
  assert.notEqual(again.sheets[0].results[0].question, original.question)
  assert.equal(JSON.stringify(old), snapshot)
})

test('no blanket amnesty and no other answer is removed from a mixed sheet', () => {
  for (const [s, r] of [
    [{ ...sheet, course: 'physics' }, original],
    [{ ...sheet, version: current.version }, original],
    [sheet, { ...original, question: '求精确收敛域' }],
    [sheet, { ...original, key: 'v:12.3' }],
    [sheet, { ...original, pick: 1, chosen: '(−1,1)' }],
    [sheet, { ...original, pick: 3, chosen: '(−1,1]' }],
  ])
    assert.ok(!courseAdvisory(s, r)?.exempt)
  const variant = attempt(emptyWorkbook(), 'v:12.3').sheets[0].results[0]
  const mixed = { ...sheet, results: [original, variant] }
  const w = { ...emptyWorkbook(), sheets: [mixed] }
  assert.equal(grading(w, mixed).score, 1)
  assert.equal(grading(w, mixed).max, 1)
  const q = courseProofs(w)[0].quiz
  assert.deepEqual([q.total, q.correct, q.retry], [1, 1, 0])
  const missed = attempt(emptyWorkbook(), 't:12.3', false)
  assert.equal(grading(missed, missed.sheets[0]).max, 1)
  assert.equal(courseProofs(missed)[0].quiz.retry, 1)
})

test('one reminder preserves separate endpoint and radius mistakes, with order, pause, hold and retry', () => {
  for (const reversed of [false, true]) {
    const sequence = [
      ['s:12.3:1', false],
      ['s:12.3:0', true],
      ['v:12.3', true],
    ]
    const w = (reversed ? sequence.reverse() : sequence).reduce(
      (book, [k, y]) => attempt(book, k, y),
      emptyWorkbook(),
    )
    const [row] = follow(w)
    assert.equal(follow(w).length, 1)
    assert.equal(row.r.key, 's:12.3:1')
    assert.equal(row.due, ymd(row.sheet.at))
    const both = attempt(w, 't:12.3', false)
    assert.deepEqual(
      follow(both)[0].pending.map((p) => p.r.key),
      ['s:12.3:1', 't:12.3'],
    )
    const held = marked(both, row.sheet, row.r, 'hold', '暂存异议')
    assert.equal(follow(held)[0].r.key, 't:12.3')
    assert.equal(follow(held)[0].pending.length, 1)
    const retry = attempt(both, 's:12.3:1')
    assert.equal(follow(retry)[0].r.key, 't:12.3')
    const settled = attempt(retry, 't:12.3')
    const next = follow(settled)[0]
    assert.equal(next.pending.length, 0)
    assert.equal(next.due, ymd(next.sheet.at, 3))
  }
})

test('withdrawal, explicit dates and uncertain reading cannot inflate an independent record', () => {
  const currentStep = attempt(emptyWorkbook(), 'v:12.3')
  const s = currentStep.sheets[0],
    r = s.results[0]
  r.support = { sources: [], at: s.started + 1, use: '' }
  assert.equal(follow(currentStep)[0].due, ymd(s.at, 1))
  const q = courseProofs(currentStep)[0].quiz
  assert.deepEqual([q.correct, q.helped, q.uncertain], [0, 0, 1])
  assert.equal(courseProofs(marked(currentStep, s, r, 'exclude', '本人撤销')).length, 0)
  const manual = { ...old.dates[0], version: s.version, at: s.at + 1 }
  const later = attempt({ ...currentStep, dates: [manual] }, 's:12.3:0')
  assert.equal(follow(later)[0].due, manual.due)
  assert.equal(follow(later)[0].paused, true)
})
