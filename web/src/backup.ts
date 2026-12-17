import { recordSchema, stateSchema, type Entry, type Library } from './model.ts'
import { idsOf, media, type Uploads } from './storage.ts'
import { z } from 'zod'

const head = new TextEncoder().encode('SHIWEN01')
const MAX_BYTES = 90 * 1024 * 1024
async function vaultKey(password: string, salt: Uint8Array<ArrayBuffer>) {
  if (password.length < 8 || password.length > 128) throw Error('备份密码需要 8 至 128 个字符。')
  const raw = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(password),
    'PBKDF2',
    false,
    ['deriveKey'],
  )
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt, iterations: 600000, hash: 'SHA-256' },
    raw,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt'],
  )
}
const types = /^(image\/(png|jpeg|webp)|application\/pdf|audio\/(mp4|webm|ogg)(;.*)?)$/
const descriptor = z.object({
  id: z.string().uuid(),
  type: z.string().max(150).regex(types),
  length: z.number().int().positive().max(MAX_BYTES),
})
const metadata = z.object({ library: stateSchema, files: z.array(descriptor).max(10000) })
export async function pack(library: Library, password: string, get = media) {
  const files = [],
    body: Blob[] = []
  let total = 0
  for (const id of idsOf(library.entries)) {
    const b = await get(id)
    total += b.size
    if (total > MAX_BYTES) throw Error('本次附件超过 90 MB。请保留原件，整理资料后再试。')
    files.push(descriptor.parse({ id, type: b.type, length: b.size }))
    body.push(b)
  }
  const info = new TextEncoder().encode(JSON.stringify(metadata.parse({ library, files })))
  const n = new DataView(new ArrayBuffer(4))
  n.setUint32(0, info.length)
  const full = new Blob([n.buffer, info, ...body])
  if (full.size > MAX_BYTES) throw Error('备份总量超过 90 MB，请先整理资料。')
  const salt = crypto.getRandomValues(new Uint8Array(16)),
    iv = crypto.getRandomValues(new Uint8Array(12))
  const ciphertext = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv, additionalData: head },
    await vaultKey(password, salt),
    await full.arrayBuffer(),
  )
  return new Blob([head, salt, iv, ciphertext], { type: 'application/octet-stream' })
}
export async function unpack(file: Blob, password: string) {
  if (file.size > MAX_BYTES + 52 || file.size < 56)
    throw Error('仅支持本网页导出的 90 MB 以内的备份。')
  const bytes = new Uint8Array(await file.arrayBuffer())
  if (head.some((v, i) => v !== bytes[i])) throw Error('这不是拾问网页版的加密备份。')
  const salt = bytes.slice(8, 24),
    iv = bytes.slice(24, 36)
  try {
    const raw = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv, additionalData: head },
      await vaultKey(password, salt),
      bytes.subarray(36),
    )
    const n = new DataView(raw).getUint32(0)
    if (!n || n + 4 > raw.byteLength) throw Error()
    const { library, files } = metadata.parse(
      JSON.parse(new TextDecoder().decode(raw.slice(4, n + 4))),
    )
    let offset = n + 4
    const blobs: Uploads = new Map()
    for (const f of files) {
      if (blobs.has(f.id) || offset + f.length > raw.byteLength) throw Error()
      blobs.set(f.id, new Blob([raw.slice(offset, offset + f.length)], { type: f.type }))
      offset += f.length
    }
    const ids = idsOf(library.entries)
    if (
      offset !== raw.byteLength ||
      ids.size !== blobs.size ||
      Array.from(ids).some((id) => !blobs.has(id))
    )
      throw Error()
    for (const e of library.entries) {
      if (!e.media) continue
      const m = e.media,
        b = blobs.get(m.id)!
      if (!b.type.startsWith(m.kind === 'pdf' ? 'application/pdf' : m.kind + '/')) throw Error()
    }
    return { library, blobs }
  } catch {
    throw Error('密码错误、文件损坏或版本不兼容。现有资料未变。')
  }
}
export type Archive = Awaited<ReturnType<typeof unpack>>
export function mergeArchive(current: Library, saved: Archive) {
  const map = new Map(current.entries.map((v) => [v.id, v]))
  const seen = idsOf(current.entries)
  const rekeys = new Map<string, string>(),
    uploads: Uploads = new Map()
  const entries: Entry[] = []
  let conflicts = 0
  for (const e of saved.library.entries) {
    const currentEntry = map.get(e.id)
    const canonical = (entry: Entry) => JSON.stringify(recordSchema.parse(entry))
    if (currentEntry && canonical(currentEntry) === canonical(e)) continue
    if (
      currentEntry &&
      current.entries.some(
        (r) =>
          r.restoredFrom === e.id &&
          canonical({
            ...r,
            id: e.id,
            restoredFrom: e.restoredFrom,
            archived: e.archived,
            media: r.media && e.media ? { ...r.media, id: e.media.id } : r.media,
          }) === canonical(e),
      )
    )
      continue
    let m = e.media
    if (m) {
      const id = rekeys.get(m.id) ?? (seen.has(m.id) ? crypto.randomUUID() : m.id)
      rekeys.set(m.id, id)
      uploads.set(id, saved.blobs.get(m.id)!)
      m = { ...m, id }
    }
    if (currentEntry) conflicts++
    entries.push({
      ...e,
      media: m,
      ...(currentEntry ? { id: crypto.randomUUID(), restoredFrom: e.id, archived: true } : {}),
    })
  }
  const empty = current.entries.length === 0
  const next = {
    ...current,
    entries: [...current.entries, ...entries],
    courses: Array.from(new Set([...current.courses, ...saved.library.courses])),
    nickname: current.nickname || saved.library.nickname,
    pinned: empty ? saved.library.pinned : current.pinned,
    quick: empty && !current.quick ? saved.library.quick : current.quick,
    quickCourse: empty && !current.quick ? saved.library.quickCourse : current.quickCourse,
    resume: empty ? saved.library.resume : current.resume,
  }
  return { next, uploads, conflicts, added: entries.length }
}
