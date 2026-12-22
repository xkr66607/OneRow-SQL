import assert from 'node:assert/strict'
import { readFileSync, readdirSync } from 'node:fs'
import { test } from 'node:test'
import { powerSpans } from '../src/course-powers.ts'

test('power ranges preserve offsets including a preceding emoji and the typed marker', () => {
  const raw = '📌 ∫₀^∞ e^(−2t)dt，aᵢ^kᵢ，0.6^|k|，K^α，e^0.909'
  const marks = powerSpans('calculus', raw)
  assert.deepEqual(
    marks.map(({ start, end }) => raw.slice(start, end)),
    ['^∞', '^(−2t)', '^kᵢ', '^|k|', '^α', '^0.909'],
  )
  assert.equal(raw.indexOf('^'), marks[0].start)
  assert.deepEqual(powerSpans('programming', 'a^n, b^(m+n), r^2'), [])
  assert.deepEqual(powerSpans('calculus', '缺括号 x^(1+n，注释 ^，x^<img>'), [])
})

test('each authored caret is accounted for and programming XOR stays literal', () => {
  const dir = new URL('../../curriculum/', import.meta.url)
  let touched = 0
  for (const filename of readdirSync(dir).filter(
    (f) => f.endsWith('.json') && f !== 'index.json',
  )) {
    const course = filename.slice(0, -5)
    const raw = readFileSync(new URL(filename, dir), 'utf8')
    const marks = powerSpans(course, raw)
    const literal = course === 'programming' ? [] : [...raw.matchAll(/\^/g)].map((m) => m.index)
    assert.deepEqual(
      marks.map((m) => m.start),
      literal,
      filename,
    )
    touched += marks.length
  }
  assert.ok(touched > 200)
})
