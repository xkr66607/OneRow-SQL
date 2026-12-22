import { z } from 'zod'
import dictionary from '../../resources/lexicon.json' with { type: 'json' }
export const glossary = dictionary
export type TermCard = (typeof glossary)[number]
export const word = (id: string) => glossary.find((c) => c.id === id)
export function suggestTerms(source: string) {
  const english = source.toLowerCase().replace(/\s+/g, ' ')
  return glossary
    .filter((v) => source.includes(v.name) || new RegExp('\\b' + v.en + 's?\\b').test(english))
    .sort((a, b) => b.name.length - a.name.length)
}
export const links = (id: string) =>
  word(id)
    ?.prior.map((k) => word(k)!)
    .filter(Boolean) || []
const id = z.uuid()
const time = z.int().min(0).max(8640000000000000)
const name = z.string().max(160)
const token = z
  .string()
  .max(48)
  .refine((k) => !!word(k))
const int = z.int().min(0)
const spot = z.object({ v: int.max(5), i: int.max(19999) })
const line = z.object({ t: z.string().min(1).max(320), p: int.min(1).max(3000) })
const segment = z.object({ h: z.string().min(1).max(160), i: int.max(19999) })
export const edition = z
  .object({
    label: name,
    author: name,
    publisher: name,
    code: name,
    offset: z.int().min(-2999).max(9999),
    at: time,
    kind: z.enum(['文本', 'PDF 文字层', '本人校正']),
    lines: z.array(line).min(1).max(20000),
    heads: z.array(segment).min(1).max(3000),
    gaps: z.array(int).max(3000),
  })
  .refine(
    (x) =>
      !!x.label.trim() &&
      x.lines.reduce((n, l) => n + l.t.length, 0) <= 800000 &&
      x.heads[0].i === 0 &&
      x.heads.every((h, i) => h.i < x.lines.length && (!i || h.i > x.heads[i - 1].i)),
  )
const memo = z.object({
  id,
  source: spot,
  to: z.array(spot).max(10),
  note: z.string().max(1800),
  ask: z.string().max(480),
  translation: z.string().max(1600),
  provider: name,
  terms: z.array(token).max(42),
  updated: time,
})
const receipt = z.object({
  at: time,
  from: spot,
  service: z.string().max(300),
  status: z.enum(['待返回', '已返回', '未取得译文']),
})
const volume = z
  .object({
    id,
    title: name,
    course: name,
    updated: time,
    editions: z.array(edition).min(1).max(6),
    now: spot,
    trail: z.array(token).max(10),
    marks: z.array(memo).max(3000),
    lock: z.boolean(),
    focus: z.boolean(),
    receipts: z.array(receipt).max(2000),
    readSections: z.array(spot).max(18000).optional(),
    readingList: z.array(spot).max(200).optional(),
  })
  .refine((b) => {
    const valid = (s: Spot) => !!b.editions[s.v]?.lines[s.i]
    if (b.readSections?.length || b.readingList?.length) {
      const allowed = new Set(b.editions.flatMap((e, v) => e.heads.map((h) => v + '/' + h.i)))
      for (const group of [b.readSections ?? [], b.readingList ?? []]) {
        const ids = new Set(group.map((s) => s.v + '/' + s.i))
        if (ids.size !== group.length || [...ids].some((id) => !allowed.has(id))) return false
      }
    }
    return (
      b.title.trim() &&
      valid(b.now) &&
      new Set(b.trail).size === b.trail.length &&
      new Set(b.editions.map((e) => compact(e.label))).size === b.editions.length &&
      new Set(b.marks.map((m) => m.id)).size === b.marks.length &&
      new Set(b.marks.map((m) => m.source.v + '/' + m.source.i)).size === b.marks.length &&
      b.marks.every(
        (m) =>
          valid(m.source) &&
          m.to.every(
            (s, i) =>
              valid(s) &&
              s.v !== m.source.v &&
              m.to.filter((x) => x.v === s.v).length <= 2 &&
              m.to.findIndex((x) => equals(x, s)) === i,
          ),
      ) &&
      b.receipts.every((r) => valid(r.from))
    )
  })
