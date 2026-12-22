import type { Entry } from './model.ts'

export function questionCandidate(e: Entry) {
  return (
    !e.archived &&
    !e.local &&
    !e.verify &&
    e.kind === 'note' &&
    e.prompt.length <= 1800 &&
    !!e.prompt.trim() &&
    !e.media &&
    !e.film &&
    !e.lecture &&
    !e.ink &&
    !e.inkReturn &&
    !e.permit &&
    !e.privateRecall &&
    !e.upstream?.length &&
    !e.wrongFor &&
    !e.transfer &&
    !e.phone &&
    !e.restoredFrom
  )
}

export function questionIssue(label: string, body: string) {
  if (!label.trim() || !body.trim()) return '请填写一个公开的课程简称和一道题。'
  if (
    label.length > 24 ||
    body.length > 1800 ||
    /[?？\r\n\u0085\u2028\u2029]/u.test(label) ||
    label.includes(body.trim())
  )
    return '简称会在申请前显示，请去掉题目、答案及隐私信息。'
  const labels =
    /(?:参考答案|正确答案|答案|参考解答|解答|答案解析|解析|解题思路|提示|answer|solution|hint)\s*[:：=]|(?:参考答案|正确答案|答案)(?:为|是)\s*[^什哪？?]|【(?:解析|答案|提示)】/iu
  if (labels.test(body) || labels.test(label)) return '发现答案、解析或提示标记。请删去后只发题面。'
  if (
    (body.match(/^\s*(?:第\s*\d+\s*题|(?:题目?|问题)\s*\d+\s*[:：]|[0-9]+[.、]\s+)/gmu) || [])
      .length > 1
  )
    return '发现多道题的编号。请只保留一道题。'
  return ''
}
export function nearbyDraft(room: string, label: string, body: string) {
  const issue = questionIssue(label, body)
  if (issue) throw Error(issue)
  return { room, label: label.trim(), body: body.trim(), accept: true }
}
export const groupedCode = (s: string) => s.match(/.{1,4}/g)?.join(' ') ?? ''
