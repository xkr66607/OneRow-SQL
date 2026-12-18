import { z } from 'zod'
import { topics, topicOf, topicBy, ownerOf, problem, type Course, type Topic } from './catalog.ts'
const id = z.string().regex(/^[a-z0-9-]{1,64}$/)
const stamp = z.number().int().nonnegative().max(8640000000000000)
const uuid = z.uuid()
const mode = z.enum(['practice', 'recall', 'exam', 'wrong'])
const journal = z.object({
  prediction: z.enum(['none', 'never', 'compare']).default('none'),
  seenCases: z.number().int().min(0).max(3).default(0),
  topic: id,
  step: z.number().int().min(0).max(2),
  note: z.string().max(1800),
  updated: stamp,
  values: z.array(z.number().finite().min(-10000).max(10000)).max(4),
  edition: z.string().max(40),
})
const mark = z.number().int().min(-1).max(2)
const proof = z.object({
  prompt: z.string().max(480),
  selected: z.string().max(480),
  key: z.string().max(480),
  why: z.string().max(960),
})
const record = z.object({
  number: z.number().int().min(0).max(119).default(0),
  proof: proof.nullable().default(null),
  consulted: z.boolean().default(false),
  hinted: z.boolean().default(false),
  id: uuid,
  batch: uuid,
  question: id,
  topic: id,
  edition: z.string().max(40),
  at: stamp,
  day: z.iso.date(),
  mode,
  chosen: mark,
  help: z.boolean(),
  reason: z.string().max(800),
  prompt: z.string().max(640),
  selected: z.string().max(480),
  key: z.string().max(480),
  why: z.string().max(960),
})
const check = z.object({
  question: id,
  edition: z.string().max(40),
  reason: z.string().max(500),
  at: stamp,
})
const range = z.object({ course: id, topics: z.array(id).max(120), source: z.string().max(120) })
const session = z
  .object({
    basis: mark.default(-1),
    consulted: z.boolean().default(false),
    hinted: z.boolean().default(false),
    id: uuid,
    mode,
    title: z.string().max(96),
    ids: z.array(id).min(1).max(120),
    index: z.number().int().nonnegative(),
    started: stamp,
    until: stamp,
    answers: z.array(mark).max(120),
    help: z.array(z.boolean()).max(120),
    reasons: z.array(z.string().max(800)).max(120),
    edition: z.string().max(40),
  })
  .refine(
    (x) =>
      x.ids.length === new Set(x.ids).size &&
      x.index < x.ids.length &&
      [x.answers, x.help, x.reasons].every((a) => a.length === x.ids.length),
    '答卷结构不完整',
  )
export const studySchema = z
  .object({
    cleared: z
      .array(z.object({ topic: id, at: stamp }))
      .max(500)
      .default([]),
    reminders: z
      .array(z.object({ topic: id, after: z.iso.date().nullable() }))
      .max(500)
      .default([]),
    readings: z
      .array(z.object({ topic: id, day: z.iso.date() }))
      .max(500)
      .default([]),
    flags: z.array(check).max(500),
    scopes: z.array(range).max(128),
    left: z.array(id).max(128),
    joined: z.array(id).max(128),
    journals: z.array(journal).max(500),
    records: z.array(record).max(20000),
    session: session.nullable(),
    layout: z.enum(['subjects', 'tasks']),
    removed: z.array(uuid).max(25000),
  })
  .refine(
    (x) =>
      new Set(x.records.map((r) => r.id)).size === x.records.length &&
      new Set(x.journals.map((j) => j.topic)).size === x.journals.length,
    '学习记录编号重复',
  )
