import { z } from 'zod'
import templates from '../../resources/routes.json' with { type: 'json' }
import { allUnits, subjects, units, graded, mistakes, type Unit, type Hand } from './hand.ts'
import { baseDate, offset, validDay, titleKey } from './term.ts'
import type { Library } from './model.ts'
import { lookup } from './studio.ts'

const text = z.string().max(800)
const short = z.string().max(140)
const id = z.uuid()
const age = z.int().nonnegative().max(8640000000000000)
const date = z.iso.date().refine(validDay)
const minute = z.int().min(1).max(300)
const pointer = z.object({
  kind: z.enum(['资料', '实验', '答卷', '项目', '练习对照', '日程']),
  id,
  version: short,
})
const empty = z.literal('')
export const levels = ['独立完成', '同伴协作', '借助 AI', '有提示', '仅观摩'] as const
const statement = z.object({
  id,
  skill: short.min(1),
  term: short.min(1),
  title: short.min(1),
  role: text.min(1),
  review: text,
  help: z.enum(levels),
  by: short,
  at: age,
  updated: age,
})
const proof = statement.extend({
  ref: pointer.nullable(),
  imported: z.boolean(),
  revoked: z.boolean(),
  retained: z.boolean(),
})
const milestone = z.object({
  label: short,
  task: text,
  check: text,
  unit: short,
  minutes: minute,
  proof: z.union([id, empty]),
  waive: z.boolean(),
  date: z.union([date, empty]),
  personal: z.string().max(2000),
})
const revision = z.object({ at: age, start: date, deadline: date, daily: minute })
const trail = revision.extend({
  id,
  updated: age,
  topic: short,
  goal: short.min(1),
  base: short,
  tools: short,
  term: short.min(1),
  advice: text,
  steps: z.array(milestone).min(1).max(40),
  history: z.array(revision).max(70),
})
const preview = z.object({
  id,
  unit: short,
  day: date,
  title: short,
  reply: text,
  score: z.enum(['', '复习', '了解', '跳过']),
  updated: age,
})
export const growth = z
  .object({
    items: z.array(trail).max(100),
    works: z.array(proof).max(1200),
    previews: z.array(preview).max(2400),
    removed: z.array(id).max(10000),
  })
  .refine((x) => {
    const ids = [...x.items, ...x.works].map((y) => y.id)
    return new Set(ids).size === ids.length && ids.every((i) => !x.removed.includes(i))
  })
export const folioFile = z
  .object({
    format: z.literal('shiwen-growth-v1'),
    works: z.array(statement.strict()).min(1).max(200),
  })
  .strict()
