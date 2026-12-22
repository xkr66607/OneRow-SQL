import { z } from 'zod'

const identifier = z.uuidv4()
const maybe = z.union([identifier, z.literal('')])
const line = (n: number) => z.string().trim().min(1).max(n)
const tags = z.array(line(24)).max(8)
const participant = z.object({
  id: identifier,
  user: identifier,
  note: identifier,
  major: line(36),
  skills: tags.min(1),
  concept: line(48),
  meaning: line(180),
  boundary: line(160),
})
const pair = z.object({ left: identifier, right: identifier })
export const workshop = z.object({
  topic: maybe,
  question: z.string().max(160),
  needs: tags,
  people: z.array(participant).max(12),
  options: z.array(pair.extend({ reason: line(330) })).max(66),
  paths: z
    .array(
      pair.extend({
        id: identifier,
        user: identifier,
        style: z.enum(['check', 'compare']),
        bridge: line(180),
        limit: line(160),
      }),
    )
    .max(24),
  roles: z
    .array(z.object({ skill: line(24), users: z.array(identifier).max(12), task: maybe }))
    .max(8),
})
export type Workshop = z.infer<typeof workshop>
export type Offer = Workshop['people'][number]
export type Pair = Workshop['options'][number]
type Scope = {
  workshop?: Workshop
  mode: string
  access: string
  discussionOnly?: boolean
  members: Array<{ access: string; user: string }>
  notes: Array<{ id: string; user: string; alumni: boolean }>
  tasks: Array<{ id: string; text: string }>
}
function match(skill: string) {
  return skill.normalize('NFKC').toLowerCase().replace(/\s+/gu, ' ').trim()
}
function backedRole(w: Workshop, b: Scope, role: Workshop['roles'][number]) {
  const selected = w.people
    .filter((p) => p.skills.some((tag) => match(tag) === match(role.skill)))
    .map((p) => p.user)
  if (role.users.length !== selected.length || !selected.every((u) => role.users.includes(u)))
    return false
  if (!role.task) return true
  return b.tasks.some(
    (t) =>
      t.id === role.task &&
      t.text.endsWith(role.skill) &&
      /^跨科核对 · (?:第 \d+ 轮 · )?$/u.test(t.text.slice(0, -role.skill.length)),
  )
}
export function scopedWorkshop(b: Scope) {
  const w = b.workshop
  if (!w) return true
  if (b.mode !== 'room' || b.discussionOnly || b.access === 'read') return false
  if (!w.topic)
    return (
      !w.question &&
      !w.needs.length &&
      !w.people.length &&
      !w.options.length &&
      !w.paths.length &&
      !w.roles.length
    )
  if (!w.question.trim() || !w.needs.length || w.roles.length !== w.needs.length) return false
  const writers = new Set(b.members.filter((m) => m.access !== 'read').map((m) => m.user))
  const ids = new Set(w.people.map((p) => p.id))
  const people = new Set(w.people.map((p) => p.user))
  return (
    ids.size === w.people.length &&
    people.size === w.people.length &&
    w.people.every(
      (p) =>
        writers.has(p.user) &&
        b.notes.some((n) => n.id === p.note && n.user === p.user && !n.alumni),
    ) &&
    w.options.every((o) => o.left !== o.right && ids.has(o.left) && ids.has(o.right)) &&
    w.paths.every(
      (p) => writers.has(p.user) && w.options.some((o) => o.left === p.left && o.right === p.right),
    ) &&
    w.roles.every((role, index) => role.skill === w.needs[index] && backedRole(w, b, role))
  )
}
