import { useState, useEffect, useRef, type PointerEvent } from 'react'
import { ChevronRight, ChevronLeft, Download, Expand, Play, Volume2 } from 'lucide-react'
import { clock, type Rect, type Entry, type Attachment } from './model.ts'
import { media } from './storage.ts'
import { Spinner, Banner, Input, useApp, errorText, download, Modal } from './ui.tsx'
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
  sampling?: { scale?: number; invert: boolean },
) {
  const { createWorker, OEM, PSM } = await import('tesseract.js')
  const c = sheet.canvas
  const x = (r?.x ?? 0) * c.width,
    y = (r?.y ?? 0) * c.height,
    w = (r?.w ?? 1) * c.width,
    h = (r?.h ?? 1) * c.height
  const scale = Math.min(2.5, 2600 / Math.max(w, h), sampling?.scale ?? 2.5)
  const input = base(w * scale + 30, h * scale + 30),
    ctx = input.getContext('2d')!
  ctx.fillStyle = 'white'
  ctx.fillRect(0, 0, input.width, input.height)
  if (sampling?.invert) ctx.filter = 'invert(1)'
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
import { bounds } from './classroom.ts'
import type { Cue } from './film.ts'

function AudioClip({ file, m, entry }: { file: Blob; m: Attachment; entry?: Entry }) {
  const ref = useRef<HTMLAudioElement>(null)
  const [url, set] = useState(''),
    [error, failed] = useState(false)
  const [mode, select] = useState(false)
  const range = bounds(m.at, m.end, m.gaps, entry?.lecture?.part, entry?.lecture?.clip)
  const begin = range.start / 1000,
    end = range.end / 1000
  const [trim, adjust] = useState<{ start: number; end: number }>()
  const [changing, switching] = useState(false)
  const saved = (entry?.lecture?.verified ?? []).filter(
    (c) =>
      entry?.text.includes(c.text) &&
      c.start >= range.left &&
      c.end <= range.right &&
      c.end > c.start,
  )
  async function applyClip(clip?: { start: number; end: number }) {
    if (changing || !entry?.lecture) return
    switching(true)
    try {
      ref.current?.pause()
      if (await edit(entry, (x) => ({ ...x, lecture: { ...x.lecture!, clip } }))) {
        adjust(undefined)
        notice(clip ? '已保存本次范围' : '已恢复默认范围')
      }
    } finally {
      switching(false)
    }
  }
  useEffect(() => {
    const u = URL.createObjectURL(file)
    set(u)
    return () => URL.revokeObjectURL(u)
  }, [file])

  const { edit, notice, go } = useApp()
  const [progress, report] = useState<number | null>(null)
  const [cues, put] = useState<Cue[]>([])
  const [warning, warn] = useState('')
  const [busy, wait] = useState(false)
  const [chosen, pick] = useState<number[]>([])
  const active = useRef<AbortController | null>(null),
    boundary = useRef(0)
  useEffect(
    () => () => {
      active.current?.abort()
    },
    [m.id, m.at],
  )
  async function listen() {
    if (active.current || !entry) return
    const controller = new AbortController()
    active.current = controller
    warn('')
    report(0)
    ref.current?.pause()
    try {
      const { transcribe } = await import('./local-track.ts')
      const result = await transcribe(
        file,
        { start: Math.round(begin * 1000), end: Math.round(end * 1000) },
        controller.signal,
        report,
      )
      if (controller.signal.aborted) return
      put(result)
      pick(result.map((_, i) => i))
    } catch (t) {
      if (!controller.signal.aborted)
        warn(
          t instanceof Error && /[\u4e00-\u9fff]/u.test(t.message)
            ? t.message
            : '没有读到清晰的音轨。可回听后手动补充原文。',
        )
    } finally {
      if (active.current === controller) {
        active.current = null
        report(null)
      }
    }
  }
  async function keep() {
    if (!entry || busy) return
    const text = cues
      .filter((_, i) => chosen.includes(i))
      .map((c) => c.text.trim())
      .filter(Boolean)
      .join('\n')
    if (!text) return
    if (entry.text.includes(text)) {
      warn('原文已包含这些句子，不再重复添加。')
      return
    }
    const joined = [entry.text, text].filter(Boolean).join('\n')
    if (joined.length > 50000) {
      warn('合并后超过五万字，减少要保留的句子。')
      return
    }
    wait(true)
    try {
      const lines = cues.flatMap((c, i) =>
        chosen.includes(i) && c.text.trim()
          ? [{ start: c.start, end: c.end, text: c.text.trim() }]
          : [],
      )
      if (
        await edit(entry, (x) => ({
          ...x,
          text: joined,
          lecture: x.lecture && {
            ...x.lecture,
            verified: [...(x.lecture.verified ?? []), ...lines].slice(-600),
          },
        }))
      ) {
        put([])
        pick([])
        warn('')
        notice('已把核过的句子添到原文。录音未改动。')
      }
    } finally {
      wait(false)
    }
  }
  useEffect(() => {
    if (!mode) return
    const check = window.setInterval(() => {
      const a = ref.current
      if (a && a.currentTime >= boundary.current) {
        a.pause()
        select(false)
      }
    }, 40)
    return () => clearInterval(check)
  }, [mode])
  async function play(at: number, clip: boolean, to = end) {
    if (clip && to <= at) return
    boundary.current = to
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
            if (mode && e.currentTarget.currentTime >= boundary.current) {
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
        <button className="outline" onClick={() => play(m.at / 1000, true, range.right / 1000)}>
          从标记开始
        </button>
      </div>

      {m.gaps?.length ? (
        <div className="classmap">
          <details>
            <summary>{m.gaps.length} 处暂停或中断，选段不会跨过缺口</summary>
            {m.gaps.map((g, i) => (
              <div className="classroom-gap" key={i}>
                {g.reason}
                <time>{clock(g.at)}</time>
              </div>
            ))}
          </details>
        </div>
      ) : null}
      {entry?.lecture && progress === null && !cues.length && (
        <>
          {!trim ? (
            <div className="row wrap">
              <button
                className="link"
                disabled={changing}
                onClick={() => adjust({ start: range.start, end: range.end })}
              >
                调整标记回听范围
              </button>
              {entry.lecture.clip && (
                <button className="link" disabled={changing} onClick={() => applyClip()}>
                  恢复默认选段
                </button>
              )}
            </div>
          ) : (
            <div className="classroom-ranges">
              <strong>
                从 {clock(trim.start)} 到 {clock(trim.end)}
              </strong>
              <label>
                起点
                <input
                  type="range"
                  value={trim.start}
                  min={range.left}
                  max={m.at}
                  step={1}
                  aria-valuetext={clock(trim.start)}
                  onChange={(ev) => adjust({ ...trim, start: Number(ev.target.value) })}
                />
              </label>
              <label>
                终点
                <input
                  type="range"
                  value={trim.end}
                  min={m.at}
                  max={range.right}
                  step={1}
                  aria-valuetext={clock(trim.end)}
                  onChange={(ev) => adjust({ ...trim, end: Number(ev.target.value) })}
                />
              </label>
              <small>
                需包含这个标记，单段最长十分钟。改动不剪掉录音，也不改写过去核过的原文。
              </small>
              <div className="row wrap">
                <button
                  className="outline"
                  disabled={trim.start >= trim.end}
                  onClick={() => play(trim.start / 1000, true, trim.end / 1000)}
                >
                  试听选段
                </button>
                <button
                  className="primary"
                  disabled={changing || trim.start >= trim.end || trim.end - trim.start > 600000}
                  onClick={() => applyClip(trim)}
                >
                  保存范围
                </button>
                <button className="link" disabled={changing} onClick={() => adjust(undefined)}>
                  取消调整
                </button>
              </div>
            </div>
          )}
          {saved.length > 0 && (
            <details>
              <summary>逐句回听已核对的原文 · {saved.length}</summary>
              {saved.map((c, i) => (
                <div key={i} className="classcue">
                  <button className="link" onClick={() => play(c.start / 1000, true, c.end / 1000)}>
                    <Play />
                    <time>{clock(c.start)}</time>
                  </button>
                  <p>{c.text}</p>
                  {entry &&
                    !entry.local &&
                    !entry.archived &&
                    !entry.verify &&
                    !entry.attempts.at(-1)?.dispute && (
                      <button
                        className="link"
                        onClick={() =>
                          go(
                            'agenda/notice~' + entry.id + '~' + entry.lecture!.verified!.indexOf(c),
                          )
                        }
                      >
                        用这句排日程
                      </button>
                    )}
                </div>
              ))}
            </details>
          )}
        </>
      )}
      {entry && (
        <>
          {progress === null && !cues.length && !trim && (
            <div>
              <button className="outline" disabled={end <= begin} onClick={listen}>
                本机转写标记前后
              </button>
              <small>
                普通话 · {entry.lecture?.clip ? '使用已保存范围' : '默认前 60 秒、后 30 秒'}
                。准备离线包后断网可用。
              </small>
            </div>
          )}
          {progress !== null && (
            <div className="spread">
              <span role="status">正在本机转写 {progress}%</span>
              <button className="link" onClick={() => active.current?.abort()}>
                取消转写
              </button>
            </div>
          )}
          {cues.length > 0 && (
            <>
              <strong>逐句回听，核对后勾选</strong>
              <small>识别可能有错。只把勾选的句子追加到原文，离开前请确认。</small>
              {cues.map((c, i) => (
                <div key={c.start + '-' + i} className="stack">
                  <div className="spread">
                    <label className="check">
                      <input
                        type="checkbox"
                        checked={chosen.includes(i)}
                        onChange={(ev) =>
                          pick(ev.target.checked ? [...chosen, i] : chosen.filter((k) => k !== i))
                        }
                      />
                      保留第 {i + 1} 句
                    </label>
                    <button
                      className="link"
                      onClick={() => play(c.start / 1000, true, c.end / 1000)}
                    >
                      <Play />
                      {clock(c.start)} – {clock(c.end)}
                    </button>
                  </div>
                  <Input
                    label={'校对第 ' + (i + 1) + ' 句'}
                    value={c.text}
                    set={(text) => put(cues.map((x, j) => (j === i ? { ...x, text } : x)))}
                    max={1200}
                    multi={2}
                  />
                </div>
              ))}
              <div className="row wrap">
                <button
                  className="primary"
                  disabled={busy || !chosen.some((i) => cues[i]?.text.trim())}
                  onClick={keep}
                >
                  追加核过的原文
                </button>
                <button
                  className="link"
                  disabled={busy}
                  onClick={() => {
                    put([])
                    warn('')
                  }}
                >
                  放弃这次转写
                </button>
              </div>
            </>
          )}
          {warning && <Banner tone="warn">{warning}</Banner>}
        </>
      )}
      {error && <Banner tone="warn">浏览器无法播放，请下载原件后打开。</Banner>}
    </div>
  )
}
export function Original({
  m,
  entry,
  covered = false,
}: {
  m: Attachment
  entry?: Entry
  covered?: boolean
}) {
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
        <AudioClip file={file} m={m} entry={entry} />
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
