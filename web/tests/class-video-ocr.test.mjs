import test from 'node:test'
import assert from 'node:assert/strict'
import { scanLines } from '../src/class-video-ocr.ts'

function samples(background, color, heights) {
  const width = 160,
    height = 120
  const pixels = new Uint8Array(width * height).fill(background)
  let y = 4
  for (const size of heights) {
    for (let j = y; j < y + size; j++) for (let i = 8; i < 38; i += 3) pixels[j * width + i] = color
    y += size + 4
  }
  return scanLines(pixels, width, height, 0.5)
}

test('scale down oversized light slides and invert dark boards for OCR only', () => {
  assert.deepEqual(samples(255, 0, [30, 30, 30]), { scale: 0.6, invert: false, lines: 3 })
  assert.deepEqual(samples(45, 217, [30, 30, 30]), { scale: 0.6, invert: true, lines: 3 })
  assert.deepEqual(samples(230, 17, [15, 15, 15]), { scale: 1.2, invert: false, lines: 3 })
})

test('do not treat an underline, a flat wall or a midtone scene as lines of writing', () => {
  assert.deepEqual(samples(240, 0, [2]), { invert: false })
  assert.deepEqual(samples(127, 240, [20, 20, 20]), { invert: false })
  assert.deepEqual(samples(20, 33, [20]), { invert: false })
  assert.deepEqual(samples(240, 0, [4, 8, 30]), { invert: false })
  assert.deepEqual(scanLines(new Uint8Array(), 20, 20, 1), { invert: false })
})
