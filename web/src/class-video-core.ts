import { z } from 'zod'

export const VIDEO_LIMIT = 120 * 60000
export const VIDEO_RESERVE = 24 * 1024 ** 2
export const VIDEO_RATE = 1_350_000
export const AUDIO_RATE = 64000
const ms = z.int().min(0).max(86400000)
const id = z.uuid()
const clipSchema = z.object({
  id,
  mime: z.string().startsWith('video/').max(160),
  audio: z.boolean(),
  offset: ms,
  duration: ms,
  chunks: z.int().min(0),
  bytes: z.int().min(0),
  reason: z.string().max(160),
})
const regionSchema = z
  .object({
    x: z.number().min(0).max(1),
    y: z.number().min(0).max(1),
    w: z.number().positive().max(1),
    h: z.number().positive().max(1),
  })
  .refine((r) => r.x + r.w <= 1.001 && r.y + r.h <= 1.001)
const pointSchema = z.object({
  id,
  part: id,
  at: ms,
  topic: z.enum(['疑问', '重点', '作业', '画面变化', '补记']),
  page: z.int().min(0).max(9999),
  note: z.string().max(600),
  board: z.string().max(3000),
  caption: z.string().max(5000),
  frame: ms,
  box: regionSchema.optional(),
  start: ms.optional(),
  end: ms.optional(),
  muted: z.boolean(),
  entries: z.array(id).max(80),
})
export const classSchema = z
  .object({
    id,
    rev: z.int().min(0),
    title: z.string().min(1).max(48),
    created: z.int().positive(),
    done: z.boolean(),
    parts: z.array(clipSchema).max(500),
    marks: z.array(pointSchema).max(500),
  })
  .refine((v) => {
    const partIds = new Set(v.parts.map((p) => p.id))
    return (
      partIds.size === v.parts.length &&
      new Set(v.marks.map((x) => x.id)).size === v.marks.length &&
      v.marks.every((m) => partIds.has(m.part)) &&
      v.parts.every(
        (p, i) => p.offset === (i ? v.parts[i - 1].offset + v.parts[i - 1].duration : 0),
      )
    )
  })
export type ClassVideo = z.infer<typeof classSchema>
export type VideoPart = z.infer<typeof clipSchema>
export type VideoPoint = z.infer<typeof pointSchema>
export type Topic = VideoPoint['topic']
export function freshVideo(course: string): ClassVideo {
  return {
    id: crypto.randomUUID(),
    rev: 0,
    title: course.trim().slice(0, 48) || '课堂录像',
    created: Date.now(),
    done: false,
    parts: [],
    marks: [],
  }
}
export function newPoint(
  part: string,
  at: number,
  topic: Topic,
  page: number,
  note: string,
): VideoPoint {
  return {
    id: crypto.randomUUID(),
    part,
    at,
    topic,
    page,
    note: note.trim().slice(0, 600),
    frame: at,
    board: '',
    caption: '',
    muted: false,
    entries: [],
  }
}
export function videoDuration(v: ClassVideo) {
  return v.parts.reduce((n, p) => n + p.duration, 0)
}
// Offsets are cumulative active times. A point's window cannot cross a pause,
// including one followed by a new part that starts at the same timestamp.
export function clipRange(point: Pick<VideoPoint, 'at' | 'start' | 'end'>, duration: number) {
  const center = Math.min(point.at, duration)
  const end = Math.max(1, Math.min(duration, point.end ?? center + 30000))
  const start = Math.max(0, Math.min(end - 1, point.start ?? center - 60000))
  return { start, end }
}
export function timeLeft(available: number | undefined, elapsed: number, audio: boolean) {
  const cap = Math.max(0, VIDEO_LIMIT - elapsed)
  if (available === undefined) return cap
  const bySpace = Math.floor(
    ((available - VIDEO_RESERVE) * 8000) / (VIDEO_RATE + (audio ? AUDIO_RATE : 0)),
  )
  return Math.max(0, Math.min(cap, bySpace))
}
// A significant, widespread change is a candidate for review. Never turn this
// into a factual claim about what was written, said or understood.
export function sceneChanged(a: Uint8Array, b: Uint8Array) {
  if (!a.length || a.length !== b.length) return false
  let count = 0
  for (let i = 0; i < a.length; i++) if (Math.abs(a[i] - b[i]) > 36) count++
  return count / a.length >= 0.16
}
export function boardContrast(a: Uint8Array) {
  let low = 255,
    high = 0,
    edges = 0
  for (let i = 0; i < a.length; i++) {
    low = Math.min(low, a[i])
    high = Math.max(high, a[i])
    if (i > 0 && Math.abs(a[i] - a[i - 1]) > 18) edges++
  }
  return high - low >= 40 && edges > a.length * 0.015
}
