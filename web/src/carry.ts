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
  const seen = target.visits.filter((x) => x.course === course)
  part.visits = part.visits.filter(
    (v) => !seen.some((t) => t.version === v.version && t.lesson === v.lesson),
  )
  // A second library might have exposed the lesson while a guest answer was in progress.
  part.drafts = part.drafts.map((d) =>
    seen.some((v) => v.at >= d.started)
      ? { ...d, items: d.items.map((x) => ({ ...x, help: true })) }
      : d,
  )
  const next = { ...target }
  const ids = new Set(fields.flatMap((f) => target[f].map((r) => r.id.toLowerCase())))
  for (const f of fields) {
    if (part[f].some((r) => ids.has(r.id.toLowerCase())))
      throw Error('有相同编号的记录，已停止带入。')
    Object.assign(next, { [f]: [...target[f], ...part[f]].sort((a, b) => b.at - a.at) })
  }
  return workbookSchema.parse(next)
}
