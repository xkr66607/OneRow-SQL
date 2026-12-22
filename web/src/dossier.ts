import { z } from 'zod'

const short = z.string().max(180)
const note = z.string().max(1200)
const instant = z.number().int().nonnegative().max(8640000000000000)
const id = z.uuid()
const related = z.object({
  row: id,
  edition: id,
  side: z.enum(['支持', '部分支持', '反例', '背景']),
})
const links = z
  .array(related)
  .max(40)
  .refine((xs) => new Set(xs.map((x) => x.row)).size === xs.length)
const part = z.object({
  id,
  heading: short,
  text: z.string().max(3000),
  speak: note,
  links,
  run: z.union([id, z.literal('')]),
  reason: note,
  ignored: z.array(z.string().max(70)).max(20),
})
export const citationSchema = z.object({
  author: short,
  year: z.string().max(12),
  page: short,
  title: short,
  sample: z.string().max(12),
  scope: z.enum(['原文片段', '全文', '仅摘要', '仅题录', '本人实测']),
  conditions: short,
})
const manuscript = z.object({
  title: short,
  author: short,
  audience: short,
  rubric: note,
  limit: z.string().max(6),
  paragraphs: z
    .array(part)
    .max(36)
    .refine((xs) => new Set(xs.map((x) => x.id)).size === xs.length),
})
const idea = z.object({
  id,
  origin: id,
  author: short,
  angle: short,
  common: note,
  difference: note,
  counter: note,
  measure: note,
  cost: short,
  status: z.enum(['待验证', '选为课题', '暂时淘汰']),
  reason: short,
  at: instant,
  links,
})
const run = z.object({
  id,
  at: instant,
  name: short,
  unit: z.string().max(30),
  raw: z.string().max(16000),
  omitted: z.array(z.int().min(0).max(999)).max(1000),
  why: short,
  condition: short,
  observed: note,
  failure: note,
  next: note,
  links,
})
const version = z.object({ at: instant, reason: short, draft: manuscript })
const speech = z.object({
  role: short,
  question: note,
  reply: note,
  retry: z.boolean(),
  pending: z.boolean().optional(),
  consulted: z.boolean().optional(),
  at: instant,
  para: id,
})
export const dossierSchema = z
  .object({
    draft: manuscript,
    recording: run.optional(),
    thought: idea.optional(),
    versions: z.array(version).max(40),
    ideas: z.array(idea).max(100),
    runs: z.array(run).max(60),
    practice: z.array(speech).max(80),
  })
  .refine((d) =>
    [d.runs, d.ideas].every((rows) => new Set(rows.map((r) => r.id)).size === rows.length),
  )
export type Dossier = z.infer<typeof dossierSchema>
export type Citation = z.infer<typeof citationSchema>
export type Draft = z.infer<typeof manuscript>
export type Paragraph = z.infer<typeof part>
export type Idea = z.infer<typeof idea>
export type DataRun = z.infer<typeof run>
export type EvidenceLink = z.infer<typeof related>
export const uid = () => crypto.randomUUID()
export const section = (heading = ''): Paragraph => ({
  id: uid(),
  heading,
  text: '',
  speak: '',
  links: [],
  run: '',
  reason: '',
  ignored: [],
})
export const newManuscript = (goal: string): Dossier => ({
  draft: {
    title: goal.slice(0, 180),
    author: '',
    audience: '',
    rubric: '',
    limit: '',
    paragraphs: [section('发现')],
  },
  versions: [],
  ideas: [],
  runs: [],
  practice: [],
})
export const newIdea = (author: string): Idea => {
  const id = uid()
  return {
    id,
    origin: id,
    author,
    angle: '',
    common: '',
    difference: '',
    counter: '',
    measure: '',
    cost: '',
    status: '待验证',
    reason: '',
    at: Date.now(),
    links: [],
  }
}
export const experiment = (): DataRun => ({
  id: uid(),
  name: '',
  unit: '',
  raw: '',
  why: '',
  omitted: [],
  condition: '',
  observed: '',
  failure: '',
  next: '',
  links: [],
  at: Date.now(),
})
