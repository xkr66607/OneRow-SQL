import type { CourseInfo } from './syllabus-types.ts'

type VideoMatch = {
  course: string
  title: string
  lesson: string
  topic: string
  term: string
  elective: boolean
}

const normalize = (s: string) => s.normalize('NFKC').toLowerCase().replace(/\s/gu, '')
const broad =
  /^(?:基本|基础|模型|理论|计算|思考|说明|判断|方法|过程|问题|概念|定义|性质|分类|类型|原理|应用|区别|练习|例题|变化|分析|比较|案例|使用|复习|注意|选学|实践|实验|训练|步骤|条件|常用|表示|关系|一般|其他|起点|数据|意义|组成|表达|构造|概述|核心|材料|结构|特点|原文|积分|基本概念|基本性质|基本方法|基本原理|常见问题)$/u
const negative =
  /(?:不|未|非|排除|不讲|不要|不用|并非|不能用|不是|不含|没有|误写|不涉及|不讨论|无需|有误|说错了|是否|不考|跳过)[“「‘(]*$/u

function appears(source: string, term: string) {
  let start = 0
  while ((start = source.indexOf(term, start)) >= 0) {
    const end = start + term.length
    const before = source.slice(Math.max(0, start - 12), start)
    const after = source.slice(end, end + 6)
    if (
      !negative.test(before) &&
      !/^[”」’)]*(?:有误|不适用|错误|不成立|不对|说错|不考)/u.test(after) &&
      !(/[a-z]/.test(term[0]) && /[a-z0-9]$/.test(before)) &&
      !(/[a-z]/.test(term.at(-1)!) && /^[a-z0-9]/.test(after))
    )
      return true
    start = end
  }
  return false
}

// Only the confirmed words may supply a cue. A course name narrows the search
// but cannot produce a match by itself. Never query or send the private text.
export function videoMatches(
  catalog: CourseInfo[],
  course: string,
  confirmed: string,
): VideoMatch[] {
  const source = normalize(confirmed.slice(0, 8100))
  if (!source) return []
  const heading = normalize(course)
  const names = catalog.map((c) => ({
    c,
    n: Math.max(
      0,
      ...[c.title, ...c.aliases]
        .map(normalize)
        .filter(
          (a) =>
            a.length >= 2 &&
            heading.startsWith(a) &&
            /^(?:$|[第(·/、:，,\-]|\d)/u.test(heading.slice(a.length)),
        )
        .map((a) => a.length),
    ),
  }))
  const width = Math.max(0, ...names.map((x) => x.n))
  const scopes = names.filter((x) => x.n === width)
  const min = width && scopes.length === 1 ? 2 : 3
  const hits: { hit: VideoMatch; score: number }[] = []
  for (const { c } of scopes) {
    for (const chapter of c.chapters) {
      for (const l of chapter.lessons) {
        const full = normalize(l.title.replace(/^选学\s*·\s*/u, ''))
        const tokens = full.split(/[、:·，,()与和的或及]/u)
        const terms = new Set([
          full,
          ...tokens,
          ...tokens.map((s) => s.replace(/(?:积分法|定理|公式|原理|法)$/u, '')),
        ])
        const found = [...terms]
          .filter(
            (s) =>
              s.length >= min &&
              /[a-z\u4e00-\u9fff]/u.test(s) &&
              !broad.test(s) &&
              appears(source, s),
          )
          .sort((a, b) => b.length - a.length)
        if (!found.length) continue
        const term = found[0]
        hits.push({
          hit: {
            course: c.id,
            title: c.title,
            lesson: l.id,
            topic: l.title,
            term,
            elective: l.elective,
          },
          score:
            term.length * 10 +
            Number(full === term) * 20 +
            Number(full.startsWith(term)) +
            Number(found.some((s) => !term.includes(s))) * 5,
        })
      }
    }
  }
  const counts = new Map<string, number>()
  for (const { hit } of hits) counts.set(hit.term, (counts.get(hit.term) ?? 0) + 1)
  const ranked = hits
    .filter(({ hit }) => counts.get(hit.term)! <= 3)
    .sort(
      (x, y) =>
        y.score - x.score ||
        Number(x.hit.elective) - Number(y.hit.elective) ||
        (x.hit.course < y.hit.course ? -1 : x.hit.course > y.hit.course ? 1 : 0),
    )
  // The second choice must be about the same cue, not a weaker word in the note.
  const cue = ranked[0]?.hit.term
  return ranked
    .filter(({ hit }) => hit.term === cue)
    .slice(0, 2)
    .map(({ hit }) => hit)
}
