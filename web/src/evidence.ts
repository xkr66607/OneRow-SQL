import {
  type Paragraph,
  type EvidenceLink,
  type Citation,
  type Dossier,
  type Draft,
  type Idea,
} from './dossier.ts'
import { inspect, runProblem, stats } from './series.ts'
import { type Project, type Round, lookup } from './studio.ts'
import { cited, sourceTag } from './reading.ts'
import type { Entry } from './model.ts'

export function citation(r: Round): Citation {
  return (
    r.citation ?? {
      title: '',
      author: '',
      year: '',
      page: '',
      sample: '',
      conditions: '',
      scope:
        r.extent === '全文'
          ? '全文'
          : r.extent === '仅摘要'
            ? '仅摘要'
            : r.extent === '实测记录'
              ? '本人实测'
              : '原文片段',
    }
  )
}
export function citationProblem(c: Citation) {
  if (c.sample !== '' && !/^(?:0|[1-9]\d{0,11})$/.test(c.sample))
    return '样本数请填非负整数，未披露请留空。'
  if (c.year !== '' && !/^\d{4}$/.test(c.year)) return '年份请填四位数字，未知请留空。'
  return ''
}
export const link = (r: Round, side: EvidenceLink['side']): EvidenceLink => ({
  row: r.id,
  edition: r.edition ?? r.id,
  side,
})
export function review(r: Round | undefined, entries: Entry[], l?: EvidenceLink) {
  if (!r) return '记录不存在'
  if (r.ref && !cited(entries, r.ref)) return '原件受限、变更或已撤回'
  if (l && ((r.edition ?? r.id) !== l.edition || r.id !== l.row)) return '依据已编辑，请重新核对'
  const c = citation(r)
  if (c.scope === '仅题录') return '仅有题录，不能作为原文'
  if (!r.ref && (!r.body.trim() || c.scope !== '本人实测')) return '未定位原文'
  return citationProblem(c)
}
export function bibliographic(r: Round, idx: number, entries: Entry[]) {
  const m = citation(r)
  const original = lookup(entries, r.ref)
  const name = m.title.trim() || original?.prompt || '题名待补'
  return [
    '[' + (idx + 1) + ']',
    name,
    m.author.trim() || '作者待补',
    m.year || '年份待补',
    m.page.trim() || '页码或位置待补',
    m.scope,
    r.ref ? 'v' + r.ref.version + ' 第 ' + (r.ref.segment + 1) + ' 句' : '个人实测记录',
    r.family.trim() ? '上游 ' + r.family : '上游待查',
    '样本 ' + (m.sample || '未披露'),
  ].join(' · ')
}
export function linksFor(s: Paragraph, d: Dossier) {
  const run = d.runs.find((x) => x.id === s.run)
  return [...s.links, ...(run?.links ?? [])]
}
export function paperReview(p: Project, entries: Entry[], d: Dossier, doc = d.draft) {
  const source = (l: EvidenceLink) => p.rounds.find((r) => r.id === l.row)
  const byPart = doc.paragraphs.map((part, i) => {
    const issues: string[] = [],
      alerts: string[] = []
    const linked = linksFor(part, d)
    const rows = linked.map(source)
    const valid = rows.filter((r, j): r is Round => !!r && !review(r, entries, linked[j]))
    const unique = new Set(valid.map((r) => sourceTag(r.family)).filter(Boolean))
    if (!part.text.trim()) issues.push('正文还空着')
    if (!part.heading.trim()) issues.push('缺段落标题')
    for (const [j, l] of linked.entries()) {
      const r = rows[j]
      const err = review(r, entries, l)
      if (err) {
        issues.push('依据 ' + (r ? p.rounds.indexOf(r) + 1 : '?') + ' · ' + err)
        continue
      }
      if (!r) continue
      const m = citation(r)
      if (
        !m.author.trim() ||
        !m.year ||
        !m.page.trim() ||
        (!m.title.trim() && !lookup(entries, r.ref)?.prompt)
      )
        alerts.push('依据 ' + (p.rounds.indexOf(r) + 1) + ' 的作者、年份、题名或位置待补')
      if (m.scope === '仅摘要') alerts.push('只有摘要，勿推断正文细节')
      if (!r.limit.trim()) alerts.push('补记材料局限')
    }
    const data = d.runs.find((v) => v.id === part.run)
    if (part.run && (!data || runProblem(data))) issues.push('记录缺失或格式不完整')
    if (data && !runProblem(data) && !inspect(data.raw, data.omitted).after.n)
      alerts.push('实测没有有效值，只能讨论失败记录')
    if (!linked.length && !part.run) alerts.push('未附证据，作为本人待证判断列出')
    if (valid.length && unique.size < valid.filter((r) => r.family.trim()).length)
      alerts.push('有同源引用，不能重复计数')
    if (valid.some((r) => !r.family.trim())) alerts.push('上游待查，独立性未核实')
    const opposite =
      linked.some((l) => l.side === '反例') &&
      linked.some((l) => l.side === '支持' || l.side === '部分支持')
    if (opposite && !part.reason.trim()) issues.push('有反例，先说明条件差异或尚未解释之处')
    return {
      issues: [...new Set(issues)],
      alerts: [...new Set(alerts)],
      opposite,
      evidence: unique.size,
      number: i + 1,
      part,
      linked,
      run: data,
    }
  })
  const chars = doc.paragraphs.reduce((a, x) => a + [...x.text.replace(/\s/gu, '')].length, 0)
  const errors: string[] = [],
    alerts: string[] = []
  if (!doc.title.trim()) errors.push('补上作品标题')
  if (!doc.author.trim()) errors.push('补上本人署名')
  if (!doc.paragraphs.length) errors.push('至少写一段')
  if (doc.limit && (!/^[1-9]\d*$/.test(doc.limit) || chars > Number(doc.limit)))
    alerts.push('核对字数上限')
  if (!doc.audience.trim()) alerts.push('未指定听众')
  const blocked = byPart.filter((x) => x.issues.length)
  return {
    byPart,
    chars,
    errors,
    alerts,
    blocked,
    allow: errors.length === 0 && blocked.length === 0,
  }
}
export function publishVersion(
  d: Dossier,
  reason: string,
  draft = d.draft,
  at = Date.now(),
): Dossier {
  if (!draft.title.trim() || !draft.author.trim() || !reason.trim())
    throw Error('请补齐标题、署名和版本说明。')
  if (d.versions.length >= 40) throw Error('已达 40 版。请导出后另建项目。')
  return { ...d, draft, versions: [...d.versions, { reason: reason.trim(), at, draft }] }
}
export function restoreVersion(d: Dossier, i: number, at = Date.now()): Dossier {
  const v = d.versions[i]
  if (!v) throw Error('找不到这版。')
  const current = d.versions.at(-1)?.draft
  const saved =
    JSON.stringify(d.draft) === JSON.stringify(current)
      ? d
      : publishVersion(d, '恢复前的草稿', d.draft, at)
  return publishVersion(saved, '恢复第 ' + (i + 1) + ' 版', v.draft, at + 1)
}
export function diffDraft(a: Draft, b: Draft) {
  const changes: { label: string; before: string; after: string }[] = []
  function diff(label: string, v: string, w: string) {
    if (v !== w) changes.push({ label, before: v, after: w })
  }
  diff('标题', a.title, b.title)
  diff('署名', a.author, b.author)
  diff('听众', a.audience, b.audience)
  diff('要求', a.rubric, b.rubric)
  diff('上限', a.limit, b.limit)
  for (const id of new Set([...a.paragraphs, ...b.paragraphs].map((x) => x.id))) {
    const x = a.paragraphs.find((v) => v.id === id),
      y = b.paragraphs.find((v) => v.id === id)
    const header = (y?.heading || x?.heading || '段落') + ' · '
    diff(header + '标题', x?.heading ?? '', y?.heading ?? '')
    diff(header + '正文', x?.text ?? '', y?.text ?? '')
    diff(header + '讲稿', x?.speak ?? '', y?.speak ?? '')
    diff(header + '条件差异', x?.reason ?? '', y?.reason ?? '')
    const before = a.paragraphs.findIndex((v) => v.id === id) + 1,
      after = b.paragraphs.findIndex((v) => v.id === id) + 1
    diff(header + '位置', before ? String(before) : '无', after ? String(after) : '无')
    if (JSON.stringify(x?.links ?? []) !== JSON.stringify(y?.links ?? []) || x?.run !== y?.run) {
      const desc = (t?: Paragraph) =>
        t
          ? t.links
              .map((l) => l.side + ' · ' + l.row.slice(0, 6) + ' / ' + l.edition.slice(0, 5))
              .concat(t.run ? '数据 ' + t.run.slice(0, 6) : [])
              .join('、')
          : ''
      diff(header + '引用', desc(x), desc(y))
    }
  }
  return changes
}
export function suggestions(part: Paragraph) {
  const rules = [
    ['的的', '的', '重复字'],
    ['通过通过', '通过', '重复短语'],
    ['证明了', '提示了', '判断强度'],
    ['一定会', '可能会', '核对适用条件'],
    ['所以所以', '所以', '重复连接词'],
    ['。。', '。', '重复标点'],
  ]
  return rules
    .filter(([from]) => part.text.includes(from) && !part.ignored.includes(from))
    .map(([from, to, label]) => ({ from, to, label }))
}
export function chooseEdit(x: Paragraph, from: string, accept: boolean): Paragraph {
  const edit = suggestions(x).find((y) => y.from === from)
  if (!edit) return x
  return accept
    ? { ...x, text: x.text.replace(from, edit.to) }
    : { ...x, ignored: [...x.ignored, from] }
}
export function ideaProblem(x: Idea) {
  if (!x.author.trim() || !x.angle.trim() || !x.reason.trim())
    return '补上作者、方向和这次判断的理由。'
  if (x.status === '选为课题' && (!x.difference.trim() || !x.measure.trim() || !x.counter.trim()))
    return '先写下差异假设、反例和最小可观察结果。'
  return ''
}
export function questions(part: Paragraph, role: string) {
  const name = part.heading || '本段'
  return role === '方法评委'
    ? '“' + name + '”的样本从哪里来？排除哪一组后结论会改变？'
    : role === '跨专业同学'
      ? '不用专业术语，怎样用一个反例说清“' + name + '”的边界？'
      : '“' + name + '”中哪条证据最薄弱？拿不到这份资料时，下一步怎么验证？'
}
export function preview(p: Project, entries: Entry[], d: Dossier, only?: readonly string[]) {
  const all = d.draft.paragraphs
  const paragraphs = only ? all.filter((x) => only.includes(x.id)) : all
  if (p.archived || p.kind !== 'research' || (only && only.length !== paragraphs.length))
    throw Error('稿件或选区已变化，请重新选择。')
  const check = paperReview(p, entries, d, { ...d.draft, paragraphs })
  if (!check.allow) throw Error('请处理标出的段落后再导出。')
  const used = new Set<string>()
  const sheets = check.byPart.map(({ part, linked, run, alerts }) => {
    const number = all.indexOf(part) + 1
    const refs = [
      ...new Set(
        linked.map((l) => {
          const r = p.rounds.find((t) => t.id === l.row)!
          used.add(r.id)
          return '[' + (p.rounds.indexOf(r) + 1) + '] ' + l.side + ' · ' + citation(r).scope
        }),
      ),
    ]
    const data = run ? stats(run) : []
    return {
      number,
      title: part.heading,
      text: part.text,
      speak: part.speak,
      reason: part.reason,
      refs,
      data,
      alerts,
    }
  })
  const notes = p.rounds.flatMap((r, i) => (used.has(r.id) ? [bibliographic(r, i, entries)] : []))
  return {
    title: d.draft.title,
    author: d.draft.author,
    audience: d.draft.audience,
    chars: check.chars,
    alerts: check.alerts,
    sheets,
    notes,
  }
}
export type Proof = ReturnType<typeof preview>
export function documentText(v: Proof) {
  return [
    v.title,
    '整理　' + v.author,
    '面向　' + (v.audience || '未指定'),
    ...v.alerts,
    ...v.sheets.flatMap((s) => [
      '',
      s.number + '　' + s.title,
      s.text,
      ...s.refs,
      ...s.data,
      s.reason ? '差异与局限　' + s.reason : '',
      ...s.alerts.map((t) => '核对　' + t),
      s.speak ? '口头讲解　' + s.speak : '',
    ]),
    '',
    '引用索引（不含原件及原始数据行）',
    ...v.notes,
  ].join('\n')
}

