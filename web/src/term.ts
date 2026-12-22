import { z } from 'zod'
import { effectiveList } from './effective.ts'

export const detailKinds = ['交付', '展示', '阅读', '上课', '考试', '其他'] as const
const date = z.iso.date().refine((s) => s >= '2000-01-01' && s <= '2100-12-31')
const clock = z.union([z.literal(''), z.string().regex(/^([01]\d|2[0-3]):[0-5]\d$/)])
const short = z.string().max(140)
const id = z.string().regex(/^[\w-]{1,80}$/)
const epoch = z.int().min(0).max(8640000000000000)
const witness = z.object({
  type: z.enum(['文字', '截图', '录音', '课程', '其他']),
  body: z.string().max(700),
  from: short,
  version: short,
  at: epoch,
})
const revision = z.object({ date, time: clock, title: short, place: short, at: epoch })
const check = z.object({ name: short, done: z.boolean() })
const event = z.object({
  id,
  title: short.min(1),
  kind: z.enum(detailKinds),
  course: short.min(1),
  date,
  time: clock,
  place: short,
  person: short,
  prereq: short,
  series: short,
  basis: z.array(witness).min(1).max(40),
  history: z.array(revision).max(120),
  minutes: z.int().min(1).max(1440),
  parts: z.array(check).max(60),
  done: epoch,
  closed: z.boolean(),
  alert: z.boolean(),
  quiet: epoch,
  updated: epoch,
})
const timer = z.object({
  id,
  target: short,
  started: epoch,
  spent: z.int().min(0).max(10800000),
  length: z.int().min(60000).max(10800000),
  note: z.string().max(700),
})
const log = z.object({
  id,
  target: short,
  at: epoch,
  spent: z.int().min(0).max(10800000),
  result: z.string().max(700),
  onTrack: z.boolean(),
})
export const termSchema = z
  .object({
    tasks: z.array(event).max(2400),
    effective: effectiveList.optional(),
    blocked: z.array(id).max(20000),
    heads: z.boolean(),
    focus: timer.nullable(),
    memory: z.boolean(),
    sessions: z.array(log).max(1000),
    nag: z.boolean(),
    alarms: z.boolean(),
    hush: z.string().max(10),
    draft: z.string().max(5000),
    course: short,
  })
  .superRefine((d, c) => {
    const set = new Set(d.tasks.map((x) => x.id))
    if (set.size !== d.tasks.length || d.blocked.some((key) => set.has(key)))
      c.addIssue({ code: 'custom', message: '日程标识冲突' })
    for (const x of d.tasks)
      if (x.prereq && (!set.has(x.prereq) || x.prereq === x.id))
        c.addIssue({ code: 'custom', message: '前置任务不存在' })
  })
export type Term = z.infer<typeof termSchema>
export type Todo = z.infer<typeof event>
export type Witness = z.infer<typeof witness>
export type Timer = z.infer<typeof timer>
export type Candidate = Pick<
  Todo,
  'kind' | 'date' | 'time' | 'title' | 'place' | 'person' | 'minutes'
> & {
  raw: string
  reason: string
  repeat: number
}
export const emptyTerm = (): Term => ({
  tasks: [],
  blocked: [],
  heads: true,
  focus: null,
  memory: false,
  sessions: [],
  nag: true,
  alarms: true,
  hush: '',
  draft: '',
  course: '',
})
export function joinTerm(a: Term, b: Term) {
  const skip = new Set([...a.blocked, ...a.tasks.map((t) => t.id)])
  const tasks = [...a.tasks, ...b.tasks.filter((x) => !skip.has(x.id))]
  const alive = new Set(tasks.map((x) => x.id))
  return {
    ...a,
    tasks: tasks.map((t) => (t.prereq && !alive.has(t.prereq) ? { ...t, prereq: '' } : t)),
    blocked: [...new Set([...a.blocked, ...b.blocked.filter((x) => !alive.has(x))])],
    // Leave an active device's clock, opt-outs and private scratchpad alone.
    sessions: a.memory
      ? [...a.sessions, ...b.sessions.filter((v) => !a.sessions.some((u) => u.id === v.id))]
          .sort((x, y) => y.at - x.at)
          .slice(0, 1000)
      : a.sessions,
  }
}
const pad = (n: number) => String(n).padStart(2, '0')
const local = (d: Date) => d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate())
export const validDay = (key: string) => date.safeParse(key).success
export function offset(key: string, days: number) {
  const base = new Date(key + 'T12:00:00')
  base.setDate(base.getDate() + days)
  return local(base)
}
export function weekday(s: string) {
  return validDay(s) ? '周' + '日一二三四五六'[new Date(s + 'T12:00:00').getDay()] : ''
}
export const baseDate = (d = Date.now()) => local(new Date(d))
export const titleKey = (s: string) =>
  s
    .normalize('NFKC')
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]/gu, '')
const absolute = /(?:(20\d{2}|2100)[年./-])?(\d{1,2})[月./-](\d{1,2})(?:日|号)?/
const relative = /(今天|今日|明天|明日|后天|大后天|今晚|明晚|后晚)/
const week = /(每|这|本|下下|下)?(?:周|星期|礼拜)([一二三四五六日天1-7])/
const atTime =
  /(凌晨|早晨|上午|早上|中午|下午|傍晚|晚上|晚|夜间)?\s*(\d{1,2})(?::(\d{1,2})|[时点](半|[0-9]{1,2}分?)?)/
