import { createServer } from 'node:http'
import { timingSafeEqual, createHash } from 'node:crypto'
import { GatewayIssue, allowedModes } from './providers.mjs'

const digest = (s) => createHash('sha256').update(s).digest()
const maxSize = 24000
function respond(res, status, value) {
  if (res.destroyed || res.headersSent) return
  res.writeHead(status, {
    'content-type': 'application/json; charset=utf-8',
    'cache-control': 'no-store',
    'x-content-type-options': 'nosniff',
    'content-security-policy': "default-src 'none'",
    'referrer-policy': 'no-referrer',
  })
  res.end(JSON.stringify(value))
}
const invalid = () => {
  throw new GatewayIssue(400, 'bad_request')
}
function validate(body) {
  if (!body || Object.keys(body).some((k) => !['question', 'mode', 'sources'].includes(k)))
    invalid()
  const { question, mode, sources } = body
  if (
    typeof question !== 'string' ||
    !question.trim() ||
    question.length > 600 ||
    !allowedModes.has(mode)
  )
    invalid()
  if (!Array.isArray(sources) || sources.length < 1 || sources.length > 4) invalid()
  if (mode === 'translate' && (sources.length !== 1 || sources[0]?.id !== 'S1')) invalid()
  const ids = new Set()
  for (const s of sources) {
    if (
      !s ||
      Object.keys(s).some((k) => k !== 'id' && k !== 'text') ||
      typeof s.id !== 'string' ||
      !/^S[1-9]\d{0,5}$/.test(s.id) ||
      ids.has(s.id) ||
      typeof s.text !== 'string' ||
      !s.text.trim() ||
      s.text.length > 320
    )
      invalid()
    ids.add(s.id)
  }
  return { question: question.trim(), mode, sources }
}

export function createGateway({
  token,
  ask,
  quota = 30,
  parallel = 2,
  timeout = 85000,
  clock = Date.now,
  webOrigin = '',
}) {
  if (!/^[!-~]{24,256}$/.test(token || '') || token.startsWith('sk-'))
    throw Error('Set a separate random STUDY_TOKEN (24–256 ASCII characters)')
  // CORS only controls browser access. All real requests still require the bearer token.
  if (webOrigin) {
    const u = new URL(webOrigin)
    const local = u.protocol === 'http:' && ['127.0.0.1', 'localhost'].includes(u.hostname)
    if (u.origin !== webOrigin || u.hostname.includes('*') || (!local && u.protocol !== 'https:'))
      throw Error('STUDY_WEB_ORIGIN must be one exact HTTPS origin or a local development origin')
  }
  const expected = digest('Bearer ' + token)
  let busy = 0,
    count = 0,
    window = clock()
  // Single team installation: one shared budget. No database, cookies, access logs or prompt cache.
  return createServer(
    { maxHeaderSize: 8192, requestTimeout: 15000, headersTimeout: 10000 },
    async (req, res) => {
      if (req.url === '/healthz' && req.method === 'GET') return respond(res, 200, { ready: true })
      const origin = req.headers.origin
      if (req.url === '/v1/help' && origin !== undefined) {
        res.setHeader('vary', 'Origin')
        if (!webOrigin || origin !== webOrigin) return respond(res, 403, { error: 'origin_denied' })
        res.setHeader('access-control-allow-origin', webOrigin)
        if (req.method === 'OPTIONS') {
          const names = (req.headers['access-control-request-headers'] || '')
            .toLowerCase()
            .split(',')
            .map((s) => s.trim())
            .filter(Boolean)
          if (
            req.headers['access-control-request-method'] !== 'POST' ||
            names.some((name) => !['content-type', 'authorization'].includes(name))
          ) {
            return respond(res, 403, { error: 'preflight_denied' })
          }
          res.writeHead(204, {
            'access-control-allow-methods': 'POST',
            'access-control-allow-headers': 'Content-Type, Authorization',
            'cache-control': 'no-store',
          })
          res.end()
          return
        }
      }
      if (req.url !== '/v1/help' || req.method !== 'POST')
        return respond(res, 404, { error: 'not_found' })
      if (!timingSafeEqual(digest(req.headers.authorization || ''), expected))
        return respond(res, 401, { error: 'unauthorized' })
      if (!/^application\/json(?:\s*;|$)/i.test(req.headers['content-type'] || ''))
        return respond(res, 415, { error: 'json_required' })
      if (Number(req.headers['content-length'] || 0) > maxSize)
        return respond(res, 413, { error: 'too_large' })
      const controller = new AbortController()
      const abort = () => controller.abort()
      let acquired = false,
        timer
      try {
        const chunks = []
        let size = 0
        for await (const c of req) {
          size += c.length
          if (size > maxSize) return respond(res, 413, { error: 'too_large' })
          chunks.push(c)
        }
        let parsed
        try {
          parsed = JSON.parse(Buffer.concat(chunks).toString('utf8'))
        } catch {
          invalid()
        }
        const task = validate(parsed)
        if (clock() - window >= 60000) {
          count = 0
          window = clock()
        }
        if (busy >= parallel || count >= quota) return respond(res, 429, { error: 'try_later' })
        busy++
        count++
        acquired = true
        res.once('close', abort)
        timer = setTimeout(abort, timeout)
        const result = await ask(task, controller.signal)
        if (controller.signal.aborted) throw new GatewayIssue(504, 'timeout')
        respond(res, 200, result)
      } catch (error) {
        if (controller.signal.aborted) respond(res, 504, { error: 'timeout' })
        else if (error instanceof GatewayIssue) respond(res, error.status, { error: error.code })
        else respond(res, 503, { error: 'provider_unavailable' })
      } finally {
        clearTimeout(timer)
        res.off('close', abort)
        if (acquired) busy--
      }
    },
  )
}
