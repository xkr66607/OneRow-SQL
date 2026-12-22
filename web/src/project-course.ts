import {
  cleanDate,
  type Task,
  type Run,
  parseSheet,
  newTask,
  report,
  checkAssignment,
  money,
  readMoney,
  sampleSheet,
  secondSheet,
  contrast,
  oneChange,
  sameRows,
} from './project-course-table.ts'
export type Kind = 'ledger' | 'portrait'
export const kinds: Kind[] = ['ledger', 'portrait']
export const names = { ledger: 'Python 费用月报', portrait: '手机人像组照' }
export const goals = {
  ledger: '会计零基础，每天一小时学 Python 做月报',
  portrait: '每天四十分钟，用手机学人像摄影',
}
export const lessons = {
  ledger: [
    {
      title: '读表算一类费用',
      minutes: 30,
      brief: '认出文本金额，先估算一类费用，再写筛选条件核算。',
      read: '《从原表到整数分》',
      demo: '表格读入的往往是文本。Python 中 "12" + "30" 得到 "1230"。先转成 1200 分与 3000 分，再相加得到 42.00 元。不要把字符串拼接当求和。',
    },
    {
      title: '月末查漏与对账',
      minutes: 55,
      brief: '合并多个月份的记录，按月和类别汇总。只改一项条件，指出第一处差异。',
      read: '《一次只改一个条件》',
      demo: '同一张 50 元凭证完整复制两次，另有 8 元退款。照抄正数得 108 元，只去重变成 58 元，再把退款记负才是 42 元。若两笔同额交易确实不同，先补不同凭证号。',
    },
    {
      title: '换表交一份月报',
      minutes: 60,
      brief: '带上另一张列名不同、含异常的表。重新映射列，交整月分类表并说明口径。',
      read: '《复算一张月报》',
      demo: '先定义范围，再筛选。下面把四月整月交给 month 判断，原表和结果里的行号一一对应。漏掉的记录究竟是坏行、重复，还是你的代码漏选？',
    },
  ],
  portrait: [
    {
      title: '定下主体位置',
      minutes: 20,
      brief: '先预测主体在哪，再自行拍一张，点按照片标出双眼之间或主体中心。',
      read: '《用三分线取景》',
      demo: '试着让眼睛靠近上方横线，视线前面留空。居中也可以形成对称。想好为什么这样选，再拍第一张。',
    },
    {
      title: '保持机位，改变光线',
      minutes: 35,
      brief: '拍第二张，再标记同一位置。核对亮度差和构图位移，说明能否比较。',
      read: '《窗边侧光实验》',
      demo: '让模特转向窗边，保持距离与焦段，锁定曝光。测的是标记附近像素亮度，背景会干扰。换机位、美颜、遮挡都可能让差值失去解释力。',
    },
    {
      title: '编排两张成组',
      minutes: 40,
      brief: '复查两张照片的先后顺序和可比条件，给组照命名，写下取舍。',
      read: '《把观看顺序变成故事》',
      demo: '先放环境再放主体，说明为何这样安排。照片可以有意不同，但新背景下的变化不能归因给光线。请本人确认风格，不为人脸打分。',
    },
  ],
}
export type Plan = {
  goal: string
  minutes: number
  resource: string
  start: string
}
export type Trial = {
  stage: number
  prediction: string
  task: Task
  hinted: boolean
}
export type LedgerDraft = { stage: number; task: Task; prediction: string; note: string }
export type Sheet = {
  drafts?: LedgerDraft[]
  raw: string
  sample: boolean
  task: Task
  runs: Trial[]
  current: number
}
export type Frame = { jpeg: string; mini?: string; luma: number[]; x: number; y: number }
export type Handin = {
  name: string
  stage: number
  date: string
  evidence: string
  note: string
  help: string
  next: string
  resource: string
  goal: string
  source?: { raw: string; task: Task }
  previews?: string[]
}
export type Course = {
  kind: Kind
  plan: Plan
  history: string[]
  stage: number
  skipped: number[]
  hints: number[]
  work: Handin[]
  first?: Sheet
  other?: Sheet
  a?: Frame
  b?: Frame
  reverse?: boolean
  photoDraft?: { stage: number; note: string; name: string; comparable: boolean }
}
export type Library = Partial<Record<Kind, Course>>
export function goalKind(s: string): Kind | undefined {
  if (/拍照|摄影|人像|拍摄/.test(s)) return 'portrait'
  if (/python|编程|财务|月报|报销|账单|会计|费用|记账|csv/i.test(s)) return 'ledger'
}
export function today(date = new Date()) {
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
}
export function later(date: string, n: number) {
  const t = new Date(date + 'T00:00:00Z')
  t.setUTCDate(t.getUTCDate() + n)
  return t.toISOString().slice(0, 10)
}
export function createCourse(kind: Kind, input: string, date: string): Course {
  const goal = input.trim() || goals[kind]
  const count = goal.match(/(\d{1,3})\s*(分钟|分|小时)/)
  const minutes = count
    ? Number(count[1]) * (count[2] === '小时' ? 60 : 1)
    : /八分钟/.test(goal)
      ? 8
      : /一小时|一个小时/.test(goal)
        ? 60
        : /半小时|半个小时|三十分钟/.test(goal)
          ? 30
          : /四十分钟/.test(goal)
            ? 40
            : kind === 'ledger'
              ? 60
              : 40
  return {
    kind,
    plan: {
      goal,
      minutes: Math.max(1, Math.min(360, minutes)),
      resource: '',
      start: date,
    },
    stage: 0,
    history: [],
    work: [],
    skipped: [],
    hints: [],
  }
}
export function schedule(c: Course, p: Plan) {
  if (!p.goal.trim() || (goalKind(p.goal) && goalKind(p.goal) !== c.kind))
    throw Error('请填写这条路线的目标。切换主题可从课程首页另开一条，旧作品保留。')
  if (
    p.start !== cleanDate(p.start) ||
    !p.start ||
    p.start > '2100-12-31' ||
    p.start < '2000-01-01'
  )
    throw Error('请给出有效日期 YYYY-MM-DD。')
  if (!Number.isInteger(p.minutes) || p.minutes < 1 || p.minutes > 360)
    throw Error('每天 1 至 360 分钟，填整数。')
  let sum = 0
  return lessons[c.kind].map((l, i) => {
    if (c.work.some((w) => w.stage === i)) return '已交'
    if (c.skipped.includes(i)) return '跳过'
    sum += l.minutes
    return later(p.start, Math.ceil(sum / p.minutes) - 1)
  })
}
export function move(c: Course, index: number, skip = false): Course {
  const skipped = skip
    ? [...new Set([...c.skipped, c.stage])]
    : c.skipped.filter((s) => s !== index)
  const stage = index > 2 ? 0 : index
  return { ...c, stage, skipped }
}
export function usingHint(c: Course): Course {
  return c.hints.includes(c.stage) ? c : { ...c, hints: [...c.hints, c.stage] }
}
export function makeSheet(raw: string): Sheet {
  const grid = parseSheet(raw)
  const task = newTask(grid)
  return {
    raw,
    sample: [sampleSheet, secondSheet].some((table) => sameRows(grid, parseSheet(table))),
    task,
    runs: [],
    current: -1,
  }
}
export const workbook = (c: Course) => (c.stage === 2 ? c.other : c.first)
export const changeSheet = (c: Course, s: Sheet): Course =>
  c.stage === 2 ? { ...c, other: s } : { ...c, first: s }
