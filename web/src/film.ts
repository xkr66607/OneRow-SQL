import { z } from 'zod'
import { recover } from './recover.ts'

const uuid = z.uuid()
const stamp = z.int().min(0).max(8640000000000000)
const ms = z.int().min(0).max(86400000)
const text = z.string().max(1200)
const offset = z.int().min(-120000).max(120000)
const signature = z.string().regex(/^[a-f0-9]{64}$/)
const interval = z.object({ start: ms, end: ms })
export type Span = z.infer<typeof interval>
const sub = interval
  .extend({
    text: text.min(1),
    source: z.enum(['file', 'asr', 'hand']),
    corrected: z.boolean(),
    translation: text.optional(),
    shadow: interval
      .extend({ project: uuid, pending: z.boolean() })
      .refine((x) => x.start < x.end)
      .optional(),
  })
  .refine((x) => x.end > x.start)
export type Cue = z.infer<typeof sub>
const attempt = z.object({ at: stamp, reply: text, right: z.boolean() })
const note = interval
  .extend({
    id: uuid,
    note: text,
    question: text,
    answer: text,
    tries: z.array(attempt).max(100),
    caption: text,
    at: stamp,
    practice: z.boolean(),
  })
  .refine((v) => v.end > v.start && (!v.question || !!v.answer))
const chapter = interval
  .extend({ name: z.string().max(120), why: z.string().max(120), kind: z.string().max(20) })
  .refine((x) => x.end > x.start)
const playlist = z.object({
  name: z.string().min(1).max(80),
  rows: z.array(chapter).min(1).max(600),
})
const twin = z
  .object({
    id: uuid,
    other: uuid,
    a: interval,
    b: interval,
    subject: text,
    conditions: text,
    observed: text,
    next: text,
    at: stamp,
    comparable: z.boolean(),
  })
  .refine((v) => v.a.end > v.a.start && v.b.end > v.b.start)
const draft = z.object({ note: text, question: text, answer: text })
const movie = z
  .object({
    id: uuid,
    recovered: uuid.optional(),
    updated: stamp,
    digest: signature,
    title: z.string().max(180),
    duration: ms.min(300),
    bytes: z.int().positive().max(4294967296),
    scratch: draft.default(() => ({ note: '', question: '', answer: '' })),
    cached: z.boolean(),
    pos: ms,
    speed: z.number().min(0.5).max(2),
    shift: offset,
    window: interval,
    loop: z.boolean(),
    pause: z.boolean(),
    cues: z.array(sub).max(4500),
    notes: z.array(note).max(500),
    lists: z.array(playlist).max(50),
    studies: z.array(twin).max(200),
  })
  .refine(
    (f) =>
      f.pos <= f.duration &&
      f.window.end > f.window.start &&
      f.window.end <= f.duration &&
      f.cues.every(
        (c, i) =>
          (!i || c.start >= f.cues[i - 1].start) && (!c.shadow || c.shadow.end <= f.duration),
      ) &&
      new Set(f.cues.map((c) => c.shadow?.project).filter(Boolean)).size ===
        f.cues.filter((c) => c.shadow).length &&
      f.notes.every((n) => n.end <= f.duration) &&
      new Set(f.notes.map((n) => n.id)).size === f.notes.length &&
      f.lists.every((l) => l.rows.every((r) => r.end <= f.duration)) &&
      f.studies.every((r) => r.a.end <= f.duration && r.other !== f.id),
  )
export const filmSchema = z
  .object({ list: z.array(movie).max(120), removed: z.array(uuid).max(10000) })
  .refine(
    (s) =>
      new Set(s.list.map((v) => v.id)).size === s.list.length &&
      s.list.every((v) => !s.removed.includes(v.id)),
  )
export const filmPin = interval
  .extend({ id: uuid, digest: signature })
  .refine((v) => v.end > v.start)
