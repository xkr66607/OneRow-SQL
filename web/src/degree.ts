import { z } from 'zod'

const label = z.string().max(120)
const doc = z.string().max(30000)
const id = z.uuid()
const ts = z.int().min(0).max(8640000000000000)
export const profile = z.object({
  id,
  school: label,
  cohort: label,
  campus: label,
  major: label,
  term: label,
  alias: label,
  rules: doc,
  earned: doc,
  offers: doc,
  focus: label,
  locked: z.array(z.string().max(900)).max(150),
  updated: ts,
})
export const degrees = z
  .object({ list: z.array(profile).max(60), removed: z.array(id).max(3000) })
  .refine(
    (x) =>
      new Set(x.list.map((y) => y.id)).size === x.list.length &&
      x.list.every((v) => !x.removed.includes(v.id)),
  )
export type Degree = z.infer<typeof profile>
export type Degrees = z.infer<typeof degrees>
export const noDegree = (): Degrees => ({ list: [], removed: [] })
export const startDegree = (): Degree => ({
  id: crypto.randomUUID(),
  school: '',
  cohort: '',
  campus: '',
  major: '',
  term: '',
  alias: '',
  rules: '',
  earned: '',
  offers: '',
  focus: '',
  locked: [],
  updated: Date.now(),
})
export function joinDegrees(a: Degrees, b: Degrees) {
  const deny = new Set([...a.removed, ...a.list.map((v) => v.id)])
  return {
    list: [...a.list, ...b.list.filter((x) => !deny.has(x.id))],
    removed: [...a.removed, ...b.removed.filter((x) => !deny.has(x))],
  }
}
export function keepDegree(d: Degrees, v: Degree) {
  if (d.removed.includes(v.id)) throw Error('方案已移除')
  return {
    list: [{ ...v, updated: Date.now() }, ...d.list.filter((x) => x.id !== v.id)],
    removed: d.removed,
  }
}
export const clearDegree = (d: Degrees, k: string) => ({
  ...d,
  list: d.list.filter((x) => x.id !== k),
  removed: [...d.removed, k],
})
const split = (s: string) =>
  s
    .split(/[+、]/)
    .map((x) => x.trim())
    .filter((x) => !!x && x !== '-')
