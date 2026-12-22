import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { ArrowLeft, Film, Play, Plus, Trash2 } from 'lucide-react'
import { Banner, Input, Modal, download, errorText, useApp, usePrevent } from './ui.tsx'
import { clock, initial as makeEntry, newId, stamp, type Rect } from './model.ts'
import { Surface, recognize, useSheet } from './media.tsx'
import { boardSampling } from './class-video-ocr.ts'
import { ClassReminder } from './class-reminder.tsx'
import { FineRegion } from './fine-region.tsx'
import { lengthOf, transcribe } from './local-track.ts'
import {
  boardContrast,
  clipRange,
  newPoint,
  videoDuration,
  type ClassVideo,
  type VideoPart,
  type VideoPoint,
} from './class-video-core.ts'
import { frameCanvas, jpeg, signature } from './class-video-recorder.ts'
import { deleteClassVideos, editVideo, loadFrame, loadPart } from './class-video-store.ts'

function useURL(blob?: Blob) {
  const [value, set] = useState<string>()
  useEffect(() => {
    if (!blob) {
      set(undefined)
      return
    }
    const url = URL.createObjectURL(blob)
    set(url)
    return () => URL.revokeObjectURL(url)
  }, [blob])
  return value
}
export function Picture({ blob }: { blob: Blob }) {
  const src = useURL(blob)
  return <img className="cv-image" alt="标记时的板书" src={src} />
}
export function Thumbnail({ video, point }: { video: string; point?: string }) {
  const [blob, set] = useState<Blob>()
  useEffect(() => {
    let mounted = true
    if (point)
      void loadFrame(video, point)
        .then((b) => {
          if (mounted) set(b)
        })
        .catch(() => {})
    return () => {
      mounted = false
    }
  }, [video, point])
  return blob ? (
    <Picture blob={blob} />
  ) : (
    <span className="cv-empty">
      <Film />
    </span>
  )
}
export function DeleteVideos({
  rows,
  all,
  close,
  done,
}: {
  rows: ClassVideo[]
  all?: boolean
  close: () => void
  done: () => void
}) {
  const { lib, save } = useApp()
  const [also, include] = useState(false)
  const [busy, wait] = useState(false)
  const [error, warn] = useState('')
  const ids = new Set(rows.flatMap((v) => v.marks.flatMap((p) => p.entries)))
  const related = lib.entries.filter((x) => ids.has(x.id))
  async function erase() {
    if (busy) return
    wait(true)
    try {
      await deleteClassVideos(all ? undefined : rows[0], rows, async () => {
        if (also && related.length) {
          if (
            !(await save((d) => ({
              ...d,
              entries: d.entries.filter((e) => !ids.has(e.id)),
              blocked: [...new Set([...d.blocked, ...ids])],
              receipts: d.receipts.filter((x) => !ids.has(x.entry)),
              pinned: ids.has(d.pinned) ? '' : d.pinned,
              resume: ids.has(d.resume) ? '' : d.resume,
            })))
          ) {
            throw Error('未能删除资料库关联记录，已保留录像。')
          }
        }
      })
      done()
    } catch (err) {
      warn(errorText(err))
    } finally {
      wait(false)
    }
  }
  return (
    <Modal
      title={all ? '清空本机全部录像？' : '删除这节录像？'}
      onClose={() => {
        if (!busy) close()
      }}
    >
      <p>
        将删除{all ? '所有课堂录像' : rows[0].title}
        的原件、标记、关键帧、字幕和板书校对文字。此操作不能撤销，已导出的副本不受影响。
      </p>
      {!!related.length && (
        <label className="toggle">
          <input
            type="checkbox"
            disabled={busy}
            checked={also}
            onChange={(e) => include(e.target.checked)}
          />
          同时删除资料库中由录像生成的 {related.length} 条记录及其答卷
        </label>
      )}
      {error && <Banner tone="warn">{error}</Banner>}
      <button className="primary danger" disabled={busy} onClick={erase}>
        {all ? '确认清空录像' : '确认删除录像'}
      </button>
      <button className="link" disabled={busy} onClick={close}>
        取消
      </button>
    </Modal>
  )
}
function pointLabel(v: ClassVideo, p: VideoPoint) {
  return clock((v.parts.find((s) => s.id === p.part)?.offset ?? 0) + p.at)
}
export function VideoReview({
  initial,
  entry,
  back,
  resume,
}: {
  initial: ClassVideo
  entry?: string
  back: () => void
  resume: (v: ClassVideo) => void
}) {
  const [v, set] = useState(initial)
  const first =
    v.marks.find((p) => entry && (entry === 'mark-' + p.id || p.entries.includes(entry))) ??
    v.marks.find((p) => p.topic === '疑问') ??
    v.marks[0]
  const [partId, partTo] = useState(first?.part ?? v.parts[0]?.id)
  const [pointId, choose] = useState(first?.id ?? '')
  const [deleting, ask] = useState(false)
  const [dirty, change] = useState(false)
  const [error, warn] = useState('')
  const [pending, wait] = useState(false)
  const part = v.parts.find((x) => x.id === partId)
  const point = v.marks.find((x) => x.id === pointId)
  const manual = v.marks.filter((x) => x.topic !== '画面变化').length
  usePrevent(dirty ? '还有未保存的校对。离开会放弃修改，确定吗？' : '')
  function focus(id: string, mark = '') {
    if (dirty || pending) {
      warn('请先保存或放弃本次修改。')
      return
    }
    warn('')
    partTo(id)
    choose(mark)
  }
  async function createPoint(at: number, bytes?: Blob) {
    if (!part || pending || dirty) return
    if (v.marks.length >= 500) {
      warn('已达本节课 500 处标记上限。')
      return
    }
    const p = newPoint(part.id, at, '补记', 0, '')
    const marks = [...v.marks, p].sort((x, y) => {
      const absolute = (r: VideoPoint) => (v.parts.find((b) => b.id === r.part)?.offset ?? 0) + r.at
      return absolute(x) - absolute(y)
    })
    wait(true)
    try {
      const updated = await editVideo(
        { ...v, marks },
        bytes ? { frame: { point: p.id, bytes } } : {},
      )
      set(updated)
      choose(p.id)
    } catch (err) {
      warn(errorText(err))
    } finally {
      wait(false)
    }
  }
  const marks = (
    <aside className="cv-list sheet stack">
      <h2>这节课标了 {manual} 处</h2>
      <small>另有 {v.marks.length - manual} 处画面变化候选，可能包含镜头移动。</small>
      <div className="cv-index">
        {v.marks.map((m) => (
          <button
            key={m.id + ':' + m.frame + ':' + m.entries.length}
            className="cv-card"
            aria-current={m.id === pointId}
            onClick={() => focus(m.part, m.id)}
          >
            <Thumbnail video={v.id} point={m.id} />
            <span>
              <strong>
                {pointLabel(v, m)} · {m.topic}
                {m.page ? ' · 第 ' + m.page + ' 页' : ''}
              </strong>
              <small>{(m.note || m.board || m.caption || '回到这一步').slice(0, 48)}</small>
            </span>
          </button>
        ))}
      </div>
      <details className="cv-details" open={!point}>
        <summary>分段回看 · {v.parts.length} 段</summary>
        <small>每段之间有停录，时间不含暂停。选中一段即可在回放时补记。</small>
        {v.parts.map((p, i) => (
          <button
            key={p.id}
            className="cv-part"
            aria-current={partId === p.id && !point}
            onClick={() => focus(p.id)}
          >
            第 {i + 1} 段 · {clock(p.offset)} 至 {clock(p.offset + p.duration)}
            <small>
              {p.audio ? '含声音' : '无声'} · {p.reason || '意外中断，请检查片尾'} ·{' '}
              {(p.bytes / 1048576).toFixed(1)} MiB
            </small>
          </button>
        ))}
      </details>
      <button className="link danger" disabled={pending} onClick={() => ask(true)}>
        <Trash2 />
        删除这节录像
      </button>
    </aside>
  )
  return (
    <>
      <div className="cv-title">
        <button
          className="icon"
          onClick={() => {
            if (dirty) warn('请先保存或放弃本次修改。')
            else back()
          }}
          aria-label="返回课堂"
        >
          <ArrowLeft />
        </button>
        <div className="grow">
          <h1>{v.title}</h1>
          <small>
            {stamp(v.created)} · {clock(videoDuration(v))} · 仅本机
          </small>
        </div>
        {!v.done && (
          <button className="outline" disabled={dirty || pending} onClick={() => resume(v)}>
            接着录
          </button>
        )}
      </div>
      {!v.done && (
        <Banner tone="warn">
          上次录制未完成。已保留写入的片段和标记，末段可能不完整。接着录会新开一段。
        </Banner>
      )}
      {error && <Banner tone="warn">{error}</Banner>}
      <div className="workgrid cv-review">
        {part && (
          <Playback
            key={part.id}
            v={v}
            part={part}
            point={point}
            dirty={dirty}
            pending={pending}
            create={createPoint}
            change={(x) => {
              change(x)
              if (!x) warn('')
            }}
            save={set}
            wait={wait}
            remove={() => choose('')}
          />
        )}
        {marks}
      </div>
      {deleting && <DeleteVideos rows={[v]} close={() => ask(false)} done={back} />}
    </>
  )
}

