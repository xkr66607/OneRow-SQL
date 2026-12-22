import { numericText as norm } from './notation.ts'
import {
  calculate,
  replay,
  methods,
  type Experiment,
  type LabCheck,
  type Output,
  type Run,
} from './experiments.ts'
import { addDays, type Entry } from './model.ts'
import { returnPoint } from './ink-return.ts'

const spec = {
  curve: { k: 2, ask: ['定积分', '几何面积'] },
  motion: { k: 1, ask: ['位移（米）', '路程（米）'] },
  matrix: { k: 2, ask: ['先 A 再 B 的横坐标', '先 B 再 A 的横坐标'] },
  circuit: { k: 0, ask: ['截止频率（Hz）', '模拟输出峰值（V）'] },
}
export function labSource(entries: Entry[], parent?: Experiment['parent']) {
  if (!parent) return true
  const e = entries.find((x) => x.id === parent.id)
  return !!(
    e &&
    e.local === !!parent.localOnly &&
    !e.archived &&
    !e.verify &&
    e.version === parent.version &&
    (e.sourceRevision ?? 1) === parent.revision &&
    !e.attempts.at(-1)?.dispute &&
    (!e.inkReturn || returnPoint(entries, e.id)) &&
    e.guidance?.some(
      (s) =>
        s.id === parent.guide &&
        s.version === parent.version &&
        s.revision === parent.revision &&
        (s.checked ? s.segment : -1) === parent.segment,
    )
  )
}
export function pendingLab(w: Experiment, today?: string) {
  return w.history.findIndex(
    ({ check: c }) => c && !c.submitted && (!today || c.opened || today > c.created),
  )
}
export function dueLab(c: LabCheck) {
  return addDays(c.created, 1)
}
export function labNumber(raw: string) {
  const parts = norm(raw).split('/')
  if (
    raw.length > 40 ||
    parts.length > 2 ||
    parts.some(
      (x) =>
        !/^[-+]?(?:\d+(?:\.\d*)?|\.\d+)(?:e[+-]?\d{1,3})?$/i.test(x.trim()) ||
        !Number.isFinite(Number(x)),
    )
  )
    return null
  const n = Number(parts[0]) / Number(parts[1] ?? 1)
  return Number.isFinite(n) ? n : null
}
function close(x: number, reference: number) {
  return Math.abs(x - reference) <= Math.max(1e-6, Math.abs(reference) * 1e-4)
}
function same(a: Output, b: Output) {
  return a.metrics.every((v, i) => close(v, b.metrics[i]))
}
function make(row: Run, replacement: string) {
  const method = row.input.method
  const { k, ask } = spec[method]
  const fields = [...row.input.fields]
  const from = fields[k]
  fields[k] = replacement
  // A new circuit is a theoretical prediction. Never attribute a new voltage to the old recording.
  if (method === 'circuit') fields[4] = ''
  const result = calculate({ method, fields })
  return {
    result,
    method,
    fields,
    ask,
    k,
    changed: methods[method].fields[k] + '　' + from + ' → ' + replacement,
  }
}
export function labTask(row: Run) {
  if (!row.check || !replay(row)) return null
  try {
    const task = make(row, row.check.replacement)
    if (row.check.snapshot != null && row.check.snapshot !== task.result.summary) return null
    return task
  } catch {
    return null
  }
}
function alreadyTried(w: Experiment, index: number, result: Output, through: number) {
  const method = w.history[index].input.method
  return w.history.slice(0, through).some((row, i) => {
    if (row.input.method !== method) return false
    const old = replay(row)
    if (!old || same(old, result)) return true
    if (i === index || !row.check?.submitted) return false
    const previous = labTask(row)
    return !previous || same(previous.result, result)
  })
}
export function scheduleLab(w: Experiment, index: number, today: string): LabCheck {
  const row = w.history[index]
  if (!row || row.check || pendingLab(w) !== -1 || !replay(row))
    throw Error('请先完成已留的题，或换一轮可复现的实验。')
  const x = Number(norm(row.input.fields[spec[row.input.method].k]))
  for (const d of [1, -1, 2, -2, 3, -3, 5, -5, 10, -10, 0.5, -0.5]) {
    const replacement = String(Math.round((x + d) * 1e6) / 1e6)
    let task
    try {
      task = make(row, replacement)
    } catch {
      continue
    }
    if (!alreadyTried(w, index, task.result, w.history.length))
      return { created: today, replacement, first: '', second: '', why: '' }
  }
  throw Error('没有找到能改变答案的新条件，试试换一组输入。')
}
export function submitLab(w: Experiment, index: number, today: string): LabCheck {
  const row = w.history[index],
    c = row?.check
  const task = row && labTask(row)
  if (!task || !c?.opened || c.submitted) throw Error('这道题无法再次提交，请检查原记录。')
  if (today < c.opened) throw Error('设备日期早于开题日，请先检查日期。')
  if (labNumber(c.first) == null || labNumber(c.second) == null)
    throw Error('两处都要填有限数值，可以写 2/3 或 −1.5。')
  if (!c.why.trim() || c.helped == null) throw Error('请写下思路，并选择有没有用帮助。')
  return { ...c, submitted: today, through: w.history.length, snapshot: task.result.summary }
}
export function labMark(w: Experiment, index: number) {
  const row = w.history[index],
    c = row?.check
  const task = row && labTask(row)
  if (
    !task ||
    !c?.opened ||
    !c.submitted ||
    !c.through ||
    c.through <= index ||
    c.through > w.history.length
  )
    return null
  const a = labNumber(c.first),
    b = labNumber(c.second)
  if (a == null || b == null) return null
  const matches = [close(a, task.result.metrics[0]), close(b, task.result.metrics[1])]
  // Later replay must not erase an earlier independent attempt.
  const seen = alreadyTried(w, index, task.result, c.through)
  const label = c.helped
    ? '用过帮助'
    : seen
      ? '本组已算过相同结果'
      : c.opened <= c.created
        ? '当天已见题'
        : '跨日首次打开 · 自报独立'
  return {
    matches,
    label,
    independent: c.helped === false && !seen && c.opened > c.created && matches.every(Boolean),
  }
}
