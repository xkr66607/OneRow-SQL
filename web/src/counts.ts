import { z } from 'zod'
const index = z.int().min(0).max(3)
const score = z.int().min(0).max(100)
const age = z.int().min(0).max(8640000000000000)
const label = z.string().max(40)
const short = z.string().max(160)
const result = z.enum(['更高', '更低', '相同'])
const take = z
  .object({
    cell: index,
    seconds: z.int().min(0).max(3600),
    events: z.int().min(0).max(9999),
    reason: short,
    at: age,
    condition: short,
  })
  .refine((m) => m.reason.trim() !== '' || m.seconds >= 10)
const frozen = z.object({
  n: z.int().min(4).max(80),
  guess: result,
  weight: score,
  explanation: z.string().max(600),
  at: age,
})
export const countSheet = z.object({
  kind: z.literal('field'),
  demo: z.boolean(),
  a: label,
  b: label,
  early: label,
  late: label,
  unit: label,
  aim: short,
  cell: index,
  events: z.string().max(4),
  seconds: z.string().max(4),
  condition: short,
  skip: z.boolean(),
  reason: short,
  history: z.array(take).max(80),
  snapshots: z.array(frozen).max(80),
  guess: result.optional(),
  revealed: z.boolean(),
  weight: score,
  why: z.string().max(600),
})
export type FieldSheet = z.infer<typeof countSheet>
type Row = z.infer<typeof take>
type Guess = z.infer<typeof result>
export const outcomes: Guess[] = ['更高', '更低', '相同']
export function countSheetFor(demo = false, at = Date.now()): FieldSheet {
  const w: FieldSheet = {
    kind: 'field',
    demo,
    a: '北门',
    b: '南门',
    unit: '人次',
    early: '平峰',
    late: '高峰',
    aim: '同向越过入口线算一次，两处按相同口径记录',
    cell: 0,
    events: '',
    seconds: '',
    condition: '',
    reason: '',
    skip: false,
    history: [],
    snapshots: [],
    weight: 50,
    revealed: false,
    why: '',
  }
  if (demo)
    w.history = [
      [6, 180],
      [54, 360],
      [18, 360],
      [30, 180],
    ].map(([events, seconds], cell) => ({
      events,
      seconds,
      cell,
      condition: '教学数据',
      reason: '',
      at,
    }))
  return w
}
export const namesOf = (w: FieldSheet) => [
  w.a + ' · ' + w.early,
  w.a + ' · ' + w.late,
  w.b + ' · ' + w.early,
  w.b + ' · ' + w.late,
]
export function activeRows(w: FieldSheet, n = w.history.length) {
  const list = w.history.slice(0, n)
  return [0, 1, 2, 3].map((i) => list.findLast((v) => v.cell === i))
}
export function validPlan(w: FieldSheet) {
  const keys = [w.a, w.b, w.early, w.late, w.unit, w.aim].map((v) =>
    v.normalize('NFKC').toLowerCase().trim(),
  )
  return keys.every(Boolean) && keys[0] !== keys[1] && keys[2] !== keys[3]
}
export function validReading(w: FieldSheet) {
  const partial = (v: string) => /^\d{1,4}$/.test(v) || !v.trim()
  const last = w.snapshots.at(-1)
  if (
    w.revealed &&
    (!last ||
      last.n !== w.history.length ||
      last.weight !== w.weight ||
      last.explanation !== w.why.trim())
  )
    return false
  if (
    w.demo ||
    !validPlan(w) ||
    w.history.length >= 80 ||
    !partial(w.events) ||
    !partial(w.seconds) ||
    Number(w.seconds) > 3600
  )
    return false
  return w.skip
    ? !!w.reason.trim()
    : !!w.condition.trim() && !!w.events.trim() && Number(w.seconds) >= 10
}
export function captureCount(w: FieldSheet, at = Date.now()): FieldSheet {
  if (!validReading(w)) throw Error('请核对口径、计数、用时和观察条件。')
  const reason = w.skip ? w.reason.trim() : ''
  const saved = {
    cell: w.cell,
    seconds: Number(w.seconds),
    events: Number(w.events),
    condition: w.condition.trim(),
    reason,
    at,
  }
  const history = [...w.history, saved]
  const next = activeRows({ ...w, history }).findIndex((x) => !x || x.reason)
  return {
    ...w,
    history,
    cell: reason ? w.cell : next >= 0 ? next : w.cell,
    events: '',
    seconds: '',
    condition: '',
    reason: '',
    skip: false,
    guess: undefined,
    weight: 50,
    revealed: false,
    why: '',
  }
}
// Compare integer fractions before rounding. Each observation lasts between 10 and 3600 s.
const sign = (a: number, b: number): Guess => (a > b ? '更高' : a < b ? '更低' : '相同')
const rate = (v: Row) => (v.events * 60) / v.seconds
const together = (x: Row, y: Row) => ({
  events: x.events + y.events,
  seconds: x.seconds + y.seconds,
})
function contrast(b: Pick<Row, 'events' | 'seconds'>, a: Pick<Row, 'events' | 'seconds'>) {
  return sign(b.events * a.seconds, a.events * b.seconds)
}
export function measure(w: FieldSheet, n = w.history.length, weight = w.weight) {
  if (!validPlan(w) || n > w.history.length) return
  const [x, y, z, t] = activeRows(w, n)
  if (!x || !y || !z || !t || [x, y, z, t].some((v) => v.reason || !v.condition || v.seconds < 10))
    return
  const a = together(x, y),
    b = together(z, t)
  const result = contrast(b, a),
    early = contrast(z, x),
    late = contrast(t, y)
  const mix = (u: Row, v: Row) => (rate(u) * weight) / 100 + (rate(v) * (100 - weight)) / 100
  // A common exposure split is hypothetical. Never overwrite observed rates with it.
  const weighted = (u: Row, v: Row) =>
    BigInt(weight * u.events * v.seconds + (100 - weight) * v.events * u.seconds)
  const delta =
    weighted(z, t) * BigInt(x.seconds * y.seconds) - weighted(x, y) * BigInt(z.seconds * t.seconds)
  return {
    data: [
      [rate(x), rate(z)],
      [rate(y), rate(t)],
      [(60 * a.events) / a.seconds, (60 * b.events) / b.seconds],
      [mix(x, y), mix(z, t)],
    ],
    totals: [a, b],
    share: [(100 * x.seconds) / a.seconds, (100 * z.seconds) / b.seconds],
    early,
    late,
    result,
    fixed: delta === 0n ? '相同' : delta > 0n ? '更高' : '更低',
    reversal: early === late && early !== '相同' && result !== early && result !== '相同',
  }
}
export function checkCount(w: FieldSheet): FieldSheet {
  if (!w.guess || !measure(w) || w.revealed || w.events || w.seconds || w.skip || w.condition)
    throw Error('先完成四次有效观察，再预测。')
  return { ...w, revealed: true }
}
export function freezeCount(w: FieldSheet, at = Date.now()): FieldSheet {
  if (!w.revealed || !measure(w) || !w.guess || !w.why.trim() || w.snapshots.length >= 80)
    throw Error('请写下改变了什么，以及仍不能排除的影响。')
  const row = {
    n: w.history.length,
    weight: w.weight,
    guess: w.guess,
    explanation: w.why.trim(),
    at,
  }
  const last = w.snapshots.at(-1)
  if (last?.n === row.n && last.weight === row.weight && last.explanation === row.explanation)
    return w
  return { ...w, snapshots: [...w.snapshots, row] }
}
export const decimal = (v: number) => Number(v.toFixed(3)).toString()
const cells = ['甲时段一', '甲时段二', '乙时段一', '乙时段二']
const paired = (numbers: number[]) => numbers.map(decimal).join(' / ')

