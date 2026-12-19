import { z } from 'zod'
import type { Mode } from './model.ts'
export type Server = { url: string; token: string }
export type Quote = { id: string; text: string }
export const modes = {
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
  if (!/^[!-~]{24,256}$/.test(config.token) || config.token.startsWith('sk-'))
    throw Error('使用独立的 STUDY_TOKEN，不要填写厂商 API 密钥。')
  return { url: endpoint(config.url), token: config.token }
}
const response = z.object({
  provider: z.string().max(140),
  answer: z.string().min(1).max(1600),
  citations: z.array(z.string()).max(4),
  next: z.string().max(1000),
  reference: z.string().max(1000),
})
export type ResponseData = z.infer<typeof response>
export async function ask(
  config: Server,
  mode: Mode | 'translate',
  question: string,
  sources: Quote[],
  signal: AbortSignal,
) {
  const { url, token } = validateServer(config)
  if (
    !question.trim() ||
    question.length > 600 ||
    sources.length > 4 ||
    !sources.length ||
    sources.some((s) => !s.text.trim() || s.text.length > 320 || !/^S[1-9]\d{0,5}$/.test(s.id))
  )
    throw Error('请选 1 至 4 句原文，并检查问题长度。')
  const reply = await fetch(url + '/v1/help', {
    method: 'POST',
    credentials: 'omit',
    cache: 'no-store',
    redirect: 'error',
    referrerPolicy: 'no-referrer',
    headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token },
    body: JSON.stringify({ mode, question, sources }),
    signal,
  })
  if (!reply.ok)
    throw Error(
      reply.status === 401
        ? '网关口令不正确。'
        : reply.status === 403
          ? '网关未授权当前站点。'
          : reply.status === 429
            ? '请求较多，稍后再试。'
            : reply.status === 502
              ? '模型返回的引用或提示未通过检查。可以先用本机提示。'
              : '暂时无法取得解释。资料仍在本机，可使用本机提示。',
    )
  const value = response.safeParse(await reply.json())
  if (!value.success || value.data.citations.some((id) => !sources.some((q) => q.id === id)))
    throw Error('回答格式或引用无法核对，未写入记录。')
  return value.data
}
