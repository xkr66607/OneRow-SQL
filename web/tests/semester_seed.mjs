// Synthetic activity over 16 weeks. Use the shipping grading and schema rules.
// Nothing is written here. The browser harness accepts this only in an empty test profile.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { begin, emptyWorkbook, handIn, questions, storeDraft, workbookSchema } from '../src/workbook.ts'

const courses = ['calculus', 'structures', 'accounting', 'physics-lab', 'chinese'].map((id) =>
  JSON.parse(readFileSync(new URL('../../curriculum/' + id + '.json', import.meta.url), 'utf8')),
)
const day = 86400000
const now = Date.now()
let w = emptyWorkbook()
for (const [offset, c] of courses.entries()) {
  const items = [...questions(c).values()].filter((it) => it.key.startsWith('t:'))
  assert.ok(items.length >= 16)
  for (let i = 0; i < 16; i++) {
    const at = now - (112 - 7 * i - offset) * day
    const item = items[i]
    const scope = { course: c.id, version: c.version, lesson: item.lesson }
    w.visits.push({ ...scope, id: crypto.randomUUID(), at, section: 'concept' })
    w.notes.push({
      ...scope, id: crypto.randomUUID(), at: at + 5000, star: i % 4 === 0,
      body: c.id + ' 第 ' + (i + 1) + ' 周，先复习适用条件。',
    })
    const d = begin(c, [item], item.name, 'review')
    d.at = d.started = at + 10000
    if (item.task.options) d.items[0].pick = i % item.task.options.length
    d.items[0].answer = '第 ' + (i + 1) + ' 周的作答依据'
    w = handIn(storeDraft(w, d), c, d, at + 60000)
  }
}
const c = courses[0]
const bank = questions(c)
const draft = begin(c, [bank.get('t:12.3'), bank.get('v:12.3')], '期末前的端点核对', 'mix')
draft.at = draft.started = now - 3600000
draft.index = 1
draft.items[0].pick = 0
draft.items[0].answer = '前一道要分别代入两个端点。'
draft.items[1].answer = '这一题先看变量替换。'
process.stdout.write(JSON.stringify(workbookSchema.parse(storeDraft(w, draft))))
