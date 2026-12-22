// Offline source and resource checks. Works on either a Git clone or the GitHub ZIP.
import './check-courses.mjs'
import './check-resources.mjs'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { createReadStream, existsSync, readFileSync, readdirSync, statSync } from 'node:fs'
import { dirname, resolve, relative, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { strict as assert } from 'node:assert'

const root = fileURLToPath(new URL('..', import.meta.url))
const hashes = {
  'app/src/main/assets/models/chi_sim.traineddata':
    'a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730',
  'app/src/main/assets/models/eng.traineddata':
    '7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2',
  'app/src/main/assets/models/vosk-model-small-cn-0.22.zip':
    '3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba',
  'app/src/main/res/font/shiwen_display.ttf':
    '8f33c7a2cf6c3b010462def887c693217efa27d243aacc7d44c31843a1f89d80',
}
for (const [file, expected] of Object.entries(hashes)) {
  const digest = createHash('sha256')
  for await (const chunk of createReadStream(join(root, file))) digest.update(chunk)
  assert.equal(digest.digest('hex'), expected, file + ' differs from the shipped asset')
}
for (const file of [
  'gradlew',
  'gradlew.bat',
  'gradle/wrapper/gradle-wrapper.jar',
  'gradle/wrapper/gradle-wrapper.properties',
  'app/src/main/res/drawable-nodpi/flight.png',
  'app/src/main/AndroidManifest.xml',
  'core/src/main/kotlin/cn/shiwen/core/Models.kt',
  'server/.env.example',
  'server/index.mjs',
  'server/learning/contrast.mjs',
  'web/index.html',
  'web/package-lock.json',
  'web/scripts/prepare.mjs',
  'web/scripts/offline.mjs',
  'web/scripts/sw.template.js',
  'web/public/mark.svg',
  'web/src/main.tsx',
  'web/src/storage.ts',
  'web/src/phone.ts',
  'web/tests/web_harness.py',
  'LICENSE',
]) {
  assert(statSync(join(root, file)).size > 0, file + ' is empty')
}
execFileSync(process.execPath, [join(root, 'tools/check-curriculum.mjs')], { stdio: 'inherit' })
let links = 0
const docs = readdirSync(join(root, 'docs'), { recursive: true })
  .filter((name) => name.endsWith('.md'))
  .map((name) => 'docs/' + name)
for (const file of ['README.md', 'THIRD_PARTY_NOTICES.md', ...docs]) {
  const src = resolve(root, file)
  const md = readFileSync(src, 'utf8')
  // CommonMark allows angle brackets around paths with parentheses or spaces.
  for (const match of md.matchAll(/\]\((?:<([^>\n]+)>|([^)>\n]+))\)|<img\s+src="([^"]+)"/g)) {
    const ref = match[1] || match[2] || match[3]
    if (/^(?:https?:\/\/|#)/.test(ref)) continue
    const target = resolve(dirname(src), decodeURI(ref.split('#')[0]))
    assert(!relative(root, target).startsWith('..'), 'External path in ' + file)
    assert(existsSync(target), 'Broken local link in ' + file + ' to ' + ref)
    links++
  }
}
console.log('Verified bundled model and font hashes, build inputs and ' + links + ' local links.')