export function sheetDraft(s: Sheet, stage: number) {
  return s.drafts?.find((item) => item.stage === stage)
}
export function saveSheetDraft(c: Course, draft?: Omit<LedgerDraft, 'stage'>) {
  const s = workbook(c)
  if (!s) throw Error('先导入脱敏表。')
  const drafts = (s.drafts || []).filter((item) => item.stage !== c.stage)
  if (draft) drafts.push({ ...draft, stage: c.stage })
  return changeSheet(c, { ...s, drafts })
}
export function runTrial(c: Course, task: Task, prediction: string) {
  const sheet = workbook(c)
  if (!sheet) throw Error('先导入脱敏表。')
  if (readMoney(prediction) === null)
    throw Error('先预测合计金额，单位元。可写负数，最多两位小数。')
  const result = report(parseSheet(sheet.raw), task)
  const trial = {
    stage: c.stage,
    prediction,
    task,
    hinted: c.hints.includes(c.stage),
  }
  const runs = [...sheet.runs, trial]
  return {
    course: saveSheetDraft(changeSheet(c, { ...sheet, task, runs, current: runs.length - 1 })),
    result,
  }
}
export function vsPrevious(s: Sheet, index: number, r: Run) {
  if (index <= 0) return ''
  return contrast(report(parseSheet(s.raw), s.runs[index - 1].task), r)
}
export function newWork(
  c: Course,
  name: string,
  evidence: string,
  note: string,
  help: string,
  next: string,
  date: string,
  copies: Pick<Handin, 'source' | 'previews'> = {},
): Course {
  if (!note.trim()) throw Error('写一句依据或取舍，留给复看时的自己。')
  const lesson = lessons[c.kind][c.stage]
  const item = {
    ...copies,
    stage: c.stage,
    date,
    name,
    evidence,
    note,
    help,
    next,
    goal: c.plan.goal,
    resource: c.plan.resource || lesson.read,
  }
  return {
    ...c,
    work: [item, ...c.work],
    skipped: c.skipped.filter((s) => s !== c.stage),
  }
}
export function ledgerWork(c: Course, note: string, date: string) {
  const s = workbook(c)
  const trial = s?.runs[s.current]
  if (!s || !trial || trial.stage !== c.stage) throw Error('请先在本节课中写条件、预测并运行。')
  const { task, prediction } = trial
  const draft = sheetDraft(s, c.stage)
  if (draft && (draft.prediction.trim() || JSON.stringify(draft.task) !== JSON.stringify(task)))
    throw Error('草稿条件或预测有变动，请重新运行。')
  const g = parseSheet(s.raw),
    r = report(g, task)
  const reason = checkAssignment(g, task, r, c.stage, c.first ? parseSheet(c.first.raw) : undefined)
  if (reason) throw Error(reason)
  const previous = s.runs[s.current - 1]
  const changed = previous?.stage === c.stage ? oneChange(previous.task, task) : ''
  if (c.stage === 1 && !changed)
    throw Error(
      '请在本节连续跑两次。保持列和核对月份，只改筛选、去重或退款中的一项，最后按整月口径核对。',
    )
  const expected = readMoney(prediction)
  const helped = c.hints.includes(c.stage) || trial.hinted
  const mismatch = expected !== r.total
  const steps = s.runs.filter((t) => t.stage === c.stage).length
  const help = [
    s.sample ? '内置练习表' : '自带材料',
    helped ? '看过提示' : '未看提示',
    steps === 1 ? '首次核算' : '重算 ' + steps + ' 次',
    mismatch ? '预测有偏差' : '预测相符',
  ].join(' · ')
  const next = mismatch
    ? '先回看首条异常与筛选行，再核对预测。'
    : helped
      ? '下次独立重写筛选条件。'
      : c.stage === 2
        ? '尝试另一个月份，复核异常凭证。'
        : '可以进入下一节。'
  const evidence = [
    task.expression || 'True',
    ...(c.stage ? ['核对月份 ' + task.target] : []),
    ...(changed ? ['只改了' + changed + ' · ' + contrast(report(g, previous.task), r)] : []),
    '计入原表第 ' +
      r.proof
        .filter((p) => p.selected)
        .map((p) => p.source.line)
        .join('、') +
      ' 行',
    '预测 ' +
      prediction +
      ' 元 · ' +
      r.chosen +
      '/' +
      r.proof.length +
      ' 条 · 合计 ' +
      money(r.total) +
      ' 元',
    ...r.parts.map(
      (p) => p.month + ' ' + p.category + ' × ' + p.count + ' = ' + money(p.cents) + ' 元',
    ),
    '列对应 ' +
      Object.values(task.columns)
        .map((v) => v || '—')
        .join(' / '),
    (task.merge ? '去重' : '保留重复') + ' · ' + (task.reimburse ? '退款记负' : '沿用原符号'),
    ...r.proof
      .filter((p) => !p.selected && p.why !== '条件不符')
      .map((p) => '第 ' + p.source.line + ' 行 · ' + p.why),
  ].join('\n')
  return newWork(
    saveSheetDraft(c),
    lessons.ledger[c.stage].title,
    evidence,
    note,
    help,
    next,
    date,
    {
      source: { raw: s.raw, task },
    },
  )
}

