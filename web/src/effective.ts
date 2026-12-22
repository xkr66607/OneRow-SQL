import { z } from 'zod'
import type { Entry } from './model.ts'
import type { Term, Todo } from './term.ts'
import { sourceOpen, usableSources } from './lineage.ts'

// Term metadata is local. It contains no title, quote, course name, URL, source file or response text.
const id = z.string().regex(/^[a-f0-9-]{36}$/u)
const date = z.iso.date().refine((s) => s >= '2000-01-01' && s <= '2100-12-31')
const epoch = z.int().nonnegative().max(8640000000000000)
const edition = z.strictObject({
  source: id,
  kind: z.enum(['card', 'notice']),
  version: z.string().regex(/^\d{1,17}(?:\.\d{1,17}){0,4}$/u),
  line: z.int().min(0).max(120000),
  published: date,
  since: date,
})
const choice = z.strictObject({
  task: id,
  revision: epoch,
  day: date,
  at: epoch,
  action: z.enum(['old', 'new', 'later']),
  until: epoch,
})
export const effectiveSchema = z
  .strictObject({
    id: z.uuid(),
    before: edition,
    after: edition,
    through: z.union([z.literal(''), date]),
    anchor: id,
    scopeTag: z.int().min(0).max(4294967296).default(0),
    whole: z.boolean(),
    targets: z.array(id).max(2400),
    enabled: z.boolean(),
    paused: z.boolean(),
    verified: epoch,
    updated: epoch,
    decisions: z.array(choice).max(2400),
  })
  .refine(
    (r) =>
      !dateError(r) &&
      new Set(r.targets).size === r.targets.length &&
      new Set(r.decisions.map((c) => c.task)).size === r.decisions.length &&
      (r.whole || r.targets.length > 0),
  )
export const effectiveList = z
  .array(effectiveSchema)
  .max(48)
  .refine((rows) => new Set(rows.map((r) => r.id)).size === rows.length)
export type RuleEdition = z.infer<typeof edition>
export type RuleChoice = z.infer<typeof choice>
export type EffectiveRule = z.infer<typeof effectiveSchema>
export type RuleSource = Pick<RuleEdition, 'source' | 'kind' | 'version'> & {
  title: string
  text: string
  route: string
  at: number
}
export const sourceKey = (s: Pick<RuleEdition, 'source' | 'kind' | 'version'>) =>
  s.kind + '/' + s.source + '/' + s.version

// Match Kotlin String.hashCode to flag accidental edits without copying any source text.
// This local change hint is never used as an access check.
function changeTag(...parts: string[]) {
  const text = parts.join('\n')
  let n = 0
  for (let i = 0; i < text.length; i++) n = (Math.imul(n, 31) + text.charCodeAt(i)) | 0
  return (n >>> 0) + 1
}
export const scopeTag = (task: Todo) => changeTag(task.id, task.course.trim(), task.kind)

export function ruleSources(entries: Entry[], tasks: Todo[]) {
  const allowed = usableSources(entries, (e) => sourceOpen(e) && !e.attempts.at(-1)?.dispute)
  const available: RuleSource[] = []
  for (const e of entries) {
    if (!allowed.has(e.id) || !id.safeParse(e.id).success) continue
    const text = e.text.trim() ? e.text : e.prompt
    if (!text.trim()) continue
    available.push({
      source: e.id,
      kind: 'card',
      version: [
        e.created,
        e.version,
        e.sourceRevision ?? 1,
        changeTag(e.id, e.prompt, e.text),
      ].join('.'),
      title: '资料 · ' + e.prompt,
      text,
      route: 'item/' + e.id,
      at: e.created,
    })
  }
  for (const t of tasks) {
    if (!id.safeParse(t.id).success) continue
    for (const n of t.basis) {
      // Never promote a receipt, a media locator or a withdrawn source into a standalone quote.
      if (n.type !== '文字' || n.from || n.version || !n.body.trim()) continue
      available.push({
        source: t.id,
        kind: 'notice',
        version: [n.at, changeTag(t.id, n.body)].join('.'),
        title: '通知 · ' + t.title,
        text: n.body,
        route: 'agenda/' + t.id,
        at: n.at,
      })
    }
  }
  const seen = new Map<string, number>()
  for (const s of available) seen.set(sourceKey(s), (seen.get(sourceKey(s)) ?? 0) + 1)
  return available.filter((s) => seen.get(sourceKey(s)) === 1)
}

export function linesOf(text: string): string[] {
  const out: string[] = []
  for (const line of text.split(/[\r\n]+|(?<=[。！？；])/u)) {
    const chars = Array.from(line.trim())
    for (let i = 0; i < chars.length; i += 320) {
      const part = chars
        .slice(i, i + 320)
        .join('')
        .trim()
      if (part) out.push(part)
    }
  }
  return out
}

export function resolveRule(e: RuleEdition, sources: RuleSource[]) {
  const source = sources.find((s) => sourceKey(s) === sourceKey(e))
  if (!source) return
  const text = linesOf(source.text)[e.line]
  if (text) return { source, text }
}

export function changedPhrases(a: string, b: string) {
  const left = Array.from(a),
    right = Array.from(b)
  let start = 0,
    end = 0
  const limit = Math.min(left.length, right.length)
  while (start < limit && left[start] === right[start]) start++
  while (end < limit - start && left[left.length - end - 1] === right[right.length - end - 1]) end++
  return {
    prefix: left.slice(0, start).join(''),
    suffix: left.slice(left.length - end).join(''),
    old: left.slice(start, left.length - end).join(''),
    fresh: right.slice(start, right.length - end).join(''),
  }
}

