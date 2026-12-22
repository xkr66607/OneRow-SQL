import { z } from 'zod'
export type Target = 'school' | 'major'
const four = z.string().regex(/^\d{4}$/)
const source = z.object({
  prior: z
    .object({
      name: z.string().min(1).max(60),
      edition: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
      link: z.string().regex(/^https:\/\/www\.moe\.gov\.cn\//),
      rows: z
        .array(z.tuple([four, z.string().min(1).max(45), four]).rest(four))
        .min(1)
        .max(300),
    })
    .optional(),
  id: z.string().min(1).max(40),
  kind: z.enum(['school', 'major']),
  name: z.string().min(1).max(60),
  edition: z.string().regex(/^\d{4}-\d{2}(-\d{2})?$/),
  link: z.string().regex(/^https:\/\/(?:www\.moe\.gov\.cn|xz\.chsi\.com\.cn)\//),
  rows: z
    .array(z.array(z.string().min(1).max(80)).min(3).max(4))
    .min(1)
    .max(8000),
})
export const degreeDirectory = z
  .object({ schema: z.literal(1), groups: z.array(source).min(1).max(16) })
  .refine((x) => {
    const known = new Set<string>()
    if (new Set(x.groups.map((g) => g.id)).size !== x.groups.length) return false
    for (const g of x.groups)
      if (g.prior) {
        const codes = new Set(g.rows.map((row) => row[0]))
        const original = new Set<string>()
        if (g.id !== 'grad' || g.kind !== 'major') return false
        for (const [old, , ...targets] of g.prior.rows) {
          if (
            original.has(old) ||
            targets.some((code) => !codes.has(code)) ||
            new Set(targets).size !== targets.length
          )
            return false
          original.add(old)
        }
      }
    return x.groups.every((g) =>
      g.rows.every(([code, , , legacy]) => {
        if (legacy && (g.kind !== 'major' || !/^\d{4,7}[KT]*$/.test(legacy))) return false
        const key = g.kind + code
        if (known.has(key) || !(g.kind === 'school' ? /^\d{10}$/ : /^\d{4,7}[KT]*$/).test(code))
          return false
        known.add(key)
        return true
      }),
    )
  })
export type DegreeDirectory = z.infer<typeof degreeDirectory>
type DirectorySource = z.infer<typeof source>
type Match = {
  group: DirectorySource
  code: string
  name: string
  level: string
  legacy: string
  score: number
  reason: string
  relation: string
}
const normal = (s: string) => s.normalize('NFKC').trim().replace(/\s+/g, '').toUpperCase()
function evaluate(
  q: string,
  name: string,
  code: string,
  legacy: string,
  kind: Target,
): [number, string] | undefined {
  if (!q) return [6, '完整目录']
  if (q === code) return [0, kind === 'school' ? '学校标识码相同' : '专业代码相同']
  if (q === name) return [0, '全称相同']
  if (q === legacy) return [1, '原专业代码相同']
  if (code.startsWith(q)) return [2, '代码前缀']
  if (name.startsWith(q)) return [2, '名称开头相同']
  if (name.includes(q)) return [4, '名称包含搜索词']
  if (!/^[\u4e00-\u9fff]{2,8}$/.test(q)) return
  // Partial names are suggestions, never evidence that two entities are identical.
  let at = 0
  for (const k of q) {
    at = name.indexOf(k, at)
    if (at === -1) return
    at++
  }
  return [name[0] === q[0] ? 3 : 5, '可能的简称 · 逐字匹配']
}
export function lookupDirectory(data: DegreeDirectory, kind: Target, query: string, level = '') {
  const q = normal(query),
    hits: Match[] = []
  for (const group of data.groups)
    if (group.kind === kind) {
      const links = group.prior?.rows.filter(([old, prev]) => q === old || q === normal(prev)) ?? []
      for (const [code, name, tier, legacy = ''] of group.rows) {
        if (level && level !== tier) continue
        const pair = evaluate(q, normal(name), code, legacy, kind)
        const former = links.find(([, , ...current]) => current.includes(code))
        const relation = former
          ? '原 ' + former[0] + ' ' + former[1] + ' → ' + code + ' ' + name
          : ''
        if (pair || former)
          hits.push({
            group,
            code,
            name,
            level: tier,
            legacy,
            relation,
            score: former ? Math.min(pair?.[0] ?? 1, 1) : pair![0],
            reason: former ? '原目录对应 · 需本人核对' : pair![1],
          })
      }
    }
  return hits.sort(
    (a, b) =>
      a.score - b.score ||
      (q ? a.name.length - b.name.length : 0) ||
      (a.code < b.code ? -1 : a.code > b.code ? 1 : 0),
  )
}
export function chosenName(item: Match) {
  return item.group.kind === 'school'
    ? item.name
    : item.name + '（' + item.code + ' · ' + item.level + '）'
}
