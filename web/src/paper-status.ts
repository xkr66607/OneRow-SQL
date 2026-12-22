// Only public DOI metadata reaches this boundary. No local source text or author list.
export const crossrefRoot = 'https://api.crossref.org/works/'
export const statusDay = 86400000
export const statusBytes = 1024 * 1024
export const projectScope = '@project'
export const statusLimit = 8
export const formatIssue = '元数据不完整、格式不符或无法核对，原记录保留。'
export const missingIssue = 'Crossref 未找到该记录，无法判断是否有变化。'
export const rateIssue = '来源限流或拒绝访问，请稍后再查。'
export const timeoutIssue = '网络、超时或来源暂不可用，无法判断是否有变化。'
export const sizeIssue = '元数据超过 1 MiB，未接收。'
export const wrongIdentity = '返回的 DOI 与预览不符，已拒绝整条记录。'

export type PaperChange = {
  direction: 'updated-by' | 'update-to'
  doi: string
  type: string
  source: string
  date: string
}
export type StatusFacts = {
  doi: string
  title: string
  published: string
  indexed: number
  changes: PaperChange[]
}
export type StatusCopy = StatusFacts & { received: number; source: 'api' | 'file'; older: boolean }
export type StatusTrack = {
  doi: string
  row: string
  edition: string
  daily: boolean
  attempt: number
  success: number
  issue: string
  copies: StatusCopy[]
  chosen: number
  decided: number
}
export type StatusScope = { row: string; edition: string; label: string }
export const blankTrack = (doi: string, row: string, edition: string): StatusTrack => ({
  doi,
  row,
  edition,
  daily: false,
  attempt: 0,
  success: 0,
  issue: '',
  copies: [],
  chosen: 0,
  decided: 0,
})
export const activeTrack = (r: StatusTrack, scopes: StatusScope[]) =>
  scopes.some((s) => s.row === r.row && s.edition === r.edition)
export const sameTrack = (a: StatusTrack, b: StatusTrack) =>
  a.doi === b.doi && a.row === b.row && a.edition === b.edition
export const trackKey = (a: StatusTrack) => JSON.stringify([a.doi, a.row, a.edition])
export function doiName(value: string) {
  const d = value.trim().replace(/^(?:doi:\s*|https:\/\/doi\.org\/)/i, '')
  return /^10\.\d{4,9}\/[A-Za-z0-9][A-Za-z0-9._():;\/-]{0,179}$/.test(d) &&
    !d.split('/').some((p) => !p || p === '.' || p === '..')
    ? d.toLowerCase()
    : ''
}
export function crossrefUrl(doi: string) {
  const d = doiName(doi)
  if (!d) throw Error('请填写公开 DOI，例如 10.1021/am300292v。')
  return crossrefRoot + d
}
const kinds: Record<string, string> = {
  retraction: '撤稿',
  partial_retraction: '部分撤稿',
  withdrawal: '撤回',
  correction: '更正',
  erratum: '勘误',
  corrigendum: '更正',
  expression_of_concern: '关注声明',
  clarification: '澄清',
  addendum: '补遗',
  new_version: '新版本',
  new_edition: '新版',
  removal: '移除',
  reinstatement: '恢复声明',
  update: '更新',
}
export const typeText = (s: string) =>
  Object.hasOwn(kinds, s) ? kinds[s] : '其他更新（' + s + '）'
export const sourceText = (s: string) =>
  s === 'publisher' ? '出版方' : s === 'retraction-watch' ? 'Retraction Watch' : '提供方待查'
export const eventText = (e: PaperChange) =>
  (e.direction === 'updated-by' ? '本篇收到' : '本篇发出') + typeText(e.type) + '通知'
export const signal = (copy: StatusCopy) =>
  copy.changes.some(
    (e) =>
      e.direction === 'updated-by' &&
      ['retraction', 'withdrawal', 'partial_retraction', 'removal'].includes(e.type),
  )
