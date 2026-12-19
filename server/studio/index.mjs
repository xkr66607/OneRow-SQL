import { mkdirSync, existsSync, readFileSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { randomBytes } from 'node:crypto'
import { createStudio } from './rpc.mjs'

const dir = resolve(
  process.env.STUDIO_DIR || fileURLToPath(new URL('../../work/study-studio/', import.meta.url)),
)
const db = resolve(dir, 'studio.sqlite')
const key = resolve(dir, 'studio.key')
const auth = resolve(dir, 'enroll.key')
const port = Number(process.env.STUDIO_PORT || 8789)
if (!Number.isInteger(port) || port < 1024 || port > 65535) throw Error('Invalid STUDIO_PORT')
const host = '127.0.0.1:' + port
mkdirSync(dir, { recursive: true, mode: 0o700 })
if (!existsSync(db)) {
  for (const file of [key, auth])
    if (!existsSync(file)) writeFileSync(file, randomBytes(32), { flag: 'wx', mode: 0o600 })
}
const enroll = readFileSync(auth)
if (enroll.length !== 32) throw Error('Invalid enrollment key')
const app = createStudio({
  location: db,
  key: readFileSync(key),
  enroll: enroll.toString('base64url'),
  webOrigin: process.env.STUDIO_WEB_ORIGIN || 'http://127.0.0.1:4173',
  host,
})
app.listen(port, '127.0.0.1', () => {
  console.info('拾问共读服务 · http://' + host + ' · 仅本机监听')
  console.info('开发者在可信电脑运行 npm --prefix server run enroll 获取注册口令。')
})
for (const name of ['SIGINT', 'SIGTERM']) process.once(name, () => app.close())
