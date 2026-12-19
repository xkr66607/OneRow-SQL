import type { DataRun } from './dossier.ts'

export type Observation = {
  id: string
  raw: string
  value: number | null
  issue: string
  offset: number
  odd: boolean
  repeat: boolean
  skipped: boolean
}
export function decimal(x: number | null) {
  if (x === null) return '无有效值'
  if (x !== 0 && Math.abs(x) < 0.00005) return x.toExponential(3)
  return String(Number(x.toFixed(4)))
}
function quantile(values: number[], q: number) {
  const k = (values.length - 1) * q,
    start = Math.floor(k)
  return values[start] + (values[Math.ceil(k)] - values[start]) * (k - start)
}
function summary(values: number[]) {
  const a = [...values].sort((a, b) => a - b),
    n = a.length
  return {
    n,
    mean: n ? a.reduce((x, y) => x + y, 0) / n : null,
    median: n ? quantile(a, 0.5) : null,
  }
}
// IDs are compared exactly after trimming. A repeated ID is never dropped automatically.
export function inspect(raw: string, omitted: number[] = []) {
  const rows: Observation[] = [],
    counts = new Map<string, number>(),
    excluded = new Set(omitted)
  const lines = raw
    .replace(/^\ufeff/, '')
    .replaceAll('\r\n', '\n')
    .replaceAll('\r', '\n')
    .split('\n')
  if (lines.length > 1000 || raw.length > 16000)
    throw Error('一次最多 1000 行、16000 字。请分批记录。')
  for (const [offset, line] of lines.entries()) {
    if (!line.trim()) continue
    const fields = line.split(/[,\t，]/).map((x) => x.trim())
    const id = fields[0] ?? '',
      item = fields[1] ?? ''
    let issue = ''
    if (fields.length !== 2 || !id || id.length > 80) issue = '行格式有误'
    else if (/^(?:|[-—]|na|n\/a|null|缺失|未披露)$/i.test(item)) issue = '缺失'
    else if (!/^[+-]?(?:\d+(?:\.\d{1,8})?|\.\d{1,8})$/.test(item) || Math.abs(Number(item)) > 1e9)
      issue = '数值待查'
    const value = issue ? null : Number(item)
    if (id) counts.set(id, 1 + (counts.get(id) || 0))
    rows.push({
      id,
      raw: line,
      offset,
      issue,
      value,
      repeat: false,
      odd: false,
      skipped: excluded.has(offset),
    })
  }
  const nums = rows.flatMap((r) => (r.value === null ? [] : [r.value])).sort((a, b) => a - b)
  const q1 = nums.length >= 4 ? quantile(nums, 0.25) : 0,
    q3 = nums.length >= 4 ? quantile(nums, 0.75) : 0,
    span = 1.5 * (q3 - q1)
  for (const r of rows) {
    r.repeat = (counts.get(r.id) ?? 0) > 1
    r.odd = r.value !== null && nums.length >= 4 && (r.value < q1 - span || r.value > q3 + span)
  }
  const adjusted = rows.flatMap((r) => (r.value === null || r.skipped ? [] : [r.value]))
  return {
    rows,
    before: summary(nums),
    after: summary(adjusted),
    duplicates: [...counts.values()].filter((n) => n > 1).length,
    missing: rows.filter((r) => r.issue === '缺失').length,
    invalid: rows.filter((r) => r.issue !== '' && r.issue !== '缺失').length,
    suspects: rows.filter((r) => r.odd).length,
    removed: nums.length - adjusted.length,
  }
}
export type Observations = ReturnType<typeof inspect>
export function stats(run: DataRun) {
  const s = inspect(run.raw, run.omitted)
  return [
    run.name + '（' + run.unit + '） · ' + run.condition,
    s.rows.length +
      ' 行，缺失 ' +
      s.missing +
      '，格式待核 ' +
      s.invalid +
      '，重复编号 ' +
      s.duplicates +
      ' 组，离群候选 ' +
      s.suspects +
      ' 行。',
    [s.before, s.after]
      .map(
        (v, i) =>
          (i ? '筛选副本' : '原始有效值') +
          ' n=' +
          v.n +
          '，均值 ' +
          decimal(v.mean) +
          '，中位数 ' +
          decimal(v.median),
      )
      .join(' → '),
    s.removed ? '人工排除 ' + s.removed + ' 行 · ' + run.why : '未手动排除。',
    run.observed,
    run.failure ? '失败记录　' + run.failure : '',
    run.next ? '下次补测　' + run.next : '',
  ].filter(Boolean)
}
export function runProblem(run: DataRun) {
  if (!run.name.trim() || !run.unit.trim() || !run.condition.trim())
    return '写明名称、单位和测量条件。'
  let s: Observations
  try {
    s = inspect(run.raw, run.omitted)
  } catch {
    return '一次最多 1000 行、16000 字。'
  }
  if (!s.rows.length) return '请录入原始数据，每行包含编号和测量值。'
  if (s.removed && !run.why.trim()) return '给筛选副本写下排除原因。'
  if (!s.after.n && !run.failure.trim()) return '没有有效观测，请记录失败原因。'
  return ''
}
