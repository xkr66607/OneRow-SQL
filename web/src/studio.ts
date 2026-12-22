import { z } from 'zod'
import { citationSchema, dossierSchema } from './dossier.ts'
import packs from '../../activities/paths.json' with { type: 'json' }
import type { Entry } from './model.ts'
import { parentIds, usableSources } from './lineage.ts'

const short = z.string().max(240)
const prose = z.string().max(2000)
const time = z.number().int().nonnegative().max(8640000000000000)
const slot = z.number().int().min(0).max(2)
const uid = z.uuid()
const kind = z.enum(['memory', 'skill', 'research'])
const pin = z.object({
  detached: z.literal(true).optional(),
  id: uid,
  version: z.number().int().positive(),
  revision: z.number().int().positive(),
  segment: z.number().int().min(0).max(50000),
})
const round = z.object({
  edition: z.uuid().optional(),
  citation: citationSchema.optional(),
  id: uid,
  at: time,
  condition: short,
  body: prose,
  review: prose,
  uncertain: z.boolean(),
  noise:z.array(z.object({start:z.int().min(0).max(86400000),end:z.int().min(1).max(86400000)}).refine(x=>x.end>x.start)).max(12).optional(),
  help: z.boolean(),
  ref: pin.nullable(),
  family: short,
  method: short,
  limit: short,
  extent: short,
  stance: short,
})
const cue = z
  .object({
    begin: z.int().min(0).max(640),
    end: z.int().min(1).max(640),
    due: z.union([z.literal(''), z.iso.date()]),
  })
  .refine((t) => t.end > t.begin)
const retrieval = z
  .object({
    cues: z.array(cue).min(1).max(3),
    active: slot,
    mode: z.enum(['cloze', 'card', 'route']),
    hint: z.boolean(),
    typed: z.string().max(320),
    revealed: z.boolean(),
    log: z
      .array(
        z.object({
          at: time,
          index: slot,
          help: z.boolean(),
          right: z.boolean(),
          mode: z.enum(['cloze', 'card', 'route']),
        }),
      )
      .max(600),
  })
  .refine(
    (v) =>
      v.active < v.cues.length &&
      v.log.every((t) => t.index < v.cues.length) &&
      (!v.revealed || v.log[0]?.index === v.active),
  )
