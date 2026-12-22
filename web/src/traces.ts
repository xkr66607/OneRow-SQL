import { programSheet } from './loop-program.ts'
import { countSheet } from './counts.ts'
import { recover } from './recover.ts'
import { z } from 'zod'
import { experiment, methods } from './experiments.ts'
import { growth } from './lab.ts'

const age = z.number().int().nonnegative().max(8640000000000000)
const value = z.string().max(48)
const text = z.string().max(600)
const slot = z.int().min(0).max(30)
const choice = z.enum(['', 'year', 'month'])
const period = z.enum(['year', 'month'])
const log = z.object({ i: slot, raw: value, at: age, seen: z.boolean() })
const run = z.object({
  kind: z.literal('trace'),
  program: programSheet.optional(),
  raw: text,
  input: text,
  index: slot,
  peek: slot,
  guess: value,
  log: z.array(log).max(300),
  worksheet: text,
  compare: z.boolean(),
  note: text,
  done: z.boolean(),
  lineByLine: z.boolean().optional(),
  loaded: z.boolean().optional(),
})
const estate = z.object({
  kind: z.literal('ratio'),
  data: z.tuple([value, value, value]),
  month: z.int().min(2).max(12),
  unit: value,
  target: period,
  chosen: choice,
  raw: value,
  why: text,
  follow: text,
  asking: z.boolean(),
  feedback: z.enum(['', 'wrong', 'reason', 'probe', 'clear', 'unknown', 'undefined']),
  forecast: z.enum(['', 'year', 'month', 'both']),
  changed: value,
  hint: z.boolean(),
  tries: z.int().min(0).max(500),
  last: text,
  detail: z.boolean(),
  transfer: z.boolean(),
})
export const worksheetSchema = z.discriminatedUnion('kind', [run, estate, countSheet, experiment])
export type Trace = z.infer<typeof run>
export type ChangeLab = z.infer<typeof estate>
export type Work = z.infer<typeof worksheetSchema>
const sheet = z.object({
  id: z.uuid(),
  recovered: z.uuid().optional(),
  updated: age,
  title: z.string().max(80),
  work: worksheetSchema,
})
export type Sheet = z.infer<typeof sheet>
export const benches = z
  .object({
    list: z.array(sheet).max(400),
    removed: z.array(z.uuid()).max(10000),
  })
  .refine(
    (b) =>
      new Set(b.list.map((x) => x.id)).size === b.list.length &&
      b.list.every((x) => !b.removed.includes(x.id)),
    '实验编号重复或已删除',
  )
