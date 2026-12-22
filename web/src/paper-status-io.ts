import { localDb } from './project-course-store.ts'
import {
  type StatusTrack,
  crossrefUrl,
  paperFacts,
  statusBytes,
  formatIssue,
  missingIssue,
  rateIssue,
  timeoutIssue,
  sizeIssue,
  wrongIdentity,
} from './paper-status.ts'

export type StatusLibrary = {
  owner: string
  project: string
  revision: string
  rows: StatusTrack[]
}
type Packet = { key: CryptoKey; iv: Uint8Array<ArrayBuffer>; bytes: ArrayBuffer; revision: string }
const enc = new TextEncoder()
const keyFor = (owner: string, project: string) =>
  crypto.subtle.digest('SHA-256', enc.encode(JSON.stringify(['doi-watch-v1', owner, project])))
const stale = '本机记录已由另一页修改，或账号已切换。请重新打开对照页。'
export async function readStatus(owner: string, project: string): Promise<StatusLibrary> {
  const db = await localDb()
  try {
    const key = await keyFor(owner, project)
    const packet = await new Promise<Packet | undefined>((resolve, reject) => {
      const t = db.transaction('private')
      const req = t.objectStore('private').get(key)
      t.oncomplete = () => resolve(req.result)
      t.onabort = () => reject(Error(stale))
    })
    if (!packet) return { owner, project, revision: '', rows: [] }
    const plain = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: packet.iv, additionalData: key },
      packet.key,
      packet.bytes,
    )
    return {
      owner,
      project,
      revision: packet.revision,
      rows: JSON.parse(new TextDecoder().decode(plain)),
    }
  } finally {
    db.close()
  }
}

export async function updateStatus(
  book: StatusLibrary,
  rows: StatusTrack[],
  active: () => boolean,
): Promise<StatusLibrary> {
  if (!active()) throw Error(stale)
  const db = await localDb()
  try {
    const index = await keyFor(book.owner, book.project)
    const revision = rows.length ? crypto.randomUUID() : ''
    let packet: Packet | undefined
    if (revision) {
      const key = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, [
        'encrypt',
        'decrypt',
      ])
      const iv = crypto.getRandomValues(new Uint8Array(12))
      const bytes = await crypto.subtle.encrypt(
        { name: 'AES-GCM', iv, additionalData: index },
        key,
        enc.encode(JSON.stringify(rows)),
      )
      packet = { key, iv, bytes, revision }
    }
    return await new Promise((resolve, reject) => {
      const t = db.transaction('private', 'readwrite')
      const store = t.objectStore('private'),
        req = store.get(index)
      req.onsuccess = () => {
        if ((req.result?.revision || '') !== book.revision || !active()) {
          t.abort()
          return
        }
        if (packet) store.put(packet, index)
        else store.delete(index)
      }
      t.onabort = () => reject(Error(stale))
      t.oncomplete = () => resolve({ ...book, revision, rows })
    })
  } finally {
    db.close()
  }
}
export const publicIssue = (e: unknown) =>
  e instanceof Error &&
  [formatIssue, missingIssue, rateIssue, sizeIssue, wrongIdentity].includes(e.message)
    ? e.message
    : timeoutIssue
export async function lookupPaper(doi: string, signal: AbortSignal) {
  const url = crossrefUrl(doi)
  const job = new AbortController()
  const abort = () => job.abort()
  signal.throwIfAborted()
  signal.addEventListener('abort', abort, { once: true })
  const timer = setTimeout(abort, 12000)
  try {
    const res = await fetch(url, {
      signal: job.signal,
      cache: 'no-store',
      mode: 'cors',
      credentials: 'omit',
      redirect: 'error',
      referrerPolicy: 'no-referrer',
      headers: { Accept: 'application/json' },
    })
    if (
      res.redirected ||
      res.url !== url ||
      res.status !== 200 ||
      !res.body ||
      !/^application\/json(?:\s*;|$)/i.test(res.headers.get('Content-Type') || '')
    ) {
      void res.body?.cancel().catch(() => {})
      throw Error(
        res.status === 404
          ? missingIssue
          : [403, 429].includes(res.status)
            ? rateIssue
            : timeoutIssue,
      )
    }
    if (Number(res.headers.get('Content-Length')) > statusBytes) {
      void res.body.cancel().catch(() => {})
      throw Error(sizeIssue)
    }
    const reader = res.body.getReader()
    let size = 0,
      text = ''
    const decoder = new TextDecoder('utf-8', { fatal: true })
    try {
      while (true) {
        const chunk = await reader.read()
        if (chunk.done) break
        size += chunk.value.byteLength
        if (size > statusBytes) throw Error(sizeIssue)
        text += decoder.decode(chunk.value, { stream: true })
      }
      job.signal.throwIfAborted()
      return paperFacts(text + decoder.decode(), doi)
    } finally {
      void reader.cancel().catch(() => {})
    }
  } finally {
    clearTimeout(timer)
    signal.removeEventListener('abort', abort)
  }
}
