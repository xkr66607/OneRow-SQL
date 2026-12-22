import { z } from 'zod'
import type { Entry } from './model.ts'
import { request, acknowledgement, StudioError, type Studio } from './studio-client.ts'

const uid = z.uuidv4()
const rev = z.int().nonnegative()
const box = z.string().regex(/^[\w-]{44,180000}$/)
const stamp = z.object({ id: uid, rev, updated: rev })
const remote = stamp.extend({ op: uid, box })
const head = z.object({
  list: z.array(stamp.extend({ removed: z.union([z.literal(0), z.literal(1)]) })).max(500),
})
const saved = z.object({ rev, updated: rev })
const draft = z.object({
  id: uid,
  title: z.string().max(160),
  source: z.string().max(12000),
  body: z.string().max(16000),
  cursor: z.string().max(240),
  device: z.string().max(40),
})
export type Pad = z.infer<typeof draft>
export type PadHead = z.infer<typeof head>['list'][number]
export type Lock = { s: Studio; key: CryptoKey; capability: string }
const pending = z.object({ base: rev, item: draft, op: uid })
export type Pending = z.infer<typeof pending>

const bits = (b: Uint8Array) => {
  let text = ''
  for (const c of b) text += String.fromCharCode(c)
  return btoa(text).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '')
}
function bytes(b: string) {
  if (!/^[\w-]+$/.test(b)) throw Error()
  const raw = atob(b.replaceAll('-', '+').replaceAll('_', '/'))
  const value = Uint8Array.from(raw, (c) => c.charCodeAt(0))
  if (bits(value) !== b) throw Error()
  return value
}
const encode = (s: string) => new TextEncoder().encode(s)
export const recovery = () => bits(crypto.getRandomValues(new Uint8Array(32)))
export function canSeedPad(e: Entry) {
  return !e.local && !e.privateRecall && !e.archived && !e.verify && e.kind !== 'audio' &&
    !e.film && e.prompt.length <= 160 && e.text.length <= 12000
}
export function createPad(device: string): Pad {
  return { id: crypto.randomUUID(), title: '', source: '', body: '', cursor: '', device }
}
export async function openKey(raw: string) {
  const value = bytes(raw.trim())
  if (value.length !== 32) throw Error()
  return crypto.subtle.importKey('raw', value, 'AES-GCM', false, ['encrypt', 'decrypt'])
}
export async function seal(key: CryptoKey, label: string, plain: string) {
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const cipher = new Uint8Array(
    await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv, additionalData: encode(label), tagLength: 128 },
      key,
      encode(plain),
    ),
  )
  const all = new Uint8Array(12 + cipher.length)
  all.set(iv)
  all.set(cipher, 12)
  return bits(all)
}
export async function decode(key: CryptoKey, label: string, value: string) {
  const b = bytes(value)
  const out = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: b.slice(0, 12), additionalData: encode(label), tagLength: 128 },
    key,
    b.slice(12),
  )
  return new TextDecoder('utf8', { fatal: true }).decode(out)
}
export function aad(user: string, id: string, version: number) {
  return ['shiwen-pad', 1, user, id, version].join('/')
}
export async function unlock(s: Studio, raw: string, proof: string) {
  try {
    const key = await openKey(raw)
    const label = aad(s.user, 'proof', 1),
      prefix = 'study notebook v1/'
    let capability: string
    if (proof) {
      const plain = await decode(key, label, proof)
      capability = plain.slice(prefix.length)
      if (!plain.startsWith(prefix) || bytes(capability).length !== 32) throw Error()
    } else {
      capability = recovery()
      const text = prefix + capability
      const value = await seal(key, label, text)
      if ((await decode(key, label, value)) !== text) throw Error()
      await request(s, 'pair', { proof: value, capability }, acknowledgement)
    }
    return { s, key, capability }
  } catch (e) {
    if (e instanceof StudioError) throw e
    throw Error('无法解锁。请核对账号和完整的恢复码。')
  }
}
export async function headers(lock: Lock) {
  return (await request(lock.s, 'pads', { capability: lock.capability }, head)).list
}
export async function readPad({ s, key, capability }: Lock, id: string) {
  const v = await request(s, 'download', { id, capability }, remote)
  try {
    if (v.id !== id || v.rev < 1) throw Error()
    const plain = await decode(key, aad(s.user, id, v.rev), v.box)
    const item = draft.parse(JSON.parse(plain))
    if (item.id !== id) throw Error()
    return { item, rev: v.rev, op: v.op }
  } catch {
    throw Error('接力稿校验失败，未覆盖本地。')
  }
}
export async function writePad({ s, key, capability }: Lock, x: Pending) {
  // Seal only the explicit draft fields, even if the caller also carried local metadata.
  x = pending.parse(x)
  const id = x.item.id
  const value = await seal(key, aad(s.user, id, x.base + 1), JSON.stringify(x.item))
  if (value.length > 180000) throw Error('内容超出加密容量，请分开保存。')
  const result = await request(
    s,
    'upload',
    { id, capability, op: x.op, rev: x.base, box: value },
    saved,
  )
  if (result.rev !== x.base + 1) throw Error('请重新核对版本。')
  return result.rev
}
export async function trashPad(lock: Lock, id: string, rev: number) {
  return request(
    lock.s,
    'trash',
    { id, capability: lock.capability, op: crypto.randomUUID(), rev },
    saved,
  )
}
export function redact(x: Pad) {
  return [x.title, x.source, x.body, x.cursor].filter(Boolean).join('\n\n')
}
// One encrypted draft per account and tab. A separate key per draft avoids last-tab-wins writes.
const prefix = (s: Studio) =>
  'shiwen-pads.v1:' + new URL('./', location.href).pathname + ':' + s.user + ':'
export async function keepLocal({ s, key }: Lock, x: Pending) {
  const value = await seal(key, aad(s.user, 'draft', 0), JSON.stringify(pending.parse(x)))
  localStorage.setItem(prefix(s) + x.op, value)
}
export function forget(s: Studio, op: string) {
  localStorage.removeItem(prefix(s) + uid.parse(op))
}
export function forgetAll(s: Studio) {
  for (const name of Object.keys(localStorage))
    if (name.startsWith(prefix(s))) localStorage.removeItem(name)
}
export async function localCopies({ s, key }: Lock) {
  const list: Pending[] = []
  let skipped = 0
  for (const name of Object.keys(localStorage).filter((k) => k.startsWith(prefix(s)))) {
    try {
      const data = await decode(key, aad(s.user, 'draft', 0), localStorage.getItem(name)!)
      const item = pending.parse(JSON.parse(data))
      if (name !== prefix(s) + item.op) throw Error()
      list.push(item)
    } catch {
      skipped++
    }
  }
  return { list, skipped }
}
