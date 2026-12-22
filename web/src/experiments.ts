import { z } from 'zod'
import { numericText as clean } from './notation.ts'

export const methods = {
  curve: {
    label: '曲线与面积',
    fields: ['函数 f(x)', '积分起点', '积分终点', '切点横坐标'],
    samples: ['x² − 1', '-2', '2', '1'],
    axis: [1, 2, 3],
    help: '常数与 x 的多项式，最高 6 次。按原顺序积分，面积按区间累计。拖动边界或切点再预测。',
    ask: '交换积分上下限，几何面积会怎样？',
  },
  motion: {
    label: '位移与路程',
    fields: ['第一段位移（米）', '第二段位移（米）'],
    samples: ['4', '-6'],
    axis: [0, 1],
    help: '一维直线，从原点出发，两段各自不折返。向右为正，向左为负。横轴是段次，不代表用时。',
    ask: '把第二段改成反向，位移和路程哪个会变？',
  },
  matrix: {
    label: '两次矩阵变换',
    fields: ['矩阵 A（逐行 4 个数）', '矩阵 B（逐行 4 个数）', '向量 x', '向量 y'],
    samples: ['1 1\n0 1', '2 0\n0 1', '1', '2'],
    axis: [2, 3],
    help: '二维列向量。先 A 后 B 和先 B 后 A 各算一次。可拖动向量两个分量。只对当前输入下结论。',
    ask: '同一向量交换两个变换的先后，终点还相同吗？',
  },
  circuit: {
    label: 'RC 波形与频谱',
    fields: [
      '电阻（kΩ）',
      '电容（μF）',
      '正弦频率（Hz）',
      '采样率（Hz）',
      '本人等间隔输出电压（V，可选）',
    ],
    samples: ['1', '1', '100', '1600', ''],
    axis: [0, 1, 2],
    help: '理想串联 RC，电容两端取输出。输入峰值 1 V，稳态单频。可粘贴一列 8–128 个等间隔电压值，仅在本机计算。',
    ask: '只增大电阻，截止频率和输出幅值会怎样？',
  },
}
export type Method = keyof typeof methods
export const methodIds = Object.keys(methods) as Method[]
const input = z
  .object({
    method: z.enum(['curve', 'motion', 'matrix', 'circuit']),
    fields: z.array(z.string().max(2300)).max(5),
  })
  .refine((x) => x.fields.length === methods[x.method].fields.length)
const labCheck = z
  .object({
    created: z.iso.date(),
    replacement: z.string().min(1).max(30),
    opened: z.iso.date().optional(),
    first: z.string().max(40),
    second: z.string().max(40),
    why: z.string().max(360),
    helped: z.boolean().optional(),
    submitted: z.iso.date().optional(),
    through: z.int().min(1).max(24).optional(),
    snapshot: z.string().max(600).optional(),
  })
  .refine((x) =>
    x.submitted
      ? !!x.opened &&
        x.opened >= x.created &&
        x.submitted >= x.opened &&
        !!x.through &&
        !!x.snapshot &&
        x.helped != null &&
        !!x.why.trim() &&
        !!x.first.trim() &&
        !!x.second.trim()
      : !x.through &&
        x.snapshot == null &&
        (x.opened ? x.opened >= x.created : !x.first && !x.second && !x.why && x.helped == null),
  )
export type LabCheck = z.infer<typeof labCheck>
const turn = z.object({
  check: labCheck.optional(),
  at: z.int().nonnegative(),
  input,
  prediction: z.string().min(1).max(280),
  summary: z.string().max(600),
  basis: z.enum(['sample', 'material', 'self']),
})
export const experiment = z.object({
  kind: z.literal('experiment'),
  input,
  parent: z
    .object({
      id: z.string().max(160),
      version: z.int().positive(),
      revision: z.int().nonnegative(),
      guide: z.string().max(160),
      segment: z.int().min(-1).max(50000),
      localOnly: z.literal(true).optional(),
    })
    .optional(),
  why: z.string().max(600),
  prediction: z.string().max(280),
  history: z.array(turn).max(24),
  basis: z.enum(['sample', 'material', 'self']),
})
export type Experiment = z.infer<typeof experiment>
export type Run = z.infer<typeof turn>
export type Parameters = z.infer<typeof input>
type Dot = [number, number]
export type Stroke = { dots: Dot[]; label: string }
export type Output = {
  metrics: [number, number]
  summary: string
  steps: string[]
  lines: Stroke[]
  spectrum?: Stroke[]
  caution?: string
}
export function beginExperiment(
  method: Method = 'curve',
  parent?: Experiment['parent'],
): Experiment {
  return {
    kind: 'experiment',
    parent,
    input: { method, fields: methods[method].fields.map(() => '') },
    history: [],
    why: '',
    prediction: '',
    basis: 'self',
  }
}

