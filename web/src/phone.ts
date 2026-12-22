import { z } from 'zod'
import { clearPlans, initial, newId, recordSchema, type Entry, type Library } from './model.ts'

// Accept only the text format written by Access.exportable. Never deserialize a device database.
const time = z.number().int().min(0).max(253402300799999)
const short = z.string().max(2000)
const text = z.string().max(50000)
const none = z.array(z.never()).max(0)
const phoneEntry = z.object({
  privateRecall: z.never().optional(),
  id: z.uuid(),
  upstream: z.array(z.uuid()).max(64).optional(),
  links: z
    .array(z.object({ ownerId: z.uuid() }))
    .max(64)
    .optional(),
  kind: z.enum(['NOTE', 'CLOZE', 'COVER']),
  course: z.string().max(48),
  question: short,
  source: text,
  answer: short,
  hint: short,
  created: time,
  touched: time,
  version: z.number().int().min(1),
  sample: z.literal(false),
  hidden: z.boolean(),
  protected: z.literal(false),
  status: z.literal('LOCAL'),
  blockedBy: none,
  chat: none,
  draft: z.null(),
  memo: z.literal(''),
  note: text,
  report: text.default(''),
  reviewSource: z.boolean(),
  anchor: z.object({
    image: z.literal(''),
    document: z.literal(''),
    recording: z.literal(''),
    page: z.number().int().positive(),
    pageCount: z.number().int().positive(),
    markMs: time,
  }),
  plans: z
    .array(
      z.object({
        origin: z.enum(['ERROR', 'RETEST', 'PERSONAL', 'STAR']),
        due: z.number().int().min(0).max(2932896),
        done: time.nullable(),
      }),
    )
    .max(10000),
  attempts: z
    .array(
      z.object({
        at: time,
        variant: z.number().int(),
        prompt: short,
        objection: short,
        submitted: z.object({
          help: z.enum(['NONE', 'HINT', 'EXAMPLE']),
          response: text,
          reasoning: text,
          artwork: z.literal(''),
        }),
      }),
    )
    .max(3000),
  revisions: z
    .array(
      z.object({
        previous: z.number().int(),
        keyBefore: short,
        keyAfter: short,
        explanation: text,
      }),
    )
    .max(500),
})
const envelope = z.object({
  format: z.literal('shiwen-text-v1'),
  entries: z.array(z.unknown()).max(5000),
})
const reason = { PERSONAL: '手动安排', STAR: '收藏复习', ERROR: '错题复习', RETEST: '后续复测' }
const help = { NONE: '未使用提示', HINT: '用过提示', EXAMPLE: '看过讲解' }
const dueDate = (days: number) => new Date(days * 86400000).toISOString().slice(0, 10)
function dateTime(ms: number) {
  const date = new Date(ms)
  return date.toISOString().slice(0, 16).replace('T', ' ') + ' UTC'
}
async function convert(v: z.infer<typeof phoneEntry>): Promise<Entry> {
  // Keep phone history as explicit evidence. An imported attempt must not become a new Web result.
  const notes = [
    v.kind === 'COVER' ? '遮挡卡缺少原图，仅保留文字并存档。' : '',
    v.report && '报告 · ' + v.report,
    ...v.attempts.map((a) =>
      [
        dateTime(a.at) + ' · ' + (a.variant ? '换题' : '原题') + ' · ' + help[a.submitted.help],
        a.prompt,
        '作答 · ' + (a.submitted.response || '无文字答案'),
        a.submitted.reasoning && '理由 · ' + a.submitted.reasoning,
        a.objection && '异议 · ' + a.objection,
      ]
        .filter(Boolean)
        .join('\n'),
    ),
    ...v.plans.map(
      (p) =>
        reason[p.origin] +
        ' · ' +
        dueDate(p.due) +
        (p.done !== null ? ' · 已结束' : ' · 导出时未完成'),
    ),
    ...v.revisions.map(
      (r) =>
        '第 ' + r.previous + ' 版更正 · ' + r.keyBefore + ' → ' + r.keyAfter + '\n' + r.explanation,
    ),
  ]
    .filter(Boolean)
    .join('\n\n')
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(JSON.stringify(v)))
  const fingerprint = [...new Uint8Array(digest)]
    .map((n) => n.toString(16).padStart(2, '0'))
    .join('')
  const due = clearPlans()
  const archived = v.hidden || v.kind === 'COVER'
  const verify = v.reviewSource || !!v.attempts.at(-1)?.objection
  if (!archived && !verify)
    for (const p of v.plans) {
      if (p.done !== null || !['PERSONAL', 'STAR'].includes(p.origin)) continue
      const key = p.origin === 'PERSONAL' ? 'manual' : 'star',
        date = dueDate(p.due)
      if (!due[key] || due[key] > date) due[key] = date
    }
  const upstream = [...new Set([...(v.upstream ?? []), ...(v.links ?? []).map((x) => x.ownerId)])]
  const pos = v.anchor.markMs
    ? ' · 标记 ' + Math.floor(v.anchor.markMs / 1000) + ' 秒'
    : v.anchor.pageCount > 1
      ? ' · 第 ' + v.anchor.page + ' 页'
      : ''
  return recordSchema.parse(
    initial(v.question, {
      id: v.id,
      ...(upstream.length ? { upstream } : {}),
      sourceName: '安卓文字 · 第 ' + v.version + ' 版' + pos,
      created: v.created,
      updated: v.touched,
      course: v.course.trim() || '我的学习',
      text: v.source,
      note: v.note,
      term: v.answer,
      hint: v.hint,
      local: true,
      kind: v.kind === 'CLOZE' ? 'cloze' : 'note',
      favorite: v.plans.some((p) => p.origin === 'STAR'),
      verify,
      archived,
      due,
      phone: { id: v.id, fingerprint, history: notes },
    }),
  )
}
export async function readAndroid(file: Blob) {
  if (file.size > 12 * 1024 * 1024) throw Error('请使用不超过 12 MB 的安卓文字导出文件。')
  let data: z.infer<typeof envelope>
  try {
    data = envelope.parse(JSON.parse(await file.text()))
  } catch {
    throw Error('文件无法识别。请从拾问安卓端「我的 → 隐私与导出」导出文字 JSON。')
  }
  const entries: Entry[] = []
  const ids = new Set<string>()
  for (const row of data.entries) {
    const result = phoneEntry.safeParse(row)
    if (!result.success) continue
    const v = result.data
    if (
      !v.question.trim() ||
      (v.kind === 'CLOZE' && (!v.answer.trim() || !v.source.includes(v.answer)))
    )
      continue
    if (ids.has(v.id)) throw Error('文件中有重复的记录编号，请重新导出。')
    ids.add(v.id)
    try {
      entries.push(await convert(v))
    } catch (e) {
      if (!(e instanceof z.ZodError)) throw e
    }
  }
  return { entries, skipped: data.entries.length - entries.length }
}
export type AndroidRecords = Awaited<ReturnType<typeof readAndroid>>
export function previewPhone(lib: Library, rows: Entry[]) {
  const known = new Set<string>(),
    ids = new Set<string>()
  for (const e of lib.entries) {
    ids.add(e.id)
    if (e.phone) {
      ids.add(e.phone.id)
      known.add(e.phone.id + ':' + e.phone.fingerprint)
    }
  }
  return rows.map(
    (e) =>
      ({
        entry: e,
        state: lib.blocked.includes(e.id)
          ? 'blocked'
          : known.has(e.id + ':' + e.phone!.fingerprint)
            ? 'duplicate'
            : ids.has(e.id)
              ? 'conflict'
              : 'new',
      }) as const,
  )
}
export function importPhone(lib: Library, selected: Entry[], schedule = false): Library {
  const added: Entry[] = []
  for (const { entry: e, state } of previewPhone(lib, selected)) {
    if (state === 'duplicate' || state === 'blocked') continue
    added.push({
      ...e,
      due: schedule && state === 'new' ? e.due : clearPlans(),
      ...(state === 'conflict' ? { id: newId(), archived: true } : {}),
    })
  }
  return !added.length
    ? lib
    : {
        ...lib,
        entries: [...added, ...lib.entries],
        resume: lib.resume || added.find((e) => !e.archived)?.id || '',
      }
}
