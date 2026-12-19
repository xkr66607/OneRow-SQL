import rawLinear from '../../courses/linear.json' with { type: 'json' }
import rawCalculus from '../../courses/calculus.json' with { type: 'json' }
import rawPhysics from '../../courses/physics.json' with { type: 'json' }
import rawPolicy from '../../courses/policy.json' with { type: 'json' }
import rawSystems from '../../courses/systems.json' with { type: 'json' }
export const catalog = [rawLinear, rawCalculus, rawPhysics, rawPolicy, rawSystems]
export type Course = typeof rawLinear
export type Topic = Course['lessons'][number]
export type Problem = Topic['questions'][number]
export const topics = catalog.flatMap((c) => c.lessons)
export const bookBy = (id: string) => catalog.find((c) => c.id === id)
export const topicBy = (id: string) => topics.find((t) => t.id === id)
export const ownerOf = (id: string) => catalog.find((c) => c.lessons.some((t) => t.id === id))!
export const topicOf = (qid: string) => topicBy(qid.split('-')[0])
export const problem = (id: string) => topicOf(id)?.questions.find((q) => q.id === id)
export const countOf = (c: Course) => c.lessons.reduce((n, x) => n + x.questions.length, 0)
const shorthand: Record<string, string> = {
  linear: '线代 线性代数',
  calculus: '高数 微积分',
  physics: '物理 大物',
  policy: '形政 时政 形势政策',
  systems: 'OS 操作系统 计算机',
}
const norm = (s: string) =>
  s
    .normalize('NFKC')
    .toLowerCase()
    .replace(/[\s，。,.？?！!：:“”‘’]/gu, '')
export function searchLessons(value: string) {
  const key = norm(value)
  if (!key) return []
  const areaOutsideLinear = /积分|曲面|横轴|几何面积|函数图/.test(key) && !/行列式|矩阵/.test(key)
  const courseQuery = key.replace(
    /^(?:我想学|想学|学习|复习|搜索|查找)|(?:期中|期末|考试|练习|课程|讲义|题库|模拟卷|复习)+$/gu,
    '',
  )
  const rank = topics.map((t) => {
    const c = ownerOf(t.id)
    const terms = [t.title, ...t.aliases]
      .filter((s) => s !== c.name && !shorthand[c.id].split(' ').includes(s))
      .map(norm)
      .filter((s) => !(s === '面积' && areaOutsideLinear))
    const courseMatch = [c.name, ...shorthand[c.id].split(' ')].some(
      (s) => norm(s).includes(key) || courseQuery === norm(s),
    )
    const score = Math.max(
      courseMatch ? 1 : 0,
      ...terms.map((s) =>
        s === key
          ? 100
          : s.length >= 2 && key.includes(s)
            ? 10 + Math.min(s.length, 26)
            : s.includes(key)
              ? 5
              : 0,
      ),
    )
    return { t, c, score }
  })
  return rank.filter((r) => r.score > 0).sort((a, b) => b.score - a.score)
}
// Prefer the learner's question over OCR text; a broad course name alone is insufficient.
export function nearby(prompt: string, text = '') {
  for (const value of [prompt, text.slice(0, 640)]) {
    const match = searchLessons(value).filter(({ score }) => score >= 12)
    if (match[0] && match[0].score > (match[1]?.score ?? 0)) return match[0]
  }
  return undefined
}
export function scopeQuestion(value: string) {
  return /考不考|考什么|考哪|考试范围|考试内容|考纲|会考|必考|期[中末].{0,12}(?:考(?!试成绩|试分数|试得分|核成绩|勤)|含哪|包含|范围|出题|考查)|上课地点|在哪里上课|在哪个教室上课/.test(
    value,
  )
}
export function drillFrom(t: Topic) {
  const q = t.questions.find((v) => v.type === 'mixed')!
  return {
    prompt: q.prompt + '\n' + q.options.join(' / '),
    focus: '换个情境检验「' + t.title + '」。先独立写出判断和依据。',
    key: q.options[q.answer] + '。' + q.why,
    source: 'course' as const,
    lesson: t.id,
  }
}
export function orderIn(c: Course, t: Topic) {
  return String(c.lessons.findIndex((l) => l.id === t.id) + 1).padStart(2, '0')
}
export function shortLabel(c: Course) {
  return c.id === 'linear'
    ? '线代'
    : c.id === 'calculus'
      ? '高数'
      : c.id === 'physics'
        ? '物理'
        : c.id === 'systems'
          ? '操作系统'
          : '形势与政策'
}
export function scopeNotice(c: Course) {
  return c.id === 'linear'
    ? '只覆盖本课七章。本班考不考某一章，请核对教师通知。'
    : '仅按已开放专题练习，不能推定本校考试范围。'
}
