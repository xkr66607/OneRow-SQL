import { captionBody, outdated, shifted, type Film, type Cue } from './film.ts'

const wording = (c: Cue) => captionBody(c).replace(/\n+/g, '\n').trim()
const timeKey = (c: Cue) => c.start + ':' + c.end
const fullKey = (c: Cue) => timeKey(c) + ' ' + wording(c)
function single(rows: Cue[], key: (c: Cue) => string) {
  const map = new Map<string, Cue | null>()
  for (const c of rows) {
    const k = key(c)
    map.set(k, map.has(k) ? null : c)
  }
  return map
}

// Transcript files have no authority to name a project. Only the prior track of this film can link one.
export function reviewCaptions(f: Film, proposed: Cue[]) {
  const old = shifted(f)
  function match(key: (c: Cue) => string) {
    const before = single(old, key),
      after = single(proposed, key)
    return (x: Cue) => (after.get(key(x)) === x ? (before.get(key(x)) ?? undefined) : undefined)
  }
  const exact = match(fullKey),
    words = match(wording),
    times = match(timeKey)
  const links = new Set(f.cues.flatMap((c) => (c.shadow ? [c.shadow.project] : [])))
  const prior = proposed.map((next) => {
    const same = exact(next)
    if (same) return same
    const a = words(next),
      b = times(next)
    return a && b && a !== b ? undefined : (a ?? b)
  })
  const used = new Map<Cue, number>()
  for (const c of prior) if (c) used.set(c, (used.get(c) ?? 0) + 1)
  let pending = 0,
    kept = 0
  const cues = proposed.map((next, i): Cue => {
    const previous = prior[i]
    const clean: Cue = {
      start: next.start,
      end: next.end,
      text: next.text,
      translation: next.translation,
      source: next.source,
      corrected: next.corrected,
    }
    if (!previous || used.get(previous) !== 1) return clean
    const same = wording(previous) === wording(next)
    if (same && previous.corrected) {
      clean.text = previous.text
      clean.translation = previous.translation
      clean.corrected = true
    }
    const shadow = previous.shadow
    if (!shadow || !links.delete(shadow.project)) return clean
    clean.shadow = {
      ...shadow,
      pending: shadow.pending || !same || timeKey(previous) !== timeKey(next),
    }
    if (outdated(clean)) pending++
    else kept++
    return clean
  })
  const detached = links.size
  const note =
    kept + pending + detached
      ? '跟读保留 ' +
        kept +
        ' 处，待回听核对 ' +
        pending +
        ' 处，未能唯一对齐 ' +
        detached +
        ' 处。未对齐的入口将断开，本人录音仍在原练习中。'
      : ''
  return { cues, kept, pending, detached, note }
}
