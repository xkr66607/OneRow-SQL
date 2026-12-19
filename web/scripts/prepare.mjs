// Bundle only the public resources needed for the web client. No models are downloaded at run time.
import { buildVoice } from './voice-pack.mjs'
import { mkdir, copyFile, cp, readFile, writeFile, lstat } from 'node:fs/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { createHash } from 'node:crypto'
const web = fileURLToPath(new URL('../', import.meta.url))
const dest = path.join(web, 'public/pack')
await mkdir(dest, { recursive: true })
if ((await lstat(dest)).isSymbolicLink()) throw new Error('Unexpected pack link')
const hash = (data) => createHash('sha256').update(data).digest('hex')
const files = {
  'vosk.js': 'node_modules/vosk-browser/dist/vosk.js',
  'local-speech.js': 'scripts/local-speech.js',
  'mediabunny-MPL-2.0.txt': 'node_modules/mediabunny/LICENSE',
  'flight.png': '../app/src/main/res/drawable-nodpi/flight.png',
  'display.ttf': '../app/src/main/res/font/shiwen_display.ttf',
  'chi_sim.traineddata': '../app/src/main/assets/models/chi_sim.traineddata',
  'eng.traineddata': '../app/src/main/assets/models/eng.traineddata',
  'ocr.worker.js': 'node_modules/tesseract.js/dist/worker.min.js',
  'tesseract-core-lstm.wasm.js': 'node_modules/tesseract.js-core/tesseract-core-lstm.wasm.js',
  'Apache-2.0.txt': '../THIRD_PARTY/Apache-2.0.txt',
  'OFL.txt': '../THIRD_PARTY/NotoSerifSC-OFL.txt',
  'NOTICE.txt': '../THIRD_PARTY_NOTICES.md',
  'MIT.txt': '../LICENSE',
  'pdf-LICENSE.txt': 'node_modules/pdfjs-dist/LICENSE',
  'icons-LICENSE.txt': 'node_modules/lucide-react/LICENSE',
  'react-LICENSE.txt': 'node_modules/react/LICENSE',
}
const expected = {
  'vosk.js': '29504515526e974f4cb053cf08811c4de5fb2a74007c0a5a957db50eaa8d5d0c',
  'chi_sim.traineddata': 'a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730',
  'eng.traineddata': '7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2',
}
await Promise.all(
  Object.entries(files).map(async ([name, file]) => {
    const src = path.join(web, file)
    if (expected[name] && hash(await readFile(src)) !== expected[name])
      throw Error('Bundled model changed: ' + name)
    await copyFile(src, path.join(dest, name))
  }),
)
for (const part of ['cmaps', 'standard_fonts', 'wasm', 'iccs'])
  await cp(path.join(web, 'node_modules/pdfjs-dist', part), path.join(dest, part), {
    recursive: true,
  })
await buildVoice(web, dest)
await writeFile(
  path.join(dest, 'version.txt'),
  JSON.parse(await readFile(path.join(web, 'package.json'), 'utf8')).version + '\n',
)
console.log('Shiwen web · local PDF, OCR, type and illustrations prepared')
