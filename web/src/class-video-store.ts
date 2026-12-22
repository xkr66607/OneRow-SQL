import { generationOf, localScope, onSpaceExit } from './local-space.ts'
import { classSchema, type ClassVideo, type VideoPart } from './class-video-core.ts'

// Separate, origin- and deployment-scoped local archive. No recording or
// thumbnail gets included in a normal notebook export or account sync.
let pending: Promise<IDBDatabase> | undefined
onSpaceExit(() => {
  void pending?.then(db => db.close(), () => {})
  pending = undefined
})
const journal = 'sessions'
const media = 'segments'
const frames = 'frames'
const tables = [journal, media, frames]
const conflict = '另一窗口修改了录像，请重新打开。'
function database() {
  if (pending) return pending
  const stamp = generationOf()
  pending = new Promise<IDBDatabase>((resolve, reject) => {
    const request = indexedDB.open('shiwen-camera-v1:' + localScope(), 1)
    request.onupgradeneeded = () => tables.forEach((name) => request.result.createObjectStore(name))
    request.onerror = () => reject(request.error)
    request.onblocked = () => reject(Error('请先关闭其他录像页。'))
    request.onsuccess = () => {
      request.result.onversionchange = () => {
        request.result.close()
        if (stamp === generationOf()) pending = undefined
      }
      resolve(request.result)
    }
  })
  pending.catch(() => {
    if (stamp === generationOf()) pending = undefined
  })
  return pending
}
function request<T>(r: IDBRequest<T>) {
  return new Promise<T>((resolve, reject) => {
    r.onsuccess = () => resolve(r.result)
    r.onerror = () => reject(r.error)
  })
}
export async function listClassVideos(): Promise<ClassVideo[]> {
  const db = await database()
  const rows = await request(db.transaction(journal).objectStore(journal).getAll())
  return rows.map((v) => classSchema.parse(v)).sort((a, b) => b.created - a.created)
}
export async function readClassVideo(id: string) {
  const db = await database()
  return classSchema.parse(await request(db.transaction(journal).objectStore(journal).get(id)))
}
async function atomic(
  id: string | undefined,
  action: (tx: IDBTransaction, old?: ClassVideo) => void,
) {
  const db = await database()
  return new Promise<void>((resolve, reject) => {
    const tx = db.transaction(tables, 'readwrite')
    tx.oncomplete = () => resolve()
    tx.onabort = () => reject(tx.error || Error(conflict))
    const run = (raw?: unknown) => {
      try {
        action(tx, raw ? classSchema.parse(raw) : undefined)
      } catch (err) {
        tx.abort()
        reject(err)
      }
    }
    if (!id) run()
    else {
      const r = tx.objectStore(journal).get(id)
      r.onsuccess = () => run(r.result)
    }
  })
}
type SaveData = {
  chunk?: { part: string; index: number; bytes: Blob }
  frame?: { point: string; bytes: Blob }
  dropFrame?: string
}
export async function saveVideo(base: ClassVideo, data: SaveData = {}): Promise<ClassVideo> {
  const next = classSchema.parse({ ...base, rev: base.rev + 1 })
  await withEditLock(() =>
    atomic(base.id, (tx, old) => {
      if ((old?.rev ?? 0) !== base.rev) throw Error(conflict)
      const { chunk, frame, dropFrame } = data
      if (chunk) tx.objectStore(media).add(chunk.bytes, [next.id, chunk.part, chunk.index])
      if (frame) tx.objectStore(frames).put(frame.bytes, [next.id, frame.point])
      if (dropFrame) tx.objectStore(frames).delete([next.id, dropFrame])
      tx.objectStore(journal).put(next, next.id)
    }),
  )
  return next
}
export async function loadFrame(id: string, point: string): Promise<Blob | undefined> {
  const db = await database()
  const f = await request(db.transaction(frames).objectStore(frames).get([id, point]))
  return f instanceof Blob ? f : undefined
}
export async function loadPart(id: string, part: VideoPart): Promise<Blob> {
  const db = await database()
  const range = IDBKeyRange.bound([id, part.id, 0], [id, part.id, Number.MAX_SAFE_INTEGER])
  const all = await request(db.transaction(media).objectStore(media).getAll(range))
  // Blob composition references the stored chunks, avoiding a single large
  // ArrayBuffer for the entire class.
  const blob = new Blob(all, { type: part.mime })
  if (!part.chunks || part.chunks !== all.length || blob.size !== part.bytes)
    throw Error('录像片段不完整，仍可校对标记与画面。')
  return blob
}

// Web Locks prevent a second tab from clearing an active recorder. Revision
// checks also protect browsers without Locks from resurrecting a deleted row.
let recording = false
const lockKey = () => 'shiwen-camera:' + localScope()
export async function lockRecorder() {
  if (recording) throw Error('先结束正在录制的课堂。')
  recording = true
  if (!navigator.locks)
    return () => {
      recording = false
    }
  return new Promise<() => void>((ok, no) => {
    navigator.locks
      .request(lockKey(), { ifAvailable: true }, async (lock) => {
        if (!lock) throw Error('已有其他窗口正在录制。')
        await new Promise<void>((release) =>
          ok(() => {
            recording = false
            release()
          }),
        )
      })
      .catch((error) => {
        recording = false
        no(error)
      })
  })
}
// A second window must not advance an unfinished session's revision while
// its owner is preparing or writing a new part. Finished lectures remain editable.
export async function editVideo(base: ClassVideo, data: SaveData = {}, finish = false) {
  if (base.done) return saveVideo(base, data)
  const release = await lockRecorder()
  try {
    return await saveVideo(finish ? { ...base, done: true } : base, data)
  } finally {
    release()
  }
}

// A stale confirmation must never erase a newer recording or its current notes.
// Reserve this separate lock while the notebook and the video store are updated.
function withEditLock(write: () => Promise<void>) {
  return navigator.locks ? navigator.locks.request(lockKey() + ':write', write) : write()
}
export async function deleteClassVideos(
  row?: ClassVideo,
  reviewed?: ClassVideo[],
  removeNotes?: () => Promise<void>,
) {
  const release = await lockRecorder()
  try {
    await withEditLock(async () => {
      const current = await listClassVideos()
      const expected = row ? [row] : (reviewed ?? current)
      const versions = new Map(current.map((v) => [v.id, v.rev]))
      if (
        (!row && current.length !== expected.length) ||
        expected.some((v) => versions.get(v.id) !== v.rev)
      )
        throw Error(conflict)
      await removeNotes?.()
      // Recheck revisions in the deletion transaction for browsers without Web Locks.
      await atomic(undefined, (tx) => {
        const sessions = tx.objectStore(journal)
        if (!row) {
          const count = sessions.count()
          count.onsuccess = () => {
            if (count.result !== expected.length) tx.abort()
          }
        }
        for (const target of expected) {
          const check = sessions.get(target.id)
          check.onsuccess = () => {
            if (check.result?.rev !== target.rev) {
              tx.abort()
              return
            }
            sessions.delete(target.id)
            for (const table of [media, frames])
              tx.objectStore(table).delete(IDBKeyRange.bound([target.id], [target.id, []]))
          }
        }
      })
    })
  } finally {
    release()
  }
}
