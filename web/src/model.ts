import { projectsSchema, emptyProjects } from './studio.ts'
import { filmSchema, emptyFilms, filmPin } from './film.ts'
import { volumes, blankVolumes } from './edition.ts'
import { degrees, noDegree } from './degree.ts'
import { growth, blankGrowth } from './trail.ts'
import { termSchema, emptyTerm } from './term.ts'
import { guideSchema } from './guide.ts'
import { z } from 'zod'
import { deskSchema } from './learning-desk.ts'
import { handSchema, emptyHand } from './hand.ts'
import { benches, noBenches } from './traces.ts'
import { studySchema, emptyStudy } from './study.ts'
import { nearby, scopeQuestion } from './catalog.ts'

const line = z.string().max(2000)
const long = z.string().max(50000)
const key = z.string().regex(/^[a-f0-9-]{36}$/)
const date = z.union([z.literal(''), z.iso.date()])
const millis = z.number().int().min(0).max(8640000000000000)
const rect = z.object({
  x: z.number().min(0).max(1),
  y: z.number().min(0).max(1),
  w: z.number().positive().max(1),
  h: z.number().positive().max(1),
})
export type Rect = z.infer<typeof rect>
export const kinds = {
  note: '疑问',
  cloze: '挖空卡',
  cover: '遮挡卡',
  excerpt: '摘录',
  audio: '录音标记',
} as const
const kind = z.enum(['note', 'cloze', 'cover', 'excerpt', 'audio'])
const aid = z.enum(['none', 'hint', 'read'])
const mark = z.enum(['open', 'pass', 'retry'])
const transfer = z.object({
  prompt: line,
  focus: line,
  key: line,
  source: z.enum(['me', 'model', 'rule', 'course']),
  lesson: z.string().max(64).optional(),
})
export type Transfer = z.infer<typeof transfer>
import { captureInitial, inheritHelp, readyToSend } from './answer-evidence.ts'
const draft = z.object({
  initialAnswer: z.object({ response: line, why: line, dictated: z.boolean(), pictured: z.boolean() }).optional(),
  dictated: z.boolean().optional(),
  artwork: z.uuid().optional(),
  detached: z.boolean().optional(),
  response: line,
  why: line,
  help: aid,
  variation: z.boolean(),
  prompt: line,
  opened: millis,
})
const attempt = draft.extend({
  mistake: z.string().max(24).optional(),
  takeaway: z.string().max(260).optional(),
  id: key,
  at: millis,
  version: z.number().int().positive(),
  reference: line,
  verdict: mark,
  self: mark,
  remarks: line,
  dispute: line,
  changed: z.boolean(),
})
const plans = z.object({ manual: date, star: date, wrong: date, aid: date, practice: date })
import { lectureMark, pauses } from './classroom.ts'
const media = z.object({
  gaps: pauses.optional(),
  id: key,
  kind: z.enum(['image', 'pdf', 'audio']),
  name: line,
  page: z.number().int().min(1).max(1000000),
  pages: z.number().int().min(1).max(1000000),
  rects: z.array(rect).max(12),
  angle: z.number().int().min(0).max(3),
  at: millis,
  end: millis,
})
import { resourceIndex } from './source-index.ts'
import { ink } from './ink.ts'
export const permit = z.object({
  id: z.string().uuid(),
  version: z.int().min(1),
  revision: z.int().min(1),
  at: z.int().min(0),
  field: z.enum(['原文', '笔记']),
  segments: z.array(z.int().min(0).max(50000)).min(1).max(16),
})
export type Permission = z.infer<typeof permit>

export const calculation = z
  .object({
    kind: z.enum(['motion', 'area', 'share', 'loop']),
    a: z.number().int().min(1).max(100),
    b: z.number().int().min(1).max(200),
  })
  .strict()
  .refine((x) => x.kind !== 'loop' || x.a <= 4)
// A protected exercise stores only offsets and outcomes. Never add a free-text field here.
const privateCue = z
  .strictObject({
    segment: z.int().min(0).max(50000),
    begin: z.int().min(0).max(639),
    end: z.int().min(1).max(640),
    due: date,
    hint: z.boolean(),
    log: z.array(z.strictObject({ at: millis, help: z.boolean(), right: z.boolean() })).max(40),
  })
  .refine((x) => x.end > x.begin && x.end - x.begin <= 120)