const location = /(?:地点[:：]?|在|@)\s*([^\s，。、,;；]{1,35})/
const who = /(?:负责人|分工|由)[:：]?\s*([^\s，。、,;；]{1,22})/
export function classify(s: string): Todo['kind'] {
  if (/展示|答辩|汇报|演示|路演|报告会|讲评/.test(s)) return '展示'
  if (/提交|上交|交付|截止|交稿|交|发送|上传|作业|交到/.test(s)) return '交付'
  if (/复习|阅读|预习|读|看书/.test(s)) return '阅读'
  if (/考试|测验|开考|小测/.test(s)) return '考试'
  if (/课程|上课|调课|研讨|讲座|实验课|补课/.test(s)) return '上课'
  return '其他'
}
function item(raw: string, today: string, after: string): Candidate {
  const x = raw.normalize('NFKC').trim()
  const abs = absolute.exec(x),
    day = relative.exec(x),
    dow = week.exec(x),
    hour = atTime.exec(x)
  let date = '',
    time = ''
  const reasons: string[] = []
  if (abs) {
    const possible = (abs[1] || today.slice(0, 4)) + '-' + pad(+abs[2]) + '-' + pad(+abs[3])
    if (validDay(possible)) date = possible
    if (!abs[1]) reasons.push('按当年推算')
  } else if (day) {
    date = offset(
      today,
      day[0].startsWith('大') ? 3 : day[0].startsWith('后') ? 2 : day[0].startsWith('明') ? 1 : 0,
    )
  } else if (dow) {
    const num = Number(dow[2]) || ' 一二三四五六日天'.indexOf(dow[2])
    const diff = Math.min(num, 7) - (new Date(today + 'T12:00:00').getDay() || 7)
    date = offset(
      today,
      diff +
        (dow[1] === '下下'
          ? 14
          : dow[1] === '下'
            ? 7
            : dow[1] === '本' || dow[1] === '这'
              ? 0
              : diff < 0
                ? 7
                : 0),
    )
    if (!dow[1] && after && date < after && offset(date, 7) >= after) {
      date = offset(date, 7)
      reasons.push('按上一步之后推算')
    }
    reasons.push('请核对周次')
  }
  if (hour) {
    let h = +hour[2]
    const part = hour[1] || (/今晚|明晚|后晚/.test(x) ? '晚' : '')
    if ((/下午|傍晚|晚上|晚|夜间/.test(part) && h < 12) || (part === '中午' && h > 0 && h <= 6))
      h += 12
    if (part === '凌晨' && h === 12) h = 0
    const m = hour[4] === '半' ? 30 : Number(hour[3] || hour[4]?.replace('分', '') || 0)
    if (h < 24 && m < 60) time = pad(h) + ':' + pad(m)
    if (!part && h >= 1 && h < 12 && !hour[3] && !hour[2].startsWith('0'))
      reasons.push('请核对上下午')
  }
  if (!date) reasons.push('补充或修正日期')
  else if (date < today) reasons.push('已早于今天')
  if (!time) reasons.push('暂按全天')
  if (/UTC|GMT|[美英日]国时间|时区|北京时间/i.test(x)) reasons.push('按设备时区保存，需自行换算')
  const place = location.exec(x)?.[1] || ''
  const person = who.exec(x)?.[1] || ''
  let title = x
    .replace(absolute, '')
    .replace(relative, '')
    .replace(week, '')
    .replace(atTime, '')
    .replace(location, '')
    .replace(who, '')
    .replace(
      /每周|改至|延期至|提前至|提前到|更改为|延到|改到|推迟到|调整为|改为|之前|前交(?=.)/g,
      (m) => (m === '前交' ? '交' : ''),
    )
    .replace(/[\s,:]+$/g, '')
    .replace(/^[\s,:]+/g, '')
    .trim()
  if (!title) title = classify(x) === '其他' ? '' : classify(x)
  return {
    raw,
    title: title.slice(0, 140),
    date,
    time,
    place,
    person,
    kind: classify(x),
    reason: reasons.join(' · '),
    minutes: 30,
    repeat: x.includes('每周') || dow?.[1] === '每' ? 4 : 1,
  }
}
export function proposals(body: string, today = baseDate()): Candidate[] {
  if (!validDay(today) || body.length > 5000) throw Error('通知太长或设备日期有误')
  const parts = body
    .split(/[\n。；;、，,]+/u)
    .map((s) => s.trim())
    .filter(Boolean)
  const rows: Candidate[] = []
  for (const part of parts) {
    if (part.length > 700) throw Error('请把每一项分行，每行不超过 700 字')
    const prev = rows.at(-1)
    const next = item(part, today, prev?.date || '')
    if (
      prev &&
      !next.date &&
      next.kind === '其他' &&
      prev.raw.length + part.length < 700 &&
      (/^(地点|在|负责人|分工|由|@)/.test(part) || !!next.time)
    ) {
      rows[rows.length - 1] = item(prev.raw + '，' + part, today, prev.date)
    } else rows.push(next)
  }
  if (rows.length > 24) throw Error('一次最多拆 24 项，可以分批处理')
  return rows
}
export function matching(term: Term, course: string, c: Candidate) {
  const same = term.tasks.filter(
    (t) => titleKey(t.course) === titleKey(course) && t.kind === c.kind && !t.closed,
  )
  const exact = same.filter((v) => titleKey(v.title) === titleKey(c.title))
  // Never silently pick between two reports or two dates.
  const dated = exact.filter((v) => v.date === c.date)
  const one =
    dated.length === 1
      ? dated[0]
      : !dated.length && exact.length === 1 && c.repeat === 1
        ? exact[0]
        : null
  return { same, one }
}
export const dueMs = (e: Pick<Todo, 'date' | 'time'>) =>
  Date.parse(e.date + 'T' + (e.time || '23:59') + ':00')
