import { z } from 'zod'
import { type Course, problem, topicOf } from './catalog.ts'
import { vaultKey } from './backup.ts'
import { day } from './model.ts'
import {
  emptyStudy,
  compatible,
  reliable,
  studySchema,
  type Study,
  type Result,
  type Journal,
} from './study.ts'

const magic = new TextEncoder().encode('SHICRS01')
export const fileLimit = 8 * 1024 * 1024
const stampLimit = 4102444800000 // 2100-01-01
const utcDay = (day: string) => Date.parse(day + 'T00:00:00Z') / 86400000
const date = (n: number) => new Date(n * 86400000).toISOString().slice(0, 10)
const dayValue = z
  .number()
  .int()
  .min(0)
  .max(stampLimit / 86400000)
const wire = z
  .object({
    course: z.string().max(40),
    edition: z.string().max(40),
    withNotes: z.boolean(),
    journals: studySchema.shape.journals.max(100),
    records: z.array(studySchema.shape.records.element.extend({ day: dayValue })).max(4000),
    flags: studySchema.shape.flags,
    readings: z.record(z.string(), dayValue),
    session: studySchema.shape.session,
  })
  .strict()
export type CourseFile = z.infer<typeof wire>

function ensure(ok: unknown): asserts ok {
  if (!ok) throw Error('课程或题目版本不一致，或文件内容不完整。没有写入本机。')
}
function validate(c: Course, payload: unknown) {
  const doc = wire.parse(payload)
  ensure(c.id === doc.course && c.edition === doc.edition)
  const ids = new Set(c.lessons.map((t) => t.id))
  const bank = emptyStudy()
  const seen = new Set<string>(),
    rows = new Set<string>(),
    batches = new Set<string>()
  ensure(new Set(doc.journals.map((j) => j.topic)).size === doc.journals.length)
  for (const j of doc.journals)
    ensure(
      j.edition === c.edition &&
        ids.has(j.topic) &&
        j.updated <= stampLimit &&
        (doc.withNotes || !j.note),
    )
  for (const r of doc.records) {
    const q = problem(r.question)
    const index = r.batch + '/' + r.number
    ensure(
      q &&
        ids.has(r.topic) &&
        !rows.has(index) &&
        !seen.has(r.id) &&
        r.at <= stampLimit &&
        Math.abs(Math.floor(r.at / 86400000) - r.day) <= 1,
    )
    const proof = r.proof,
      b = q.basis
    ensure(
      reliable(bank, { ...r, day: date(r.day) }) && q.why === r.why && (doc.withNotes || !r.reason),
    )
    ensure(
      ((!r.hinted && !r.consulted) || r.help) && (r.mode === 'recall') === (q.type === 'transfer'),
    )
    if (r.mode === 'recall')
      ensure(
        proof &&
          b &&
          proof.prompt === b.prompt &&
          proof.key === b.options[b.answer] &&
          proof.why === b.why &&
          (!proof.selected || b.options.includes(proof.selected)),
      )
    else ensure(!proof)
    seen.add(r.id)
    rows.add(index)
    batches.add(r.batch)
  }
  for (const f of doc.flags)
    ensure(
      f.edition === c.edition &&
        f.at <= stampLimit &&
        doc.records.some((r) => r.question === f.question) &&
        (doc.withNotes || f.reason === '待核实'),
    )
  ensure(Object.keys(doc.readings).every((id) => ids.has(id)))
  const x = doc.session
  if (x) {
    const t = topicOf(x.ids[0])
    ensure(
      t &&
        ids.has(t.id) &&
        x.started <= stampLimit &&
        x.title === t.title &&
        x.ids.length === 1 &&
        !x.until &&
        !batches.has(x.id) &&
        compatible(x) &&
        ((x.mode === 'practice' && problem(x.ids[0])?.type !== 'transfer' && x.basis === -1) ||
          x.mode === 'recall') &&
        ((!x.consulted && !x.hinted) || x.help[0]) &&
        (doc.withNotes || !x.reasons[0]),
    )
  }
  return doc
}

export function selectCourse(s: Study, c: Course, withNotes: boolean) {
  const owns = (id: string) => c.lessons.some((t) => t.id === id)
  const journals = s.journals
    .filter((j) => owns(j.topic))
    .map((j) => ({ ...j, note: withNotes ? j.note : '' }))
  const records = s.records
    .filter((r) => owns(r.topic))
    .map((r) => ({ ...r, day: utcDay(r.day), reason: withNotes ? r.reason : '' }))
  const flags = s.flags
    .filter((f) => records.some((r) => r.question === f.question))
    .map((f) => ({ ...f, reason: withNotes ? f.reason : '待核实' }))
  const readings = Object.fromEntries(
    s.readings.filter((r) => owns(r.topic)).map((r) => [r.topic, utcDay(r.day)]),
  )
  const x = s.session
  const session =
    x && !x.until && ['practice', 'recall'].includes(x.mode) && owns(x.ids[0].split('-')[0])
      ? { ...x, reasons: withNotes ? x.reasons : [''] }
      : null
  if (records.length > 4000) throw Error('超过单科 4000 条答题记录，请改用全量备份。')
  return validate(c, {
    course: c.id,
    edition: c.edition,
    withNotes,
    journals,
    records,
    readings,
    flags,
    session,
  })
}

export interface NoteDifference {
  topic: string
  local: string
  incoming: string
  addition: string
  fits: boolean
  selected: boolean
}

