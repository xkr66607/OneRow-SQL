import assert from 'node:assert/strict'
import { test } from 'node:test'
import { catalog, problem } from '../src/catalog.ts'
import { day } from '../src/model.ts'
import {
  clearReading,
  combine,
  consult,
  emptyStudy,
  touch,
  attach,
  finish,
  eraseBatch,
  practice,
  revise,
  openSession,
  independent,
} from '../src/study.ts'
import { fileLimit, selectCourse, mergeCourse, readCourse, sealCourse } from '../src/course-file.ts'

const [linear, math] = catalog
const [lesson] = linear.lessons
const key = '两个设备·Study42'
function data() {
  const now = Date.now(),
    then = now - 86400000
  const s = touch(
    touch(emptyStudy(), lesson, { note: '线代私有', step: 2 }, then),
    math.lessons[0],
    { note: '另一门课' },
  )
  const a = practice(s, lesson)
  const initial = revise(attach(s, a), a, { answers: [0], reasons: ['原始理由'] })
  const previous = finish(initial, a.id, day(then), then)
  const state = consult(previous, ['lin1'], day(then))
  const x = practice(state, lesson, true, day(now))
  const t = problem(x.ids[0])
  const pending = revise(attach(state, x), x, {
    answers: [t.answer],
    basis: t.basis.answer,
    reasons: ['新草稿'],
  })
  return { pending, done: finish(pending, x.id, day(now), now) }
}
test('one course only, no text by default, and no unfinished exams', () => {
  const { pending } = data()
  const disputed = {
    ...pending,
    flags: [{ question: 'lin1-1', reason: '私下核对', at: 1, edition: linear.edition }],
  }
  const d = selectCourse(disputed, linear, false)
  assert.equal(d.journals.length, 1)
  assert.deepEqual(d.session.reasons, [''])
  assert.equal(d.flags[0].reason, '待核实')
  assert.doesNotMatch(JSON.stringify(d), /线代私有|另一门课|原始理由|新草稿|私下核对/)
  const full = selectCourse(disputed, linear, true)
  assert.equal(full.journals[0].note, '线代私有')
  assert.deepEqual(full.session.reasons, ['新草稿'])
  assert.doesNotMatch(JSON.stringify(full), /另一门课/)
  assert.equal(
    selectCourse(
      { ...pending, session: openSession(['lin1-2'], 'exam', '考前练习', 15) },
      linear,
      true,
    ).session,
    null,
  )
  assert.equal(selectCourse(pending, math, true).records.length, 0)
})
test('two devices keep separate attempts, repeated import is idempotent, deletions and active sessions win', () => {
  const { done, pending } = data()
  const d = selectCourse(done, linear, true)
  const a = mergeCourse(emptyStudy(), linear, d, false)
  assert.equal(a.attempts, 2)
  assert.equal(a.added, 1)
  assert.ok(independent(a.next, lesson.id))
  const b = mergeCourse(a.next, linear, d, false)
  assert.equal(b.attempts, 0)
  assert.deepEqual(b.next, a.next)
  const erased = eraseBatch(b.next, b.next.records[0].batch)
  assert.equal(mergeCourse(erased, linear, d, false).attempts, 0)
  const conflict = mergeCourse(pending, linear, d, false)
  assert.equal(conflict.next.session.id, pending.session.id)
  assert.equal(conflict.attempts, 0)
  const again = mergeCourse(done, linear, selectCourse(pending, linear, true), false)
  assert.equal(again.resume, false)
  assert.equal(again.next.session, null)
  assert.equal(mergeCourse(data().done, linear, d, false).attempts, 2)
})
test('clearing a journal survives a fresh browser restore and an older course file, with independent attempt deletion', () => {
  const { done } = data()
  const earlier = selectCourse(done, linear, true)
  const cleared = clearReading(done, lesson.id)
  const erased = eraseBatch(cleared, done.records[0].batch)
  const clean = combine(emptyStudy(), erased)
  const older = combine(clean, done)
  assert.equal(
    older.journals.some((j) => j.topic === lesson.id),
    false,
  )
  assert.equal(older.records.length, 1)
  assert.equal(mergeCourse(older, linear, earlier, true).ignoredNotes, 1)
  const next = touch(older, lesson, { note: '新笔记' }, Date.now() - 1000)
  assert.ok(next.journals[0].updated > older.cleared[0].at)
  assert.equal(mergeCourse(next, linear, earlier, true).next.journals[0].note, '新笔记')
})
test('merged notes never overwrite local text or append an identical suffix twice', () => {
  const { pending } = data()
  const local = touch(emptyStudy(), lesson, { note: '本机内容' })
  const d = selectCourse(pending, linear, true)
  const a = mergeCourse(local, linear, d, false)
  assert.equal(a.conflicts, 1)
  assert.equal(a.next.journals[0].note, '本机内容')
  const b = mergeCourse(local, linear, d, true)
  assert.equal(b.joined, 1)
  assert.equal(b.next.journals[0].note, '本机内容\n\n线代私有')
  assert.equal(mergeCourse(b.next, linear, d, true).joined, 0)
  const full = touch(local, lesson, { note: '文'.repeat(1800) })
  assert.equal(mergeCourse(full, linear, d, true).conflicts, 1)
  const resumed = mergeCourse(local, linear, d, false)
  assert.ok(resumed.resume)
  assert.equal(resumed.next.session.consulted, false)
  const read = mergeCourse(
    { ...local, readings: [{ topic: lesson.id, day: day() }] },
    linear,
    d,
    false,
  )
  assert.equal(read.next.session.consulted, true)
  assert.equal(read.next.session.hinted, false)
})
test('wrong edition, substituted proof, duplicate row, wrong course and forged personal field are refused', () => {
  const { done } = data()
  const d = selectCourse(done, linear, true)
  for (const payload of [
    { ...d, withNotes: false },
    { ...d, edition: 'old' },
    { ...d, records: [...d.records, d.records[1]] },
    { ...d, records: [{ ...d.records[0], key: '伪造' }] },
    { ...d, records: [{ ...d.records[0], proof: { ...d.records[0].proof, key: '伪造' } }] },
    { ...d, readings: { phy1: 1 } },
    { ...d, records: [{ ...d.records[0], day: d.records[0].day + 4 }] },
  ]) {
    assert.throws(() => mergeCourse(emptyStudy(), linear, payload, false))
  }
  assert.throws(() => mergeCourse(emptyStudy(), math, d, false))
})
test('authenticated course envelope detects truncation, changed bytes, wrong course and wrong password', async () => {
  const d = selectCourse(data().done, linear, true)
  const enc = await sealCourse(d, key)
  assert.deepEqual(await readCourse(linear, enc, key), d)
  const bytes = new Uint8Array(await enc.arrayBuffer())
  assert.notDeepEqual(new Uint8Array(await (await sealCourse(d, key)).arrayBuffer()), bytes)
  await assert.rejects(readCourse(linear, enc, 'not-the-password'))
  await assert.rejects(readCourse(math, enc, key))
  await assert.rejects(readCourse(linear, new Blob([new Uint8Array(fileLimit + 1)]), key))
  await assert.rejects(readCourse(linear, enc.slice(0, -1), key))
  bytes[12] ^= 1
  await assert.rejects(readCourse(linear, new Blob([bytes]), key))
})
