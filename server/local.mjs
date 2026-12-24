import { existsSync, lstatSync, readdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { spawnSync } from 'node:child_process'
import { createInterface } from 'node:readline'
import { setup } from './setup.mjs'
import { provider } from './providers.mjs'
import { createGateway } from './app.mjs'
import { pairing, staticWeb } from './local-web.mjs'
import { configuration } from './configuration.mjs'

const web = new URL('../web/', import.meta.url)
const dist = fileURLToPath(new URL('dist/', web))
function build() {
  if (existsSync(dist)) {
    const entries = readdirSync(dist)
    if (!lstatSync(dist).isDirectory() || (entries.length && !entries.includes('index.html')))
      throw Error('无法确认 web/dist 是构建目录，请先检查。')
  }
  if (!process.env.npm_execpath) throw Error('请在仓库根目录运行 npm --prefix server run local')
  function run(...args) {
    const env = Object.fromEntries(
      Object.entries(process.env).filter(
        ([key]) => !/^(?:DEEPSEEK_|DASHSCOPE_|BAILIAN_|STUDY_|VITE_|OLLAMA_)/i.test(key),
      ),
    )
    const result = spawnSync(process.execPath, [process.env.npm_execpath, ...args], {
      cwd: web,
      env,
      stdio: 'ignore',
      windowsHide: true,
    })
    if (result.status !== 0)
      throw Error(
        args[0] === 'ci'
          ? '未能安装网页依赖。可在根目录执行 npm --prefix web ci --ignore-scripts 查看原因。'
          : '网页构建失败。可以在根目录执行 npm --prefix web run build 查看原因。',
      )
  }
  if (!existsSync(new URL('node_modules/', web))) {
    console.info('首次启动，正在安装锁定版本的网页依赖。')
    run('ci', '--ignore-scripts', '--no-audit', '--no-fund')
  }
  console.info('正在准备本机网页…')
  run('run', 'build')
}

async function main() {
  if (setup('bailian')) {
    console.info('已创建 server/.env。请在本机填写百炼北京的 DASHSCOPE_API_KEY，保存后再次启动。')
    process.exitCode = 1
    return
  }
  const { env, info, token, port, limit, origin } = configuration()
  build()
  const pair = pairing()
  const gateway = createGateway({
    token,
    ask: provider(env),
    webOrigin: origin,
    limit,
    metadata: info,
    local: { web: staticWeb(dist), pairing: pair },
  })
  await new Promise((resolve, reject) => {
    gateway.once('error', (error) => {
      reject(
        Error(
          error.code === 'EADDRINUSE'
            ? '端口已占用。请检查是否已运行拾问，或修改 server/.env 中的 PORT。'
            : '本机服务启动失败。',
        ),
      )
    })
    gateway.listen(port, '127.0.0.1', resolve)
  })
  console.info('拾问 · ' + origin + '/')
  console.info('模型配置  ' + info.provider + ' / ' + info.model + '　尚未向模型发请求。')
  console.info(
    '本次启动共享上限 ' + limit + ' 次，发往模型的失败请求也计入。停止并重启会重置次数。',
  )
  console.info(
    '浏览器打开上方地址，在「问 AI」或「我的」中连接。安卓 USB 转发命令为 adb reverse tcp:' +
      port +
      ' tcp:' +
      port,
  )
  let input
  if (process.stdin.isTTY && process.stdout.isTTY) {
    const issue = () =>
      console.info('一次性连接码  ' + pair.issue() + '　5 分钟有效，输入错误 5 次失效。')
    console.info('每台设备使用一个连接码。按回车换码，Ctrl+C 停止。请勿分享、录屏或粘贴密钥。')
    issue()
    input = createInterface({ input: process.stdin, output: process.stdout, historySize: 0 })
    input.on('line', issue)
  } else {
    console.info(
      '非交互终端不显示连接码。使用 server/.env 中的 STUDY_TOKEN 手动连接，或在本机交互终端启动。',
    )
  }
  function stop() {
    input?.close()
    gateway.close()
    gateway.closeAllConnections()
  }
  input?.once('SIGINT', stop)
  for (const name of ['SIGINT', 'SIGTERM']) process.once(name, stop)
}

main().catch((error) => {
  console.error(error.message)
  process.exitCode = 1
})
