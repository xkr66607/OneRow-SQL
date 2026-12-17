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
const hash = createHash('sha256')
for (const file of files) hash.update(file).update(await readFile(path.join(dir, file)))
const template = await readFile(new URL('./sw.template.js', import.meta.url), 'utf8')
const version = hash.update(template).digest('hex').slice(0, 14)
const app = files.filter(
  (f) => !f.startsWith('pack/') || ['pack/flight.png', 'pack/display.ttf'].includes(f),
)
const extras = files.filter((f) => !app.includes(f))
await writeFile(
  path.join(dir, 'sw.js'),
  template
    .replace('__VERSION__', version)
    .replace('__APP__', JSON.stringify(app))
    .replace('__EXTRAS__', JSON.stringify(extras)),
)
await writeFile(path.join(dir, '.nojekyll'), '')
console.log('offline', version, 'core', app.length, 'additional', extras.length)