// Compare frozen prefixes only. First keep the old weight, then change it,
// so a retake and a different assumption cannot masquerade as one effect.
export function countChanges(w: FieldSheet, index: number) {
  const before = w.snapshots[index - 1]
  const after = w.snapshots[index]
  if (!before || !after || before.n > after.n) return ''
  const previous = measure(w, before.n, before.weight)
  const held = measure(w, after.n, before.weight)
  const current = measure(w, after.n, after.weight)
  if (!previous || !held || !current) return ''
  const extra = w.history.slice(before.n, after.n)
  const changed = cells.filter((_, cell) => extra.some((x) => x.cell === cell && !x.reason))
  const failures = extra.filter((r) => r.reason).length
  return [
    '与第 ' + index + ' 次相比',
    changed.length
      ? '补测了' + changed.join('、') + '，另有 ' + failures + ' 次失败未当零计。'
      : '没有新增有效观察，调整假设或文字不算一次实测。',
    '按实际时长合并，每分钟甲 / 乙从 ' +
      paired(previous.data[2]) +
      ' 变为 ' +
      paired(current.data[2]) +
      '。',
    '固定时段一占比 ' +
      before.weight +
      '%，上次 ' +
      paired(previous.data[3]) +
      '，本次 ' +
      paired(held.data[3]) +
      '。',
    before.weight === after.weight
      ? '两次采用相同的假设占比。'
      : '只把本次假设占比改到 ' + after.weight + '%，得到 ' + paired(current.data[3]) + '。',
    '还需核对现场条件，速率变化不能单独说明原因。',
  ].join('\n')
}

