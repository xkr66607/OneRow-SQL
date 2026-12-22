import test from 'node:test'
import assert from 'node:assert/strict'
import {
  accept,
  alarms,
  calendar,
  conflicts,
  edits,
  elapsed,
  emptyTerm,
  finishClock,
  joinTerm,
  ordered,
  pause,
  postponeSeries,
  proposals,
  putTask,
  removeTask,
  termSchema,
} from '../src/term.ts'
const day = '2026-12-17'
const src = { type: '文字', from: '', version: '' }
const course = '访谈研究'
const input = '周五18:00交报告、周一下午3点展示，地点：A309'
function take(t, body = input, source = src, fn = (x) => x) {
  const rows = edits(t, course, body, day).map((v, i) => fn({ ...v, checked: true }, i))
  return accept(t, course, rows, source)
}
test('one checked voice phrase and a written deadline stay distinct when only submission moves', () => {
  const first = take(emptyTerm(), '2031年4月10日19:30提交观察日志').term
  const voice = { type: '录音', from: 'voice-episode-1', version: '4.1' }
  const both = take(first, '2031年4月14日下午3点展示观察日志', voice).term
  const [hand, talk] = ordered(both)
  const correction = '提交观察日志提前至2031年4月8日，展示时间不变。'
  const plan = edits(both, course, correction, day)
  assert.equal(plan.length, 1)
  assert.equal(plan[0].checked, false)
  assert.equal(plan[0].update, hand.id)
  assert.equal(plan[0].time, '19:30')
  const moved = take(both, correction).term
  const [newHand, same] = ordered(moved)
  assert.deepEqual(same, talk)
  assert.equal(same.basis[0].body, '')
  assert.equal(same.basis[0].from, voice.from)
  assert.equal(newHand.date, '2031-04-08')
  assert.equal(newHand.basis.length, 2)
  assert.equal(newHand.history[0].date, hand.date)
  assert.equal(edits(moved, course, '展示照旧', day).length, 0)
})

test('Chinese notice keeps two dates, parallel evidence and one reminder per task', () => {
  const start = take(emptyTerm()).term
  const [a, b] = ordered(start)
  assert.deepEqual(
    [a.date, a.time, a.title, b.date, b.time, b.place, b.prereq],
    ['2026-12-18', '18:00', '交报告', '2026-12-21', '15:00', 'A309', a.id],
  )
  const dup = take(start, input, { type: '录音', from: 'rec-abcdef', version: 'v2' })
  assert.equal(dup.merged, 2)
  const unchanged = take(dup.term, input)
  assert.equal(unchanged.term.tasks.length, 2)
  assert.equal(unchanged.term.tasks[0].basis.length, 2)
  assert.equal(unchanged.term.tasks[0].basis[0].body, '')
  const renamed = take(dup.term, '展示改到下周二9:30')
  assert.equal(renamed.changed, 1)
  const [same, changed] = ordered(renamed.term)
  assert.deepEqual(same, ordered(dup.term)[0])
  assert.equal(changed.date, '2026-12-22')
  assert.equal(changed.place, 'A309')
  assert.equal(changed.prereq, same.id)
  assert.equal(changed.history[0].date, '2026-12-21')
  const inTime = new Date('2026-12-18T09:00:00').getTime()
  assert.deepEqual(alarms(renamed.term, inTime), [same])
  assert.deepEqual(alarms({ ...renamed.term, alarms: false }, inTime), [])
  assert.deepEqual(alarms(putTask(renamed.term, { ...same, quiet: inTime + 20000 }), inTime), [])
  termSchema.parse(renamed.term)
})
test('no silent changes for an invalid date or unchecked preview', () => {
  const rows = edits(emptyTerm(), course, input, day)
  assert.equal(
    rows.some((x) => x.checked),
    false,
  )
  assert.throws(() => accept(emptyTerm(), course, rows, src))
  assert.equal(proposals('2月30日交论文', day)[0].date, '')
  assert.throws(() => take(emptyTerm(), '下月底交作业'))
  assert.throws(() => take(emptyTerm(), '2026年12月30日交初稿', src, (x) => ({ ...x, minutes: 0 })))
  assert.equal(proposals('明晚8点半预习', day)[0].time, '20:30')
  assert.equal(proposals('周一9点考试', day)[0].reason.includes('上下午'), true)
})
test('weekly rules only move unfinished dates from the selected week', () => {
  const body = '每周五19:00读文献'
  const s = take(emptyTerm(), body).term
  const [a, b, c, d] = ordered(s)
  assert.equal(ordered(take(s, body).term).length, 4)
  const edit = putTask(s, { ...c, done: 1 })
  const only = postponeSeries(edit, b, { ...b, date: '2026-12-26' }, false)
  assert.equal(only.tasks.find((t) => t.id === d.id).date, d.date)
  const all = postponeSeries(edit, b, { ...b, date: '2026-12-26', time: '20:00' }, true)
  assert.deepEqual(
    ordered(all).map((t) => t.date),
    [a.date, '2026-12-26', '2027-01-09'],
  )
  assert.equal(all.tasks.find((t) => t.id === c.id).date, c.date)
  assert.equal(conflicts(s.tasks, { ...b, id: 'other', time: '18:45' }).length, 1)
  assert.equal(conflicts(s.tasks, { ...b, id: 'other', time: '19:30' }).length, 0)
  const a1 = removeTask(all, a.id)
  assert.equal(joinTerm(a1, s).tasks.length, 3)
  assert.equal(joinTerm(s, s).tasks.length, 4)
  termSchema.parse(joinTerm(a1, s))
})
test('calendar keeps the stable UID, safe line folding and no private descriptions', () => {
  const s = take(emptyTerm(), '周五18:00交报告', src, (x) => ({
    ...x,
    title: '访谈'.repeat(39) + '\r\nBEGIN:VALARM,分号;',
  })).term
  const cal = calendar(s)
  assert.ok(cal.includes('UID:' + s.tasks[0].id + '@shiwen.local'))
  assert.ok(!cal.includes('周五18:00交报告'))
  assert.ok(!cal.includes('\r\nBEGIN:VALARM'))
  assert.ok(cal.split('\r\n').every((l) => Buffer.byteLength(l) <= 75))
  assert.match(cal, /\\nBEGIN:VALARM\\,分号\\;/)
})
test('pause excludes time away, opt-out stores no history or auto-completion', () => {
  const seed = {
    ...take(emptyTerm()).term,
    focus: {
      id: 'run1',
      started: 10000,
      target: 'photo',
      spent: 0,
      length: 60000,
      note: '改进构图',
    },
  }
  const still = pause(seed.focus, 20000)
  assert.equal(elapsed(still, 31000), 10000)
  assert.equal(finishClock(seed, true, 59000).sessions.length, 0)
  const done = finishClock(
    { ...seed, memory: true, focus: { ...still, started: 40000 } },
    false,
    55000,
  )
  assert.equal(done.sessions[0].spent, 25000)
  assert.equal(done.sessions[0].onTrack, false)
  assert.equal(ordered(done).length, 2)
  assert.equal(joinTerm(emptyTerm(), done).sessions.length, 0)
  termSchema.parse(done)
})
