import { readFile, readdir, writeFile } from 'node:fs/promises'
import { createHash } from 'node:crypto'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
const dir = fileURLToPath(new URL('../dist/', import.meta.url))
const files = (await readdir(dir, { recursive: true, withFileTypes: true }))
  .filter((e) => e.isFile())
  .map((e) => path.relative(dir, path.join(e.parentPath, e.name)).split(path.sep).join('/'))
  .filter((f) => f !== 'sw.js' && f !== '.nojekyll')
  .sort()
const integrity = new Map()
for (const file of files) {
  const bytes = await readFile(path.join(dir, file))
  integrity.set(file, 'sha256-' + createHash('sha256').update(bytes).digest('base64'))
}
const manifest = (names) => JSON.stringify(names.map((n) => [n, integrity.get(n)]))
const template = await readFile(new URL('./sw.template.js', import.meta.url), 'utf8')
const app = files.filter(
  (f) =>
    !f.startsWith('pack/') ||
    ['pack/flight.png', 'pack/display.ttf', 'pack/version.txt', 'pack/NOTICE.txt'].includes(f),
)
const extras = files.filter((f) => !app.includes(f))
// Include the required/optional grouping as well as all file hashes in the cache identifier.
const worker = template.replace('__APP__', manifest(app)).replace('__EXTRAS__', manifest(extras))
const version = createHash('sha256').update(worker).digest('hex').slice(0, 14)
await writeFile(path.join(dir, 'sw.js'), worker.replace('__VERSION__', version))
await writeFile(path.join(dir, '.nojekyll'), '')
console.log('offline', version, 'core', app.length, 'additional', extras.length)