const comparison = z.object({
  ids: z.array(uid).min(1).max(2).refine((ids) => new Set(ids).size === ids.length),
  source: z.enum(['same', 'different', 'unknown']),
  thought: prose,
  note: prose,
  reported: uid.optional(),
})
const rehearsal = z.object({
  a: uid,
  b: uid,
  fromA: z.int().min(0).max(86400000),
  fromB: z.int().min(0).max(86400000),
  target: z.enum(['停顿', '语速', '节奏']),
  duration: z.int().min(1).max(30),
  stage: z.enum(['align', 'repeat', 'whole']),
  slow:z.boolean().optional(),
})
const memory = z.object({ name: short, object: short, definition: prose })
const stage = z.enum(['setup', 'clue', 'blind', 'apply'])
const trial = z.object({
  phase: stage,
  slot,
  choice: slot,
  when: time,
  version: z.number().int().positive(),
  right: z.boolean(),
  reason: prose,
  card: z.boolean(),
})
const check = z.object({ at: time, action: prose, outcome: prose, state: short })
const project = z
  .object({
    id: uid,
    kind,
    pair: z.array(uid).max(2).default([]),
    needsCheck: z.boolean().default(false),
    goal: short,
    topic: short,
    created: time,
    updated: time,
    origin: pin.nullable(),
    focus: uid.optional(),
    preview: z.array(pin).min(1).max(2).optional(),
    comparisons: z.array(comparison).max(150).optional(),
    retrieval: retrieval.optional(),
    preference: z.enum(['cloze', 'card', 'off']).optional(),
    rehearsal: rehearsal.optional(),
    dossier: dossierSchema.optional(),
    cursor: z.tuple([z.int().min(0).max(2000), z.int().min(0).max(2000)]).optional(),
    sources: z.array(pin).max(12).optional(),
    excerpt: z
      .object({ left: pin.nullable(), right: pin.nullable(), family: short, kind: short })
      .optional(),
    parent: z.union([z.literal(''), uid]),
    archived: z.boolean(),
    rounds: z.array(round).max(150),
    draft: round,
    insight: prose,
    alternative: prose,
    next: prose,
    question: prose,
    test: prose,
    status: short,
    checks: z.array(check).max(150),
    cards: z.array(memory).length(3),
    scenario: prose,
    answer: slot,
    why: prose,
    phase: stage,
    point: slot,
    style: z.enum(['room', 'cards']),
    version: z.number().int().positive(),
    log: z.array(trial).max(3000),
    locked: z.boolean(),
    reason: prose,
  })
  .refine((p) => {
    if (
      new Set(p.rounds.map((r) => r.id)).size !== p.rounds.length ||
      new Set(p.pair).size !== p.pair.length ||
      p.pair.length === 1 ||
      (p.retrieval && (p.kind !== 'memory' || !p.origin)) ||
      p.parent === p.id
    )
      return false
    if (p.pair.length && (!p.parent || p.kind !== 'research')) return false
    if (
      p.log.some(
        (r) =>
          r.version > p.version ||
          r.phase === 'setup' ||
          (r.phase !== 'apply'
            ? r.right !== (r.slot === r.choice)
            : r.version === p.version && r.right !== (r.choice === p.answer)),
      )
    )
      return false
    if (
      p.locked &&
      (!p.log.length ||
        p.log[0].phase !== p.phase ||
        p.log[0].slot !== p.point ||
        p.log[0].version !== p.version)
    )
      return false
    return (
      p.phase === 'setup' ||
      (readyToLearn(p.cards) && (p.phase !== 'apply' || (!p.needsCheck && !!p.scenario.trim())))
    )
  }, '项目包含重复记录、错误的题目版本或不可恢复的练习')
export const projectsSchema = z
  .object({
    backPin: pin.nullable().default(null),
    list: z.array(project).max(500),
    removed: z.array(uid).max(12000),
    returnTo: z.union([z.literal(''), uid]),
  })
  .refine(
    (s) =>
      new Set(s.list.map((p) => p.id)).size === s.list.length &&
      s.list.every((p) => !s.removed.includes(p.id)),
    '项目编号重复或已被移除',
  )