// A counterfactual preview. It removes one entire upstream group without changing data or ratings.
export function withoutSource(p: Project, d: Dossier, entries: Entry[], id: string, doc = d.draft) {
  const first = p.rounds.find((r) => r.id === id)
  if (!first) return []
  const family = sourceTag(first.family)
  const match = (r: Round) =>
    r.id === id ||
    (!!family && family === sourceTag(r.family)) ||
    (!!first.ref && first.ref.id === r.ref?.id)
  return doc.paragraphs.flatMap((part, i) => {
    const all = linksFor(part, d)
    const active = all.filter((l) => p.rounds.some((r) => r.id === l.row && match(r)))
    if (!active.length) return []
    const run = d.runs.find((x) => x.id === part.run)
    const removed = run?.links.some((l) => active.some((v) => l.row === v.row)) ?? false
    const left = (removed ? part.links : all).filter(
      (l) =>
        !active.includes(l) &&
        !review(
          p.rounds.find((r) => r.id === l.row),
          entries,
          l,
        ),
    )
    const data = run && !removed && !runProblem(run) && inspect(run.raw, run.omitted).after.n > 0
    const lost = active.some((l) => l.side === '反例') && !left.some((l) => l.side === '反例')
    const status =
      !left.some((l) => l.side === '支持' || l.side === '部分支持') && !data
        ? '没有其他支持依据'
        : lost
          ? '反例将不再可见'
          : '还有其他依据，需重核'
    return [{ number: i + 1, part, removed, lost, status }]
  })
}
