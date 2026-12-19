import { retire } from './recall.ts'
import { filmId } from './film.ts'
import { fresh, stateSchema, type Library, type Entry } from './model.ts'

const scope = typeof location === 'undefined' ? 'test' : new URL('./', location.href).pathname
export function revisionChannel() {
  try {
    return typeof BroadcastChannel !== 'undefined'
      ? new BroadcastChannel('shiwen-revision:' + scope)
      : null
  } catch {
    return null
  }
}
const dbName = 'shiwen-1:' + scope
let pending: Promise<IDBDatabase> | undefined
function request<T>(r: IDBRequest<T>) {
  return new Promise<T>((yes, no) => {
    r.onsuccess = () => yes(r.result)
    r.onerror = () => no(r.error)
  })
}
function db() {
  return (pending ??= new Promise<IDBDatabase>((yes, no) => {
    const start = indexedDB.open(dbName, 1)
    start.onupgradeneeded = () => {
      start.result.createObjectStore('state')
      start.result.createObjectStore('media')
    }
    start.onerror = () => {
      pending = undefined
      no(start.error)
    }
    start.onblocked = () => no(Error('另一个窗口正在占用资料库，请关闭后重试。'))
    start.onsuccess = () => {
      start.result.onversionchange = () => {
        start.result.close()
        pending = undefined
      }
      yes(start.result)
    }
  }))
}
export async function load() {
  const stored = await request((await db()).transaction('state').objectStore('state').get('data'))
  return stored === undefined ? fresh() : stateSchema.parse(stored)
}
export async function media(id: string): Promise<Blob> {
  const file = await request((await db()).transaction('media').objectStore('media').get(id))
  if (!(file instanceof Blob)) throw Error('找不到附件。你仍能查看已保存的文字。')
  return file
}
export function idsOf(records: Entry[]) {
  return new Set(records.flatMap((e) => (e.media ? [e.media.id] : [])))
}
export type Uploads = Map<string, Blob>
export class Conflict extends Error {}
export async function commit(prev: Library, updated: Library, files: Uploads = new Map()) {
  const prior = new Map(prev.entries.map((e) => [e.id, e]))
  const saved = stateSchema.parse({
    ...updated,
    entries: updated.entries.map((e) => retire(prior.get(e.id), e)),
    rev: prev.rev + 1,
  })
  const before = idsOf(prev.entries),
    after = idsOf(saved.entries)
  prev.films.list.filter((v) => v.cached).forEach((v) => before.add(filmId(v.id)))
  saved.films.list.filter((v) => v.cached).forEach((v) => after.add(filmId(v.id)))
  for (const id of after)
    if (!before.has(id) && !files.has(id)) throw Error('缺少原件，资料没有写入。')
  const connection = await db()
  return new Promise<Library>((yes, no) => {
    const tx = connection.transaction(['state', 'media'], 'readwrite')
    const table = tx.objectStore('state'),
      blobs = tx.objectStore('media')
    const old = table.get('data')
    old.onsuccess = () => {
      if ((old.result?.rev ?? 0) !== prev.rev) {
        tx.abort()
        no(new Conflict('另一窗口改动了资料。已保留本页输入，请核对后重试。'))
        return
      }
      try {
        for (const [id, blob] of files) if (after.has(id) && !before.has(id)) blobs.add(blob, id)
        for (const id of before) if (!after.has(id)) blobs.delete(id)
        table.put(saved, 'data')
      } catch (err) {
        tx.abort()
        no(err)
      }
    }
    tx.oncomplete = () => {
      yes(saved)
      const bc = revisionChannel()
      bc?.postMessage(saved.rev)
      bc?.close()
    }
    tx.onabort = () => no(tx.error || Error('写入失败，请检查浏览器可用空间。'))
  })
}
