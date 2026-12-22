import { captionBody, type Film, type Span } from './film.ts'

export type FilmHit = Span & { kind: string; line: string }
function excerpt(value: string, start: number, length: number) {
  const a = Math.max(0, start - 12),
    b = Math.min(value.length, start + length + 24)
  return (a ? '…' : '') + value.slice(a, b).replace(/\s+/g, ' ') + (b < value.length ? '…' : '')
}
// Times returned here are playback times. Notebook bookmarks already use media time.
export function findFilmHits(f: Film, raw: string, limit = 4) {
  const word = raw.trim().toLowerCase()
  const hits: FilmHit[] = []
  if (!word) return hits
  function capture(text: string, kind: string, start: number, end: number) {
    if (start >= end || start < 0 || end > f.duration) return
    const index = text.toLowerCase().indexOf(word)
    if (index >= 0) hits.push({ kind, start, end, line: excerpt(text, index, word.length) })
  }
  for (const c of f.cues) {
    capture(
      captionBody(c),
      c.corrected ? '已校对字幕' : '待核对字幕',
      Math.max(0, c.start + f.shift),
      Math.min(f.duration, c.end + f.shift),
    )
    if (hits.length >= limit) break
  }
  let notes = 0
  for (const n of f.notes) {
    const count = hits.length
    capture(n.note + ' ' + n.question, '片段笔记', n.start, n.end)
    if (hits.length > count && ++notes >= limit) break
  }
  return hits.sort((a, b) => a.start - b.start).slice(0, limit)
}
export function jumpToHit(f: Film, hit: FilmHit): Film {
  if (hit.start < 0 || hit.end <= hit.start || hit.end > f.duration)
    throw Error('此片段已失效，请重新查找。')
  return {
    ...f,
    pos: hit.start,
    window: { start: hit.start, end: hit.end },
    pause: true,
    loop: false,
    updated: Math.max(Date.now(), f.updated + 1),
  }
}
