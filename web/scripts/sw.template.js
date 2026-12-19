// Static, same-scope allowlist only. No questions, API calls, user files or tokens enter this cache.
const scope = self.registration.scope
const prefix = 'shiwen:' + scope + ':'
const id = prefix + '__VERSION__'
const manifest = (pairs) => pairs.map(([name, digest]) => [new URL(name, scope).href, digest])
const core = manifest(__APP__)
const extras = manifest(__EXTRAS__)
const known = new Map([...core, ...extras])
const required = core.map(([url]) => url)
const optional = extras.map(([url]) => url)
const isSpeech = (url) =>
  /\/(local-speech\.js|vosk\.js|voice\.sha256|zh-[\w.-]+\.bin|mediabunny-[^/]+\.txt)$/.test(url)
const asset = (url) => new Request(url, { cache: 'reload', integrity: known.get(url) })
const index = new URL('index.html', scope).href
// Reuse only the exact static resources the learner already downloaded. No background OCR download.
async function reusePack(cache) {
  const prior = (await caches.keys()).filter((k) => k.startsWith(prefix) && k !== id)
  if (!prior.length) return
  const missing = new Set(optional)
  for (const key of prior.reverse()) {
    const old = await caches.open(key)
    for (const request of await old.keys()) {
      const url = request.url
      if (!missing.has(url)) continue
      const entry = await old.match(request)
      if (!entry || !entry.ok || entry.type !== 'basic' || entry.redirected) continue
      const digest = await crypto.subtle.digest('SHA-256', await entry.clone().arrayBuffer())
      if ('sha256-' + btoa(String.fromCharCode(...new Uint8Array(digest))) !== known.get(url))
        continue
      await cache.put(url, entry)
      missing.delete(url)
    }
  }
}
self.addEventListener('install', (e) =>
  e.waitUntil(
    (async () => {
      const cache = await caches.open(id)
      await cache.addAll(required.map(asset))
      // A full quota or unavailable old cache must not block an otherwise usable new version.
      await reusePack(cache).catch(() => {})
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
      const res = await fetch(asset(path))
      if (res.ok && res.type === 'basic' && !res.redirected) await c.put(path, res.clone())
      return res
    })(),
  )
})
self.addEventListener('message', (event) => {
  if (!['offline', 'reading', 'status'].includes(event.data) || !event.ports[0]) return
  event.waitUntil(
    (async () => {
      const port = event.ports[0],
        c = await caches.open(id)
      try {
        const cached = new Set((await c.keys()).map((r) => r.url))
        const missing = optional.filter(
          (u) => !cached.has(u) && (event.data !== 'reading' || !isSpeech(u)),
        )
        if (event.data !== 'status') {
          const total = missing.length
          for (let n = 0; n < total; n += 6) {
            await c.addAll(missing.slice(n, n + 6).map(asset))
            port.postMessage({ progress: Math.min(100, Math.round((100 * (n + 6)) / total)) })
          }
        }
        const present = new Set((await c.keys()).map((r) => r.url))
        const todo = optional.filter((u) => !present.has(u))
        port.postMessage({
          ready: !todo.length,
          reading: !todo.some((u) => !isSpeech(u)),
          speech: !todo.some(isSpeech),
          missing: todo.length,
        })
      } catch {
        port.postMessage({ failed: true })
      }
    })(),
  )
})