export type Study = z.infer<typeof studySchema>
export type Journal = z.infer<typeof journal>
export type Result = z.infer<typeof record>
export type Session = z.infer<typeof session>
export const emptyStudy = (): Study => ({
  cleared: [],
  reminders: [],
  readings: [],
  flags: [],
  scopes: [],
  left: [],
  joined: [],
  journals: [],
  records: [],
  session: null,
  layout: 'subjects',
  removed: [],
})
export const journalOf = (s: Study, t: Topic): Journal =>
  s.journals.find((x) => x.topic === t.id) ?? {
    topic: t.id,
    prediction: 'none',
    seenCases: 0,
    step: 0,
    note: '',
    updated: 0,
    values: [],
    edition: ownerOf(t.id).edition,
  }
export function touch(
  s: Study,
  t: Topic,
  part: Partial<Pick<Journal, 'step' | 'note' | 'values' | 'prediction' | 'seenCases'>>,
  at = Date.now(),
) {
  const old = journalOf(s, t)
  const next = {
    ...old,
    ...part,
    updated: Math.max(old.updated + 1, at, (s.cleared.find((x) => x.topic === t.id)?.at ?? -1) + 1),
  }
  return { ...s, journals: [next, ...s.journals.filter((x) => x.topic !== t.id)] }
}
export function clearReading(s: Study, id: string, at = Date.now()): Study {
  const cut = Math.max(
    at,
    s.cleared.find((x) => x.topic === id)?.at ?? 0,
    s.journals.find((j) => j.topic === id)?.updated ?? 0,
  )
  return {
    ...s,
    journals: s.journals.filter((j) => j.topic !== id),
    cleared: [{ topic: id, at: cut }, ...s.cleared.filter((x) => x.topic !== id)],
  }
}
export const previous = (s: Study) => s.journals.find((x) => topicBy(x.topic))
export const correct = (a: Result) => a.chosen >= 0 && a.selected === a.key
export function reliable(s: Study, a: Result) {
  const q = problem(a.question)
  return (
    !!q &&
    topicOf(q.id)?.id === a.topic &&
    ownerOf(a.topic).edition === a.edition &&
    a.prompt === q.prompt &&
    a.key === q.options[q.answer] &&
    a.selected === (q.options[a.chosen] ?? '') &&
    !s.flags.some((f) => f.question === a.question && f.edition === a.edition)
  )
}
export const answered = (s: Study, id: string) =>
  s.records.filter((x) => x.topic === id && x.chosen >= 0 && reliable(s, x))
