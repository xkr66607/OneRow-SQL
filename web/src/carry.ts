import { emptyWorkbook, workbookSchema, type Workbook } from './workbook.ts'

const fields = ['visits', 'notes', 'drafts', 'sheets', 'ratings', 'dates', 'issues'] as const
export function carryChoices(w: Workbook) {
  return [...new Set(fields.flatMap((f) => w[f].map((x) => x.course)))]
}
export function occupied(target: Workbook, source: Workbook) {
  const substantive = carryChoices({ ...source, visits: [] })
  return [
    ...new Set([
      ...carryChoices({ ...target, visits: [] }),
      ...target.visits.map((v) => v.course).filter((c) => !substantive.includes(c)),
    ]),
  ]
}
export function pickCarry(w: Workbook, course: string) {
  const part = emptyWorkbook()
  for (const f of fields) Object.assign(part, { [f]: w[f].filter((x) => x.course === course) })
  const ids = new Set(part.sheets.map((x) => x.id))
  part.ratings = part.ratings.filter((r) => ids.has(r.sheet))
  return workbookSchema.parse(part)
}
export function carryCourse(target: Workbook, source: Workbook, course: string) {
  if (!course || !carryChoices(source).includes(course)) throw Error('本机进度已变化，请重新预览。')
  if (occupied(target, source).includes(course))
    throw Error('账号库已有这门课的学习记录，未覆盖已有进度。')
  const part = pickCarry(source, course)
  // Keep the account's reading position. For identical versions and sections, retain
  // the guest's later visit as context too. Never mark an entire paper as assisted.
  const scope = (v: Workbook['visits'][number]) => JSON.stringify([v.version, v.lesson])
  const recent = new Map<string, number>()
  for (const v of part.visits) {
    recent.set(scope(v), Math.max(recent.get(scope(v)) ?? 0, v.at, v.alsoReadAt ?? 0))
  }
  const seen = new Set<string>()
  const visits = target.visits.map((v) => {
    if (v.course !== course) return v
    seen.add(scope(v))
    const at = recent.get(scope(v)) ?? 0
    return at > Math.max(v.at, v.alsoReadAt ?? 0) ? { ...v, alsoReadAt: at } : v
  })
  part.visits = part.visits.filter((v) => !seen.has(scope(v)))
  const next = { ...target, visits }
  const ids = new Set(fields.flatMap((f) => target[f].map((r) => r.id.toLowerCase())))
  for (const f of fields) {
    if (part[f].some((r) => ids.has(r.id.toLowerCase())))
      throw Error('有相同编号的记录，已停止带入。')
    Object.assign(next, { [f]: [...next[f], ...part[f]].sort((a, b) => b.at - a.at) })
  }
  return workbookSchema.parse(next)
}
