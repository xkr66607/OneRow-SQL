import { z } from 'zod'
import rules from '../../activities/study-actions.json' with { type: 'json' }
import type { Entry, Library } from './model.ts'
import { usableSources, sourceOpen } from './lineage.ts'

// This record owns the student's work, never the source text, AI replies or model credentials.
// All user-facing projections re-resolve the original record in the current account.
const key = z.string().regex(/^[0-9a-f-]{36}$/)
const clock = z.int().nonnegative()
const route = z.enum(['study', 'skill', 'research'])
const method = z.enum(['rebuild', 'explain', 'compare', 'inquire', 'vary', 'prior', 'reflect'])
const piece = z.strictObject({
  method,
  goal: route,
  first: z.string().max(2000),
  second: z.string().max(2000),
  help: z.boolean(),
  at: clock,
  segment: z.int().min(0).max(50000),
  version: z.int().positive(),
  revision: z.int().positive(),
})
const studyPage = z.strictObject({
  id: key,
  version: z.int().positive(),
  revision: z.int().positive(),
  at: clock,
  segment: z.int().min(0).max(50000),
  goal: route,
  budget: z.union([z.literal(3), z.literal(10), z.literal(25)]),
  chosen: method.nullable(),
  paused: z.boolean(),
  skip: z.union([z.literal(''), z.iso.date()]),
  drafts: z.array(piece).max(100),
  rounds: z.array(piece.extend({ gap: z.boolean() })).max(300),
})
export const relations = {
  prior: '先修',
  example: '应用',
  contrast: '对照',
  citation: '引用',
}
const edge = z.strictObject({
  from: key,
  to: key,
  kind: z.enum(['prior', 'example', 'contrast', 'citation']),
  at: clock,
})
export const deskSchema = z
  .strictObject({
    pages: z.array(studyPage).max(10000),
    edges: z.array(edge).max(20000),
  })
  .refine((d) => new Set(d.pages.map((p) => p.id)).size === d.pages.length)
export type Desk = z.infer<typeof deskSchema>
export type Page = z.infer<typeof studyPage>
export type DraftPiece = z.infer<typeof piece>
export type Relation = z.infer<typeof edge>
export type Method = DraftPiece['method']
export type Track = Page['goal']
export const tracks = {
  study: '学知识',
  skill: '练技能',
  research: '做研究',
} as const
export const methods = rules.actions.map((x) => ({
  ...x,
  id: method.parse(x.id),
}))
export function activity(name: string) {
  return methods.find((x) => x.id === name)!
}
export const emptyDesk = (): Desk => ({ pages: [], edges: [] })
export function eligible(lib: Library) {
  const blocked = new Set(lib.blocked)
  const allowed = usableSources(lib.entries, (e) => sourceOpen(e) && !blocked.has(e.id))
  return lib.entries.filter(
    (e) => allowed.has(e.id) && e.draft?.help !== 'none' && !e.attempts.at(-1)?.dispute,
  )
}
export function newPage(e: Entry, at = Date.now()): Page {
  return {
    id: e.id,
    version: e.version,
    revision: e.sourceRevision ?? 1,
    at,
    goal: 'study',
    budget: 10,
    chosen: null,
    paused: false,
    skip: '',
    drafts: [],
    rounds: [],
    segment: 0,
  }
}
export const matches = (p: Pick<Page, 'version' | 'revision'>, e: Entry) =>
  p.version === e.version && p.revision === (e.sourceRevision ?? 1)
export const sameSource = (a: DraftPiece, p: Page) =>
  a.version === p.version && a.revision === p.revision && a.segment === p.segment