// A manually marked location on a 24 by 24 grid. No face or identity analysis.
export const gridSize = 24
export function light(f: Frame) {
  if (f.x < 0 || f.y < 0 || f.luma.length !== gridSize * gridSize)
    throw Error('请点按照片，标出你要比较的主体位置。')
  const center = (p: number) => Math.min(gridSize - 1, Math.floor((p * gridSize) / 100))
  const cells = f.luma.filter(
    (_, i) =>
      Math.abs((i % gridSize) - center(f.x)) <= 2 &&
      Math.abs(Math.floor(i / gridSize) - center(f.y)) <= 2,
  )
  const average = (values: number[]) =>
    Math.round(values.reduce((a, b) => a + b, 0) / values.length)
  const subject = average(cells),
    whole = average(f.luma)
  const nearest = (v: number) => Math.round(Math.min(Math.abs(v - 100 / 3), Math.abs(v - 200 / 3)))
  return {
    subject,
    whole,
    description:
      '左起 ' +
      f.x +
      '% · 顶起 ' +
      f.y +
      '% · 离最近横三分线 ' +
      nearest(f.y) +
      '% 画高 · 局部 ' +
      subject +
      ' / 全图 ' +
      whole,
  }
}
export function photoComparison(a: Frame, b: Frame, comparable: boolean) {
  if (a.jpeg === b.jpeg) throw Error('两版是同一张，请拍摄并导入第二张。')
  const la = light(a),
    lb = light(b)
  if (!comparable) return '不可比 · 光线、机位、曝光或遮挡条件未核实。分别记录，请勿归因。'
  const signed = (n: number) => (n > 0 ? '+' : '') + n
  return (
    'B 相对 A · 横向 ' +
    signed(b.x - a.x) +
    '% 画宽，纵向 ' +
    signed(b.y - a.y) +
    '% 画高，局部亮度 ' +
    signed(lb.subject - la.subject) +
    '。仅反映标记附近像素。'
  )
}
export function photoWork(
  c: Course,
  note: string,
  date: string,
  comparable: boolean,
  title: string,
  reverse: boolean,
) {
  if (!c.a) throw Error('请先拍摄并标记第一版。')
  const data = ['A · ' + light(c.a).description]
  if (c.stage !== 0) {
    if (!c.b) throw Error('请导入第二版并标记同一位置。')
    data.push('B · ' + light(c.b).description, photoComparison(c.a, c.b, comparable))
  }
  if (c.stage === 2 && !title.trim()) throw Error('给组照起一个名字。')
  const next =
    c.stage !== 0 && !comparable
      ? '先固定机位并重拍一张。'
      : c.stage === 0
        ? '保留第一版，将光源方向作为下次变量。'
        : c.stage === 1
          ? '构思两张的观看顺序。'
          : '尝试换一个环境独立再拍。'
  const name =
    c.stage === 2 ? title + ' · ' + (reverse ? 'B → A' : 'A → B') : lessons.portrait[c.stage].title
  const previews = (c.stage === 0 ? [c.a] : [c.a, c.b]).flatMap((f) => (f?.mini ? [f.mini] : []))
  if (c.stage === 2 && reverse) previews.reverse()
  return newWork(
    { ...c, reverse, photoDraft: undefined },
    name,
    data.join('\n'),
    note,
    c.hints.includes(c.stage) ? '看过提示 · 本人选点' : '独立选点 · 本人自评',
    next,
    date,
    { previews },
  )
}
export function written(w: Handin) {
  return [
    w.name,
    w.date + ' · ' + w.help,
    w.goal,
    w.resource,
    w.evidence,
    '我的依据\n' + w.note,
    w.next,
  ].join('\n\n')
}