type PlayerProps = {
  v: ClassVideo
  part: VideoPart
  point?: VideoPoint
  change: (dirty: boolean) => void
  dirty: boolean
  pending: boolean
  wait: (b: boolean) => void
  create: (at: number, blob?: Blob) => Promise<void>
  save: (v: ClassVideo) => void
  remove: () => void
}
function Playback(props: PlayerProps) {
  const { v, part, point, change, dirty, pending, wait, create, save, remove } = props
  const { lib } = useApp()
  const [blob, file] = useState<Blob>()
  const [duration, measure] = useState(part.duration)
  const [problem, warn] = useState('')
  const [error, fail] = useState('')
  const [exporting, confirm] = useState(false)
  const [draft, set] = useState(point)
  const [now, position] = useState(0)
  const [reset, resetEdit] = useState(0)
  const player = useRef<HTMLVideoElement>(null)
  const limit = useRef(false)
  const url = useURL(blob)
  useLayoutEffect(() => {
    // Stop outstanding media range reads before the previous object URL is released.
    const el = player.current
    if (!el || !url) return
    return () => {
      if (el.getAttribute('src') === url) {
        el.pause()
        el.removeAttribute('src')
        el.load()
      }
    }
  }, [url])
  useEffect(() => {
    let mounted = true
    void loadPart(v.id, part)
      .then(async (data) => {
        if (!mounted) return
        file(data)
        const length = await lengthOf(data)
        if (mounted) measure(length)
      })
      .catch(() => {
        if (mounted) warn('片段不完整或当前设备无法播放。仍可整理已保存的画面和文字。')
      })
    return () => {
      mounted = false
    }
  }, [part.id, v.id])
  useEffect(() => {
    set(point)
    change(false)
    fail('')
  }, [point?.id])
  useEffect(() => {
    const el = player.current
    if (!el || !url) return
    limit.current = false
    el.pause()
    const seek = () => {
      el.currentTime = (point ? clipRange(point, duration).start : 0) / 1000
    }
    if (el.readyState >= 1) seek()
    else el.addEventListener('loadedmetadata', seek, { once: true })
    return () => el.removeEventListener('loadedmetadata', seek)
  }, [point?.id, url])
  const pick = draft?.id === point?.id ? draft : point
  const range = pick ? clipRange(pick, duration) : { start: 0, end: duration }
  function startPlayback(from: number) {
    const el = player.current
    if (!el) return
    limit.current = !!pick
    el.currentTime = from / 1000
    void el.play().catch(() => fail('当前片段无法播放，试试关键帧。'))
  }
  function patch(fields: Partial<VideoPoint>) {
    if (!pick) return
    set({ ...pick, ...fields })
    change(true)
  }
  async function snapshot() {
    const el = player.current
    if (!el || el.seeking || el.readyState < 2)
      throw Error('当前画面还没读清，请稍候或换个时间点。')
    el.pause()
    const at = Math.round(el.currentTime * 1000)
    return { at, bytes: await jpeg(frameCanvas(el)) }
  }
  async function savePoint(newPoint: VideoPoint, bytes?: Blob) {
    const next = await editVideo(
      { ...v, marks: v.marks.map((m) => (m.id === newPoint.id ? newPoint : m)) },
      bytes ? { frame: { point: newPoint.id, bytes } } : {},
    )
    save(next)
    set(newPoint)
    change(false)
  }
  async function erase() {
    if (!point || lib.entries.some((e) => point.entries.includes(e.id))) return
    wait(true)
    try {
      const next = await editVideo(
        { ...v, marks: v.marks.filter((x) => x.id !== point.id) },
        { dropFrame: point.id },
      )
      save(next)
      set(undefined)
      change(false)
      remove()
    } catch (err) {
      fail(errorText(err))
    } finally {
      wait(false)
    }
  }
  return (
    <div className="stack">
      <section className="sheet stack">
        <div className="row wrap">
          <h2 className="grow">{pick ? pointLabel(v, pick) + ' · ' + pick.topic : '整段回看'}</h2>
          {pick?.page ? <span className="pill">课件第 {pick.page} 页</span> : null}
          <span className="pill">{part.audio ? '含声音' : '无声录像'}</span>
        </div>
        {url && (
          <video
            className="cv-playback"
            aria-label="课堂录像回放"
            ref={player}
            controls
            playsInline
            src={url}
            muted={!!pick?.muted}
            onError={() => warn('无法解码这段视频。可用已保存的关键帧继续整理。')}
            onTimeUpdate={(e) => {
              const el = e.currentTarget
              const at = Math.round(el.currentTime * 1000)
              position(at)
              if (limit.current && at >= range.end) {
                el.pause()
                limit.current = false
              }
            }}
          />
        )}
        {problem && <Banner tone="warn">{problem}</Banner>}
        {error && <Banner tone="warn">{error}</Banner>}
        {blob && (
          <>
            <div className="row wrap">
              <button className="primary" onClick={() => startPlayback(range.start)}>
                <Play />
                {pick ? '回放选段' : '从头播放'}
              </button>
              <button
                className="outline"
                disabled={dirty || pending}
                onClick={async () => {
                  try {
                    const { at, bytes } = await snapshot()
                    await create(at, bytes)
                  } catch (e) {
                    fail(errorText(e))
                  }
                }}
              >
                <Plus />
                此处补记
              </button>
              {pick && pick.at - range.start > 3000 && pick.at < range.end && (
                <button className="link" onClick={() => startPlayback(pick.at - 3000)}>
                  从标记前 3 秒播放
                </button>
              )}
              <small>课堂位置 {clock(part.offset + now)}</small>
            </div>
            {pick && (
              <details className="cv-details">
                <summary>
                  调整回看范围 · {clock(part.offset + range.start)} 至{' '}
                  {clock(part.offset + range.end)}
                </summary>
                <p>默认从标记前 60 秒到后 30 秒，遇到暂停自动截断。回看设置不会改写原片。</p>
                <label>
                  起点{' '}
                  <input
                    type="range"
                    aria-label="录像起点"
                    disabled={pending}
                    min={0}
                    max={range.end - 1}
                    step={1}
                    value={range.start}
                    onChange={(e) => patch({ start: Number(e.target.value), caption: '' })}
                  />
                </label>
                <label>
                  终点{' '}
                  <input
                    type="range"
                    aria-label="录像终点"
                    disabled={pending}
                    min={range.start + 1}
                    max={duration}
                    step={1}
                    value={range.end}
                    onChange={(e) => patch({ end: Number(e.target.value), caption: '' })}
                  />
                </label>
                <small>改变范围会清空该处字幕草稿，保存前可撤销。</small>
                {part.audio && (
                  <label className="toggle">
                    <input
                      type="checkbox"
                      disabled={pending}
                      checked={pick.muted}
                      onChange={(e) => patch({ muted: e.target.checked })}
                    />
                    此处回放静音
                  </label>
                )}
              </details>
            )}
            <button className="link" onClick={() => confirm(true)}>
              导出本段原始录像
            </button>
          </>
        )}
        {!pick && <small>播放到需要的画面，点「此处补记」即可圈出关键步骤、校对、提问。</small>}
      </section>
      {pick && point && (
        <Evidence
          key={pick.id + ':' + reset}
          v={v}
          part={part}
          p={pick}
          blob={blob}
          pending={pending}
          wait={wait}
          dirty={dirty}
          range={range}
          patch={patch}
          snap={snapshot}
          savePoint={savePoint}
          erase={erase}
          reset={() => {
            set(point)
            change(false)
            resetEdit(reset + 1)
          }}
        />
      )}
      {exporting && blob && (
        <Modal title="导出未经处理的原片？" onClose={() => confirm(false)}>
          <p>
            将导出这一整段原始录像，包含{part.audio ? '声音及' : ''}
            全部画面。选段、静音与关键帧遮挡均不会改变原片。请确认有权保存并妥善保管文件。
          </p>
          <button
            className="primary"
            onClick={() => {
              download(
                blob,
                '课堂-' + part.id.slice(0, 8) + (part.mime.includes('mp4') ? '.mp4' : '.webm'),
              )
              confirm(false)
            }}
          >
            已确认，导出原片
          </button>
          <button className="link" onClick={() => confirm(false)}>
            取消
          </button>
        </Modal>
      )}
    </div>
  )
}

