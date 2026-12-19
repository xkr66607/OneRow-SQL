import params from '../../resources/guide-helper.json' with { type: 'json' }
import corpus from '../../resources/guidance.json' with { type: 'json' }
import { z } from 'zod'
import { scopeQuestion } from './catalog.ts'
import type { Entry } from './model.ts'
export const methods = corpus
export type Method = (typeof corpus)[number]
const at = z.int().min(0).max(8640000000000000)
export const guideSchema = z.object({
  id: z.uuid(),
  at,
  version: z.int().positive(),
  revision: z.int().positive(),
  question: z.string().max(600),
  tried: z.string().max(900),
  pick: z.string().max(24),
  step: z.int().min(0).max(3),
  segment: z.int().min(-1).max(50000),
  checked: z.boolean(),
  contrast: z.boolean(),
  compare: z.boolean(),
  test: z.string().max(100),
  verify: z.boolean(),
  own: z.string().max(1800),
  next: z.string().max(600),
  shared: z.boolean(),
  done: z.boolean(),
})
export type Session = z.infer<typeof guideSchema>
export function startGuide(e: Entry, question = e.prompt): Session {
  return {
    id: crypto.randomUUID(),
    at: Date.now(),
    question: question.slice(0, 600),
    tried: '',
    pick: '',
    step: 0,
    segment: -1,
    checked: false,
    contrast: false,
    compare: false,
    test: '',
    verify: false,
    own: '',
    next: '',
    shared: false,
    done: false,
    version: e.version,
    revision: e.sourceRevision ?? 1,
  }
}
export function currentGuide(e: Entry, g: Session) {
  return (
    !e.archived && !e.verify && g.version === e.version && g.revision === (e.sourceRevision ?? 1)
  )
}
export function storeGuide(e: Entry, s: Session) {
  if (!currentGuide(e, s)) throw Error('原材料已变更。保留原记录，请重新指定依据。')
  const prior = e.guidance ?? []
  if (prior.length >= 40 && !prior.some((x) => x.id === s.id))
    throw Error('已保留 40 轮，请先删除一轮旧讨论。')
  return { ...e, guidance: [s, ...prior.filter((x) => x.id !== s.id)] }
}
// Short labelled examples, not web pages or the student's answers. The
// vocabulary and document frequencies are rebuilt locally once on startup.
const stop = new Set(params.stop)
export function terms(s: string) {
  const clean = s
    .normalize('NFKC')
    .toLowerCase()
    .replace(
      /为什么|怎么办|怎么|可以|应该|怎样|什么|请问|是否|理解|解释|如果|根据|材料|请帮我|问题|说明|如何|这个|一下|这里|请教|告诉我/g,
      ' ',
    )
  const word = clean.match(/[a-z][a-z0-9_]+|[\u3400-\u9fff]+/g) ?? []
  const out = new Set<string>()
  for (const v of word) {
    if (/^[a-z]/.test(v)) out.add(v)
    else
      for (let i = 1; i < v.length; i++) {
        const w = v.slice(i - 1, i + 1)
        if (!stop.has(w)) out.add(w)
        if (i >= 2 && !stop.has(v.slice(i - 2, i + 1))) out.add(v.slice(i - 2, i + 1))
      }
  }
  return out
}
const rows = corpus.flatMap((m) =>
  [...m.examples, m.label, m.method].map((ex) => ({ m, words: terms(ex) })),
)
const count = new Map<string, number>()
for (const r of rows) for (const w of r.words) count.set(w, (count.get(w) ?? 0) + 1)
const idf = (v: string) => 1 + Math.log((rows.length + 1) / (1 + (count.get(v) ?? 0)))
function sum(s: Set<string>) {
  let norm = 0
  for (const w of s) norm += idf(w) ** 2
  return norm
}
const vectors = rows.map((r) => ({ ...r, size: sum(r.words) }))
function intersection(a: Set<string>, b: Set<string>) {
  return new Set([...a].filter((v) => b.has(v)))
}
const topics: Record<string, string[]> = params.topics
export function classify(input: string) {
  if (scopeQuestion(input)) return []
  const sample = input.slice(0, 1400).normalize('NFKC').toLowerCase()
  const parts = new Set(sample.match(/[a-z][a-z0-9_]*/g))
  const simultaneous =
    (sample.match(/=/g)?.length ?? 0) >= 2 &&
    /x/.test(sample) &&
    /y/.test(sample) &&
    !/化简|恒等式|证明/.test(sample)
  const math = simultaneous
    ? ' 方程组 '
    : /[a-z][ ²³]*[+\-*\/=×÷^]|[a-z]\)[²³^]/i.test(input)
      ? ' 代数式 化简等式 '
      : ''
  const q = new Set([...terms(input.slice(0, 1400) + math)].filter((k) => count.has(k)))
  if (!/循环|代码|执行|python|[:(]|遍历|输出/.test(sample)) {
    for (const key of ['for', 'while', 'break', 'continue', 'range']) q.delete(key)
  }
  const norm = sum(q)
  // A domain term can occur only in a chapter glossary, so retain that signal even without neighbours.
  const rankings = vectors
    .map((r) => {
      const features = intersection(r.words, q)
      const similarity = features.size ? sum(features) / Math.sqrt(norm * r.size) : 0
      return { m: r.m, features, similarity }
    })
    .filter((x) => x.similarity > 0)
    .sort((a, b) => b.similarity - a.similarity)
    .slice(0, 10)
  return corpus
    .map((m) => {
      const votes = rankings.filter((x) => x.m === m)
      const keys = (topics[m.unit] ?? []).filter((k) =>
        /^[a-z]/.test(k) ? parts.has(k) : sample.includes(k),
      )
      if (simultaneous && m.unit === 'rlin4') keys.unshift('两个未知量、多条等式')
      const bonus = keys.length
        ? keys.every((k) => /^[a-z]/.test(k)) &&
          !/循环|代码|执行|python|[:(]|遍历|输出/.test(sample)
          ? 0
          : 0.24
        : 0
      const score = votes.reduce((s, x) => s + x.similarity * x.similarity, bonus)
      const cues = [...new Set([...keys, ...votes.flatMap((x) => [...x.features])])].slice(0, 4)
      return { m, score, cues }
    })
    .filter((x) => x.score >= 0.065)
    .sort((a, b) => b.score - a.score)
    .slice(0, 3)
}
// Similarities rank possible methods, they are not probabilities.
export function askDirection(rows: { score: number }[]) {
  return !!rows.length && (rows[0].score < 0.2 || rows[0].score - (rows[1]?.score ?? 0) < 0.08)
}
export function candidates(source: { text: string; id: string }[], query: string) {
  const q = terms(query.slice(0, 600))
  if (!q.size) return []
  return source
    .map((v, i) => {
      const match = intersection(terms(v.text), q)
      return { i, score: match.size / Math.sqrt(32 + v.text.length), words: [...match].slice(0, 4) }
    })
    .filter((v) => v.score > 0)
    .sort((a, b) => b.score - a.score)
    .slice(0, 4)
}
export function suggested(question: string, tried: string, material: string) {
  const query = question + ' ' + tried
  if (scopeQuestion(query)) return []
  const own = classify(query)
  return own.length ? own : classify(material)
}
export function checkWords(m: Method, s: string) {
  return m.criteria.map((category) => {
    const words = category.split(',')
    const used = words.find((w) => s.includes(w))
    return { label: words[0], used }
  })
}
export const basic: Method = params.basic