export function changeLabel(s: StatusCopy) {
  if (signal(s)) return '有撤稿或撤回相关记录，请暂停采信并核原文'
  if (s.changes.some((x) => x.direction === 'updated-by')) return '有指向本篇的更新，需核对原文'
  if (s.changes.length) return '本篇是更新通知，不能由此判定本篇被撤稿'
  return '本次元数据未列出更新关系，状态仍未知'
}
const bad = (): never => {
  throw Error(formatIssue)
}
function obj(v: unknown): Record<string, unknown> {
  if (v === null || typeof v !== 'object' || Array.isArray(v)) return bad()
  return v as Record<string, unknown>
}
function datePart(v: unknown) {
  if (v == null) return ''
  const date = obj(v),
    parts = date['date-parts']
  if (!Array.isArray(parts) || !Array.isArray(parts[0])) return ''
  const p = parts[0] as unknown[]
  if (p.length !== 3) return ''
  if (p.some((x) => !Number.isInteger(x))) return bad()
  const s = p.map((x, i) => String(x).padStart(i === 0 ? 4 : 2, '0')).join('-')
  if (
    !/^\d{4}-\d{2}-\d{2}$/.test(s) ||
    !Number.isFinite(Date.parse(s)) ||
    new Date(s).toISOString().slice(0, 10) !== s
  )
    return bad()
  return s
}
export function paperFacts(text: string, expected: string): StatusFacts {
  if (new TextEncoder().encode(text).length > statusBytes) throw Error(sizeIssue)
  let raw: unknown
  try {
    raw = JSON.parse(text)
  } catch {
    return bad()
  }
  const envelope = obj(raw)
  if (envelope.status !== 'ok' || envelope['message-type'] !== 'work') return bad()
  const m = obj(envelope.message),
    doi = doiName(expected)
  if (!doi || typeof m.DOI !== 'string' || doiName(m.DOI) !== doi) throw Error(wrongIdentity)
  const index = m.indexed == null ? undefined : obj(m.indexed)['date-time']
  if (
    index != null &&
    (typeof index !== 'string' ||
      !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,3})?Z$/.test(index) ||
      !Number.isFinite(Date.parse(index)) ||
      new Date(index).toISOString().slice(0, 19) !== index.slice(0, 19))
  )
    return bad()
  const found = new Map<string, PaperChange>()
  for (const direction of ['updated-by', 'update-to'] as const) {
    const rows = m[direction] === undefined ? [] : m[direction]
    if (!Array.isArray(rows) || rows.length > 32) return bad()
    for (const item of rows) {
      const r = obj(item),
        other = typeof r.DOI === 'string' ? doiName(r.DOI) : ''
      if (!other || typeof r.type !== 'string' || !/^[-_ A-Za-z]{1,50}$/.test(r.type)) return bad()
      const change = {
        direction,
        doi: other,
        type: r.type.toLowerCase().replace(/[ -]/g, '_'),
        source: r.source === 'publisher' || r.source === 'retraction-watch' ? r.source : 'unknown',
        date: datePart(r.updated),
      }
      found.set(JSON.stringify(change), change)
    }
  }
  const title =
    Array.isArray(m.title) && typeof m.title[0] === 'string'
      ? m.title[0].replace(/\s+/g, ' ').trim().slice(0, 160)
      : ''
  return {
    doi,
    title,
    published: datePart(m.published),
    indexed: typeof index === 'string' ? Date.parse(index) : 0,
    changes: [...found.values()].sort(
      (a, b) =>
        b.date.localeCompare(a.date) || JSON.stringify(a).localeCompare(JSON.stringify(b), 'en'),
    ),
  }
}
export function differing(old: StatusCopy, newer: StatusCopy) {
  const incoming = newer.changes.filter(
    (r) => !old.changes.some((x) => JSON.stringify(r) === JSON.stringify(x)),
  )
  const gone = old.changes.filter(
    (r) => !newer.changes.some((x) => JSON.stringify(r) === JSON.stringify(x)),
  )
  const label = old.published !== newer.published || old.title !== newer.title
  return { incoming, gone, label, changed: !!(incoming.length || gone.length || label) }
}
export function receivedPaper(
  prev: StatusTrack,
  facts: StatusFacts,
  source: 'api' | 'file',
  now: number,
): StatusTrack {
  if (!doiName(prev.doi) || facts.doi !== prev.doi) throw Error(wrongIdentity)
  const latest = prev.copies[0]
  const stamp = Math.max(now, (latest?.received ?? 0) + 1)
  const indexed = Math.max(
    0,
    ...prev.copies.filter((x) => x.source === 'api').map((x) => x.indexed),
  )
  const older = indexed > 0 && (!facts.indexed || facts.indexed < indexed)
  const next: StatusCopy = { ...facts, source, received: stamp, older }
  const repeat =
    latest && latest.source === source && latest.older === older && !differing(latest, next).changed
  if (!repeat && prev.copies.length >= 20) throw Error('已保存 20 个不同版本，请先整理本机历史。')
  const copies = repeat
    ? [{ ...latest, indexed: Math.max(latest.indexed, next.indexed) }, ...prev.copies.slice(1)]
    : [next, ...prev.copies]
  return { ...prev, copies, ...(source === 'api' ? { attempt: now, success: now, issue: '' } : {}) }
}
export const failedPaper = (prev: StatusTrack, issue: string, now: number): StatusTrack => ({
  ...prev,
  attempt: now,
  issue,
})
export function choosePaper(prev: StatusTrack, received: number, now: number): StatusTrack {
  if (!prev.copies.some((x) => x.received === received)) return bad()
  return { ...prev, chosen: received, decided: now }
}
export const duePaper = (r: StatusTrack, at: number) =>
  r.daily && at - r.attempt >= statusDay && r.copies.length < 20
export function statusRisks(r: StatusTrack, now: number): string[] {
  const tips: string[] = [],
    top = r.copies[0],
    basis = r.copies.find((x) => x.received === r.chosen)
  if (r.issue) tips.push('上次核验失败 · ' + r.issue)
  if (!r.success) tips.push('尚无成功的在线核验')
  else if (r.success > now || now - r.success >= statusDay * 2)
    tips.push('在线记录可能过期，请重新核验')
  if (!top) return tips
  if (top.changes.some((x) => x.doi === r.doi))
    tips.push('本篇也列在关联记录中，请核对是否原位修订')
  if (
    top.changes.some((x) => top.changes.some((y) => x.doi === y.doi && x.direction !== y.direction))
  )
    tips.push('同一标识出现在两个方向，关系需另查')
  if (top.source === 'file') tips.push('本机文件未经在线验证，仅供对照')
  if (top.older) tips.push('索引日期倒退或缺失，可能是迟到的旧版')
  const comparison = basis && basis !== top ? basis : r.copies[1]
  if (comparison) {
    const diff = differing(comparison, top)
    if (diff.gone.length) tips.push('有关系不再出现，可能冲突，不代表撤销原通知')
    if (diff.changed && top.indexed === comparison.indexed)
      tips.push('同一索引时间下的记录存在差异')
  }
  if (r.copies.some(signal)) tips.push('历史含撤稿或撤回相关记录，回退不能消除该提示')
  if (r.copies.length >= 20) tips.push('已满 20 版，前台检查已暂停')
  return tips
}
