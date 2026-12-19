import { z } from 'zod'

const millis = z.number().int().min(0).max(8640000000000000)
export const pauses = z
  .array(
    z.object({
      at: millis,
      reason: z.enum(['主动暂停', '切到后台', '麦克风中断', '录制意外结束']),
    }),
  )
  .max(500)
export type Gaps = z.infer<typeof pauses>
export const topics = [
  '疑问',
  '老师明确要求',
  '任务',
  '自己的推测',
  '私人想法',
  '板书',
  '手写',
] as const
export type Topic = (typeof topics)[number]
export const lectureMark = z.object({
  session: z.string().uuid(),
  at: millis,
  topic: z.enum(topics),
  speaker: z.string().max(48),
  part: z.number().int().min(0).max(500),
  verified: z
    .array(z.object({ start: millis, end: millis, text: z.string().max(1200) }))
    .max(600)
    .optional(),
  clip: z.object({ start: millis, end: millis }).optional(),
  peer: z.string().uuid().optional(),
  side: z.boolean().optional(),
  chapter: z.string().max(64).optional(),
})
export type LectureMark = z.infer<typeof lectureMark>

// A mark exactly on a pause belongs to the side on which the student pressed it.
export function bounds(
  at: number,
  end: number,
  stops: Gaps = [],
  part?: number,
  custom?: { start: number; end: number },
) {
  const t = Math.max(0, Math.min(end, at))
  const points = stops
    .map((v) => v.at)
    .filter((k) => k >= 0 && k <= end)
    .sort((a, b) => a - b)
  const left = Math.max(0, ...points.filter((p, i) => p < t || (p === t && i < (part ?? 0))))
  const right = Math.min(end, ...points.filter((p, i) => p > t || (p === t && i >= (part ?? 0))))
  const local = { start: Math.max(left, t - 60000), end: Math.min(right, t + 30000) }
  const ok =
    custom &&
    custom.start >= left &&
    custom.start <= t &&
    custom.end >= t &&
    custom.end <= right &&
    custom.end > custom.start &&
    custom.end - custom.start <= 600000
  return { left, right, ...(ok ? custom : local) }
}
export function lastMinutes<T extends { lecture?: LectureMark }>(rows: T[], at: number) {
  return rows.filter(
    (v) => v.lecture && v.lecture.at >= at - 300000 && v.lecture.at <= at && !v.lecture.side,
  )
}