export type Projects = z.infer<typeof projectsSchema>
export type Project = z.infer<typeof project>
export type Round = z.infer<typeof round>
export type Pin = z.infer<typeof pin>
export type Activity = Project['kind']
export type Retrieval = NonNullable<Project['retrieval']>
export type Comparison = NonNullable<Project['comparisons']>[number]
export type Rehearsal = NonNullable<Project['rehearsal']>
const uuid = () => crypto.randomUUID()
export const emptyProjects = (): Projects => ({
  backPin: null,
  list: [],
  removed: [],
  returnTo: '',
})
export const labels = { memory: '帮我记住', skill: '对比两次尝试', research: '对照原句' }
export const places = ['门口', '书桌', '窗边']
export const stageLabels = {
  setup: '放入概念',
  clue: '藏起名称',
  blind: '只看位置',
  apply: '换个情境',
}
export function anchor(e: Entry, segment = 0): Pin {
  return { id: e.id, version: e.version, revision: e.sourceRevision ?? 1, segment }
}
export function lookup(entries: Entry[], p: Pin | null) {
  if (!p || p.detached) return undefined
  const e = entries.find((e) => e.id === p.id)
  if (
    !e ||
    e.local ||
    e.archived ||
    e.verify ||
    e.version !== p.version ||
    (e.sourceRevision ?? 1) !== p.revision ||
    (parentIds(e).size > 0 && !usableSources(entries).has(e.id))
  )
    return undefined
  return e
}
export function referenced(p: Project, id: string) {
  return (
    !!p.preview?.some((x) => x.id === id) ||
    !!p.sources?.some((x) => x.id === id) ||
    p.origin?.id === id ||
    p.draft.ref?.id === id ||
    p.rounds.some((r) => r.ref?.id === id)
  )
}
export const draft = (): Round => ({
  id: uuid(),
  at: 0,
  condition: '',
  body: '',
  review: '',
  uncertain: false,
  help: false,
  ref: null,
  family: '',
  method: '',
  extent: '原句',
  limit: '',
  stance: '待判断',
})
export function createProject(
  type: Activity,
  goal = '',
  topic = '',
  origin: Pin | null = null,
): Project {
  const pack = topic === 'lin1' ? packs.lin1 : topic === 'os1' ? packs.os1 : packs.net
  const sample = type === 'memory' && !origin && (!topic || topic === 'lin1' || topic === 'os1')
  const at = Date.now()
  return {
    id: uuid(),
    kind: type,
    pair: [],
    needsCheck: false,
    goal: goal.slice(0, 240) || (sample ? pack.title : ''),
    origin,
    topic,
    created: at,
    updated: at,
    parent: '',
    archived: false,
    rounds: [],
    draft: { ...draft(), ref: type === 'memory' ? null : origin },
    insight: '',
    alternative: '',
    next: '',
    question: '',
    test: '',
    checks: [],
    status: '尚未验证',
    cards: pack.cards.map(([name, object, definition]) =>
      sample ? { name, object, definition } : { name: '', object: '', definition: '' },
    ),
    scenario: sample ? pack.scenario : '',
    answer: sample ? pack.target : 0,
    why: sample ? pack.why : '',
    phase: 'setup',
    point: 0,
    style: 'room',
    version: 1,
    log: [],
    locked: false,
    reason: '',
  }
}
export function saveProject(b: Projects, p: Project): Projects {
  if (b.removed.includes(p.id)) throw Error('本项目已删除。')
  const current = b.list.find((x) => x.id === p.id)
  const updated = Math.max(Date.now(), (current?.updated ?? 0) + 1)
  return { ...b, list: [{ ...p, updated }, ...b.list.filter((x) => x.id !== p.id)] }
}
export function eraseProject(b: Projects, id: string): Projects {
  return {
    ...b,
    list: b.list
      .filter((p) => p.id !== id)
      .map((p) => (p.parent === id ? { ...p, parent: '', pair: [] } : p)),
    removed: [...new Set([...b.removed, id])],
    backPin: b.returnTo === id ? null : b.backPin,
    returnTo: b.returnTo === id ? '' : b.returnTo,
  }
}
export function mergeProjects(a: Projects, b: Projects): Projects {
  const taken = new Set([...a.list.map((p) => p.id), ...a.removed])
  const removed = [...a.removed, ...b.removed.filter((id) => !taken.has(id))]
  return {
    ...a,
    removed: [...new Set(removed)],
    list: [...a.list, ...b.list.filter((p) => !taken.has(p.id))],
  }
}
function readyToLearn(cards: { name: string; definition: string; object: string }[]) {
  return (
    cards.every((x) => x.name.trim() && x.definition.trim() && x.object.trim()) &&
    new Set(cards.map((c) => c.name.trim())).size === 3
  )
}
export const ready = (p: Project) => readyToLearn(p.cards)
export function relatedRounds(p: Project, parent: Project) {
  if (!p.parent || parent.id !== p.parent || parent.kind !== 'skill') return []
  return p.pair.map((id) => parent.rounds.find((r) => r.id === id))
}
export function changeCue(p: Project, i: number, k: 'name' | 'object' | 'definition', v: string) {
  const cards = p.cards.map((card, j) => (j === i ? { ...card, [k]: v } : card))
  const needsCheck = p.needsCheck || (k !== 'object' && p.cards[i][k] !== v && !!p.scenario.trim())
  return {
    cards,
    needsCheck,
    version: p.version + (p.log.some((a) => a.version === p.version) ? 1 : 0),
  }
}
export function missing(p: Project) {
  return p.cards
    .map((_, i) => i)
    .filter(
      (i) =>
        p.log.find((r) => r.version === p.version && r.slot === i && r.phase !== 'apply')?.right ===
        false,
    )
}
export function remember(p: Project, index: number, now = Date.now()): Project {
  if (
    !ready(p) ||
    p.locked ||
    p.phase === 'setup' ||
    index < 0 ||
    index > 2 ||
    !Number.isInteger(index)
  )
    return p
  const transfer = p.phase === 'apply'
  if (transfer && (p.needsCheck || !p.reason.trim() || !p.scenario.trim())) return p
  const row = {
    phase: p.phase,
    slot: p.point,
    choice: index,
    when: now,
    version: p.version,
    right: index === (transfer ? p.answer : p.point),
    reason: p.reason,
    card: p.style === 'cards',
  }
  return { ...p, locked: true, log: [row, ...p.log] }
}
export function cardOrder(p: Project) {
  // The order stays stable during typing, app switches and a reload.
  const choices = [
    [0, 1, 2],
    [2, 1, 0],
    [1, 2, 0],
    [0, 2, 1],
    [2, 0, 1],
    [1, 0, 2],
  ]
  const salt = parseInt(p.id.slice(0, 6), 16)
  return choices[
    (salt + p.log.length + (p.locked ? 0 : 1) + p.point * 2 + p.version) % choices.length
  ]
}
export function addRound(p: Project, next: Round, now = Date.now()): Project {
  if (
    (p.kind !== 'research' && !p.goal.trim()) ||
    (!next.body.trim() && !next.ref) ||
    p.rounds.some((r) => r.id === next.id)
  )
    throw Error('请补上目标和本次记录。')
  if (p.kind === 'skill' && (!next.condition.trim() || !next.review.trim()))
    throw Error('请写下这次的条件和自评。')
  const entry = { ...next, at: now }
  return {
    ...p,
    rounds: [...p.rounds, entry],
    ...(p.kind === 'research' ? { focus: entry.id, preview: undefined } : {}),
    draft: { ...draft(), condition: p.kind === 'skill' ? next.condition : '' },
  }
}
const norm = (s: string) => s.trim().normalize('NFKC').toLowerCase().replace(/\s+/g, ' ')
export function compare(a: Round, b: Round) {
  const n1 = a.body.split('\n'),
    n2 = b.body.split('\n')
  const changes = Array.from({ length: Math.max(n1.length, n2.length) }, (_, i) => ({
    i,
    from: n1[i] ?? '',
    to: n2[i] ?? '',
  })).filter((x) => x.from !== x.to)
  const message =
    a.uncertain || b.uncertain || a.noise?.length || b.noise?.length
      ? '有噪声或缺失，无法判断差异是否来自练习。'
      : !norm(a.condition) || norm(a.condition) !== norm(b.condition)
        ? '两次条件不同，请回到相同条件再试。'
        : a.help !== b.help
          ? '两次帮助程度不同，不能当作同条件改进。'
          : '条件记录一致。以下为本人自评与逐行差异，未做专业评分。'
  return { message, changes }
}
export function relation(a: Round, b: Round) {
  if (a.ref && b.ref && a.ref.id === b.ref.id) return '同一份材料，需逐句核对上游来源'
  if (!norm(a.family) || !norm(b.family)) return '上游来源未核实'
  return norm(a.family) === norm(b.family)
    ? '同源转述，不能直接当作两份独立证据'
    : '标注的来源不同，独立性仍需核对'
}
export function report(p: Project) {
  const clean = (s: string) =>
    s
      .trim()
      .replace(/([\\\x60*_{}[\]()<>#!|~])/g, '\\$1')
      .replace(/\n/g, ' ')
  return [
    '# ' + clean(p.goal),
    '本人判断　' + clean(p.insight),
    '可能的其他解释　' + clean(p.alternative),
    '## 依据索引（不含原件、原句或私人批注）',
    ...p.rounds.map(
      (r, i) => '- 材料 ' + (i + 1) + ' · ' + clean(r.extent) + ' · ' + clean(r.stance),
    ),
    '## 验证记录',
    ...p.checks.map(
      (c, i) =>
        i + 1 + '. ' + clean(c.action) + '　' + clean(c.outcome) + '（' + clean(c.state) + '）',
    ),
    '待解决　' + clean(p.next),
    '整理者请在分享前核实原文、署名、版本和授权。',
  ].join('\n\n')
}
