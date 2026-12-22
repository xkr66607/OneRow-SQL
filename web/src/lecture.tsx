import { useEffect, useState, useRef } from 'react'
import { Mic, Pause, Play, Square, Flag, Pencil, Save, Trash2 } from 'lucide-react'
import { Title, usePrevent, useApp, Banner, Modal, Input, Courses, Row } from './ui.tsx'
import { initial, clock, newId, type Attachment } from './model.ts'
import { type Topic, topics, type Gaps } from './classroom.ts'
import { blankInk } from './ink.ts'
import { FineRegion } from './fine-region.tsx'
import { useSheet, Surface } from './media.tsx'
import { Camera } from 'lucide-react'
import { ClassVideos, VideoShelf, LinkedVideo } from './class-videos.tsx'
import type { ClassVideo } from './class-video-core.ts'
import { Video } from 'lucide-react'
import './classroom.css'
import type { Entry, Rect } from './model.ts'

type Mark = { id: string; at: number; part: number; topic: Topic; note: string; shot?: Blob }
type Shot = { at: number; part: number; file: File }

function ReviewBoard({
  photo,
  accept,
  dismiss,
}: {
  photo: Shot
  accept: (x: Blob) => void
  dismiss: () => void
}) {
  const { sheet, err } = useSheet(photo.file)
  const [area, choose] = useState<Rect>()
  const [error, warn] = useState('')
  const [busy, wait] = useState(false)
  async function save() {
    if (!sheet || busy) return
    wait(true)
    try {
      const c = sheet.canvas,
        b = area ?? { x: 0, y: 0, w: 1, h: 1 }
      const cut = document.createElement('canvas')
      cut.width = Math.max(1, Math.round(b.w * c.width))
      cut.height = Math.max(1, Math.round(b.h * c.height))
      cut.getContext('2d')!.drawImage(c, -b.x * c.width, -b.y * c.height)
      const image = await new Promise<Blob | null>((ok) => cut.toBlob(ok, 'image/jpeg', 0.9))
      if (!image) throw Error()
      accept(image)
    } catch {
      warn('没有读清图片，请换一张。')
    } finally {
      wait(false)
    }
  }
  return (
    <Modal title={'板书 · ' + clock(photo.at)} onClose={dismiss}>
      <p>只保留经许可的区域，避开姓名和旁人。拖动框选，或用下方按钮调整。</p>
      {sheet && (
        <Surface sheet={sheet} rects={area ? [area] : []} mark={(b) => choose(b)} compact />
      )}
      {sheet && (
        <FineRegion sheet={sheet} rects={area ? [area] : []} disabled={busy} apply={choose} />
      )}
      {area && (
        <button className="link" onClick={() => choose(undefined)}>
          重选范围
        </button>
      )}
      <small>
        {area ? '只保存框内的图像。' : '未框选将保存整张图。'}原始文件和照片定位信息不会写入记录。
      </small>
      {(err || error) && <Banner tone="warn">{err || error}</Banner>}
      <button className="primary" disabled={!sheet || busy} onClick={save}>
        {area ? '用选区标记此刻' : '用这张图标记此刻'}
      </button>
      <button className="link" disabled={busy} onClick={dismiss}>
        取消插图
      </button>
    </Modal>
  )
}
type State = 'new' | 'asking' | 'live' | 'paused' | 'finished' | 'writing'
export default function Lecture() {
  const { lib, go, add, block, notice, id: sourceEntry } = useApp()
  const [state, set] = useState<State>('new'),
    [allowed, consent] = useState(false)
  const [marks, update] = useState<Mark[]>([]),
    [question, note] = useState(''),
    [course, subject] = useState(''),
    [duration, time] = useState(0)
  const [audio, file] = useState<Blob>(),
    [error, fail] = useState(''),
    [confirm, check] = useState(false)
  const start = useRef(0),
    stored = useRef(0),
    rec = useRef<MediaRecorder | null>(null),
    here = useRef(true)
  const [msg, last] = useState('')
  const [topic, tag] = useState<Topic>('疑问')
  const [gaps, record] = useState<Gaps>([])
  const [still, review] = useState<Shot>()
  const [quota, report] = useState('')
  const [bytes, amount] = useState(0)
  const [silent, mute] = useState(false)
  const [video, openVideo] = useState<ClassVideo | 'new'>()
  const [photoConsent, requestPhoto] = useState(false)
  const board = useRef<HTMLInputElement>(null)
  const pending = useRef(false)
  const choose = useRef<HTMLInputElement>(null)
  const cameraTime = useRef({ at: 0, part: 0 })
  const cuts = useRef<Gaps>([])
  useEffect(() => {
    navigator.storage
      ?.estimate?.()
      .then((r) => {
        if (r.quota && r.usage !== undefined)
          report(
            '浏览器估计可用 ' + Math.max(0, Math.floor((r.quota - r.usage) / 1048576)) + ' MiB',
          )
      })
      .catch(() => {})
  }, [])
  function gap(reason: Gaps[number]['reason']) {
    if (cuts.current.length >= 500) return
    pauseClock()
    const list = [...cuts.current, { at: stored.current, reason }]
    cuts.current = list
    record(list)
  }
  function hold(reason: Gaps[number]['reason']) {
    const r = rec.current
    if ((!r && !start.current) || (r && r.state !== 'recording')) return
    if (cuts.current.length >= 499) {
      end()
      return
    }
    r?.pause()
    r?.stream.getAudioTracks().forEach((t) => {
      t.enabled = false
    })
    gap(reason)
    set('paused')
    last(reason + '，需手动继续。标记回听不会跨过这里。')
  }
  useEffect(() => {
    if (state !== 'live') return
    const check = () => {
      if (document.hidden) hold('切到后台')
    }
    document.addEventListener('visibilitychange', check)
    check()
    return () => document.removeEventListener('visibilitychange', check)
  }, [state])
  function startNotes() {
    if (state !== 'new') return
    mute(true)
    fail('')
    start.current = performance.now()
    set('live')
  }
  function insertPhoto(image: Blob) {
    if (!still) return
    if (marks.reduce((total, m) => total + (m.shot?.size || 0), image.size) > 25 * 1024 * 1024) {
      review(undefined)
      fail('本次板书已经达到 25 MiB，请先保存。')
      return
    }
    mark(still.at, still.part, image)
    review(undefined)
  }
  function pickPhoto(file?: File) {
    if (!file) return
    if (!/^image\/(png|jpeg|webp)$/.test(file.type) || file.size > 24 * 1024 * 1024) {
      fail('请选择 24 MiB 以内的 PNG、JPEG 或 WebP 照片。')
      return
    }
    fail('')
    review({ ...cameraTime.current, file })
  }
  const active = state === 'live' || state === 'paused'
  usePrevent(state === 'new' && !question ? '' : '离开会停止录制，并放弃这次未保存的标记。继续吗？')
  function elapsed() {
    return Math.round(stored.current + (start.current ? performance.now() - start.current : 0))
  }
  function pauseClock() {
    stored.current = elapsed()
    start.current = 0
    time(stored.current)
  }
  useEffect(() => {
    return () => {
      here.current = false
      const r = rec.current
      if (r) {
        if (r.state !== 'inactive') r.stop()
        r.stream.getTracks().forEach((t) => t.stop())
      }
    }
  }, [])
  useEffect(() => {
    if (state !== 'live') return
    const id = window.setInterval(() => {
      time(elapsed())
      if (elapsed() >= 60 * 60 * 1000) end()
    }, 250)
    return () => clearInterval(id)
  }, [state])
  async function begin() {
    if (!allowed || state !== 'new') return
    set('asking')
    fail('')
    let stream: MediaStream | undefined
    try {
      if (!navigator.mediaDevices?.getUserMedia || !window.MediaRecorder) throw Error()
      stream = await navigator.mediaDevices.getUserMedia({ audio: true })
      if (!here.current) {
        stream.getTracks().forEach((t) => t.stop())
        return
      }
      const mimeType = [
        'audio/webm;codecs=opus',
        'audio/mp4',
        'audio/ogg;codecs=opus',
        'audio/webm',
      ].find((m) => MediaRecorder.isTypeSupported(m))
      if (!mimeType) throw Error()
      const r = new MediaRecorder(stream, { mimeType, audioBitsPerSecond: 48000 }),
        chunks: Blob[] = []
      rec.current = r
      for (const track of stream.getAudioTracks()) {
        track.onmute = () => {
          if (here.current) hold('麦克风中断')
        }
        track.onended = () => {
          if (here.current && r.state !== 'inactive') {
            if (start.current) gap('录制意外结束')
            fail('音轨已中断，请先保存收到的录音和标记。')
            r.stop()
          }
        }
      }
      let bytes = 0
      r.ondataavailable = (e) => {
        if (e.data.size) {
          chunks.push(e.data)
          bytes += e.data.size
          if (here.current) amount(bytes)
        }
        if (bytes > 50 * 1024 * 1024 && r.state !== 'inactive') {
          fail('本段已达到保存上限。请先保存，再开始下一段。')
          r.stop()
        }
      }
      r.onerror = () => {
        if (here.current) {
          if (start.current) gap('录制意外结束')
          fail('录音被设备中断，请检查已录片段。标记仍可保存。')
        }
      }
      r.onstop = () => {
        r.stream.getTracks().forEach((t) => t.stop())
        if (!here.current) return
        if (start.current) gap('录制意外结束')
        pauseClock()
        if (bytes > 0) file(new Blob(chunks, { type: mimeType }))
        else fail('没有取得录音。仍可保存文字标记。')
        set('finished')
      }
      r.start(1000)
      start.current = performance.now()
      set('live')
    } catch {
      rec.current = null
      stream?.getTracks().forEach((t) => t.stop())
      fail('无法使用麦克风。请检查站点权限，也可以不录音只记问题。')
      set('new')
    }
  }
  function mark(at = elapsed(), part = cuts.current.length, shot?: Blob) {
    if (marks.length >= 500) {
      fail('这节课已有 500 个标记，先结束并保存。')
      return
    }
    const selected = shot ? '板书' : topic
    update((old) => [
      ...old,
      {
        id: newId(),
        at,
        part,
        topic: selected,
        shot,
        note: question.trim() || clock(at) + (selected === '疑问' ? ' 这里没听懂' : ' ' + selected),
      },
    ])
    note('')
    tag('疑问')
    last(
      '暂记在 ' + clock(at) + (silent ? '，结束后请保存文字标记。' : '，结束录课并保存后可回听。'),
    )
  }
  function toggle() {
    const r = rec.current
    if (state === 'live') hold('主动暂停')
    else if (state === 'paused') {
      if (!silent && (!r || r.state !== 'paused')) return
      if (
        r &&
        r.stream.getAudioTracks().some((track) => track.muted || track.readyState !== 'live')
      ) {
        fail('麦克风仍不可用。请先结束并保存已有记录。')
        return
      }
      r?.stream.getAudioTracks().forEach((t) => {
        t.enabled = true
      })
      r?.resume()
      start.current = performance.now()
      last('已继续，本次时长不包含暂停。')
      set('live')
    }
  }
  function end() {
    check(false)
    if (!rec.current) {
      pauseClock()
      set('finished')
      return
    }
    const r = rec.current
    if (r.state === 'inactive') return
    pauseClock()
    r.stop()
    set('writing')
  }
  async function save() {
    if (pending.current || state !== 'finished') return
    pending.current = true
    set('writing')
    try {
      const title = course.trim() || '课堂记录',
        session = newId(),
        id = newId()
      const rows: Mark[] = marks.slice()
      if (question.trim())
        rows.push({ id: newId(), note: question.trim(), at: duration, part: gaps.length, topic })
      if (!rows.length)
        rows.push({ id: newId(), at: 0, part: 0, topic: '疑问', note: title + ' · 完整录音' })
      const ext = audio?.type.startsWith('audio/mp4')
        ? 'mp4'
        : audio?.type.startsWith('audio/ogg')
          ? 'ogg'
          : 'webm'
      const files = new Map<string, Blob>()
      if (audio) files.set(id, audio)
      const entries: Entry[] = []
      const lockedSession =
        !!audio && rows.some((x) => x.topic === '私人想法' || !!x.shot || x.topic === '手写')
      for (const x of rows.reverse()) {
        const pin = { session, part: x.part, topic: x.topic, at: x.at, speaker: '' }
        const local = lockedSession || x.topic === '私人想法' || !!x.shot || x.topic === '手写'
        const photo: Attachment | null = x.shot
          ? {
              id: newId(),
              kind: 'image',
              name: '课堂板书.jpg',
              page: 1,
              pages: 1,
              rects: [],
              angle: 0,
              at: x.at,
              end: duration,
            }
          : null
        if (photo && x.shot) files.set(photo.id, x.shot)
        const peer = photo && audio ? newId() : undefined
        const clip: Attachment | null = audio
          ? {
              id,
              kind: 'audio',
              name: '课堂-' + id.slice(0, 8) + '.' + ext,
              page: 1,
              pages: 1,
              rects: [],
              angle: 0,
              at: x.at,
              end: duration,
              gaps,
            }
          : null
        entries.push(
          initial(x.note, {
            id: x.id,
            course: title,
            kind: audio ? 'audio' : 'note',
            local,
            lecture: { ...pin, peer },
            media: clip ?? photo,
            ink: x.topic === '手写' ? blankInk() : undefined,
            sourceName: '课堂 · ' + clock(x.at) + ' · ' + x.topic,
          }),
        )
        if (peer && photo)
          entries.push(
            initial(x.note + ' · 板书图', {
              id: peer,
              course: title,
              local: true,
              media: photo,
              lecture: { ...pin, peer: x.id, side: true },
            }),
          )
      }
      if (await add(entries, files)) {
        block('')
        go('item/' + entries[0].id)
        notice('已存到资料库 · ' + rows.length + ' 个标记')
      } else set('finished')
    } finally {
      pending.current = false
    }
  }
  if (sourceEntry)
    return <LinkedVideo entry={sourceEntry} key={sourceEntry} back={() => go('record')} />
  if (video)
    return <ClassVideos initial={video} course={course} back={() => openVideo(undefined)} />
  const recent = lib.entries.filter((x) => x.kind === 'audio' && !x.archived).slice(0, 5)
  return (
    <>
      <Title
        title="录课堂"
        back="today"
        subtitle="只记录获准的部分。没有录制许可时，也能按时间记疑问。"
      />
      <div className={active ? 'workgrid recording' : 'workgrid'}>
        <section className="sheet stack">
          {state === 'new' && (
            <div className="cv-modes">
              <button className="outline" onClick={() => openVideo('new')}>
                <Video />
                录视频
              </button>
              <button className="outline" onClick={() => requestPhoto(true)}>
                <Camera />
                拍板书
              </button>
              <button className="outline" onClick={startNotes}>
                <Flag />
                只记标记
              </button>
            </div>
          )}
          <Courses course={course} set={subject} />
          {error && <Banner tone="warn">{error}</Banner>}
          {state === 'new' || state === 'asking' ? (
            <>
              <h2>只录音</h2>
              <Banner>
                录音保存在当前浏览器。每个标记可回听前 60 秒、后 30
                秒，受实际录制时长限制。单次最多约 60 分钟或 50 MB。
              </Banner>
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={allowed}
                  onChange={(e) => consent(e.target.checked)}
                />
                我已取得本次录音许可
              </label>
              <div className="row wrap">
                <button
                  className="primary"
                  disabled={!allowed || state === 'asking'}
                  onClick={begin}
                >
                  <Mic />
                  {state === 'asking' ? '等待麦克风授权' : '开始录课'}
                </button>
                <button className="outline" onClick={() => go('capture')}>
                  <Pencil />
                  不录音，只记问题
                </button>
              </div>
              <button disabled={state === 'asking'} className="link" onClick={startNotes}>
                不录音，按时间记课堂
              </button>
              <small>
                {quota ? quota + '。' : ''}
                保存后打开标记，可在本机转写普通话，逐句回听、改字。断网前请在设置里准备离线包。
              </small>
            </>
          ) : (
            <>
              <div className="clockbox">
                <p>
                  {state === 'live'
                    ? silent
                      ? '● 只计时，不录音'
                      : '● 正在录制'
                    : state === 'paused'
                      ? '已暂停'
                      : state === 'finished'
                        ? '已结束 · 等待保存'
                        : '正在处理'}
                </p>
                <strong>{clock(duration)}</strong>
                <p>{marks.length} 处标记</p>
              </div>
              <small>
                {silent ? '不读取麦克风。' : '收到 ' + (bytes / 1048576).toFixed(2) + ' MiB 音频。'}
                当前暂存在此页面，结束后请保存。
              </small>
              {gaps.slice(-3).map((v, i) => (
                <div className="classroom-gap" key={i}>
                  {v.reason}
                  <time>{clock(v.at)}</time>
                </div>
              ))}
              <Input
                label={active ? '用自己的话标记' : '补记一个问题'}
                optional
                value={question}
                set={note}
                placeholder="来不及写，直接点「刚刚没听懂」"
              />
              <div className="classroom-selector" aria-label="标记类型">
                {topics
                  .filter((t) => t !== '板书')
                  .map((t) => (
                    <button key={t} aria-pressed={topic === t} onClick={() => tag(t)}>
                      {t}
                    </button>
                  ))}
              </div>
              {(topic === '手写' ||
                topic === '私人想法' ||
                marks.some((m) => m.topic === '私人想法' || m.topic === '手写' || m.shot)) && (
                <small>
                  手写可在保存后打开推导草稿。板书、手写、私人想法和它们共用的整段录音会标为仅本机。
                </small>
              )}
              {active && (
                <>
                  <button
                    className="outline"
                    disabled={state !== 'live'}
                    onClick={() => {
                      cameraTime.current = { at: elapsed(), part: cuts.current.length }
                      choose.current?.click()
                    }}
                  >
                    <Camera />
                    插入此刻的板书
                  </button>
                  <input
                    type="file"
                    hidden
                    aria-label="板书照片"
                    ref={choose}
                    accept="image/jpeg,image/png,image/webp"
                    onChange={(e) => {
                      pickPhoto(e.target.files?.[0])
                      e.target.value = ''
                    }}
                  />
                  <small>打开系统相机可能暂停网页。切回后请检查录制状态。</small>
                </>
              )}
              {!active && (
                <button
                  className="primary"
                  disabled={state === 'writing' || (!marks.length && !audio && !question.trim())}
                  onClick={save}
                >
                  <Save />
                  保存到资料库
                </button>
              )}
            </>
          )}
        </section>
        <section className="sheet stack">
          <h2>{state === 'new' ? '最近的课堂标记' : '本次标记'}</h2>
          {state === 'new' ? (
            <div>
              <VideoShelf open={openVideo} />
              {recent.map((e) => (
                <Row key={e.id} entry={e} compact />
              ))}
              {!recent.length && <small>录音结束后保存，可回到相应时间点。</small>}
            </div>
          ) : marks.length ? (
            marks.map((x) => (
              <div key={x.id} className="row">
                <span className="pill">{clock(x.at)}</span>
                <div className="grow">
                  <small>
                    {x.topic}
                    {x.shot ? ' · 已选图片' : ''}
                  </small>
                  <p>{x.note}</p>
                </div>
                <button
                  className="icon"
                  aria-label={'撤销 ' + clock(x.at) + ' 的标记'}
                  onClick={() => {
                    update((m) => m.filter((v) => v.id !== x.id))
                    if (!question.trim() && x.note !== clock(x.at) + ' 这里没听懂') note(x.note)
                    last('已撤销这处标记')
                  }}
                >
                  <Trash2 />
                </button>
              </div>
            ))
          ) : (
            <p>有疑问时点一下，记录会出现在这里。</p>
          )}
        </section>
        {active && (
          <section className="recordbar" aria-label="课堂录音控制">
            <small role="status">
              {msg || (silent ? '只计时，不录音' : '标记不会暂停录音。结束后请确认保存。')}
            </small>
            <div className="actions-live">
              <button className="primary" onClick={() => mark()} disabled={state !== 'live'}>
                <Flag />
                {topic === '疑问' ? '刚刚没听懂' : '标记' + topic}
              </button>
              <div className="row wrap">
                <button className="outline" onClick={toggle}>
                  {state === 'paused' ? <Play /> : <Pause />}
                  {state === 'paused' ? (silent ? '继续计时' : '继续录制') : '暂停'}
                </button>
                <button className="outline" onClick={() => check(true)}>
                  <Square />
                  {silent ? '结束课堂笔记' : '结束录课'}
                </button>
              </div>
            </div>
          </section>
        )}
      </div>
      {photoConsent && (
        <Modal title="只拍板书" onClose={() => requestPhoto(false)}>
          <p>请确认课堂允许并已征得相关人员同意，避开旁人和姓名。只有选中照片后才会开始计时。</p>
          <button className="primary" onClick={() => board.current?.click()}>
            已获同意，拍摄或选择板书
          </button>
          <input
            hidden
            type="file"
            accept="image/jpeg,image/png,image/webp"
            capture="environment"
            ref={board}
            aria-label="首次板书"
            onChange={(e) => {
              const file = e.target.files?.[0]
              if (file) {
                requestPhoto(false)
                startNotes()
                pickPhoto(file)
              }
            }}
          />
          <button className="link" onClick={() => requestPhoto(false)}>
            取消
          </button>
        </Modal>
      )}
      {still && (
        <ReviewBoard photo={still} accept={insertPhoto} dismiss={() => review(undefined)} />
      )}
      {confirm && (
        <Modal
          title={silent ? '结束这次课堂笔记？' : '结束这节录音？'}
          onClose={() => check(false)}
        >
          <p>接下来请确认保存到资料库。离开网页前记得保存。</p>
          <div className="row">
            <button className="outline" onClick={() => check(false)}>
              继续
            </button>
            <button className="primary" onClick={end}>
              {silent ? '结束计时' : '结束录音'}
            </button>
          </div>
        </Modal>
      )}
    </>
  )
}