export function showNumber(v: number) {
  if (!Number.isFinite(v)) throw Error('计算超出本机范围，请缩小输入。')
  return Math.abs(v) < 1e-10 ? '0' : String(Number(v.toPrecision(7)))
}
function readNumber(v: string, name: string, min = -20, max = 20) {
  const s = clean(v)
  if (!/^[+-]?(?:\d{1,7}(?:\.\d{1,6})?|\.\d{1,6})$/.test(s) || Number(s) < min || Number(s) > max)
    throw Error(name + ' 请填 ' + min + ' 到 ' + max + ' 的数，最多 6 位小数。')
  return Number(s)
}
function values(raw: string, label: string) {
  const s = clean(raw)
  if (!s || /(?:^|[,;、])\s*(?:[,;、]|$)/.test(s)) throw Error(label + ' 里有空项，请核对原记录。')
  return s
    .split(/[\s,;、]+/)
    .map((x, i) => readNumber(x, label + ' 第 ' + (i + 1) + ' 个数', -1000, 1000))
}

// A bounded grammar for sums of monomials. Neither formulas nor CSV cells
// are executable. Reject a partial parse instead of silently dropping a term.
export function polynomial(raw: string) {
  if (raw.length > 140 || /\d\s+\d|[xX]\s+\d/u.test(raw)) throw Error('请检查多项式的空格和长度。')
  const s = clean(raw.replace(/[⁰¹²³⁴⁵⁶⁷⁸⁹]+/g, (x) => '^' + x.normalize('NFKC')))
    .toLowerCase()
    .replace(/\s+/g, '')
    .replace(/^([yf]|f\(x\))=/, '')
    .replace(/[×·]/g, '*')
  const p = Array<number>(7).fill(0)
  const terms = s.match(/[+-]?[^+-]+/g)
  const bad = '暂不支持这个式子。可写 2x^3 − x + 1，括号、分式和高于 6 次的幂需先整理。'
  if (!terms || terms.join('') !== s || terms.length > 24) throw Error(bad)
  for (const token of terms) {
    const m =
      /^([+-]?)(?:(\d{1,4}(?:\.\d{1,6})?|\.\d{1,6})(?:\*?(x)(?:\^([0-6]))?)?|(x)(?:\^([0-6]))?)$/.exec(
        token,
      )
    if (!m) throw Error(bad)
    const degree = Number(m[4] ?? m[6] ?? (m[3] || m[5] ? 1 : 0))
    p[degree] += (m[1] === '-' ? -1 : 1) * Number(m[2] ?? 1)
  }
  while (p.length > 1 && p.at(-1) === 0) p.pop()
  return p
}
const value = (p: number[], x: number) => p.reduceRight((acc, c) => acc * x + c, 0)
const derivative = (p: number[]) => p.slice(1).map((v, i) => v * (i + 1))
// Derivative roots partition the polynomial into monotone pieces. Even roots
// need no sign flip, but are retained as candidate cuts.
function roots(p: number[], a: number, b: number): number[] {
  if (p.length < 2 || a >= b) return []
  if (p.length === 2) {
    const x = -p[0] / p[1]
    return x > a && x < b ? [x] : []
  }
  const cuts = [a, ...roots(derivative(p), a, b), b]
  const result: number[] = []
  for (let i = 1; i < cuts.length; i++) {
    let l = cuts[i - 1],
      r = cuts[i]
    const left = value(p, l)
    if (i > 1 && Math.abs(left) < 1e-9) result.push(l)
    if (left * value(p, r) >= 0) continue
    for (let j = 0; j < 62; j++) {
      const mid = (l + r) / 2
      if (left * value(p, mid) > 0) l = mid
      else r = mid
    }
    result.push((l + r) / 2)
  }
  return result
}
function curve(fields: string[]): Output {
  const p = polynomial(fields[0]),
    a = readNumber(fields[1], '积分起点'),
    b = readNumber(fields[2], '积分终点')
  const t = readNumber(fields[3], '切点横坐标')
  const low = Math.min(a, b),
    high = Math.max(a, b)
  const F = [0, ...p.map((v, i) => v / (i + 1))]
  const net = value(F, b) - value(F, a)
  const cuts = [low, ...roots(p, low, high), high]
  const area = cuts
    .slice(1)
    .reduce((sum, v, i) => sum + Math.abs(value(F, v) - value(F, cuts[i])), 0)
  const y = value(p, t),
    slope = value(derivative(p), t)
  const start = Math.min(low, t),
    end = Math.max(high, t)
  const pad = Math.max((end - start) * 0.12, 0.25),
    xa = start - pad,
    xb = end + pad
  const dots: Dot[] = Array.from({ length: 151 }, (_, i) => {
    const x = xa + ((xb - xa) * i) / 150
    return [x, value(p, x)]
  })
  const ns = showNumber
  return {
    metrics: [net, area],
    summary: '定积分 ' + ns(net) + ' · 几何面积 ' + ns(area) + ' · 斜率 ' + ns(slope),
    steps: [
      '在 x = ' + ns(t) + ' 处，函数值 ' + ns(y) + '，导数 ' + ns(slope) + '。',
      '原函数代入上限再减下限，F(' + ns(b) + ') − F(' + ns(a) + ') = ' + ns(net) + '。',
      '按从小到大的分点 ' +
        cuts.map(ns).join('、') +
        '，把各段积分取绝对值后相加，得到 ' +
        ns(area) +
        '。',
    ],
    caution: '分点用单调区间二分近似，图线取样仅作示意。很接近的零点和极小量请核算。',
    lines: [
      { label: 'f(x)', dots },
      {
        label: '切线',
        dots: [
          [xa, y + slope * (xa - t)],
          [t, y],
          [xb, y + slope * (xb - t)],
        ],
      },
      {
        label: '上下限',
        dots: [
          [a, value(p, a)],
          [a, 0],
          [b, 0],
          [b, value(p, b)],
        ],
      },
    ],
  }
}
function motion(fields: string[]): Output {
  const a = readNumber(fields[0], '第一段', -10000, 10000),
    b = readNumber(fields[1], '第二段', -10000, 10000)
  const end = a + b,
    distance = Math.abs(a) + Math.abs(b)
  const n = showNumber
  return {
    metrics: [end, distance],
    summary: '位移 ' + n(end) + ' m · 路程 ' + n(distance) + ' m',
    steps: [
      '原点 0 → ' + n(a) + ' → ' + n(end) + ' m。',
      '位移保留方向，' + n(a) + ' + (' + n(b) + ') = ' + n(end) + ' m。',
      '路程各取长度，' + n(Math.abs(a)) + ' + ' + n(Math.abs(b)) + ' = ' + n(distance) + ' m。',
    ],
    lines: [
      {
        label: '位置（米）',
        dots: [
          [0, 0],
          [1, a],
          [2, end],
        ],
      },
      {
        label: '累计路程（米）',
        dots: [
          [0, 0],
          [1, Math.abs(a)],
          [2, distance],
        ],
      },
    ],
  }
}
function matrix(fields: string[]): Output {
  const A = values(fields[0], '矩阵 A'),
    B = values(fields[1], '矩阵 B')
  if (A.length !== 4 || B.length !== 4) throw Error('每个矩阵须有 4 个数，先填第一行，再填第二行。')
  const p: Dot = [readNumber(fields[2], '向量 x'), readNumber(fields[3], '向量 y')]
  const mul = (m: number[], [x, y]: Dot): Dot => [m[0] * x + m[1] * y, m[2] * x + m[3] * y]
  const det = (m: number[]) => m[0] * m[3] - m[1] * m[2]
  const u = mul(A, p),
    v = mul(B, p),
    ba = mul(B, u),
    ab = mul(A, v),
    d = det(A) * det(B)
  const pair = (p: Dot) => '(' + p.map(showNumber).join(', ') + ')'
  const same = ba.every((x, i) => Math.abs(x - ab[i]) < 1e-8)
  return {
    metrics: [ba[0], ab[0]],
    summary: 'BAp ' + pair(ba) + ' · ABp ' + pair(ab),
    steps: [
      '先 A 再 B，' + pair(p) + ' → ' + pair(u) + ' → ' + pair(ba) + '。',
      '先 B 再 A，' + pair(p) + ' → ' + pair(v) + ' → ' + pair(ab) + '。',
      '行列式乘积 ' +
        showNumber(d) +
        '，面积放大 ' +
        showNumber(Math.abs(d)) +
        ' 倍。' +
        (Math.abs(d) < 1e-10
          ? '结果可能退化到一条线或一点。'
          : d < 0
            ? '方向翻转。'
            : '方向保持。'),
    ],
    caution: same
      ? '这一个向量的终点近似相同，不能据此断定两个矩阵可交换。'
      : '两个终点不同，这个向量已能说明变换顺序有影响。',
    lines: [
      { label: '先 A 后 B', dots: [p, u, ba] },
      { label: '先 B 后 A', dots: [p, v, ab] },
      { label: '起始向量', dots: [[0, 0], p] },
    ],
  }
}
function frequency(samples: number[], rate: number): Dot[] {
  const n = samples.length
  return Array.from({ length: Math.floor(n / 2) + 1 }, (_, k) => {
    let re = 0,
      im = 0
    for (let i = 0; i < n; i++) {
      const p = (2 * Math.PI * k * i) / n
      re += samples[i] * Math.cos(p)
      im -= samples[i] * Math.sin(p)
    }
    return [(k * rate) / n, (Math.hypot(re, im) * (k === 0 || k * 2 === n ? 1 : 2)) / n]
  })
}
function circuit(f: string[]): Output {
  const r = readNumber(f[0], '电阻', 0.001, 1000),
    c = readNumber(f[1], '电容', 0.001, 1000)
  const hz = readNumber(f[2], '频率', 0.01, 100000),
    rate = readNumber(f[3], '采样率', 1, 1000000)
  if (rate <= 2 * hz) throw Error('采样率须高于输入频率的两倍。当前样本可能混叠，无法据此还原。')
  const measure = f[4].trim() ? values(f[4], '电压') : []
  if (measure.length && (measure.length < 8 || measure.length > 128))
    throw Error('请保留 8–128 个等间隔电压值，不含标题和时间列。')
  const tau = 0.001 * r * c,
    fc = 1 / (2 * Math.PI * tau),
    gain = 1 / Math.hypot(1, hz / fc),
    phase = -Math.atan(hz / fc)
  const count = measure.length || 96
  const wave = (amp: number, d: number): Dot[] =>
    Array.from({ length: count }, (_, i) => [
      (i * 1000) / rate,
      amp * Math.sin((2 * Math.PI * hz * i) / rate + d),
    ])
  const predicted = wave(gain, phase)
  const n = showNumber
  const model = { label: '模拟输出', dots: predicted }
  const lines = [{ label: '正弦输入', dots: wave(1, 0) }, model]
  const spectrum = [
    {
      label: '模拟幅频点',
      dots: frequency(
        predicted.map((v) => v[1]),
        rate,
      ),
    },
  ]
  const steps = [
    '时间常数 ' + n(tau * 1000) + ' ms，截止频率 1/(2πRC) = ' + n(fc) + ' Hz。',
    '幅值比 1/√(1 + (f/fc)²) = ' + n(gain) + '，相位 ' + n((phase * 180) / Math.PI) + '°。',
    count + ' 个采样点，单边幅度频谱的间隔 ' + n(rate / count) + ' Hz。',
  ]
  if (measure.length) {
    const dots = frequency(measure, rate)
    lines.push({ label: '录入样本', dots: measure.map((v, i): Dot => [(i * 1000) / rate, v]) })
    spectrum.push({ label: '样本幅频点', dots })
    const peak = dots.slice(1).reduce((p, x) => (p[1] >= x[1] ? p : x))
    steps.push(
      peak[1] < 1e-9
        ? '没有明显的非直流分量。'
        : '样本最强非直流频点 ' + n(peak[0]) + ' Hz，幅值约 ' + n(peak[1]) + ' V。',
    )
  }
  return {
    metrics: [fc, gain],
    summary: '截止 ' + n(fc) + ' Hz · 模拟输出峰值 ' + n(gain) + ' V',
    steps,
    lines,
    spectrum,
    caution:
      (measure.length ? '样本由本人录入，采集条件和相位未经核实。' : '当前只有模拟波形。') +
      '有限窗口有频谱泄漏，不把最大频点当成真实频率或噪声诊断。',
  }
}
export function calculate(input: Parameters): Output {
  const compute = { curve, matrix, motion, circuit }
  if (input.fields.length !== methods[input.method].fields.length) throw Error('输入数量有误。')
  return compute[input.method](input.fields)
}
export function replay(turn: Run) {
  try {
    const r = calculate(turn.input)
    return r.summary === turn.summary ? r : null
  } catch {
    return null
  }
}
export function runExperiment(w: Experiment, at = Date.now()): Experiment {
  const question = w.prediction.trim()
  if (!question) throw Error('请先预测这一次会发生什么。')
  if (w.history.length >= 24) throw Error('已存 24 轮。可以另做一组，保留旧实验。')
  const result = calculate(w.input)
  const last = w.history.at(-1)
  if (last && JSON.stringify(w.input) === JSON.stringify(last.input))
    throw Error('本轮条件没有变化。请改动至少一项，或回看上轮。')
  const turn: Run = {
    input: w.input,
    at,
    summary: result.summary,
    prediction: question,
    basis: w.basis,
  }
  return { ...w, prediction: '', history: [...w.history, turn] }
}
export function difference(a: Parameters, b: Parameters) {
  if (a.method !== b.method) return '更换了模型，数值不能直接比较。'
  const changes = methods[b.method].fields.flatMap((name, i) =>
    a.fields[i] !== b.fields[i]
      ? [
          i === 4
            ? '本人电压样本'
            : name + ' ' + a.fields[i].slice(0, 42) + ' → ' + b.fields[i].slice(0, 42),
        ]
      : [],
  )
  return !changes.length
    ? '输入相同，复核原结论。'
    : (changes.length === 1 ? '只改了 ' : '同时改动多项，不能单独归因。') + changes.join('、')
}
export function inferInput(text: string): Parameters | null {
  const src = clean(text.replace(/[⁰¹²³⁴⁵⁶⁷⁸⁹]+/g, (x) => '^' + x.normalize('NFKC')))
  const motion = src.match(
    /向(左|右)(?:走|行进|移动)?\s*(\d+(?:\.\d+)?)\s*米.{0,12}?向(左|右)(?:走|行进|移动)?\s*(\d+(?:\.\d+)?)\s*米/,
  )
  if (motion)
    return {
      method: 'motion',
      fields: [
        (motion[1] === '左' ? '-' : '') + motion[2],
        (motion[3] === '左' ? '-' : '') + motion[4],
      ],
    }
  const eq =
    /(?:^|[^a-z0-9_])(?:y|f\s*\(\s*x\s*\))\s*=\s*([^\n,;。:!?]{1,140}?)(?=\s*(?:在|当|区间|上|的|时|[\n,;。:!?]|$))/i.exec(
      src,
    )
  if (!eq) return null
  try {
    polynomial(eq[1])
  } catch {
    return null
  }
  const limits = /\[\s*([+-]?\d+(?:\.\d+)?)\s*,\s*([+-]?\d+(?:\.\d+)?)\s*\]/.exec(src)
  return { method: 'curve', fields: [eq[1].trim(), limits?.[1] ?? '', limits?.[2] ?? '', ''] }
}
export const runLabel = { sample: '示例', material: '原句候选', self: '本人输入' }
export function summaryFor(w: Experiment, i: number) {
  const t = w.history[i]
  const row = (v: Run) =>
    methods[v.input.method].fields
      .map((name, j) => name + ' ' + v.input.fields[j].slice(0, 120))
      .join('，')
  return [
    '本人实验 · ' + methods[t.input.method].label + ' · ' + runLabel[t.basis],
    ...(i > 0
      ? [
          '上一轮 ' + row(w.history[i - 1]),
          w.history[i - 1].summary,
          difference(w.history[i - 1].input, t.input),
        ]
      : []),
    '本轮 ' + row(t),
    '预测 ' + t.prediction,
    '本机计算 ' + t.summary,
    w.why ? '复盘 ' + w.why : '',
  ]
    .filter(Boolean)
    .join('\n')
}
