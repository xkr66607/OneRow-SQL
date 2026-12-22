import { addDays, day, sentences } from './model.ts'
import { sameRecallText } from './notation.ts'
import type { Retrieval, Pin, Project } from './studio.ts'
import { createProject } from './studio.ts'
export type Word = { begin: number; end: number }
const filler =
  /^(因为|因此|就是|而且|如果|以下|只有|例如|一下|需要|能够|可以|表示|称为|定义|the|are|of|and|that|with|when|for|this|from|to|is|in|an|or|it|as|by)$/i
// Course and lesson IDs share the same restricted alphabet as the offline directory.
export function lessonFor(topic: string) {
  const m = /^course:([a-z0-9][a-z0-9.-]{0,60})~([a-z0-9][a-z0-9.-]{0,60})$/.exec(topic)
  return m ? { course: m[1], lesson: m[2] } : null
}
export function sameTopic(a: string, b: string) {
  const course = lessonFor(a)?.course
  return course ? course === lessonFor(b)?.course : a === b
}
// Selection offsets are checked against this exact block, including repeated words.
export type ExcerptFocus = Word & { source: string }
export type LineFocus = { segment: number; word?: Word; spansLines: boolean }
export function selectionInBlock(root: HTMLElement, source: string, selection: Selection | null) {
  if (!selection || selection.isCollapsed || selection.rangeCount !== 1) return
  const range = selection.getRangeAt(0)
  const lines = Array.from(root.children)
  if (lines.map((node) => node.textContent).join('\n') !== source) return
  function offset(node: Node, index: number) {
    if (node === root) {
      if (index === root.childNodes.length) return source.length
      node = root.childNodes[index]
      index = 0
    }
    let start = 0
    for (const line of lines) {
      if (line.contains(node)) {
        const before = document.createRange()
        before.selectNodeContents(line)
        before.setEnd(node, index)
        return start + before.toString().length
      }
      start += (line.textContent?.length ?? 0) + 1
    }
  }
  const begin = offset(range.startContainer, range.startOffset)
  const end = offset(range.endContainer, range.endOffset)
  if (begin == null || end == null || begin >= end || !source.slice(begin, end).trim()) return
  return { begin, end, source }
}
export function selectedWord(text: string, start: number, finish: number): Word | undefined {
  if (!Number.isInteger(start) || !Number.isInteger(finish) || start < 0 || finish > text.length || start >= finish) return
  const slice = text.slice(start, finish)
  const value = slice.trim()
  if (!value || value.length > 120 || value.length >= text.trim().length ||
      /[\uD800-\uDFFF]/u.test(value) || !/[\p{L}\p{N}\p{S}]/u.test(value)) return
  const begin = start + slice.length - slice.trimStart().length
  return { begin, end: begin + value.length }
}
export function pinpoint(text: string, selection?: ExcerptFocus): LineFocus | undefined {
  if (!selection || selection.source !== text) return
  const { begin, end } = selection
  if (begin < 0 || end > text.length || end <= begin) return
  const raw = text.slice(begin, end)
  const start = begin + raw.length - raw.trimStart().length
  const finish = begin + raw.trimEnd().length
  if (start >= finish) return
  let cursor = 0
  for (const [segment, line] of sentences(text).entries()) {
    const base = text.indexOf(line.text, cursor)
    if (base < 0) return
    cursor = base + line.text.length
    if (start >= base && start < cursor)
      return {
        segment,
        spansLines: finish > cursor,
        word: selectedWord(line.text, start - base, finish - base),
      }
  }
}
export function terms(text: string): Word[] {
  const list: Word[] = []
  const seen = new Set<string>()
  let structured = false
  function keep(start: number, raw: string) {
    if (
      !raw ||
      filler.test(raw) ||
      (structured && /^(?:考察|考虑|根据|已知|求|计算|记|Σ[₀-₉ₙₖ]*|[a-zA-Z0-9])$/u.test(raw)) ||
      seen.has(raw) ||
      raw.length >= text.trim().length ||
      raw.length > 120
    )
      return
    seen.add(raw)
    list.push({ begin: start, end: start + raw.length })
  }
  // Keep the exponent or entire factor intact instead of suggesting isolated digits from it.
  const exponent = /\^\(([−+\-]?[A-Za-z0-9][A-Za-z0-9.+₀πβθ−\/\-]{1,15})\)/gu
  for (const m of text.matchAll(exponent)) keep(m.index + 2, m[1])
  const factor = /(?:[eA-Za-z]|\([−+\-]?[0-9]{1,3}\))\^\([−+\-]?[A-Za-z0-9][A-Za-z0-9.+₀πβθ−\/\-]{0,15}\)|√(?:[A-Za-z0-9]+|\([A-Za-z0-9+−\-]{1,16}\))|[A-Za-z0-9]+[⁰¹²³⁴⁵⁶⁷⁸⁹]+|[A-Za-z]+[₀-₉]+[A-Za-z0-9₀-₉]*/gu
  for (const m of text.matchAll(factor)) keep(m.index, m[0])
  structured = list.length > 0
  // Offer a complete defined term before narrower word boundaries. Offsets remain UTF-16.
  const subject =
    /(?:^|[，,；;。]\s*)[“《「‘]?([\p{L}\d·-]{2,20}?)[”》」’]?\s*(?:是指|就是|是|指的是|指|定义为|称为|等于|[：:＝=])/gu
  for (const m of text.matchAll(subject)) keep(m.index! + m[0].indexOf(m[1]), m[1])
  // Keep whole operands ahead of short tokens such as “单位” in “单位边际贡献＝单价－单位变动成本”.
  const operand =
    /(?:等于|加上|减去|乘以|除以|[＝=×÷＋﹢+－−*/-])\s*([\p{L}\d·]{1,20}?)(?=\s*(?:$|加上|减去|乘以|除以|[，,；;。!！？?＝=×÷＋﹢+－−*/-]))/gu
  for (const m of text.matchAll(operand)) keep(m.index! + m[0].length - m[1].length, m[1])
  if ('Segmenter' in Intl) {
    const parts = new Intl.Segmenter('zh', { granularity: 'word' }).segment(text)
    for (const part of parts)
      if (part.isWordLike && (part.segment.length > 1 || /\d/.test(part.segment)))
        keep(part.index, part.segment)
  }
  for (const match of text.matchAll(/[a-zA-Z0-9]+|[\p{Script=Han}]{1,3}/gu))
    keep(match.index!, match[0])
  return list.slice(0, 16)
}
export function ordered(text: string): Word[] {
  const items = Array.from(text.matchAll(/[^、,，→；;。!！?？\n]+/g))
  if (items.length !== 3) return []
  // A list of three alternatives is not necessarily a sequence.
  const prefix = /^.*?(?:依次(?:为|是|经过|包括)?|(?:顺序|步骤|流程|次序)\s*[为是:：])[：:\s]*/
  const numbered = /^(?:第[一二三123](?:步|项)?|[①②③])[\s:：.．]*/
  if (!prefix.test(items[0][0]) && (text.match(/→/g)?.length ?? 0) !== 2 &&
      !items.every((x, i) => {
        const label = x[0].trim().match(numbered)?.[0] ?? ''
        return ['一二三', '123', '①②③'].some((ids) => label.includes(ids[i]))
      })) return []
  const words = items.map((x, i) => {
    let term = x[0].trim()
    if (!i) term = term.replace(prefix, '')
    term = term.replace(numbered, '').trim()
    const begin = x.index! + x[0].lastIndexOf(term)
    return { begin, end: begin + term.length }
  })
  return words.every((t) => t.end - t.begin > 0 && t.end - t.begin <= 24) &&
    new Set(words.map((t) => text.slice(t.begin, t.end))).size === 3
    ? words
    : []
}
export function beginRetrieval(
  pin: Pin,
  topic: string,
  words: Word[],
  mode: Retrieval['mode'] = 'cloze',
): Project {
  const p = createProject('memory', '主动回忆 · 第 ' + (pin.segment + 1) + ' 句', topic, pin)
  return {
    ...p,
    retrieval: {
      cues: words.map((x) => ({ ...x, due: '' })),
      mode,
      active: 0,
      typed: '',
      hint: false,
      revealed: false,
      log: [],
    },
  }
}
export function answerOf(text: string, r: Retrieval) {
  const t = r.cues[r.active]
  return t && t.end <= text.length ? text.slice(t.begin, t.end) : ''
}
export function masked(text: string, r: Retrieval) {
  const answer = answerOf(text, r)
  if (!answer) return ''
  const shown = r.hint && Array.from(answer).length > 1 ? Array.from(answer)[0] + '…' : '______'
  return text.split(answer).join('〔' + shown + '〕')
}
export function checkWord(text: string, r: Retrieval, now = Date.now()): Retrieval {
  const answer = answerOf(text, r)
  if (!answer || r.revealed) return r
  const right = !!r.typed.trim() && sameRecallText(answer, r.typed)
  const event = { at: now, index: r.active, mode: r.mode, help: r.hint, right }
  const today = day(now)
  const previous = r.log.find((x) => x.index === r.active)
  const delayed = previous && day(previous.at) < today
  const cues = r.cues.map((word, i) => {
    if (i !== r.active) return word
    const due =
      right && !r.hint
        ? word.due > today
          ? word.due
          : addDays(today, delayed ? 3 : 1)
        : word.due && word.due <= today
          ? word.due
          : today
    return { ...word, due }
  })
  return { ...r, cues, typed: '', revealed: true, log: [event, ...r.log].slice(0, 600) }
}
export function retryWord(r: Retrieval, index = r.active): Retrieval {
  if (!r.cues[index]) return r
  return { ...r, active: index, revealed: false, typed: '', hint: false }
}
// Count unassisted correct recalls by the immediately preceding attempt on the same cue.
// The log is newest-first. A different cue, clock rollback or missing history cannot prove a later day.
export function recallRepeats(r: Retrieval) {
  const last = new Map<number, string>()
  let same = 0
  let later = 0
  for (let i = r.log.length - 1; i >= 0; i--) {
    const event = r.log[i]
    const old = last.get(event.index)
    const current = day(event.at)
    if (old && event.right && !event.help) {
      if (current === old) same++
      else if (current > old) later++
    }
    last.set(event.index, current)
  }
  return same || later ? '未用提示写对的记录中，同日重答 ' + same + ' 次，跨日首答 ' + later + ' 次。' : ''
}
export function needPractice(r: Retrieval) {
  return r.cues.flatMap((_, i) => {
    const last = r.log.find((t) => t.index === i)
    return last && (!last.right || last.help) ? [i] : []
  })
}
export function dueIndex(r: Retrieval, now = day()) {
  let next = -1
  for (const [i, w] of r.cues.entries()) {
    if (!w.due || w.due > now) continue
    if (next < 0 || w.due < r.cues[next].due) next = i
  }
  return next
}
// Keep the last result when reloading today's feedback. Explicit practice and a new day hide it.
export function onOpen(r: Retrieval, review = false, today = day()): Retrieval {
  const index = dueIndex(r, today)
  if (!r.revealed || index < 0 || (!review && day(r.log[0].at) >= today)) return r
  return retryWord(r, index)
}
