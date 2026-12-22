import { initial, recordSchema, type Entry, type Library } from './model.ts'
import { hasAnswerPhoto } from './answer-evidence.ts'
import { parentIds } from './lineage.ts'
import { subjects, chapterId } from './hand.ts'
import { locator } from './edition.ts'
import type { Clash } from './replica.ts'

export type RelayForm = { quote: string; question: string; course: string; page: string }
const marker = /^纸面接力 · 第 ([1-9][0-9]{0,4}) 页$/
export const relayPage = (e: Entry) => Number(marker.exec(e.sourceName)?.[1] ?? 0)
const caption = (page: number) => '纸面接力 · 第 ' + page + ' 页'
const norm = (s: string) => s.normalize('NFC').trim().replace(/\s+/gu, ' ')
export function reviewRelay(form: RelayForm) {
  const page = form.page.trim(),
    quote = norm(form.quote),
    question = norm(form.question)
  const course = norm(form.course) || '我的学习'
  if (
    !/^[1-9][0-9]{0,4}$/.test(page) ||
    !quote ||
    !question ||
    quote.length > 280 ||
    question.length > 160 ||
    course.length > 36
  )
    throw Error('请填写 1 至 99999 的页码、一处原句和具体问题。')
  return { quote, question, course, page }
}
export function relayOpen(e: Entry) {
  return (
    !!relayPage(e) &&
    e.kind === 'note' &&
    !e.local &&
    !e.archived &&
    !e.verify &&
    !e.draft &&
    !e.attempts.at(-1)?.dispute &&
    !e.media &&
    !e.ink &&
    !e.film &&
    !e.lecture &&
    !e.phone &&
    !e.inkReturn &&
    !parentIds(e).size &&
    !hasAnswerPhoto(e)
  )
}

function sameTopic(e: Entry, f: RelayForm) {
  return (
    relayPage(e) === Number(f.page) && norm(e.course) === f.course && norm(e.prompt) === f.question
  )
}

export function addRelay(d: Library, form: RelayForm) {
  const f = reviewRelay(form)
  const prior = d.entries.find((e) => sameTopic(e, f))
  if (prior) {
    if (!relayOpen(prior) || d.blocked.includes(prior.id))
      throw Error('同页的问题已有受限记录。请先核对原记录。')
    if (norm(prior.text) !== f.quote)
      throw Error('同页的问题已有不同原句。请先在原记录核对，或给新问题换个名称。')
    return { lib: d, id: prior.id, reused: true }
  }
  const e = initial(f.question, {
    course: f.course,
    text: f.quote,
    sourceName: caption(Number(f.page)),
  })
  return { lib: { ...d, entries: [e, ...d.entries], resume: e.id }, id: e.id, reused: false }
}

export function mayRevise(d: Library, e: Entry) {
  return (
    relayOpen(e) &&
    !e.term &&
    !e.hint &&
    !e.attempts.length &&
    !e.transfer &&
    !e.chat.length &&
    !e.permit &&
    !e.revisions.length &&
    !d.blocked.includes(e.id) &&
    !d.entries.some((x) => parentIds(x).has(e.id))
  )
}
export function reviseRelay(d: Library, e: Entry, quote: string, page: string) {
  const f = reviewRelay({ quote, page, course: e.course, question: e.prompt })
  const old = d.entries.find((x) => x.id === e.id)
  if (!old || old.updated !== e.updated || old.version !== e.version || !mayRevise(d, old))
    throw Error('原句已变更或用于练习，请先检查记录。')
  if (d.entries.some((x) => x.id !== e.id && sameTopic(x, f)))
    throw Error('这一页已有同名问题，请检查原记录。')
  const label = caption(Number(f.page))
  if (old.text === f.quote && label === old.sourceName) return d
  const item = {
    ...old,
    text: f.quote,
    sourceName: label,
    version: old.version + 1,
    sourceRevision: (old.sourceRevision ?? 1) + 1,
    updated: Math.max(Date.now(), old.updated + 1),
  }
  return { ...d, entries: d.entries.map((x) => (x.id === item.id ? item : x)) }
}

