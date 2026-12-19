import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  subjects,
  units,
  matching,
  questions,
  chapterId,
  paperFor,
  consult,
  emptyHand,
  putPaper,
  finish,
  handSchema,
  joinHand,
  removePaper,
  graded,
  numberValue,
  reviewText,
  mistakes,
} from '../src/hand.ts'

test('authored handbook has unique standalone sources, independent questions and two simulation paths', () => {
  assert.equal(subjects.length, 12)
  assert.equal(units.size, 76)
  assert.equal(questions.size, 228)
  const seen = new Set()
  for (const b of subjects) {
    assert.equal(
      b.sections.reduce((s, x) => s + x.size, 0),
      b.chapters.length,
    )
    assert.ok(b.ref.length && b.ref.every((x) => new URL(x.url).protocol === 'https:'))
    const all = b.chapters.map((x) => x.id)
    const mid = paperFor(b, 'middle', all).rows.map((r) => r.id)
    const final = paperFor(b, 'final', all).rows
    assert.equal(mid.length, all.length)
    assert.ok(final.length > all.length && final.every((r) => !mid.includes(r.id)))
    for (const c of b.chapters) {
      for (const v of [c.topic, c.idea, c.rule, c.example, c.trap]) assert.ok(v.trim())
      assert.equal(c.questions.length, 3)
      for (const q of c.questions) {
        assert.equal(chapterId(q.id), c.id)
        assert.ok(
          !seen.has(q.prompt) && q.answer && q.why && !/上题|上述|同样序列/.test(q.prompt),
          q.prompt,
        )
        seen.add(q.prompt)
      }
    }
  }
  for (const s of ['线代公式表', '高数期中试卷', '偏导', '基础会计', '史料', '栈'])
    assert.ok(matching(s).length)
})
test('previews never grade blanks or prose as objective, no untrusted arithmetic evaluation', () => {
  for (const [a, ok] of [
    ['−3', -3],
    ['1/6', 1 / 6],
    ['１.５', 1.5],
    ['', null],
    ['0/0', null],
    ['1-2', null],
    ['Math.PI', null],
    ['三', null],
  ])
    assert.equal(numberValue(a), ok)
  assert.equal(graded({ reply: '', answer: '0' }), 'skip')
  assert.equal(graded({ reply: '一', answer: '1', self: '' }), 'open')
  assert.equal(graded({ reply: '0.5', answer: '1/2' }), 'pass')
})
test('references consulting one chapter only, immutable answer snapshots, retry and deletion survive merge', () => {
  const b = subjects[1]
  const x = paperFor(
    b,
    'final',
    b.chapters.map((u) => u.id),
  )
  assert.equal(finish(x), x)
  const h = consult(putPaper(emptyHand(), x), b.chapters[0].id)
  const p = h.papers[0]
  assert.ok(p.rows[0].help && !p.rows[1].help)
  p.rows[0].reply = '999'
  const y = finish(p)
  assert.equal(y, finish(y))
  const book = putPaper(h, y)
  assert.equal(mistakes(book, b.id).length, 1)
  assert.match(reviewText(y), /999/)
  const removed = removePaper(book, x.id)
  assert.deepEqual(handSchema.parse(joinHand(removed, book)).papers, [])
})

test('conflicting margins and worksheets stay separate on restore even when imported twice', () => {
  const b = subjects[1],
    p = paperFor(b, 'drill', [b.chapters[0].id])
  const marker = { unit: b.chapters[0].id, at: 900, where: 1, text: '思路 A', star: false }
  const a = { ...emptyHand(), marks: [marker], papers: [p] }
  const other = {
    ...a,
    marks: [{ ...marker, text: '思路 B', star: true }],
    papers: [{ ...p, index: 1 }],
  }
  const merged = handSchema.parse(joinHand(a, other))
  assert.deepEqual(merged.marks[0].other, ['思路 B'])
  assert.equal(merged.marks[0].star, true)
  assert.equal(merged.marks[0].text, '思路 A')
  assert.equal(merged.papers[1].recovered, p.id)
  assert.deepEqual(handSchema.parse(joinHand(merged, other)), merged)
  assert.deepEqual(joinHand({ ...emptyHand(), cleared: [marker.unit] }, other).marks, [])
})
