import { z } from 'zod'
import { vaultKey } from './backup.ts'

// A private card is never a library Entry. It has no route id, outbound methods or shared index.
const note = z
  .object({
    id: z.string().uuid(),
    cue: z.string().max(160),
    body: z.string().max(12000),
    updated: z.int().nonnegative(),
  })
  .strict()
const content = z
  .object({ list: z.array(note).max(80) })
  .strict()
  .refine((v) => new Set(v.list.map((n) => n.id)).size === v.list.length)
export type LockedNote = z.infer<typeof note>
export type PrivateCards = z.infer<typeof content>
type Bytes = Uint8Array<ArrayBuffer>
export type Sealed = { version: 1; revision: string; salt: Bytes; iv: Bytes; data: ArrayBuffer }
export type Unlocked = { key: CryptoKey; salt: Bytes; revision: string; cards: PrivateCards }

const encoder = new TextEncoder()
const random = (n: number) => crypto.getRandomValues(new Uint8Array(n))
const aad = (revision: string) => encoder.encode('shiwen.private.cards.1/' + revision)
export const autoLock = 90000
export function changed(cards: PrivateCards, next: LockedNote, at = Date.now()): PrivateCards {
  return content.parse({
    list: [{ ...next, updated: at }, ...cards.list.filter((n) => n.id !== next.id)],
  })
}
export async function openCards(pass: string, stored?: Sealed): Promise<Unlocked> {
  if (pass.replace(/\s/g, '').length < 12 || pass.length > 128)
    throw Error('请使用 12 至 128 个字符的独立口令。')
  if (
    stored !== undefined &&
    (!stored ||
      stored.version !== 1 ||
      stored.salt?.byteLength !== 16 ||
      stored.iv?.byteLength !== 12 ||
      !z.string().uuid().safeParse(stored.revision).success ||
      !(stored.data instanceof ArrayBuffer) ||
      stored.data.byteLength > 8000000)
  )
    throw Error('无法验证保密夹。')
  const salt = stored?.salt ?? random(16)
  const key = await vaultKey(pass, salt)
  if (!stored) return { key, salt, revision: '', cards: { list: [] } }
  const decrypted = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: stored.iv, additionalData: aad(stored.revision) },
    key,
    stored.data,
  )
  const buffer = new Uint8Array(decrypted)
  try {
    const cards = content.parse(JSON.parse(new TextDecoder().decode(buffer)))
    return { key, salt, revision: stored.revision, cards }
  } finally {
    buffer.fill(0)
  }
}
export async function sealCards(session: Unlocked, cards: PrivateCards): Promise<Sealed> {
  const iv = random(12),
    revision = crypto.randomUUID()
  const body = encoder.encode(JSON.stringify(content.parse(cards)))
  try {
    const data = await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv, additionalData: aad(revision) },
      session.key,
      body,
    )
    return { version: 1, revision, salt: session.salt, iv, data }
  } finally {
    body.fill(0)
  }
}

import { generationOf, localScope, onSpaceExit } from './local-space.ts'
let db: Promise<IDBDatabase> | undefined
onSpaceExit(() => {
  void db?.then(conn => conn.close(), () => {})
  db = undefined
})
function privateDB(): Promise<IDBDatabase> {
  if (!db) {
    const stamp = generationOf()
    db = new Promise<IDBDatabase>((resolve, reject) => {
      const request = indexedDB.open('shiwen-private-1:' + localScope(), 1)
      request.onupgradeneeded = () => request.result.createObjectStore('locked')
      request.onerror = () => reject(request.error)
      request.onsuccess = () => {
        const x = request.result
        x.onversionchange = () => {
          x.close()
          if (stamp === generationOf()) db = undefined
        }
        resolve(x)
      }
    })
    db.catch(() => {
      if (stamp === generationOf()) db = undefined
    })
  }
  return db
}
export async function readCards() {
  const x = await privateDB()
  return new Promise<Sealed | undefined>((resolve, reject) => {
    const r = x.transaction('locked').objectStore('locked').get('cards')
    r.onerror = () => reject(r.error)
    r.onsuccess = () => resolve(r.result as Sealed | undefined)
  })
}
export async function replaceCards(expected: string, box: Sealed) {
  const x = await privateDB()
  return new Promise<void>((resolve, reject) => {
    const tx = x.transaction('locked', 'readwrite')
    const store = tx.objectStore('locked'),
      get = store.get('cards')
    get.onsuccess = () => {
      if (expected ? get.result?.revision !== expected : get.result !== undefined) {
        tx.abort()
        return
      }
      store.put(box, 'cards')
    }
    tx.oncomplete = () => resolve()
    tx.onabort = () => reject(Error('无法写入，请检查剩余空间和其他窗口的更改。'))
  })
}

// All edits share one CAS chain. On hide, a queued encryption completes without keeping the editor open.
export class LocalSession {
  current: Unlocked
  private queue = Promise.resolve()
  private blocked = false
  constructor(session: Unlocked) {
    this.current = session
  }
  write(next: PrivateCards) {
    const persist = async () => {
      if (this.blocked) throw Error('请重新解锁并核对已保存的内容。')
      try {
        const sealed = await sealCards(this.current, next)
        await replaceCards(this.current.revision, sealed)
        this.current = { ...this.current, cards: next, revision: sealed.revision }
      } catch (e) {
        this.blocked = true
        throw e
      }
    }
    return (this.queue = this.queue.then(persist, persist))
  }
  complete() {
    return this.queue
  }
}
