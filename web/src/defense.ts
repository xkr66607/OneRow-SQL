import type { Dossier, Paragraph } from './dossier.ts'
import { questions } from './evidence.ts'

export type Answer = Dossier['practice'][number]
export const defenseRoles = ['方法评委', '跨专业同学', '组会导师']

export function replyFor(d: Dossier, part: Paragraph, role: string) {
  return d.practice.findLast(
    (x) =>
      x.pending && x.para === part.id && x.role === role && x.question === questions(part, role),
  )
}
export function resumeReply(d: Dossier) {
  return d.practice.findLast(
    (x) =>
      x.pending &&
      defenseRoles.includes(x.role) &&
      d.draft.paragraphs.some(
        (part) => part.id === x.para && x.question === questions(part, x.role),
      ),
  )
}
export function recordReply(
  d: Dossier,
  part: Paragraph,
  role: string,
  patch: Partial<Pick<Answer, 'reply' | 'consulted' | 'retry'>>,
  done = false,
  at = Date.now(),
) {
  const current = d.draft.paragraphs.find((x) => x.id === part.id)
  const question = questions(part, role)
  if (!current || !defenseRoles.includes(role) || question !== questions(current, role))
    throw Error('原段落或追问改变，请重新核对。')
  const old = replyFor(d, part, role)
  const rest = d.practice.filter((x) => x !== old)
  const answer: Answer = {
    para: part.id,
    role,
    question,
    at,
    reply: patch.reply ?? old?.reply ?? '',
    retry: patch.retry ?? old?.retry ?? false,
    consulted: old?.consulted === true || patch.consulted === true,
    pending: !done,
  }
  if (answer.reply.length > 1200 || (done && !answer.reply.trim())) throw Error('请核对回答内容。')
  if (!done && !answer.reply && !answer.consulted && !answer.retry) return rest
  if (rest.length >= 80) throw Error('已保存 80 条回答，请先整理。')
  return [...rest, answer]
}