export type PrivateCue = z.infer<typeof privateCue>
export const recordSchema = z.object({
  permit: permit.optional(),
  privateRecall: z
    .strictObject({
      version: z.int().positive(),
      revision: z.int().positive(),
      cues: z.array(privateCue).min(1).max(64),
    })
    .optional(),
  ink: ink.optional(),
  inkReturn: z
    .strictObject({
      owner: key,
      version: z.int().positive(),
      revision: z.int().positive(),
      step: z.uuid(),
      edit: z.int().positive(),
    })
    .optional(),
  lecture: lectureMark.optional(),
  id: key,
  restoredFrom: key.optional(),
  upstream: z.array(key).max(64).optional(),
  sourceRevision: z.number().int().positive().optional(),
  film: filmPin.optional(),
  guidance: z.array(guideSchema).max(40).optional(),
  phone: z
    .object({
      id: key,
      fingerprint: z.string().regex(/^[a-f0-9]{64}$/),
      history: z.string().max(120000),
    })
    .optional(),
  created: millis,
  updated: millis,
  course: z.string().max(48),
  courseLinks: z.array(z.string().trim().min(1).max(48)).max(12).optional(),
  prompt: line,
  text: long,
  kind,
  term: line,
  hint: line,
  local: z.boolean(),
  favorite: z.boolean(),
  archived: z.boolean(),
  verify: z.boolean(),
  sourceName: line,
  media: media.nullable(),
  note: long,
  version: z.number().int().positive(),
  due: plans,
  wrongFor: key.optional(),
  transfer: transfer.nullable(),
  draft: draft.nullable(),
  attempts: z.array(attempt).max(3000),
  revisions: z
    .array(
      z.object({
        before: line,
        after: line,
        reason: line,
        at: millis,
        impact: line,
        original: long,
        cancelledWrong: z.boolean().optional(),
        affected: z
          .array(z.object({ id: key, from: mark, to: mark }))
          .max(3000)
          .optional(),
        previous: plans.optional(),
        favorite: z.boolean().optional(),
      }),
    )
    .max(500),
  chat: z
    .array(
      z.object({
        question: line,
        answer: line,
        provider: line,
        source: line,
        at: millis,
        version: z.number().int().positive().optional(),
        pending: z.boolean().optional(),
        comment: z.string().max(500).optional(),
        probe: z
          .object({
            prompt: z.string().min(1).max(1000),
            reference: z.string().min(1).max(1000),
            revision: z.int().positive(),
            guide: key.optional(),
            opened: millis.optional(),
            due: date.optional(),
            response: line.optional(),
            submitted: millis.optional(),
            usedHelp: z.boolean().optional(),
            calculation: calculation.optional(),
            values: z.tuple([z.string().max(20), z.string().max(20)]).optional(),
          })
          .optional(),
      }),
    )
    .max(500),
})
export type Entry = z.infer<typeof recordSchema>
export type Attachment = z.infer<typeof media>
export type Draft = z.infer<typeof draft>
export type Attempt = z.infer<typeof attempt>
export type Mark = z.infer<typeof mark>
export type Plans = z.infer<typeof plans>
export type Aid = z.infer<typeof aid>
export type Kind = z.infer<typeof kind>
export type Mode = 'diagnose' | 'explain' | 'hint' | 'transfer' | 'card'
import { workbookSchema, emptyWorkbook } from './workbook.ts'
export const stateSchema = z
  .object({
    format: z.literal(1),
    desk: deskSchema.optional(),
    workbook: workbookSchema.default(emptyWorkbook),
    projects: projectsSchema.default(emptyProjects),
    films: filmSchema.default(emptyFilms),
    term: termSchema.default(emptyTerm),
    growth: growth.default(blankGrowth),
    degrees: degrees.default(noDegree),
    volumes: volumes.default(blankVolumes),
    hand: handSchema.default(emptyHand),
    benches: benches.default(noBenches),
    study: studySchema.default(emptyStudy),
    blocked: z.array(key).max(50000).default([]),
    receipts: z
      .array(
        z.object({
          id: key,
          entry: key,
          at: millis,
          version: z.number().int().positive(),
          dest: z.string().max(260),
          refs: z.array(z.string().regex(/^S\d+$/)).max(24),
          mode: z.enum(['hint', 'explain', 'card', 'transfer', 'diagnose']),
          state: z.enum(['started', 'ok', 'lost', 'cancelled']),
        }),
      )
      .max(200)
      .default([]),
    rev: z.number().int().nonnegative(),
    nickname: z.string().max(30),
    sourceIndex: resourceIndex.optional(),
    toolPins: z.array(z.string().max(40)).max(3).optional(),
    pinned: z.union([key, z.literal('')]),
    courses: z.array(z.string().max(48)).max(300),
    entries: z.array(recordSchema).max(10000),
    quick: line,
    quickCourse: z.string().max(48),
    resume: z.union([key, z.literal('')]),
  })
  .superRefine((d, c) => {
    if (new Set(d.entries.map((e) => e.id)).size !== d.entries.length)
      c.addIssue({ code: 'custom', message: '资料编号重复' })
  })