export const volumes = z
  .object({ list: z.array(volume).max(80), removed: z.array(id).max(5000) })
  .refine(
    (d) =>
      new Set([...d.removed, ...d.list.map((x) => x.id)]).size === d.removed.length + d.list.length,
  )
export type Spot = z.infer<typeof spot>
export type Edition = z.infer<typeof edition>
export type Memo = z.infer<typeof memo>
export type Volume = z.infer<typeof volume>
export type Volumes = z.infer<typeof volumes>
export const blankVolumes = (): Volumes => ({ list: [], removed: [] })
export function joinVolumes(a: Volumes, b: Volumes): Volumes {
  const deny = new Set([...a.removed, ...a.list.map((x) => x.id)])
  // A backup may not replace the active edition, undo a local lock, or revive a deleted book.
  return {
    list: [...a.list, ...b.list.filter((x) => !deny.has(x.id))].map((x) =>
      a.list.includes(x) ? x : { ...x, lock: true, receipts: [] },
    ),
    removed: [...a.removed, ...b.removed.filter((x) => !deny.has(x))],
  }
}
export function putVolume(d: Volumes, b: Volume) {
  if (d.removed.includes(b.id)) throw Error('已移除')
  return { ...d, list: [{ ...b, updated: Date.now() }, ...d.list.filter((v) => v.id !== b.id)] }
}
export const removeVolume = (d: Volumes, key: string) => ({
  list: d.list.filter((b) => b.id !== key),
  removed: [...d.removed, key],
})
const compact = (s: string) => s.normalize('NFC').trim().replace(/\s+/gu, ' ')
export const emptyMeta = () => ({ label: '', author: '', publisher: '', code: '', offset: 0 })
export function sections(
  raw: string,
  meta: ReturnType<typeof emptyMeta>,
  kind: Edition['kind'] = '文本',
): Edition {
  if (!meta.label.trim()) throw Error('请区分这份资料的版本。')
  if (raw.includes('\0') || raw.length > 800000) throw Error('请使用 80 万字内的 UTF-8 纯文本。')
  const heads: Edition['heads'] = [],
    lines: Edition['lines'] = [],
    gaps: number[] = []
  const pages = raw.replace(/\r\n?/g, '\n').split('\f')
  if (pages.length > 3000) throw Error('最多导入 3000 页。')
  let pending = ''
  function emit(s: string, p: number) {
    let t = s.trim()
    if (!t) return
    if (!lines.length || pending) {
      heads.push({ h: pending || '正文', i: lines.length })
      pending = ''
    } else if (lines.length - heads.at(-1)!.i >= 72)
      heads.push({ h: '续读 · 第 ' + (lines.length + 1) + ' 句', i: lines.length })
    while (t.length > 320) {
      const candidate = t.slice(0, 320)
      const cut = Math.max(
        candidate.lastIndexOf(' '),
        candidate.lastIndexOf('，'),
        candidate.lastIndexOf(','),
      )
      const end = cut >= 190 ? cut + 1 : /[\uD800-\uDBFF]/.test(candidate[319]) ? 319 : 320
      lines.push({ p, t: t.slice(0, end).trim() })
      t = t.slice(end).trimStart()
    }
    if (t) lines.push({ t, p })
  }
  for (const [index, body] of pages.entries()) {
    if (!body.trim()) gaps.push(index + 1)
    for (const line of body.split('\n')) {
      const t = line.trim()
      if (!t) continue
      if (
        t.length <= 150 &&
        /^(?:#{1,5}\s+|第[一二三四五六七八九十百千〇零0-9]+[章节篇部]|chapter\s+\d+\b)/i.test(t)
      ) {
        pending = t.replace(/^#{1,5}\s+/, '')
        if (lines.length >= 20000) throw Error('内容超出 2 万句，请分卷导入。')
        if (pending) emit(pending, index + 1)
        continue
      }
      for (const sentence of t.split(/(?<=[。！？!?；;])|(?<=\.)\s+(?=[A-Z])/u)) {
        emit(sentence, index + 1)
        if (lines.length > 20000) throw Error('内容超出 2 万句，请分卷导入。')
      }
    }
  }
  if (!lines.length) throw Error('没有可读的文字。可用拍照识别逐页校正后粘贴。')
  if (heads.length > 3000) throw Error('目录超过 3000 项，请分卷。')
  return edition.parse({ ...meta, kind, at: Date.now(), lines, heads, gaps })
}
export function newVolume(title: string, course: string, e: Edition): Volume {
  if (!title.trim()) throw Error('需要标题')
  return {
    title,
    course,
    updated: Date.now(),
    id: crypto.randomUUID(),
    editions: [e],
    now: { v: 0, i: 0 },
    trail: [],
    marks: [],
    lock: true,
    focus: false,
    receipts: [],
  }
}
export function addEdition(b: Volume, e: Edition): Volume {
  if (b.editions.length >= 6) throw Error('一本书最多装入六版。')
  if (b.editions.some((t) => compact(t.label) === compact(e.label)))
    throw Error('版次重名，请用不同名称区分来源。')
  return { ...b, editions: [...b.editions, e], trail: [] }
}
export const equals = (a: Spot, c: Spot) => a.v === c.v && a.i === c.i
export const atLine = (b: Volume, s = b.now) => b.editions[s.v].lines[s.i]
export function heading(e: Edition, i: number) {
  let l = 0,
    r = e.heads.length
  while (l + 1 < r) {
    const mid = (l + r) >> 1
    if (e.heads[mid].i <= i) l = mid
    else r = mid
  }
  return e.heads[l]
}
export function locator(b: Volume, s = b.now) {
  const e = b.editions[s.v],
    page = atLine(b, s).p
  return (
    e.label +
    ' · ' +
    heading(e, s.i).h +
    ' · ' +
    (page === 1 && e.lines.at(-1)?.p === 1
      ? ''
      : '文件页 ' +
        page +
        (e.offset ? ' / 书页 ' + (page + e.offset > 0 ? page + e.offset : '前置页') : '') +
        ' · ') +
    '第 ' +
    (s.i + 1) +
    ' 句'
  )
}
export const original = (b: Volume, s = b.now) => b.marks.find((x) => equals(x.source, s))
export const associated = (b: Volume, s = b.now) =>
  b.marks.filter((m) => m.to.some((x) => equals(x, s)))
export function blankMark(s: Spot): Memo {
  return {
    id: crypto.randomUUID(),
    source: s,
    to: [],
    note: '',
    ask: '',
    translation: '',
    provider: '',
    terms: [],
    updated: Date.now(),
  }
}
export function mark(b: Volume, m: Memo) {
  if (b.marks.some((x) => x.id === m.id && !equals(x.source, m.source)))
    throw Error('不可移动原始批注。')
  const others = b.marks.filter((x) => !equals(x.source, m.source))
  if (!m.note.trim() && !m.ask.trim() && !m.translation.trim() && !m.terms.length)
    return { ...b, marks: others }
  if (others.length >= 3000) throw Error('已达 3000 条批注。')
  return { ...b, marks: [{ ...m, updated: Date.now() }, ...others] }
}
export function mapTo(b: Volume, id: string, v: number, picks: number[]) {
  const m = b.marks.find((x) => x.id === id)
  if (
    !m ||
    v === m.source.v ||
    picks.length > 2 ||
    new Set(picks).size !== picks.length ||
    picks.some((i) => !b.editions[v]?.lines[i])
  )
    throw Error('仅可绑定另一版的一个或两个位置。')
  return mark(b, { ...m, to: [...m.to.filter((x) => x.v !== v), ...picks.map((i) => ({ v, i }))] })
}
export function goTo(b: Volume, s: Spot) {
  if (!b.editions[s.v]?.lines[s.i]) throw Error('原位置不存在。')
  return { ...b, now: s, trail: [] }
}
export function descend(b: Volume, id: string) {
  if (!word(id) || b.trail.length >= 10 || b.trail.includes(id))
    throw Error('已在追问路径里，或层数已满。')
  return { ...b, trail: [...b.trail, id] }
}

function grams(s: string) {
  const a = Array.from(s)
  return new Set(a.length > 1 ? a.slice(1).map((c, i) => a[i] + c) : a)
}
function dice(a: Set<string>, b: Set<string>) {
  if (!a.size || !b.size) return 0
  let n = 0
  for (const v of a) if (b.has(v)) n++
  return (2 * n) / (a.size + b.size)
}
// Suggestions combine the selected quote with adjacent context. No cross-edition link
// exists until the reader confirms it, even when the literal occurs only once.
export function suggest(b: Volume, s: Spot, v: number) {
  const from = b.editions[s.v],
    next = b.editions[v]
  if (!from || !next || s.v === v) return []
  const a = compact(from.lines[s.i].t),
    aSet = grams(a)
  const neighbors = [-1, 1].map((k) => grams(compact(from.lines[s.i + k]?.t || '')))
  if (!a) return []
  return next.lines
    .map((row, i) => {
      const t = compact(row.t),
        exact = a === t
      const sim = exact ? 1 : dice(aSet, grams(t))
      const part = !exact && Math.min(t.length, a.length) >= 6 && (a.includes(t) || t.includes(a))
      if (!part && sim < 0.24) return null
      const context = [-1, 1].reduce(
        (n, k, j) => n + dice(neighbors[j], grams(compact(next.lines[i + k]?.t || ''))),
        0,
      )
      return {
        i,
        score: (exact ? 2 : part ? 1.05 : sim) + context * 0.13,
        reason: exact ? '同句' : part ? '可能拆分或合并' : '用词接近',
      }
    })
    .filter((x) => x !== null)
    .sort((a, b) => b.score - a.score || a.i - b.i)
    .slice(0, 6)
}
export function checkEdition(e: Edition) {
  const found = new Map<string, number>()
  const repeats: { a: number; b: number }[] = [],
    examples: number[] = [],
    marks: number[] = []
  for (const [i, line] of e.lines.entries()) {
    const c = compact(line.t)
    if (c.length >= 8) {
      const earlier = found.get(c)
      if (earlier !== undefined) repeats.push({ a: earlier, b: i })
      else found.set(c, i)
    }
    if (/例题|例\s*\d|示例|example\s*\d/i.test(line.t)) examples.push(i)
    if (/[�□]/u.test(line.t)) marks.push(i)
  }
  return { gaps: e.gaps, examples, repeats, marks }
}
export function uniqueExamples(a: Edition, b: Edition) {
  const seen = new Set(b.lines.map((x) => compact(x.t)))
  return checkEdition(a).examples.filter((i) => !seen.has(compact(a.lines[i].t)))
}
export function exportMargins(b: Volume, includeQuotes: boolean) {
  if (b.lock) throw Error('请先核对授权。')
  return [
    b.title,
    b.course,
    '本人批注 · 仅含所选内容',
    ...b.marks.flatMap((x) => [
      locator(b, x.source),
      includeQuotes ? atLine(b, x.source).t : '',
      x.note,
      x.ask ? '待解　' + x.ask : '',
      x.translation ? '对照　' + x.translation + ' · ' + x.provider : '',
      x.terms.map((k) => word(k)?.name).join('、'),
      ...x.to.map((t) => '换版定位　' + locator(b, t)),
    ]),
  ]
    .filter(Boolean)
    .join('\n\n')
}
