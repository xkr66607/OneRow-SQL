import { day, sentences, type Entry, type PrivateCue } from './model.ts'
import { checkWord, type Word } from './retrieval.ts'
import type { Retrieval } from './studio.ts'

export type PrivateTarget = Word & { segment: number }
export type PrivateAction =
  { type: 'help' | 'remove' } | { type: 'answer'; typed: string } | { type: 'date'; due: string }

const allowed = (e: Entry) => e.local && !e.archived && !e.verify && !!e.text.trim()
export const canRecallHere = (e: Entry) => allowed(e) && !e.draft && !e.attempts.at(-1)?.dispute

export function retainPrivate(old: Entry | undefined, e: Entry) {
  const r = e.privateRecall
  return (
    !!r &&
    !!old &&
    allowed(old) &&
    allowed(e) &&
    old.id === e.id &&
    e.version === old.version &&
    e.version === r.version &&
    e.text === old.text &&
    (e.sourceRevision ?? 1) === r.revision &&
    (old.sourceRevision ?? 1) === r.revision
  )
}
export function sameCue(a: PrivateTarget, b: PrivateTarget) {
  return a.segment === b.segment && a.begin === b.begin && a.end === b.end
}
export function privateCues(e: Entry) {
  return retainPrivate(e, e) && canRecallHere(e) ? e.privateRecall!.cues : []
}
export function currentCue(e: Entry, t: PrivateTarget): PrivateCue {
  return (
    privateCues(e).find((c) => sameCue(c, t)) ?? {
      segment: t.segment,
      begin: t.begin,
      end: t.end,
      hint: false,
      due: '',
      log: [],
    }
  )
}
export function practiceState(c: PrivateCue): Retrieval {
  return {
    mode: 'cloze',
    active: 0,
    hint: c.hint,
    revealed: false,
    typed: '',
    cues: [{ begin: c.begin, end: c.end, due: c.due }],
    log: c.log.map((event) => ({ ...event, index: 0, mode: 'cloze' as const })),
  }
}
export function privateLine(e: Entry, t: PrivateTarget) {
  if (!canRecallHere(e) || t.begin < 0 || t.end <= t.begin || t.end - t.begin > 120) return ''
  const text = sentences(e.text)[t.segment]?.text ?? ''
  return t.end <= text.length && text.slice(t.begin, t.end).trim() ? text : ''
}
// There is deliberately no path from this state to a shared Project, transfer or reference.
export function updatePrivate(
  e: Entry,
  target: PrivateTarget,
  action: PrivateAction,
  at = Date.now(),
): Entry {
  const text = privateLine(e, target)
  if (!text) throw Error('原句已变化或暂不可用，请重新选择。')
  const c = currentCue(e, target)
  const cues = privateCues(e).filter((item) => !sameCue(item, target))
  if (action.type === 'answer') {
    const result = checkWord(text, { ...practiceState(c), typed: action.typed }, at)
    const { right, help } = result.log[0]
    cues.unshift({
      ...c,
      due: result.cues[0].due,
      hint: false,
      log: [{ at, help, right }, ...c.log].slice(0, 40),
    })
  } else if (action.type === 'help') {
    cues.unshift({ ...c, hint: true, due: c.due && c.due <= day(at) ? c.due : day(at) })
  } else if (action.type === 'date') {
    if (!c.log.length) throw Error('核对后可以改期。')
    cues.unshift({ ...c, due: action.due })
  }
  if (cues.length > 64) throw Error('这份材料已存 64 项回忆，请先移除一项。')
  return {
    ...e,
    privateRecall: cues.length
      ? { version: e.version, revision: e.sourceRevision ?? 1, cues }
      : undefined,
  }
}
export function privateDue(entries: Entry[], today = day()) {
  const list: { id: string; target: PrivateCue }[] = []
  for (const e of entries) {
    if (!e.privateRecall || !canRecallHere(e)) continue
    for (const c of privateCues(e)) if (c.due && c.due <= today) list.push({ id: e.id, target: c })
  }
  return list.sort(
    (a, b) =>
      a.target.due.localeCompare(b.target.due) ||
      (a.target.log[0]?.at ?? 0) - (b.target.log[0]?.at ?? 0),
  )
}