export function firstTry(s: Study, id: string) {
  const all = answered(s, id)
  const batch = all.filter((x) => x.batch === all[0]?.batch)
  return batch.find((x) => !correct(x)) ?? batch.find((x) => x.help) ?? batch[0]
}
export function reasoned(a: Result) {
  const b = problem(a.question)?.basis,
    p = a.proof
  return Boolean(
    b &&
    p &&
    p.prompt === b.prompt &&
    p.key === b.options[b.answer] &&
    p.selected === p.key &&
    p.why === b.why,
  )
}
export function reminder(s: Study, id: string, after?: string | null): Study {
  const rest = s.reminders.filter((r) => r.topic !== id)
  return { ...s, reminders: after === undefined ? rest : [{ topic: id, after }, ...rest] }
}
export function independent(s: Study, topic: string) {
  const attempts = answered(s, topic)
  const r = attempts[0]
  return r?.mode === 'recall' &&
    correct(r) &&
    reasoned(r) &&
    !r.help &&
    !r.consulted &&
    !r.hinted &&
    problem(r.question)?.type === 'transfer' &&
    attempts[1] &&
    attempts[1].day < r.day &&
    attempts[1].question !== r.question
    ? r
    : undefined
}
export function evidence(s: Study, t: Topic) {
  const a = firstTry(s, t.id)
  return !a
    ? s.journals.some((j) => j.topic === t.id)
      ? '学习中'
      : '未练习'
    : !correct(a)
      ? '需要补练'
      : a.help
        ? '借助讲义或提示答对'
        : a.mode === 'recall' && !reasoned(a)
          ? '依据待补'
          : independent(s, t.id)?.id === a.id
            ? '隔日独立答对'
            : '本次未用提示答对'
}
export function recalls(s: Study, today: string) {
  return topics.filter((t) => {
    const a = firstTry(s, t.id)
    const pref = s.reminders.find((v) => v.topic === t.id)
    return (
      (!pref || (pref.after !== null && pref.after <= today)) &&
      a &&
      a.day < today &&
      !s.left.includes(ownerOf(t.id).id) &&
      !independent(s, t.id) &&
      pool(s, t, true).length
    )
  })
}
export function wrong(s: Study, course?: Course) {
  const seen = new Set<string>()
  return s.records.filter((a) => {
    if (
      a.chosen < 0 ||
      seen.has(a.question) ||
      !reliable(s, a) ||
      (course && !course.lessons.some((t) => t.id === a.topic))
    )
      return false
    seen.add(a.question)
    return !correct(a)
  })
}
function pool(s: Study, t: Topic, transfer: boolean) {
  const edition = ownerOf(t.id).edition
  return t.questions.filter(
    (q) =>
      (q.type === 'transfer') === transfer &&
      !s.flags.some((f) => f.question === q.id && f.edition === edition),
  )
}
function nextItem(s: Study, t: Topic, transfer: boolean) {
  const attempts = answered(s, t.id)
  const options = pool(s, t, transfer)
  if (!options.length) throw Error('本节可用题目都在待核实列表中。')
  const latest = attempts[0]?.question
  // Least recently seen first, keep the two transfer scenarios distinct.
  return options.slice().sort((a, b) => {
    function last(id: string) {
      return id === latest ? -2 : attempts.findIndex((r) => r.question === id)
    }
    const ix = last(a.id),
      iy = last(b.id)
    if (ix === -1 && iy !== -1) return -1
    if (iy === -1 && ix !== -1) return 1
    if (ix === -2 || iy === -2) return ix === -2 ? 1 : -1
    return iy - ix
  })[0]
}
export function openSession(
  ids: string[],
  kind: Session['mode'],
  title: string,
  minutes = 0,
  now = Date.now(),
): Session {
  if (!ids.length || ids.some((i) => !problem(i)) || minutes < 0)
    throw Error('当前范围还没有可练题目。')
  return session.parse({
    id: crypto.randomUUID(),
    mode: kind,
    title,
    ids,
    index: 0,
    started: now,
    until: minutes ? now + minutes * 60000 : 0,
    answers: ids.map(() => -1),
    help: ids.map(() => false),
    reasons: ids.map(() => ''),
    edition: ownerOf(topicOf(ids[0])!.id).edition,
  })
}
export function consult(s: Study, topics: string[], day: string): Study {
  const seen = [
    ...new Set(topics.filter((id) => s.records.some((r) => r.topic === id && r.chosen >= 0))),
  ]
  const x = s.session
  const viewed = x?.mode === 'recall' && x.ids.some((q) => seen.includes(topicOf(q)?.id ?? ''))
  if (
    !seen.length ||
    ((!viewed || x?.consulted) &&
      seen.every((id) => s.readings.some((r) => r.topic === id && r.day === day)))
  )
    return s
  return {
    ...s,
    readings: [
      ...seen.map((topic) => ({ topic, day })),
      ...s.readings.filter((r) => !seen.includes(r.topic)),
    ],
    session:
      viewed && x
        ? {
            ...x,
            consulted: true,
            help: x.help.map((v, i) => v || seen.includes(topicOf(x.ids[i])?.id ?? '')),
          }
        : x,
  }
}
export function practice(s: Study, t: Topic, transfer = false, today = '') {
  const x = openSession([nextItem(s, t, transfer).id], transfer ? 'recall' : 'practice', t.title)
  if (transfer && s.readings.some((r) => r.topic === t.id && r.day === today)) {
    x.help[0] = true
    x.consulted = true
  }
  return x
}
export type Form = 'chapter' | 'middle' | 'final' | 'wrong'
export function paper(
  s: Study,
  book: Course,
  form: Form,
  included: string[],
  version: 'A' | 'B',
  limit: number,
) {
  const units = book.lessons.filter((t) => included.includes(t.id))
  const p = version === 'A' ? 0 : 1
  const rotate = units.map((t) => t.questions.filter((q) => q.type !== 'transfer'))
  const queues = rotate.map((list) => [
    ...list.filter((_, i) => i % 2 === p),
    ...list.filter((_, i) => i % 2 !== p),
  ])
  const ids: string[] = []
  if (form === 'wrong')
    ids.push(
      ...wrong(s, book)
        .filter((a) => included.includes(a.topic))
        .map((a) => a.question),
    )
  else
    for (let round = 0; round < Math.max(0, ...queues.map((q) => q.length)); round++) {
      // Keep A and B disjoint in exams. Never spend a reserved transfer on an ordinary paper.
      for (let i = 0; i < units.length; i++) {
        const q = form === 'chapter' ? queues[i][round] : rotate[i][2 * round + p]
        if (q && !s.flags.some((f) => f.question === q.id && f.edition === book.edition))
          ids.push(q.id)
      }
    }
  return ids.slice(0, Math.max(0, limit))
}
export function attach(s: Study, x: Session): Study {
  if (!compatible(x) || s.removed.includes(x.id) || s.records.some((r) => r.batch === x.id))
    throw Error('请重新创建一份练习。')
  if (s.session) throw Error('还有未交的练习，已保留原进度。')
  return { ...s, session: x }
}
export function finish(s: Study, sessionId: string, today: string, now = Date.now()): Study {
  const x = s.session
  if (!x || x.id !== sessionId) throw Error('这份练习已处理，请查看记录。')
  const rows = x.ids.map((qid, i): Result => {
    const q = problem(qid),
      topic = topicOf(qid)
    if (!q || !topic || x.edition !== ownerOf(topic.id).edition)
      throw Error('题目版本已变，保留答卷等待核对。')
    const chosen = x.answers[i]
    const b = x.mode === 'recall' ? q.basis : undefined
    const proof = b
      ? {
          prompt: b.prompt,
          selected: b.options[x.basis] ?? '',
          key: b.options[b.answer],
          why: b.why,
        }
      : null
    return {
      number: i,
      proof,
      hinted: x.hinted,
      consulted: x.consulted,
      id: crypto.randomUUID(),
      batch: x.id,
      question: qid,
      topic: topic.id,
      edition: x.edition,
      at: now,
      day: today,
      mode: x.mode,
      chosen,
      help: x.help[i],
      reason: x.reasons[i].trim(),
      prompt: q.prompt,
      selected: q.options[chosen] ?? '',
      key: q.options[q.answer],
      why: q.why,
    }
  })
  return { ...s, session: null, records: [...rows, ...s.records] }
}
export function combine(current: Study, old: Study) {
  const removed = new Set(current.removed)
  const ids = new Set(current.records.map((r) => r.id))
  const batches = new Set(current.records.map((r) => r.batch))
  // A batch is one submitted paper. Never restore half of it on ID collision.
  for (const r of old.records) if (ids.has(r.id) || removed.has(r.id)) batches.add(r.batch)
  const extra = old.records.filter(
    (x) => x.batch !== current.session?.id && !batches.has(x.batch) && !removed.has(x.batch),
  )
  for (const id of old.removed)
    if (!batches.has(id) && !ids.has(id) && current.session?.id !== id) removed.add(id)
  const cutoffs = new Map(current.cleared.map((r) => [r.topic, r.at]))
  for (const r of old.cleared)
    if (!current.journals.some((j) => j.topic === r.topic))
      cutoffs.set(r.topic, Math.max(cutoffs.get(r.topic) ?? 0, r.at))
  const cleared = [...cutoffs].map(([topic, at]) => ({ topic, at }))
  const left = [
    ...new Set([...current.left, ...old.left.filter((id) => !current.joined.includes(id))]),
  ]
  const exist = new Set(current.journals.map((j) => j.topic))
  const journals = [
    ...current.journals,
    ...old.journals.filter(
      (j) =>
        !exist.has(j.topic) &&
        !current.cleared.some((x) => x.topic === j.topic && x.at >= j.updated),
    ),
  ]
  const recover =
    old.session &&
    !current.session &&
    !current.records.some((r) => r.batch === old.session?.id) &&
    !removed.has(old.session.id)
  const readings = [...current.readings, ...old.readings]
    .sort((a, b) => b.day.localeCompare(a.day))
    .filter((r, i, all) => all.findIndex((x) => x.topic === r.topic) === i)
  const reminders = [
    ...current.reminders,
    ...old.reminders.filter((r) => !current.reminders.some((v) => v.topic === r.topic)),
  ]
  return {
    ...current,
    left,
    removed: [...removed],
    cleared,
    reminders,
    readings,
    joined: [
      ...new Set([...current.joined, ...old.joined.filter((id) => !current.left.includes(id))]),
    ],
    flags: [
      ...current.flags,
      ...old.flags.filter(
        (f) =>
          extra.some((r) => r.question === f.question && r.edition === f.edition) &&
          !current.flags.some((x) => x.question === f.question && x.edition === f.edition),
      ),
    ],
    scopes: [
      ...current.scopes,
      ...old.scopes.filter((f) => !current.scopes.some((x) => x.course === f.course)),
    ],
    journals,
    session: recover ? old.session : current.session,
    records: [...current.records, ...extra].sort((a, b) => b.at - a.at),
  }
}

