import { randomBytes } from 'node:crypto'
import { writeFileSync } from 'node:fs'

const token = randomBytes(32).toString('hex')
const local =
  'STUDY_TOKEN=' + token + '\nSTUDY_PROVIDER=ollama\nOLLAMA_MODEL=qwen2.5:7b\nPORT=8787\n# STUDY_WEB_ORIGIN=http://127.0.0.1:5173\n'
try {
  writeFileSync(new URL('.env', import.meta.url), local, { flag: 'wx', mode: 0o600 })
  console.info('已生成 server/.env。配置自己的模型和可选的 STUDY_WEB_ORIGIN。仅将 STUDY_TOKEN 填入拾问的模型服务设置。')
} catch (e) {
  if (e.code === 'EEXIST') console.info('server/.env 已存在，保留原配置。')
  else throw e
}
