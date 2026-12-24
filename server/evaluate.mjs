import { mkdirSync, lstatSync, writeFileSync, realpathSync } from 'node:fs'
import { resolve, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { configuration } from './configuration.mjs'
import { modelConfig, provider, GatewayIssue } from './providers.mjs'
import { cases as base, followup, paired } from './learning/cases.mjs'

const args = process.argv.slice(2)
async function evaluate() {
  const unique = new Set(args.map((arg) => arg.split('=')[0]))
  if (
    unique.size !== args.length ||
    args.some(
      (arg) =>
        !/^(?:--live|--set=(?:base|followup|paired)|--count=[1-9][0-9]*|--case=[a-z0-9-]{1,48}|--ollama=[a-zA-Z0-9_:./-]{1,54})$/.test(
          arg,
        ),
    )
  ) {
    throw Error(
      '参数无效或重复。可选 --set=base、--set=followup 或 --set=paired，可用 --case=样例编号 筛选一条，联调用 --live --count=1，本地模型应写成 --ollama=模型名。未读取配置或发送请求。',
    )
  }
  const setName = args.find((arg) => arg.startsWith('--set='))?.slice(6) || 'base'
  const all = { base, followup, paired }[setName]
  const id = args.find((arg) => arg.startsWith('--case='))?.slice(7)
  const cases = id ? all.filter((row) => row.id === id) : all
  if (!cases.length) throw Error('该组没有此样例。未读取密钥或发送资料。')
  if (!args.includes('--live')) {
    console.info('预览自编样例。没有读取密钥或发送资料。')
    for (const row of cases) console.info(row.id, row.question, row.criterion)
    console.info(
      '如需实测，运行 npm --prefix server run review -- --set=' +
        setName +
        (id ? ' --case=' + id : '') +
        ' --live --count=' +
        cases.length +
        '。每个样例单独调用一次，可能计费。',
    )
    return
  }
  const n = Number(args.find((s) => s.startsWith('--count='))?.slice(8))
  if (!Number.isInteger(n) || n < 1 || n > cases.length)
    throw Error('请显式设置 --count=1 到 --count=' + cases.length)
  const local = args.find((s) => s.startsWith('--ollama='))?.slice(9)
  const env = local ? { STUDY_PROVIDER: 'ollama', OLLAMA_MODEL: local } : configuration().env
  const service = modelConfig(env)
  const ask = provider(env)
  const root = realpathSync(fileURLToPath(new URL('../', import.meta.url)))
  const folder = resolve(root, 'work', 'step-reviews')
  for (const dir of [join(root, 'work'), folder]) {
    mkdirSync(dir, { recursive: true })
    if (lstatSync(dir).isSymbolicLink() || realpathSync(dir) !== dir)
      throw Error('请检查本地评测目录。')
  }
  const started = new Date().toISOString()
  const file = join(folder, started.replaceAll(':', '-') + '.json')
  const runs = []
  console.info(
    service.provider,
    service.model,
    '自编样例最多请求',
    n,
    '次。独立于演示网关，不自动重试。',
  )
  for (const row of cases.slice(0, n)) {
    const { id, criterion, ...task } = row
    const record = { id, task, criterion }
    const start = Date.now()
    try {
      record.reply = await ask(task, AbortSignal.timeout(85_000))
      record.state = record.reply.provider.startsWith('网关规则')
        ? 'rule-fallback'
        : record.reply.citations.length
          ? 'returned'
          : 'no-evidence'
    } catch (error) {
      record.state = error instanceof GatewayIssue ? error.code : 'connection'
    }
    record.millis = Date.now() - start
    record.humanReview = {
      onTopic: null,
      supported: null,
      avoidsGivingAnswer: null,
      solvable: null,
      notes: '',
    }
    runs.push(record)
    console.info(id, record.state, record.millis + ' ms')
    if (
      [
        'provider_auth',
        'provider_balance',
        'provider_access',
        'provider_config',
        'provider_busy',
        'provider_unavailable',
        'connection',
      ].includes(record.state)
    ) {
      process.exitCode = 1
      break
    }
  }
  const report = JSON.stringify({ started, setName, service, runs }, null, 2)
  if ([env.DEEPSEEK_API_KEY, env.DASHSCOPE_API_KEY, env.STUDY_TOKEN].some((s) => s && report.includes(s)))
    throw Error('评测内容含疑似口令，未写入。')
  writeFileSync(file, report + '\n', { encoding: 'utf-8', flag: 'wx', mode: 0o600 })
  console.info('已写入', file, '。结果只含自编材料。请逐条人工审阅，不能按接口返回数计教学正确率。')
}
evaluate().catch((error) => {
  console.error(error.message)
  process.exitCode = 1
})
