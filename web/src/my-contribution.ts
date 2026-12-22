import { z } from 'zod'
import type { Board } from './studio-client.ts'

const n = z.int().min(0).max(160)
export const contribution = z
  .strictObject({
    rev: z.int().positive(),
    support: n,
    limit: n,
    question: n,
    connection: n,
    merged: n,
    assigned: n.max(64),
    finished: n.max(64),
  })
  .refine((c) => countNotes(c) <= 160 && c.merged <= countNotes(c) && c.finished <= c.assigned)
export type Contribution = z.infer<typeof contribution>
export const countNotes = (c: {
  support: number
  limit: number
  question: number
  connection: number
}) => c.support + c.limit + c.question + c.connection

export function contributionText(c: Contribution, summary = '') {
  return [
    '小组共读 · 我的贡献',
    '本次入组记录 · 房间版本 ' + c.rev,
    '批注 ' + countNotes(c) + ' 条，已并入共同稿 ' + c.merged + ' 条',
    '支持 ' +
      c.support +
      ' · 局限 ' +
      c.limit +
      ' · 待核 ' +
      c.question +
      ' · 跨科联系 ' +
      c.connection,
    '认领任务 ' + c.assigned + ' 项，已完成 ' + c.finished + ' 项',
    ...(summary.trim() ? ['本人自述（未经核实）　' + summary.trim()] : []),
    '个人留存，不代表小组认证。',
  ].join('\n')
}

// Local guardrails for obvious copy/paste. No room content or student text sent for analysis.
const compact = (s: string) =>
  s
    .normalize('NFKC')
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]/gu, '')
export function summaryProblem(raw: string, b: Board) {
  const s = raw.normalize('NFKC')
  const key = compact(s)
  if (!key || raw.length > 160) return '用自己的话写一句贡献，最多 160 字。'
  if (/[\p{C}\p{Zl}\p{Zp}@]|https?:|www[.]|:\/\//iu.test(s) || /\d{6}/.test(key))
    return '请去掉联系方式、长编号、链接和换行。'
  const people = [...b.members, ...b.notes, ...b.tasks, ...b.invites]
  if (
    people.some((p) => {
      const name = compact(p.alias)
      return name && key.includes(name)
    })
  )
    return '请去掉成员称呼，用自己的话说清做了什么。'
  const w = b.workshop
  const fragments = [
    b.title,
    b.source,
    ...b.lines,
    ...b.notes.map((v) => v.text),
    ...b.tasks.map((v) => v.text),
    ...(w
      ? [
          w.question,
          ...w.people.flatMap((v) => [v.meaning, v.boundary]),
          ...w.paths.flatMap((v) => [v.bridge, v.limit]),
          ...w.options.map((v) => v.reason),
        ]
      : []),
  ].map(compact)
  const original = '请改写与房间材料重复的片段，不要粘贴原文或批注。'
  if (fragments.some((v) => v.length >= 4 && key.includes(v))) return original
  const room = fragments.join('\n')
  for (let i = 0; i + 6 <= key.length; i++) if (room.includes(key.slice(i, i + 6))) return original
  return ''
}
