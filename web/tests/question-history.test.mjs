import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { emptyWorkbook, begin, handIn, storeDraft, questions } from '../src/workbook.ts'
import { questionHistory } from '../src/question-history.ts'
import { findLessons } from '../src/syllabus-search.ts'

const c = JSON.parse(readFileSync(new URL('../../curriculum/calculus.json', import.meta.url)))
const directory = JSON.parse(readFileSync(new URL('../../curriculum/directory.json', import.meta.url)))
test('a partly elective lesson is indexed without labelling its whole section optional', () => {
  const hits = findLessons(directory, emptyWorkbook(), '高数一致连续性')
  assert.equal(hits.length, 1)
  assert.match(hits[0].detail, /选读 · 一致连续性/)
  assert.equal(hits[0].path, 'semester/calculus~1.10')
  assert.equal(directory.flatMap(c => c.chapters.flatMap(ch => ch.lessons)).filter(l => l.electivePart).length,35)
})
test('a held or moved question and a previous draft cannot be presented as unseen', () => {
  const bank = questions(c)
  const first = bank.get('t:1.1')
  const transfer = bank.get('v:1.1')
  const once = begin(c,[first],'第一课','single')
  once.items[0].pick = first.task.correct
  const w = handIn(storeDraft(emptyWorkbook(),once),c,once)
  const prior = questionHistory(w,c,bank)
  assert.deepEqual(prior.counts([first,transfer,bank.get('t:1.2')]),{same:1,unknown:0,related:1,new:1})
  const draft = begin(c,[transfer],'以后再做','single')
  const before = storeDraft(w,draft)
  assert.ok(!questionHistory(before,c,bank).fresh('v:1.1'))
  const earlier = structuredClone(before)
  earlier.sheets[0].version = 'earlier'
  earlier.sheets[0].results[0].key = 'b:4:4'
  earlier.sheets[0].results[0].question += '  '
  earlier.drafts[0].version = 'earlier'
  const changed = questionHistory(earlier,c,bank)
  assert.equal(changed.kinds.get('t:1.1'),'same')
  assert.equal(changed.kinds.get('v:1.1'),'unknown')
  assert.ok(!changed.fresh('v:1.1'))
  assert.ok(changed.fresh('t:1.2'))
  earlier.sheets[0].course = earlier.drafts[0].course = 'control'
  assert.ok(questionHistory(earlier,c,bank).fresh('t:1.1'))
  assert.ok(questionHistory(earlier,c,bank).fresh('v:1.1'))
})
