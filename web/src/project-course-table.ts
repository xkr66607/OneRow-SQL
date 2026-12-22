/** Personal workbook. Raw rows and their physical line numbers stay local. */
export const sampleSheet =
  '凭证,日期,类别,金额,方向\nA1,2026-04-02,交通,12,支出\nA2,2026-04-09,交通,30,支出\n\nA2,2026-04-09,交通,30,支出\nA3,2026-04-16,餐饮,18.50,支出\nA4,2026-04-21,交通,5,退款\nA5,2026-05-01,交通,3,支出'
export const secondSheet =
  '用途,报销日,单号,人民币,收支\n文具,2026/5/1,D1,16.40,付\n住宿,2026/5/3,D2,"1,120.00",付\n文具,2026/5/4,D3,6.40,退\n住宿,2026/5/3,D2,"1,120.00",付\n文具,2026/5/32,D4,40,付\n住宿,2026/6/1,D5,85,付'
export const sheetLimit = 120000
export type RawLine = { line: number; data: string[] }
export type Grid = { headers: string[]; rows: RawLine[] }
export type Columns = {
  date: string
  amount: string
  category: string
  ticket: string
  flow: string
}
export const labels: Columns = {
  date: '日期',
  amount: '金额',
  category: '类别',
  ticket: '凭证号（可不选）',
  flow: '方向（可不选）',
}
export const columnKeys = Object.keys(labels) as (keyof Columns)[]
export type Task = {
  columns: Columns
  merge: boolean
  reimburse: boolean
  expression: string
  target: string
}
export type CleanRow = {
  line: number
  date: string
  month: string
  category: string
  cents: number
}
export type Proof = {
  source: RawLine
  why: string
  row?: CleanRow
  selected: boolean
  total: number
  flag: boolean
}
export type Run = {
  proof: Proof[]
  total: number
  chosen: number
  good: number
  flagged: number
  missing?: string
  parts: { month: string; category: string; cents: number; count: number }[]
}
export function parseSheet(text: string): Grid {
  if (text.length > sheetLimit || text.includes('\0'))
    throw Error('请换成 12 万字以内的 UTF-8 文本表格。Excel 请先另存为 CSV。')
  const data = text.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n')
  const first = data.split('\n').find((t) => t.trim()) || ''
  const header = first.replace(/"[^"]*"/g, '')
  const sep = header.includes('\t')
    ? '\t'
    : header.includes(';') && !header.includes(',')
      ? ';'
      : ','
  const rows: RawLine[] = []
  let line = 1,
    start = 1,
    quoted = false,
    closed = false,
    row: string[] = [],
    cell = ''
  for (let i = 0; i <= data.length; i++) {
    if (i === data.length && data.endsWith('\n') && !quoted) break
    const ch = data[i] ?? '\n'
    if (quoted) {
      if (ch === '"') {
        if (data[i + 1] === '"') {
          cell += '"'
          i++
        } else {
          quoted = false
          closed = true
        }
      } else {
        if (ch === '\n') line++
        cell += ch
      }
    } else if (ch === sep || ch === '\n') {
      row.push(cell.trim())
      if (row.length > 32) throw Error('请保留任务所需的列，每张表最多 32 列。')
      closed = false
      cell = ''
      if (ch === '\n') {
        if (rows.length || row.some(Boolean)) rows.push({ line: start, data: row })
        if (rows.length > 1001) throw Error('一次最多读 1000 条记录。请先按月份分表。')
        row = []
        line++
        start = line
      }
    } else if (closed) {
      if (ch.trim()) throw Error('第 ' + line + ' 行引号后有多余字符，请检查分隔符。')
    } else if (ch === '"') {
      if (cell.trim()) throw Error('第 ' + line + ' 行引号未转义。单元格内的引号请写成两个引号。')
      quoted = true
      cell = ''
    } else cell += ch
  }
  if (quoted) throw Error('第 ' + start + ' 行引号没有闭合。')
  const headers = rows.shift()?.data || []
  if (headers.length < 3 || !rows.length)
    throw Error('请保留表头和至少一条记录，用逗号、分号或制表符分隔日期、金额、类别等列。')
  if (headers.some((t) => !t || t.length > 60) || new Set(headers).size !== headers.length)
    throw Error('表头应唯一、非空，每列名称不超过 60 字。')
  return { headers, rows }
}
export function inferColumns(headers: string[]): Columns {
  const col = (r: RegExp) => headers.find((h) => r.test(h)) || ''
  return {
    date: col(/^(日期|交易日期|时间|入账日[期]?|发生日期|报销日[期]?|日期时间|date|day)$/i),
    amount: col(/^(金额(?:元|（元）|\(元\))?|人民币|费用|支出|实付|amount|price|cost)$/i),
    category: col(/^(类别|分类|科目|项目|用途|费用类别|category|item)$/i),
    ticket: col(/^(凭证号?|单号|订单号|编号|流水号|id|ticket)$/i),
    flow: col(/^(方向|收支|收支类型|交易类型|type|flow|direction)$/i),
  }
}
export function cleanDate(input: string) {
  const parts = /^(\d{4})([-/.])(\d{1,2})\2(\d{1,2})$/.exec(input)
  if (!parts) return ''
  const [year, month, day] = [+parts[1], +parts[3], +parts[4]]
  if (
    year < 1000 ||
    month < 1 ||
    month > 12 ||
    day < 1 ||
    day > new Date(Date.UTC(year, month, 0)).getUTCDate()
  )
    return ''
  return [year, String(month).padStart(2, '0'), String(day).padStart(2, '0')].join('-')
}
export function readMoney(v: string) {
  const m = /^[¥￥]?([+-]?)(\d{1,10}|\d{1,3}(?:,\d{3}){1,3})(?:\.(\d{1,2}))?$/.exec(v.trim())
  if (!m) return null
  const units = +m[2].replaceAll(',', '')
  if (units > 9999999999) return null
  return (m[1] === '-' ? -1 : 1) * (units * 100 + Number((m[3] || '').padEnd(2, '0')))
}
export function money(cents: number) {
  return (
    (cents < 0 ? '-' : '') +
    Math.floor(Math.abs(cents) / 100) +
    '.' +
    String(Math.abs(cents) % 100).padStart(2, '0')
  )
}
const syntax =
  '仅支持 r["month"] == "2026-04" 等条件，用 and 连接；字段限 month、date、category 和整数 cents。'
