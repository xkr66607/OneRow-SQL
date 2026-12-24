import { provider, GatewayIssue } from './providers.mjs'
import { configuration } from './configuration.mjs'

let settings
try {
  settings = configuration()
} catch (e) {
  console.error(e.message)
  process.exitCode = 1
}
if (settings) {
  const { info, env, origin, limit } = settings
  console.info(
    '配置可读  ' +
      info.provider +
      ' / ' +
      info.model +
      '　' +
      origin +
      '　本机演示上限 ' +
      limit +
      ' 次',
  )
  if (!process.argv.includes('--live')) {
    console.info('只检查了本机设置，未发送请求。密钥有效性、余额和回答质量仍需实际调用验证。')
  } else {
    console.info('只发一次自编题目，模型可能计费。此命令不读取资料库，也不占用演示网关次数。')
    const task = {
      mode: 'diagnose',
      question: '为什么这个定积分为零，面积却不为零？',
      attempt: '我把两个三角形的面积直接相加，得到 1。',
      sources: [
        { id: 'S1', text: '定积分累加带方向的量，横轴以下的部分取负号。' },
        { id: 'S2', text: 'y=x 在区间 [-1,1] 上的两个三角形各有一半单位的几何面积。' },
      ],
    }
    try {
      const result = await provider(env)(task, AbortSignal.timeout(85_000))
      if (!result.citations.length || !result.next || !result.reference)
        throw new GatewayIssue(502, 'incomplete_check')
      console.info(
        '已收到符合接口要求的回复。引用 ' + result.citations.join('、') + '。请自行判断教学效果。',
      )
      console.info('提示  ' + result.answer)
      console.info('新题  ' + result.next)
    } catch (e) {
      const messages = {
        provider_auth:
          env.STUDY_PROVIDER === 'bailian'
            ? '百炼未接受密钥。请核对北京地域的 DASHSCOPE_API_KEY 和业务空间。'
            : '服务商未接受密钥。请在本机核对 DEEPSEEK_API_KEY。',
        provider_balance: '账户余额不足。',
        provider_access: '该账号无权使用所选服务。',
        provider_config: '模型名或参数不被接受。',
        provider_busy: '服务商限流，请稍后手动重试。',
        incomplete_check: '模型没有给出可核对的新题。',
        unverified_sources: '引用无法核对。',
      }
      const code = e instanceof GatewayIssue ? e.code : 'connection'
      console.error(
        '未完成验证  ' +
          code +
          '　' +
          (messages[code] || '请核对网络、模型配置或上游响应。没有自动重试。'),
      )
      process.exitCode = 1
    }
  }
}
