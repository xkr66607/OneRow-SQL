// A loopback test harness. No credentials or endpoints from the environment.
// The default runs the real adapter against an in-process response, never the paid API.
import { once } from 'node:events'
import { fileURLToPath } from 'node:url'
import { randomBytes } from 'node:crypto'
import { pairing, staticWeb } from '../../server/local-web.mjs'
import { createGateway } from '../../server/app.mjs'
import { provider, modelConfig } from '../../server/providers.mjs'

const port = Number(process.argv[2])
if (!Number.isInteger(port) || port < 1024 || port > 65535) throw Error('test port required')
const live = process.argv[3] === 'ollama'
const bailian = process.env.SHIWEN_TEST_BAILIAN === '1'
if (bailian && live) throw Error('Bailian tests require the in-process mock')
const token = randomBytes(32).toString('hex')
const env = live
  ? { STUDY_PROVIDER: 'ollama', OLLAMA_MODEL: process.argv[4] }
  : bailian
    ? { STUDY_PROVIDER: 'bailian', DASHSCOPE_API_KEY: randomBytes(32).toString('hex') }
    : { STUDY_PROVIDER: 'deepseek', DEEPSEEK_API_KEY: randomBytes(32).toString('hex') }
// Assert the complete outgoing selection before either upstream. The reply may cite a subset.
const checked = async (url, options) => {
  const body = JSON.parse(options.body)
  if (
    bailian &&
    (url !== 'https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions' ||
      options.headers.authorization !== 'Bearer ' + env.DASHSCOPE_API_KEY ||
      body.model !== 'deepseek-v4.1-flash-1214' ||
      body.enable_thinking !== false ||
      'thinking' in body ||
      body.response_format?.type !== 'json_object')
  ) {
    return new Response('', { status: 400 })
  }
  const data = JSON.parse(body.messages[1].content)
  if (
    data.attempt !== '我把两个三角形的面积直接相加，得到 1。' ||
    Object.keys(data).sort().join(',') !== 'attempt,question,sources' ||
    data.question !== '为什么这个定积分是零，面积却不为零？' +
      (!live && process.env.SHIWEN_TEST_STYLE==='contrast' ? '\n讲解方式 · 请用两个只改变一个条件的情况引导我比较。' : '') ||
    data.sources.length !== 2 ||
    data.sources[0].id !== 'S1' ||
    data.sources[1].id !== 'S2' ||
    data.sources[0].text !== 'y=x 在 [−1,1] 的定积分为 0。' ||
    data.sources[1].text !== '分开负半轴和正半轴，两块直角三角形面积各为 1/2，总面积 1。' ||
    JSON.stringify(data).includes('不应出现')
  ) {
    return new Response('', { status: 400 })
  }
  if (live) return fetch(url, options)
  return Response.json({
    choices: [
      {
        finish_reason: 'stop',
        message: {
          content: JSON.stringify({
            answer: '你把两个三角形相加时，考虑横轴下方那一块的符号了吗？',
            citations: data.sources.map((s) => s.id),
            next: '',
            reference: '',
          }),
        },
      },
    ],
  })
}
const link = pairing()
// Use the selected staging build for local end-to-end checks. The default
// verifies the distributable web folder, including its service worker.
const stage = process.env.SHIWEN_STEP_STAGE
if (stage && !/^[a-z0-9-]+\/static-[a-z0-9-]+$/i.test(stage)) throw Error('invalid test build')
const root = new URL(stage ? '../../work/' + stage + '/' : '../dist/', import.meta.url)
const local = { web: staticWeb(fileURLToPath(root)), pairing: link }
const gateway = createGateway({
  token,
  local,
  webOrigin: 'http://127.0.0.1:' + port,
  ask: provider(env, checked),
  metadata: modelConfig(env),
  limit: 1,
}).listen(port, '127.0.0.1')
await once(gateway, 'listening')
process.stdin.on('end', () => {
  gateway.close()
  gateway.closeAllConnections()
})
process.stdin.resume()
// Only the parent runner reads this pipe. Never persist or echo a code to a user terminal.
if (process.stdout.isTTY) {
  gateway.close()
  process.exitCode = 2
} else process.stdout.write(link.issue() + '\n')
