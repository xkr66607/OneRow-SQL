import { z } from 'zod'
import { probe } from './probe.ts'
import field from '../../resources/fieldguide.json' with { type: 'json' }

export const guides = field
export const paperModes = ['静默记录', '边写边查', '独立训练'] as const
export const marks = ['疑问', '推导', '收藏', '错步', '现场观察'] as const
const index = z.int().min(0).max(7)
const pos = z.int().min(0).max(1000)
const number = z.int().nonnegative().max(100000000)
const frame = z
  .object({ x: pos, y: pos, w: pos, h: pos })
  .refine((b) => b.w >= 22 && b.h >= 22 && b.x + b.w <= 1000 && b.y + b.h <= 1000)
const path = z.object({
  page: index,
  color: z.enum(['墨色', '朱红', '蓝色']),
  dots: z.array(z.int().min(0).max(1002000)).min(1).max(800),
  start: number,
  stop: number,
})
const step = z.object({
  id: z.uuid(),
  page: index,
  box: frame,
  tag: z.enum(marks),
  text: z.string().max(360),
  ask: z.string().max(420),
  locked: z.boolean(),
  checked: z.boolean(),
  version: number,
  object: z.string().max(40),
  lens: z.string().max(40),
  notes: z
    .array(
      z.object({
        object: z.string().max(40),
        lens: z.string().max(40),
        fact: z.string().max(360),
        guess: z.string().max(360),
        check: z.string().max(360),
      }),
    )
    .max(12),
  prior: z.array(z.object({ text: z.string().max(360), version: number })).max(4),
})
export const ink = z
  .object({
    mode: z.enum(paperModes),
    paused: z.boolean(),
    history: z.boolean(),
    handed: z.boolean(),
    page: index,
    total: z.int().min(1).max(8),
    tick: number,
    strokes: z.array(path).max(600),
    steps: z.array(step).max(48),
    selected: z.union([z.uuid(), z.literal('')]),
  })
  .refine(
    (a) =>
      a.page < a.total &&
      new Set(a.steps.map((s) => s.id)).size === a.steps.length &&
      a.steps.every((s) => s.page < a.total) &&
      (!a.selected || a.steps.some((s) => s.id === a.selected && s.page === a.page)) &&
      a.strokes.every(
        (s) =>
          s.page < a.total &&
          (!s.stop || (s.stop > s.start && s.stop <= a.tick)) &&
          s.start <= a.tick &&
          (a.history || (!s.start && !s.stop)),
      ) &&
      a.strokes.reduce((n, s) => n + s.dots.length, 0) <= 24000,
    '草稿容量或坐标不合规',
  )
export type Ink = z.infer<typeof ink>
export type Step = z.infer<typeof step>
export type Stroke = z.infer<typeof path>
export type Frame = z.infer<typeof frame>
export function blankInk(): Ink {
  return {
    mode: '静默记录',
    paused: false,
    history: false,
    handed: false,
    page: 0,
    total: 1,
    tick: 0,
    strokes: [],
    steps: [],
    selected: '',
  }
}
export const point = (x: number, y: number) =>
  Math.round(Math.max(0, Math.min(1000, x))) * 1001 + Math.round(Math.max(0, Math.min(1000, y)))
