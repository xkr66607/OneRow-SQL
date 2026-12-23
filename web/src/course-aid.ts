import { z } from 'zod'
import type { Answer, Sitting, Workbook } from './workbook.ts'

const labels = {
  hint: '点开本题提示',
  lesson: '从本题回看讲义',
  transcript: '展开听力文字稿',
  repeat: '同题已出解析，按重做记录',
  legacy: '早期记录未区分求助方式',
} as const
type Source = keyof typeof labels
const sources = Object.keys(labels) as [Source, ...Source[]]

export const supportSchema = z.object({
  sources: z.array(z.enum(sources)).max(sources.length),
  at: z.int().min(0).max(8_640_000_000_000_000),
  use: z.enum(['', 'yes', 'no']),
})
type Support = z.infer<typeof supportSchema>
type Choice = Sitting['items'][number]
type Evidence = Pick<Choice, 'help' | 'support'>

function aids(a: Evidence): Source[] {
  if (a.support?.sources.length) return a.support.sources
  return a.help && a.support?.use !== 'yes' ? ['legacy'] : []
}

export function helpedBy(a: Choice, action: Exclude<Source, 'legacy'>): Choice {
  const support: Support = {
    at: a.support?.at ?? 0,
    use: a.support?.use ?? '',
    sources: [...new Set([...aids(a), action])],
  }
  return { ...a, help: true, support }
}

// Do not undo a recorded hint when an earlier copy is saved, paused or handed in.
export function keepCourseHelp(a: Choice, old?: Choice): Choice {
  if (!old?.help || a.key !== old.key) return a
  const sources = [...new Set([...aids(old), ...aids(a)])]
  if (sources.length === 1 && sources[0] === 'legacy' && !a.support) return { ...a, help: true }
  return { ...a, help: true, support: { at: 0, use: '', ...a.support, sources } }
}

export function courseReadings(w: Workbook, d: Sitting) {
  const byLesson = new Map<string, number>()
  for (const v of w.visits) {
    if (v.course !== d.course || v.version !== d.version) continue
    const at = Math.max(v.at, v.alsoReadAt ?? 0)
    if (at >= d.started) byLesson.set(v.lesson, Math.max(at, byLesson.get(v.lesson) ?? 0))
  }
  return byLesson
}

export function readingChoice(a: Choice, at: number) {
  return a.support?.at === at ? a.support.use : ''
}

export function declareReading(a: Choice, at: number, use: Support['use']): Choice {
  if (!at || a.help) return a
  return { ...a, support: { sources: [], at, use } }
}

// Both guest and signed-in reading positions can contribute. The explanation is
// frozen only on submission, never by opening a lecture or by a later visit.
export function submittedEvidence(a: Choice, old: Choice, at: number, shown: boolean): Evidence {
  const draft = keepCourseHelp(a, old)
  const item = shown ? helpedBy(draft, 'repeat') : draft
  if (!at) return item.support?.sources.length
    ? { help: true, support: { at: 0, use: '', sources: item.support.sources } }
    : { help: item.help }
  const use = readingChoice(item, at)
  return { help: item.help || use === 'yes', support: { sources: aids(item), at, use } }
}

export function repeatOnly(r: Answer) {
  return r.support?.sources.join() === 'repeat' && r.support.use !== 'yes'
}

export function uncertainEvidence(r: Answer) {
  return !r.help && !!r.support?.at && r.support.use !== 'no'
}

export function independentByReport(r: Answer) {
  return !r.help && !!r.support?.at && r.support.use === 'no'
}

export function evidenceNote(r: Evidence) {
  const list: string[] = aids(r).map((s) => labels[s])
  if (r.support?.at && !r.support.sources.includes('lesson')) {
    const opinion = r.support.use === 'yes' ? '本人确认参考' :
      r.support.use === 'no' ? '本人说明未参考' : '关联未确认'
    list.push('期间读过本节，' + opinion)
  }
  return list.join(' · ')
}
