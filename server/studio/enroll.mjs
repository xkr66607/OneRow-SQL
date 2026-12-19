import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const dir = resolve(
  process.env.STUDIO_DIR || fileURLToPath(new URL('../../work/study-studio/', import.meta.url)),
)
if (!process.stdout.isTTY) throw Error('仅在私人交互终端查看注册口令。')
const token = readFileSync(resolve(dir, 'enroll.key'))
if (token.length !== 32) throw Error('Invalid enrollment key')
console.log('只发给允许注册的成员，勿放到网页、截图或代码中。')
console.log(token.toString('base64url'))
