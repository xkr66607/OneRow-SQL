import type { Growth, Link, Step, Trail, Work } from './trail.ts'
import { publicPractice } from './practice-record.ts'
import { uncertainEvidence, type Workbook, type Rating } from './workbook.ts'
import { courseAdvisory } from './course-review.ts'
import directory from '../../curriculum/directory.json' with { type: 'json' }
const courseTitles = new Map(directory.map((s) => [s.id, s.title]))

// Local evidence is derived on demand. Nothing here extends the portable file format.
export type QuizFacts = {
  total: number
  correct: number
  helped: number
  self: number
  retry: number
  skipped: number
  uncertain?: number
}

export function quizFactsText(q: QuizFacts) {
  return [
    '未用提示答对 ' + q.correct + ' / ' + q.total,
    q.helped && '有帮助或重做记录 ' + q.helped,
    q.uncertain && '查阅待确认 ' + q.uncertain,
    q.self && '自评题 ' + q.self,
    q.retry && '待重练 ' + q.retry,
    q.skipped && '未作答 ' + q.skipped,
  ]
    .filter(Boolean)
    .join(' · ')
}

export function courseProofs(book: Workbook | undefined): Link[] {
  if (!book?.sheets.length) return []
  const marks = new Map<string, Rating>()
  for (const m of book.ratings) {
    const key = m.sheet + '/' + m.key
    if ((marks.get(key)?.at ?? -1) < m.at) marks.set(key, m)
  }
  const out: Link[] = []
  for (const s of book.sheets) {
    const q: QuizFacts = {
      total: s.results.length,
      correct: 0,
      helped: 0,
      self: 0,
      retry: 0,
      skipped: 0,
    }
    let revision = 0,
      correction = 0,
      frozen = false
    for (const r of s.results) {
      const mark = marks.get(s.id + '/' + r.key)
      if (mark?.rating === 'hold' || mark?.rating === 'exclude') {
        frozen = true
        break
      }
      if (courseAdvisory(s, r)?.exempt) {
        q.total--
        continue
      }
      revision = Math.max(revision, mark?.at ?? 0)
      correction = Math.max(correction, r.correction?.at ?? 0)
      if (r.status === 'skip') {
        q.skipped++
        continue
      }
      if (uncertainEvidence(r)) q.uncertain = (q.uncertain || 0) + 1
      if (r.help) q.helped++
      if (r.status === 'self') q.self++
      if (r.status === 'no' || mark?.rating === 'again' || mark?.rating === 'partial') q.retry++
      else if (!r.help && !uncertainEvidence(r) && r.status === 'yes' && r.right) q.correct++
    }
    if (frozen || q.total === q.skipped) continue
    const version = [
      'course',
      s.at,
      revision,
      correction,
      q.total,
      q.correct,
      q.helped,
      q.self,
      q.retry,
      q.skipped,
      s.course,
      s.version,
      ...(q.uncertain ? ['u', q.uncertain] : []),
    ].join('/')
    // Long custom editions cannot be pinned unambiguously in the existing 140-character pointer.
    if (version.length > 140) continue
    out.push({
      ref: { kind: '答卷', id: s.id, version },
      label: (courseTitles.get(s.course) ?? s.course) + ' · ' + s.name + ' · ' + s.lesson,
      route: 'marked/' + s.id,
      info: (courseTitles.get(s.course) ?? s.course) + ' · ' + s.lesson + ' · ' + quizFactsText(q),
      quiz: q,
    })
  }
  return out
}

export const lanes = ['独立记录', '有辅助', '团队贡献', '自评记录', '仅观摩', '待核实'] as const
export function participation(w: Work, link?: Link) {
  if (w.help === '仅观摩') return '仅观摩'
  if (w.help === '同伴协作') return '团队贡献'
  if (link?.quiz?.uncertain) return '待核实'
  if (w.help !== '独立完成' || link?.quiz?.helped) return '有辅助'
  if (!link || link.practice || link.ref.kind === '日程' || link.ref.kind === '练习对照' || link.quiz?.self)
    return '自评记录'
  return '独立记录'
}

// Deliberately narrow: “两个相互独立的方案” is not an instruction to work unaided.
const independent =
  /独立(?:完成|分析|解释|复现|成组|验证|解答|作答|撰写|演示|推导|编写|操作|设计|求解)|无提示|不借助|不看示例|闭卷|脱稿/u
export function proofGap(t: Trail, s: Step, w: Work, link?: Link) {
  if (link?.practice) return '录音对照只记本人练习，不作能力达标证明。'
  if (link?.quiz?.uncertain) return '作答时查阅过相关讲义，是否参考尚未确认。可重新独立作答。'
  if (link?.quiz?.retry) return '仍有错题或未达要点，请重练后再核对。'
  if (link?.quiz?.skipped) return '答卷有留空，先补齐练习。'
  if (
    independent.test([t.goal, s.label, s.task, s.check].join(' ')) &&
    (participation(w, link) !== '独立记录' || (link?.quiz && link.quiz.correct !== link.quiz.total))
  )
    return '这一步要求独立完成，当前只记录参与，还缺独立复测。'
  return ''
}