export function compatible(x: Session) {
  const t = topicOf(x.ids[0])
  return (
    !!t &&
    (x.mode !== 'recall' || (x.ids.length === 1 && problem(x.ids[0])?.type === 'transfer')) &&
    x.ids.every(
      (q) =>
        problem(q) &&
        ownerOf(topicOf(q)!.id) === ownerOf(t.id) &&
        ownerOf(t.id).edition === x.edition,
    )
  )
}
export const expired = (x: Session, now = Date.now()) => !!x.until && now >= x.until
export function revise(
  s: Study,
  x: Session,
  patch: Partial<Pick<Session, 'answers' | 'index' | 'reasons' | 'help' | 'basis' | 'hinted'>>,
  now = Date.now(),
) {
  if (s.session?.id !== x.id || !compatible(x) || expired(s.session, now))
    throw Error('答卷已锁定，不能再改动。')
  if (patch.help?.some((v, i) => !v && s.session!.help[i]))
    throw Error('已查看的提示会留在本次记录里。')
  const next = { ...s.session, ...patch }
  if (
    (next.basis !== -1 && next.mode !== 'recall') ||
    (s.session.hinted && !next.hinted) ||
    (next.hinted && !next.help[0])
  )
    throw Error('作答状态不一致。')
  return { ...s, session: session.parse(next) }
}
export function eraseBatch(s: Study, id: string) {
  const records = s.records.filter((r) => r.batch !== id)
  const flags = s.flags.filter((f) =>
    records.some((r) => f.question === r.question && f.edition === r.edition),
  )
  const readings = s.readings.filter((v) => records.some((r) => r.topic === v.topic))
  return {
    ...s,
    records,
    flags,
    readings,
    session: s.session?.id === id ? null : s.session,
    removed: [...new Set([...s.removed, id])],
  }
}
export function join(s: Study, id: string, on: boolean) {
  const joined = s.joined.filter((x) => x !== id),
    left = s.left.filter((x) => x !== id)
  return { ...s, joined: on ? [id, ...joined] : joined, left: on ? left : [id, ...left] }
}
