import { recover } from './recover.ts'
import { z } from 'zod'
import raw from '../../resources/handbook.json' with { type: 'json' }
export const subjects = raw
export type Subject = (typeof raw)[number]
export type Unit = Subject['chapters'][number]
export type Exercise = Unit['questions'][number]
export const edition = '2026.12-r1'
export const allUnits = subjects.flatMap((b) => b.chapters)
export const units = new Map(allUnits.map((u) => [u.id, u]))
export const questions = new Map(
  allUnits.flatMap((u) => u.questions.map((q) => [q.id, q] as const)),
)
export const parentOf = (unit: string) =>
  subjects.find((b) => b.chapters.some((u) => u.id === unit))
export const subjectOf = (id: string) => subjects.find((b) => b.id === id)
export const chapterId = (id: string) => id.split('-')[0]
export const sections = [
  '讲义',
  '公式与方法',
  '复习提纲',
  '期中模拟',
  '期末模拟',
  '我的标注',
] as const
export const labels = {
  drill: '章节练习',
  middle: '期中模拟',
  final: '期末模拟',
  mistake: '薄弱点重练',
  next: '换题',
} as const
const id = z.string().max(64)
const ts = z.int().min(0).max(8640000000000000)
const answer = z.string().max(1600)
const uid = z.uuid()
const mark = z.object({
  unit: id,
  at: ts,
  where: z.int().min(0).max(3),
  text: z.string().max(4000),
  other: z.array(z.string().max(4000)).max(100).optional(),
  star: z.boolean(),
})
const item = z.object({
  id,
  reply: answer,
  help: z.boolean(),
  self: z.enum(['', 'pass', 'retry']),
  prompt: z.string().max(2000),
  answer: z.string().max(1000),
  why: z.string().max(2000),
})
const paper = z
  .object({
    id: uid,
    recovered: uid.optional(),
    book: id,
    name: z.string().max(120),
    edition: id,
    mode: z.enum(['drill', 'middle', 'final', 'mistake', 'next']),
    updated: ts,
    started: ts,
    finished: ts,
    index: z.int().nonnegative(),
    rows: z.array(item).min(1).max(100),
  })
  .refine((v) => v.index < v.rows.length && new Set(v.rows.map((x) => x.id)).size === v.rows.length)
export const handSchema = z
  .object({
    cleared: z.array(id).max(3000).optional(),
    marks: z.array(mark).max(3000),
    papers: z.array(paper).max(1000),
    removed: z.array(uid).max(10000),
    last: id,
    category: z.enum(sections),
    subject: id,
    query: z.string().max(80),
  })
  .refine(
    (h) =>
      new Set(h.marks.map((m) => m.unit)).size === h.marks.length &&
      new Set(h.papers.map((p) => p.id)).size === h.papers.length &&
      h.papers.every((p) => !h.removed.includes(p.id)),
  )
export type Hand = z.infer<typeof handSchema>
export type Marker = z.infer<typeof mark>
export type Paper = z.infer<typeof paper>
export type Reply = z.infer<typeof item>
export type Kind = Paper['mode']
export const emptyHand = (): Hand => ({
  marks: [],
  papers: [],
  removed: [],
  last: '',
  subject: '',
  category: '讲义',
  query: '',
})
export function joinHand(local: Hand, incoming: Hand): Hand {
  const keep = new Set([...local.papers.map((p) => p.id), ...local.removed]),
    known = new Set(local.marks.map((m) => m.unit))
  const cleared = [
    ...new Set([
      ...(local.cleared ?? []),
      ...(incoming.cleared ?? []).filter((id) => !known.has(id)),
    ]),
  ]
  const marks = local.marks.map((m) => {
    const other = incoming.marks.find((x) => x.unit === m.unit)
    if (!other) return m
    const all = [
      ...new Set(
        [...(m.other ?? []), other.text, ...(other.other ?? [])].filter((t) => t && t !== m.text),
      ),
    ]
    return { ...m, star: m.star || other.star, other: all.length ? all : undefined }
  })
  marks.push(...incoming.marks.filter((m) => !known.has(m.unit) && !cleared.includes(m.unit)))
  return {
    ...local,
    cleared,
    papers: recover(local.papers, local.removed, incoming.papers),
    removed: [...local.removed, ...incoming.removed.filter((id) => !keep.has(id))],
    marks,
    last: local.last || (cleared.includes(incoming.last) ? '' : incoming.last),
  }
}
export function categoryOf(value: string, current: Hand['category'] = '讲义') {
  return value.includes('期末')
    ? '期末模拟'
    : value.includes('期中')
      ? '期中模拟'
      : value.includes('提纲')
        ? '复习提纲'
        : value.includes('公式')
          ? '公式与方法'
          : value.includes('讲义')
            ? '讲义'
            : current
}
const normalize = (s: string) =>
  s
    .normalize('NFKC')
    .toLowerCase()
    .replace(/[\s、:：·，,。]/gu, '')
function rankTopic(topic: string, q: string) {
  const name = normalize(topic)
  return name === q ? 3 : name.startsWith(q) ? 2 : name.includes(q) ? 1 : 0
}

