import { z } from 'zod'

export const demoProgram = [
  'daily = [9, 4, 7, 3, 8, 5]',
  'current = 20',
  'for pos in range(1, 3):',
  '    current += daily[pos]',
  'print(current)',
].join('\n')

const reserved = new Set(
  (
    'False None True and as assert async await break class continue def del elif ' +
    'else except finally for from global if import in is lambda nonlocal not or pass raise return try ' +
    'while with yield print len range'
  ).split(' '),
)

const identifier = /^[A-Za-z_][A-Za-z0-9_]{0,39}$/
const assignment = /^([A-Za-z_]\w*)\s*=\s*(.+)$/
const integer = /^[+-]?(?:0|[1-9][0-9]*)$/
const write = /^([A-Za-z_]\w*)\s*(\+=|-=|=)\s*([A-Za-z_]\w*)(?:\s*\[\s*([A-Za-z_]\w*)\s*\])?$/

function requireValue(test: unknown, message: string): asserts test {
  if (!test) throw Error(message)
}
function numeric(raw: string, bound = 1_000_000) {
  const clean = raw.trim()
  requireValue(
    integer.test(clean) && Math.abs(Number(clean)) <= bound,
    '只接受十进制整数，绝对值不超过 ' + bound + '。请检查空值、小数和前导零。',
  )
  return Number(clean) || 0
}
export type Frame = {
  turn: number
  variable: number
  index: number
  value: number
  before: number
  after: number
}

// A closed grammar. No source is passed to a language runtime, a subprocess,
// the network or an expression evaluator.
export function parseLoop(code: string) {
  requireValue(code.length <= 4096, '最多输入 4096 个字符。')
  requireValue(!/[^\x09\x0a\x0d\x20-\x7e]/.test(code), '代码只支持英文标识符、半角数字与符号。')
  const lines = code
    .replace(/\r\n?/g, '\n')
    .split('\n')
    .map((s, i) => ({ line: i + 1, source: s.trimEnd() }))
    .filter((x) => x.source.length)
  requireValue(
    [4, 5].includes(lines.length),
    '请只保留整数列表、初值、for、更新语句和可选的 print。',
  )
  requireValue(
    lines.every((l, i) => (i === 3 ? /^[ \t]+/.test(l.source) : !/^\s/.test(l.source))),
    '只给循环体加缩进，循环头和输出要顶格写。',
  )
  const words = lines.map((x) => x.source.trim())
  const vector = assignment.exec(words[0]),
    start = assignment.exec(words[1])
  requireValue(
    vector && /^\[[^\[\]]*\]$/.test(vector[2]),
    '第一个赋值应为整数列表，例如 daily = [4, 7]。',
  )
  const pieces = vector[2].slice(1, -1).split(',')
  requireValue(pieces.length <= 64 && pieces[0].trim(), '列表须有 1 至 64 个整数。')
  const values = pieces.map((s) => numeric(s))
  requireValue(start, '第二个赋值应为初值，例如 current = 20。')
  const initial = numeric(start[2]),
    list = vector[1],
    total = start[1]
  const loop = /^for\s+([A-Za-z_]\w*)\s+in\s+(.+?)\s*:$/.exec(words[2])
  requireValue(loop, '请核对循环头与冒号，例如 for pos in range(1, 3):')
  const cursor = loop[1]
  const names = [cursor, list, total]
  requireValue(
    new Set(names).size === 3 && names.every((x) => identifier.test(x) && !reserved.has(x)),
    '列表、累计量与循环变量要分开命名。请使用 40 位以内的英文标识符，避开关键字及 print、len、range。',
  )
  const each = loop[2] === list
  const rule = write.exec(words[3])
  requireValue(
    rule &&
      rule[1] === total &&
      (each ? rule[3] === cursor && !rule[4] : rule[3] === list && rule[4] === cursor),
    '循环体仅支持用当前项更新 ' + total + '。请核对 +=、-= 或 = 以及列表名和下标。',
  )
  const op = rule[2]
  if (words[4])
    requireValue(
      /^print\s*\(\s*([A-Za-z_]\w*)\s*\)$/.exec(words[4])?.[1] === total,
      '最后一行只能输出 ' + total + '。',
    )
  let a = 0,
    b = values.length,
    step = 1
  if (!each) {
    const span = /^range\s*\((.*)\)$/.exec(loop[2])
    requireValue(span, '请使用 range 或直接遍历 ' + list + '。')
    const parts = span[1].split(',')
    requireValue(parts.length <= 3, 'range 只接受 1 至 3 个参数。')
    const args = parts.map((x) =>
      /^len\s*\(\s*([A-Za-z_]\w*)\s*\)$/.exec(x.trim())?.[1] === list ? values.length : numeric(x),
    )
    if (args.length === 1) b = args[0]
    else {
      a = args[0]
      b = args[1]
      step = args[2] ?? 1
    }
    requireValue(step !== 0, 'range 的步长为 0，无法推进。')
  }
  const count = Math.max(0, Math.ceil((b - a) / step))
  requireValue(count <= 64, '最多推演 64 轮。请缩小 range 的范围。')
  const frames: Frame[] = []
  let value = initial
  for (let turn = 1; turn <= count; turn++) {
    const sub = a + (turn - 1) * step
    const index = sub < 0 ? values.length + sub : sub
    requireValue(
      index >= 0 && index < values.length,
      '第 ' +
        turn +
        ' 轮在第 ' +
        lines[3].line +
        ' 行越界。' +
        cursor +
        ' = ' +
        sub +
        '，' +
        list +
        ' 只有 ' +
        values.length +
        ' 项。',
    )
    const before = value,
      item = values[index]
    value = op === '=' ? item : op === '+=' ? before + item : before - item
    frames.push({ turn, variable: each ? item : sub, index, value: item, before, after: value })
  }
  return {
    names: { cursor, list, total },
    initial,
    values,
    each,
    op,
    a,
    b,
    step,
    lines,
    frames,
    output: value,
  }
}

