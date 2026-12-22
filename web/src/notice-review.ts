import { dueMs, offset, validDay, type Todo, type Witness, type Proposal } from './term.ts'
import { lessonVersion } from './preclass.ts'
type Slot = { start: number; end: number; date: string; time: string }
function slot(date: string, time: string, minutes: number): Slot {
  const start = dueMs({ date, time })
  return { start, end: start + minutes * 60000, date, time }
}
const overlap = (a: Slot, b: Slot) => a.start < b.end && b.start < a.end

// Compare all proposed weeks, including a meeting that crosses midnight.
// Unchecked changes do not remove the existing slot from the comparison.
export function noticeOverlaps(tasks: Todo[], rows: Proposal[]) {
  const replaced = new Set(rows.filter((r) => r.checked && r.update).map((r) => r.update))
  const active = tasks
    .filter((t) => t.time && !t.closed && !t.done && !replaced.has(t.id))
    .map((t) => ({ ...slot(t.date, t.time, t.minutes), id: t.id, title: t.title }))
  const windows = rows.map((r) => {
    if (
      !validDay(r.date) ||
      !/^([01]\d|2[0-3]):[0-5]\d$/.test(r.time) ||
      !Number.isInteger(r.minutes) ||
      r.minutes < 1 ||
      r.minutes > 1440 ||
      !Number.isInteger(r.repeat) ||
      r.repeat < 1 ||
      r.repeat > 20
    )
      return []
    return Array.from({ length: r.repeat }, (_, n) =>
      slot(offset(r.date, n * 7), r.time, r.minutes),
    )
  })
  return rows.map((r, i) => {
    const matches = new Set<string>()
    for (const w of windows[i]) {
      for (const t of active)
        if (t.id !== r.update && overlap(t, w)) matches.add(t.title + ' · ' + t.date + ' ' + t.time)
      windows.forEach((other, j) => {
        if (j === i) return
        const common = other.find((b) => overlap(w, b))
        if (common)
          matches.add('同一通知第 ' + (j + 1) + ' 项 · ' + common.date + ' ' + common.time)
      })
    }
    return [...matches]
  })
}
const version = 'manual-school-receipt-v1'
const prefix = '本人摘记学校平台状态 · '
export const receiptStates = ['已接收', '待批阅', '已退回', '已撤回', '未提交'] as const
export type ReceiptState = (typeof receiptStates)[number]
const isNote = (b: Witness) =>
  b.type === '其他' &&
  !b.from &&
  b.version === version &&
  receiptStates.some((s) => b.body === prefix + s)
export function receiptView(t: Todo) {
  const notices = t.basis.filter((b) => !isNote(b))
  const note = notices.length ? t.basis.find(isNote) : undefined
  return {
    notices: note ? notices : t.basis,
    note,
    state: note?.body.slice(prefix.length) ?? '',
    outdated: !!note && lessonVersion(t) > note.at,
  }
}
export function setReceipt(t: Todo, state: ReceiptState | '', at = Date.now()): Todo {
  const { notices } = receiptView(t)
  if (state !== '' && (!receiptStates.includes(state) || notices.length >= 40))
    throw Error('不能新增这条回执摘记。原通知保持不变。')
  const basis: Witness[] = state
    ? [...notices, { type: '其他', body: prefix + state, from: '', version, at }]
    : notices
  return { ...t, basis, updated: at }
}
