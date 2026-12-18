import { useState, useEffect, useRef, type PointerEvent } from 'react'
import { ChevronRight, ChevronLeft, Download, Expand, Play, Volume2 } from 'lucide-react'
import { clock, type Rect, type Attachment } from './model.ts'
import { media } from './storage.ts'
import { Spinner, Banner, errorText, download, Modal } from './ui.tsx'
const resource = (path: string) => new URL('./pack/' + path, document.baseURI).href
export function asBlob(canvas: HTMLCanvasElement) {
  return new Promise<Blob>((yes, no) =>
    canvas.toBlob((v) => (v ? yes(v) : no(Error('无法读取此图片'))), 'image/png'),
  )
}
export type Sheet = {
  source: Blob
  angle: number
  url: string
  canvas: HTMLCanvasElement
  pages: number
  page: number
  content: string
}
function base(w: number, h: number) {
  const c = document.createElement('canvas')
  c.width = Math.max(1, Math.round(w))
  c.height = Math.max(1, Math.round(h))
  return c
}
export async function renderPage(src: Blob, page = 1, angle = 0): Promise<Sheet> {
  let c: HTMLCanvasElement
  let pages = 1,
    content = ''
  if (src.type === 'application/pdf') {
    // Use a matched main/worker pair with the typed-array helpers that older
    // Chromium and WebKit builds lack, including Uint8Array.prototype.toHex.
    const pdf = await import('pdfjs-dist/legacy/build/pdf.mjs')
    const { default: worker } = await import('pdfjs-dist/legacy/build/pdf.worker.min.mjs?url')
    pdf.GlobalWorkerOptions.workerSrc = worker
    const task = pdf.getDocument({
      data: new Uint8Array(await src.arrayBuffer()),
      cMapUrl: resource('cmaps/'),
      cMapPacked: true,
      iccUrl: resource('iccs/'),
      standardFontDataUrl: resource('standard_fonts/'),
      wasmUrl: resource('wasm/'),
      useWorkerFetch: true,
      maxImageSize: 30000000,
      enableXfa: false,
    })
    try {
      const doc = await task.promise
      pages = doc.numPages
      const p = await doc.getPage(page),
        v = p.getViewport({ scale: 1 })
      const viewport = p.getViewport({ scale: Math.min(3, 2100 / Math.max(v.width, v.height)) })
      c = base(viewport.width, viewport.height)
      await p.render({ canvas: c, viewport }).promise
      const raw = await p.getTextContent()
      content = raw.items
        .map((item) => ('str' in item ? item.str + (item.hasEOL ? '\n' : '') : ''))
        .join('')
        .trim()
        .slice(0, 30000)
    } finally {
      await task.destroy()
    }
  } else {
    const image = await createImageBitmap(src)
    const k = Math.min(1, 2600 / Math.max(image.width, image.height)),
      w = image.width * k,
      h = image.height * k
    c = base(angle % 2 ? h : w, angle % 2 ? w : h)
    const cx = c.getContext('2d')!
    cx.fillStyle = '#fff'
    cx.fillRect(0, 0, c.width, c.height)
    cx.translate(c.width / 2, c.height / 2)
    cx.rotate((angle * Math.PI) / 2)
    cx.drawImage(image, -w / 2, -h / 2, w, h)
    image.close()
  }
  return {
    source: src,
    angle,
    url: URL.createObjectURL(await asBlob(c)),
    canvas: c,
    pages,
    page,
    content,
  }
}
export async function recognize(
  sheet: Sheet,
  r: Rect | undefined,
  onProgress: (s: string) => void,
) {
  const { createWorker, OEM, PSM } = await import('tesseract.js')
  const c = sheet.canvas
  const x = (r?.x ?? 0) * c.width,
    y = (r?.y ?? 0) * c.height,
    w = (r?.w ?? 1) * c.width,
    h = (r?.h ?? 1) * c.height
  const scale = Math.min(2.5, 2600 / Math.max(w, h))
  const input = base(w * scale + 30, h * scale + 30),
    ctx = input.getContext('2d')!
  ctx.fillStyle = 'white'
  ctx.fillRect(0, 0, input.width, input.height)
  ctx.drawImage(c, x, y, w, h, 15, 15, w * scale, h * scale)
  // Preflight asset availability before starting a worker (missing languages otherwise stall initialization).
  await Promise.all(
    ['chi_sim', 'eng'].map(async (code) => {
      const r = await fetch(resource(code + '.traineddata'), { signal: AbortSignal.timeout(30000) })
      if (!r.ok || r.headers.get('content-type')?.includes('text/html'))
        throw Error('识别文件尚未就绪')
      const data = new Uint8Array(await r.arrayBuffer())
      if (data.length !== (code === 'chi_sim' ? 2469156 : 4113088)) throw Error('识别文件不完整')
    }),
  )
  let rejectWorker: (reason: unknown) => void = () => {}
  const failure = new Promise<never>((_, reject) => {
    rejectWorker = reject
  })
  const setup = createWorker(['chi_sim', 'eng'], OEM.LSTM_ONLY, {
    workerPath: resource('ocr.worker.js'),
    workerBlobURL: false,
    corePath: resource('tesseract-core-lstm.wasm.js'),
    langPath: resource(''),
    gzip: false,
    cacheMethod: 'none',
    errorHandler: rejectWorker,
    logger: (msg) => {
      if (msg.status === 'recognizing text')
        onProgress('本机识别 ' + Math.floor(100 * msg.progress) + '%')
    },
  })
  const timer = window.setTimeout(() => rejectWorker(Error('识别时间过长')), 55000)
  let worker: Awaited<typeof setup> | undefined
  try {
    worker = await Promise.race([setup, failure])
    await worker.setParameters({
      tessedit_pageseg_mode: r && w / h > 5 ? PSM.SINGLE_LINE : PSM.SINGLE_BLOCK,
    })
    const result = await Promise.race([worker.recognize(input), failure])
    return result.data.text.trim().replace(/([\u3400-\u9fff]) +(?=[\u3400-\u9fff])/g, '$1')
  } finally {
    window.clearTimeout(timer)
    if (worker) await worker.terminate()
    else
      void setup.then(
        (w) => w.terminate(),
        () => {},
      )
  }
}
export function useSheet(src: Blob | null, page = 1, angle = 0) {
  const [sheet, set] = useState<Sheet>(),
    [err, error] = useState('')
  useEffect(() => {
    let alive = true,
      active = ''
    set(undefined)
    error('')
    if (src)
      renderPage(src, page, angle)
        .then((data) => {
          active = data.url
          if (alive) set(data)
          else URL.revokeObjectURL(data.url)
        })
        .catch(() => {
          if (alive) error('无法打开此页。请使用未加密的 PDF、JPG、PNG 或 WebP，或直接粘贴文字。')
        })
    return () => {
      alive = false
      if (active) URL.revokeObjectURL(active)
    }
  }, [src, page, angle])
  return {
    sheet:
      sheet?.source === src && sheet?.angle === angle && sheet?.page === page ? sheet : undefined,
    err,
  }
}
export function Surface({
  sheet,
  rects,
  mark,
  compact = false,
  covered = false,
}: {
  sheet: Sheet
  rects: Rect[]
  mark?: (r: Rect) => void
  compact?: boolean
  covered?: boolean
}) {
  const [drag, change] = useState<Rect | null>(null),
    start = useRef<{ x: number; y: number; id: number } | null>(null)
  function point(ev: PointerEvent<HTMLDivElement>) {
    const r = ev.currentTarget.getBoundingClientRect()
    return {
      x: Math.max(0, Math.min(1, (ev.clientX - r.left) / r.width)),
      y: Math.max(0, Math.min(1, (ev.clientY - r.top) / r.height)),
    }
  }
  function move(ev: PointerEvent<HTMLDivElement>, end = false) {
    const p = start.current
    if (!p || ev.pointerId !== p.id) return
    const b = point(ev),
      r = {
        x: Math.min(b.x, p.x),
        y: Math.min(b.y, p.y),
        w: Math.abs(b.x - p.x),
        h: Math.abs(b.y - p.y),
      }
    if (end) {
      start.current = null
      change(null)
      const area = ev.currentTarget.getBoundingClientRect()
      if (
        ev.clientX < area.left ||
        ev.clientX > area.right ||
        ev.clientY < area.top ||
        ev.clientY > area.bottom
      )
        return
      if (r.w > 0.012 && r.h > 0.006) mark?.(r)
    } else change(r)
  }
  return (
    <div className="paperwrap">
      <div
        className={'paperbox' + (mark ? ' markable' : '')}
        style={{
          aspectRatio: sheet.canvas.width + '/' + sheet.canvas.height,
          maxWidth: Math.min(
            2500,
            ((compact ? 205 : 560) * sheet.canvas.width) / sheet.canvas.height,
          ),
        }}
        onPointerDown={(ev) => {
          if (!mark || !ev.isPrimary || ev.button !== 0) return
          ev.currentTarget.setPointerCapture(ev.pointerId)
          start.current = { ...point(ev), id: ev.pointerId }
        }}
        onPointerMove={(ev) => move(ev)}
        onLostPointerCapture={(ev) => {
          if (start.current?.id === ev.pointerId) {
            change(null)
            start.current = null
          }
        }}
        onPointerCancel={(ev) => {
          if (start.current?.id !== ev.pointerId) return
          change(null)
          start.current = null
        }}
        onPointerUp={(ev) => move(ev, true)}
      >
        <img
          src={sheet.url}
          draggable="false"
          alt={covered ? '遮挡练习' : '材料第 ' + sheet.page + ' 页'}
        />
        {(drag ? [...rects, drag] : rects).map((r, i) => (
          <i
            key={i}
            className={covered ? 'covered' : 'highlight'}
            style={{
              left: r.x * 100 + '%',
              top: r.y * 100 + '%',
              width: r.w * 100 + '%',
              height: r.h * 100 + '%',
            }}
          />
        ))}
      </div>
    </div>
  )
}
function AudioClip({ file, m }: { file: Blob; m: Attachment }) {
  const ref = useRef<HTMLAudioElement>(null)
  const [url, set] = useState(''),
    [error, failed] = useState(false)
  const [mode, select] = useState(false)
  const begin = Math.max(0, (m.at - 60000) / 1000),
    end = Math.min(m.end / 1000, (m.at + 30000) / 1000)
  useEffect(() => {
    const u = URL.createObjectURL(file)
    set(u)
    return () => URL.revokeObjectURL(u)
  }, [file])
  async function play(at: number, clip: boolean) {
    const audio = ref.current!
    failed(false)
    try {
      audio.currentTime = at
      select(clip)
      await audio.play()
    } catch {
      failed(true)
    }
  }
  return (
    <div className="stack">
      <strong>
        <Volume2 size={17} /> 标记在 {clock(m.at)}
      </strong>
      {url && (
        <audio
          controls
          playsInline
          ref={ref}
          src={url}
          onTimeUpdate={(e) => {
            if (mode && e.currentTarget.currentTime >= end) {
              e.currentTarget.pause()
              select(false)
            }
          }}
          onError={() => failed(true)}
        />
      )}
      <div className="row wrap">
        <button className="soft" onClick={() => play(begin, true)}>
          <Play />
          {clock(begin * 1000)} – {clock(end * 1000)}
        </button>
        <button className="outline" onClick={() => play(m.at / 1000, false)}>
          从标记开始
        </button>
      </div>
      {error && <Banner tone="warn">浏览器无法播放，请下载原件后打开。</Banner>}
    </div>
  )
}
export function Original({ m, covered = false }: { m: Attachment; covered?: boolean }) {
  const [file, set] = useState<Blob | null>(null),
    [bad, error] = useState(''),
    [number, page] = useState(m.page),
    [zoom, open] = useState(false)
  const { sheet, err } = useSheet(m.kind === 'audio' ? null : file, number, m.angle)
  useEffect(() => {
    let live = true
    media(m.id)
      .then((f) => {
        if (live) set(f)
      })
      .catch((e) => {
        if (live) error(errorText(e))
      })
    return () => {
      live = false
    }
  }, [m.id])
  if (bad || err) return <Banner tone="warn">{bad || err}</Banner>
  if (!file || (m.kind !== 'audio' && !sheet))
    return (
      <small className="row">
        <Spinner />
        正在打开原件…
      </small>
    )
  const rects = m.page === number ? m.rects : []
  return (
    <div className="stack source">
      {m.kind === 'audio' ? (
        <AudioClip file={file} m={m} />
      ) : (
        sheet && (
          <>
            {m.pages > 1 && !covered && (
              <div className="row wrap">
                <button
                  className="icon"
                  aria-label="上一页"
                  disabled={number <= 1}
                  onClick={() => page(number - 1)}
                >
                  <ChevronLeft />
                </button>
                <span>
                  第 {number} / {m.pages} 页
                </span>
                <button
                  className="icon"
                  aria-label="下一页"
                  disabled={number >= m.pages}
                  onClick={() => page(number + 1)}
                >
                  <ChevronRight />
                </button>
                {m.page !== number && (
                  <button className="link" onClick={() => page(m.page)}>
                    回到标记页
                  </button>
                )}
              </div>
            )}
            <Surface sheet={sheet} rects={rects} covered={covered} />
          </>
        )
      )}
      {!covered && (
        <div className="row wrap">
          <small className="grow">{m.name}</small>
          {sheet && (
            <button className="icon" aria-label="放大原件" onClick={() => open(true)}>
              <Expand />
            </button>
          )}
          <button className="icon" aria-label="下载原件" onClick={() => download(file, m.name)}>
            <Download />
          </button>
        </div>
      )}
      {sheet && zoom && (
        <Modal wide title="查看原件" onClose={() => open(false)}>
          <Surface sheet={sheet} rects={rects} />
        </Modal>
      )}
    </div>
  )
}