export type ParsedLoop = ReturnType<typeof parseLoop>
export function predictions(input: string, n: number) {
  requireValue(input.length <= 1024 && input.trim(), '请先预测结果，可填最终值或每一轮的值。')
  const values = input
    .trim()
    .split(/[\s，,、]+/)
    .map((x) => numeric(x, 100_000_000))
  requireValue(
    values.length === 1 || values.length === n,
    '填 1 个最终值，或完整填写 ' + n + ' 个逐轮值。',
  )
  return values
}
export function diagnosis(plan: ParsedLoop, guess: number[]) {
  if (guess.length === 1)
    return guess[0] === plan.output
      ? '最终值与预测相符。'
      : '预测 ' + guess[0] + '，最终值 ' + plan.output + '。逐轮填写可找出第一次偏差。'
  const i = plan.frames.findIndex((r, i) => r.after !== guess[i])
  if (i === -1) return '逐轮累计值都相符。'
  const f = plan.frames[i]
  return (
    '第 ' +
    (i + 1) +
    ' 轮开始不同。预测 ' +
    guess[i] +
    '，实际 ' +
    f.after +
    '。' +
    plan.names.cursor +
    ' = ' +
    f.variable +
    '，上轮值 ' +
    f.before +
    '，本次取 ' +
    f.value +
    '。'
  )
}

// Recompute a rival explanation. Matching observations suggest a test, not a diagnosis.
export function checkPrediction(p: ParsedLoop, guess: number[]) {
  if (
    guess.length === 1
      ? p.output === guess[0]
      : p.frames.every((frame, i) => frame.after === guess[i])
  )
    return ''
  const trials: string[] = []
  if (
    !p.each &&
    guess.length === 1 &&
    p.frames.length < 64 &&
    p.a + p.frames.length * p.step === p.b
  ) {
    const idx = p.b < 0 ? p.values.length + p.b : p.b
    const item = p.values[idx]
    const stop = p.b + Math.sign(p.step)
    if (
      item !== undefined &&
      Math.abs(stop) <= 1_000_000 &&
      (p.op === '=' ? item : p.output + (p.op === '+=' ? item : -item)) === guess[0]
    ) {
      trials.push(
        '只把终点从 ' +
          p.b +
          ' 改成 ' +
          stop +
          '，就会多读 ' +
          p.names.list +
          '[' +
          p.b +
          '] = ' +
          item +
          '。',
      )
    }
  }
  for (const op of ['+=', '-=', '=']) {
    if (op === p.op) continue
    let acc = p.initial
    const actual = p.frames.map(
      (f) => (acc = op === '=' ? f.value : acc + (op === '+=' ? f.value : -f.value)),
    )
    if (guess.length === 1 ? acc === guess[0] : guess.every((n, i) => n === actual[i]))
      trials.push('只把 ' + p.names.total + ' 的 ' + p.op + ' 改成 ' + op + '。')
  }
  if (!trials.length) return ''
  if (trials.length > 1)
    return '有多种改法能得到你的预测。一次只改一处，看看中间值能否区分它们。' + trials.join('')
  return '有一种改法能得到你的预测。' + trials[0] + '用「改一个条件」试一次，再核对每一轮。'
}

export function compareLoops(left: ParsedLoop, right: ParsedLoop) {
  const changed: string[] = []
  if (left.initial !== right.initial) changed.push('初值')
  if (left.values.join() !== right.values.join()) changed.push('列表')
  if (left.op !== right.op) changed.push('赋值方式')
  if (left.each !== right.each) changed.push('遍历方式')
  if (left.a !== right.a) changed.push('起点')
  if (left.b !== right.b) changed.push('终点')
  if (left.step !== right.step) changed.push('步长')
  let point = ''
  if (left.initial !== right.initial) point = '进入循环前已有差异。'
  else
    for (let i = 0; i < Math.max(left.frames.length, right.frames.length); i++) {
      const a = left.frames[i],
        b = right.frames[i]
      if (
        !a ||
        !b ||
        a.index !== b.index ||
        a.value !== b.value ||
        a.after !== b.after ||
        a.variable !== b.variable
      ) {
        point =
          '从第 ' +
          (i + 1) +
          ' 轮起不同。' +
          (!a ? '上次已结束。' : !b ? '这次已结束。' : '更新后 ' + a.after + ' → ' + b.after + '。')
        break
      }
    }
  return (
    (changed.length ? '改变了' + changed.join('、') + '。' : '参数相同。') +
    '最终值 ' +
    left.output +
    ' → ' +
    right.output +
    '。' +
    (point || '取值和结果相同。')
  )
}

const savedRun = z
  .strictObject({
    source: z.string().min(1).max(4096),
    prediction: z.string().min(1).max(1024),
    at: z.int().nonnegative().max(8640000000000000),
    atTurn: z.int().min(0).max(64),
    reflection: z.string().max(600),
  })
  .refine((x) => {
    try {
      const n = parseLoop(x.source).frames.length
      predictions(x.prediction, n)
      return x.atTurn <= n
    } catch {
      return false
    }
  }, '这段程序或预测不在支持范围。')
export const programSheet = z.strictObject({ history: z.array(savedRun).max(12) })
export type ProgramSheet = z.infer<typeof programSheet>
export type ProgramRun = z.infer<typeof savedRun>
