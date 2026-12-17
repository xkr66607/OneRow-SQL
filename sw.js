// Static, same-scope allowlist only. No questions, API calls, user files or tokens enter this cache.
const scope = self.registration.scope
const prefix = 'shiwen:' + scope + ':'
const id = prefix + '7b2cc5ddb86361'
const urls = (names) => names.map((n) => new URL(n, scope).href)
const required = urls(["assets/calendar-days-Dd_opxiv.js","assets/capture-Bor-3GO_.js","assets/detail-CUNz_-dU.js","assets/download-DhhGLmOy.js","assets/file-up-DSu5uhAg.js","assets/index-Bhn_t1a6.css","assets/index-C6BYCFCC.js","assets/lecture-BxvhaX3v.js","assets/lightbulb-DeLyDUvr.js","assets/media-DKpz6I_h.js","assets/pdf-C29Kh7HW.js","assets/pdf.worker.min-BPK52Uye.js","assets/pdf.worker.min-CIqJB0yW.mjs","assets/practice-Bq9pzxJK.js","assets/rotate-ccw-D-D5Qz9w.js","assets/samples-CMKjLh5I.js","assets/service-CCflO7Vf.js","assets/settings-DgfX5to5.js","assets/src-CvK4UnnF.js","assets/trash-DhFG3Eui.js","index.html","manifest.webmanifest","mark.svg","pack/display.ttf","pack/flight.png","vendor-licenses.txt"])
const optional = urls(["pack/Apache-2.0.txt","pack/MIT.txt","pack/NOTICE.txt","pack/OFL.txt","pack/chi_sim.traineddata","pack/cmaps/78-EUC-H.bcmap","pack/cmaps/78-EUC-V.bcmap","pack/cmaps/78-H.bcmap","pack/cmaps/78-RKSJ-H.bcmap","pack/cmaps/78-RKSJ-V.bcmap","pack/cmaps/78-V.bcmap","pack/cmaps/78ms-RKSJ-H.bcmap","pack/cmaps/78ms-RKSJ-V.bcmap","pack/cmaps/83pv-RKSJ-H.bcmap","pack/cmaps/90ms-RKSJ-H.bcmap","pack/cmaps/90ms-RKSJ-V.bcmap","pack/cmaps/90msp-RKSJ-H.bcmap","pack/cmaps/90msp-RKSJ-V.bcmap","pack/cmaps/90pv-RKSJ-H.bcmap","pack/cmaps/90pv-RKSJ-V.bcmap","pack/cmaps/Add-H.bcmap","pack/cmaps/Add-RKSJ-H.bcmap","pack/cmaps/Add-RKSJ-V.bcmap","pack/cmaps/Add-V.bcmap","pack/cmaps/Adobe-CNS1-0.bcmap","pack/cmaps/Adobe-CNS1-1.bcmap","pack/cmaps/Adobe-CNS1-2.bcmap","pack/cmaps/Adobe-CNS1-3.bcmap","pack/cmaps/Adobe-CNS1-4.bcmap","pack/cmaps/Adobe-CNS1-5.bcmap","pack/cmaps/Adobe-CNS1-6.bcmap","pack/cmaps/Adobe-CNS1-UCS2.bcmap","pack/cmaps/Adobe-GB1-0.bcmap","pack/cmaps/Adobe-GB1-1.bcmap","pack/cmaps/Adobe-GB1-2.bcmap","pack/cmaps/Adobe-GB1-3.bcmap","pack/cmaps/Adobe-GB1-4.bcmap","pack/cmaps/Adobe-GB1-5.bcmap","pack/cmaps/Adobe-GB1-UCS2.bcmap","pack/cmaps/Adobe-Japan1-0.bcmap","pack/cmaps/Adobe-Japan1-1.bcmap","pack/cmaps/Adobe-Japan1-2.bcmap","pack/cmaps/Adobe-Japan1-3.bcmap","pack/cmaps/Adobe-Japan1-4.bcmap","pack/cmaps/Adobe-Japan1-5.bcmap","pack/cmaps/Adobe-Japan1-6.bcmap","pack/cmaps/Adobe-Japan1-UCS2.bcmap","pack/cmaps/Adobe-Korea1-0.bcmap","pack/cmaps/Adobe-Korea1-1.bcmap","pack/cmaps/Adobe-Korea1-2.bcmap","pack/cmaps/Adobe-Korea1-UCS2.bcmap","pack/cmaps/B5-H.bcmap","pack/cmaps/B5-V.bcmap","pack/cmaps/B5pc-H.bcmap","pack/cmaps/B5pc-V.bcmap","pack/cmaps/CNS-EUC-H.bcmap","pack/cmaps/CNS-EUC-V.bcmap","pack/cmaps/CNS1-H.bcmap","pack/cmaps/CNS1-V.bcmap","pack/cmaps/CNS2-H.bcmap","pack/cmaps/CNS2-V.bcmap","pack/cmaps/ETHK-B5-H.bcmap","pack/cmaps/ETHK-B5-V.bcmap","pack/cmaps/ETen-B5-H.bcmap","pack/cmaps/ETen-B5-V.bcmap","pack/cmaps/ETenms-B5-H.bcmap","pack/cmaps/ETenms-B5-V.bcmap","pack/cmaps/EUC-H.bcmap","pack/cmaps/EUC-V.bcmap","pack/cmaps/Ext-H.bcmap","pack/cmaps/Ext-RKSJ-H.bcmap","pack/cmaps/Ext-RKSJ-V.bcmap","pack/cmaps/Ext-V.bcmap","pack/cmaps/GB-EUC-H.bcmap","pack/cmaps/GB-EUC-V.bcmap","pack/cmaps/GB-H.bcmap","pack/cmaps/GB-V.bcmap","pack/cmaps/GBK-EUC-H.bcmap","pack/cmaps/GBK-EUC-V.bcmap","pack/cmaps/GBK2K-H.bcmap","pack/cmaps/GBK2K-V.bcmap","pack/cmaps/GBKp-EUC-H.bcmap","pack/cmaps/GBKp-EUC-V.bcmap","pack/cmaps/GBT-EUC-H.bcmap","pack/cmaps/GBT-EUC-V.bcmap","pack/cmaps/GBT-H.bcmap","pack/cmaps/GBT-V.bcmap","pack/cmaps/GBTpc-EUC-H.bcmap","pack/cmaps/GBTpc-EUC-V.bcmap","pack/cmaps/GBpc-EUC-H.bcmap","pack/cmaps/GBpc-EUC-V.bcmap","pack/cmaps/H.bcmap","pack/cmaps/HKdla-B5-H.bcmap","pack/cmaps/HKdla-B5-V.bcmap","pack/cmaps/HKdlb-B5-H.bcmap","pack/cmaps/HKdlb-B5-V.bcmap","pack/cmaps/HKgccs-B5-H.bcmap","pack/cmaps/HKgccs-B5-V.bcmap","pack/cmaps/HKm314-B5-H.bcmap","pack/cmaps/HKm314-B5-V.bcmap","pack/cmaps/HKm471-B5-H.bcmap","pack/cmaps/HKm471-B5-V.bcmap","pack/cmaps/HKscs-B5-H.bcmap","pack/cmaps/HKscs-B5-V.bcmap","pack/cmaps/Hankaku.bcmap","pack/cmaps/Hiragana.bcmap","pack/cmaps/KSC-EUC-H.bcmap","pack/cmaps/KSC-EUC-V.bcmap","pack/cmaps/KSC-H.bcmap","pack/cmaps/KSC-Johab-H.bcmap","pack/cmaps/KSC-Johab-V.bcmap","pack/cmaps/KSC-V.bcmap","pack/cmaps/KSCms-UHC-H.bcmap","pack/cmaps/KSCms-UHC-HW-H.bcmap","pack/cmaps/KSCms-UHC-HW-V.bcmap","pack/cmaps/KSCms-UHC-V.bcmap","pack/cmaps/KSCpc-EUC-H.bcmap","pack/cmaps/KSCpc-EUC-V.bcmap","pack/cmaps/Katakana.bcmap","pack/cmaps/LICENSE","pack/cmaps/NWP-H.bcmap","pack/cmaps/NWP-V.bcmap","pack/cmaps/RKSJ-H.bcmap","pack/cmaps/RKSJ-V.bcmap","pack/cmaps/Roman.bcmap","pack/cmaps/UniCNS-UCS2-H.bcmap","pack/cmaps/UniCNS-UCS2-V.bcmap","pack/cmaps/UniCNS-UTF16-H.bcmap","pack/cmaps/UniCNS-UTF16-V.bcmap","pack/cmaps/UniCNS-UTF32-H.bcmap","pack/cmaps/UniCNS-UTF32-V.bcmap","pack/cmaps/UniCNS-UTF8-H.bcmap","pack/cmaps/UniCNS-UTF8-V.bcmap","pack/cmaps/UniGB-UCS2-H.bcmap","pack/cmaps/UniGB-UCS2-V.bcmap","pack/cmaps/UniGB-UTF16-H.bcmap","pack/cmaps/UniGB-UTF16-V.bcmap","pack/cmaps/UniGB-UTF32-H.bcmap","pack/cmaps/UniGB-UTF32-V.bcmap","pack/cmaps/UniGB-UTF8-H.bcmap","pack/cmaps/UniGB-UTF8-V.bcmap","pack/cmaps/UniJIS-UCS2-H.bcmap","pack/cmaps/UniJIS-UCS2-HW-H.bcmap","pack/cmaps/UniJIS-UCS2-HW-V.bcmap","pack/cmaps/UniJIS-UCS2-V.bcmap","pack/cmaps/UniJIS-UTF16-H.bcmap","pack/cmaps/UniJIS-UTF16-V.bcmap","pack/cmaps/UniJIS-UTF32-H.bcmap","pack/cmaps/UniJIS-UTF32-V.bcmap","pack/cmaps/UniJIS-UTF8-H.bcmap","pack/cmaps/UniJIS-UTF8-V.bcmap","pack/cmaps/UniJIS2004-UTF16-H.bcmap","pack/cmaps/UniJIS2004-UTF16-V.bcmap","pack/cmaps/UniJIS2004-UTF32-H.bcmap","pack/cmaps/UniJIS2004-UTF32-V.bcmap","pack/cmaps/UniJIS2004-UTF8-H.bcmap","pack/cmaps/UniJIS2004-UTF8-V.bcmap","pack/cmaps/UniJISPro-UCS2-HW-V.bcmap","pack/cmaps/UniJISPro-UCS2-V.bcmap","pack/cmaps/UniJISPro-UTF8-V.bcmap","pack/cmaps/UniJISX0213-UTF32-H.bcmap","pack/cmaps/UniJISX0213-UTF32-V.bcmap","pack/cmaps/UniJISX02132004-UTF32-H.bcmap","pack/cmaps/UniJISX02132004-UTF32-V.bcmap","pack/cmaps/UniKS-UCS2-H.bcmap","pack/cmaps/UniKS-UCS2-V.bcmap","pack/cmaps/UniKS-UTF16-H.bcmap","pack/cmaps/UniKS-UTF16-V.bcmap","pack/cmaps/UniKS-UTF32-H.bcmap","pack/cmaps/UniKS-UTF32-V.bcmap","pack/cmaps/UniKS-UTF8-H.bcmap","pack/cmaps/UniKS-UTF8-V.bcmap","pack/cmaps/V.bcmap","pack/cmaps/WP-Symbol.bcmap","pack/eng.traineddata","pack/iccs/CGATS001Compat-v2-micro.icc","pack/iccs/LICENSE","pack/icons-LICENSE.txt","pack/ocr.worker.js","pack/pdf-LICENSE.txt","pack/react-LICENSE.txt","pack/standard_fonts/FoxitDingbats.pfb","pack/standard_fonts/FoxitFixed.pfb","pack/standard_fonts/FoxitFixedBold.pfb","pack/standard_fonts/FoxitFixedBoldItalic.pfb","pack/standard_fonts/FoxitFixedItalic.pfb","pack/standard_fonts/FoxitSerif.pfb","pack/standard_fonts/FoxitSerifBold.pfb","pack/standard_fonts/FoxitSerifBoldItalic.pfb","pack/standard_fonts/FoxitSerifItalic.pfb","pack/standard_fonts/FoxitSymbol.pfb","pack/standard_fonts/LICENSE_FOXIT","pack/standard_fonts/LICENSE_LIBERATION","pack/standard_fonts/LiberationSans-Bold.ttf","pack/standard_fonts/LiberationSans-BoldItalic.ttf","pack/standard_fonts/LiberationSans-Italic.ttf","pack/standard_fonts/LiberationSans-Regular.ttf","pack/tesseract-core-lstm.wasm.js","pack/version.txt","pack/wasm/LICENSE_JBIG2","pack/wasm/LICENSE_OPENJPEG","pack/wasm/LICENSE_PDFJS_JBIG2","pack/wasm/LICENSE_PDFJS_OPENJPEG","pack/wasm/LICENSE_PDFJS_QCMS","pack/wasm/LICENSE_PDFJS_QUICKJS","pack/wasm/LICENSE_QCMS","pack/wasm/LICENSE_QUICKJS","pack/wasm/jbig2.wasm","pack/wasm/jbig2_nowasm_fallback.js","pack/wasm/openjpeg.wasm","pack/wasm/openjpeg_nowasm_fallback.js","pack/wasm/qcms_bg.wasm","pack/wasm/quickjs-eval.js","pack/wasm/quickjs-eval.wasm"])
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
