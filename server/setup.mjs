import { randomBytes } from 'node:crypto'
import { writeFileSync } from 'node:fs'

const token = randomBytes(32).toString('hex')
const local =
  'STUDY_TOKEN=' + token + '\nSTUDY_PROVIDER=ollama\nOLLAMA_MODEL=qwen2.5:7b\nPORT=8787\n'
try {
  writeFileSync(new URL('.env', import.meta.url), local, { flag: 'wx', mode: 0o600 })
  console.info('已生成 server/.env。请私下将 STUDY_TOKEN 填到手机的「我的 → 模型服务」。')
} catch (e) {
  if (e.code === 'EEXIST') console.info('server/.env 已存在，保留原配置。')
  else throw e
}
