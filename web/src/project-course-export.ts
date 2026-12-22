import { strToU8, zipSync } from 'fflate'
import { written, type Handin } from './project-course.ts'

// Material export is opt-in, one submission at a time. Only constant entry names are used.
// Keep the original table as text. Never open spreadsheet formulas or execute student input.
export function projectZip(work: Handin) {
  const entries: Record<string, Uint8Array> = { '学习记录.txt': strToU8(written(work)) }
  if (work.source) entries['交卷原表.txt'] = strToU8(work.source.raw)
  work.previews?.forEach((preview, i) => {
    const prefix = 'data:image/jpeg;base64,'
    if (!preview.startsWith(prefix)) throw Error('无法读取交卷图。')
    entries['照片' + (i + 1) + '.jpg'] = Uint8Array.from(atob(preview.slice(prefix.length)), (c) =>
      c.charCodeAt(0),
    )
  })
  return new Uint8Array(zipSync(entries, { level: 0 }))
}