export function matching(query: string, selected = '') {
  let q = normalize(query)
  if (/^(微积分基本公式|牛顿[-—]?莱布尼茨公式?)$/.test(q)) q = '定积分'
  const hasAll = q.includes('期末') || q.includes('模拟卷') || q.includes('期中')
  if (hasAll || q.length > 1)
    q = q.replace(
      /期中|期末|模拟|试卷|公式表|公式与方法|公式|讲义|提纲|复习|解析|习题|资料|练习|考试|题库|卷/g,
      '',
    )
  return subjects
    .filter((b) => !selected || selected === b.id)
    .map((b) => {
      const common = !q || normalize(b.name + b.keywords).includes(q)
      const chapters = b.chapters.filter(
        (c) =>
          common ||
          [c.topic, c.idea, c.rule, c.example, c.trap, ...c.questions.map((q) => q.prompt)].some(
            (x) =>
              (q === '定积分' ? normalize(x).replaceAll('不定积分', '') : normalize(x)).includes(q),
          ),
      )
      if (q) chapters.sort((a, b) => rankTopic(b.topic, q) - rankTopic(a.topic, q))
      return { b, chapters }
    })
    .filter((g) => g.chapters.length)
}
export function numberValue(raw: string) {
  const s = raw.trim().normalize('NFKC').replace(/−/g, '-')
  if (!/^[+-]?(?:\d{1,10}(?:\.\d{1,10})?|\.\d{1,10})(?:\/[+-]?\d{1,10})?$/.test(s)) return null
  const [top, bottom = '1'] = s.split('/')
  return Number(bottom) === 0 ? null : Number(top) / Number(bottom)
}
export function graded(r: Reply) {
  if (!r.reply.trim()) return 'skip'
  const v = numberValue(r.answer)
  if (v === null) return r.self || 'open'
  const a = numberValue(r.reply)
  if (a === null) return r.self || 'open'
  return Math.abs(a - v) <= 1e-9 ? 'pass' : 'retry'
}
export function mistakes(h: Hand, book: string) {
  const seen = new Set<string>(),
    result: string[] = []
  for (const p of [...h.papers]
    .filter((x) => x.book === book && x.finished && x.edition === edition)
    .sort((a, b) => b.finished - a.finished)) {
    for (const r of p.rows) {
      if (seen.has(r.id) || graded(r) === 'skip') continue
      seen.add(r.id)
      if (graded(r) === 'retry' && questions.has(r.id)) result.push(r.id)
    }
  }
  return result
}
export function paperFor(
  book: Subject,
  mode: Kind,
  chapters: string[],
  ids: string[] = [],
  at = Date.now(),
): Paper {
  const chosen = book.chapters.filter((u) => chapters.includes(u.id))
  const all = chosen.flatMap((u) => u.questions)
  const list =
    mode === 'drill'
      ? all
      : mode === 'middle'
        ? chosen.map((u) => u.questions[0])
        : mode === 'final'
          ? chosen.flatMap((u, i) =>
              i % 3 === 2 || i === chosen.length - 1
                ? [u.questions[1], u.questions[2]]
                : [u.questions[1]],
            )
          : all.filter((q) => ids.includes(q.id))
  if (!list.length) throw Error('请选择至少一个可用的章节。')
  return {
    id: crypto.randomUUID(),
    started: at,
    updated: at,
    finished: 0,
    book: book.id,
    mode,
    edition,
    name: (mode === 'drill' ? chosen[0].topic : book.name) + ' · ' + labels[mode],
    index: 0,
    rows: list.map((q) => ({ ...q, reply: '', help: false, self: '' })),
  }
}
export function putPaper(h: Hand, p: Paper) {
  if (h.removed.includes(p.id)) throw Error('这份答卷已删除。')
  return { ...h, papers: [p, ...h.papers.filter((x) => x.id !== p.id)] }
}
export function removePaper(h: Hand, id: string) {
  return {
    ...h,
    papers: h.papers.filter((p) => p.id !== id),
    removed: [...new Set([...h.removed, id])],
  }
}
export function finish(p: Paper, at = Date.now()): Paper {
  if (p.finished || !p.rows.some((r) => r.reply.trim())) return p
  return { ...p, finished: at, updated: at, index: 0 }
}
export function consult(h: Hand, id: string) {
  return {
    ...h,
    last: id,
    papers: h.papers.map((p) => {
      if (p.finished || !p.rows.some((r) => chapterId(r.id) === id && !r.help)) return p
      return {
        ...p,
        updated: Math.max(Date.now(), p.updated + 1),
        rows: p.rows.map((r) => (chapterId(r.id) === id ? { ...r, help: true } : r)),
      }
    }),
  }
}
export function reviewText(p: Paper) {
  if (!p.finished) throw Error('交卷后再导出核对版。')
  return [
    p.name + '　' + p.edition,
    '拾问自编 / 本人答卷。开放作答由本人对照核验。',
    ...p.rows.map((r, i) =>
      [
        i + 1 + '. ' + r.prompt,
        '我的作答　' + (r.reply || '未作答'),
        '本次　' +
          (r.help ? '借助讲义' : '未在答题中查阅') +
          (r.self ? ' · 自评' + (r.self === 'pass' ? '已理解' : '需再练') : ''),
        '参考　' + r.answer,
        '解析　' + r.why,
      ].join('\n'),
    ),
  ].join('\n\n')
}
