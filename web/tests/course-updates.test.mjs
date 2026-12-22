import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import {
  begin,
  questions,
  handIn,
  storeDraft,
  workbookSchema,
  marked,
  grading,
  follow,
  emptyWorkbook,
} from '../src/workbook.ts'
import { changes, correct } from '../src/course-updates.ts'
const c = JSON.parse(readFileSync(new URL('../../curriculum/calculus.json', import.meta.url)))
function data() {
  const old = structuredClone(c)
  old.version = 'earlier'
  const item = questions(old).get('t:1.1')
  const good = item.task.correct
  item.task.correct = (good + 1) % item.task.options.length
  item.task.explain = '旧稿漏了等号'
  const x = begin(old, [item], '临时卷', 'one')
  x.items[0] = { ...x.items[0], pick: good, answer: '等号成立', help: true }
  const w = handIn(storeDraft(emptyWorkbook(), x), old, x)
  const s = w.sheets[0]
  return { w, s, a: s.results[0] }
}
test('restore only the same old item, undo, preserve original work and help', () => {
  const { s, w, a } = data()
  assert.equal(grading(w, s).score, 0)
  assert.equal(changes(c, w).length, 1)
  const out = workbookSchema.parse(correct(w, c, s, a))
  const sheet = out.sheets[0]
  const r = sheet.results[0]
  assert.equal(r.answer, a.answer)
  assert.equal(r.pick, a.pick)
  assert.equal(r.help, true)
  assert.equal(follow(out)[0].reason, '上次借助了帮助')
  assert.equal(grading(out, sheet).score, 1)
  assert.throws(() => correct(out, c, s, a))
  assert.deepEqual(JSON.parse(JSON.stringify(correct(out, c, sheet, r, true))), w)
})
test('changed question, duplicate choice, held decision, new points and unrelated lesson are protected', () => {
  for (const edit of [
    'question',
    'duplicate',
    'held',
    'points',
    'excluded',
    'lesson',
    'skip',
    'correct',
  ]) {
    let { s, w, a } = data()
    const syllabus = structuredClone(c),
      item = questions(syllabus).get('t:1.1')
    if (edit === 'held' || edit === 'excluded')
      w = marked(w, s, a, edit === 'held' ? 'hold' : 'exclude', '先等一下')
    if (edit === 'question') item.task.question += 'x 是整数'
    if (edit === 'duplicate') item.task.options.push(a.chosen)
    if (edit === 'points') item.task.points = 3
    if (edit === 'lesson') a.lesson = '4.2'
    if (edit === 'skip') a.status = 'skip'
    if (edit === 'correct') a.status = 'yes'
    assert.equal(changes(syllabus, w).filter((v) => v.restore).length, 0, edit)
    assert.throws(() => correct(w, syllabus, s, a))
  }
})
test('passive visits compare only sections actually opened', () => {
  const w = emptyWorkbook(),
    l = c.chapters[0].lessons[0]
  const mk = (course, opened) => ({
    course,
    lesson: l.id,
    version: 'old',
    id: crypto.randomUUID(),
    section: 'concept',
    at: 600,
    opened,
  })
  w.visits.push(
    mk(c.id, { concept: l.concept, example: '另一例' }),
    mk('physics', { trap: '另一题' }),
    mk(c.id, undefined),
  )
  const list = changes(c, w)
  assert.equal(list.length, 1)
  assert.equal(list[0].heading, '例题推演')
  assert.equal(list[0].restore, undefined)
})
