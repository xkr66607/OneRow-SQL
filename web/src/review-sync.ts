import { z } from 'zod'
import { recordSchema, type Attempt, type Entry } from './model.ts'

// Only the literal, first-version text exercise has identical grading on both
// clients. The original per-platform extension remains intact on the wire.
const word = z.string().max(2000)
const raw = z.strictObject({ response: word, why: word, dictated: z.boolean() })
const typed = raw
  .extend({
    id: z.uuid(),
    at: z.int().min(0).max(8640000000000000),
    help: z.enum(['none', 'hint', 'read']),
    initial: raw.nullish(),
  })
  .refine((v) => !!v.response.trim() && (!v.initial || v.help !== 'none'))
const date = z.union([z.literal(''), z.iso.date()])
export const sharedReview = z
  .strictObject({
    v: z.literal(1),
    records: z.array(typed).min(1).max(3000),
    wrong: date,
    follow: date,
  })
  .refine((r) => new Set(r.records.map((v) => v.id)).size === r.records.length)
type Review = z.infer<typeof sharedReview>
type Typed = z.infer<typeof typed>

function literal(e: Entry) {
  return (
    e.kind === 'cloze' &&
    !!e.term.trim() &&
    e.text.includes(e.term) &&
    e.version === 1 &&
    !e.archived &&
    !e.verify &&
    !e.local &&
    !e.media &&
    !e.ink &&
    !e.film &&
    !e.lecture &&
    !e.phone &&
    !e.restoredFrom &&
    !e.upstream?.length &&
    !e.revisions.length &&
    !e.transfer &&
    !e.draft
  )
}

function one(a: Attempt): Typed {
  const first = a.initialAnswer
  return {
    response: a.response,
    why: a.why,
    dictated: !!a.dictated,
    id: a.id,
    at: a.at,
    help: a.help,
    initial: first ? { response: first.response, why: first.why, dictated: first.dictated } : null,
  }
}
function mark(e: Entry, a: Typed) {
  return a.response.trim() === e.term.trim() ? 'pass' : 'retry'
}
function earliest(...dates: string[]) {
  return dates.filter(Boolean).sort()[0] ?? ''
}
function ordered(a: { at: number; id: string }, b: { at: number; id: string }) {
  return a.at - b.at || (a.id < b.id ? -1 : a.id === b.id ? 0 : 1)
}

export function exportReview(e: Entry): Review | undefined {
  if (
    !literal(e) ||
    !e.attempts.length ||
    e.attempts.some(
      (a) =>
        a.version !== e.version ||
        a.variation ||
        a.prompt !== e.prompt ||
        a.reference !== e.term ||
        a.artwork ||
        a.detached ||
        a.initialAnswer?.pictured ||
        (a.initialAnswer && a.help === 'none') ||
        !a.response.trim() ||
        a.dispute ||
        a.remarks ||
        a.changed ||
        a.self !== 'open' ||
        a.mistake ||
        a.takeaway ||
        a.verdict !== mark(e, one(a)),
    )
  )
    return
  const check = sharedReview.safeParse({
    v: 1,
    records: e.attempts.map(one),
    wrong: e.due.wrong,
    follow: earliest(e.due.aid, e.due.practice),
  })
  if (check.success) return check.data
}

