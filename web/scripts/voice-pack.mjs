import { unzipSync } from 'fflate'
import { gzipSync } from 'node:zlib'
import { createHash } from 'node:crypto'
import { readFile, writeFile, lstat } from 'node:fs/promises'
import path from 'node:path'

// Vosk Browser accepts a tar.gz with a model/ root. Repackage only the
// pinned Android asset at build time, never extract user-provided archives.
const digest = (b) => createHash('sha256').update(b).digest('hex')
const source = '3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba'
const banner = 'vosk-model-small-cn-0.22/'
export async function buildVoice(web, dest) {
  const input = await readFile(
    path.resolve(web, '../app/src/main/assets/models', banner.slice(0, -1) + '.zip'),
  )
  if (digest(input) !== source) throw Error('Voice resource checksum differs')
  const archive = path.join(dest, 'zh-0.22-' + source.slice(0, 10) + '.bin')
  const checksum = path.join(dest, 'voice.sha256')
  for (const f of [archive, checksum])
    if ((await lstat(f).catch(() => null))?.isSymbolicLink())
      throw Error('Unexpected link in voice resource pack')
  const prev = await readFile(checksum, 'utf8').catch(() => '')
  if (prev && digest(await readFile(archive).catch(() => Buffer.alloc(0))) === prev.trim()) return
  const pieces = []
  const oct = (n) => n.toString(8).padStart(7, '0') + '\0'
  const files = unzipSync(input)
  for (const key of Object.keys(files).sort()) {
    if (!key.startsWith(banner) || key.includes('..') || !/^[a-zA-Z0-9_./-]+$/.test(key))
      throw Error('Unexpected Vosk file')
    const filename = 'model/' + key.slice(banner.length)
    const dir = key.endsWith('/')
    const h = Buffer.alloc(512),
      data = files[key]
    if (filename.length >= 100) throw Error('Ustar path too long')
    h.write(filename, 0)
    h.write(oct(dir ? 0o755 : 0o644) + oct(0) + oct(0), 100)
    h.write(data.length.toString(8).padStart(11, '0') + '\0', 124)
    h.write('00000000000\0        ' + (dir ? '5' : '0'), 136)
    h.write('ustar\0' + '00', 257)
    h.write(
      h
        .reduce((a, n) => a + n, 0)
        .toString(8)
        .padStart(6, '0') + '\0 ',
      148,
    )
    pieces.push(h, data, Buffer.alloc((512 - (data.length % 512)) % 512))
  }
  pieces.push(Buffer.alloc(1024))
  const packed = gzipSync(Buffer.concat(pieces), { level: 6 })
  await writeFile(archive, packed)
  await writeFile(checksum, digest(packed) + '\n')
}
