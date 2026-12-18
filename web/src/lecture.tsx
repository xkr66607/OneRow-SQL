import { useEffect, useState, useRef } from 'react'
import { Mic, Pause, Play, Square, Flag, Pencil, Save, Trash2 } from 'lucide-react'
import { Title, usePrevent, useApp, Banner, Modal, Input, Courses, Row } from './ui.tsx'
import { initial, clock, newId, type Attachment } from './model.ts'
type Mark = { id: string; at: number; note: string }
type State = 'new' | 'asking' | 'live' | 'paused' | 'finished' | 'writing'
export default function Lecture() {
  const { lib, go, add, block, notice } = useApp()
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
      let bytes = 0
      r.ondataavailable = (e) => {
        if (e.data.size) {
          chunks.push(e.data)
          bytes += e.data.size
        }
        if (bytes > 50 * 1024 * 1024 && r.state !== 'inactive') {
          fail('本段已达到保存上限。请先保存，再开始下一段。')
          r.stop()
        }
      }
      r.onerror = () => {
        if (here.current) fail('录音被设备中断，请检查已录片段。标记仍可保存。')
      }
      r.onstop = () => {
        r.stream.getTracks().forEach((t) => t.stop())
        if (!here.current) return
        pauseClock()
        if (bytes > 0) file(new Blob(chunks, { type: mimeType }))
        else fail('没有取得录音。仍可保存文字标记。')
        set('finished')
      }
      r.start(1000)
      start.current = performance.now()
      set('live')
    } catch {
      stream?.getTracks().forEach((t) => t.stop())
      fail('无法使用麦克风。请检查站点权限，也可以不录音只记问题。')
      set('new')
    }
  }
  function mark() {
    const at = elapsed()
    update((old) => [
      ...old,
      { id: newId(), at, note: question.trim() || clock(at) + ' 这里没听懂' },
    ])
    note('')
    last('暂记在 ' + clock(at) + '，结束录课并保存后可回听。')
  }
  function toggle() {
    const r = rec.current
    if (!r || r.state === 'inactive') return
    if (r.state === 'recording') {
      r.pause()
      pauseClock()
      set('paused')
    } else {
      r.resume()
      start.current = performance.now()
      set('live')
    }
  }
  function end() {
    check(false)
    const r = rec.current
    if (!r || r.state === 'inactive') return
    pauseClock()
    r.stop()
    set('writing')
  }
  async function save() {
    set('writing')
    const title = course.trim() || '课堂记录',
      id = newId()
    const rows = question.trim()
      ? [...marks, { id: newId(), at: duration, note: question.trim() }]
      : marks
    if (!rows.length) rows.push({ id: newId(), at: 0, note: title + ' · 完整录音' })
    const ext = audio?.type.startsWith('audio/mp4')
      ? 'mp4'
      : audio?.type.startsWith('audio/ogg')
        ? 'ogg'
        : 'webm'
    const entries = rows
      .slice()
      .reverse()
      .map((x) => {
        const m: Attachment | null = audio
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
            }
          : null
        return initial(x.note, {
          id: x.id,
          course: title,
          kind: audio ? 'audio' : 'note',
          media: m,
        })
      })
    if (await add(entries, audio ? new Map([[id, audio]]) : undefined)) {
      block('')
      go('item/' + entries[0].id)
      notice('已存到资料库 · ' + entries.length + ' 条课堂记录')
    } else set('finished')
  }
  const recent = lib.entries.filter((x) => x.kind === 'audio' && !x.archived).slice(0, 5)
  return (
    <>
      <Title title="录课堂" back="today" subtitle="开始前先取得录音许可。建议保持页面在前台。" />
      <div className={active ? 'workgrid recording' : 'workgrid'}>
        <section className="sheet stack">
          <Courses course={course} set={subject} />
          {error && <Banner tone="warn">{error}</Banner>}
          {state === 'new' || state === 'asking' ? (
            <>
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
              <small>网页端支持录制、暂停、标记和回听。普通话离线转写目前在 Android 版提供。</small>
            </>
          ) : (
            <>
              <div className="clockbox">
                <p>
                  {state === 'live'
                    ? '● 正在录制'
                    : state === 'paused'
                      ? '已暂停'
                      : state === 'finished'
                        ? '已结束 · 等待保存'
                        : '正在处理'}
                </p>
                <strong>{clock(duration)}</strong>
                <p>{marks.length} 处标记</p>
              </div>
              <Input
                label={active ? '用自己的话标记' : '补记一个问题'}
                optional
                value={question}
                set={note}
                placeholder="来不及写，直接点「刚刚没听懂」"
              />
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
              {recent.map((e) => (
                <Row key={e.id} entry={e} compact />
              ))}
              {!recent.length && <small>录音结束后保存，可回到相应时间点。</small>}
            </div>
          ) : marks.length ? (
            marks.map((x) => (
              <div key={x.id} className="row">
                <span className="pill">{clock(x.at)}</span>
                <p className="grow">{x.note}</p>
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
            <small role="status">{msg || '标记不会暂停录音。结束后请确认保存。'}</small>
            <div className="actions-live">
              <button className="primary" onClick={mark} disabled={state !== 'live'}>
                <Flag />
                刚刚没听懂
              </button>
              <div className="row wrap">
                <button className="outline" onClick={toggle}>
                  {state === 'paused' ? <Play /> : <Pause />}
                  {state === 'paused' ? '继续录制' : '暂停'}
                </button>
                <button className="outline" onClick={() => check(true)}>
                  <Square />
                  结束录课
                </button>
              </div>
            </div>
          </section>
        )}
      </div>
      {confirm && (
        <Modal title="结束这节录音？" onClose={() => check(false)}>
          <p>接下来请确认保存到资料库。离开网页前记得保存。</p>
          <div className="row">
            <button className="outline" onClick={() => check(false)}>
              继续
            </button>
            <button className="primary" onClick={end}>
              结束录音
            </button>
          </div>
        </Modal>
      )}
    </>
  )
}
