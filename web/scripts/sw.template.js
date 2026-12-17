// Static, same-scope allowlist only. No questions, API calls, user files or tokens enter this cache.
const scope = self.registration.scope
const prefix = 'shiwen:' + scope + ':'
const id = prefix + '__VERSION__'
const urls = (names) => names.map((n) => new URL(n, scope).href)
const required = urls(__APP__)
const optional = urls(__EXTRAS__)
const known = new Set([...required, ...optional])
const index = new URL('index.html', scope).href
self.addEventListener('install', (e) =>
  e.waitUntil(
    (async () => {
      const cache = await caches.open(id)
      await cache.addAll(required.map((url) => new Request(url, { cache: 'reload' })))
    })(),
  ),
)
self.addEventListener('activate', (e) =>
  e.waitUntil(
    (async () => {
      const keys = await caches.keys()
      await Promise.all(
        keys.filter((k) => k.startsWith(prefix) && k !== id).map((k) => caches.delete(k)),
      )
      await self.clients.claim()
    })(),
  ),
)
self.addEventListener('fetch', (e) => {
  const req = e.request
  if (req.method !== 'GET' || req.headers.has('authorization') || req.headers.has('range')) return
  const u = new URL(req.url)
  // Chrome can keep the hash in a navigation request even when the network never sees it.
  if (req.mode === 'navigate') {
    u.hash = ''
    u.search = ''
  }
  const path = u.href === scope ? index : u.href
  if (!known.has(path)) return
  e.respondWith(
    (async () => {
      const c = await caches.open(id)
      const hit = await c.match(path)
      if (hit) return hit
      const res = await fetch(path)
      if (res.ok && res.type === 'basic' && !res.redirected) await c.put(path, res.clone())
      return res
    })(),
  )
})
self.addEventListener('message', (event) => {
  if (!['offline', 'status'].includes(event.data) || !event.ports[0]) return
  event.waitUntil(
    (async () => {
      const port = event.ports[0],
        c = await caches.open(id)
      try {
        const cached = new Set((await c.keys()).map((r) => r.url))
        const missing = optional.filter((u) => !cached.has(u))
        if (event.data === 'offline') {
          const total = missing.length
          for (let n = 0; n < total; n += 6) {
            await c.addAll(missing.slice(n, n + 6))
            port.postMessage({ progress: Math.min(100, Math.round((100 * (n + 6)) / total)) })
          }
        }
        port.postMessage({ ready: event.data === 'offline' || !missing.length })
      } catch {
        port.postMessage({ failed: true })
      }
    })(),
  )
})
