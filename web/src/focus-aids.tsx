import { useEffect, useRef, useState } from 'react'
import { useComfort } from './comfort.tsx'
import { glossary } from './edition.ts'
import { Input } from './ui.tsx'

/** One local, low-level source. Pausing or leaving always tears it down. */
function WhiteNoise() {
  const active = useRef<AudioContext | null>(null)
  const [playing, show] = useState(false)
  const [error, warn] = useState('')
  function stop() {
    const context = active.current
    active.current = null
    if (context && context.state !== 'closed') void context.close().catch(() => {})
    show(false)
  }
  useEffect(() => {
    const leave = () => {
      if (document.hidden) stop()
    }
    document.addEventListener('visibilitychange', leave)
    window.addEventListener('pagehide', stop)
    return () => {
      document.removeEventListener('visibilitychange', leave)
      window.removeEventListener('pagehide', stop)
      stop()
    }
  }, [])
  async function toggle() {
    if (active.current) return stop()
    warn('')
    try {
      const c = new AudioContext()
      active.current = c
      const data = c.createBuffer(1, c.sampleRate * 3, c.sampleRate)
      const mono = data.getChannelData(0)
      for (let i = 0; i < mono.length; i++) mono[i] = (Math.random() * 2 - 1) * 0.026
      const node = c.createBufferSource()
      node.buffer = data
      node.loop = true
      node.connect(c.destination)
      node.start()
      show(true)
      await c.resume()
    } catch {
      stop()
      warn('当前无法播放白噪音，计时不受影响。')
    }
  }
  return (
    <div>
      <button className="link" aria-pressed={playing} onClick={toggle}>
        {playing ? '关闭白噪音' : '播放轻白噪音'}
      </button>
      <small>{error || '只在当前页面播放，暂停或离开即停。'}</small>
    </div>
  )
}

export function FocusAids({
  running,
  finished,
  remaining,
}: {
  running: boolean
  finished: boolean
  remaining: number
}) {
  const [open, toggle] = useState(false)
  const [word, type] = useState('')
  const prefs = useComfort()
  const query = word.trim().toLowerCase()
  const matches =
    open && query
      ? glossary
          .filter((t) => (t.name + t.en + t.subject).toLowerCase().includes(query))
          .slice(0, 4)
      : []
  const alert = running && prefs.reminder > 0 && remaining <= prefs.reminder * 60000
  return (
    <>
      <div role="status">
        {finished
          ? '已到时间，结束前可以补记实际完成的内容。'
          : alert
            ? '快到时间了，可以记下下一步。'
            : ''}
      </div>
      {running && !finished && <WhiteNoise />}
      <div className="sheet stack">
        <button
          className="link"
          aria-expanded={open}
          onClick={() => {
            type('')
            toggle(!open)
          }}
        >
          {open ? '收起并清除查词' : '临时查词'}
        </button>
        {open && (
          <>
            <small>
              查询本机概念卡。{running ? '计时继续，随时可以手动暂停。' : '保留当前计时状态。'}
              不会保存搜索词或更改学习判断。
            </small>
            <Input
              label="临时查找概念"
              value={word}
              set={type}
              max={80}
              placeholder="中文、英文或学科"
            />
            {query && (
              <small role="status">
                {matches.length ? '最多显示四张本机概念卡' : '没有匹配的本机概念卡。'}
              </small>
            )}
            {matches.map((t) => (
              <article key={t.id}>
                <h3>
                  {t.name} · {t.en}
                </h3>
                <p>{t.explain}</p>
                <small>{t.example}</small>
              </article>
            ))}
          </>
        )}
      </div>
    </>
  )
}
