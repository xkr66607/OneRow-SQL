import { z } from 'zod'

const short = z.string().max(220)
const uid = z.uuidv4()
const uint = z.int().nonnegative()
const access = z.enum(['owner', 'edit', 'read'])
const mode = z.enum(['card', 'room'])
const grant = z.object({ id: uid, user: z.string(), alias: short, access, expires: uint })
const ticket = z.object({ id: uid, expires: uint, access })
const op = z.object({ user: z.string(), alias: short })
const basic = z.object({ id: uid, title: short, access, expires: uint, rev: uint, mode })
export const entryList = z.object({
  rooms: z.array(basic).max(24),
  waiting: z.array(ticket).max(15),
})
export const launched = z.object({ invite: uid, code: short, access, expires: uint })
export const preview = z.object({
  invite: uid,
  title: short,
  host: uid,
  alias: short,
  access,
  mode,
  count: uint,
  expires: uint,
})
export const acknowledgement = z.object({ ok: z.literal(true) })
export const account = z.object({
  user: uid,
  alias: short,
  login: short,
  proof: z.string().max(512),
  device: uid,
  devices: z.array(z.object({ id: uid, created: uint, seen: uint, label: short })).max(12),
  events: z.array(z.object({ kind: short, at: uint })).max(40),
})
export const signed = account.extend({ token: z.string().regex(/^[\w-]{43}$/) })
export const roomNote = op.extend({
  id: uid,
  row: uint,
  kind: z.enum(['support', 'limit', 'question', 'connection']),
  text: z.string().max(1000),
  parent: short,
  keep: z.boolean(),
  merged: z.boolean(),
  alumni: z.boolean(),
  at: uint,
})
export const board = basic.extend({
  source: short,
  lines: z.array(z.string().max(12000)).min(1).max(160),
  notes: z.array(roomNote).max(160),
  tasks: z.array(op.extend({ id: uid, text: short, done: z.boolean() })).max(64),
  members: z.array(op.extend({ access })).max(12),
  invites: z.array(grant).max(10),
})
export type Board = z.infer<typeof board>
export type UserInfo = z.infer<typeof account>
export type Studio = { url: string; token: string; user: string }
export type Note = z.infer<typeof roomNote>
export const roles = { read: '仅读', edit: '批注与认领', owner: '发起人' }
export const types = {
  support: '可以支持',
  limit: '不能推出',
  question: '还要核实',
  connection: '跨学科联系',
}
export const logLabels: Record<string, string> = {
  registered: '注册',
  signedIn: '设备登录',
  signedOut: '一台设备退出',
  revoked: '终止其他设备',
  paired: '建立加密区',
  created: '创建共读或分享',
  invited: '生成邀请',
  requested: '收到申请',
  admitted: '确认邀请',
  joined: '加入共读或分享',
  cancelled: '取消邀请',
  memberLeft: '成员离开',
  accessEnded: '离开或被移除',
  merged: '批注并入成果',
  closed: '关闭共读或分享',
  padDeleted: '删除接力稿',
}
export const nickname = (alias: string, key: string) => alias + (key ? ' · ' + key.slice(0, 8) : '')
export function serviceAddress(raw: string) {
  let url: URL
  try {
    url = new URL(raw.trim())
  } catch {
    throw Error('请填写独立服务的完整地址。')
  }
  if (
    !/^https?:\/\/[^@/?#\\]+\/?$/i.test(raw.trim()) ||
    url.username ||
    url.password ||
    url.port === '0' ||
    (url.protocol !== 'https:' &&
      !(url.protocol === 'http:' && ['127.0.0.1', 'localhost'].includes(url.hostname)))
  )
    throw Error('使用 HTTPS 服务根地址，本机调试可用 http://127.0.0.1:8789。')
  return url.origin
}
function problem(code: number) {
  switch (code) {
    case 400:
    case 413:
      return '检查输入长度、称呼、权限或段落数量。'
    case 401:
      return '账号或密码错误，或本机登录已结束。请重新登录。'
    case 403:
      return '无权访问、口令或邀请已失效。确认服务地址、范围和有效期。'
    case 409:
      return '内容有新版本，已保留你的输入。请先核对再提交。'
    case 429:
      return '次数或容量达到上限。请检查已有内容，或等五分钟再试。'
    default:
      return '服务未响应。请检查网络、地址和网页来源。提交状态不明时先刷新核对。'
  }
}
export class StudioError extends Error {
  code: number
  constructor(code: number) {
    super(problem(code))
    this.code = code
  }
}
export async function request<T>(
  s: Pick<Studio, 'url' | 'token'>,
  action: string,
  payload: Record<string, unknown>,
  schema: z.ZodType<T>,
  signal?: AbortSignal,
): Promise<T> {
  const stop = new AbortController()
  function cancel() {
    stop.abort()
  }
  if (signal?.aborted) cancel()
  signal?.addEventListener('abort', cancel)
  const timer = setTimeout(cancel, 12000)
  try {
    const headers: Record<string, string> = { 'Content-Type': 'application/json' }
    if (s.token) headers.Authorization = 'Bearer ' + s.token
    const answer = await fetch(serviceAddress(s.url) + '/studio/v1', {
      headers,
      method: 'POST',
      cache: 'no-store',
      credentials: 'omit',
      redirect: 'error',
      referrerPolicy: 'no-referrer',
      signal: stop.signal,
      body: JSON.stringify({ ...payload, action }),
    })
    if (!answer.ok) throw new StudioError(answer.status)
    const reader = answer.body?.getReader()
    if (!reader) throw new Error()
    const decoder = new TextDecoder('utf8', { fatal: true })
    let body = '',
      total = 0
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      total += value.length
      if (total > 900000) {
        cancel()
        throw Error()
      }
      body += decoder.decode(value, { stream: true })
    }
    return schema.parse(JSON.parse(body + decoder.decode()))
  } catch (e) {
    throw e instanceof StudioError ? e : new StudioError(0)
  } finally {
    clearTimeout(timer)
    signal?.removeEventListener('abort', cancel)
  }
}
export function conclusions(b: Board) {
  const result = new Map<string, { sample: Note; authors: string[] }>()
  for (const n of b.notes) {
    if (!n.merged) continue
    const group = JSON.stringify([
      n.row,
      n.kind,
      n.text.normalize('NFKC').trim().replace(/\s+/g, ' '),
    ])
    const record = result.get(group) || { sample: n, authors: [] }
    const who = nickname(n.alias, n.user) + (n.alumni ? '（已退出）' : '')
    if (!record.authors.includes(who)) record.authors.push(who)
    result.set(group, record)
  }
  const rows = [...result.values()].sort((a, b) => a.sample.row - b.sample.row)
  const missing = b.lines.map((_, i) => i + 1).filter((n) => !rows.some((v) => v.sample.row === n))
  const contrast = b.lines
    .map((_, i) => i + 1)
    .filter((n) =>
      ['support', 'limit'].every((k) =>
        rows.some((v) => v.sample.row === n && v.sample.kind === k),
      ),
    )
  return { rows, missing, contrast, unfinished: b.tasks.filter((t) => !t.done) }
}