export type Notebooks = z.infer<typeof benches>
export const noBenches = (): Notebooks => ({ list: [], removed: [] })
export function combineBenches(x: Notebooks, y: Notebooks) {
  const exclude = new Set([...x.list.map((z) => z.id), ...x.removed])
  return {
    list: recover(x.list, x.removed, y.list),
    removed: [...x.removed, ...y.removed.filter((id) => !exclude.has(id))],
  }
}
export function trace(data = '3, 5, 2, 7'): Trace {
  return {
    kind: 'trace',
    raw: data,
    input: data,
    index: 0,
    peek: 0,
    log: [],
    guess: '',
    worksheet: '',
    compare: false,
    note: '',
    done: false,
  }
}
export function chart(
  values: string[] = ['120', '120', '132'],
  yoy = false,
  month = 3,
  unit = '件',
  transfer = false,
): ChangeLab {
  return {
    kind: 'ratio',
    data: [values[0], values[1], values[2]],
    month,
    unit,
    target: yoy ? 'year' : 'month',
    chosen: '',
    raw: '',
    why: '',
    follow: '',
    asking: false,
    feedback: '',
    forecast: '',
    changed: values[0],
    hint: false,
    tries: 0,
    last: '',
    detail: false,
    transfer,
  }
}
export function freshChart(random = () => Math.random()) {
  const n = () => Math.floor(random() * 10)
  const month = 2 + Math.floor(random() * 11)
  const year = random() >= 0.5
  const base = 40 + 20 * n(),
    other = base + 20 * (1 + n())
  const change = [-30, -20, -15, -10, -5, 5, 10, 15, 20, 30][n()]
  return chart(
    [year ? base : other, year ? other : base, (base * (100 + change)) / 100].map(String),
    year,
    month,
    ['册', '件', '次'][n() % 3],
    true,
  )
}
export function sheetFor(work: Work): Sheet {
  return {
    id: crypto.randomUUID(),
    title:
      work.kind === 'experiment'
        ? methods[work.input.method].label + '实验'
        : work.kind === 'field'
          ? work.demo
            ? '双时段练习'
            : '校园双时段观察'
          : work.kind === 'trace'
            ? work.program ? '我的 Python 循环' : '我的循环推演'
            : work.transfer
              ? '独立换题'
              : '我的月份比较',
    updated: Date.now(),
    work,
  }
}
export function finite(raw: string) {
  const normalized = raw.normalize('NFKC').trim().replace('−', '-')
  if (!/^[+-]?(?:\d{1,9}(?:\.\d{1,3})?|\.\d{1,3})$/.test(normalized)) return null
  return Number(normalized)
}
export function readList(input: string, cap = 1000000) {
  const t = input
    .normalize('NFKC')
    .trim()
    .replace(/^\[(.*)\]$/s, '$1')
  if (/^[,;、]|[,;、]$|[,;、]\s*[,;、]/.test(t)) return []
  const vals = t.split(/[,;、\s]+/).map(finite)
  if (vals.length > 30 || vals.some((v) => v === null || Math.abs(v) > cap)) return []
  return vals as number[]
}
export function frames(input: string) {
  const values = readList(input)
  let sum = 0
  return values.map((value, i) => {
    const prev = sum / 1000
    sum += Math.round(value * 1000)
    return { i: i + 1, prev, km: value, total: sum / 1000 }
  })
}
export function firstMiss(w: Trace) {
  const steps = frames(w.raw)
  const misses = w.log.filter(
    (r) => !r.seen && steps[r.i - 1] && steps[r.i - 1].total !== finite(r.raw),
  )
  return misses.sort((a, b) => a.i - b.i)[0]
}
export function compareSheet(w: Trace) {
  const mine = readList(w.worksheet, 30000000),
    rows = frames(w.raw)
  if (!mine.length || mine.length !== rows.length)
    return { valid: false, at: 0, expected: 0, submitted: 0 }
  const row = rows.find((r, i) => r.total !== mine[i])
  return {
    valid: true,
    at: row?.i ?? 0,
    expected: row?.total ?? 0,
    submitted: row ? mine[row.i - 1] : 0,
  }
}
export function step(w: Trace, place: number): Trace {
  const length = frames(w.raw).length
  const index = Math.min(length, Math.max(0, place))
  return { ...w, index, peek: Math.max(index, w.peek), done: false, guess: '', loaded: false }
}
export function moveLoop(w: Trace, dir: 1 | -1): Trace {
  const n = frames(w.raw).length
  if (!n) return w
  if (dir === 1) {
    if (w.index >= n) return { ...w, done: true, loaded: false }
    if (w.lineByLine && !w.loaded) return { ...w, loaded: true }
    return step(w, w.index + 1)
  }
  if (w.done) return { ...w, done: false }
  if (w.loaded) return { ...w, loaded: false }
  if (w.index === 0) return w
  return { ...step(w, w.index - 1), loaded: !!w.lineByLine }
}
export function predict(w: Trace, at = Date.now()): Trace {
  const rows = frames(w.raw)
  if (w.index >= rows.length || finite(w.guess) === null || w.guess.length > 48) return w
  return {
    ...step(w, w.index + 1),
    log: [...w.log, { i: w.index + 1, raw: w.guess, at, seen: w.index < w.peek }].slice(-300),
  }
}
export const monthNames = (month: number) => [
  '去年 ' + month + ' 月',
  '今年 ' + (month - 1) + ' 月',
  '今年 ' + month + ' 月',
]
export function valuesOf(r: ChangeLab) {
  const d = r.data.map(finite)
  if (d.some((x) => x === null || x < 0 || x > 1000000)) return null
  return d as [number, number, number]
}
export function percent(raw: string) {
  const clean = raw.normalize('NFKC').trim().replace(/\s*%$/, '')
  if (/^(?:无定义|没有定义|无法计算|不可计算|不能计算|分母为0)$/.test(clean)) return '无定义'
  const t = clean.trim().replace('−', '-')
  return /^[+-]?(?:\d{1,14}(?:\.\d{1,3})?|\.\d{1,3})$/.test(t) ? Number(t) : null
}
export function valueCheck(r: ChangeLab) {
  const ns = valuesOf(r)
  if (!ns) return false
  const base = ns[r.target === 'month' ? 1 : 0],
    answer = percent(r.raw)
  if (base === 0) return answer === '无定义'
  return typeof answer === 'number' && answer === Number(growth(ns[2], base).slice(0, -1))
}
function reasoning(r: ChangeLab) {
  const s = (r.asking ? r.follow : r.why)
    .normalize('NFKC')
    .replace(/\s/g, '')
    .replace(
      /十一月|十月|[一二三四五六七八九]月/g,
      (m) =>
        (m === '十一月' ? 11 : m === '十月' ? 10 : '一二三四五六七八九'.indexOf(m[0]) + 1) + '月',
    )
  const normalized = s.replace(
    /(?:而不是|不是|而非|不用|不选|不看)(?:去年(?:同期|\d+月)?|上年|同期|同月|同比|(?:今年|本年)?\d+月|上个?月|前一个月)/g,
    '',
  )
  const prior =
    /(?:上个?月|前一?个月|相邻(?:的)?两?个月|上期)/.test(normalized) ||
    new RegExp('(?:^|[^0-9])' + (r.month - 1) + '月').test(normalized)
  const annual = /(?:去年|上年|同期|同月)/.test(normalized)
  const local = prior === annual ? '' : prior ? 'month' : 'year'
  if (r.chosen && local && r.chosen !== local) return 'reason'
  if ((r.chosen || local) === (r.target === 'month' ? 'year' : 'month')) return 'reason'
  if (prior && annual && !r.chosen) return 'probe'
  if (r.target === 'month' && r.asking && /(?:会变|要变|32%)/.test(s.replace(/不会变/g, '')))
    return 'reason'
  if (r.chosen === r.target || local === r.target) return 'clear'
  return 'probe'
}
export function assess(r: ChangeLab): ChangeLab {
  if (!valuesOf(r) || percent(r.raw) === null) return r
  const correct = valueCheck(r)
  const result = correct ? reasoning(r) : 'wrong'
  const feedback = result === 'probe' && r.asking ? 'unknown' : result
  return {
    ...r,
    feedback,
    tries: Math.min(500, r.tries + (r.asking ? 0 : 1)),
    detail: false,
    last:
      r.last ||
      (!r.asking
        ? r.raw +
          ' · ' +
          { month: '上月', year: '去年同期', '': '没选月份' }[r.chosen] +
          ' · ' +
          (result === 'wrong'
            ? '数值不符'
            : result === 'clear'
              ? '依据相符'
              : result === 'reason'
                ? '依据不符'
                : '依据待核对')
        : ''),
  }
}