export function dateError(r: { before: RuleEdition; after: RuleEdition; through: string }) {
  const { before: a, after: b, through } = r
  if (
    ![a.published, a.since, b.published, b.since, ...(through ? [through] : [])].every(
      (x) => date.safeParse(x).success,
    )
  )
    return '请按 YYYY-MM-DD 填写发布日期和生效日。'
  if (a.published > a.since || b.published > b.since) return '生效日不能早于本版发布日期。'
  if (a.published > b.published || a.since >= b.since) return '请按先后顺序核对两个版本的日期。'
  if (through && through < b.since) return '适用截止日不能早于新版生效日。'
  return ''
}

export function editionOn(r: EffectiveRule, day: string) {
  if (!date.safeParse(day).success || day < r.before.since || (r.through && day > r.through))
    return null
  return day < r.after.since ? 'old' : 'new'
}

export const sameScope = (origin: Todo, t: Todo) =>
  t.course.trim() === origin.course.trim() && t.kind === origin.kind
const due = (t: Todo) => Date.parse(t.date + 'T' + (t.time || '23:59') + ':00')
export function ruleState(
  r: EffectiveRule,
  term: Term,
  sources: RuleSource[],
  today: string,
  now: number,
) {
  const anchor = term.tasks.find((t) => t.id === r.anchor && scopeTag(t) === r.scopeTag)
  const before = resolveRule(r.before, sources),
    after = resolveRule(r.after, sources)
  const error =
    !before || !after
      ? '来源已更正、删除或受限'
      : !anchor
        ? '基准任务已移除或范围已变，请重新选择'
        : before.text === after.text
          ? '两条原句相同，请核对版本'
          : ''
  const inactive =
    error ||
    (!r.enabled
      ? '已退订'
      : r.paused
        ? '来源暂停'
        : today < r.after.published
          ? '新版尚未发布'
          : '')
  const targets = new Set(r.targets)
  const decisions = new Map(r.decisions.map((c) => [c.task, c]))
  const related = anchor
    ? term.tasks.filter((t) => sameScope(anchor, t) && (r.whole || targets.has(t.id)))
    : []
  const jobs = related
    .flatMap((t) => {
      const edition = editionOn(r, t.date)
      if (!edition) return []
      const c = decisions.get(t.id)
      const live =
        c && c.day === t.date && c.revision === t.updated && (c.action !== 'later' || c.until > now)
          ? c
          : undefined
      const candidate = !inactive && edition === 'new' && !t.closed && !t.done && due(t) > now
      const notify =
        candidate && !live && term.alarms && term.hush !== today && t.alert && now >= t.quiet
      return [{ t, edition, live, candidate, notify }]
    })
    .sort((a, b) => due(a.t) - due(b.t))
  return {
    r,
    anchor,
    before,
    after,
    error,
    inactive,
    jobs,
    pending: jobs.filter((j) => j.notify),
    affected: jobs.filter((j) => j.candidate),
  }
}
export type RuleState = ReturnType<typeof ruleState>

export function recordRule(
  term: Term,
  prior: EffectiveRule | undefined,
  next: EffectiveRule | null,
): Term {
  const rows = term.effective ?? []
  const current = rows.find((r) => r.id === (prior ?? next)?.id)
  if (
    JSON.stringify(prior) !== JSON.stringify(current) ||
    (!prior && !next) ||
    (next && prior && next.id !== prior.id)
  )
    throw Error('规则记录已变，请重新核对。')
  const others = rows.filter((r) => r.id !== (prior ?? next)?.id)
  return { ...term, effective: effectiveList.parse(next ? [next, ...others] : others) }
}

export function editError(r: EffectiveRule, term: Term, sources: RuleSource[], today: string) {
  const invalid = dateError(r)
  if (invalid) return invalid
  if (r.after.published > today) return '尚未发布的要求不能登记为已核验。'
  const state = ruleState(r, term, sources, today, Date.now())
  if (state.error) return state.error
  if (
    !r.whole &&
    (!r.targets.length ||
      r.targets.some((id) => !term.tasks.some((t) => t.id === id && sameScope(state.anchor!, t))))
  )
    return '请勾选同课程、同类型的相关任务。'
  if (!effectiveSchema.safeParse(r).success) return '请检查来源、日期与范围。'
  const selected = new Set(r.targets)
  const repeated = term.effective?.some(
    (other) =>
      other.id !== r.id &&
      sourceKey(other.before) === sourceKey(r.before) &&
      other.before.line === r.before.line &&
      sourceKey(other.after) === sourceKey(r.after) &&
      other.after.line === r.after.line &&
      (other.whole || r.whole || other.targets.some((id) => selected.has(id))) &&
      term.tasks.some(
        (t) =>
          t.id === other.anchor && scopeTag(t) === other.scopeTag && sameScope(state.anchor!, t),
      ),
  )
  if (repeated) return '该范围已登记同一对版本，请打开已有记录更正或重新订阅。'
  return ''
}

export function applyChoice(
  state: RuleState,
  t: Todo,
  action: RuleChoice['action'] | 'undo',
  now: number,
): EffectiveRule {
  if (
    !state.affected.some(
      (j) => j.t.id === t.id && j.t.updated === t.updated && j.t.date === t.date,
    ) ||
    due(t) <= now
  )
    throw Error('任务或来源已变化，请重看范围。')
  const decisions = state.r.decisions.filter((c) => c.task !== t.id)
  if (action !== 'undo') {
    const until = action === 'later' ? Math.min(now + 86400000, due(t) - 60000) : 0
    if (action === 'later' && until <= now) throw Error('任务临近截止，不能再推迟提醒。')
    decisions.push({ task: t.id, revision: t.updated, day: t.date, at: now, action, until })
  }
  return { ...state.r, decisions, updated: now }
}
