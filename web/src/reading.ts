import { initial, sentences, type Entry } from './model.ts'
import { anchor, draft, lookup, type Pin, type Project, type Round } from './studio.ts'

export const emptyClip = () => ({
  left: null as Pin | null,
  right: null as Pin | null,
  family: '',
  kind: '待核对',
})
export const sourceTag = (s: string) =>
  s.trim().normalize('NFKC').toLowerCase().replace(/\s+/g, ' ')
export function sameLine(a: Pin | null, b: Pin | null) {
  return (
    !!a &&
    !!b &&
    !a.detached &&
    !b.detached &&
    a.id === b.id &&
    a.version === b.version &&
    a.revision === b.revision &&
    a.segment === b.segment
  )
}
export function cited(entries: Entry[], pin: Pin | null) {
  const e = lookup(entries, pin)
  return e && pin ? sentences(e.text)[pin.segment]?.text : undefined
}
export function focusOf(p: Project) {
  return p.rounds.find((x) => x.id === p.focus) ?? p.rounds.at(-1)
}
export function collectPair(p: Project, items: Entry[], now = Date.now()): Partial<Project> {
  const c = p.excerpt
  if (!c?.left || !c.family.trim()) throw Error('请圈一句话并标明上游出处。')
  if (!p.goal.trim()) throw Error('请先写下这两篇材料要回答的问题。')
  if (c.right && c.left.id === c.right.id) throw Error('要比较两份来源，请在不同的材料中各选一句。')
  const pins = c.right ? [c.left, c.right] : [c.left]
  if (pins.some((t) => !cited(items, t))) throw Error('原件已变更，请重新关联可用的新版本。')
  if (p.rounds.length + pins.length > 150) throw Error('这份项目已满，请另建一份研究。')
  if (p.rounds.some((row) => pins.some((pin) => sameLine(row.ref, pin))))
    throw Error('这句已在证据表中。可直接编辑已有材料。')
  const rows: Round[] = pins.map((ref, i) => ({
    ...draft(),
    at: now + i,
    ref,
    family: c.family.trim(),
    extent: pins.length === 2 ? '转述' : c.kind,
    stance: '待判断',
  }))
  return { rounds: [...p.rounds, ...rows], focus: rows[0].id, excerpt: emptyClip() }
}
export function sourceGroups(p: Project, entries: Entry[]) {
  const groups = new Map<string, { family: string; rows: number[]; uncertain: boolean }>()
  for (const [i, r] of p.rounds.entries()) {
    const unavailable = !!r.ref && !lookup(entries, r.ref)
    const name = unavailable ? '引用暂停' : r.family.trim() || '上游待查'
    const key = !r.family.trim() || unavailable ? '@' + r.id : 's' + sourceTag(name)
    const g = groups.get(key) ?? {
      family: name,
      rows: [],
      uncertain: unavailable || !r.family.trim(),
    }
    g.rows.push(i)
    groups.set(key, g)
  }
  return [...groups.values()]
}
export function addTexts(
  p: Project,
  rows: { name: string; text: string; id: string }[],
  entries: Entry[],
) {
  const pins: Pin[] = [...(p.sources ?? [])],
    added: Entry[] = []
  for (const r of rows) {
    if (!r.id && !r.text.trim()) continue
    const clean = r.text.trim()
    if (!r.id && (clean.length > 50000 || !sentences(clean).length || clean.includes('\0')))
      throw Error('请选择 5 万字以内、包含正文的 UTF-8 文本。')
    const saved = entries.find((e) => e.id === r.id)
    if (
      r.id &&
      (!saved || saved.local || saved.archived || saved.verify || !sentences(saved.text).length)
    )
      throw Error('所选资料已变化，重新选择后继续。')
    const e =
      saved ??
      initial(r.name.trim() || clean.slice(0, 26), {
        sourceName: r.name.trim() || '对读原文',
        text: clean,
        course: '研读材料',
      })
    if (
      !saved &&
      [...entries, ...added].some(
        (x) => !x.local && !x.archived && !x.verify && x.text.trim() === clean,
      )
    )
      throw Error('同一份正文只需导入一次。有相同内容时，请选资料库中的原件。')
    if (pins.some((t) => sameLine(t, anchor(e)))) throw Error('这份原文已在对读区。')
    if (!saved) added.push(e)
    pins.push(anchor(e))
  }
  if (pins.length === (p.sources ?? []).length || pins.length > 12)
    throw Error('请放入 1 到 2 份原文，最多保留 12 份。')
  return { pins, added }
}