type EvidenceProps = {
  v: ClassVideo
  part: VideoPart
  p: VideoPoint
  blob?: Blob
  pending: boolean
  dirty: boolean
  wait: (b: boolean) => void
  patch: (change: Partial<VideoPoint>) => void
  snap: () => Promise<{ at: number; bytes: Blob }>
  range: { start: number; end: number }
  savePoint: (x: VideoPoint, b?: Blob) => Promise<void>
  erase: () => Promise<void>
  reset: () => void
}
function Evidence({
  v,
  p,
  part,
  blob,
  pending,
  dirty,
  wait,
  patch,
  snap,
  range,
  savePoint,
  erase,
  reset,
}: EvidenceProps) {
  const { lib, add, go, block } = useApp()
  // A note can be deleted from the library before its source recording.
  const linked = p.entries.filter((id) => lib.entries.some((x) => x.id === id))
  const [image, set] = useState<Blob>()
  const area = p.box
  const [error, warn] = useState('')
  const [message, say] = useState('')
  const [confirm, ask] = useState<'send' | 'delete'>()
  const [permit, allow] = useState(false)
  const [progress, report] = useState('')
  const [checked, check] = useState(false)
  const [suggest, suggested] = useState<{ field: 'board' | 'caption'; value: string }>()
  const [changed, modify] = useState(false)
  const abort = useRef<AbortController | undefined>(undefined)
  const { sheet, err } = useSheet(image ?? null)
  const words = [p.board.trim(), p.caption.trim()].filter(Boolean).join('\n')
  const note = p.note.trim() || '请只解释这一步，再给我一道不同的练习。'
  useEffect(() => {
    let mounted = true
    loadFrame(v.id, p.id)
      .then((b) => {
        if (mounted) set(b)
      })
      .catch(() => {
        if (mounted) warn('关键帧没有读出，请回放后重选。')
      })
    return () => {
      mounted = false
      abort.current?.abort()
    }
  }, [v.id, p.id])
  useEffect(() => {
    // A transcript from a different window is no longer a valid candidate.
    suggested((s) => (s?.field === 'caption' ? undefined : s))
    check(false)
  }, [p.start, p.end, p.muted])
  function select(box?: Rect) {
    if (pending) return
    patch({ box })
    suggested((s) => (s?.field === 'board' ? undefined : s))
    check(false)
  }
  function replace(bytes: Blob, at = p.frame) {
    set(bytes)
    modify(true)
    check(false)
    suggested(undefined)
    patch({ frame: at, board: '', box: undefined })
    say('已更新关键帧，原片未改动。请对照画面重新校对板书。')
  }
  async function task(action: () => Promise<void>) {
    if (pending) return
    wait(true)
    warn('')
    say('')
    try {
      await action()
    } catch (e) {
      warn(errorText(e))
    } finally {
      report('')
      wait(false)
    }
  }
  async function editFrame(mask: boolean) {
    if (!sheet || !area) return
    const source = sheet.canvas,
      c = document.createElement('canvas')
    const x = Math.floor(area.x * source.width),
      y = Math.floor(area.y * source.height)
    const w = Math.ceil(area.w * source.width),
      h = Math.ceil(area.h * source.height)
    c.width = mask ? source.width : w
    c.height = mask ? source.height : h
    const ctx = c.getContext('2d')!
    ctx.drawImage(source, mask ? 0 : -x, mask ? 0 : -y)
    if (mask) {
      ctx.fillStyle = '#101d19'
      ctx.fillRect(x - 1, y - 1, w + 2, h + 2)
    }
    replace(await jpeg(c))
  }
  async function board() {
    if (!sheet) return
    const sampling = boardSampling(sheet.canvas, area)
    if ((sampling.lines ?? 0) < 2 && !boardContrast(signature(sheet.canvas, area))) {
      throw Error(
        area ? '选区对比度不足，请重新框选或手工抄写。' : '这帧对比度不足，请换一帧或手工抄写。',
      )
    }
    report('准备本机文字识别…')
    const text = await recognize(sheet, area, report, sampling)
    if (!text.trim()) throw Error('没有读清板书，请换一帧或缩小选区。')
    suggested({ field: 'board', value: text.slice(0, 3000) })
  }
  async function speech() {
    if (!blob || !part.audio || p.muted) return
    const cancel = new AbortController()
    abort.current = cancel
    report('准备本机转写…')
    const rows = await transcribe(blob, range, cancel.signal, (n) => report('本机转写 ' + n + '%'))
    suggested({
      field: 'caption',
      value: rows
        .map((r) => r.text)
        .join('。')
        .slice(0, 5000),
    })
    abort.current = undefined
  }
  async function create() {
    if (!checked || !words) return
    const entryId = newId()
    const file = permit ? undefined : image
    const point = { ...p, entries: [...linked, entryId] }
    const fileId = newId()
    const entry = makeEntry(note, {
      id: entryId,
      course: v.title,
      local: !permit,
      text: words,
      sourceName: '课堂视频 · ' + pointLabel(v, p) + (p.page ? ' · 第 ' + p.page + ' 页' : ''),
      media: file
        ? {
            id: fileId,
            kind: 'image',
            name: '已核对的板书.jpg',
            page: 1,
            pages: 1,
            at: p.frame,
            end: part.duration,
            rects: area ? [area] : [],
            angle: 0,
          }
        : null,
    })
    // Record linkage before committing the notebook so a crash between stores
    // cannot leave an untracked, potentially sensitive derived entry.
    await savePoint(point, changed ? image : undefined)
    if (await add([entry], file ? new Map([[fileId, file]]) : undefined)) {
      block('')
      go('item/' + entryId)
    } else throw Error('记录未能加入资料库，已保留录像和校对。')
  }
  return (
    <section className="sheet stack">
      <h2>关键帧 · {clock(part.offset + p.frame)}</h2>
      {image && sheet ? (
        <>
          <p>在画面上框出变量或推导。看不清时，移动上方视频进度再取一帧。</p>
          <Surface sheet={sheet} rects={area ? [area] : []} mark={select} />
          <FineRegion sheet={sheet} rects={area ? [area] : []} disabled={pending} apply={select} />
          {area && (
            <div className="row wrap">
              <button
                className="outline"
                disabled={pending}
                onClick={() => task(() => editFrame(false))}
              >
                只保留框内
              </button>
              <button
                className="outline"
                disabled={pending}
                onClick={() => task(() => editFrame(true))}
              >
                遮挡框内
              </button>
              <button className="link" disabled={pending} onClick={() => select(undefined)}>
                取消选区
              </button>
            </div>
          )}
          <small>裁剪和遮挡只用于关键帧。换帧或编辑图像将清空该处板书草稿，保存前可撤销。</small>
        </>
      ) : (
        <small>{err || '暂无可读画面，仍能记笔记或从回放重新取帧。'}</small>
      )}
      <div className="row wrap">
        {blob && (
          <button
            className="outline"
            disabled={pending}
            onClick={() =>
              task(async () => {
                const b = await snap()
                replace(b.bytes, b.at)
              })
            }
          >
            用回放当前帧
          </button>
        )}
        {sheet && (
          <button className="outline" disabled={pending} onClick={() => task(board)}>
            {area ? '识别选区' : '本机识别板书'}
          </button>
        )}
        {part.audio && !p.muted && blob && (
          <button className="outline" disabled={pending} onClick={() => task(speech)}>
            本机转写选段
          </button>
        )}
      </div>
      <small>
        断网前请在设置中准备离线包。手写公式易识别错误，请逐个核对符号。读不清就重选或手写。
      </small>
      {progress && <p role="status">{progress}</p>}
      {suggest && (
        <div className="cv-draft">
          <strong>{suggest.field === 'board' ? '板书' : '字幕'}候选 · 尚未校对</strong>
          <p>{suggest.value}</p>
          <button
            className="outline"
            disabled={pending}
            onClick={() => {
              patch({ [suggest.field]: suggest.value })
              check(false)
              suggested(undefined)
            }}
          >
            放入校对框
          </button>
          <button className="link" onClick={() => suggested(undefined)}>
            不用这次识别
          </button>
        </div>
      )}
      <fieldset className="cv-fields" disabled={pending}>
        <Input
          label="板书原文"
          value={p.board}
          set={(board) => {
            patch({ board })
            check(false)
          }}
          multi={2}
          max={3000}
          placeholder="写出屏幕上的前后两行，保留符号和条件"
        />
        <Input
          label="本段字幕"
          value={p.caption}
          set={(caption) => {
            patch({ caption })
            check(false)
          }}
          multi={2}
          max={5000}
          optional
        />
        <Input
          label="这一刻的疑问或笔记"
          value={p.note}
          set={(note) => {
            patch({ note })
            check(false)
          }}
          max={600}
          placeholder="这两行之间省了哪一步？"
        />
        <label className="field">
          对应课件页
          <input
            aria-label="对应课件页"
            type="number"
            min={0}
            max={9999}
            placeholder="未设"
            value={p.page || ''}
            onChange={(e) =>
              patch({ page: Math.max(0, Math.min(9999, Math.trunc(Number(e.target.value)) || 0)) })
            }
          />
        </label>
      </fieldset>
      {message && <p role="status">{message}</p>}
      <div className="row wrap">
        <button
          className="outline"
          disabled={pending || !dirty}
          onClick={() =>
            task(async () => {
              await savePoint(p, changed ? image : undefined)
              modify(false)
              say('已保存本处校对')
            })
          }
        >
          保存校对
        </button>
        {dirty && (
          <button className="link" disabled={pending} onClick={reset}>
            放弃修改
          </button>
        )}
        {!linked.length && (
          <button className="link danger" disabled={pending} onClick={() => ask('delete')}>
            删除这处标记
          </button>
        )}
      </div>
      {p.topic === '作业' && (
        <ClassReminder key={p.id} video={v} point={p} disabled={pending || dirty} />
      )}
      <label className="toggle">
        <input
          type="checkbox"
          disabled={pending || !words}
          checked={checked && !!words}
          onChange={(e) => check(e.target.checked)}
        />
        我已对照画面或声音，确认上述原文无误
      </label>
      <button
        className="primary"
        disabled={!checked || !words || pending || linked.length >= 80}
        onClick={() => {
          allow(false)
          ask('send')
        }}
      >
        用这一步提问和练习
      </button>
      {error && <Banner tone="warn">{error}</Banner>}
      {linked.map((id, i) => (
        <button
          className="link"
          disabled={dirty || pending}
          key={id}
          onClick={() => go('item/' + id)}
        >
          回到第 {i + 1} 次提问与练习
        </button>
      ))}
      {confirm === 'send' && (
        <Modal title="核对要带入的内容" onClose={() => ask(undefined)}>
          <p>问题</p>
          <strong>{note}</strong>
          <p>校对后的原文</p>
          <p className="cv-draft">{words}</p>
          {!permit && image && <Picture blob={image} />}
          <label className="toggle">
            <input type="checkbox" checked={permit} onChange={(e) => allow(e.target.checked)} />
            已获许可，只将这些文字另存为可联网提问的普通资料
          </label>
          <small>
            {permit
              ? '不会附带图片、声音或视频。下一步提问时仍需预览并单独同意实际发送的文字。普通资料可能进入备份。'
              : '默认保密，关键帧和文字只用于本机学习，不调用联网模型。'}
          </small>
          <button
            className="primary"
            onClick={() => {
              ask(undefined)
              void task(create)
            }}
          >
            {permit ? '只存文字并继续' : '仅本机保存并继续'}
          </button>
          <button className="link" onClick={() => ask(undefined)}>
            返回校对
          </button>
        </Modal>
      )}
      {confirm === 'delete' && (
        <Modal title="删除这处标记？" onClose={() => ask(undefined)}>
          <p>同时删除该标记的关键帧、笔记和校对。原始录像保留。</p>
          <button
            className="primary danger"
            onClick={() => {
              ask(undefined)
              void erase()
            }}
          >
            确认删除标记
          </button>
          <button className="link" onClick={() => ask(undefined)}>
            取消
          </button>
        </Modal>
      )}
    </section>
  )
}
