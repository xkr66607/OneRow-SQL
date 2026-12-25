import { blankScratch, retiredScratch, scratch, scratchKey, type Scratch } from './step-scratch.ts'
import { emptyMemory, memoryState, pruneMemory, type Memory } from './companion.ts'
import { retire } from './recall.ts'
import { reconcileDesk } from './learning-desk.ts'
import { retainPrivateCopies } from './lineage.ts'
import { filmId } from './film.ts'
import { answerPhotoIds, photoKey } from './answer-evidence.ts'
import { fresh, stateSchema, type Library, type Entry } from './model.ts'

import { workbookSchema,emptyWorkbook } from './workbook.ts'
import { deviceScope, inAccountSpace, generationOf, localScope, onSpaceExit } from './local-space.ts'
export function revisionChannel() {
  try {
    return typeof BroadcastChannel !== 'undefined'
      ? new BroadcastChannel('shiwen-revision:' + localScope())
      : null
  } catch {
    return null
  }
}
let pending: Promise<IDBDatabase> | undefined
onSpaceExit(() => {
  void pending?.then(db => db.close(), () => {})
  pending = undefined
})
function request<T>(r: IDBRequest<T>) {
  return new Promise<T>((yes, no) => {
    r.onsuccess = () => yes(r.result)
    r.onerror = () => no(r.error)
  })
}
function db() {
  return (pending ??= new Promise<IDBDatabase>((yes, no) => {
    const stamp = generationOf()
    const start = indexedDB.open('shiwen-1:' + localScope(), 1)
    start.onupgradeneeded = () => {
      start.result.createObjectStore('state')
      start.result.createObjectStore('media')
    }
    start.onerror = () => {
      if (stamp === generationOf()) pending = undefined
      no(start.error)
    }
    start.onblocked = () => no(Error('另一个窗口正在占用资料库，请关闭后重试。'))
    start.onsuccess = () => {
      start.result.onversionchange = () => {
        start.result.close()
        if (stamp === generationOf()) pending = undefined
      }
      yes(start.result)
    }
  }))
}
export async function load() {
  const stored = await request((await db()).transaction('state').objectStore('state').get('data'))
  if (stored === undefined) return fresh()
  const state = stateSchema.parse(stored)
  return reconcileDesk({ ...state, entries: retainPrivateCopies(state.entries) })
}
// Only called by the signed-in learner after choosing to preview device courses.
// Do not switch or reuse the current account's database handle.
export async function deviceCourses(){
  const stamp = generationOf()
  if (!inAccountSpace()) throw Error('请先打开独立账号库。')
  const handle=await new Promise<IDBDatabase|null>((yes,no)=>{
    const start=indexedDB.open('shiwen-1:'+deviceScope(),1)
    start.onupgradeneeded=()=>{start.transaction?.abort();yes(null)}
    start.onerror=()=>no(start.error)
    start.onblocked=()=>no(Error('本机库正在更新，请稍后再试。'))
    start.onsuccess=()=>yes(start.result)
  })
  if(!handle)return emptyWorkbook()
  try {
    const state=await request(handle.transaction('state').objectStore('state').get('data'))
    if(stamp!==generationOf())throw Error('学习库已切换。')
    return state?.workbook ? workbookSchema.parse(state.workbook) : emptyWorkbook()
  }finally{handle.close()}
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
  const stamp = generationOf()
  const prior = new Map(prev.entries.map((e) => [e.id, e]))
  const saved = reconcileDesk(stateSchema.parse({
    ...updated,
    entries: retainPrivateCopies(updated.entries).map((e) => retire(prior.get(e.id), e)),
    rev: prev.rev + 1,
  }))
  const before = idsOf(prev.entries),
    after = idsOf(saved.entries)
  // Separate names prevent a note or restored attachment from addressing an answer photo.
  for (const e of prev.entries) for (const id of answerPhotoIds(e)) before.add(photoKey(id))
  for (const e of saved.entries) for (const id of answerPhotoIds(e)) after.add(photoKey(id))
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
        for (const id of retiredScratch(prev.entries, saved.entries)) table.delete(id)
        retireReminders(table, prev, saved)
        table.put(saved, 'data')
      } catch (err) {
        tx.abort()
        no(err)
      }
    }
    tx.oncomplete = () => {
      yes(saved)
      if (stamp !== generationOf()) return
      if (typeof window !== 'undefined') changedHere()
      const bc = revisionChannel()
      bc?.postMessage(saved.rev)
      bc?.close()
    }
    tx.onabort = () => no(tx.error || Error('写入失败，请检查浏览器可用空间。'))
  })
}