export function ordered(term: Term) {
  return term.tasks
    .filter((x) => !x.done && !x.closed)
    .sort((a, b) => dueMs(a) - dueMs(b) || a.updated - b.updated)
}
export function conflicts(tasks: Todo[], e: Pick<Todo, 'time' | 'date' | 'minutes' | 'id'>) {
  if (!e.time || !validDay(e.date)) return []
  const start = dueMs(e)
  return tasks.filter(
    (x) =>
      x.time &&
      x.id !== e.id &&
      !x.closed &&
      !x.done &&
      dueMs(x) < start + e.minutes * 60000 &&
      start < dueMs(x) + x.minutes * 60000,
  )
}
// "展示照旧" states a constraint, not a second item to create or reschedule.
export function unchangedNotice(raw: string) {
  return (
    /(?:不变|照旧|维持原安排|按原计划|保持原定)(?:[！!。.]|$)/u.test(raw.trim()) &&
    !/(?:提前|延期|调至|改至|改到|改为|推迟)/u.test(raw)
  )
}
export type Proposal = Candidate & { update: string; checked: boolean; link: boolean }
export function edits(term: Term, course: string, body: string, today?: string): Proposal[] {
  return proposals(body, today)
    .filter((c) => !unchangedNotice(c.raw))
    .map((c, i) => {
      const prior = c.repeat === 1 ? matching(term, course, c).one : null
      const keepTime =
        !!prior?.time &&
        !c.time &&
        /(?:提前至|提前到|改到|改至|延期至|推迟到)/u.test(c.raw) &&
        !/全天|取消时刻/u.test(c.raw)
      return {
        ...c,
        ...(prior
          ? {
              minutes: prior.minutes,
              place: c.place || prior.place,
              person: c.person || prior.person,
            }
          : {}),
        ...(keepTime
          ? { time: prior!.time, reason: c.reason.replace('暂按全天', '沿用原时刻，请核对') }
          : {}),
        update: prior?.id || '',
        checked: false,
        link: i > 0 && c.kind === '展示',
      }
    })
}
export function revise(
  x: Todo,
  y: Pick<Todo, 'title' | 'time' | 'date' | 'place' | 'minutes' | 'person'>,
  at = Date.now(),
): Todo {
  const changed =
    x.title !== y.title ||
    x.date !== y.date ||
    x.time !== y.time ||
    x.place !== y.place ||
    x.minutes !== y.minutes ||
    x.person !== y.person
  if (!changed) return x
  if (!validDay(y.date) || !clock.safeParse(y.time).success || !y.title.trim())
    throw Error('请核对时间和任务名')
  return {
    ...x,
    title: y.title,
    time: y.time,
    date: y.date,
    place: y.place,
    minutes: y.minutes,
    person: y.person,
    quiet: 0,
    updated: at,
    history: [
      { title: x.title, date: x.date, time: x.time, place: x.place, at },
      ...x.history,
    ].slice(0, 120),
  }
}
export const putTask = (t: Term, x: Todo): Term => ({
  ...t,
  tasks: [x, ...t.tasks.filter((y) => y.id !== x.id)],
})
export function removeTask(t: Term, id: string): Term {
  return {
    ...t,
    tasks: t.tasks
      .filter((x) => x.id !== id)
      .map((x) => (x.prereq === id ? { ...x, prereq: '' } : x)),
    blocked: [...new Set([...t.blocked, id])],
  }
}
export function accept(
  term: Term,
  course: string,
  rows: Proposal[],
  basis: Omit<Witness, 'body' | 'at'>,
  at = Date.now(),
  uuid: () => string = () => crypto.randomUUID(),
) {
  const chosen = rows.filter((r) => r.checked)
  if (!titleKey(course) || !chosen.length) throw Error('填写课程并逐项勾选要保存的日期')
  let out = term,
    prior = '',
    series = '',
    changed = 0,
    added = 0,
    merged = 0
  const touched = new Set<string>()
  for (const row of chosen) {
    const r = { ...row, title: row.title.trim() }
    if (
      !r.title ||
      !titleKey(r.title) ||
      !validDay(r.date) ||
      !clock.safeParse(r.time).success ||
      !Number.isInteger(r.minutes) ||
      r.minutes < 1 ||
      r.minutes > 1440 ||
      !Number.isInteger(r.repeat) ||
      r.repeat < 1 ||
      r.repeat > 20
    )
      throw Error('请检查每一项的标题、日期、时刻、时长和周数')
    if (r.repeat > 1 && r.update) throw Error('批量新增周计划时不要同时选择改期')
    series = r.repeat > 1 ? uuid() : ''
    for (let j = 0; j < r.repeat; j++) {
      const date = offset(r.date, 7 * j)
      if (!validDay(date)) throw Error('不支持该日期')
      const exact = out.tasks.find(
        (x) =>
          !x.closed &&
          titleKey(x.course) === titleKey(course) &&
          x.kind === r.kind &&
          titleKey(x.title) === titleKey(r.title) &&
          x.date === date &&
          x.time === r.time,
      )
      const old = r.update ? out.tasks.find((x) => x.id === r.update) : exact
      if (
        r.update &&
        (!old || titleKey(old.course) !== titleKey(course) || old.closed || old.kind !== r.kind)
      )
        throw Error('候选已变化，请重新拆分')
      if (old && exact && old.id !== exact.id) throw Error('改期后会与同名记录重复，请只选一条')
      const id = old?.id || uuid()
      if (touched.has(id) && r.update) throw Error('同一条任务请只改一次')
      const evidence = { ...basis, body: basis.from ? '' : r.raw, at }
      let task: Todo
      if (!old) {
        const prereq = r.link && prior && prior !== id ? prior : ''
        task = {
          id,
          course: course.trim(),
          kind: r.kind,
          title: r.title,
          date,
          time: r.time,
          place: r.place,
          person: r.person,
          minutes: r.minutes,
          series,
          prereq,
          basis: [evidence],
          alert: true,
          quiet: 0,
          done: 0,
          closed: false,
          history: [],
          parts: [],
          updated: at,
        }
        added++
      } else {
        task = r.update
          ? revise(
              old,
              { ...r, date, place: r.place || old.place, person: r.person || old.person },
              at,
            )
          : old
        if (task !== old) changed++
        else merged++
        if (
          !old.basis.some(
            (b) =>
              b.type === evidence.type &&
              b.body === evidence.body &&
              b.from === basis.from &&
              b.version === basis.version,
          )
        ) {
          if (old.basis.length >= 40) throw Error('单项已留有 40 条依据，请先整理')
          task = { ...task, basis: [evidence, ...task.basis], updated: at }
        }
      }
      if (task !== old) out = putTask(out, task)
      touched.add(id)
      if (!j) prior = id
    }
  }
  return { term: { ...out, course, draft: '' }, added, merged, changed }
}

