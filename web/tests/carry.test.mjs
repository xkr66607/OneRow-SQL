import { test } from 'node:test'
import assert from 'node:assert/strict'
import { carryCourse, pickCarry } from '../src/carry.ts'
import { emptyWorkbook } from '../src/workbook.ts'
import { courseReadings } from '../src/course-aid.ts'
const scope = { course: 'english', at: 3, lesson: '5.2', version: '2026' }
const memo = { id: crypto.randomUUID(), ...scope, body: '核对指代', star: true }
const old = { ...memo, id: crypto.randomUUID(), course: 'logic', body: '别的账号课内记录' }
const source = {
  ...emptyWorkbook(),
  notes: [memo, old],
  focus: { pinned: 'lab/private', skip: '', until: '' },
  joins: [{ course: 'english', notice: '本人班级安排' }],
  drafts: [
    {
      id: crypto.randomUUID(),
      ...scope,
      name: '听力',
      form: 'test',
      started: 3,
      index: 0,
      minutes: 20,
      spent: 19530,
      items: [{ key: 't:5.2', pick: -1, answer: 'they', help: true }],
    },
  ],
}
test('select one course and keep its evidence, not teacher notices or focus', () => {
  const selected = pickCarry(source, 'english')
  assert.deepEqual(selected.notes, [memo])
  assert.deepEqual(selected.joins, [])
  assert.deepEqual(selected.focus, emptyWorkbook().focus)
  const out = carryCourse({ ...emptyWorkbook(), notes: [old] }, selected, 'english')
  assert.equal(out.notes.length, 2)
  assert.equal(out.drafts[0].spent, 19530)
  assert.equal(out.drafts[0].items[0].help, true)
  assert.equal(source.joins[0].notice, '本人班级安排')
})
test('copy never overrides a lesson, reimports under another course or moves a missing item', () => {
  for (const n of [
    { ...memo, body: '已有批注' },
    { ...old, id: memo.id.toUpperCase() },
  ])
    assert.throws(() => carryCourse({ ...emptyWorkbook(), notes: [n] }, source, 'english'))
  assert.throws(() => carryCourse(emptyWorkbook(), source, 'new'))
})

test('reading a lesson alone does not block a carried answer or hide later help', () => {
  const draft = structuredClone(source.drafts[0])
  draft.items[0].help = false
  const visit = { ...scope, id: crypto.randomUUID(), at: 4, section: 'concept' }
  const learner = { ...emptyWorkbook(), visits: [visit] }
  const incoming = {
    ...source,
    drafts: [draft],
    visits: [{ ...visit, id: crypto.randomUUID(), at: 2 }],
  }
  const next = carryCourse(learner, incoming, 'english')
  assert.deepEqual(next.visits, [visit])
  assert.equal(next.drafts[0].items[0].help, false)
  assert.deepEqual([...courseReadings(next, next.drafts[0])], [['5.2', 4]])
  assert.equal(draft.items[0].help, false)
  assert.throws(() => carryCourse(next, incoming, 'english'))
  assert.equal(
    carryCourse({ ...learner, visits: [{ ...visit, at: 1 }] }, incoming, 'english').drafts[0]
      .items[0].help,
    false,
  )
})
