import { existsSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { database, issueEnrollment, unclaimed, cancelEnrollment } from './records.mjs'

const dir = resolve(
  process.env.STUDIO_DIR || fileURLToPath(new URL('../../work/study-studio/', import.meta.url)),
)
if (!process.stdout.isTTY) throw Error('仅在私人交互终端管理注册口令。')
const file = resolve(dir, 'studio.sqlite')
if (!existsSync(file)) throw Error('请先启动这台学习服务，检查数据目录。')
const db = database(file, readFileSync(resolve(dir, 'studio.key')))
const stamp = (ms) => new Date(ms).toLocaleString('zh-CN', { hour12: false })
try {
  const args = process.argv.slice(2)
  if (!args.length) {
    const pass = issueEnrollment(db)
    console.log('单人一次，失效时间 ' + stamp(pass.expires) + '，管理编号 ' + pass.ref)
    console.log('仅私下交给受邀人。勿放入网址、截图或代码。')
    console.log(pass.code)
  } else if (args[0] === 'list' && args.length === 1) {
    const passes = unclaimed(db)
    console.log('待使用 ' + passes.length + ' 枚')
    for (const p of passes) console.log(p.ref + '　有效至 ' + stamp(p.expires))
  } else if (args[0] === 'revoke' && args.length === 2 && /^[0-9a-f]{12}$/.test(args[1])) {
    console.log(cancelEnrollment(db, args[1]) ? '口令已撤销。' : '未找到待使用的口令。')
  } else throw Error('可直接签发，或附加 -- list 查看编号、-- revoke 12位管理编号 撤销。')
} finally {
  db.close()
}
