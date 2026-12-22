import { baseDate } from './term.ts'
import { courseTerm, type Trail, type Step } from './trail.ts'
import type { Resource } from './sources.ts'

export function addReading(row: Resource, previous?: Trail, at = Date.now()): Trail {
  if (row.source !== '自编' || !row.unit || !row.minutes || row.unit.id !== row.id || row.url)
    throw Error('只能加入本机自编章节')
  if (previous?.steps.some((s) => s.unit === row.id)) return previous
  if (previous && previous.steps.length >= 40) throw Error('这条路线已有 40 步')
  const today = baseDate(at)
  const step: Step = {
    label: row.title,
    task: '读完本机讲义，用自己的话写下一个条件和一个例子。',
    check: '合上讲义，说明例子为何满足这个条件。把自己的解释留作证明。',
    minutes: row.minutes,
    unit: row.id,
    proof: '',
    waive: false,
    date: previous ? '' : today,
    personal: '',
  }
  if (previous) return { ...previous, steps: [...previous.steps, step], updated: at }
  return {
    id: crypto.randomUUID(),
    at,
    updated: at,
    goal: '短读 · ' + row.title,
    topic: row.book,
    term: courseTerm(today),
    base: '',
    tools: '',
    start: today,
    deadline: today,
    daily: Math.max(10, step.minutes),
    advice: '短读按讲义正文估时。自测和整理证明可另行安排。',
    steps: [step],
    history: [],
  }
}

export function accessScope(row: Resource, held = false) {
  if (row.source === '自编')
    return held ? '本章尚未交卷，暂不提供含解析的下载。' : '本机自编 · 可保存全文供个人学习'
  if (row.source === '校内') return '仅登记入口。全文、下载授权和实际费用以本校账号为准。'
  if (row.source === '个人') return '本人原件 · 本机查看，未核实转发授权。'
  return '公开外链 · 全文和下载授权看原站，公开可读不等于允许转载。'
}
