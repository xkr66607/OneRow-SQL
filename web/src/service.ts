import { z } from 'zod'
import { calculation, type Mode } from './model.ts'
export type Server = { url: string; token: string; info?: GatewayInfo; account?: string }
export type Quote = { id: string; text: string }
export const modes = {
  diagnose: '看我的思路',
  hint: '提示一步',
  explain: '解释原句',
  transfer: '生成换题',
  card: '制卡建议',
}
export function endpoint(location: string) {
  let u: URL
  try {
    u = new URL(location.trim())
  } catch {
    throw Error('请填写网关完整地址，例如 http://127.0.0.1:8787')
  }
  if (
    u.username ||
    u.password ||
    u.hash ||
    u.search ||
    u.pathname !== '/' ||
    !(
      u.protocol === 'https:' ||
      (u.protocol === 'http:' && ['127.0.0.1', 'localhost'].includes(u.hostname))
    )
  )
    throw Error('需要 HTTPS 网关地址。仅本机支持 HTTP，请勿带路径或参数。')
  return u.origin
}
export function validateServer(config: Server) {
  if (!/^[!-~]{24,256}$/.test(config.token) || /^sk-/i.test(config.token))
    throw Error('使用独立的 STUDY_TOKEN，不要填写厂商 API 密钥。')
  return { url: endpoint(config.url), token: config.token }
}
const response = z.object({
  provider: z.string().max(140),
  answer: z.string().min(1).max(1600),
  citations: z.array(z.string()).max(4),
  next: z.string().max(1000),
  reference: z.string().max(1000),
  calculation: calculation.optional(),
})
export type ResponseData = z.infer<typeof response>
const gatewayErrors: Record<string, string> = {
  code_invalid: '连接码无效或已失效。回到启动窗口，按回车获取新码。',
  session_limit: '本次演示次数已用完。请联系启动网关的人，或使用本机辅导。',
  provider_auth: 'DeepSeek 未接受密钥。请在电脑的 server/.env 核对密钥并重启。',
  provider_balance: 'DeepSeek 账户余额不足。可以改用本机辅导。',
  provider_config: '服务商不接受当前模型或参数。请检查服务端配置。',
  provider_access: '模型服务未授权。请核对账号和可用模型。',
  provider_busy: '模型服务暂时繁忙。不会自动重试。',
  model_empty: '模型没有返回正文。未写入问答，也不会自动重试。',
  model_length: '模型回复被截断。可以缩短材料后手动重试。',
  model_changed: '网关的模型已经更换。请重新连接并核对去向。',
  incomplete_check: '这次换题不完整或提前给出了参考。请换一种表述，或先用本机提示。',
  missing_amount:
    '缺少实际金额。下标、期次和循环次数不能当作金额。请选入带金额和单位的原句，或改问计算方法。',
  unverified_sources: '这次引用或判断缺少已确认的原句支持，未保存。请补充依据或使用本机提示。',
  hint_inconsistent: '提示没有问到关键条件，或与原句有冲突，已拦截。可先用本机提示。',
  hint_too_direct: '这条提示可能直接给出答案，已拦截。',
  timeout: '模型响应超时。请核对网络，不会自动补发。',
}
async function post(
  url: string,
  path: string,
  payload: unknown,
  signal: AbortSignal,
  token?: string,
) {
  const reply = await fetch(url + '/v1/' + path, {
    method: 'POST',
    credentials: 'omit',
    cache: 'no-store',
    redirect: 'error',
    referrerPolicy: 'no-referrer',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: 'Bearer ' + token } : {}),
    },
    body: JSON.stringify(payload),
    signal,
  })
  if (!reply.ok) {
    const reason = (await reply.json().catch(() => null)) as { error?: unknown } | null
    const code = reason?.error
    if (typeof code === 'string' && Object.hasOwn(gatewayErrors, code))
      throw Error(gatewayErrors[code])
    if (reply.status === 401) throw Error('网关口令不正确或启动窗口已关闭，请重新连接。')
    if (reply.status === 403) throw Error('网关未授权当前站点。')
    if (reply.status === 404) throw Error('此网关不支持该操作，请核对地址和网关版本。')
    if (reply.status === 429) throw Error('请求较多，稍后再试。')
    if (reply.status === 502) throw Error('模型返回的引用或提示未通过检查。可以先用本机提示。')
    throw Error('暂时无法取得回复。资料仍在本机，可使用本机提示。')
  }
  return reply.json()
}

const meta = z.object({
  provider: z.enum(['DeepSeek', 'Ollama']),
  model: z
    .string()
    .regex(/^[a-zA-Z0-9_:./-]{1,54}$/)
    .refine((v) => !/^sk-/i.test(v)),
  remaining: z.number().int().nonnegative().nullable(),
  capabilities: z.array(z.string().max(30)).max(24),
})
export type GatewayInfo = z.infer<typeof meta>
export const targetName = (info?: GatewayInfo) => (info ? info.provider + ' / ' + info.model : '')
export const sameComputer = (url: string) => /^http:\/\/127\.0\.0\.1:\d+$/.test(url)
export async function pairLocal(
  origin: string,
  code: string,
  signal: AbortSignal,
): Promise<Server> {
  if (!sameComputer(origin) || !/^\d{8}$/.test(code)) throw Error('请从本机网页输入 8 位连接码。')
  const val = await post(origin, 'pair', { code }, signal)
  const checked = meta.extend({ token: z.string() }).safeParse(val)
  if (!checked.success) throw Error('无法识别本机网关。请检查启动窗口。')
  return { ...validateServer({ url: origin, token: checked.data.token }), info: meta.parse(val) }
}
export async function inspectGateway(config: Server, signal: AbortSignal): Promise<GatewayInfo> {
  const { url, token } = validateServer(config)
  const info = meta.safeParse(await post(url, 'status', {}, signal, token))
  if (!info.success) throw Error('返回的模型信息不完整，请检查网关版本。')
  return info.data
}
export async function ask(
  config: Server,
  mode: Mode | 'translate',
  question: string,
  sources: Quote[],
  signal: AbortSignal,
  attempt?: string,
) {
  const { url, token } = validateServer(config)
  if (
    !question.trim() ||
    question.length > 600 ||
    sources.length > 4 ||
    !sources.length ||
    sources.some((s) => !s.text.trim() || s.text.length > 320 || !/^S[1-9]\d{0,5}$/.test(s.id)) ||
    new Set(sources.map((s) => s.id)).size !== sources.length
  )
    throw Error('请选 1 至 4 句原文，并检查问题长度。')
  const step = mode === 'diagnose'
  if (step && (!attempt?.trim() || attempt.length > 900)) throw Error('请写下已经尝试的那一步。')
  const payload = {
    mode,
    question,
    sources,
    ...(step ? { attempt: attempt!.trim() } : {}),
    ...(config.info ? { target: targetName(config.info) } : {}),
  }
  const value = response.safeParse(await post(url, 'help', payload, signal, token))
  if (!value.success || value.data.citations.some((id) => !sources.some((q) => q.id === id)))
    throw Error('回答格式或引用无法核对，未写入记录。')
  const answer = value.data
  if (answer.calculation && (!step || !answer.citations.length)) throw Error('无法验证换题内容。')
  if (
    step &&
    (answer.citations.length
      ? !answer.next.trim() ||
        !answer.reference.trim() ||
        answer.next.includes(answer.reference) ||
        answer.answer.includes(answer.reference) ||
        answer.next.trim() === question.trim()
      : answer.next || answer.reference)
  )
    throw Error('换题或原句无法核对，未写入记录。')
  return answer
}
