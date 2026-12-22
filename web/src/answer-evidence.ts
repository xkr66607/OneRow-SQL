import type { Draft, Entry, Attempt } from './model.ts'

export const photoKey = (id: string) => 'answer/' + id
export const canAnswerByPicture = (e: Entry, d: Draft) => e.kind !== 'cloze' || d.variation
export function readyToSend(e: Entry, d: Draft) {
  return !!(d.response.trim() || (canAnswerByPicture(e, d) && d.artwork))
}
export const answerPhotoIds = (e: Entry) =>
  [e.draft, ...e.attempts].flatMap((d) => (d?.artwork ? [d.artwork] : []))
export function hasAnswerPhoto(e: Entry) {
  return !!e.draft?.artwork || e.attempts.some((x) => !!x.artwork)
}

// Keep references out of an encrypted library export as well as account sync.
// Remind the user of missing evidence instead of displaying a blank answer.
export function removePicture<T extends Draft>(d: T): T {
  if (!d.artwork) return d
  return { ...d, artwork: undefined, detached: true }
}
export function textAnswers(e: Entry): Entry {
  return !hasAnswerPhoto(e)
    ? e
    : { ...e, draft: e.draft && removePicture(e.draft), attempts: e.attempts.map(removePicture) }
}

export function captureInitial(d: Draft) {
  return {
    response: d.response,
    why: d.why,
    dictated: !!d.dictated,
    pictured: !!d.artwork,
  }
}
export function inheritHelp(e: Entry, d: Draft): Draft {
  const last = e.draft
  if (!last || last.variation !== d.variation || last.help === 'none') return d
  return {
    ...d,
    help: d.help === 'read' ? 'read' : last.help,
    initialAnswer: last.initialAnswer ?? d.initialAnswer,
  }
}

export const reasons = ['审题', '概念', '先修知识', '计算', '推理', '漏写依据', '其他']
export function mistakeHint(a: Attempt) {
  if (a.variation) return '先核对改动的条件，再检查原来的推理是否还成立。'
  if (a.verdict !== 'retry' || !a.reference) return '先对照原材料，找出第一处拿不准的条件或步骤。'
  const first = Array.from(a.response.trim())
  const other = Array.from(a.reference.trim())
  const at = other.findIndex((c, i) => first[i] !== c)
  const index = at >= 0 ? at : other.length
  return '从第 ' + (index + 1) + ' 个字或符号开始不同。先检查这里，再判断是理解、计算还是抄写问题。'
}
export function trackReason(e: Entry, id: string, mistake: string, takeaway: string) {
  if (e.archived || e.verify || e.attempts.at(-1)?.id !== id || !reasons.includes(mistake))
    throw Error('作答已变，请重新核对这次记录。')
  return {
    ...e,
    attempts: e.attempts.map((a) =>
      a.id === id ? { ...a, mistake, takeaway: takeaway.trim().slice(0, 260) } : a,
    ),
  }
}
