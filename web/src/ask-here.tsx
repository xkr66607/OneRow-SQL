import { useRef, useState, useEffect } from 'react'
import { transcribe } from './local-track.ts'

export function AskHere({
  write,
  purpose,
  onPending,
  remaining = 420,
}: {
  write: (question: string) => void
  purpose?: 'idea' | 'answer'
  onPending?: (pending: boolean) => void
  remaining?: number
}) {
  const [state, set] = useState<'ready' | 'asking' | 'record' | 'read'>('ready')
  const [message, show] = useState('')
  const [text, type] = useState<string | null>(null)
  const control = useRef<AbortController | null>(null)
  const rec = useRef<MediaRecorder | null>(null)
  const timer = useRef<number>(0)
  const answering = purpose === 'answer'
  useEffect(() => {
    onPending?.(state !== 'ready' || text !== null)
  }, [state, text, onPending])
  function finish() {
    clearTimeout(timer.current)
    const r = rec.current
    if (r && r.state !== 'inactive') r.stop()
    r?.stream.getTracks().forEach((t) => t.stop())
  }
  function clear() {
    control.current?.abort()
    finish()
    rec.current = null
  }
  useEffect(() => {
    const cancel = () => {
      if (document.hidden) {
        clear()
        set('ready')
        type(null)
        show('')
      }
    }
    document.addEventListener('visibilitychange', cancel)
    return () => {
      clear()
      document.removeEventListener('visibilitychange', cancel)
    }
  }, [])
  async function listen() {
    if (state !== 'ready') return
    clear()
    const cancel = new AbortController()
    control.current = cancel
    set('asking')
    type(null)
    show('')
    let mic: MediaStream | undefined
    try {
      mic = await navigator.mediaDevices.getUserMedia({ audio: true })
      if (cancel.signal.aborted || document.hidden) {
        mic.getTracks().forEach((t) => t.stop())
        return
      }
      const r = new MediaRecorder(mic)
      rec.current = r
      const chunks: Blob[] = []
      r.ondataavailable = (e) => {
        if (e.data.size && !cancel.signal.aborted) chunks.push(e.data)
      }
      r.onstop = async () => {
        r.stream.getTracks().forEach((t) => t.stop())
        if (cancel.signal.aborted) return
        set('read')
        try {
          const parts = await transcribe(
            new Blob(chunks, { type: r.mimeType }),
            { start: 0, end: 20000 },
            cancel.signal,
            () => {},
          )
          if (cancel.signal.aborted) return
          const value = parts
            .map((x) => x.text)
            .join('')
            .trim()
          if (!value || value.length > 420) throw Error()
          type(value)
        } catch {
          if (!cancel.signal.aborted) show('声音不清或本机转写未就绪，请手动输入。')
        } finally {
          if (!cancel.signal.aborted) set('ready')
        }
      }
      r.onerror = () => {
        if (!cancel.signal.aborted) {
          clear()
          set('ready')
          show('录音已中断，请重试或手动输入。')
        }
      }
      mic.getAudioTracks().forEach((t) => {
        t.onended = finish
      })
      r.start(500)
      set('record')
      timer.current = window.setTimeout(finish, 20000)
    } catch {
      mic?.getTracks().forEach((t) => t.stop())
      if (!cancel.signal.aborted) {
        set('ready')
        show('麦克风未授权或不可用，请手动输入。')
      }
    }
  }
  return (
    <div className="inkpad-stack">
      <button
        className="link"
        disabled={state === 'asking' || state === 'read'}
        onClick={state === 'record' ? finish : listen}
      >
        {state === 'ready'
          ? answering ? '口述作答 · 本机 20 秒' : purpose === 'idea'
            ? '说出想法 · 本机 20 秒'
            : '对着这里说 · 本机 20 秒'
          : state === 'asking'
            ? '等待麦克风授权'
            : state === 'read'
              ? '本机转写中'
              : '停止并识别'}
      </button>
      {state !== 'ready' && (
        <button
          className="link"
          onClick={() => {
            clear()
            set('ready')
          }}
        >
          取消语音
        </button>
      )}
      <small role="status">
        {message ||
          (purpose === 'idea' || answering
            ? '只录本人，切到后台即丢弃未采用的草稿。语音在本机转写，不保存录音。'
            : '语音只用于本机转写。暂停或换行即丢弃未采用的草稿，不保存音频。')}
      </small>
      {text !== null && (
        <>
          <p>语音草稿 · 请先核对</p>
          <textarea
            aria-label={answering ? '校对语音作答' : purpose === 'idea' ? '校对语音想法' : '校对语音提问'}
            maxLength={420}
            value={text}
            onChange={(e) => type(e.target.value)}
          />
          {text.trim().length > remaining && <small role="alert">超出作答长度，请缩短口述或先整理原答。</small>}
          <div className="inkpad-spread">
            <button
              className="link"
              disabled={!text.trim() || text.trim().length > remaining}
              onClick={() => {
                write(text.trim())
                type(null)
              }}
            >
              {answering ? '把校对稿加到作答' : purpose === 'idea' ? '采用这段口述' : '用这句话替换提问'}
            </button>
            <button className="link" onClick={() => type(null)}>
              不用这次语音
            </button>
          </div>
        </>
      )}
    </div>
  )
}