export function draftFor(p: Page, m: Method) {
  return p.drafts.find((x) => x.method === m && x.goal === p.goal && sameSource(x, p))
}
export function newPiece(p: Page, m: Method, at = Date.now()): DraftPiece {
  return {
    method: m,
    goal: p.goal,
    version: p.version,
    revision: p.revision,
    segment: p.segment,
    first: '',
    second: '',
    help: false,
    at,
  }
}
export function plan(e: Entry, p: Page, linked: boolean, today: string) {
  if (!matches(p, e)) return null
  const manual = p.chosen
  if (!manual && (p.paused || p.skip === today)) return null
  const rounds = p.rounds.filter((x) => x.goal === p.goal && sameSource(x, p))
  const last = rounds[0]
  const result = e.attempts.at(-1)
  const graded =
    result && result.version === e.version && !result.changed && !result.dispute
      ? result
      : undefined
  const recent = graded && (!last || graded.at > last.at) ? graded : undefined
  const signals = new Set<string>([p.goal])
  if (linked) signals.add('linked')
  if (!recent && last?.gap) signals.add('gap')
  if (recent ? recent.help !== 'none' : last?.help) signals.add('helped')
  if (recent?.verdict === 'retry') signals.add('error')
  if (!recent && last) {
    if (last.method === 'explain' || last.method === 'rebuild') signals.add('explained')
    if (last.method === 'inquire') signals.add('hypothesis')
    if (last.method === 'compare' && last.second.trim()) signals.add('practised')
  }
  if (rounds.length >= 2 && last.method !== 'reflect') signals.add('repeated')
  if (p.budget === 3) signals.add('brief')
  if (p.budget === 25) signals.add('long')
  if (e.text.trim()) signals.add('read')
  const rule = rules.rules.find((r) => r.when.every((t) => signals.has(t)))!
  const action = activity(manual ?? rule.action)
  const draft = draftFor(p, action.id)
  const brief = p.budget < action.minutes
  const cause =
    draft && (draft.first || draft.second)
      ? '上次写到一半，已保留这一步。'
      : manual
        ? '按你选择的学法继续。'
        : rule.why
  return {
    action,
    minutes: Math.min(p.budget, action.minutes),
    reason: cause + (brief ? ' 先用 ' + p.budget + ' 分钟完成第一小步。' : ''),
    label: brief ? action.short : action.name,
    draft,
  }
}