export type Library = z.infer<typeof stateSchema>
export const newId = () => crypto.randomUUID()
export const fresh = (): Library => ({
  format: 1,
  workbook: emptyWorkbook(),
  projects: emptyProjects(),
  films: emptyFilms(),
  term: emptyTerm(),
  growth: blankGrowth(),
  degrees: noDegree(),
  volumes: blankVolumes(),
  benches: noBenches(),
  hand: emptyHand(),
  study: emptyStudy(),
  blocked: [],
  receipts: [],
  rev: 0,
  nickname: '',
  pinned: '',
  resume: '',
  quick: '',
  quickCourse: '',
  courses: [],
  entries: [],
})
export const clearPlans = (): Plans => ({ manual: '', star: '', wrong: '', aid: '', practice: '' })
export const planLabels = {
  manual: '手动安排',
  star: '收藏复习',
  wrong: '原词不符',
  aid: '上次借助了帮助',
  practice: '自己想再练',
}
export function initial(prompt: string, extra: Partial<Entry> = {}): Entry {
  const now = Date.now()
  return {
    id: newId(),
    created: now,
    updated: now,
    kind: 'note',
    prompt,
    text: '',
    course: '我的学习',
    term: '',
    hint: '',
    local: false,
    archived: false,
    favorite: false,
    due: clearPlans(),
    draft: null,
    transfer: null,
    media: null,
    sourceName: '',
    verify: false,
    note: '',
    version: 1,
    attempts: [],
    revisions: [],
    chat: [],
    ...extra,
  }
}
const two = (n: number) => String(n).padStart(2, '0')
export function day(timestamp: Date | number = Date.now()) {
  const d = new Date(timestamp)
  return [d.getFullYear(), two(d.getMonth() + 1), two(d.getDate())].join('-')
}
export function addDays(key: string, n: number) {
  const d = new Date(key + 'T12:00:00')
  d.setDate(d.getDate() + n)
  return day(d)
}
export const tomorrow = () => addDays(day(), 1)
export function nice(key: string, now = day()) {
  if (!key) return '未安排'
  if (key === now) return '今天'
  if (key === addDays(now, 1)) return '明天'
  if (key === addDays(now, -1)) return '昨天'
  const [y, m, d] = key.split('-')
  return (y !== now.slice(0, 4) ? y + '年' : '') + Number(m) + '月' + Number(d) + '日'
}
export function stamp(at: number) {
  const d = new Date(at)
  return nice(day(at)) + ' ' + two(d.getHours()) + ':' + two(d.getMinutes())
}
export function clock(ms: number) {
  const secs = Math.max(0, Math.floor(ms / 1000))
  return two(Math.floor(secs / 60)) + ':' + two(secs % 60)
}
export function location(e: Entry) {
  const p = e.media
  return p
    ? p.kind === 'audio'
      ? '标记 ' + clock(p.at)
      : (p.kind === 'pdf' ? '第 ' + p.page + ' 页' : '图片') +
        (p.rects.length ? ' · ' + p.rects.length + ' 处圈选' : '')
    : e.sourceName || kinds[e.kind]
}
export function tasks(e: Entry) {
  return Object.entries(e.due)
    .filter(([, val]) => val)
    .sort((a, b) => a[1].localeCompare(b[1])) as [keyof Plans, string][]
}
export function due(e: Entry) {
  return e.archived || e.verify || e.attempts.at(-1)?.dispute ? '' : tasks(e)[0]?.[1] || ''
}
export function dueOn(items: Entry[], today = day(), includeEarlier = true) {
  return items
    .filter((e) => {
      const d = due(e)
      return d && (includeEarlier ? d <= today : d === today)
    })
    .sort((a, b) => due(a).localeCompare(due(b)))
}
export function resume(d: Library) {
  const items = d.entries.filter((e) => !e.archived)
  return (
    items.find((e) => e.id === d.pinned) ??
    items.find((e) => e.draft) ??
    items.find((e) => e.id === d.resume) ??
    items[0]
  )
}
export function allCourses(d: Library) {
  return Array.from(
    new Set([...d.courses, ...d.entries.filter((e) => !e.local).flatMap(courseNames)]),
  )
}
export const aidLabel = { none: '未用提示', hint: '用过提示', read: '看过原文或讲解' }
export const selfLabel = { pass: '已理解', retry: '还想再练', open: '待自评' }
export const resultLabel = { pass: '原词一致', retry: '与原词不同', open: '请对照材料自评' }
export function safeTitle(e: Entry) {
  return e.local ? '仅本机的保密记录' : e.prompt
}
export function blank(text: string, term: string) {
  return term ? text.split(term).join('［　　　］') : text
}
export const hasSecond = (e: Entry) => !!e.transfer && e.attempts.some((a) => !a.variation)
export function begin(e: Entry, variation = hasSecond(e)): Draft {
  const other = variation ? e.transfer : null
  return {
    opened: Date.now(),
    response: '',
    why: '',
    help: 'none',
    variation: !!other,
    prompt: other?.prompt || e.prompt,
  }
}
export function withHelp(d: Draft, level: Aid): Draft {
  return {
    ...d,
    ...(d.help === 'none' && level !== 'none' && (d.response.trim() || d.why.trim() || d.artwork)
      ? { initialAnswer: captureInitial(d) }
      : {}),
    help:
      level === 'read' || d.help === 'read'
        ? 'read'
        : level === 'hint' || d.help === 'hint'
          ? 'hint'
          : 'none',
  }
}
export function hint(e: Entry, variation = false) {
  if (variation && e.transfer)
    return e.transfer.focus || '找出新情境中发生变化的条件，原来的依据还适用吗？'
  if (e.hint) return e.hint
  if (e.kind === 'cloze')
    return '先看空格两侧的限定词。需要填回的内容有 ' + [...e.term].length + ' 个字符。'
  if (e.kind === 'cover') return '留意遮挡处周围的标题、单位和图例，先说出这里应当出现哪一类信息。'
  if (scopeQuestion(e.prompt))
    return '目前无法确认本班考试范围。请核对任课老师的通知、开课学期和适用班级。'
  const matched = nearby(e.prompt, e.text)
  if (matched) return '本机短课 · ' + matched.c.name + '\n' + matched.t.steps[0]
  const s = e.prompt + ' ' + e.text
  if (/对比|比较|增长|比例|变化率/.test(s))
    return '把变化前后的对象和时间各写一行。你选哪个作比较的起点？'
  if (/条件|成立|定理|证明|推导/.test(s))
    return '把假设和结论分别写下。如果去掉其中一个条件，可以找到例外吗？'
  if (/原因|影响|为何|为什么|导致|因果/.test(s))
    return '先分开“发生了什么”和“为什么发生”。原文哪句话支持两者之间的关系？'
  if (/史料|作者|论据|证据|出处/.test(s))
    return '把原作者的叙述和转述分开。哪一处是能直接支持你判断的证据？'
  if (/循环|代码|递归|函数/.test(s)) return '选一个最小输入，逐步写下每一步之前和之后的值。'
  return '先用一句话复述问题。把已知条件和你需要解释的部分分别列出来，哪一步还缺证据？'
}
function evaluate(e: Entry, variation: boolean, value: string): Mark {
  if (e.kind !== 'cloze' || variation) return 'open'
  return value.trim() === e.term.trim() ? 'pass' : 'retry'
}
export function submit(e: Entry, d: Draft, at = Date.now()): Entry {
  d = inheritHelp(e, d)
  if (e.verify || e.archived || e.attempts.at(-1)?.dispute || !readyToSend(e, d) ||
    d.prompt !== (d.variation ? e.transfer?.prompt : e.prompt))
    throw Error('请检查这次作答和材料版本')
  const verdict = evaluate(e, d.variation, d.response)
  const a: Attempt = {
    ...d,
    id: newId(),
    at,
    version: e.version,
    reference: (d.variation ? e.transfer?.key : e.term) || '',
    verdict,
    self: 'open',
    remarks: '',
    dispute: '',
    changed: false,
  }
  const today = day(at),
    next = addDays(today, 1),
    plans = { ...e.due }
  for (const key of Object.keys(plans) as (keyof Plans)[]) if (plans[key] <= today) plans[key] = ''
  if (d.help !== 'none') plans.aid = next
  if (verdict === 'retry') plans.wrong = next
  return {
    ...e,
    updated: at,
    attempts: [...e.attempts, a],
    draft: null,
    due: plans,
    wrongFor: verdict === 'retry' ? a.id : plans.wrong ? e.wrongFor : undefined,
  }
}
export function reflect(e: Entry, mark: Mark): Entry {
  const last = e.attempts.at(-1)
  if (!last) return e
  return {
    ...e,
    attempts: [...e.attempts.slice(0, -1), { ...last, self: mark }],
    due: { ...e.due, practice: mark === 'retry' ? tomorrow() : '' },
  }
}
export function previewCorrection(e: Entry, key: string, reason: string, at = Date.now()): Entry {
  const next = key.trim(),
    old = e.term
  if (!reason.trim() || !next || next === old) throw Error('请填写新参考和修改依据')
  if (e.draft) throw Error('先完成或放弃当前答卷，再更正资料')
  // A repeated or ambiguous replacement would silently change unrelated evidence.
  if (e.kind === 'cloze' && (!old || e.text.split(old).length !== 2 || e.text.includes(next)))
    throw Error('原词出现多次或新词已经存在。请为这一处单独建卡。')
  let fixed = 0,
    check = 0
  const affected: { id: string; from: Mark; to: Mark }[] = []
  const attempts = e.attempts.map((a) => {
    if (a.variation || a.dispute || a.verdict === 'open' || a.reference !== old) return a
    const verdict: Mark = a.response.trim() === next ? 'pass' : 'retry'
    if (verdict === 'pass' && a.verdict === 'retry') fixed++
    if (verdict === 'retry' && a.verdict === 'pass') check++
    affected.push({ id: a.id, from: a.verdict, to: verdict })
    return { ...a, verdict, reference: next, changed: true }
  })
  const due = { ...e.due }
  // Older archives only retained a date. Infer its owner from the last marked error.
  const owner = e.wrongFor ?? e.attempts.findLast((a) => !a.variation && a.verdict === 'retry')?.id
  const cancel =
    !!due.wrong && affected.some((a) => a.id === owner && a.from === 'retry' && a.to === 'pass')
  if (cancel) due.wrong = ''
  const impact =
    [
      fixed ? fixed + ' 次原答已改判为原词一致' : '原答已保留',
      cancel ? '已取消误判产生的复习' : '',
      check ? check + ' 次旧判断需要复核' : '',
      due.manual ? '手动日期不变' : '',
      e.favorite ? '收藏已保留' : '',
      e.transfer ? '历史换题答卷保留，新练习请重新关联换题' : '',
    ]
      .filter(Boolean)
      .join('。') + '。'
  const text = e.kind === 'cloze' ? e.text.replace(old, () => next) : e.text
  return {
    ...e,
    text,
    due,
    attempts,
    version: e.version + 1,
    updated: at,
    term: next,
    wrongFor: cancel ? undefined : e.wrongFor,
    verify: e.verify || !!check || e.kind !== 'cloze',
    transfer: null,
    revisions: [
      ...e.revisions,
      {
        before: old,
        after: next,
        reason,
        at,
        impact,
        original: e.text,
        cancelledWrong: cancel,
        affected,
        previous: { ...e.due },
        favorite: e.favorite,
      },
    ],
  }
}
export function flaggedReply(e: Entry) {
  return !e.local && e.chat.some((c) => c.pending)
}
export function needsReview(e: Entry) {
  return !e.archived && (e.verify || !!e.attempts.at(-1)?.dispute || flaggedReply(e))
}
export function reviewAnswer(e: Entry, at: number, pending: boolean, comment: string) {
  if (e.local || !e.chat.some((c) => c.at === at)) throw Error('该回答已受限或不存在。')
  return {
    ...e,
    chat: e.chat.map((c) => (c.at === at ? { ...c, pending, comment: comment.trim() } : c)),
  }
}
export function sentences(text: string) {
  return (text.match(/[^。！？!?\n]+[。！？!?]?/g) || [])
    .flatMap((s) => s.trim().match(/[\s\S]{1,320}/gu) || [])
    .map((s, i) => ({ id: 'S' + (i + 1), text: s }))
}
export function courseNames(e: Entry) {
  return [e.course, ...(e.courseLinks ?? [])]
}
export function trackText(e: Entry) {
  return [e.prompt, ...courseNames(e), e.text, e.note, e.sourceName, e.media?.name]
    .filter(Boolean)
    .join(' ')
    .toLowerCase()
}
