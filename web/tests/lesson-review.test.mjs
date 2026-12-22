import test from 'node:test'
import assert from 'node:assert/strict'
import { fresh } from '../src/model.ts'
import {
  accept,
  calendar,
  edits,
  emptyTerm,
  ordered,
  putTask,
  revise,
  termSchema,
} from '../src/term.ts'
import { emptyHand, paperFor, subjects } from '../src/hand.ts'
import { growth, putTrail, previewFor } from '../src/trail.ts'
import { lessonState, upcomingLessons } from '../src/preclass.ts'
import { noticeOverlaps, setReceipt, receiptView } from '../src/notice-review.ts'
import { resources, searchIntent, baseFilter } from '../src/sources.ts'
import { addReading } from '../src/source-reading.ts'
import { blankIndex, saveLink } from '../src/source-index.ts'

const course = '课堂观察'
const source = { type: '文字', from: '', version: '' }
const groups = (term, raw) => edits(term, course, raw, '2031-04-01')
const save = (term, raw, at = 80) =>
  accept(
    term,
    course,
    groups(term, raw).map((r) => ({ ...r, checked: true })),
    source,
    at,
  ).term
const lesson = save(emptyTerm(), '2031年4月12日9:30上课').tasks[0]

test('same-day change retires preclass prompts, unlike a room-only edit', () => {
  const p = {
    id: lesson.id,
    title: lesson.title,
    day: lesson.date,
    unit: 'rcal4',
    score: '复习',
    updated: 100,
    reply: '试答',
  }
  const room = revise(lesson, { ...lesson, place: 'A207' }, 200)
  assert.deepEqual(lessonState(room, [p], 300).latest, p)
  const moved = revise(room, { ...room, time: '14:30' }, 400)
  const v = lessonState(moved, [p], 500)
  assert.ok(v.changed && !v.latest)
  assert.deepEqual(v.earlier, [p])
  const returned = revise(moved, { ...moved, time: '09:30' }, 510)
  assert.ok(lessonState(returned, [p], 520).changed)
  assert.equal(lessonState({ ...moved, closed: true }, [p], 530).active, false)
  assert.equal(lessonState({ ...moved, done: 10 }, [p], 540).active, false)
  const tasks = [{ ...lesson, kind: '交付' }, moved]
  assert.equal(upcomingLessons(tasks, 600)[0], moved)
  assert.deepEqual(upcomingLessons(tasks, Date.parse('2031-04-12T16:00:00')), [])
})

test('preclass asks the actual weak question, holds unfinished chapters', () => {
  const paper = paperFor(subjects[0], 'drill', ['rcal1'])
  paper.rows[1].reply = '9999'
  paper.finished = 200
  const hand = { ...emptyHand(), papers: [paper] }
  const next = previewFor('rcal4', hand)
  assert.equal(next.question.id, paper.rows[1].id)
  assert.equal(next.item.id, 'rcal1')
  assert.equal(next.held, false)
  hand.papers.push(paperFor(subjects[0], 'drill', ['rcal1']))
  assert.equal(previewFor('rcal4', hand).held, true)
})

test('natural filter only includes short downloadable Chinese text and excludes held answers', () => {
  const index = saveLink(blankIndex(), {
    id: crypto.randomUUID(),
    url: 'https://uni.example.edu/course',
    title: '回归入门',
    scope: '学院内',
    book: 'prob',
    price: '免费公开',
    language: '中文',
    stamp: '2026-12-21',
  })
  const raw = '搜十分钟内可下载的中文材料'
  const all = resources(index, [], raw)
  assert.ok(all.length > 0)
  assert.ok(
    all.every((r) => r.source === '自编' && r.language === '中文' && r.minutes <= 10 && !r.url),
  )
  const [row] = resources(index, [], '回归入门１０分钟以内可以下载的中文资料')
  assert.equal(row.id, 'rprob6')
  assert.ok(!resources(index, [], raw, baseFilter, new Set([row.id])).some((r) => r.id === row.id))
  assert.equal(searchIntent('中文系').labels, '')
  assert.equal(searchIntent('三十分钟内').labels, '')
  assert.ok(!searchIntent('材料科学十分钟内可下载的中文资料').topic.includes('资料'))
  assert.equal(searchIntent('材料科学十分钟内可下载的中文资料').topic, '材料科学')
  const link = resources(index, [], '', { ...baseFilter, type: '校内' })[0]
  assert.throws(() => addReading(link))
  const initial = addReading(row)
  const added = addReading(all[0], initial)
  assert.deepEqual(initial.steps[0], added.steps[0])
  assert.equal(added.steps[1].date, '')
  assert.deepEqual(addReading(row, added), added)
  assert.deepEqual(growth.parse(putTrail(fresh().growth, added)).items[0].steps, added.steps)
})

test('overlap audit includes candidates, later weeks, midnight and checked revisions', () => {
  const a = { ...groups(emptyTerm(), '2031年4月12日23:45上课')[0], repeat: 2 }
  const b = groups(emptyTerm(), '2031年4月20日00:05展示')[0]
  const [x, y] = noticeOverlaps([], [a, b])
  assert.match(x[0], /第 2 项/)
  assert.match(y[0], /第 1 项/)
  assert.ok(noticeOverlaps([], [a, { ...b, time: '00:15' }]).every((r) => !r.length))
  const known = { ...lesson, time: b.time, date: b.date }
  const moving = { ...b, date: '2031-04-25', update: known.id, checked: false }
  assert.ok(noticeOverlaps([known], [a, moving])[0].length)
  assert.deepEqual(noticeOverlaps([known], [a, { ...moving, checked: true }])[0], [])
})

test('manual platform status never completes or reschedules another task or enters calendar', () => {
  const first = save(emptyTerm(), '2031年4月10日19:30提交观察日志、2031年4月14日15:00展示观察日志')
  const [hand, talk] = ordered(first)
  const noted = setReceipt(hand, '已接收', 100)
  assert.equal(noted.done, 0)
  assert.deepEqual(receiptView(noted).notices, hand.basis)
  assert.ok(!calendar(putTask(first, noted)).includes('已接收'))
  const both = putTask(first, { ...noted, done: 150 })
  const revised = save(both, '提交观察日志提前至2031年4月8日，展示时间不变。', 200)
  termSchema.parse(revised)
  const moved = revised.tasks.find((t) => t.id === hand.id)
  assert.equal(moved.done, 150)
  assert.deepEqual(
    revised.tasks.find((t) => t.id === talk.id),
    talk,
  )
  const view = receiptView(moved)
  assert.equal(view.notices.length, 2)
  assert.equal(view.outdated, true)
  const current = setReceipt(moved, '已退回', 250)
  assert.equal(receiptView(current).outdated, false)
  assert.equal(receiptView(current).state, '已退回')
  assert.deepEqual(setReceipt(current, '', 300).basis, view.notices)
  assert.throws(() => setReceipt(current, '任意内容'))
})
