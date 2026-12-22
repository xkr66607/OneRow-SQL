import {
  type Entry,
  type Library,
  sentences,
  clock,
  permit,
  type Permission,
  day,
} from './model.ts'
import { retainPrivate } from './private-cues.ts'
import { locator } from './edition.ts'
import { shifted } from './film.ts'

export type SourceField = Permission['field']
export const compact = (s: string) => s.normalize('NFKC').toLowerCase().replace(/\s+/gu, '')
export function discover(e: Entry) {
  return (
    !e.local &&
    !e.archived &&
    !e.verify &&
    !e.attempts.at(-1)?.dispute &&
    e.kind !== 'cover' &&
    e.kind !== 'cloze' &&
    !e.draft &&
    !e.film
  )
}
export function rows(e: Entry, k: SourceField) {
  return sentences(k === '原文' ? e.text : e.note)
}
export function authorised(e: Entry) {
  const p = e.permit
  if (!p || !discover(e) || p.version !== e.version || p.revision !== (e.sourceRevision ?? 1))
    return
  const list = rows(e, p.field)
  return p.segments.every((i) => !!list[i]) ? p : undefined
}
export function grant(e: Entry, k: SourceField, ids: number[], at = Date.now()): Entry {
  const list = rows(e, k)
  if (!discover(e) || !ids.length || ids.some((i) => !list[i]))
    throw Error('请核对可以选用的原句。')
  return {
    ...e,
    permit: permit.parse({
      id: crypto.randomUUID(),
      version: e.version,
      revision: e.sourceRevision ?? 1,
      at,
      field: k,
      segments: [...new Set(ids)].sort((a, b) => a - b),
    }),
  }
}
// A restore cannot create a new grant. Editing the selected note revokes the entire grant.
export function retire(old: Entry | undefined, e: Entry) {
  if (e.privateRecall && !retainPrivate(old, e)) e = { ...e, privateRecall: undefined }
  const p = e.permit
  if (!p) return e
  if (
    !old ||
    !authorised(e) ||
    old.local ||
    old.archived ||
    old.verify ||
    e.version !== old.version ||
    e.sourceRevision !== old.sourceRevision ||
    e.text !== old.text ||
    e.note !== old.note ||
    old.course !== e.course ||
    JSON.stringify(old.courseLinks ?? []) !== JSON.stringify(e.courseLinks ?? []) ||
    old.prompt !== e.prompt
  )
    return { ...e, permit: undefined }
  return e
}
export const equalKey = (s: string) =>
  s
    .normalize('NFC')
    .replace(/[\uff01-\uff5e]/gu, (c) => String.fromCharCode(c.charCodeAt(0) - 0xfee0))
    .trim()
    .replace(/\s+/gu, ' ')
export function sameText(entries: Entry[]) {
  const sets = new Map<string, Entry[]>()
  for (const e of entries) {
    if (!discover(e)) continue
    const key = equalKey(e.text)
    if (key.length < 8) continue
    if (!sets.has(key)) sets.set(key, [])
    sets.get(key)!.push(e)
  }
  return Array.from(sets.values()).filter((v) => v.length > 1)
}
export function terms(q: string) {
  const parts =
    compact(q)
      .replace(
        /当时|关于|这份|那份|我要|原文|笔记|曾经|写了|说过|记了|记的|哪些|提到|怎么|为什么|什么|帮我|找一下|里面|认为|看过|我对|还记得/g,
        ' ',
      )
      .match(/[\u3400-\u9fff]+|[a-z0-9]+/gu) ?? []
  const literal = parts.join('')
  const words = new Set<string>()
  for (const piece of parts) {
    if (piece.length <= 2 || /^[a-z0-9]/.test(piece)) {
      if (!/^[的么了呢吗我]$/.test(piece)) words.add(piece)
      continue
    }
    for (let i = 0; i + 1 < piece.length; i++) words.add(piece.slice(i, i + 2))
  }
  return { literal, words: [...words].slice(0, 30) }
}
function match(s: string, target: ReturnType<typeof terms>, strict: boolean) {
  if (!target.words.length) return 0
  const v = compact(s)
  if (target.literal && v.includes(target.literal)) return 1000
  const hits = target.words.reduce((n, t) => n + Number(v.includes(t)), 0)
  return hits >= Math.max(1, Math.ceil(target.words.length * (strict ? 0.55 : 0.4)))
    ? Math.round((hits * 100) / target.words.length)
    : 0
}
export type Hit = {
  kind: '资料' | '长文' | '视频'
  id: string
  title: string
  course: string
  at: number
  updated: number
  where: string
  field: string
  text: string
  rank: number
  index: number
  permit?: string
  edition?: number
  time?: number
  version?: number
  revision?: number
}
export const findKey = (h: Hit) =>
  [h.kind, h.id, h.field, h.index, h.edition ?? '', h.permit ?? ''].join(':')
