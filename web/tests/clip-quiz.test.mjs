import assert from 'node:assert/strict'
import test from 'node:test'
import { dueClipQuestion, endToleranceMs } from '../src/film.ts'
test('end of clip can never precede the question on an early pause tick', () => {
  const n = { id: 'self', question: '几人', end: 10000 }
  const seen = new Set()
  assert.equal(dueClipQuestion([n], seen, 9910, 10000 - endToleranceMs - 1), undefined)
  for (let t = 10000 - endToleranceMs; t <= 10002; t++) {
    assert.equal(dueClipQuestion([n], seen, 9910, t), n)
  }
  seen.add(n.id)
  assert.equal(dueClipQuestion([n], seen, 9910, 10000), undefined)
  const notes = [{ ...n, id: 'other' }, n]
  assert.equal(dueClipQuestion(notes, seen, 9910, 10000, 'self'), n)
  assert.equal(dueClipQuestion(notes, seen, 7600, 10001, 'self'), n)
  assert.equal(dueClipQuestion(notes, seen, 7600, 10001), undefined)
  assert.equal(dueClipQuestion(notes, seen, 12000, 12100, 'self'), undefined)
})