export type Growth = z.infer<typeof growth>
export type Preview = z.infer<typeof preview>
export type Trail = z.infer<typeof trail>
export type Step = Trail['steps'][number]
export type Work = z.infer<typeof proof>
export type Statement = z.infer<typeof statement>
export type Pointer = z.infer<typeof pointer>
export type Link = { ref: Pointer; label: string; route: string; info: string }
export type Pattern = (typeof templates)[number]
export const blankGrowth = (): Growth => ({ items: [], works: [], previews: [], removed: [] })
export function joinGrowth(a: Growth, b: Growth) {
  // Old backups never un-delete an item or silently replace a local assessment.
  const skip = new Set([...a.removed, ...a.items.map((x) => x.id), ...a.works.map((x) => x.id)])
  return {
    ...a,
    items: [...a.items, ...b.items.filter((x) => !skip.has(x.id))],
    works: [...a.works, ...b.works.filter((x) => !skip.has(x.id))],
    previews: [
      ...a.previews,
      ...b.previews.filter(
        (x) => !a.previews.some((y) => x.id === y.id && x.day === y.day && x.unit === y.unit),
      ),
    ],
    removed: [...new Set([...a.removed, ...b.removed.filter((x) => !skip.has(x))])],
  }
}
export const patterns: Pattern[] = [
  ...templates,
  ...subjects.map((s) => ({
    id: s.id,
    name: s.name,
    goal: '独立完成' + s.name + '逐章复习',
    match: s.keywords,
    advice:
      '按拾问现有提纲设计的巩固路线。跳过已会章节，交卷后选择实际答卷。请按本班范围补充遗漏。',
    stages: s.chapters.map((c) => ({
      label: c.topic,
      task: c.questions[2].prompt,
      check: c.questions[2].why,
      unit: c.id,
      minutes: 25,
    })),
  })),
]
export function suggestGoal(input: string) {
  const value = titleKey(input)
  const chosen = patterns.map((x) => ({
    x,
    score: [...x.match.split(/[\s、，,/]+/), x.name]
      .map(titleKey)
      .reduce((s, w) => s + (w && value.includes(w) ? w.length : 0), 0),
  }))
  return chosen.sort((a, b) => b.score - a.score)[0]?.score ? chosen[0].x : templates[3]
}
export const courseTerm = (s = baseDate()) => {
  const m = Number(s.slice(5, 7)),
    year = Number(s.slice(0, 4))
  return (m < 2 ? year - 1 : year) + (m >= 2 && m < 8 ? ' 春季' : ' 秋季')
}
export type Settings = {
  goal: string
  topic: string
  term: string
  base: string
  tools: string
  start: string
  deadline: string
  daily: number
  custom?: string
}
export function createTrail(o: Settings, at = Date.now()): Trail {
  const p = patterns.find((x) => x.id === o.topic)
  if (!o.goal.trim() || !o.term.trim()) throw Error('写下目标和所属学期。')
  const custom = o.custom
    ?.split('\n')
    .map((x) => x.trim())
    .filter(Boolean)
  const steps = (
    p
      ? p.stages
      : custom?.map((row) => {
          const [label, task, check, mins] = row.split(/[｜|]/).map((x) => x.trim())
          if (
            !label ||
            !task ||
            !check ||
            !Number.isInteger(Number(mins)) ||
            label.length > 140 ||
            task.length > 800 ||
            check.length > 800 ||
            Number(mins) < 1 ||
            Number(mins) > 300
          )
            throw Error('每行写「能力 | 实际任务 | 通过条件 | 分钟」，时长填 1 到 300。')
          return { label, task, check, minutes: Number(mins), unit: '' }
        }) || []
  ).map((s) => ({ ...s, date: '', proof: '', personal: '', waive: false }))
  if (!steps.length || steps.length > 40) throw Error('每条路线需要 1 至 40 个步骤。')
  return plan(
    {
      ...o,
      id: crypto.randomUUID(),
      updated: at,
      at,
      steps,
      history: [],
      advice: p?.advice || '按你的任务与标准安排。每一步留存本人贡献。',
    },
    [],
    o.start,
    o.deadline,
    o.daily,
    at,
    false,
  ).trail
}
export function putTrail(g: Growth, t: Trail, at = Date.now()): Growth {
  if (g.removed.includes(t.id)) throw Error('路线已移除')
  return {
    ...g,
    items: [trail.parse({ ...t, updated: at }), ...g.items.filter((x) => x.id !== t.id)],
  }
}
export function putWork(g: Growth, w: Work): Growth {
  if (g.removed.includes(w.id)) throw Error('作品已移除')
  return { ...g, works: [proof.parse(w), ...g.works.filter((x) => x.id !== w.id)] }
}
export function removeGrowth(g: Growth, id: string) {
  return {
    ...g,
    items: g.items.filter((v) => v.id !== id),
    works: g.works.filter((v) => v.id !== id),
    removed: [...new Set([...g.removed, id])],
  }
}
export function sources(lib: Library): Link[] {
  const out: Link[] = []
  for (const e of lib.entries)
    if (!e.local && !e.archived && !e.verify && !e.attempts.at(-1)?.dispute) {
      out.push({
        ref: { id: e.id, version: e.version + '.' + (e.sourceRevision ?? 1), kind: '资料' },
        label: e.prompt,
        route: 'item/' + e.id,
        info: e.course + ' · 本人整理',
      })
    }
  for (const x of lib.benches.list)
    out.push({
      ref: { id: x.id, version: String(x.updated), kind: '实验' },
      label: x.title,
      route: 'lab/' + x.id,
      info: '推演与操作记录',
    })
  for (const p of lib.hand.papers)
    if (p.finished) {
      const exact = p.rows.filter((r) => !r.help && r.self === '' && graded(r) === 'pass').length
      out.push({
        ref: { id: p.id, version: String(p.updated), kind: '答卷' },
        label: p.name,
        route: 'paper/' + p.id,
        info: '未查讲义且数值相符 ' + exact + ' / ' + p.rows.length + '，不含自评分',
      })
    }
  for (const x of lib.projects.list)
    if (
      !x.archived &&
      !x.needsCheck &&
      [x.origin, ...(x.sources || []), x.draft.ref, ...x.rounds.map((r) => r.ref)].every(
        (pin) => !pin || !!lookup(lib.entries, pin),
      )
    ) {
      out.push({
        ref: { id: x.id, version: String(x.updated), kind: '项目' },
        label: x.goal || x.topic || '学习项目',
        route: 'project/' + x.id,
        info: '项目记录 · 请区分个人与共同贡献',
      })
    }
  for (const x of lib.films.list)
    for (const v of x.studies) {
      if (lib.films.list.some((t) => t.id === v.other))
        out.push({
          ref: { id: v.id, version: String(v.at), kind: '练习对照' },
          label: v.subject,
          route: 'film/' + x.id,
          info: v.comparable ? '个人观察 · 条件可比' : '条件不同 · 尚需补测',
        })
    }
  for (const x of lib.term.tasks)
    if (x.done && !x.closed)
      out.push({
        ref: { id: x.id, version: String(x.updated), kind: '日程' },
        label: x.title,
        route: 'agenda/' + x.id,
        info: x.course + ' · 手动标记完成',
      })
  return out
}
export function inspect(w: Work | undefined, refs: Link[]) {
  if (!w) return { ok: false, text: '缺少证明' }
  if (w.revoked) return { ok: false, text: '已撤回展示' }
  if (w.imported) return { ok: false, text: '导入记录 · 请重核本人贡献与原件' }
  const link = w.ref && refs.find((x) => x.ref.id === w.ref?.id && x.ref.kind === w.ref.kind)
  if (w.ref && !link) return { ok: false, text: '原件已移除、受限或状态改变' }
  if (link && link.ref.version !== w.ref?.version)
    return { ok: false, text: '原件已更新 · 请重新核对' }
  if (!link && !w.retained) return { ok: false, text: '缺少原件 · 待补证' }
  return {
    ok: w.help !== '仅观摩',
    link: link || undefined,
    text:
      w.help === '仅观摩'
        ? '仅观摩 · 需要实际尝试'
        : (link ? '本机有记录' : '线下自述') + ' · ' + w.help,
  }
}
export const credited = (t: Trail, g: Growth, refs: Link[]) =>
  t.steps.flatMap((s, i) =>
    inspect(
      g.works.find((w) => w.id === s.proof),
      refs,
    ).ok
      ? [i]
      : [],
  )