export type GuidePin = z.infer<typeof filmPin>
export type Films = z.infer<typeof filmSchema>
export type Film = z.infer<typeof movie>
export type Take = z.infer<typeof note>
export type Pair = z.infer<typeof twin>
export type Chapter = z.infer<typeof chapter>
export const emptyFilms = (): Films => ({ list: [], removed: [] })
export function withoutLocalFiles(f: Films): Films {
  return { ...f, list: f.list.map((row) => ({ ...row, cached: false })) }
}
export function restoreFilms(a: Films, b: Films) {
  const removed = [
    ...new Set([...a.removed, ...b.removed.filter((k) => !a.list.some((x) => x.id === k))]),
  ]
  const rows = recover(withoutLocalFiles(a).list, removed, withoutLocalFiles(b).list)
  const remaining = rows.slice(a.list.length).map((v) => ({
    ...v,
    studies: v.studies.filter((pair) => {
      const original = b.list.find((item) => item.id === pair.other)
      return original && rows.some((x) => x.id === pair.other && x.digest === original.digest)
    }),
  }))
  return { list: [...a.list, ...remaining], removed }
}
export const filmId = (id: string) => 'reel/' + id
export function newFilm(
  name: string,
  bytes: number,
  digest: string,
  duration: number,
  cached: boolean,
): Film {
  return movie.parse({
    id: crypto.randomUUID(),
    title: name.slice(0, 180),
    bytes,
    digest,
    duration,
    cached,
    updated: Date.now(),
    pos: 0,
    speed: 1,
    shift: 0,
    window: { start: 0, end: Math.min(duration, 20000) },
    loop: false,
    pause: false,
    cues: [],
    notes: [],
    studies: [],
    lists: [],
  })
}
export function putFilm(set: Films, f: Film, prior?: number): Films {
  const before = set.list.find((item) => item.id === f.id)
  if (
    set.removed.includes(f.id) ||
    before?.updated !== prior ||
    (before && before.digest !== f.digest)
  )
    throw Error('另一窗口已改动或移除该课，请重新打开。')
  return { ...set, list: [f, ...set.list.filter((r) => r.id !== f.id)] }
}
export function dropFilm(set: Films, id: string): Films {
  return {
    list: set.list
      .filter((f) => f.id !== id)
      .map((f) => ({ ...f, studies: f.studies.filter((w) => w.other !== id) })),
    removed: [...new Set([...set.removed, id])],
  }
}
export function time(ms: number, full = false) {
  const n = Math.max(0, Math.round(ms))
  const v = [Math.floor(n / 3600000), Math.floor(n / 60000) % 60, Math.floor(n / 1000) % 60]
  if (!v[0] && !full) v.shift()
  return (
    v.map((x) => String(x).padStart(2, '0')).join(':') +
    (full ? '.' + String(n % 1000).padStart(3, '0') : '')
  )
}
export function fromTime(s: string) {
  const m = s.trim().match(/^(?:(\d{1,2}):)?([0-5]?\d):([0-5]\d)(?:[.,](\d{1,3}))?$/)
  if (!m) return null
  return (
    ((Number(m[1] ?? 0) * 60 + Number(m[2])) * 60 + Number(m[3])) * 1000 +
    Number((m[4] ?? '').padEnd(3, '0'))
  )
}
export function parseCues(raw: string, length: number) {
  if (raw.length > 2_000_000) throw Error('字幕超过 200 万字符，请先分段。')
  const rows: Cue[] = []
  let skipped = 0
  const parts = raw
    .replace(/^\uFEFF/, '')
    .replace(/\r\n?/g, '\n')
    .trim()
    .split(/\n[\t ]*\n+/)
  for (const part of parts) {
    const lines = part.trim().split('\n')
    if (/^(WEBVTT|STYLE|NOTE|REGION)(?:$|\s)/.test(lines[0]) && !part.includes('-->')) continue
    const i = lines.findIndex((x) => x.includes('-->'))
    if (i < 0) {
      skipped++
      continue
    }
    const [a, b] = lines[i].trim().split('-->')
    const start = fromTime(a),
      end = fromTime(b?.trim().split(/\s/)[0] ?? '')
    const body = lines
      .slice(i + 1)
      .join('\n')
      .replace(/<[^<>\n]{1,90}>/g, '')
      .replace(/&lt;/g, '<')
      .replace(/&gt;/g, '>')
      .replace(/&amp;/g, '&')
      .trim()
    if (
      start === null ||
      end === null ||
      start >= length ||
      end <= start ||
      !body ||
      body.length > 1200
    ) {
      skipped++
      continue
    }
    rows.push({ start, end: Math.min(length, end), text: body, source: 'file', corrected: false })
  }
  if (!rows.length) throw Error('没有落在这段视频内的有效字幕，请检查时间和 UTF-8 编码。')
  if (rows.length > 4500) throw Error('字幕超过 4500 句，请按课次拆开。')
  return { rows: rows.sort((a, b) => a.start - b.start), skipped }
}
export function shifted(f: Film) {
  return f.cues
    .map((c, i) => ({
      ...c,
      i,
      start: Math.max(0, c.start + f.shift),
      end: Math.min(f.duration, c.end + f.shift),
    }))
    .filter((c) => c.end > c.start)
}
// Only the film keeps this link. Projects and exported practice notes have no film payload.
export function captionBody(c: Cue) {
  return [c.text, c.translation].filter(Boolean).join('\n')
}
export function correctCaption(c: Cue, source: string, translation: string): Cue {
  const text = source.trim(),
    second = translation.trim()
  if (!text || text.length > 1200 || second.length > 1200)
    throw Error('请核对原句，两栏各不超过 1200 字。')
  const changed = c.text !== text || (c.translation ?? '') !== second
  return {
    ...c,
    text,
    translation: second || undefined,
    corrected: true,
    shadow: c.shadow && changed ? { ...c.shadow, pending: true } : c.shadow,
  }
}
export function outdated(c: Cue) {
  return !!c.shadow && (c.shadow.pending || c.start !== c.shadow.start || c.end !== c.shadow.end)
}
export function attachVoice(f: Film, c: Cue & { i: number }, project: string): Cue[] {
  const live = shifted(f).find((v) => v.i === c.i)
  if (
    !c.corrected ||
    !live ||
    !live.corrected ||
    live.text !== c.text ||
    live.translation !== c.translation ||
    live.start !== c.start ||
    live.end !== c.end
  )
    throw Error('字幕或时间有改动，请先听原声并核对。')
  if (f.cues.some((v, i) => v.shadow?.project === project && i !== c.i))
    throw Error('本次跟读已绑定其他原声。')
  return f.cues.map((v, i) =>
    i === c.i ? { ...v, shadow: { project, start: c.start, end: c.end, pending: false } } : v,
  )
}
export function subText(f: Film) {
  return (
    'WEBVTT\n\n' +
    shifted(f)
      .map(
        (c) =>
          time(c.start, true) +
          ' --> ' +
          time(c.end, true) +
          '\n' +
          captionBody(c)
            .replaceAll('&', '&amp;')
            .replaceAll('<', '&lt;')
            .replaceAll('>', '&gt;')
            .replace(/\n+/g, '\n'),
      )
      .join('\n\n') +
    '\n'
  )
}
export function capAt(rows: readonly Span[], at: number) {
  let lo = 0,
    hi = rows.length
  while (lo < hi) {
    const m = (lo + hi) >> 1
    if (rows[m].start <= at) lo = m + 1
    else hi = m
  }
  for (let i = lo - 1; i >= 0; i--) if (at < rows[i].end) return i
  return -1
}
export const overlaps = (a: Span, b: Span) => a.end > b.start && a.start < b.end
export const spanLabel = (r: Span) => time(r.start) + ' – ' + time(r.end)
export const sumTime = (rows: Span[]) => rows.reduce((n, v) => n + v.end - v.start, 0)
export function covered(rows: Span[]) {
  const ordered = [...rows].sort((a, b) => a.start - b.start)
  let cursor = 0,
    total = 0
  for (const r of ordered) {
    total += Math.max(0, r.end - Math.max(cursor, r.start))
    cursor = Math.max(cursor, r.end)
  }
  return total
}
export function segmentKind(text: string) {
  const s = text.replace(/\s/g, '')
  if (/^(例题|例[一二三四五六七八九十0-9]|举例|案例|练习题|课堂练习|接下来.{0,4}例题)/.test(s))
    return '例题'
  if (/^(证明|推导|推论|证[:：]|第.{1,2}种证明|定理)/.test(s)) return '推导'
  if (/^(定义|概念|预备知识|回顾|小结|总结|第.{1,4}[节章讲]|知识点)/.test(s)) return '讲解'
  return ''
}
export function chapters(f: Film) {
  const rows = shifted(f),
    result: Chapter[] = []
  const add = (start: number, name: string, kind: string, why: string) => {
    const previous = result.at(-1)
    if (previous && previous.start === start) {
      result.pop()
    } else if (previous) previous.end = start
    result.push({ name: name.slice(0, 76), start, end: f.duration, kind, why })
  }
  if (!rows.length) {
    for (let start = 0; start < f.duration; start += 300000)
      add(start, '时间段 ' + (result.length + 1), '时间', '未提供字幕，按 5 分钟划分')
    return result
  }
  add(0, '开头', '时间', '第一条字幕之前')
  for (const [i, row] of rows.entries()) {
    const kind = segmentKind(row.text),
      prev = result.at(-1)!
    const start = i === 0 && row.start < 2000 ? 0 : row.start
    if (
      kind ||
      !i ||
      (prev.kind === '时间' &&
        (start - prev.start >= 300000 || row.start - rows[i - 1].end > 24000))
    )
      add(
        start,
        row.text,
        kind || '时间',
        kind ? '字幕出现「' + row.text.slice(0, 8) + '」' : '按时间或停顿拆分',
      )
  }
  return result
}
export function chooseChapters(rows: Chapter[], kind: string, budget: number) {
  const selected: Chapter[] = [],
    omitted: Chapter[] = []
  let used = 0
  for (const r of rows) {
    const duration = r.end - r.start
    if ((kind !== '全部' && kind !== r.kind) || duration + used > budget) omitted.push(r)
    else {
      selected.push(r)
      used += duration
    }
  }
  return { selected, omitted, used }
}
// Check the requested question before stopping its clip, even on the same timer tick.
export const endToleranceMs = 22
export function dueClipQuestion(
  notes: Take[],
  visited: Set<string>,
  from: number,
  at: number,
  requested = '',
) {
  return notes.find(
    (n) =>
      n.question &&
      from <= n.end &&
      at >= n.end - endToleranceMs &&
      (requested ? n.id === requested : !visited.has(n.id) && at - from < 1600),
  )
}
export function takeQuiz(item: Take, reply: string, at = Date.now()): Take {
  const norm = (s: string) => s.normalize('NFKC').trim().replace(/\s+/g, ' ')
  if (!reply.trim() || !item.answer || !item.question || reply.length > 1200) return item
  if (item.tries.length >= 100) throw Error('这道题已保留 100 次，建议另建一道。')
  return {
    ...item,
    tries: [...item.tries, { reply, at, right: norm(reply) === norm(item.answer) }],
  }
}
export function mediaReport(f: Film) {
  return [
    '# ' + f.title,
    '本机学习记录 · ' + time(f.duration),
    '字幕和个人摘记可能有出入，请对照原片。未含媒体文件。',
    '',
    ...chapters(f).map((c) => spanLabel(c) + '　' + c.name),
    ...f.notes.map(
      (n) =>
        '\n' +
        spanLabel(n) +
        '\n' +
        n.caption +
        '\n' +
        n.note +
        (n.question
          ? '\n插题　' +
            n.question +
            '\n本人参考　' +
            n.answer +
            '\n' +
            n.tries.map((a) => a.reply + (a.right ? ' · 符合原词' : ' · 不同')).join('\n')
          : ''),
    ),
    ...f.studies.map(
      (v) =>
        '\n本人练习　' +
        v.subject +
        '\n本次 ' +
        spanLabel(v.a) +
        ' / 另一次 ' +
        spanLabel(v.b) +
        '\n条件　' +
        v.conditions +
        '\n自评　' +
        v.observed +
        '\n再练　' +
        v.next,
    ),
  ].join('\n')
}
