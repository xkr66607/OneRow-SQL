import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import {
  begin, displayOrder, emptyWorkbook, grading, handIn, questions,
  storeDraft, workbookSchema
} from '../src/workbook.ts'

const read = id => JSON.parse(readFileSync(new URL('../../curriculum/' + id + '.json', import.meta.url)))
const reload = state => workbookSchema.parse(JSON.parse(JSON.stringify(state)))

// Exercise the actual draft and marking path. A consistent key is not a proof
// of a correct answer. Independent subject checks live in tools/.
test('every published task survives a shuffled sitting, reopening and idempotent grading', () => {
  let count = 0, choices = 0, open = 0
  const seen = new Set()
  for (const entry of read('directory')) {
    const course = read(entry.id)
    const items = [...questions(course).values()]
    const lessons = new Set(course.chapters.flatMap(ch => ch.lessons.map(l => l.id)))
    const exercised = new Set()
    for (const { task, lesson, key } of items) {
      const label = course.id + '/' + key
      assert.ok(lessons.has(lesson), label)
      const token = task.question.normalize('NFKC').replace(/\s+/gu, '')
      assert.ok(!seen.has(token), label)
      seen.add(token)
      if (task.options) {
        choices++
        assert.equal(new Set(task.options.map(t => t.trim())).size, task.options.length, label)
        assert.ok(task.feedback.every(s => s.trim()), label)
        assert.equal(task.options.length, task.feedback.length, label)
      } else {
        open++
        assert.ok(task.rubric.some(t => t.trim()), label)
      }
    }
    for (let start = 0; start < items.length; start += 60) {
      const block = items.slice(start, start + 60)
      const max = Math.max(...block.map(it => it.task.options?.length || 1))
      for (let position = -1; position < max; position++) {
        const x = begin(course, block, '核对选项与自评', 'practice')
        const orders = []
        const points = { score: 0, max: 0, open: 0, skipped: 0, held: 0 }
        x.items.forEach((row, i) => {
          const { task: t } = block[i]
          row.help = i % 3 === 1
          if (position < 0) points.skipped++
          if (!t.options) {
            points.open += t.points ?? 1
            if (position >= 0) row.answer = '我的论证暂缺一项证据 ' + position
            return
          }
          points.max += t.points ?? 1
          const order = displayOrder(x.id, row.key, t.options.length)
          assert.deepEqual([...order].sort(), t.options.map((_, j) => j))
          orders[i] = order
          if (position < 0) return
          // Rotate through every original option regardless of the sitting id.
          const button = order.indexOf(position % t.options.length)
          row.pick = order[button]
          row.pickedText = t.options[row.pick]
          if (row.pick === t.correct) {
            exercised.add(row.key)
            points.score += t.points ?? 1
          }
        })
        const w = reload(storeDraft(emptyWorkbook(), x))
        const draft = w.drafts[0]
        const result = reload(handIn(w, course, draft))
        assert.equal(result.drafts.length, 0)
        assert.equal(handIn(result, course, draft), result)
        assert.equal(storeDraft(result, draft), result)
        const sheet = result.sheets[0]
        assert.deepEqual(grading(result, sheet), points)
        sheet.results.forEach((r, i) => {
          const { lesson, task: t } = block[i]
          const a = x.items[i]
          assert.equal(r.help, a.help)
          assert.equal(r.lesson, lesson)
          assert.equal(r.key, a.key)
          assert.equal(r.status, position < 0 ? 'skip' : !t.options ? 'self' : a.pick === t.correct ? 'yes' : 'no')
          assert.equal(r.chosen, a.pickedText ?? a.answer)
          assert.equal(r.right, t.options?.[t.correct] ?? '')
          assert.equal(r.why, t.feedback?.[a.pick] ?? '')
          assert.equal(r.explain, t.explain)
          assert.deepEqual(r.rubric, t.rubric ?? [])
          if (t.options) assert.deepEqual(displayOrder(sheet.id, r.key, t.options.length), orders[i])
        })
      }
    }
    assert.equal(exercised.size, items.filter(it => it.task.options).length)
    count += items.length
  }
  assert.ok(count >= 3418 && choices > 0 && open > 0)
  assert.equal(count, choices + open)
})
