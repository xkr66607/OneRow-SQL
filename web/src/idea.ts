import type { Idea } from './dossier.ts'

// Order is part of the private discussion receipt. A missing bit never contributes text.
export const topics = [
  { key: 'angle', bit: 1, label: '候选方向' },
  { key: 'difference', bit: 2, label: '差异假设' },
  { key: 'counter', bit: 4, label: '可能的反例' },
  { key: 'measure', bit: 8, label: '最小验证' },
] as const

export function selectedPrompt(idea: Idea, fields: number) {
  if (!Number.isInteger(fields) || fields < 1 || fields > 15) return
  const lines = []
  for (const { key, bit, label } of topics) {
    if ((fields & bit) === 0) continue
    const part = idea[key].trim()
    if (!part) return
    lines.push(label + '　' + part)
  }
  return lines.join(' / ')
}

export const slots = [...topics.map((x) => x.label), '暂不采用']
export type IdeaLine = { text: string; slot: string }

export function ideaLines(value: string): IdeaLine[] {
  if (value.length > 420) return []
  return value
    .split(/(?<=[。！？!?；;])|[\r\n]+/u)
    .map((s) => s.trim())
    .filter(Boolean)
    .map((text) => ({
      text,
      slot: /反例|除非|即使|不成立|没有变化|未改善|推翻/u.test(text)
        ? slots[2]
        : /对照|记录|比较|观察|测量|统计|测试|验证|收集/u.test(text)
          ? slots[3]
          : /题目|方向|我想做|打算做/u.test(text)
            ? slots[0]
            : slots[1],
    }))
}

// Only append the student's own words, preserving all other content and authorship.
export function appendIdea(v: Idea, lines: IdeaLine[]): Partial<Idea> | undefined {
  if (
    !lines.length ||
    lines.length > 8 ||
    lines.some((x) => !slots.includes(x.slot) || !x.text.trim())
  )
    return
  const result: Partial<Idea> = {}
  for (const { key, label } of topics) {
    const selected = lines.filter((x) => x.slot === label)
    if (!selected.length) continue
    const joined = [v[key], ...selected.map((x) => x.text)].filter(Boolean).join(' ')
    if (joined.length > (key === 'angle' ? 180 : 1200)) return
    result[key] = joined
  }
  return Object.keys(result).length ? result : undefined
}
