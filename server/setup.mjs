import { randomBytes } from 'node:crypto'
import { writeFileSync } from 'node:fs'
import { pathToFileURL } from 'node:url'

export function setup(deep, file = new URL('.env', import.meta.url)) {
  const config = [
    '# 只在本机编辑。不要分享此文件，改动后请重启拾问。',
    'STUDY_PROVIDER=' + (deep ? 'deepseek' : 'ollama'),
    'DEEPSEEK_API_KEY=',
    'DEEPSEEK_MODEL=deepseek-flash',
    'OLLAMA_MODEL=qwen2.5:7b',
    'PORT=8787',
    '# 本机演示每次启动允许的生成请求上限，连接网关不占次数。',
    'STUDY_DEMO_LIMIT=20',
    '# 以下长口令仅用于手动连接独立网关。本机启动可直接使用一次性连接码。',
    'STUDY_TOKEN=' + randomBytes(32).toString('hex'),
    '# STUDY_WEB_ORIGIN=http://127.0.0.1:5173',
    '',
  ].join('\n')
  try {
    writeFileSync(file, config, { flag: 'wx', mode: 0o600 })
    return true
  } catch (e) {
    if (e.code === 'EEXIST') return false
    throw e
  }
}

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
  const deep = process.argv.includes('--deepseek')
  console.info(
    setup(deep)
      ? deep
        ? '已创建 server/.env。填好 DEEPSEEK_API_KEY 后运行 npm --prefix server run local。'
        : '已创建 server/.env，默认使用本机 Ollama。'
      : 'server/.env 已存在，保留全部原配置。',
  )
}
