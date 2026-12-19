import { randomBytes, randomInt, timingSafeEqual, createHash } from 'node:crypto'
import { createReadStream, readdirSync, realpathSync, statSync, lstatSync } from 'node:fs'
import { resolve, join, extname } from 'node:path'

const hash = (s) => createHash('sha256').update(s).digest()

// Local demos only. Pair once, invalidate on use, rotate explicitly, stop to revoke all.
export function pairing(clock = Date.now) {
  const sessions = new Set()
  let active = null
  function issue() {
    const code = randomInt(100_000_000).toString().padStart(8, '0')
    active = { digest: hash(code), expires: clock() + 300_000, left: 5 }
    return code
  }
  function redeem(code) {
    if (
      !active ||
      clock() >= active.expires ||
      active.left <= 0 ||
      typeof code !== 'string' ||
      !/^[0-9]{8}$/.test(code)
    )
      return null
    active.left--
    if (!timingSafeEqual(hash(code), active.digest)) return null
    active = null
    const token = randomBytes(32).toString('hex')
    if (sessions.size === 8) sessions.delete(sessions.values().next().value)
    sessions.add(hash('Bearer ' + token).toString('hex'))
    return token
  }
  return {
    issue,
    redeem,
    accepts: (header) => !!header && sessions.has(hash(header).toString('hex')),
  }
}

const mime = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.webmanifest': 'application/manifest+json',
  '.wasm': 'application/wasm',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.txt': 'text/plain; charset=utf-8',
  '.ttf': 'font/ttf',
  '.woff2': 'font/woff2',
  '.json': 'application/json',
}

// Index the built application at startup. Never resolve a URL into an arbitrary filesystem path.
export function staticWeb(directory) {
  const root = resolve(directory)
  if (lstatSync(root).isSymbolicLink()) throw Error('网页目录不能是链接')
  const entries = new Map()
  function add(dir, prefix) {
    for (const f of readdirSync(dir, { withFileTypes: true })) {
      if (
        f.isSymbolicLink() ||
        f.name.startsWith('.') ||
        /\.(?:map|key|pem|env|sqlite|log|bak|jks|pfx|cmd|bat)$/i.test(f.name)
      )
        continue
      const name = prefix + f.name
      const file = join(dir, f.name)
      if (f.isDirectory() && (prefix || ['assets', 'pack'].includes(f.name))) add(file, name + '/')
      if (
        f.isFile() &&
        (prefix ||
          [
            'index.html',
            'sw.js',
            'mark.svg',
            'manifest.webmanifest',
            'vendor-licenses.txt',
          ].includes(name))
      ) {
        entries.set('/' + name, {
          file,
          real: realpathSync(file),
          type: mime[extname(f.name)] || 'application/octet-stream',
        })
      }
    }
  }
  add(root, '')
  if (!entries.has('/index.html')) throw Error('请先构建网页')
  return (req, res) => {
    if (req.method !== 'GET' && req.method !== 'HEAD') return false
    const path = req.url.split('?')[0]
    const item = entries.get(path === '/' ? '/index.html' : path)
    if (!item) return false
    let size
    try {
      if (realpathSync(item.file) !== item.real || lstatSync(item.file).isSymbolicLink())
        return false
      size = statSync(item.file).size
    } catch {
      return false
    }
    res.writeHead(200, {
      'content-type': item.type,
      'content-length': size,
      'cache-control': 'no-cache',
      'x-content-type-options': 'nosniff',
      'x-frame-options': 'DENY',
      'referrer-policy': 'no-referrer',
      'content-security-policy': "frame-ancestors 'none'",
    })
    if (req.method === 'HEAD') res.end()
    else {
      const stream = createReadStream(item.file)
      stream.on('error', () => res.destroy())
      res.on('close', () => stream.destroy())
      stream.pipe(res)
    }
    return true
  }
}
