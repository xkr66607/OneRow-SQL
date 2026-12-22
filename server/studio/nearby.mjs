import { randomInt } from 'node:crypto'
import { allowed, fresh, requireThat, text } from './records.mjs'

// A deliberately narrow wire format: no source metadata, answer, file, entry key or copied record.
export function singleQuestion(b) {
  requireThat(
    Object.keys(b).every((key) => ['action', 'room', 'label', 'body', 'accept'].includes(key)),
  )
  allowed(b.accept === true)
  const title = text(b.label, 24)
  const question = text(b.body, 1800, true)
  const labels =
    /(?:参考答案|正确答案|答案|参考解答|解答|答案解析|解析|解题思路|提示|answer|solution|hint)\s*[:：=]|(?:参考答案|正确答案|答案)(?:为|是)\s*[^什哪？?]|【(?:解析|答案|提示)】/iu
  requireThat(!labels.test(question) && !labels.test(title) && !title.includes(question))
  requireThat(!/[?？\r\n\u0085\u2028\u2029]/u.test(title))
  requireThat(
    (question.match(/^\s*(?:第\s*\d+\s*题|(?:题目?|问题)\s*\d+\s*[:：]|[0-9]+[.、]\s+)/gmu) || [])
      .length < 2,
  )
  return { title, question }
}

// A separate, one-attempt-at-a-time visual check, not proximity detection.
// A code is never an access grant; the owner still grants a specific authenticated account.
export function claimCheck(c, invite, user) {
  c.check = { id: invite, user, number: String(randomInt(100000, 1000000)) }
}
export function waitingCheck(c, v, user, host, name) {
  if (!c.nearby || c.check?.id !== v.id || c.check.user !== user) return v
  return { ...v, mark: c.check.number, title: c.title, alias: name(host), user: host }
}
export function releaseQuestion(c, v, b) {
  allowed(b.accept === true && c.check?.id === v.id && c.check.user === v.guest)
  requireThat(b.mark === c.check.number, 422, 'check')
  fresh(!c.receipt)
  c.receipt = { user: v.guest, invite: v.id, hash: v.key_hash }
  delete c.check
}
export function priorQuestion(c, r, user, hash, name) {
  if (!c.nearby || c.receipt?.user !== user || c.receipt.hash !== hash) return null
  return {
    invite: c.receipt.invite,
    host: r.owner,
    alias: name(r.owner),
    title: c.title,
    mode: 'card',
    nearby: true,
    count: 1,
    access: 'read',
    expires: r.expires,
    copy: r.id,
  }
}
