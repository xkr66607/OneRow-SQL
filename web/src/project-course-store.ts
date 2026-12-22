import type { Library } from './project-course.ts'

type Entry = {
  key: CryptoKey
  iv: Uint8Array<ArrayBuffer>
  bytes: ArrayBuffer
  revision: string
}
export type DeviceBook = { library: Library; revision: string; owner: string }
import { localScope } from './local-space.ts'
const utf8 = new TextEncoder()
export const changedBook = '另一页已修改、删除或切换了作业，请重新打开。'
export function localDb() {
  if (!globalThis.crypto?.subtle || !globalThis.indexedDB)
    throw Error('请在本机或 HTTPS 环境启用 IndexedDB 和 Web Crypto，作业须加密保存。')
  return new Promise<IDBDatabase>((resolve, reject) => {
    const request = indexedDB.open('shiwen-projects-1:' + localScope(), 1)
    request.onupgradeneeded = () => request.result.createObjectStore('private')
    request.onblocked = () => reject(Error('请关闭其他旧版页面后重试。'))
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(Error('浏览器无法打开本机作业库。'))
  })
}
const id = (owner: string) =>
  crypto.subtle.digest('SHA-256', utf8.encode('device-project:' + owner))
export async function openBook(owner: string): Promise<DeviceBook> {
  const db = await localDb()
  try {
    const name = await id(owner)
    const entry = await new Promise<Entry | undefined>((resolve, reject) => {
      const t = db.transaction('private')
      const req = t.objectStore('private').get(name)
      t.oncomplete = () => resolve(req.result)
      t.onabort = () => reject(Error('未能读取作业。'))
    })
    if (!entry) return { library: {}, revision: '', owner }
    const text = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: entry.iv, additionalData: name },
      entry.key,
      entry.bytes,
    )
    return {
      library: JSON.parse(new TextDecoder().decode(text)),
      revision: entry.revision,
      owner,
    }
  } finally {
    db.close()
  }
}
export async function saveBook(
  book: DeviceBook,
  library: Library,
  active: () => string,
): Promise<DeviceBook> {
  const { owner } = book
  if (active() !== owner) throw Error(changedBook)
  const db = await localDb()
  try {
    const name = await id(owner)
    const revision = Object.keys(library).some((k) => library[k as keyof Library])
      ? crypto.randomUUID()
      : ''
    const data = utf8.encode(JSON.stringify(library))
    if (data.byteLength > 8 * 1024 * 1024) throw Error('作业超过 8 MB。请先另存成果并清理旧课。')
    let entry: Entry | undefined
    if (revision) {
      const key = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, [
        'encrypt',
        'decrypt',
      ])
      const iv = crypto.getRandomValues(new Uint8Array(12))
      const bytes = await crypto.subtle.encrypt(
        { name: 'AES-GCM', iv, additionalData: name },
        key,
        data,
      )
      entry = { key, iv, bytes, revision }
    }
    return await new Promise((resolve, reject) => {
      const t = db.transaction('private', 'readwrite')
      const store = t.objectStore('private')
      const req = store.get(name)
      let conflict = false
      req.onsuccess = () => {
        if ((req.result?.revision || '') !== book.revision || active() !== owner) {
          conflict = true
          t.abort()
          return
        }
        if (entry) store.put(entry, name)
        else store.delete(name)
      }
      t.oncomplete = () => resolve({ library, revision, owner })
      t.onabort = () => reject(Error(conflict ? changedBook : '写入失败。请检查浏览器存储空间。'))
    })
  } finally {
    db.close()
  }
}
// Accept only ordinary raster files. Re-render to strip metadata and constrain local storage.
export async function photoFrame(file: File) {
  if (!/^image\/(jpeg|png|webp)$/.test(file.type) || file.size > 16 * 1024 * 1024)
    throw Error('请选择 16 MB 内的 JPG、PNG 或 WebP 照片。')
  const bmp = await createImageBitmap(file).catch(() => {
    throw Error('无法解码照片。请换用 JPG、PNG 或 WebP。')
  })
  try {
    const scale = Math.min(1, 1024 / Math.max(bmp.width, bmp.height))
    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(bmp.width * scale))
    canvas.height = Math.max(1, Math.round(bmp.height * scale))
    const ctx = canvas.getContext('2d', { willReadFrequently: true })!
    ctx.fillStyle = '#fff'
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(bmp, 0, 0, canvas.width, canvas.height)
    const jpeg = canvas.toDataURL('image/jpeg', 0.88)
    if (!jpeg.startsWith('data:image/jpeg;base64,')) throw Error('浏览器无法保存本机预览。')
    const sample = document.createElement('canvas')
    sample.width = sample.height = 24
    const small = sample.getContext('2d')!
    small.drawImage(canvas, 0, 0, 24, 24)
    const rgb = small.getImageData(0, 0, 24, 24).data
    const luma = Array.from({ length: 24 * 24 }, (_, i) =>
      Math.round((299 * rgb[i * 4] + 587 * rgb[i * 4 + 1] + 114 * rgb[i * 4 + 2]) / 1000),
    )
    const ratio = Math.min(1, 264 / Math.max(canvas.width, canvas.height))
    sample.width = Math.max(1, Math.round(canvas.width * ratio))
    sample.height = Math.max(1, Math.round(canvas.height * ratio))
    small.drawImage(canvas, 0, 0, sample.width, sample.height)
    const mini = sample.toDataURL('image/jpeg', 0.8)
    return { jpeg, mini, luma, x: -1, y: -1 }
  } finally {
    bmp.close()
  }
}