export function editPage(
  d: Library,
  ref: Entry,
  change: (p: Page) => Page,
  at = Date.now(),
  rebind = false,
): Library {
  const e = eligible(d).find((x) => x.id === ref.id)
  if (!e || !matches(newPage(ref), e)) throw Error('原件已变化或受限，请回到原资料核对。')
  const desk = d.desk ?? emptyDesk()
  let page = desk.pages.find((x) => x.id === e.id) ?? newPage(e, at)
  if (!matches(page, e)) {
    if (!rebind) throw Error('原文已改版，请先核对版本。')
    page = {
      ...newPage(e, at),
      budget: page.budget,
      goal: page.goal,
      paused: page.paused,
      drafts: page.drafts,
      rounds: page.rounds,
    }
  }
  const next = change(page)
  if (next.id !== e.id || !matches(next, e)) throw Error('学习任务已更换原件，请重新打开。')
  return {
    ...d,
    desk: {
      ...desk,
      pages: [{ ...next, at }, ...desk.pages.filter((x) => x.id !== e.id)],
    },
  }
}
export function switchGoal(p: Page, goal: Track): Page {
  if (p.goal === goal) return p
  const resume = p.drafts.find(
    (x) => x.goal === goal && sameSource(x, p) && (x.first.trim() || x.second.trim()),
  )
  return {
    ...p,
    goal,
    chosen: p.paused || p.skip ? null : (resume?.method ?? null),
  }
}
export function writePiece(p: Page, d: DraftPiece, finish?: boolean): Page {
  if (p.goal !== d.goal || !sameSource(d, p)) throw Error('任务位置变了，请核对后重试。')
  const drafts = p.drafts.filter((x) => x !== draftFor(p, d.method))
  if (finish === undefined) return { ...p, chosen: d.method, drafts: [d, ...drafts] }
  if (!d.first.trim()) throw Error('先写下一次自己的尝试。')
  return {
    ...p,
    drafts,
    chosen: null,
    rounds: [{ ...d, gap: finish }, ...p.rounds],
  }
}
// Source changes keep authored text at its own version. They never reattach a stale relation.
export function reconcileDesk(d: Library): Library {
  if (!d.desk) return d
  const keep = new Map(d.entries.map((e) => [e.id, e]))
  const pages = d.desk.pages.filter((p) => keep.has(p.id))
  const ready = new Set(pages.filter((p) => matches(p, keep.get(p.id)!)).map((p) => p.id))
  const edges = d.desk.edges.filter((l) => ready.has(l.from) && ready.has(l.to))
  return { ...d, desk: { pages, edges } }
}
export function connect(d: Library, edge: Relation, remove = false): Library {
  const desk = d.desk ?? emptyDesk()
  const same = (l: Relation) => edge.from === l.from && edge.to === l.to && edge.kind === l.kind
  const edges = desk.edges.filter((x) => !same(x))
  if (remove) return { ...d, desk: { ...desk, edges } }
  const available = eligible(d)
  const ends = [edge.to, edge.from].map((id) => available.find((e) => e.id === id))
  if (!ends[0] || !ends[1] || edge.to === edge.from) throw Error('请选择另一条可用的材料。')
  if (edge.kind === 'prior') {
    const adj = new Map<string, string[]>()
    for (const l of edges)
      if (l.kind === 'prior') {
        const row = adj.get(l.from) ?? []
        row.push(l.to)
        adj.set(l.from, row)
      }
    const visited = new Set([edge.to])
    for (const item of visited) for (const dep of adj.get(item) ?? []) visited.add(dep)
    if (visited.has(edge.from)) throw Error('会形成循环先修，请改成对照关系。')
  }
  for (const e of ends) d = editPage(d, e!, (p) => p, edge.at)
  return { ...d, desk: { ...d.desk!, edges: [edge, ...edges] } }
}
export function currentTask(lib: Library, id?: string) {
  const entries = eligible(lib)
  const pages = lib.desk?.pages ?? []
  const byId = new Map(entries.map((e) => [e.id, e]))
  const selected = id || pages.find((p) => byId.has(p.id))?.id
  const entry = selected
    ? byId.get(selected)
    : entries.reduce<Entry | undefined>((a, b) => (!a || a.updated < b.updated ? b : a), undefined)
  if (!entry) return
  return {
    entry,
    page: pages.find((p) => p.id === entry.id) ?? newPage(entry, entry.updated),
  }
}
export function neighbors(d: Library, id: string) {
  const rows = new Map(eligible(d).map((e) => [e.id, e]))
  if (!rows.has(id)) return []
  return (d.desk?.edges ?? []).flatMap((edge) => {
    const outgoing = edge.from === id
    if (!outgoing && edge.to !== id) return []
    const entry = rows.get(outgoing ? edge.to : edge.from)
    return entry ? [{ entry, edge, outgoing }] : []
  })
}
// The prerequisite is a separate task. Offer an explicit return only for live, unfinished questions.
export function returnAfterPrior(d: Library, id: string) {
  const parents = new Map(
    neighbors(d, id)
      .filter((x) => !x.outgoing && x.edge.kind === 'prior')
      .map((x) => [x.entry.id, x.entry]),
  )
  for (const p of d.desk?.pages ?? []) {
    const entry = parents.get(p.id)
    if (!entry || !matches(p, entry)) continue
    const round = p.rounds.find((r) => r.goal === p.goal && sameSource(r, p))
    if (p.chosen === 'prior' || round?.gap) return entry
  }
}
export function evidence(e: Entry, p: Page) {
  if (!matches(p, e)) return '材料已更新，待核对'
  const a = e.attempts.at(-1)
  if (a?.dispute || a?.changed || (a && a.version !== e.version)) return '旧答需复核'
  const note = p.rounds.find((r) => sameSource(r, p))
  if (note && (!a || note.at > a.at))
    return note.gap ? '自己标记了疑问' : note.help ? '有帮助的练习记录' : '自述记录，待验证'
  if (!a) return e.text || e.media ? '已接触 · 有原件' : '暂无表现记录'
  if (a.help !== 'none') return '作答时用过帮助'
  if (a.verdict === 'retry') return '上次结果有误'
  return a.variation && a.verdict === 'pass' && a.why.trim() ? '有换题作答和依据' : '有作答，待验证'
}
