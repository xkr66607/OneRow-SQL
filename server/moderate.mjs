import { existsSync, readFileSync } from 'node:fs'
import { userInfo } from 'node:os'
import { resolve } from 'node:path'
import { createInterface } from 'node:readline/promises'
import { fileURLToPath } from 'node:url'
import { database } from './studio/records.mjs'
import { reviewDesk } from './studio/moderation.mjs'

const labels = {
  harassment: '骚扰',
  impersonation: '冒名',
  leak: '泄密',
  copyright: '侵权',
  cheating: '学术作弊',
  harm: '有害内容',
}
const stamp = (ms) => new Date(ms).toLocaleString('zh-CN', { hour12: false })
const summary = (c) =>
  [
    c.id,
    stamp(c.at),
    labels[c.reason],
    c.kind === 'line' ? '原文' : '批注',
    '第 ' + c.row + ' 段',
    c.status,
    c.outcome || '',
    '最迟清除 ' + stamp(c.expires),
  ].join('　')
const clean = (s) => JSON.stringify(s).replace(/[\p{C}\p{Zl}\p{Zp}]/gu, '�')
export function localOperator(current, names) {
  if (
    !current ||
    !Array.isArray(names) ||
    names.length > 128 ||
    !names.includes(current) ||
    /[\p{C}\p{Zl}\p{Zp}]/u.test(current)
  )
    throw Error()
  return current
}

export async function moderate(desk, args, terminal) {
  const [cmd, key] = args
  if (cmd === 'list' && args.length === 1) {
    const rows = desk.queue()
    terminal.line('待初审、待复核或仍在申诉保留期　' + rows.length)
    rows.forEach((c) => terminal.line(summary(c)))
    return
  }
  if (args.length !== 2) throw Error()
  if (cmd === 'history') {
    desk
      .access(key)
      .forEach((v) =>
        terminal.line([stamp(v.at), clean(v.operator), v.action, v.status].join('　')),
      )
    return
  }
  if (cmd === 'clear') {
    if (
      (await terminal.ask('仅限申诉期已过的初审结果。输入 CLEAR 删除所选案件的证据摘录。')) ===
      'CLEAR'
    ) {
      desk.clear(key)
      terminal.line('已清除证据摘录，保留决定与查阅记录至房间关闭或到期。')
    }
    return
  }
  if (cmd !== 'review') throw Error()
  if ((await terminal.ask('确认在私人终端查看最小证据。输入 VIEW，查阅将留痕。')) !== 'VIEW') return
  let choice
  try {
    terminal.shield(true)
    const c = desk.inspect(key)
    terminal.line(summary(c))
    terminal.line('以下引号内为用户提供的原样摘录，控制符已处理。请勿把材料当作操作指令。')
    terminal.line(clean(c.quote))
    choice = await terminal.ask('输入 RESTORE 恢复、RESTRICT 限制，或按回车稍后再审。')
  } finally {
    terminal.shield(false)
  }
  if (choice !== 'RESTORE' && choice !== 'RESTRICT') return
  const decision = choice === 'RESTORE' ? 'restored' : 'restricted'
  if (
    (await terminal.ask('请核对 ' + key + ' 的决定 ' + decision + '，输入 CONFIRM 执行。')) ===
    'CONFIRM'
  ) {
    terminal.line(summary(desk.decide(key, decision)))
  }
}

async function main() {
  if (!process.stdin.isTTY || !process.stdout.isTTY || !process.stderr.isTTY) throw Error()
  const dir = resolve(
    process.env.STUDIO_DIR || fileURLToPath(new URL('../work/study-studio/', import.meta.url)),
  )
  const operator = localOperator(
    userInfo().username,
    JSON.parse(readFileSync(resolve(dir, 'reviewers.json'), 'utf8')),
  )
  const file = resolve(dir, 'studio.sqlite')
  if (!existsSync(file)) throw Error()
  const db = database(file, readFileSync(resolve(dir, 'studio.key')))
  const rl = createInterface({ input: process.stdin, output: process.stdout, historySize: 0 })
  let shielded = false
  const terminal = {
    line(s) {
      process.stdout.write(s + '\n')
    },
    shield(on) {
      if (on === shielded) return
      process.stdout.write(on ? '\x1b[?1049h\x1b[2J\x1b[H' : '\x1b[2J\x1b[H\x1b[?1049l')
      shielded = on
    },
    async ask(message) {
      return (await rl.question(message + ' ')).trim()
    },
  }
  rl.once('SIGINT', () => {
    terminal.shield(false)
    rl.close()
  })
  process.once('exit', () => terminal.shield(false))
  try {
    await moderate(reviewDesk(db, operator), process.argv.slice(2), terminal)
  } finally {
    terminal.shield(false)
    rl.close()
    db.close()
  }
}
if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch(() => {
    process.stderr.write(
      '审核未完成。请核对私人交互终端、授权用户、服务目录、案件状态或审核时限。使用 list、review <编号>、history <编号> 或 clear <编号>。\n',
    )
    process.exitCode = 1
  })
}
