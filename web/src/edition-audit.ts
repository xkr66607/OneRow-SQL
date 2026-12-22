import { checkEdition, heading, type Edition, type Spot, type Volume } from './edition.ts'

type Label = { i: number; file: number; print: number }
type Gap = { left: Label; right: Label; shortBy: number }

// A file page can be blank or an image. Only compare explicit printed page
// labels at a page edge. A date or an isolated equation number is not a label.
function pageLabel(text: string) {
  const m =
    /^(?:第\s*(\d{1,5})\s*页(?:\s*[/，,]?\s*共\s*\d{1,5}\s*页)?|page\s*(\d{1,5})(?:\s*(?:of|\/)\s*\d{1,5})?)$/iu.exec(
      text.trim(),
    )
  const n = m ? Number(m[1] ?? m[2]) : 0
  return n > 0 ? n : undefined
}

export function pageClues(e: Edition) {
  let previous: Label | undefined
  let labels = 0
  const gaps: Gap[] = []
  for (let i = 0; i < e.lines.length;) {
    const file = e.lines[i].p
    const start = i++
    while (i < e.lines.length && e.lines[i].p === file) i++
    const a = pageLabel(e.lines[start].t),
      b = pageLabel(e.lines[i - 1].t)
    if (a && b && a !== b) {
      previous = undefined
      continue
    }
    const print = a ?? b
    if (!print) continue
    const next = { file, print, i: a ? start : i - 1 }
    labels++
    if (previous && file > previous.file) {
      const shortBy = print - previous.print - (file - previous.file)
      if (shortBy > 0) gaps.push({ left: previous, right: next, shortBy })
    }
    previous = next
  }
  return { labels, gaps }
}

const canonical = (s: string) => s.normalize('NFC').trim().replace(/\s+/gu, ' ')
export function chapterDifferences(e: Edition, other?: Edition) {
  const repeats = new Map<string, number>()
  if (other)
    other.lines.forEach((x, i) => {
      const text = canonical(x.t)
      if (!repeats.has(text)) repeats.set(text, i)
    })
  const samples = new Set(checkEdition(e).examples)
  return e.heads.map(({ i, h }, n) => {
    const end = e.heads[n + 1]?.i ?? e.lines.length
    const same: { here: number; there: number }[] = []
    const examples: number[] = []
    for (let j = i; j < end; j++) {
      const text = canonical(e.lines[j].t)
      const match = repeats.get(text)
      if (samples.has(j)) {
        if (other && match === undefined) examples.push(j)
      } else if (match !== undefined && text.length >= 8 && text !== h) {
        same.push({ here: j, there: match })
      }
    }
    return { i, h, end, same, examples }
  })
}

export const sectionId = (s: Spot) => s.v + '/' + s.i
export function alterSelection(
  b: Volume,
  key: 'readSections' | 'readingList',
  s: Spot,
  use: boolean,
): Volume {
  const source = b.editions[s.v]
  if (!source?.lines[s.i] || heading(source, s.i).i !== s.i)
    throw Error('章节已变化，请回原件核对。')
  const prior = b[key] ?? []
  const rest = prior.filter((x) => sectionId(x) !== sectionId(s))
  if (use && key === 'readingList' && rest.length >= 200)
    throw Error('已选 200 节，请先移除已读章节。')
  if (use === (rest.length !== prior.length)) return b
  return { ...b, [key]: use ? [...rest, s] : rest }
}