// Whitelist computed numbers and fixed labels. Never interpolate free text.
export function countSummary(w: FieldSheet, index: number) {
  const row = w.snapshots[index]
  const m = row && measure(w, row.n, row.weight)
  if (!row || !m) throw Error('缺少完整的观察记录。')
  return [
    '双时段 · 匿名计数摘要 / ' + (w.demo ? '练习数据' : '本人录入，未核实现场'),
    ...activeRows(w, row.n).map(
      (v, i) => cells[i] + '　' + v!.events + ' 次 / ' + v!.seconds + ' 秒',
    ),
    '已排除失败记录 ' + w.history.slice(0, row.n).filter((v) => v.reason).length + ' 次。',
    '按实际时长合并，每分钟甲 / 乙　' + paired(m.data[2]),
    '假设时段一均占 ' + row.weight + '%，每分钟甲 / 乙　' + paired(m.data[3]),
    countChanges(w, index) || '只比较观测速率，不能单独说明原因。',
  ].join('\n')
}

export function countText(w: FieldSheet, n: number) {
  const r = w.snapshots[n]
  const m = r && measure(w, r.n, r.weight)
  if (!r || !m) throw Error('缺少完整的观察记录。')
  const names = namesOf(w)
  return [
    '拾问 · 双时段观察 / ' + (w.demo ? '练习数据' : '本人录入，未核实现场'),
    '记录规则　' + w.aim,
    w.history
      .slice(0, r.n)
      .map((v, i) =>
        [
          i + 1,
          names[v.cell],
          new Date(v.at).toISOString(),
          v.events + w.unit,
          v.seconds + ' 秒',
          v.condition,
          v.reason
            ? '失败 · ' + v.reason
            : w.history.slice(i + 1, r.n).some((x) => x.cell === v.cell)
              ? '已补测替代'
              : '本次采用',
        ].join('　'),
      )
      .join('\n'),
    '合并前的预测　乙比甲' + r.guess,
    '每分钟' + w.unit + '　甲 ' + w.a + ' / 乙 ' + w.b,
    ...m.data.map(
      (pair, i) =>
        [w.early, w.late, '按实际时长合并', '假设两处 ' + w.early + ' 均占 ' + r.weight + '%'][i] +
        '　' +
        pair.map(decimal).join(' / '),
    ),
    '按实际时长，乙比甲' + m.result + '。用相同时段占比，乙比甲' + m.fixed + '。',
    m.reversal ? '分时段的比较方向与总体相反。' : '未出现两组同时反转。',
    '自述　' + r.explanation,
    '仅比较观测速率，无法单独判断原因。',
  ].join('\n')
}