const norm = (s: string) => s.normalize('NFKC').trim().toLowerCase().replace(/\s+/gu, '')
const code = (s: string) => norm(s).toUpperCase()
const tick = (s: string) => (/^\d{1,3}(?:\.\d{1,2})?$/.test(s) ? Math.round(Number(s) * 100) : -1)
export const pts = (n: number) => String(n / 100)
export type Slot = { day: number; a: number; b: number; parity: string }
export function slots(raw: string) {
  const rows: Slot[] = []
  for (const part of split(raw.normalize('NFKC').replace(/\s+/g, ''))) {
    const m =
      /^(?:周|星期)([一二三四五六日天1-7])([0-1]?\d|2[0-3]):([0-5]\d)[~\-至–—]([0-1]?\d|2[0-3]):([0-5]\d)([单双])?$/.exec(
        part,
      )
    if (!m) return []
    const a = Number(m[2]) * 60 + Number(m[3]),
      b = Number(m[4]) * 60 + Number(m[5])
    if (a >= b) return []
    const day = Number(m[1]) || Math.min(7, ' 一二三四五六日天'.indexOf(m[1]))
    rows.push({ day, a, b, parity: m[6] || '' })
  }
  return rows
}
export function clash(a: Slot[], b: Slot[]) {
  return a.some((x) =>
    b.some(
      (y) =>
        x.day === y.day &&
        (!x.parity || !y.parity || x.parity === y.parity) &&
        x.a < y.b &&
        x.b > y.a,
    ),
  )
}
export type Offering = {
  id: string
  code: string
  group: string
  label: string
  value: number
  teacher: string
  when: string
  times: Slot[]
  campus: string
  requires: string[]
  exam: string
  source: string
  status: string
  topics: string[]
  row: number
}
type Credit = {
  key: string
  code: string
  group: string
  label: string
  value: number
  source: string
  flags: string[]
  row: number
  accepted: boolean
  form: string
}
type Rule = {
  group: string
  source: string
  required: number
  got: number
  missing: number
  row: number
}
export type Check = {
  rules: Rule[]
  credits: Credit[]
  offers: Offering[]
  errors: string[]
  warnings: string[]
  passed: Set<string>
}
export function parseDegree(d: Degree): Check {
  const errors: string[] = [],
    warnings: string[] = []
  const rules: Rule[] = [],
    credits: Credit[] = [],
    offers: Offering[] = []
  const passed = new Set<string>()
  function lines(
    source: string,
    name: string,
    min: number,
    max: number,
    read: (row: string[], i: number) => void,
  ) {
    if (source.length > 30000) {
      errors.push(name + '超过 3 万字')
      return
    }
    const list = source.split(/\r?\n/)
    if (list.length > 400) {
      errors.push(name + '最多 400 行')
      return
    }
    list.forEach((row, i) => {
      if (!row.trim() || row.trim().startsWith('#')) return
      const cells = row.split(row.includes('\t') ? /\t/ : /[,，]/).map((x) => x.trim())
      if (cells.length < min || cells.length > max || cells.some((x) => x.length > 160)) {
        errors.push(
          name +
            '第 ' +
            (i + 1) +
            ' 行，需 ' +
            (min === max ? min : min + ' 至 ' + max) +
            ' 列，每格最多 160 字。',
        )
        return
      }
      read(cells, i + 1)
    })
  }
  lines(d.rules, '要求', 3, 3, ([group, v, source], row) => {
    const required = tick(v.normalize('NFKC'))
    if (
      !group ||
      required < 0 ||
      !source ||
      source === '-' ||
      rules.some((b) => norm(b.group) === norm(group))
    ) {
      errors.push('要求第 ' + row + ' 行，检查类别是否重复、学分和依据是否齐全。')
      return
    }
    rules.push({ group, required, got: 0, source, missing: required, row })
  })
  lines(d.earned, '成绩', 6, 7, ([c, label, val, group, form, source, same = ''], row) => {
    const value = tick(val.normalize('NFKC')),
      key = code(same && same !== '-' ? same : c)
    if (!code(c) || c === '-' || !label || value <= 0 || !key) {
      errors.push('成绩第 ' + row + ' 行，检查课程代码、课名和学分。')
      return
    }
    const flags: string[] = []
    if (!rules.some((r) => r.group === group)) flags.push('未匹配培养要求')
    if (!source || source === '-') flags.push('缺核验依据')
    if (form !== '已确认') flags.push((form || '状态不明') + '待核实')
    credits.push({
      key,
      code: code(c),
      group,
      label,
      value,
      source,
      flags,
      row,
      accepted: false,
      form,
    })
  })
  const by = new Map<string, Credit[]>()
  const parent = new Map<string, string>()
  function root(key: string) {
    while (parent.has(key)) key = parent.get(key)!
    return key
  }
  const verified = credits.filter((x) => !x.flags.length)
  for (const item of verified) {
    const a = root(item.code),
      b = root(item.key)
    if (a !== b) parent.set(a, b)
  }
  for (const item of verified) {
    const key = root(item.key)
    by.set(key, [...(by.get(key) || []), item])
  }
  for (const clear of by.values()) {
    const first = clear[0]
    if (
      clear.some((x) => x.group !== first.group || x.value !== first.value || x.key !== first.key)
    )
      clear.forEach((x) => x.flags.push('同一认定代码存在类别、归属或学分冲突'))
    else {
      for (const row of clear.slice(1)) row.flags.push('与第 ' + first.row + ' 行重复，仅计一次')
      first.accepted = true
      const rule = rules.find((r) => r.group === first.group)!
      rule.got += first.value
      rule.missing = Math.max(0, rule.required - rule.got)
      for (const row of clear) passed.add(row.code)
      passed.add(first.key)
    }
  }
  lines(
    d.offers,
    '开课',
    11,
    12,
    (
      [c, label, val, group, teacher, when, campus, need, exam, source, status, topics = ''],
      row,
    ) => {
      const value = tick(val.normalize('NFKC'))
      if (!code(c) || code(c) === '-' || !label || !teacher || value <= 0 || !group) {
        errors.push('开课第 ' + row + ' 行，检查代码、课程、教师、类别和学分。')
        return
      }
      const id = JSON.stringify([code(c), teacher, when, campus, label])
      if (id.length > 900 || offers.some((x) => x.id === id)) {
        errors.push('开课第 ' + row + ' 行，授课班重复或字段过长。')
        return
      }
      offers.push({
        id,
        code: code(c),
        label,
        value,
        group,
        teacher,
        when,
        times: slots(when),
        campus,
        requires: split(need).map(code),
        exam,
        source,
        status,
        topics: split(topics),
        row,
      })
    },
  )
  if (!rules.length) warnings.push('没有培养方案，不估算毕业差额。')
  if (!d.campus.trim()) warnings.push('未填写校区，无法核对跨校区通勤。')
  if (d.locked.some((v) => !offers.some((x) => x.id === v)))
    warnings.push('部分已固定的班级发生变化，请重新选择。')
  return { rules, credits, offers, errors, warnings, passed }
}
export function rank(d: Degree, report = parseDegree(d)) {
  const { offers, passed, rules } = report
  const fixed = offers.filter((x) => d.locked.includes(x.id))
  const words = d.focus
    .split(/[\s,，、+]/)
    .map(norm)
    .filter(Boolean)
  return offers
    .map((x) => {
      const lock = fixed.includes(x)
      const why: string[] = []
      const unmet = x.requires.filter((k) => !passed.has(k))
      if (unmet.length) why.push('先修待确认 ' + unmet.join('、'))
      if (x.status !== '可选') why.push('开放对象待核')
      if (!x.source || x.source === '-') why.push('缺少开课依据')
      if (!x.times.length) why.push('上课时段待核')
      if (!x.campus || x.campus === '-' || !d.campus.trim()) why.push('校区待核')
      else if (norm(x.campus) !== norm(d.campus)) why.push('跨校区')
      if (passed.has(x.code)) why.push('已有该课记录')
      for (const p of fixed)
        if (p.id !== x.id) {
          if (x.code === p.code) why.push('同课不同班 · ' + p.teacher)
          if (clash(x.times, p.times)) why.push('时间冲突 · ' + p.label + ' ' + p.teacher)
        }
      const deficit = rules.find((r) => r.group === x.group)?.missing || 0
      const interest = words.filter((w) =>
        norm(x.label + x.exam + x.topics.join(' ')).includes(w),
      ).length
      return { x, lock, why, interest, useful: Math.min(deficit, x.value) }
    })
    .sort(
      (a, b) =>
        Number(b.lock) - Number(a.lock) ||
        a.why.length - b.why.length ||
        b.interest - a.interest ||
        b.useful - a.useful ||
        a.x.row - b.x.row,
    )
}
export function alternative(d: Degree, report = parseDegree(d)) {
  // Deterministic greedy recommendation; the original fixed groups remain fixed.
  const out = d.locked.filter((v) => report.offers.some((y) => y.id === v))
  const remaining = new Map(report.rules.map((r) => [r.group, r.missing]))
  const picked = report.offers.filter((c) => out.includes(c.id))
  const rows = rank(d, report)
  for (const a of rows.filter((v) => v.lock && !v.why.length))
    remaining.set(a.x.group, Math.max(0, (remaining.get(a.x.group) || 0) - a.x.value))
  for (const a of rows) {
    if (a.lock || a.why.length || out.length >= 150 || (!a.interest && !remaining.get(a.x.group)))
      continue
    if (picked.some((z) => z.code === a.x.code || clash(z.times, a.x.times))) continue
    remaining.set(a.x.group, Math.max(0, (remaining.get(a.x.group) || 0) - a.x.value))
    out.push(a.x.id)
    picked.push(a.x)
  }
  return out
}
export function common(a: Offering, b: Offering) {
  const shared = a.topics.filter((x) => b.topics.some((y) => norm(x) === norm(y)))
  return {
    shared,
    left: a.topics.filter((x) => !shared.includes(x)),
    right: b.topics.filter((y) => !shared.some((x) => norm(y) === norm(x))),
  }
}
