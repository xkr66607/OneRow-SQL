import { allowed, fresh, id, limit, option, requireThat, text, uuid } from './records.mjs'

// Nothing in this extension belongs to the public member list or a personal library.
// While active it lives inside the sealed room revision. Links have no copied source text.
export const disciplineActions = new Set([
  'frameProblem',
  'offerSkill',
  'withdrawSkill',
  'linkFields',
  'unlinkFields',
  'openRoles',
])
const blank = () => ({ topic: '', question: '', needs: [], people: [], paths: [], jobs: [] })
const key = (value) => value.normalize('NFKC').toLowerCase().replace(/\s+/gu, ' ').trim()
function tags(value) {
  const seen = new Set(),
    values = []
  for (const chunk of text(value, 220).split(/[，,；;、]/u)) {
    if (!chunk.trim()) continue
    const tag = text(chunk, 24)
    const normalized = key(tag)
    if (seen.has(normalized)) continue
    requireThat(normalized.length > 0)
    seen.add(normalized)
    values.push(tag)
  }
  requireThat(values.length >= 1 && values.length <= 8)
  return values
}
function drop(w, where, author = '') {
  const removed = new Set(w.people.filter(where).map((p) => p.id))
  w.people = w.people.filter((p) => !removed.has(p.id))
  w.paths = w.paths.filter(
    (x) => x.user !== author && !removed.has(x.left) && !removed.has(x.right),
  )
}
export function forgetMember(c, user) {
  if (c.workshop) drop(c.workshop, (p) => p.user === user, user)
}
export function forgetMaterial(c, note) {
  if (c.workshop) drop(c.workshop, (p) => p.note === note)
}
const has = (person, skill) => person.skills.some((s) => key(s) === key(skill))
function pairs(w, notes) {
  const byId = new Map(notes.map((n) => [n.id, n]))
  const suggestions = []
  for (const [i, a] of w.people.entries()) {
    for (const b of w.people.slice(i + 1)) {
      const left = byId.get(a.note),
        right = byId.get(b.note)
      if (!left || !right) continue
      const common = a.skills.filter((s) => has(b, s))
      const shared = left.row === right.row
      const different = key(a.major) !== key(b.major)
      const covered = w.needs.filter((s) => has(a, s) || has(b, s))
      const detail = []
      if (shared) detail.push('同看第 ' + left.row + ' 段')
      else detail.push('第 ' + left.row + '、' + right.row + ' 段互证待查')
      if (common.length) detail.push('都选了' + common.join('、'))
      if (covered.length) detail.push('合计覆盖 ' + covered.length + ' 项需求')
      suggestions.push({
        left: a.id,
        right: b.id,
        reason: detail.join(' · '),
        // Prefer a cross-field comparison, then an anchor and complementary self-reported skills.
        score: (different ? 32 : 0) + (shared ? 12 : 0) + covered.length + (common.length ? 1 : 0),
      })
    }
  }
  return suggestions
    .sort((a, b) => b.score - a.score)
    .map(({ left, right, reason }) => ({ left, right, reason }))
}
export function workshopView(c, members, access) {
  if (c.mode !== 'room' || c.discussionOnly || access === 'read') return undefined
  const w = c.workshop || blank()
  // Recheck author, membership, annotation and version even on read; never return dangling links.
  const writers = new Set(members.filter((m) => m.access !== 'read').map((m) => m.user))
  const people = w.people.filter(
    (p) =>
      writers.has(p.user) && c.notes.some((n) => n.id === p.note && n.user === p.user && !n.alumni),
  )
  const options = pairs({ ...w, people }, c.notes)
  const paths = w.paths.filter(
    (x) => writers.has(x.user) && options.some((o) => o.left === x.left && o.right === x.right),
  )
  const roles = w.needs.map((skill) => {
    const job = w.jobs.find((j) => key(j.skill) === key(skill))
    return {
      skill,
      users: people.filter((p) => has(p, skill)).map((p) => p.user),
      task: job && c.tasks.some((t) => t.id === job.task) ? job.task : '',
    }
  })
  return { topic: w.topic, question: w.question, needs: w.needs, people, options, paths, roles }
}

// Only called through the room's writer, mode, expiry and revision checks.
export function editWorkshop(c, b, user, owner) {
  const w = c.workshop || blank()
  fresh(b.topic === w.topic)
  if (b.action === 'frameProblem') {
    allowed(owner && b.accept === true)
    const question = text(b.question, 160)
    const needs = tags(b.needs)
    if (w.question === question && JSON.stringify(w.needs) === JSON.stringify(needs)) return
    // A new problem needs fresh consent. Explicitly published room jobs keep their own life cycle.
    c.workshop = { ...blank(), topic: id(), question, needs, round: (w.round || 0) + 1 }
    return
  }
  fresh(!!w.topic)
  switch (b.action) {
    case 'offerSkill': {
      const note = c.notes.find((n) => n.id === uuid(b.note))
      allowed(b.accept === true && note && note.user === user && !note.alumni)
      const offer = {
        id: id(),
        user,
        note: note.id,
        major: text(b.major, 36),
        skills: tags(b.skills),
        concept: text(b.concept, 48),
        meaning: text(b.meaning, 180),
        boundary: text(b.boundary, 160),
      }
      drop(w, (p) => p.user === user)
      w.people.push(offer)
      break
    }
    case 'withdrawSkill': {
      const material = w.people.find((p) => p.id === uuid(b.id))
      allowed(material?.user === user)
      drop(w, (p) => p.user === user)
      break
    }
    case 'linkFields': {
      allowed(b.accept === true)
      const style = option(b.style, ['compare', 'check'])
      const left = uuid(b.left),
        right = uuid(b.right)
      fresh(pairs(w, c.notes).some((p) => p.left === left && p.right === right))
      limit(w.paths.length < 24)
      fresh(
        !w.paths.some(
          (p) => p.left === left && p.right === right && p.style === style && p.user === user,
        ),
      )
      w.paths.push({
        id: id(),
        user,
        style,
        left,
        right,
        bridge: text(b.bridge, 180),
        limit: text(b.limit, 160),
      })
      break
    }
    case 'unlinkFields': {
      const target = w.paths.find((p) => p.id === uuid(b.id))
      allowed(target && (target.user === user || owner))
      w.paths = w.paths.filter((p) => p !== target)
      break
    }
    case 'openRoles': {
      allowed(owner && b.accept === true)
      fresh(w.paths.length > 0)
      const next = w.needs.filter((skill) => !w.jobs.some((j) => key(j.skill) === key(skill)))
      fresh(next.length > 0)
      limit(next.length + c.tasks.length <= 64)
      for (const skill of next) {
        const task = id()
        w.jobs.push({ skill, task })
        // Only owner-defined needs enter the ordinary task list. No profile, annotation,
        // suggestion, author or link becomes public through job creation.
        const prefix = w.round > 1 ? '跨科核对 · 第 ' + w.round + ' 轮 · ' : '跨科核对 · '
        c.tasks.push({ id: task, text: prefix + skill, user: '', alias: '', done: false })
      }
      break
    }
    default:
      requireThat(false)
  }
}