export const coord = (n: number) => [Math.floor(n / 1001), n % 1001]
export function surround(dots: number[]) {
  const pairs = dots.map(coord)
  const axis = (i: number) => pairs.map((p) => p[i])
  const x = Math.min(...axis(0)),
    y = Math.min(...axis(1))
  return { x, y, w: Math.max(...axis(0)) - x, h: Math.max(...axis(1)) - y }
}
function touch(a: Frame, b: Frame) {
  return a.x <= b.x + b.w && a.x + a.w >= b.x && a.y <= b.y + b.h && a.y + a.h >= b.y
}
export const rowFrame = (n: number): Frame => ({ x: 22, y: n * 200 + 8, w: 956, h: 184 })
export function overlaps(a: Ink, box: Frame) {
  return a.steps.filter((s) => s.page === a.page && touch(box, s.box))
}
function editable(a: Ink) {
  if (a.paused) throw Error('当前已暂停。')
  if (a.mode === '独立训练' && a.handed) throw Error('重新作答后才能修改。')
}
function changed(a: Ink, line: Stroke) {
  const box = surround(line.dots)
  return a.steps.map((s) =>
    s.page === line.page && s.checked && touch(box, s.box) ? { ...s, checked: false } : s,
  )
}
export function addPath(a: Ink, color: Stroke['color'], dots: number[]) {
  editable(a)
  if (!dots.length) return a
  if (a.strokes.length >= 600 || a.strokes.reduce((n, x) => n + x.dots.length, dots.length) > 24000)
    throw Error('单份草稿最多 600 笔或 24000 点，原内容已保留。请另开草稿。')
  if (dots.length > 800) throw Error('这一笔太长，请分开书写。')
  const tick = a.history ? a.tick + 1 : 0
  const line = { page: a.page, color, dots, start: tick, stop: 0 }
  return { ...a, tick, strokes: [...a.strokes, line], steps: changed(a, line) }
}
export function eraseLast(a: Ink): Ink {
  editable(a)
  const line = a.strokes.findLast((x) => x.page === a.page && !x.stop)
  if (!line) return a
  const keep = a.history && line.start > 0
  return {
    ...a,
    tick: a.tick + Number(keep),
    steps: changed(a, line),
    strokes: keep
      ? a.strokes.map((x) => (x === line ? { ...x, stop: a.tick + 1 } : x))
      : a.strokes.filter((x) => x !== line),
  }
}
export function retain(a: Ink, on: boolean) {
  return on
    ? { ...a, history: true }
    : {
        ...a,
        history: false,
        tick: 0,
        strokes: a.strokes.filter((s) => !s.stop).map((s) => ({ ...s, start: 0 })),
      }
}
export function visible(a: Ink, instant?: number) {
  return a.strokes.filter(
    (s) =>
      s.page === a.page &&
      (instant === undefined
        ? !s.stop
        : s.start > 0 && s.start <= instant && (!s.stop || s.stop > instant)),
  )
}
export function identify(a: Ink, b: Frame, rebind = false, id = crypto.randomUUID()): Ink {
  editable(a)
  if (!frame.safeParse(b).success) throw Error('范围太小，拖出稍大的框，或直接点选行号。')
  if (rebind) {
    if (!a.selected) throw Error('先选一条已有标记。')
    return markStep(a, { box: b, checked: false })
  }
  if (a.steps.length >= 48) throw Error('一份草稿最多保存 48 处标记。')
  const step: Step = {
    id,
    page: a.page,
    box: b,
    tag: '疑问',
    text: '',
    ask: '',
    checked: false,
    locked: false,
    version: 1,
    object: '其他',
    lens: '事实记录',
    notes: [],
    prior: [],
  }
  return { ...a, selected: id, steps: [...a.steps, step] }
}
export function markStep(a: Ink, k: Partial<Step>): Ink {
  editable(a)
  return { ...a, steps: a.steps.map((s) => (s.id === a.selected ? { ...s, ...k } : s)) }
}
export function transcribe(a: Ink, text: string) {
  const step = a.steps.find((s) => s.id === a.selected)
  if (!step || !step.checked || step.text === text) return markStep(a, { text })
  return markStep(a, {
    text,
    checked: false,
    version: step.version + 1,
    prior: [{ version: step.version, text: step.text }, ...step.prior].slice(0, 4),
  })
}
export function changePage(a: Ink, page: number) {
  if (page < 0 || page > Math.min(7, a.total) || (page > a.total - 1 && (a.paused || a.handed)))
    return a
  return {
    ...a,
    page,
    total: Math.max(page + 1, a.total),
    selected: a.steps.find((x) => x.page === page)?.id ?? '',
  }
}
export function sequence(a: Ink) {
  return a.steps
    .filter((s) => s.tag === '推导')
    .sort((s, t) => s.page - t.page || s.box.y - t.box.y || s.box.x - t.box.x)
}
export function inspectStep(a: Ink, s: Step) {
  if (a.mode === '静默记录' || (a.mode === '独立训练' && !a.handed) || a.paused || s.tag !== '推导')
    return
  if (s.locked || !s.checked || !s.text.trim())
    return { title: '先核对这一行', detail: '符号或分母不清时不试算。请补拍或改字，再确认。' }
  if (/[=＝]/.test(s.text)) return probe(s.text)
  const rows = sequence(a),
    prev = rows[rows.indexOf(s) - 1]
  if (!prev)
    return { title: '推导起点', detail: '下一步把变形后的表达式写在下一行，分别圈为推导。' }
  if (prev.locked || !prev.checked || !prev.text.trim() || /[=＝]/.test(prev.text))
    return { title: '先核对上一步', detail: '相邻两行请各写一个确认过的表达式。单行等式单独试算。' }
  return { ...probe(prev.text + '=' + s.text), previous: prev.text }
}
export function stepNotes(s: Step) {
  const item = guides.find((g) => g.object === s.object) ?? guides.at(-1)!
  const lens = item.lenses.find((l) => l.name === s.lens) ?? item.lenses[0]
  const note = s.notes.find((n) => n.object === item.object && n.lens === lens.name) ?? {
    object: item.object,
    lens: lens.name,
    fact: '',
    guess: '',
    check: '',
  }
  return { item, lens, note }
}
export function writeFact(a: Ink, k: 'fact' | 'guess' | 'check', value: string) {
  const s = a.steps.find((t) => t.id === a.selected)
  if (!s) return a
  const { note } = stepNotes(s)
  const others = s.notes.filter((n) => n.object !== note.object || n.lens !== note.lens)
  if (others.length >= 12) throw Error('每处最多保留 12 个观察角度。')
  return markStep(a, { notes: [...others, { ...note, [k]: value }] })
}
