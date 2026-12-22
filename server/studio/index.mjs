import { mkdirSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { randomBytes } from 'node:crypto'
import { createStudio } from './rpc.mjs'
import { staticWeb } from '../local-web.mjs'
import { provider, modelConfig } from '../providers.mjs'

const dir = resolve(
  process.env.STUDIO_DIR || fileURLToPath(new URL('../../work/study-studio/', import.meta.url)),
)
const db = resolve(dir, 'studio.sqlite')
const key = resolve(dir, 'studio.key')
const port = Number(process.env.STUDIO_PORT || 8789)
if (!Number.isInteger(port) || port < 1024 || port > 65535) throw Error('Invalid STUDIO_PORT')
const host = '127.0.0.1:' + port
mkdirSync(dir, { recursive: true, mode: 0o700 })
if (!existsSync(db) && !existsSync(key)) writeFileSync(key, randomBytes(32), { flag: 'wx', mode: 0o600 })
const withModel=process.argv.includes('--with-ai')
const withWeb=process.argv.includes('--with-web')
const daily=Number(process.env.STUDIO_AI_DAILY||5)
const limit=Number(process.env.STUDY_DEMO_LIMIT||20)
const app = createStudio({
  model: withModel ? {ask:provider(), info:modelConfig(process.env), daily, limit}:null,
  web: withWeb ? staticWeb(fileURLToPath(new URL('../../web/dist/',import.meta.url))) : null,
  location: db,
  key: readFileSync(key),
  webOrigin: process.env.STUDIO_WEB_ORIGIN || (withWeb ? 'http://'+host : 'http://127.0.0.1:4173'),
  host,
})
app.listen(port, '127.0.0.1', () => {
  console.info('拾问共读服务 · http://' + host + ' · 仅本机监听')
  if(withModel)console.info('已启用登录后的模型访问，每账号每天最多 '+daily+' 次，本次进程合计最多 '+limit+' 次。')
  if(withWeb)console.info('学习入口  http://'+host+'/#/studio')
  console.info('管理员在私人终端运行 npm --prefix server run enroll，每人签发一个 30 分钟内有效的单次注册口令。')
})
for (const name of ['SIGINT', 'SIGTERM']) process.once(name, () => app.close())
