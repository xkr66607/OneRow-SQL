import { lookup, type Project, type Round } from './studio.ts'
import type { Entry, Library } from './model.ts'
import type { Link, Work } from './trail.ts'
import { hasNoise, rehearsalFor } from './rehearsal.ts'

// A chosen pair keeps its positions on re-entry. A new recording after a requested
// retake replaces only the right side of the comparison, never the saved audio.
export function practicePair(p: Project) {
  const r = p.rehearsal
  const i = p.rounds.findIndex((x) => x.id === r?.a),
    j = p.rounds.findIndex((x) => x.id === r?.b)
  if (i < 0 || j <= i) return { first: 0, last: p.rounds.length - 1 }
  return { first: i, last: r?.stage === 'align' ? j : p.rounds.length - 1 }
}
export type PracticeFacts = {
  first: number
  last: number
  target: '停顿' | '语速' | '节奏'
  aided: boolean
  noise: boolean
  outside: boolean
  slow: boolean
  local: boolean
  mismatch: boolean
  retake: boolean
  noisyVersions: number
  parts: number
}
const containsNoise = (row: Round) => !!(row.uncertain || row.noise?.length)
const pattern = /^(慢练 0\.75× · )?片段 · /
const partial = (row: Round) => pattern.test(row.condition.trim())
const same = (text: string) => text.trim().replace(/\s+/gu, ' ')
const audio = (e?: Entry) => (e?.media?.kind === 'audio' ? e.media : undefined)
export function ownPractice(e?: Entry) {
  const m = audio(e)
  return !!(
    m &&
    e?.course === '实践训练' &&
    e.kind === 'audio' &&
    !e.lecture &&
    !e.phone &&
    !e.ink &&
    !e.film &&
    !e.local &&
    !e.archived &&
    !e.verify &&
    !e.attempts.at(-1)?.dispute &&
    !e.upstream?.length &&
    !e.restoredFrom &&
    m.end > 0 &&
    m.at === 0 &&
    /^练习-[0-9a-f]{8}\.(webm|m4a|ogg)$/.test(m.name)
  )
}
export function voiceProject(p: Project, entries: Entry[]) {
  return (
    p.kind === 'skill' &&
    (p.topic === '精听跟读' || !!p.rehearsal || p.rounds.some((x) => audio(lookup(entries, x.ref))))
  )
}
export function practiceFacts(p: Project, d: Library): PracticeFacts | undefined {
  if (p.kind !== 'skill' || p.archived || p.needsCheck) return
  const { first, last } = practicePair(p)
  const a = p.rounds[first],
    b = p.rounds[last]
  if (!a || !b || a === b || !a.ref || !b.ref || a.ref.id === b.ref.id) return
  const left = lookup(d.entries, a.ref),
    right = lookup(d.entries, b.ref)
  if (
    !ownPractice(left) ||
    !ownPractice(right) ||
    d.blocked.includes(a.ref.id) ||
    d.blocked.includes(b.ref.id)
  )
    return
  const x = audio(left)!,
    y = audio(right)!
  if (x.id === y.id) return
  const r = rehearsalFor(p, a, b, x.at, y.at)
  const length = Math.min(r.duration * 1000, x.end, y.end)
  const marked = (row: Round, from: number, total: number) => {
    const start = Math.max(0, Math.min(from, total - length))
    return hasNoise(row, { start, end: start + length })
  }
  const noise = marked(a, r.fromA, x.end) || marked(b, r.fromB, y.end)
  const local = partial(a) || partial(b)
  const slow = !!r.slow || [a, b].some((x) => x.condition.trim().startsWith('慢练'))
  const mismatch =
    !a.condition.trim() || same(a.condition) !== same(b.condition) || !!a.help !== !!b.help
  const audioRows = p.rounds.filter((x) => ownPractice(lookup(d.entries, x.ref)))
  const between = p.rounds
    .slice(first, last)
    .some((x) => partial(x) && ownPractice(lookup(d.entries, x.ref)))
  return {
    first: first + 1,
    last: last + 1,
    target: r.target,
    aided: !!(a.help || b.help),
    noise,
    outside: !noise && (containsNoise(a) || containsNoise(b)),
    slow,
    local,
    mismatch,
    retake: between && same(b.condition) === '原速 · 同一句' && !containsNoise(b) && !partial(b),
    noisyVersions: audioRows.filter(containsNoise).length,
    parts: audioRows.filter(partial).length,
  }
}

export function practiceSummary(f: PracticeFacts) {
  const lines = [
    '第 ' + f.first + '、' + f.last + ' 版 · ' + f.target + ' · 本人自评',
    f.noise
      ? '所选片段有干扰，不可评'
      : f.outside
        ? '其他时段有干扰，不评整段'
        : '所选片段未标噪声',
    f.slow
      ? '含慢练或慢放，不作原速评价'
      : f.local
        ? '只练局部，不代替整段'
        : f.mismatch
          ? '条件或帮助程度不同，不比较表现'
          : '同条件记录，不推断进步',
    f.retake ? '按原速条件重录过整句，实际速度由本人核实' : '',
    '含干扰 ' + f.noisyVersions + ' 版，局部重录 ' + f.parts + ' 版',
  ]
  return lines.filter(Boolean).join('。') + '。'
}
// Public output is a fixed vocabulary only. Do not export goal, captions,
// recording IDs, review, project titles, student-supplied condition or times.
export function publicPractice(f: PracticeFacts) {
  return [
    '两版个人练习 · 仅自评',
    f.noise ? '噪声段不可评' : f.outside ? '不评整段' : '',
    f.slow ? '慢练不计原速' : f.local ? '局部练习' : f.mismatch ? '条件不同' : '',
    f.retake ? '已按原速条件重录，速度未核验' : '',
  ]
    .filter(Boolean)
    .join(' · ')
}
const ownerRole = '本人录制两版并分段对照。'
export const practiceTitle = '两版个人练习'
export function editablePractice(w: Work) {
  return (
    !w.revoked &&
    !w.imported &&
    w.role === ownerRole &&
    w.title === practiceTitle &&
    /^[0-9]{4} [春秋]季$/.test(w.term) &&
    /^表达训练 · (停顿|语速|节奏)$/.test(w.skill) &&
    !w.by &&
    /^第 [0-9]+、[0-9]+ 版 · (停顿|语速|节奏) · 本人自评。/.test(w.review)
  )
}
export function practiceWork(
  link: Link,
  prior: Work | undefined,
  help: Work['help'],
  now = Date.now(),
): Work {
  const f = link.practice
  if (
    !f ||
    link.ref.kind !== '项目' ||
    (prior && (!editablePractice(prior) || prior.ref?.id !== link.ref.id))
  )
    throw Error('请先在成长档案核对旧记录。')
  if (
    !['独立完成', '有提示', '借助 AI', '同伴协作'].includes(help) ||
    (f.aided && help === '独立完成')
  )
    throw Error('请核对两版练习是否有帮助。')
  const at = new Date(now),
    m = at.getMonth() + 1
  return {
    id: prior?.id ?? crypto.randomUUID(),
    ref: link.ref,
    title: practiceTitle,
    skill: '表达训练 · ' + f.target,
    term:
      prior?.term ??
      String(at.getFullYear() - (m < 2 ? 1 : 0)) + (m >= 2 && m <= 7 ? ' 春季' : ' 秋季'),
    role: ownerRole,
    review: practiceSummary(f),
    by: '',
    help,
    at: prior?.at ?? now,
    updated: Math.max(now, prior ? prior.updated + 1 : 0),
    imported: false,
    revoked: false,
    retained: false,
  }
}