type Condition = {
  field: 'month' | 'date' | 'category' | 'cents'
  op: string
  value: string | number
}
export function predicates(code: string) {
  const parsed: Condition[] = []
  if (code.length > 350) throw Error('条件最多 350 字。')
  let rest = code.trim()
  if (!rest || rest === 'True') return []
  while (rest) {
    const m =
      /^r\[\s*(["'])(month|date|category|cents)\1\s*\]\s*(==|!=|>=|<=|>|<)\s*(?:"([^"\\\r\n]*)"|'([^'\\\r\n]*)'|(-?(?:[1-9]\d{0,11}|0)))(?:\s+and\s+(?=\S)|$)/.exec(
        rest,
      )
    if (!m) throw Error(syntax)
    const field = m[2] as Condition['field'],
      op = m[3],
      value = m[4] ?? m[5] ?? Number(m[6])
    if (field === 'cents' && typeof value !== 'number')
      throw Error('cents 的单位是分，请输入不带引号的整数。')
    if (field !== 'cents') {
      if (typeof value !== 'string' || !value.trim())
        throw Error('日期、月份、类别请写成带引号的非空文本。')
      if (field === 'category' && op !== '==' && op !== '!=') throw Error('类别只比较 == 或 !=。')
      if (field === 'month' && !/^[1-9]\d{3}-(0[1-9]|1[0-2])$/.test(value))
        throw Error('月份使用 YYYY-MM。')
      if (field === 'date' && cleanDate(value) !== value) throw Error('日期使用有效的 YYYY-MM-DD。')
    }
    parsed.push({ field, op, value })
    rest = rest.slice(m[0].length)
  }
  return parsed
}
function matches(row: CleanRow, conditions: Condition[]) {
  return conditions.every(({ field, op, value }) => {
    const a = row[field]
    switch (op) {
      case '==':
        return a === value
      case '!=':
        return a !== value
      case '<':
        return a < value
      case '>':
        return a > value
      case '<=':
        return a <= value
      default:
        return a >= value
    }
  })
}
export function newTask(grid: Grid): Task {
  const columns = inferColumns(grid.headers)
  const month =
    grid.rows
      .map((r) => cleanDate(r.data[grid.headers.indexOf(columns.date)] || ''))
      .find(Boolean)
      ?.slice(0, 7) || ''
  return {
    columns,
    merge: true,
    reimburse: true,
    expression: '',
    target: month,
  }
}
export function hintExpression(grid: Grid, task: Task, stage: number) {
  const rows = report(grid, { ...task, expression: '' }).proof.flatMap((p) =>
    p.row ? [p.row] : [],
  )
  const field = stage === 0 ? 'category' : 'month'
  const value =
    field === 'category'
      ? rows.find(
          (r) =>
            !/[\\\r\n]/.test(r.category) &&
            !(r.category.includes('"') && r.category.includes("'")) &&
            r.category.length < 320,
        )?.category
      : rows.find((r) => r.month === task.target)?.month
  if (!value)
    throw Error(
      stage === 0
        ? '没有可用的类别。请检查有效行，暂不支持含换行、反斜杠或单双引号混用的类别。'
        : '核对月份没有有效记录。请先确认表头和要统计的月份。',
    )
  const q = value.includes('"') ? "'" : '"'
  return 'r["' + field + '"] == ' + q + value + q
}

/** Descriptive teaching model for worksheets. Never executes a user's Python. */
export function report(grid: Grid, task: Task): Run {
  const { columns: c, merge, reimburse } = task
  const picks = columnKeys.map((k) => c[k]).filter(Boolean)
  if (!c.date || !c.amount || !c.category || !picks.every((h) => grid.headers.includes(h)))
    throw Error('请把原表中的日期、金额和类别三列选全。')
  if (new Set(picks).size !== picks.length) throw Error('每列只能扮演一个角色。')
  const conditions = predicates(task.expression)
  const idx = (key: keyof Columns) => grid.headers.indexOf(c[key])
  const signatures = new Map<string, string>()
  const conflicts = new Set<string>()
  if (c.ticket) {
    for (const r of grid.rows) {
      const ticket = r.data[idx('ticket')]
      if (!ticket) continue
      const signature = JSON.stringify(r.data)
      if (signatures.has(ticket) && signatures.get(ticket) !== signature) conflicts.add(ticket)
      signatures.set(ticket, signature)
    }
  }
  const seen = new Map<string, number>()
  const groups = new Map<string, Run['parts'][number]>()
  let total = 0,
    chosen = 0,
    good = 0,
    flagged = 0
  const proof = grid.rows.map((source): Proof => {
    const get = (key: keyof Columns) => source.data[idx(key)] || ''
    const skip = (why: string): Proof => {
      flagged++
      return { source, why, selected: false, total, flag: true }
    }
    if (!source.data.some(Boolean)) return skip('空行')
    if (source.data.length !== grid.headers.length) return skip('列数不符')
    const date = cleanDate(get('date')),
      category = get('category')
    const amount = readMoney(get('amount')),
      ticket = get('ticket')
    const flow = get('flow').toLowerCase()
    const refund = /^(退款|退回|退费|退|冲销|refund|return)$/.test(flow)
    if (conflicts.has(ticket)) return skip('凭证号相同、内容不同，整组待核')
    if (!date) return skip('无效日期')
    if (amount === null) return skip('金额不是两位以内小数或超出范围')
    if (!category) return skip('类别缺失')
    if (
      c.flow &&
      !refund &&
      !/^(付|支出|付款|消费|开支|报销|正常|debit|expense|pay|payment)$/.test(flow)
    )
      return skip('方向未识别')
    if (c.ticket && !ticket) return skip('凭证号缺失')
    const key = ticket || JSON.stringify(source.data)
    const duplicate = seen.get(key)
    if (duplicate && merge) return skip('重复第 ' + duplicate + ' 行，保留首条')
    if (!duplicate) seen.set(key, source.line)
    const row = {
      line: source.line,
      date,
      month: date.slice(0, 7),
      category,
      cents: refund && reimburse ? -Math.abs(amount) : amount,
    }
    const selected = matches(row, conditions)
    good++
    if (selected) {
      total += row.cents
      chosen++
      const groupKey = JSON.stringify([row.month, category])
      const group = groups.get(groupKey) || {
        month: row.month,
        category,
        cents: 0,
        count: 0,
      }
      group.cents += row.cents
      group.count++
      groups.set(groupKey, group)
    }
    const flag = !!duplicate || refund || amount < 0
    if (flag) flagged++
    const why =
      (duplicate ? '重复仍保留 · ' : '') +
      (refund ? (reimburse ? '退款按负值 · ' : '退款沿用原符号 · ') : '') +
      (selected ? '计入' : '条件不符')
    return { source, row, why, selected, total, flag }
  })
  const missing = proof.find((r) => r.row && (r.row.month === task.target) !== r.selected)
  return {
    proof,
    total,
    chosen,
    good,
    flagged,
    parts: [...groups.values()],
    missing: missing
      ? '第 ' +
        missing.source.line +
        ' 行' +
        (missing.selected ? '多算' : '漏算') +
        '，按 ' +
        task.target +
        ' 整月核对条件。'
      : undefined,
  }
}
// Reordering or renaming columns does not make the original records unseen.
// Ignore blank lines and order only in this comparison, never in the audit trace.
export function sameRows(a: Grid, b: Grid) {
  const keys = (g: Grid) =>
    g.rows
      .filter((r) => r.data.some(Boolean))
      .map((r) => JSON.stringify([...r.data].sort()))
      .sort()
  return JSON.stringify(keys(a)) === JSON.stringify(keys(b))
}
export function oneChange(a: Task, b: Task) {
  if (a.target !== b.target || columnKeys.some((k) => a.columns[k] !== b.columns[k])) return ''
  const norm = (s: string) =>
    JSON.stringify([...new Set(predicates(s).map((x) => JSON.stringify(x)))].sort())
  const changed = [
    a.merge !== b.merge && '重复记录',
    a.reimburse !== b.reimburse && '退款符号',
    norm(a.expression) !== norm(b.expression) && '筛选条件',
  ].filter(Boolean)
  return changed.length === 1 ? String(changed[0]) : ''
}
export function checkAssignment(grid: Grid, task: Task, r: Run, stage: number, first?: Grid) {
  if (!r.good) return '没有能计算的行。请核对列名、日期、方向与原始凭证。'
  const expected = inferColumns(grid.headers)
  if (expected.flow && !task.columns.flow) return '表里有方向列，请先对应它，避免把正数退款当支出。'
  if (expected.ticket && !task.columns.ticket) return '表里有凭证号列，请先对应它，再核对同号冲突。'
  if (stage === 0) {
    const category = predicates(task.expression).find(
      (p) => p.field === 'category' && p.op === '==',
    )?.value
    if (!category) return '今天只统计一个类别，请写 category 等于某个类别的条件。'
    const missed = r.proof.find((p) => p.row?.category === category && !p.selected)
    if (missed) return '第 ' + missed.source.line + ' 行也是这一类，额外条件漏算了它。'
  }
  if (stage >= 1) {
    if (!/^[1-9]\d{3}-(0[1-9]|1[0-2])$/.test(task.target)) return '请写下核对月份，例如 2026-04。'
    if (!predicates(task.expression).some((p) => p.field === 'month' || p.field === 'date'))
      return '请在代码中写出月份或日期条件，避免把下个月也算进去。'
    if (r.missing) return r.missing
    if (!task.merge || !task.reimburse)
      return '本次要求仅保留首条重复记录，退款记负。请从对照条件切回后再核算。'
    if (stage === 2) {
      if (!first) return '请先保留一张起步表，再导入第二张新表。'
      if ([...grid.headers].sort().join('\0') === [...first.headers].sort().join('\0'))
        return '新表至少要有一个不同的列名，仅调整顺序不算换表。'
      if (sameRows(grid, first)) return '只有表头或顺序改变了。请换一张明细也不同的表。'
      if (!r.proof.some((p) => p.flag && p.why !== '空行'))
        return '新表还需至少一条异常、重复或退款记录，用来核对处理方式。'
    }
  }
  return r.chosen ? '' : '没有符合条件的记录。请检查类别大小写、日期和金额单位。'
}
export function contrast(a: Run, b: Run) {
  const right = new Map(b.proof.map((p) => [p.source.line, p]))
  const changes = a.proof.filter((l) => {
    const r = right.get(l.source.line)
    return r && (r.selected !== l.selected || (r.selected && r.row?.cents !== l.row?.cents))
  })
  const delta = b.total - a.total
  if (!changes.length) return '改动没有改变计入的行与金额。'
  const l = changes[0],
    r = right.get(l.source.line)!
  const item = (p: Proof) => (p.selected ? money(p.row!.cents) + ' 元' : p.why)
  return (
    '差额 ' +
    (delta > 0 ? '+' : '') +
    money(delta) +
    ' 元 · ' +
    changes.length +
    ' 行变化。首处第 ' +
    l.source.line +
    ' 行，' +
    item(l) +
    ' → ' +
    item(r) +
    '。'
  )
}
/** Only emits Python literals for locally normalized, typed values. The student's input text
 * is parsed above, then rebuilt from known fields/operators. It never becomes executable code. */
export function pythonLesson(r: Run, task: Task) {
  const conditions = predicates(task.expression).map(
    (p) => 'r["' + p.field + '"] ' + p.op + ' ' + JSON.stringify(p.value),
  )
  const rows = r.proof.filter((p) => p.row).map((p) => JSON.stringify(p.row))
  return [
    '# 已按本机表头、去重和退款选择清洗。此文件含转换后的所有有效行，请勿公开。',
    '# line 是原表行号；cents 是整数分。可用 Python 3 离线复算下方筛选。',
    'rows = [',
    ...rows.map((line) => '    ' + line + ','),
    ']',
    'matched = [r for r in rows if ' + (conditions.join(' and ') || 'True') + ']',
    'print([r["line"] for r in matched])',
    'print(sum(r["cents"] for r in matched))',
    'groups = {}',
    'for r in matched:',
    '    key = (r["month"], r["category"])',
    '    groups[key] = groups.get(key, 0) + r["cents"]',
    'for key, cents in groups.items():',
    '    print(*key, cents)',
    '',
  ].join('\n')
}
