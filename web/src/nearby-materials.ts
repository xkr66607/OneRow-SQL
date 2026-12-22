import type { Entry } from './model.ts'
import { discover, equalKey } from './recall.ts'

const letters = /[\p{L}\p{N}]/u
type Piece = { original: string; index: number; key: string }
const key = (raw: string) => equalKey(raw).replace(/\s/gu, '')
function windows(s: string) {
  const out = new Set<string>()
  for (let i = 0; i + 4 <= s.length; i++) {
    const span = s.slice(i, i + 4)
    if (letters.test(span)) out.add(span)
  }
  return out
}
function prepare(e: Entry) {
  const text = e.text.slice(0, 3000)
  const parts: Piece[] = (text.match(/[^。！？!?\n]+[。！？!?]?/gu) ?? [])
    .map((t, i) => ({ original: t.trim(), index: i + 1, key: key(t) }))
    .filter((p) => p.key)
  return {
    entry: e,
    grams: windows(key(text)),
    parts,
    keys: new Set(parts.map((p) => p.key)),
    short: e.text.length > text.length,
  }
}
export function nearDocuments(input: Entry[], filter = '') {
  const query = key(filter).toLowerCase()
  // Only ever compare confirmed local originals. Do not infer which version is right.
  const all = input
    .filter(
      (e) =>
        discover(e) &&
        !e.upstream?.length &&
        !e.restoredFrom &&
        !e.phone &&
        e.text.trim().length >= 8 &&
        (!query ||
          key([e.prompt, e.course, ...(e.courseLinks ?? []), e.sourceName].join(' '))
            .toLowerCase()
            .includes(query)),
    )
    .sort((a, b) => b.updated - a.updated)
  const seen = new Set<string>()
  const rows = all
    .slice(0, 48)
    .filter((e) => {
      const k = equalKey(e.text.slice(0, 3000))
      if (seen.has(k)) return false
      seen.add(k)
      return true
    })
    .map(prepare)
  type Candidate = {
    shared: number
    total: number
    both?: Piece
    pair: { entry: Entry; short: boolean; only: Piece[] }[]
  }
  const candidates: Candidate[] = []
  for (let i = 0; i < rows.length; i++)
    for (let j = i + 1; j < rows.length; j++) {
      const a = rows[i],
        b = rows[j]
      const [smaller, larger] = a.grams.size < b.grams.size ? [a, b] : [b, a]
      const total = smaller.grams.size
      let shared = 0
      for (const k of smaller.grams) if (larger.grams.has(k)) shared++
      if (shared < 6 || shared * 100 < total * 36) continue
      const left = a.parts.filter((p) => !b.keys.has(p.key)),
        right = b.parts.filter((p) => !a.keys.has(p.key))
      if (!left.length && !right.length) continue
      const both = a.parts.find((p) => p.key.length >= 6 && b.keys.has(p.key))
      candidates.push({
        shared,
        total,
        both,
        pair: [
          { entry: a.entry, only: left, short: a.short },
          { entry: b.entry, only: right, short: b.short },
        ],
      })
    }
  return {
    count: all.length,
    pairs: candidates.sort(
      (a, b) => b.shared / b.total - a.shared / a.total || b.shared - a.shared,
    ),
  }
}