export function postponeSeries(t: Term, x: Todo, y: Todo, whole: boolean, at = Date.now()) {
  const revised = revise(x, y, at)
  if (!whole || !x.series) return putTask(t, revised)
  const distance = Math.round((Date.parse(y.date) - Date.parse(x.date)) / 86400000)
  const tasks = t.tasks.map((v) => {
    if (v.id === x.id) return revised
    if (v.series !== x.series || v.date < x.date || v.done || v.closed) return v
    const next = offset(v.date, distance)
    return revise(v, { ...v, date: next, time: y.time, place: y.place, minutes: y.minutes }, at)
  })
  return { ...t, tasks }
}
export function alarms(term: Term, now = Date.now()) {
  if (!term.alarms || term.hush === baseDate(now)) return []
  return ordered(term).filter((t) => t.alert && now >= t.quiet && dueMs(t) <= now + 86400000)
}
export function elapsed(timer: Timer, now = Date.now()) {
  return Math.min(
    timer.length,
    timer.spent + (timer.started ? Math.max(0, now - timer.started) : 0),
  )
}
export function pause(timer: Timer, now = Date.now()): Timer {
  return { ...timer, spent: elapsed(timer, now), started: 0 }
}
export function finishClock(t: Term, onTrack: boolean, now = Date.now()): Term {
  const f = t.focus
  if (!f) return t
  const row = {
    id: f.id,
    target: f.target,
    at: now,
    spent: elapsed(f, now),
    result: f.note,
    onTrack,
  }
  return {
    ...t,
    focus: null,
    sessions: t.memory && row.spent ? [row, ...t.sessions].slice(0, 1000) : t.sessions,
  }
}
function fold(line: string) {
  // iCalendar uses UTF‑8 octets and CRLF followed by a single space for folding.
  const e = new TextEncoder()
  let result = '',
    n = 0
  for (const c of line) {
    const bytes = e.encode(c).length
    if (n + bytes > 75) {
      result += '\r\n '
      n = 1
    }
    result += c
    n += bytes
  }
  return result
}
function escape(s: string) {
  return s
    .replaceAll('\\', '\\\\')
    .replace(/\r\n|\r|\n/g, '\\n')
    .replace(/[;,]/g, (c) => '\\' + c)
}
const utc = (stamp: number) => new Date(stamp).toISOString().slice(0, 19).replace(/[-:]/g, '') + 'Z'
export function calendar(term: Term, only = '') {
  const lines = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//Shiwen//Study calendar//ZH',
    'CALSCALE:GREGORIAN',
  ]
  const selected = ordered(term).filter((v) => !only || v.id === only)
  for (const x of selected) {
    const at = dueMs(x)
    lines.push(
      'BEGIN:VEVENT',
      'UID:' + x.id + '@shiwen.local',
      'DTSTAMP:' + utc(x.updated),
      'SEQUENCE:' + x.history.length,
      'SUMMARY:' + escape(x.course + ' · ' + x.title),
      'LOCATION:' + escape(x.place),
    )
    if (x.time) lines.push('DTSTART:' + utc(at), 'DTEND:' + utc(at + x.minutes * 60000))
    else
      lines.push(
        'DTSTART;VALUE=DATE:' + x.date.replaceAll('-', ''),
        'DTEND;VALUE=DATE:' + offset(x.date, 1).replaceAll('-', ''),
      )
    lines.push('END:VEVENT')
  }
  lines.push('END:VCALENDAR')
  return lines.map(fold).join('\r\n') + '\r\n'
}
