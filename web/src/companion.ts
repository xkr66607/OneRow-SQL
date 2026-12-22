import { z } from 'zod'
import { courseNames, type Entry, type Library } from './model.ts'

// A private reminder can guide which teaching tool to use. It is never the prompt.
export const styles = {
  steps: { name: '一步一步', cue: '一次只带我核对一个动作，先说明从哪里开始。' },
  contrast: { name: '对照两种情况', cue: '请用两个只改变一个条件的情况引导我比较。' },
  analogy: { name: '生活类比', cue: '请用日常类比引导我，提醒类比适用的范围。' },
}
export type TeachingStyle = keyof typeof styles
export function suggestedStyle(note: string): TeachingStyle {
  if (/类比|比喻|生活(中|里|例)|打比方/.test(note)) return 'analogy'
  if (/反例|对照|比较|两种情况|对比/.test(note)) return 'contrast'
  return 'steps'
}
const row = z.strictObject({
  id: z.string().min(1).max(128),
  version: z.int().positive(),
  revision: z.int().positive(),
  saved: z.int().nonnegative(),
  note: z.string().trim().min(1).max(250),
  allCourses: z.boolean(),
  style: z.enum(['steps', 'contrast', 'analogy']),
})
export type Reminder = z.infer<typeof row>
export const memoryState = z
  .strictObject({
    enabled: z.boolean(),
    stamp: z.int().nonnegative(),
    rows: z.array(row).max(150),
  })
  .refine((x) => new Set(x.rows.map((v) => v.id)).size === x.rows.length)
export type Memory = z.infer<typeof memoryState>
export const emptyMemory = (): Memory => ({ enabled: false, stamp: 0, rows: [] })
export const canRemember = (e: Entry) =>
  !e.local &&
  !e.archived &&
  !e.verify &&
  !e.restoredFrom &&
  !e.upstream?.length &&
  !e.phone &&
  !e.lecture &&
  !e.film &&
  !e.inkReturn &&
  !e.attempts.at(-1)?.dispute &&
  e.kind !== 'cover' &&
  e.kind !== 'cloze'
const matches = (r: Reminder, e?: Entry) =>
  !!e &&
  canRemember(e) &&
  e.id === r.id &&
  e.version === r.version &&
  (e.sourceRevision ?? 1) === r.revision
export function pruneMemory(m: Memory, old: Library, now: Library): Memory {
  if (!m.rows.length) return m
  const before = new Map(old.entries.map((e) => [e.id, e]))
  const after = new Map(now.entries.map((e) => [e.id, e]))
  const rows = m.rows.filter((r) => {
    const x = before.get(r.id),
      y = after.get(r.id)
    return (
      x &&
      y &&
      matches(r, x) &&
      matches(r, y) &&
      x.created === y.created &&
      x.text === y.text &&
      x.prompt === y.prompt &&
      x.note === y.note &&
      x.course === y.course &&
      JSON.stringify(x.courseLinks ?? []) === JSON.stringify(y.courseLinks ?? [])
    )
  })
  return rows.length === m.rows.length ? m : { ...m, rows, stamp: m.stamp + 1 }
}
export function saveReminder(
  m: Memory,
  e: Entry,
  note: string,
  style: TeachingStyle,
  allCourses = false,
  now = Date.now(),
): Memory {
  if (!m.enabled || !canRemember(e)) throw Error('当前资料未开放记忆。')
  const previous = m.rows.find((v) => v.id === e.id)
  const next = row.parse({
    id: e.id,
    version: e.version,
    revision: e.sourceRevision ?? 1,
    saved: Math.max(now, (previous?.saved ?? 0) + 1),
    note,
    style,
    allCourses,
  })
  const rows = [next, ...m.rows.filter((v) => v.id !== e.id)]
  if (rows.length > 150) throw Error('本机已记住 150 条，请先移除不再适用的内容。')
  return { ...m, rows }
}
export function reminders(m: Memory, lib: Library, target: Entry) {
  if (!m.enabled || !canRemember(target)) return []
  const byId = new Map(lib.entries.map((e) => [e.id, e]))
  const names = new Set(courseNames(target))
  return m.rows
    .flatMap((reminder) => {
      const source = byId.get(reminder.id)
      if (!source || source.id === target.id || !matches(reminder, source)) return []
      const shared = courseNames(source).some((name) => names.has(name))
      return shared || reminder.allCourses ? [{ reminder, source, shared }] : []
    })
    .sort((x, y) => Number(y.shared) - Number(x.shared) || y.reminder.saved - x.reminder.saved)
}
export const withStyle = (question: string, selected?: Reminder) =>
  selected ? question.trim() + '\n讲解方式 · ' + styles[selected.style].cue : question