const days = (from: string, to: string) =>
  Math.round((Date.parse(to) - Date.parse(from)) / 86400000) + 1
export function plan(
  t: Trail,
  done: number[],
  start: string,
  deadline: string,
  daily: number,
  at = Date.now(),
  record = true,
) {
  if (
    !validDay(start) ||
    !validDay(deadline) ||
    start > deadline ||
    !Number.isInteger(daily) ||
    daily < 1 ||
    daily > 300
  )
    throw Error('核对起止日期和每天的分钟数（1 到 300）。')
  const count = days(start, deadline),
    minutes = count * daily
  let work = 0
  const steps = t.steps.map((s, i) => {
    if (done.includes(i)) return s
    if (s.waive) return { ...s, date: '' }
    work += s.minutes
    return { ...s, date: work <= minutes ? offset(start, Math.ceil(work / daily) - 1) : '' }
  })
  const prior = { at, start: t.start, deadline: t.deadline, daily: t.daily }
  const history = record ? [prior, ...t.history].slice(0, 70) : t.history
  const next = trail.parse({ ...t, start, deadline, daily, steps, history, updated: at })
  return {
    trail: next,
    required: work,
    short: Math.max(0, work - minutes),
    late: steps.filter((s, i) => !s.waive && !done.includes(i) && !s.date),
    extend: offset(start, Math.max(0, Math.ceil(work / daily) - 1)),
    raise: Math.ceil(work / count),
  }
}
export function toFile(rows: Work[], links: Link[]) {
  if (!rows.every((v) => inspect(v, links).ok))
    throw Error('存在待核实或不再可用的证明，请重新选择。')
  return folioFile.parse({ format: 'shiwen-growth-v1', works: rows.map((v) => statement.parse(v)) })
}
export function portfolio(data: z.infer<typeof folioFile>, resume = false) {
  return [
    resume ? '个人实践节选 · 自述' : '我的学习经历 · 本人选录',
    ...data.works.map((w) =>
      [
        w.term + '　' + w.title,
        '能力　' + w.skill,
        '参与方式　' + w.help,
        '贡献　' + w.role,
        resume ? '' : ['署名　' + (w.by || '本人'), '复盘　' + w.review].join('\n'),
      ]
        .filter(Boolean)
        .join('\n'),
    ),
  ].join('\n\n')
}
export function importWorks(g: Growth, data: unknown) {
  const { works } = folioFile.parse(data)
  const ids = new Set([...g.removed, ...g.items.map((x) => x.id), ...g.works.map((w) => w.id)])
  const incoming: Work[] = []
  let conflicts = 0
  for (const w of works) {
    if (ids.has(w.id)) {
      const known = g.works.find((v) => v.id === w.id) || incoming.find((x) => x.id === w.id)
      if (known && JSON.stringify(statement.parse(known)) !== JSON.stringify(w)) conflicts++
      continue
    }
    ids.add(w.id)
    incoming.push({ ...w, imported: true, revoked: false, retained: false, ref: null })
  }
  return {
    next: growth.parse({ ...g, works: [...incoming, ...g.works] }),
    added: incoming.length,
    duplicates: works.length - incoming.length - conflicts,
    conflicts,
  }
}

export function previewFor(unit: string, h: Hand) {
  const course = subjects.find((s) => s.chapters.some((c) => c.id === unit))
  if (!course) return
  const focus = course.chapters.findIndex((c) => c.id === unit)
  const earlier = course.chapters.slice(0, focus)
  const weak = new Set(mistakes(h, course.id).map((x) => x.split('-')[0]))
  const previous = earlier.findLast((c) => weak.has(c.id))
  const item = previous || earlier.at(-1) || units.get(unit)!
  return {
    item,
    why: previous ? '此前答卷有待重练题' : earlier.length ? '目录前一章，供你自查' : '先查本章起点',
  }
}
export function relevant(query: string): Unit[] {
  const q = titleKey(query)
  return allUnits
    .filter((u) => !q || titleKey(u.topic).includes(q) || q.includes(titleKey(u.topic)))
    .slice(0, 8)
}
export function putPreview(g: Growth, p: Preview) {
  return {
    ...g,
    previews: [
      p,
      ...g.previews.filter((x) => x.id !== p.id || x.day !== p.day || x.unit !== p.unit),
    ],
  }
}