export type Filter = {
  category: string
  course: string
  from: number
  until: number
  movies: boolean
}
export const wide: Filter = {
  category: '',
  course: '',
  from: 0,
  until: Number.MAX_SAFE_INTEGER,
  movies: false,
}
export function entryHits(e: Entry, target: ReturnType<typeof terms>, mirror: boolean): Hit[] {
  if (!discover(e)) return []
  const p = authorised(e)
  if (mirror && !p) return []
  const media = e.media
  const header =
    media?.kind === 'audio'
      ? '标记 ' + clock(media.at)
      : media?.kind === 'pdf'
        ? '第 ' + media.page + ' 页'
        : media?.kind === 'image'
          ? '原图'
          : mirror
            ? ''
            : e.sourceName
  const title = [
    e.prompt,
    e.course,
    ...(e.courseLinks ?? []),
    e.sourceName,
    media?.name,
    e.lecture?.speaker,
    e.lecture?.chapter,
  ]
    .filter(Boolean)
    .join(' ')
  const base = {
    kind: '资料' as const,
    id: e.id,
    title: e.prompt,
    course: e.course,
    at: e.created,
    updated: e.updated,
    version: e.version,
    revision: e.sourceRevision ?? 1,
  }
  const hits: Hit[] = []
  function field(k: SourceField) {
    const list = rows(e, k)
    const indices = mirror ? p!.segments : list.map((_, i) => i)
    for (const i of indices) {
      const v = list[i].text
      const rank = match(v, target, mirror)
      if (!rank) continue
      const where = [header, k + ' S' + (i + 1), 'v' + e.version].filter(Boolean).join(' · ')
      hits.push({
        ...base,
        field: k,
        where,
        text: v,
        rank,
        index: i,
        permit: mirror ? p?.id : undefined,
      })
    }
  }
  if (mirror) field(p!.field)
  else {
    field('原文')
    field('笔记')
    const score = match(title, target, false)
    if (!hits.length && score)
      hits.push({
        ...base,
        field: '题名',
        where: header || '题名',
        text: media?.name || e.prompt,
        rank: score,
        index: -1,
      })
  }
  return hits.sort((a, b) => b.rank - a.rank).slice(0, mirror ? 5 : 3)
}
export function searchAll(lib: Library, q: string, mirror = false, filter = wide) {
  const target = terms(q)
  if (!target.words.length) return []
  const results: Hit[] = []
  const accept = (type: string, at: number, course: string) =>
    (!filter.category || type === filter.category) &&
    (!filter.course || compact(course).includes(compact(filter.course))) &&
    at >= filter.from &&
    at < filter.until
  for (const e of lib.entries) {
    const type =
      e.media?.kind === 'audio'
        ? '录音'
        : e.media?.kind === 'image'
          ? '图片'
          : e.media?.kind === 'pdf'
            ? 'PDF'
            : '文字'
    if (
      accept(type, e.created, e.course) ||
      (!mirror && e.courseLinks?.some((name) => accept(type, e.created, name)))
    )
      results.push(...entryHits(e, target, mirror))
  }
  if (!mirror) {
    for (const b of lib.volumes.list)
      if (!b.lock) {
        b.editions.forEach((ed, v) => {
          if (!accept('长文', ed.at, b.course)) return
          const header = {
            kind: '长文' as const,
            id: b.id,
            at: ed.at,
            title: b.title,
            course: b.course,
            updated: b.updated,
            edition: v,
          }
          const best: Hit[] = []
          ed.lines.forEach((l, i) => {
            const rank = match(l.t, target, false)
            if (rank && (!best.length || best.length < 3 || rank > best[best.length - 1].rank)) {
              best.push({
                ...header,
                field: '长文',
                index: i,
                where: locator(b, { v, i }),
                text: l.t,
                rank,
              })
              best.sort((x, y) => y.rank - x.rank).splice(3)
            }
          })
          const score = match(
            [b.course, b.title, ed.label, ed.author, ed.publisher, ed.code].join(' '),
            target,
            false,
          )
          if (!best.length && score)
            best.push({
              ...header,
              field: '书目',
              index: 0,
              where: ed.label,
              text: ed.author || b.title,
              rank: score,
            })
          results.push(...best)
        })
      }
    if (filter.movies)
      for (const m of lib.films.list)
        if (accept('视频', m.updated, '')) {
          const sub: Hit[] = []
          for (const line of shifted(m)) {
            const rank = match(line.text, target, false)
            if (rank)
              sub.push({
                kind: '视频',
                id: m.id,
                title: m.title,
                course: '',
                at: m.updated,
                updated: m.updated,
                field: '字幕',
                where: clock(line.start),
                text: line.text,
                index: line.i,
                rank,
                time: line.start,
              })
          }
          results.push(...sub.sort((a, b) => b.rank - a.rank).slice(0, 3))
        }
  }
  return results.sort((a, b) => b.rank - a.rank || b.at - a.at || a.index - b.index).slice(0, 80)
}
export function combine(rows: Hit[]) {
  const groups = new Map<string, Hit[]>()
  for (const h of rows) {
    const key = equalKey(h.text)
    if (!groups.has(key)) groups.set(key, [])
    groups.get(key)!.push(h)
  }
  return Array.from(groups.values())
}
export function differences(rows: Hit[]) {
  const seen = new Map<string, Hit[]>()
  for (const h of rows) {
    const t = equalKey(h.text),
      k = t.replace(/[+-]?\d+(?:\.\d+)?/g, '#')
    if (k === t || k.replace(/#/g, '').length < 5) continue
    const group = seen.get(k) ?? []
    if (!group.some((v) => equalKey(v.text) === t)) group.push(h)
    seen.set(k, group)
  }
  return [...seen.values()].filter((v) => v.length > 1)
}
export function present(lib: Library, h: Hit) {
  const e = lib.entries.find((x) => x.id === h.id)
  if (!e || !discover(e) || !h.permit) return false
  const p = authorised(e)
  return (
    !!p &&
    p.id === h.permit &&
    p.field === h.field &&
    e.version === h.version &&
    e.updated === h.updated &&
    p.segments.includes(h.index) &&
    rows(e, p.field)[h.index]?.text === h.text
  )
}
export function digest(lib: Library, rows: Hit[]) {
  if (!rows.length || rows.length > 16 || rows.some((h) => !present(lib, h)))
    throw Error('来源、版本或授权已变，请重新选择。')
  return [
    '拾问 · 本人授权的笔记摘录',
    '本机按原句摘录，只代表当时选取的材料。',
    ...rows.map(
      (r, i) =>
        '\n[' +
        (i + 1) +
        '] ' +
        r.title +
        ' / ' +
        r.course +
        ' / ' +
        day(r.at) +
        '\n' +
        r.where +
        '\n' +
        r.text,
    ),
  ].join('\n')
}
export function range(q: string, from = '', until = '', today = new Date()) {
  const offset = (days: number) =>
    new Date(today.getFullYear(), today.getMonth(), today.getDate() + days).getTime()
  const thisWeek = (today.getDay() + 6) % 7
  const dates: Record<string, [number, number]> = {
    今天: [offset(0), offset(1)],
    昨天: [offset(-1), offset(0)],
    前天: [offset(-2), offset(-1)],
    上周: [offset(-thisWeek - 7), offset(-thisWeek)],
    本周: [offset(-thisWeek), offset(1)],
    最近七天: [offset(-6), offset(1)],
    上个月: [
      new Date(today.getFullYear(), today.getMonth() - 1, 1).getTime(),
      new Date(today.getFullYear(), today.getMonth(), 1).getTime(),
    ],
    去年: [
      new Date(today.getFullYear() - 1, 0, 1).getTime(),
      new Date(today.getFullYear(), 0, 1).getTime(),
    ],
  }
  const time = Object.keys(dates).find((t) => q.includes(t))
  const [a, b] = time ? dates[time] : [0, wide.until]
  const date = new Date((until || '2000-01-01') + 'T00:00:00')
  date.setDate(date.getDate() + 1)
  return {
    term: time ? q.replace(time, ' ') : q,
    time,
    from: Math.max(a, from ? Date.parse(from + 'T00:00:00') : 0),
    until: Math.min(b, until ? date.getTime() : wide.until),
  }
}