// Match immutable attempt IDs. A conflict or an edited grade must never be
// interpreted as another correct answer, or overwrite a student's local record.
export function restoreReview(e: Entry, from?: Review | null): Entry {
  if (!from) return e
  // An older client may still have a platform-specific draft or a corrected
  // grade in its own extension. Its records stay local to that platform.
  if (!literal(e) || (e.attempts.length && !exportReview(e))) return e
  const old = new Map(e.attempts.map((a) => [a.id, a]))
  const records = new Map(from.records.map((a) => [a.id, a]))
  for (const a of e.attempts) {
    const match = records.get(a.id)
    if (!match || !exportableMatch(a, match))
      throw Error('同一次作答出现不同记录，请保留本机版并核对。')
  }
  if (
    old.size === records.size &&
    old.size === e.attempts.length &&
    from.records.every((row, i) => e.attempts[i].id === row.id) &&
    from.wrong === e.due.wrong &&
    from.follow === earliest(e.due.aid, e.due.practice)
  )
    return e
  // Single-origin order is evidence too. UUIDs do not order submissions in the same millisecond.
  // Only resolution of two concurrent branches needs a deterministic tie-break.
  const attempts = from.records.map((a): Attempt => {
    if (!a.response.trim() || (a.initial && a.help === 'none'))
      throw Error('跨端作答缺少有效记录。')
    return (
      old.get(a.id) ?? {
        id: a.id,
        at: a.at,
        opened: a.at,
        response: a.response,
        why: a.why,
        help: a.help,
        dictated: a.dictated,
        initialAnswer: a.initial ? { ...a.initial, pictured: false } : undefined,
        version: e.version,
        variation: false,
        prompt: e.prompt,
        reference: e.term,
        verdict: mark(e, a),
        self: 'open',
        remarks: '',
        dispute: '',
        changed: false,
      }
    )
  })
  const wrongFor = from.wrong ? attempts.filter((a) => a.verdict === 'retry').at(-1)?.id : undefined
  if (from.wrong && !wrongFor) throw Error('复习缺少对应的原答。')
  const helped = attempts.some((a) => a.help !== 'none')
  return recordSchema.parse({
    ...e,
    attempts,
    wrongFor,
    due: {
      ...e.due,
      wrong: from.wrong,
      aid: helped ? from.follow : '',
      practice: helped ? '' : from.follow,
    },
  })
}
function exportableMatch(a: Attempt, b: Typed) {
  const x = one(a)
  return (
    x.id === b.id &&
    x.at === b.at &&
    x.help === b.help &&
    x.response === b.response &&
    x.why === b.why &&
    x.dictated === b.dictated &&
    x.initial?.response === b.initial?.response &&
    x.initial?.why === b.initial?.why &&
    x.initial?.dictated === b.initial?.dictated
  )
}

function comparable(e: Entry) {
  return JSON.stringify({
    ...e,
    note: '',
    updated: 0,
    attempts: [],
    wrongFor: undefined,
    due: { ...e.due, wrong: '', aid: '', practice: '' },
  })
}
// A shared baseline and two distinct new answers are required. The user still
// sees both versions and explicitly chooses whether to keep both.
export function combineAnswers(first: string, second: string): Entry | undefined {
  const left = recordSchema.parse(JSON.parse(first))
  const right = recordSchema.parse(JSON.parse(second))
  if (!exportReview(left) || !exportReview(right) || comparable(left) !== comparable(right)) return
  const combined = new Map(left.attempts.map((a) => [a.id, a]))
  for (const a of right.attempts) {
    const old = combined.get(a.id)
    if (old && JSON.stringify(old) !== JSON.stringify(a)) return
    combined.set(a.id, a)
  }
  if (
    combined.size <= Math.max(left.attempts.length, right.attempts.length) ||
    combined.size > 3000
  )
    return
  const attempts = [...combined.values()].sort(ordered)
  const note =
    left.note === right.note
      ? left.note
      : '【笔记 A】\n' + left.note + '\n\n【笔记 B】\n' + right.note
  if (note.length > 8000) return
  const wrong = earliest(left.due.wrong, right.due.wrong)
  const wrongFor = wrong ? attempts.filter((a) => a.verdict === 'retry').at(-1)?.id : undefined
  if (wrong && !wrongFor) return
  return recordSchema.parse({
    ...left,
    attempts,
    note,
    wrongFor,
    updated: Math.max(left.updated, right.updated),
    due: {
      ...left.due,
      wrong,
      aid: earliest(left.due.aid, right.due.aid),
      practice: earliest(left.due.practice, right.due.practice),
    },
  })
}
