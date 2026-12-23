import { courseAdvisory } from './course-review.ts'
import type { Syllabus } from './syllabus-types.ts'
import { frozen, questions, ratingOf, type Answer, type Sheet, type Workbook } from './workbook.ts'

export const sections = {
  concept: '概念',
  conditions: '成立条件',
  example: '例题推演',
  trap: '常见错解',
}
type Change = {
  lesson: string
  from: string
  heading: string
  before: string
  after: string
  reason: string
  sheet?: Sheet
  answer?: Answer
  restore?: boolean
}
const options = (src: string, why: string) => [src, why].filter(Boolean).join(' · ')
export function changes(c: Syllabus, w: Workbook) {
  const out: Change[] = []
  const prior = w.visits.filter((v) => v.course === c.id && v.version !== c.version && v.opened)
  const sheets = w.sheets.filter((s) => s.course === c.id && s.version !== c.version)
  if (!prior.length && !sheets.length) return out
  const lessons = new Map(c.chapters.flatMap((ch) => ch.lessons.map((l) => [l.id, l] as const)))
  for (const v of prior) {
    const l = lessons.get(v.lesson)
    for (const key of Object.keys(sections) as (keyof typeof sections)[]) {
      const before = v.opened?.[key]
      if (!before || before === l?.[key]) continue
      out.push({
        lesson: v.lesson,
        from: v.version,
        heading: sections[key],
        before,
        after: l?.[key] ?? '本版没有同节号，请核对目录。',
        reason: '曾打开此段，建议复查。不会改动你的笔记或计分。',
      })
    }
  }
  if (!sheets.length) return out
  const bank = questions(c)
  for (const sheet of sheets)
    for (const answer of sheet.results) {
      if (answer.status === 'skip') continue
      const item = bank.get(answer.key)
      const base = {
        sheet,
        answer,
        from: sheet.version,
        lesson: answer.lesson,
        heading: answer.question,
      }
      const before = options(answer.right, answer.explain)
      const notice = courseAdvisory(sheet, answer)
      if (notice && notice.edition === c.version && item?.lesson === answer.lesson) {
        out.push({ ...base, before, after: item.task.question, reason: notice.detail })
        continue
      }
      if (!item || item.lesson !== answer.lesson || item.task.question !== answer.question) {
        out.push({
          ...base,
          before,
          after: '题目或节号已变化，保留原记录。',
          reason: '不能按题号推断为同一道题。',
        })
        continue
      }
      const task = item.task
      const right = task.options?.[task.correct ?? -1] ?? ''
      const chosen = task.options?.filter((o) => o === answer.chosen).length === 1
      const why = chosen ? (task.feedback?.[task.options!.indexOf(answer.chosen)] ?? '') : ''
      const adjusted = answer.correction
      if (adjusted?.version === c.version) {
        out.push({
          ...base,
          before: options(adjusted.right, adjusted.explain),
          after: before,
          reason: '已按本版恢复原题分值，仍保留上次判定和帮助记录。',
        })
        continue
      }
      if (answer.explain === task.explain && answer.right === right && answer.why === why) continue
      const held = frozen(ratingOf(w, sheet, answer))
      const restore =
        !adjusted &&
        !held &&
        answer.status === 'no' &&
        !!answer.right &&
        answer.pick >= 0 &&
        right !== answer.right &&
        !!right &&
        chosen &&
        answer.chosen === right &&
        (task.points ?? 1) === answer.points
      out.push({
        ...base,
        restore,
        before,
        after: options(right, task.explain),
        reason: restore
          ? '原先选中的文字与新版答案一致，可确认恢复 ' + answer.points + ' 分。'
          : held
            ? '本人已暂停计分，请先看原答卷。'
            : '只提示复核，未改动原判。',
      })
    }
  return out.sort((a, b) => Number(!!b.restore) - Number(!!a.restore))
}
// Rebuild eligibility against current course and workbook. A stale screen cannot amend a different answer.
export function correct(
  w: Workbook,
  c: Syllabus,
  expected: Sheet,
  answer: Answer,
  undo = false,
  at = Date.now(),
): Workbook {
  const sheet = w.sheets.find((s) => s.id === expected.id)
  const a = sheet?.results.find((r) => r.key === answer.key)
  if (
    !sheet ||
    !a ||
    sheet.course !== c.id ||
    sheet.version !== expected.version ||
    JSON.stringify(a) !== JSON.stringify(answer)
  )
    throw Error('作答有变化，请重新核对。')
  let next: Answer
  if (undo) {
    const old = a.correction
    if (!old) throw Error('这题没有可撤销的更正。')
    next = {
      ...a,
      status: 'no',
      right: old.right,
      explain: old.explain,
      why: old.why,
      correction: undefined,
    }
  } else {
    if (!changes(c, w).some((r) => r.restore && r.sheet === sheet && r.answer === a))
      throw Error('新版题面、分值或计分状态与预览不符。')
    const t = questions(c).get(a.key)!.task
    next = {
      ...a,
      status: 'yes',
      right: a.chosen,
      explain: t.explain,
      why: t.feedback?.[t.correct!] ?? '',
      correction: { at, version: c.version, right: a.right, why: a.why, explain: a.explain },
    }
  }
  return {
    ...w,
    sheets: w.sheets.map((s) =>
      s.id === sheet.id ? { ...s, results: s.results.map((r) => (r.key === a.key ? next : r)) } : s,
    ),
  }
}
