import { useEffect, useRef, useState } from 'react'
import { Mic, Play } from 'lucide-react'
import { PracticeRecord } from './practice-record-view.tsx'
import { captionBody, shifted, outdated, spanLabel, putFilm } from './film.ts'
import { useApp, Banner, Modal } from './ui.tsx'
import { clock, initial, type Entry, type Attachment } from './model.ts'
import { anchor, lookup, type Project, type Rehearsal, type Round } from './studio.ts'
import { media, type Uploads } from './storage.ts'
import {
  pauseEstimate,
  rehearsalFor,
  rehearsalStep,
  flagNoise,
  hasNoise,
  type NoiseBand,
} from './rehearsal.ts'

type Pad = {
  p: Project
  put: (patch: Partial<Project>, added?: Entry[], files?: Uploads) => Promise<boolean>
}
function VoiceOrigin({ p }: { p: Project }) {
  const { lib, save, go } = useApp()
  if (p.topic !== '精听跟读') return null
  const films = lib.films.list.filter((f) => f.cues.some((c) => c.shadow?.project === p.id))
  if (films.length !== 1) return <small>原片或字幕关联不可用，仍可回听自己的录音。</small>
  const f = films[0]
  const c = shifted(f).find((c) => c.shadow?.project === p.id)
  async function open() {
    const before = window.location.hash
    const ok = await save((d) => {
      const v = d.films.list.find((m) => m.id === f.id)
      if (!v || v.updated !== f.updated) throw Error('原片已改动，请重新打开。')
      if (!c) return d
      const edited = {
        ...v,
        pos: c.start,
        window: { start: c.start, end: c.end },
        pause: true,
        loop: false,
        updated: Math.max(Date.now(), v.updated + 1),
      }
      return { ...d, films: putFilm(d.films, edited, v.updated) }
    })
    if (ok && before === window.location.hash) go('film/' + f.id)
  }
  return (
    <section className="rehearsal">
      <strong>精听跟读</strong>
      {!c || outdated(c) ? (
        <p>原句或时间待更新，请返回原片核对。</p>
      ) : (
        <>
          <small>{spanLabel(c)}</small>
          <p style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{captionBody(c)}</p>
        </>
      )}
      <small>原片和字幕只在本机引用，不随个人作品分享。</small>
      <button className="link" onClick={open}>
        回到原声
      </button>
    </section>
  )
}
export function TakeRecorder({ p, put }: Pad) {
  const [open, show] = useState(false)
  return open ? (
    <Recorder p={p} put={put} close={() => show(false)} />
  ) : (
    <>
      <VoiceOrigin p={p} />
      <button className="soft" onClick={() => show(true)} disabled={!!p.draft.ref}>
        <Mic />
        {p.rehearsal?.stage === 'repeat'
          ? '重录这一段'
          : p.rehearsal?.stage === 'whole'
            ? '脱稿录整段'
            : '录下这次尝试'}
      </button>
    </>
  )
}
function Recorder({ p, put, close }: Pad & { close: () => void }) {
  const [state, set] = useState<'ready' | 'asking' | 'recording' | 'review'>('ready')
  const [data, keep] = useState<Blob>()
  const [url, listen] = useState('')
  const [error, warn] = useState('')
  const [ticks, time] = useState(0)
  const [busy, save] = useState(false)
  const recorder = useRef<MediaRecorder | null>(null)
  const visible = useRef(true)
  const started = useRef(0)
  const limit = (p.rehearsal?.stage === 'repeat' ? p.rehearsal.duration : 120) * 1000
  function stop() {
    const r = recorder.current
    if (r && r.state !== 'inactive') {
      time(Math.min(limit, Math.max(1, Math.round(performance.now() - started.current))))
      r.stop()
      r.stream.getTracks().forEach((t) => t.stop())
    }
  }
  useEffect(() => {
    visible.current = true
    const exit = () => {
      if (document.hidden) stop()
    }
    document.addEventListener('visibilitychange', exit)
    return () => {
      visible.current = false
      document.removeEventListener('visibilitychange', exit)
      stop()
    }
  }, [])
  useEffect(() => {
    if (!data) return
    const link = URL.createObjectURL(data)
    listen(link)
    return () => URL.revokeObjectURL(link)
  }, [data])
  useEffect(() => {
    if (state !== 'recording') return
    const id = setInterval(() => {
      const ms = Math.round(performance.now() - started.current)
      time(ms)
      if (ms >= limit) stop()
    }, 100)
    return () => clearInterval(id)
  }, [state, limit])
  async function start() {
    set('asking')
    warn('')
    let stream: MediaStream | undefined
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true })
      if (!visible.current || document.hidden) {
        stream.getTracks().forEach((t) => t.stop())
        if (visible.current) set('ready')
        return
      }
      const mimeType = [
        'audio/webm;codecs=opus',
        'audio/mp4',
        'audio/ogg;codecs=opus',
        'audio/webm',
      ].find((m) => MediaRecorder.isTypeSupported(m))
      if (!mimeType) throw Error()
      const r = new MediaRecorder(stream, { mimeType, audioBitsPerSecond: 64000 })
      recorder.current = r
      const parts: Blob[] = []
      r.ondataavailable = (ev) => {
        if (ev.data.size) parts.push(ev.data)
      }
      r.onerror = () => {
        warn('录音被打断，请确认收到的片段。')
        stop()
      }
      r.onstop = () => {
        r.stream.getTracks().forEach((t) => t.stop())
        if (!visible.current) return
        if (!parts.length) {
          warn('没有录到声音，可以只写自评。')
          set('ready')
          return
        }
        keep(new Blob(parts, { type: mimeType }))
        set('review')
      }
      stream.getAudioTracks().forEach((t) => {
        t.onended = stop
        t.onmute = stop
      })
      r.start(500)
      started.current = performance.now()
      set('recording')
    } catch {
      stream?.getTracks().forEach((t) => t.stop())
      set('ready')
      warn('麦克风不可用。仍能关联已有资料或手动写观察。')
    }
  }
  async function attach() {
    if (!data || ticks <= 0 || busy) return
    save(true)
    const id = crypto.randomUUID()
    const ext = data.type.includes('mp4') ? 'm4a' : data.type.includes('ogg') ? 'ogg' : 'webm'
    const title = '练习 · 第 ' + (p.rounds.length + 1) + ' 次 · ' + clock(ticks)
    const e = initial(title, {
      course: '实践训练',
      kind: 'audio',
      sourceName: title,
      media: {
        kind: 'audio',
        id,
        name: '练习-' + id.slice(0, 8) + '.' + ext,
        page: 1,
        pages: 1,
        angle: 0,
        rects: [],
        at: 0,
        end: ticks,
      },
    })
    if (await put({ draft: { ...p.draft, ref: anchor(e) } }, [e], new Map([[id, data]]))) close()
    else warn('未能写入，请保留页面，检查存储空间。')
    save(false)
  }
  function cancel() {
    if (busy) return
    if ((state === 'recording' || data) && !confirm('放弃本次未保留的录音？')) return
    close()
  }
  return (
    <Modal title="录下这次尝试" onClose={cancel}>
      <p>只录获准使用的内容。保留后存入本机资料库，删除项目不会删除录音。可取消并改用文字。</p>
      <b>
        {clock(ticks)} / {clock(limit)}　{p.rehearsal?.target}
      </b>
      {state === 'ready' && (
        <button className="primary" onClick={start}>
          我已获准，开始录音
        </button>
      )}
      {state === 'asking' && <p>等待麦克风许可…</p>}
      {state === 'recording' && (
        <button className="primary" onClick={stop}>
          结束录音
        </button>
      )}
      {data && state === 'review' && (
        <>
          <audio src={url} controls style={{ width: '100%' }} />
          <button className="primary" onClick={attach} disabled={busy || !ticks}>
            保留这条录音
          </button>
        </>
      )}
      {error && <Banner tone="warn">{error}</Banner>}
      <button className="link" onClick={cancel}>
        取消，改用文字
      </button>
    </Modal>
  )
}
function ClipPlayer({
  m,
  start,
  length,
  tag,
  target,
  slow,
  round,
  tagBand,
  seek,
}: {
  m: Attachment
  start: number
  length: number
  tag: string
  target: string
  slow: boolean
  round: Round
  tagBand: (c: NoiseBand, remove: boolean) => void
  seek: (n: number) => void
}) {
  const [label, set] = useState('')
  const [playing, play] = useState(false)
  const audio = useRef<AudioContext | null>(null)
  const token = useRef(0)
  const at = Math.max(0, Math.min(start, m.end - length))
  const span = { start: at, end: at + length }
  const noisy = hasNoise(round, span)
  function stop() {
    token.current++
    if (audio.current) void audio.current.close().catch(() => undefined)
    audio.current = null
    play(false)
  }
  useEffect(() => {
    set('')
    return stop
  }, [m.id, at, length, target, slow, noisy])
  async function hear() {
    if (playing) {
      stop()
      return
    }
    const ticket = ++token.current
    play(true)
    try {
      const ctx = new AudioContext()
      audio.current = ctx
      await ctx.resume()
      const blob = await media(m.id)
      if (ticket !== token.current) return
      if (blob.size > 6 * 1024 * 1024 || m.end > 300000) throw Error()
      const pcm = await ctx.decodeAudioData(await blob.arrayBuffer())
      if (ticket !== token.current) return
      const seconds = Math.min(length / 1000, pcm.duration - at / 1000)
      if (seconds <= 0) throw Error()
      const startIndex = Math.floor((pcm.sampleRate * at) / 1000)
      const amount = Math.floor(seconds * pcm.sampleRate)
      const pauses =
        target === '停顿' && !noisy && !slow
          ? pauseEstimate(
              pcm.getChannelData(0).subarray(startIndex, startIndex + amount),
              pcm.sampleRate,
            )
          : null
      set(
        '实播 ' +
          seconds.toFixed(1) +
          ' 秒' +
          (noisy
            ? ' · 噪声段不可评'
            : slow
              ? ' · 慢练不计原速结果'
              : target === '停顿'
                ? pauses === null
                  ? ' · 声音太短或太弱，无法估计'
                  : ' · 低音量间隔约 ' + pauses + ' 次'
                : ''),
      )
      const source = ctx.createBufferSource()
      source.buffer = pcm
      source.playbackRate.value = slow ? 0.75 : 1
      source.connect(ctx.destination)
      source.onended = () => {
        if (ticket === token.current) stop()
      }
      source.start(0, at / 1000, seconds)
    } catch {
      if (ticket === token.current) {
        stop()
        set('本地解码失败或超出短录音范围，请用原件回放。')
      }
    }
  }
  return (
    <div className="segment">
      <strong>
        {tag}　{clock(at)} – {clock(at + length)}
      </strong>
      <input
        aria-label={tag + '起点'}
        type="range"
        min="0"
        max={m.end - length}
        step={100}
        value={at}
        onChange={(e) => seek(+e.target.value)}
      />
      <button className="soft" disabled={length <= 0} onClick={hear}>
        <Play />
        {playing ? '停止' : '回放'}
        {tag}
      </button>
      <small role="status">{label}</small>
      {noisy && (
        <strong>
          {round.uncertain ? '本版已注明有噪声或缺失，不可评。' : '当前片段含噪声标记，不可评。'}
        </strong>
      )}
      {!noisy && (
        <button
          className="link"
          disabled={length <= 0 || (round.noise?.length ?? 0) >= 12}
          onClick={() => tagBand(span, false)}
        >
          标记{tag}这段有噪声
        </button>
      )}
      {round.noise?.map((b) => (
        <button className="link" key={b.start + '-' + b.end} onClick={() => tagBand(b, true)}>
          撤销噪声标记 · {clock(b.start)} – {clock(b.end)}
        </button>
      ))}
    </div>
  )
}
export function RehearsalPanel({ a, b, p, put }: Pad & { a: Round; b: Round }) {
  const { lib } = useApp()
  const left = lookup(lib.entries, a.ref)?.media
  const right = lookup(lib.entries, b.ref)?.media
  if (left?.kind !== 'audio' || right?.kind !== 'audio' || !left.end || !right.end) return null
  const r = rehearsalFor(p, a, b, left.at, right.at)
  const length = Math.min(r.duration * 1000, left.end, right.end)
  const write = (values: Partial<Rehearsal>) => put({ rehearsal: { ...r, ...values } })
  const mark = (round: Round, clip: NoiseBand, remove: boolean) =>
    put({
      rounds: p.rounds.map((x) => (x.id === round.id ? flagNoise(x, clip, remove) : x)),
      rehearsal: r,
    })
  const blocked = !!(p.draft.ref || p.draft.body.trim() || p.draft.review.trim())
  return (
    <section className="rehearsal">
      <h3>刻意练习 · 只改一处</h3>
      <small>分别对到同一句，再轮流回放。录音短时按两段都有的时长截取。</small>
      <div className="cue-terms">
        {(['停顿', '语速', '节奏'] as const).map((target) => (
          <button key={target} aria-pressed={r.target === target} onClick={() => write({ target })}>
            {target}
          </button>
        ))}
      </div>
      <label>
        片段长度　{r.duration} 秒
        <input
          aria-label="片段长度"
          type="range"
          min="1"
          max="30"
          value={r.duration}
          onChange={(ev) => write({ duration: +ev.target.value })}
        />
      </label>
      <div className="cue-terms">
        <button aria-pressed={!r.slow} onClick={() => write({ slow: false })}>
          原速 1×
        </button>
        <button aria-pressed={!!r.slow} onClick={() => write({ slow: true })}>
          慢练 0.75×
        </button>
      </div>
      {r.slow && <small>慢放会改变音高。只用于听清局部，不能据此判断音准或原速表现。</small>}
      <div className="comparison-lines">
        <ClipPlayer
          tag="较早录音"
          m={left}
          slow={!!r.slow}
          round={a}
          tagBand={(x, remove) => mark(a, x, remove)}
          start={r.fromA}
          length={length}
          target={r.target}
          seek={(fromA) => write({ fromA })}
        />
        <ClipPlayer
          tag="较晚录音"
          m={right}
          slow={!!r.slow}
          round={b}
          tagBand={(x, remove) => mark(b, x, remove)}
          start={r.fromB}
          length={length}
          target={r.target}
          seek={(fromB) => write({ fromB })}
        />
      </div>
      <small>
        {r.target === '停顿'
          ? '本机估算两个发声区间之间至少 0.3 秒的低音量间隔。噪声会干扰，不能据此判定进步。'
          : '只测实际片长。语速和节奏由本人回听自评。'}
      </small>
      {length < r.duration * 1000 && (
        <small>
          共同回放不足 {r.duration} 秒。重录最长 {r.duration} 秒。
        </small>
      )}
      {blocked && <small>请先保存上方还没完成的尝试。</small>}
      <small>回到整段会恢复原速和初次录制条件，实际速度由本人核实。重录保留先前两版。</small>
      <div className="row wrap">
        {[false, true].map((whole) => (
          <button
            key={String(whole)}
            className={whole ? 'link' : 'primary'}
            disabled={blocked}
            onClick={async () => {
              if (await put(rehearsalStep(p, r, whole)))
                document.querySelector('.record-entry')?.scrollIntoView({ block: 'start' })
            }}
          >
            {whole ? '回整段脱稿完成' : '只练这 ' + r.duration + ' 秒'}
          </button>
        ))}
      </div>
      <PracticeRecord project={p} view={r} blocked={blocked} retain={() => write({ stage: 'align' })} />
    </section>
  )
}
