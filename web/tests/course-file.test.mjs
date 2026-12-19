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
  recalls,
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

test('two offline answers to the same question survive two round trips and create one reminder', () => {
  const attempt = (text, choice) => {
    const s = touch(emptyStudy(), lesson, { note: text })
    const a = practice(s, lesson)
    const t = revise(attach(s, a), a, { answers: [choice], reasons: [text] })
    return finish(t, a.id, day(), Date.now())
  }
  const left = attempt('分母先确定\n\n写出样本量', 0)
  const right = attempt('分母先确定\n\n检查抽样范围', 1)
  const exchange = (base, other) =>
    mergeCourse(base, linear, selectCourse(other, linear, true), new Set([lesson.id]))
  assert.equal(left.records[0].question, right.records[0].question)
  assert.notEqual(left.records[0].batch, right.records[0].batch)
  const x = exchange(left, right)
  assert.equal(x.differences[0].addition, '检查抽样范围')
  assert.equal(x.joined, 1)
  const y = exchange(right, x.next)
  assert.equal(y.differences[0].addition, '写出样本量')
  for (const result of [exchange(x.next, y.next), exchange(y.next, x.next)]) {
    assert.equal(result.attempts, 0)
    assert.equal(result.skipped, 2)
    assert.equal(result.joined, 0)
    assert.equal(result.conflicts, 0)
    assert.equal(result.next.records.length, 2)
    assert.deepEqual(result.next.records.map((x) => x.chosen).sort(), [0, 1])
    assert.deepEqual(
      result.next.journals[0].note.split('\n\n').sort(),
      ['分母先确定', '写出样本量', '检查抽样范围'].sort(),
    )
    assert.deepEqual(
      recalls(result.next, day(Date.now() + 86400000)).map((t) => t.id),
      [lesson.id],
    )
    assert.equal(independent(result.next, lesson.id), undefined)
  }
})

test('note review is opt-in per lesson and keeps complete paragraphs, spacing, case and limits', () => {
  const [, second] = linear.lessons
  const make = (a, b) => touch(touch(emptyStudy(), lesson, { note: a }), second, { note: b })
  const local = make('mW\n\nMW 不能和 mW 混写', '先圈题面')
  const imported = selectCourse(
    make('mW\r\n\r\nMW\r\n\r\n第三行\n第三行', '先看题意'),
    linear,
    true,
  )
  const plan = mergeCourse(local, linear, imported, new Set([lesson.id]))
  const note = (m, t) => m.next.journals.find((j) => j.topic === t.id).note
  assert.equal(plan.joined, 1)
  assert.equal(plan.conflicts, 1)
  assert.equal(note(plan, lesson), 'mW\n\nMW 不能和 mW 混写\n\nMW\n\n第三行\n第三行')
  assert.equal(note(plan, second), '先圈题面')
  assert.equal(mergeCourse(plan.next, linear, imported, true).joined, 1)
  const third = touch(plan.next, lesson, { note: note(plan, lesson) + '\n\n第三台的补充' })
  assert.equal(mergeCourse(third, linear, imported, new Set([lesson.id])).joined, 0)
  assert.equal(
    mergeCourse(local, linear, selectCourse(make('a\n\na', ''), linear, true), true).differences[0]
      .addition,
    'a\n\na',
  )
  const long = '学'.repeat(1795)
  const fits = mergeCourse(
    make(long, '播'),
    linear,
    selectCourse(make(long + '\n\n123', '播'), linear, true),
    true,
  )
  assert.equal(note(fits, lesson).length, 1800)
  const over = mergeCourse(
    make(long, '播'),
    linear,
    selectCourse(make('1234', '播'), linear, true),
    true,
  )
  assert.equal(note(over, lesson), long)
  assert.equal(over.differences[0].fits, false)
  assert.equal(over.joined, 0)
  const hidden = mergeCourse(local, linear, selectCourse(make('隐私', '内容'), linear, false), true)
  assert.equal(hidden.differences.length, 0)
})
