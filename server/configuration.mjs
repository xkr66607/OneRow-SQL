import { lstatSync, readFileSync } from 'node:fs'
import { parseEnv } from 'node:util'
import { modelConfig } from './providers.mjs'

export function configuration(file = new URL('.env', import.meta.url)) {
  let env
  try {
    if (!lstatSync(file).isFile()) throw Error()
    env = parseEnv(readFileSync(file, 'utf8').replace(/^\uFEFF/, ''))
  } catch {
    throw Error(
      '请先在仓库根目录运行 npm --prefix server run setup:deepseek，检查 server/.env 是否可读。',
    )
  }
  const info = modelConfig(env)
  const token = env.STUDY_TOKEN
  if (!/^[!-~]{24,256}$/.test(token || '') || /^sk-/i.test(token))
    throw Error('server/.env 需要独立的 STUDY_TOKEN。请使用初始化脚本生成的随机口令。')
  const port = Number(env.PORT || 8787)
  if (!Number.isSafeInteger(port) || port < 1024 || port > 65535)
    throw Error('请在 server/.env 选用 1024 到 65535 之间的 PORT。')
  const limit = Number(env.STUDY_DEMO_LIMIT || '20')
  if (!Number.isSafeInteger(limit) || limit < 1 || limit > 10000)
    throw Error('STUDY_DEMO_LIMIT 应为 1 到 10000 之间的整数。')
  return { env, token, port, limit, info, origin: 'http://127.0.0.1:' + port }
}