// Match complete paragraphs only. Leave the local original and incoming repetitions intact.
function noteDifference(
  topic: string,
  local: string,
  incoming: string,
  choose: boolean,
): NoteDifference {
  const parts = (s: string) =>
    s
      .replace(/\r\n?/g, '\n')
      .split(/\n{2,}/)
      .filter((p) => /[^ \t]/.test(p))
  const present = new Set(parts(local))
  const paragraphs = parts(incoming)
  const missing = paragraphs.filter((p) => !present.has(p))
  const addition =
    missing.length && missing.length === paragraphs.length ? incoming : missing.join('\n\n')
  const fits = local.length + addition.length + 2 <= 1800
  return { topic, local, incoming, addition, fits, selected: !!addition && fits && choose }
}

// Only additive merges. Neither file dates nor a second import grant overwrite permission.
export function mergeCourse(
  current: Study,
  c: Course,
  data: CourseFile,
  append: boolean | ReadonlySet<string>,
) {
  const d = validate(c, data)
  const occupied = new Set([...current.removed, ...current.records.map((r) => r.batch)])
  const rowIds = new Set(current.records.map((r) => r.id))
  if (current.session) occupied.add(current.session.id)
  for (const r of d.records) if (rowIds.has(r.id)) occupied.add(r.batch)
  const extra: Result[] = d.records
    .filter((r) => !occupied.has(r.batch))
    .map((r) => ({ ...r, day: date(r.day) }))
  const flags = [
    ...current.flags,
    ...d.flags.filter(
      (f) =>
        extra.some((r) => r.question === f.question) &&
        !current.flags.some((old) => old.question === f.question && old.edition === f.edition),
    ),
  ]
  const notes = new Map(current.journals.map((j) => [j.topic, j]))
  const differences: NoteDifference[] = []
  let conflicts = 0,
    added = 0,
    joined = 0,
    ignoredNotes = 0
  for (const j of d.journals) {
    if (current.cleared.some((row) => row.topic === j.topic && row.at >= j.updated)) {
      ignoredNotes++
      continue
    }
    const old = notes.get(j.topic)
    if (!old) {
      notes.set(j.topic, j)
      added++
      continue
    }
    const next: Journal = { ...(old.updated >= j.updated ? old : j), note: old.note || j.note }
    if (old.note && j.note && old.note !== j.note) {
      const choose = typeof append === 'boolean' ? append : append.has(j.topic)
      const diff = noteDifference(j.topic, old.note, j.note, choose)
      differences.push(diff)
      if (diff.selected) {
        next.note = old.note + '\n\n' + diff.addition
        joined++
      } else if (diff.addition) conflicts++
    }
    notes.set(j.topic, next)
  }
  const readings = new Map(current.readings.map((r) => [r.topic, r.day]))
  for (const [id, n] of Object.entries(d.readings))
    if (date(n) > (readings.get(id) ?? '')) readings.set(id, date(n))
  const incoming = d.session
  const resume = incoming && !current.session && !occupied.has(incoming.id) ? incoming : null
  const session = current.session ?? resume
  const read = session?.mode === 'recall' && readings.get(session.ids[0].split('-')[0])
  const guarded = read && session && read >= day(session.started)
  const next = studySchema.parse({
    ...current,
    journals: [...notes.values()].sort((a, b) => b.updated - a.updated),
    records: [...current.records, ...extra].sort(
      (a, b) => b.at - a.at || a.batch.localeCompare(b.batch) || a.number - b.number,
    ),
    flags,
    readings: [...readings].map(([topic, day]) => ({ topic, day })),
    session: guarded ? { ...session, consulted: true, help: [true] } : session,
  })
  return {
    next,
    added,
    conflicts,
    joined,
    differences: c.lessons.flatMap((t) => differences.filter((d) => d.topic === t.id)),
    ignoredNotes,
    attempts: extra.length,
    skipped: d.records.length - extra.length,
    resume: !!resume,
  }
}

export async function sealCourse(doc: CourseFile, password: string) {
  const data = new TextEncoder().encode(JSON.stringify(wire.parse(doc)))
  if (data.byteLength > fileLimit - 52) throw Error('课程文件超过 8 MB，请改用完整备份。')
  const salt = crypto.getRandomValues(new Uint8Array(16))
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const header = new Uint8Array([...magic, ...salt, ...iv])
  try {
    const ciphertext = await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv, additionalData: header },
      await vaultKey(password, salt),
      data,
    )
    return new Blob([header, ciphertext], { type: 'application/octet-stream' })
  } finally {
    data.fill(0)
  }
}

export async function readCourse(c: Course, file: Blob, password: string) {
  if (file.size < 53 || file.size > fileLimit) throw Error('请选择 8 MB 以内的拾问课程接续文件。')
  const bytes = new Uint8Array(await file.arrayBuffer())
  if (!magic.every((x, i) => x === bytes[i])) throw Error('格式不匹配，请选择课程接续文件。')
  const plain = await crypto.subtle
    .decrypt(
      { name: 'AES-GCM', iv: bytes.slice(24, 36), additionalData: bytes.slice(0, 36) },
      await vaultKey(password, bytes.slice(8, 24)),
      bytes.slice(36),
    )
    .catch(() => {
      throw Error('口令不符或文件损坏。没有导入任何记录。')
    })
  try {
    return validate(c, JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(plain)))
  } finally {
    new Uint8Array(plain).fill(0)
  }
}