export type RelayHit = {
  kind: 'volume' | 'public'
  id: string
  title: string
  location: string
  v: number
  i: number
  edited: number
  excerpt: string
  page: number
  stamp: string
}
export function findRelayLines(d: Library, e: Entry, query: string, byPage = false) {
  if (!relayOpen(e) || d.blocked.includes(e.id)) return []
  const hits: RelayHit[] = []
  const needle = norm(query)
  if (!byPage && (!needle || needle.length > 280)) return hits
  const target = relayPage(e)
  const limit = 12
  if (!byPage) {
    const unavailable = new Set(
      d.hand.papers.flatMap((p) => (p.finished ? [] : p.rows.map((r) => chapterId(r.id)))),
    )
    for (const book of subjects) {
      for (const c of book.chapters) {
        if (unavailable.has(c.id)) continue
        const lines = [c.idea, c.rule, c.example, c.trap]
        const i = lines.findIndex((t) => norm(t).includes(needle))
        if (i < 0 && !norm(c.topic).includes(needle)) continue
        const line = Math.max(0, i)
        const part = ['要点', '公式与方法', '例题', '常见误区'][line]
        hits.push({
          kind: 'public',
          id: c.id,
          title: book.name,
          location: c.topic + ' · ' + part,
          v: 0,
          i: line,
          edited: 0,
          excerpt: lines[line],
          page: 0,
          stamp: '已核对讲义《' + c.topic + '》的' + part + '。',
        })
        if (hits.length >= 4) break
      }
      if (hits.length >= 4) break
    }
  }
  for (const b of d.volumes.list) {
    if (b.lock || d.volumes.removed.includes(b.id)) continue
    for (const [v, edition] of b.editions.entries()) {
      let count = 0
      for (let i = 0; i < edition.lines.length; i++) {
        const row = edition.lines[i],
          page = row.p + edition.offset
        if (
          byPage
            ? target !== page || (edition.lines.at(-1)?.p === 1 && edition.offset === 0)
            : !norm(row.t).includes(needle)
        )
          continue
        const label = page > 0 ? '第 ' + page + ' 页' : '前置页'
        hits.push({
          kind: 'volume',
          id: b.id,
          title: b.title,
          location: locator(b, { v, i }),
          v,
          i,
          edited: b.updated,
          excerpt: row.t,
          page,
          stamp: '已核对本机课件' + label + '的第 ' + (i + 1) + ' 句。',
        })
        if (hits.length >= limit) return hits
        if (byPage || ++count >= 3) break
      }
    }
  }
  return hits
}
export function relayHitOpen(d: Library, e: Entry, h: RelayHit) {
  const owner = d.entries.find((x) => x.id === e.id)
  if (
    !owner ||
    !relayOpen(owner) ||
    owner.version !== e.version ||
    owner.text !== e.text ||
    owner.sourceName !== e.sourceName ||
    d.blocked.includes(owner.id)
  )
    return false
  if (h.kind === 'public')
    return !d.hand.papers.some((p) => !p.finished && p.rows.some((r) => chapterId(r.id) === h.id))
  const b = d.volumes.list.find((x) => x.id === h.id)
  return (
    !!b &&
    !b.lock &&
    !d.volumes.removed.includes(b.id) &&
    b.updated === h.edited &&
    b.editions[h.v]?.lines[h.i]?.t === h.excerpt
  )
}

export const joinRelayNotes = (a: string, b: string) => {
  if (a === b || !b.trim()) return a
  if (!a.trim()) return b
  // Show both versions of a changed line. Never choose which wording is right.
  const known = new Set(a.split('\n').map((x) => x.trim()))
  const rest = b.split('\n').filter((x) => x.trim() && !known.has(x.trim()))
  return rest.length ? [a, ...rest].join('\n') : a
}

export function otherRelayNote(e: Entry, c: Clash) {
  if (!relayOpen(e) || c.id !== 'n/' + e.id || !c.here || !c.there) return null
  try {
    const a = recordSchema.parse(JSON.parse(c.here)),
      b = recordSchema.parse(JSON.parse(c.there))
    const same = (x: Entry) => JSON.stringify({ ...x, note: '', updated: 0 })
    if (
      a.id !== e.id ||
      !relayOpen(a) ||
      !relayOpen(b) ||
      a.note !== e.note ||
      same(a) !== same(b) ||
      same(recordSchema.parse(e)) !== same(a) ||
      !a.note.trim() ||
      !b.note.trim() ||
      a.note.length > 8000 ||
      b.note.length > 8000
    )
      return null
    return b.note
  } catch {
    return null
  }
}