// This device-only store is outside the exported/synchronised data record. Drop
// a reminder in the same transaction that invalidates the underlying material.
const memoryKey = 'companion.v1'
function retireReminders(table: IDBObjectStore, prev: Library, next: Library) {
  const read = table.get(memoryKey)
  read.onsuccess = () => {
    if (read.result === undefined) return
    const checked = memoryState.safeParse(read.result)
    if (!checked.success) {
      table.delete(memoryKey)
      return
    }
    const active = pruneMemory(checked.data, prev, next)
    if (active !== checked.data) table.put(active, memoryKey)
  }
}
export function memoryChannel() {
  try {
    return typeof BroadcastChannel === 'undefined'
      ? null
      : new BroadcastChannel('shiwen-memory:' + localScope())
  } catch {
    return null
  }
}
export async function deviceMemory(update?: { prior: number; rev: number; value: Memory }) {
  const database = await db()
  return new Promise<Memory>((resolve, reject) => {
    const tx = database.transaction('state', update ? 'readwrite' : 'readonly')
    const store = tx.objectStore('state')
    const read = store.get(memoryKey)
    let value = emptyMemory()
    read.onsuccess = () => {
      try {
        value = memoryState.parse(read.result ?? emptyMemory())
        if (!update) return
        const data = store.get('data')
        data.onsuccess = () => {
          try {
            if ((data.result?.rev ?? 0) !== update.rev || value.stamp !== update.prior)
              throw new Conflict('资料或记忆已更新，请重新核对后再保存。')
            const lib: Library = data.result ?? fresh()
            const proposed = memoryState.parse({ ...update.value, stamp: value.stamp + 1 })
            if (pruneMemory(proposed, lib, lib) !== proposed)
              throw new Conflict('这处资料已不再可用。')
            value = proposed
            store.put(value, memoryKey)
          } catch (err) {
            tx.abort()
            reject(err)
          }
        }
      } catch {
        tx.abort()
        reject(Error('本机记忆无法读取，已暂停使用。'))
      }
    }
    tx.oncomplete = () => {
      if (update) {
        window.dispatchEvent(new Event('companion-change'))
        const bc = memoryChannel()
        bc?.postMessage(value.stamp)
        bc?.close()
      }
      resolve(value)
    }
    tx.onabort = () => reject(tx.error ?? Error('本机记忆更新失败。'))
  })
}

// A draft has its own optimistic write stamp. The first write verifies that
// the question is still open. Subsequent writes only read the short draft.
// Deleting or pausing the question removes that stamp in the same transaction.
export async function stepScratch(entry: string, at: number, key: string, proposed?: Scratch) {
  if (!key.startsWith('step/')) throw Error('这道题尚未打开。')
  const connection = await db()
  return new Promise<Scratch>((resolve, reject) => {
    const tx = connection.transaction('state', proposed ? 'readwrite' : 'readonly')
    const table = tx.objectStore('state')
    const existing = table.get(key)
    let result: Scratch
    function changed() {
      reject(new Conflict('题目或草稿在别处改过，已保留本页输入。'))
      tx.abort()
    }
    function apply(stored: Scratch) {
      result = stored
      if (!proposed) return
      if (proposed.stamp !== stored.stamp) return changed()
      result = { ...proposed, stamp: crypto.randomUUID() }
      const next = scratch.safeParse(result)
      if (!next.success) return changed()
      table.put(next.data, key)
    }
    existing.onsuccess = () => {
      if (existing.result !== undefined) {
        const stored = scratch.safeParse(existing.result)
        return stored.success ? apply(stored.data) : changed()
      }
      const current = table.get('data')
      current.onsuccess = () => {
        const e = (current.result as Library | undefined)?.entries.find((x) => x.id === entry)
        const matches = e?.chat.filter((c) => c.at === at) ?? []
        if (!e || matches.length !== 1 || scratchKey(e, matches[0]) !== key) return changed()
        apply(blankScratch())
      }
    }
    tx.oncomplete = () => resolve(result)
    tx.onabort = () => reject(tx.error ?? Error('本机草稿没有保存。'))
  })
}

// Sync metadata has its own key, outside backup/export. The encrypted checkpoint
// and its monotonically increasing revision are shared by tabs of this install.
export type ReplicaMark = { owner: string; rev: number; box: string; serial: number }
export async function libraryMark(
  owner: string,
  write?: { prior: number; rev: number; box: string },
) {
  const database = await db()
  return new Promise<ReplicaMark>((resolve, reject) => {
    const tx = database.transaction('state', 'readwrite'),
      table = tx.objectStore('state')
    const read = table.get('library.mark')
    let value: ReplicaMark
    read.onsuccess = () => {
      value = read.result ?? { owner, rev: 0, box: '', serial: 0 }
      if (value.owner !== owner) {
        tx.abort()
        reject(Error('当前本机学习库已绑定其他账号。请切换回原账号，或用独立浏览器配置学习。'))
        return
      }
      if (write) {
        if (value.serial !== write.prior || value.rev > write.rev) {
          tx.abort()
          reject(new Conflict('另一个窗口已处理同步。正在重新核对。'))
          return
        }
        value = { owner, rev: write.rev, box: write.box, serial: value.serial + 1 }
      }
      if (write || !read.result) table.put(value, 'library.mark')
    }
    tx.oncomplete = () => resolve(value)
    tx.onabort = () => reject(Error('无法写入本地同步状态，请检查空间。'))
  })
}
export const changedHere = () => window.dispatchEvent(new Event('shiwen-study-edited'))