export function matchesWork(w: Work, link: Link | undefined, query: string) {
  return [w.title, w.term, w.skill, w.role, w.help, link?.label, link?.info]
    .join(' ')
    .toLowerCase()
    .includes(query.trim().toLowerCase())
}
export function rankWork(s: Step, w: Work, link?: Link) {
  const label = s.label.trim().toLowerCase()
  const skill = w.skill.trim().toLowerCase()
  if (label === skill) return 0
  if (skill.length > 1 && [s.label, s.task, s.check].join(' ').toLowerCase().includes(skill))
    return 1
  return label.length > 1 && matchesWork(w, link, label) ? 2 : 3
}

const roles = {
  答卷: ['完成课程练习', '整理错题', '复核作答依据'],
  研究段: ['梳理引用关系', '核对上游出处', '整理实测数据', '撰写研究段落', '复核段落局限'],
  实验: ['设计实验', '执行操作', '记录观测', '复核数据'],
  资料: ['整理学习资料', '比对资料', '设计复习问题'],
  练习对照: ['对照两次练习', '记录改进点'],
  项目: ['提出问题', '设计方案', '实现功能', '分析数据', '验证结果', '整理报告'],
  日程: ['执行学习任务', '负责协调'],
  线下: ['完成练习', '设计方案', '实现功能', '分析数据', '验证结果', '整理报告'],
}
const hidden = '本人参与，具体分工未公开'
export const publicRoles = (link?: Link) => [hidden, ...roles[link?.practice ? '练习对照' : (link?.ref.kind ?? '线下')]]

// Never interpolate a free-text field, title, identifier, path or date in public output.
// Role labels are chosen for this one export and are not written back into the source.
export function publicText(rows: Work[], links: Link[], chosen: Record<string, string>) {
  if (!rows.length) throw Error('请先选择成果')
  return [
    '个人作品选录 · 自述，未经第三方认证',
    ...rows.map((w, i) => {
      const link = w.ref
        ? links.find(
            (l) =>
              l.ref.kind === w.ref?.kind &&
              l.ref.id === w.ref.id &&
              l.ref.version === w.ref.version,
          )
        : undefined
      if (
        w.revoked ||
        w.imported ||
        !['独立完成', '同伴协作', '借助 AI', '有提示'].includes(w.help) ||
        (!link && (!w.retained || w.ref)) ||
        ((link?.quiz?.helped || link?.practice?.aided) && w.help === '独立完成')
      )
        throw Error('证明已失效')
      const role = chosen[w.id] ?? hidden
      if (!publicRoles(link).includes(role)) throw Error('请重新选择公开分工。')
      return [
        '作品 ' + (i + 1) + ' · ' + (link?.ref.kind ?? '线下证明'),
        '参与方式　' + w.help + ' · ' + participation(w, link),
        '本人贡献　' + role,
        link?.quiz && quizFactsText(link.quiz),
        link?.practice && publicPractice(link.practice),
      ]
        .filter(Boolean)
        .join('\n')
    }),
  ].join('\n\n')
}

export function canNotify(w: Work, ok: boolean) {
  return !w.imported && (w.revoked || (!!w.ref && !ok && w.help !== '仅观摩'))
}

// This is a manual, per-entry cross-check, not an identity proof. It has no effect by itself.
export async function withdrawalCode(w: Work) {
  const revision = w.updated.toString(36)
  const body = ['shiwen-growth-withdraw-v1', w.id.toLowerCase(), w.at, w.by, revision].join('\n')
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(body))
  const marker = Array.from(new Uint8Array(digest).slice(0, 10), (x) =>
    x.toString(16).padStart(2, '0'),
  ).join('')
  return 'SW1-' + revision + '-' + marker
}

export async function matchesWithdrawal(w: Work, code: string) {
  if (!w.imported || w.ref || w.retained) return false
  const raw = code.trim()
  const match = /^SW1-([0-9a-z]{1,11})-[a-f0-9]{20}$/u.exec(raw)
  if (!match) return false
  const updated = Number.parseInt(match[1], 36)
  return (
    Number.isSafeInteger(updated) &&
    updated >= w.updated &&
    updated <= 8640000000000000 &&
    (await withdrawalCode({ ...w, updated })) === raw
  )
}

export async function retireImported(original: Work, code: string, confirmed: boolean) {
  if (!confirmed || !(await matchesWithdrawal(original, code))) return undefined
  return (g: Growth): Growth => {
    const live = g.works.find((x) => x.id === original.id)
    if (
      !live?.imported ||
      live.ref ||
      live.retained ||
      JSON.stringify(live) !== JSON.stringify(original) ||
      g.removed.length >= 10000 ||
      g.items.some((t) => t.id === live.id)
    )
      throw Error('请重新核对导入副本')
    return {
      ...g,
      works: g.works.filter((w) => w.id !== live.id),
      removed: [...g.removed, live.id],
    }
  }
}
