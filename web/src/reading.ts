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
  return {
    rounds: [...p.rounds, ...rows],
    focus: rows.at(-1)!.id,
    excerpt: emptyClip(),
    preview: pins,
  }
}
// Pairwise decisions are reversible. Rebuild only the automatic groups from live references.
// A manual source name never changes here, and a withdrawn article cannot bridge two groups.
export function originMap(p: Project, entries: Entry[]) {
  const rows = p.rounds.filter((r) =>
    (!r.family.trim() || r.family.startsWith('学生确认同源 · ')) && r.ref && lookup(entries, r.ref),
  )
  const leader = new Map(rows.map((r, i) => [r.id, i]))
  const edges = (p.comparisons ?? []).filter(
    (c) => c.ids.length === 2 && c.ids[0] !== c.ids[1] && c.ids.every((id) => leader.has(id)),
  )
  for (const edge of edges) {
    if (edge.source !== 'same') continue
    const a = leader.get(edge.ids[0])!, b = leader.get(edge.ids[1])!
    if (a === b) continue
    for (const [id, i] of leader) if (i === Math.max(a, b)) leader.set(id, Math.min(a, b))
  }
  const contested = new Set<number>()
  for (const edge of edges) {
    if (edge.source !== 'different') continue
    const a = leader.get(edge.ids[0])!
    if (a === leader.get(edge.ids[1])) contested.add(a)
  }
  const sizes = new Map<number, number>()
  for (const i of leader.values()) sizes.set(i, (sizes.get(i) ?? 0) + 1)
  const names = new Map<string, string>(), conflicts = new Set<string>()
  for (const [id, i] of leader) {
    if (contested.has(i)) conflicts.add(id)
    const label = contested.has(i) || sizes.get(i) === 1 ? '' : '学生确认同源 · ' + rows[i].id.slice(0, 8)
    names.set(id, label)
  }
  return { names, conflicts }
}
export function sourceGroups(p: Project, entries: Entry[]) {
  const { names } = originMap(p, entries)
  const groups = new Map<string, { family: string; rows: number[]; uncertain: boolean }>()
  for (const [i, r] of p.rounds.entries()) {
    const unavailable = !!r.ref && !lookup(entries, r.ref)
    const known = names.get(r.id) ?? r.family.trim()
    const name = unavailable ? '引用暂停' : known || '上游待查'
    const key = !known || unavailable ? '@' + r.id : 's' + sourceTag(name)
    const g = groups.get(key) ?? {
      family: name,
      rows: [],
      uncertain: unavailable || !known,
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
      initial(r.name.trim() || '未命名原文 ' + (pins.length + 1), {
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
