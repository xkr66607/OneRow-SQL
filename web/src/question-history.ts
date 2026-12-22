import type { Item, Workbook } from './workbook.ts'
import type { Syllabus } from './syllabus-types.ts'

export type HistoryKind = 'same' | 'unknown' | 'related' | 'new'
const signature = (s: string) => s.normalize('NFKC').trim().replace(/\s+/gu, ' ')

// A previous course release can move a problem without changing its wording.
// Old drafts only have a key, so we can't promise a fresh question in that case.
export function questionHistory(w: Workbook, c: Syllabus, bank: Map<string, Item>) {
  const exact = new Set<string>(), previous = new Set<string>(), pending = new Set<string>()
  const lessons = new Set<string>()
  for (const sheet of w.sheets) {
    if (sheet.course !== c.id) continue
    for (const r of sheet.results) {
      previous.add(signature(r.question))
      if (sheet.version === c.version) {
        exact.add(r.key)
        if (r.status !== 'skip') lessons.add(r.lesson)
      }
    }
  }
  for (const draft of w.drafts) {
    if (draft.course !== c.id) continue
    for (const r of draft.items) (draft.version === c.version ? exact : pending).add(r.key)
  }
  const kinds = new Map<string, HistoryKind>()
  for (const {key, lesson, task} of bank.values()) {
    const kind = exact.has(key) || previous.has(signature(task.question)) ? 'same'
      : pending.has(key) ? 'unknown' : lessons.has(lesson) ? 'related' : 'new'
    kinds.set(key, kind)
  }
  function fresh(key: string) {
    return kinds.get(key) === 'related' || kinds.get(key) === 'new'
  }
  function counts(items: Item[]) {
    const result = { same: 0, unknown: 0, related: 0, new: 0 }
    for (const item of items) result[kinds.get(item.key) ?? 'unknown']++
    return result
  }
  return { kinds, fresh, counts }
}
