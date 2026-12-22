import test from 'node:test'
import assert from 'node:assert/strict'
import {
  boardContrast,
  classSchema,
  clipRange,
  freshVideo,
  newPoint,
  sceneChanged,
  timeLeft,
  videoDuration,
  VIDEO_LIMIT,
  VIDEO_RESERVE,
} from '../src/class-video-core.ts'

test('recording positions are local to the part after a pause', () => {
  const session = freshVideo('高数')
  const first = {
    id: crypto.randomUUID(),
    mime: 'video/webm',
    audio: false,
    offset: 0,
    duration: 60000,
    chunks: 12,
    bytes: 420,
    reason: '主动暂停',
  }
  const next = { ...first, id: crypto.randomUUID(), offset: first.duration, duration: 9000 }
  const mark = newPoint(next.id, 3500, '疑问', 7, '换元')
  const v = { ...session, parts: [first, next], marks: [mark] }
  assert.equal(videoDuration(classSchema.parse(v)), 69000)
  const box = { x: 0.4, y: 0.3, w: 0.5, h: 0.3 }
  const saved = { ...v, marks: [{ ...mark, box }] }
  assert.deepEqual(classSchema.parse(saved).marks[0].box, box)
  assert.equal(
    classSchema.safeParse({ ...v, marks: [{ ...mark, box: { ...box, w: 0.8 } }] }).success,
    false,
  )
  assert.deepEqual(clipRange(mark, next.duration), { start: 0, end: 9000 })
  assert.equal(classSchema.safeParse({ ...v, parts: [first] }).success, false)
  assert.equal(classSchema.safeParse({ ...v, marks: [mark, mark] }).success, false)
  assert.equal(
    classSchema.safeParse({ ...v, parts: [first, { ...next, offset: 80000 }] }).success,
    false,
  )
})
test('trimmed range respects actual stored duration and end-of-file marks', () => {
  assert.deepEqual(clipRange({ at: 65000 }, 44000), { start: 0, end: 44000 })
  assert.deepEqual(clipRange({ at: 30000 }, 35000), { start: 0, end: 35000 })
  assert.deepEqual(clipRange({ at: 78000 }, 220000), { start: 18000, end: 108000 })
  assert.deepEqual(clipRange({ at: 30000, start: 1200, end: 3200 }, 2000), {
    start: 1200,
    end: 2000,
  })
  assert.deepEqual(clipRange({ at: 65000, start: 62000, end: 71000 }, 44000), {
    start: 43999,
    end: 44000,
  })
})
test('quota never includes storage reserve, and recording has a time cap', () => {
  assert.equal(timeLeft(VIDEO_RESERVE, 0, false), 0)
  assert.equal(timeLeft(undefined, 1000, true), VIDEO_LIMIT - 1000)
  assert.equal(timeLeft(1200, 10, true), 0)
  assert(timeLeft(36e6, 0, true) < timeLeft(36e6, 0, false))
})
test('camera change candidates reject small fluctuations and uniform blur', () => {
  const a = new Uint8Array(80)
  const b = new Uint8Array(80).fill(8)
  const c = Uint8Array.from(a, (_, i) => (i % 3 ? 0 : 255))
  assert(!sceneChanged(a, b))
  assert(sceneChanged(a, c))
  assert(!boardContrast(b))
  assert(boardContrast(c))
})
