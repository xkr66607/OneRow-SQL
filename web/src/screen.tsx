import { useEffect, useRef, useState, useMemo } from 'react'
import {
  AArrowDown,
  BookOpen,
  ChevronRight,
  Mic,
  Play,
  Repeat,
  Trash2,
  Pause,
  StepForward,
} from 'lucide-react'
import { Title, Banner, useApp, usePrevent, download, errorText } from './ui.tsx'
import {
  type Film,
  type Span,
  type Cue,
  type Take,
  capAt,
  shifted,
  time,
  spanLabel,
  sumTime,
  putFilm,
  parseCues,
  subText,
  mediaReport,
  overlaps,
  filmId,
} from './film.ts'
import { keepSource, loadSource, transcribe } from './local-track.ts'
import { PickMovie } from './films.tsx'
import { PlanCuts, Notes, SideBySide, TestLine } from './screen-tasks.tsx'

export type Editor = {
  f: Film
  update: (patch: Partial<Film>, files?: Map<string, Blob>) => Promise<boolean>
  seek: (r: Span, play?: boolean, stop?: boolean) => void
  playList: (rows: Span[]) => void
  pause: () => void
  now: () => number
  rows: ReturnType<typeof shifted>
  src: string
}
const sections = ['精听', '章节清单', '标疑与插题', '对照作品'] as const
type Section = (typeof sections)[number]
function useBlob(b: Blob | null) {
  const [src, set] = useState('')
  useEffect(() => {
    if (!b) {
      set('')
      return
    }
    const next = URL.createObjectURL(b)
    set(next)
    return () => URL.revokeObjectURL(next)
  }, [b])
  return src
}
export function Studio({ f: initial }: { f: Film }) {
  const { save, notice, lib } = useApp()
  const repeats = useRef({ start: -1, end: -1, times: 0 })
  const [help, suggest] = useState(false),
    [ignored, dismiss] = useState(false)
  function noteReplay() {
    const { start, end } = latest.current.window
    const old = repeats.current
    const times = old.start === start && old.end === end ? old.times + 1 : 1
    repeats.current = { start, end, times }
    if (times === 3 && lib.term.nag && !ignored) suggest(true)
  }
  const [f, set] = useState(initial),
    latest = useRef(f),
    clock = useRef(f.updated)
  const [status, tell] = useState('已存本机'),
    failed = useRef(false)
  const [blob, attach] = useState<Blob | null>(null),
    src = useBlob(blob)
  const [loading, wait] = useState(true),
    [at, move] = useState(f.pos),
    [playing, active] = useState(false)
  const [tab, switchTo] = useState<Section>('精听')
  const [quiz, ask] = useState<Take | null>(null)
  const [queue, queued] = useState<Span[]>([]),
    remaining = useRef<Span[]>([]),
    [error, fail] = useState('')
  const video = useRef<HTMLVideoElement>(null),
    visited = useRef(new Set<string>()),
    prev = useRef(at)
  const rows = useMemo(() => shifted(f), [f.cues, f.shift, f.duration])
  const row = rows[capAt(rows, at)]
  usePrevent(failed.current ? '本页有修改尚未写入，请先导出笔记。确定退出？' : '')
  useEffect(() => {
    let alive = true
    loadSource(f)
      .then((b) => {
        if (alive) attach(b)
      })
      .catch(() => {
        if (alive) fail('本机副本不可读。重新选择原件仍能继续。')
      })
      .finally(() => {
        if (alive) wait(false)
      })
    return () => {
      alive = false
    }
  }, [])
  async function update(patch: Partial<Film>, files?: Map<string, Blob>) {
    if (failed.current) return false
    const next = {
      ...latest.current,
      ...patch,
      updated: Math.max(latest.current.updated + 1, Date.now()),
    }
    latest.current = next
    set(next)
    tell('保存中…')
    const ok = await save((d) => {
      if (failed.current) throw Error('未写入，请先检查本机空间。')
      const films = putFilm(d.films, next, clock.current)
      clock.current = next.updated
      return { ...d, films }
    }, files)
    if (!ok) {
      failed.current = true
      tell('未保存')
    } else if (next === latest.current) tell('已存本机')
    return ok
  }
  const now = () =>
    Math.min(
      f.duration,
      Math.max(0, Math.round((video.current?.currentTime ?? latest.current.pos / 1000) * 1000)),
    )
  function pause() {
    video.current?.pause()
  }
  function play() {
    if (!video.current) {
      notice('请先重新关联原文件')
      return
    }
    void video.current.play().catch((e) => {
      if (e.name !== 'AbortError') fail('无法播放。请检查媒体格式或重新关联文件。')
    })
  }
  function pos(t: number) {
    prev.current = t
    move(t)
    if (video.current) video.current.currentTime = t / 1000
  }
  function list(rows: Span[]) {
    remaining.current = rows
    queued(rows)
  }
  function seek(r: Span, start = false, stop = true) {
    const span = { start: r.start, end: r.end }
    list([])
    pause()
    pos(r.start)
    void update({ window: span, pos: r.start, pause: stop, loop: false })
    if (start) play()
  }
  function playList(items: Span[]) {
    if (!items.length || !src) return
    seek(items[0], true)
    list(items)
  }
  function resume() {
    if (f.pause || f.loop) {
      if (at >= f.window.end - 35 || at < f.window.start - 50) pos(f.window.start)
    }
    play()
  }
  function sync() {
    const v = video.current
    if (!v) return
    const saved = latest.current,
      t = now()
    move(t)
    if (!v.seeking && !v.paused) {
      const n = saved.notes.find(
        (q) =>
          q.question &&
          !visited.current.has(q.id) &&
          prev.current <= q.end &&
          t >= q.end - 18 &&
          t - prev.current < 1600,
      )
      if (n) {
        visited.current.add(n.id)
        v.pause()
        ask(n)
      } else if ((saved.loop || saved.pause) && t >= saved.window.end - 22) {
        if (saved.loop) {
          noteReplay()
          pos(saved.window.start)
          return
        }
        if (remaining.current.length > 1) {
          playList(remaining.current.slice(1))
          return
        }
        list([])
        v.pause()
        pos(saved.window.end)
        return
      }
    }
    prev.current = t
    if (Math.abs(saved.pos - t) >= 4500) void update({ pos: t })
  }
  const tick = useRef(sync)
  tick.current = sync
  useEffect(() => {
    if (!playing) return
    const timer = window.setInterval(() => tick.current(), 55)
    return () => clearInterval(timer)
  }, [playing])
  useEffect(() => {
    function freeze() {
      if (document.visibilityState === 'hidden' && video.current) {
        pause()
        const t = now()
        if (Math.abs(t - latest.current.pos) > 100) void update({ pos: t })
      }
    }
    document.addEventListener('visibilitychange', freeze)
    return () => document.removeEventListener('visibilitychange', freeze)
  }, [])
  const editor = { f, update, seek, playList, pause, now, rows, src }
  function mark(first: boolean) {
    const x = now()
    const w = first
      ? { start: x, end: f.window.end > x ? f.window.end : Math.min(f.duration, x + 10000) }
      : { start: f.window.start < x ? f.window.start : Math.max(0, x - 10000), end: x }
    if (w.end - w.start < 200) {
      notice('片段至少留 0.2 秒。')
      return
    }
    list([])
    void update({ window: w, pos: x, pause: false, loop: false })
  }
  async function remember() {
    if (!blob) return
    if (f.cached && !confirm('移除浏览器里的媒体副本？保留时间、字幕和练习，下次请重选原片。'))
      return
    keepSource(f.id, blob)
    await update(
      { cached: !f.cached },
      f.cached ? undefined : new Map([[filmId(f.id), blob.slice(0, blob.size, blob.type)]]),
    )
  }
  const initialPos = useRef(f.pos)
  const initialized = useRef(false)
  return (
    <section className="cinema">
      <Title title="网课与作品" subtitle={status} back="films">
        <button
          className="link"
          onClick={() =>
            download(
              new Blob([mediaReport(f)], { type: 'text/plain;charset=utf-8' }),
              '拾问-视频片段笔记.txt',
            )
          }
        >
          导出笔记
        </button>
      </Title>
      <h2 className="cinema-title">{f.title}</h2>
      {failed.current && <Banner tone="bad">修改未存。可先导出，再核对原件与可用空间。</Banner>}
      {error && <Banner tone="warn">{error}</Banner>}
      <div className="theater">
        <div className="screen-main">
          {!src ? (
            loading ? (
              <p>读取本机副本…</p>
            ) : (
              <>
                <Banner>
                  字幕和时间点已保留。原文件未复制或不可用。仍可查看笔记、答题或校对字幕。
                </Banner>
                <PickMovie
                  link={f}
                  done={(b) => {
                    fail('')
                    attach(b)
                  }}
                />
              </>
            )
          ) : (
            <>
              <div className="screen-stage">
                <video
                  playsInline
                  preload="metadata"
                  controls
                  aria-label="当前网课视频"
                  src={src}
                  ref={video}
                  onLoadedMetadata={(e) => {
                    const v = e.currentTarget
                    v.playbackRate = f.speed
                    const target = initialized.current ? latest.current.pos : initialPos.current
                    if (target) pos(target)
                    initialized.current = true
                  }}
                  onPlay={() => active(true)}
                  onError={() => fail('本浏览器无法播放此文件，字幕和笔记仍可使用。')}
                  onPause={() => {
                    active(false)
                    if (!video.current || !initialized.current) return
                    const t = now()
                    if (Math.abs(t - latest.current.pos) > 50) void update({ pos: t })
                  }}
                  onEnded={() => {
                    if (latest.current.loop) {
                      noteReplay()
                      pos(latest.current.window.start)
                      play()
                    } else if (remaining.current.length > 1) playList(remaining.current.slice(1))
                  }}
                  onSeeked={() => {
                    move(now())
                    prev.current = now()
                    if (
                      video.current?.paused &&
                      initialized.current &&
                      Math.abs(now() - latest.current.pos) > 200
                    )
                      void update({ pos: now() })
                  }}
                  onTimeUpdate={sync}
                />
                <div className="screen-title">
                  <b>{time(at)}</b>
                  <span>
                    {row ? row.text : f.cues.length ? '这里没有字幕' : '可以导入字幕或标记当前时段'}
                  </span>
                </div>
              </div>
              <div className="cutbar">
                <button
                  onClick={() => (playing ? pause() : resume())}
                  aria-label={playing ? '暂停原片' : '播放原片'}
                >
                  {playing ? <Pause /> : <Play />}
                </button>
                <button onClick={() => mark(true)}>起点</button>
                <button onClick={() => mark(false)}>终点</button>
                <select
                  aria-label="播放速度"
                  value={f.speed}
                  onChange={(e) => {
                    if (video.current) video.current.playbackRate = Number(e.target.value)
                    void update({ speed: Number(e.target.value) })
                  }}
                >
                  {[0.5, 0.75, 1, 1.25, 1.5, 2].map((x) => (
                    <option value={x} key={x}>
                      {x}×
                    </option>
                  ))}
                </select>
                <button
                  aria-pressed={f.loop}
                  onClick={() => {
                    list([])
                    if (!f.loop) {
                      pos(f.window.start)
                      play()
                    }
                    void update({ loop: !f.loop, pause: false })
                  }}
                >
                  <Repeat />
                  循环
                </button>
              </div>
              <div className="spread">
                <button className="link" onClick={() => seek(f.window, true)}>
                  精听 {spanLabel(f.window)}
                </button>
                <button
                  className="link"
                  onClick={() => {
                    list([])
                    void update({ loop: false, pause: false })
                    play()
                  }}
                >
                  继续原课 <ChevronRight />
                </button>
              </div>
              {help && lib.term.nag && (
                <Banner>
                  这段已循环三次。要标个问题吗？回看不会降低掌握记录。
                  <div className="row wrap">
                    <button
                      className="link"
                      onClick={() => {
                        pause()
                        switchTo('标疑与插题')
                        suggest(false)
                      }}
                    >
                      记下这段
                    </button>
                    <button
                      className="link"
                      onClick={() => {
                        suggest(false)
                        dismiss(true)
                        notice('这次不再提醒，学习判断不变。')
                      }}
                    >
                      我在抄笔记
                    </button>
                    <button
                      className="link"
                      onClick={() => {
                        suggest(false)
                        void save((l) => ({ ...l, term: { ...l.term, nag: false } }))
                      }}
                    >
                      关闭此类提醒
                    </button>
                  </div>
                </Banner>
              )}
              {queue.length > 0 && (
                <Banner>
                  正在按清单播放 · 余 {queue.length} 段 · {time(sumTime(queue))}
                </Banner>
              )}
              <details className="screen-minor">
                <summary>
                  原片与进度 · {f.cached ? '本机副本' : '仅本次打开'} · {time(f.duration)}
                </summary>
                <button className="link" onClick={remember}>
                  {f.cached ? '移除媒体副本' : '在这个浏览器保留媒体副本'}
                </button>
                <small>私人文件只在本机处理。视频副本不在加密备份中，原件请另行保管。</small>
              </details>
            </>
          )}
        </div>
        <div className="film-desk">
          <div className="desk-tabs" role="group" aria-label="学习方式">
            {sections.map((x) => (
              <button key={x} aria-pressed={x === tab} onClick={() => switchTo(x)}>
                {x}
              </button>
            ))}
          </div>
          <div className="film-area">
            {tab === '精听' && (
              <Captions e={editor} blob={blob} here={row?.i} mark={() => switchTo('标疑与插题')} />
            )}
            {tab === '章节清单' && <PlanCuts e={editor} />}
            {tab === '标疑与插题' && <Notes e={editor} test={ask} />}
            {tab === '对照作品' && <SideBySide e={editor} main={video} />}
          </div>
        </div>
      </div>
      {quiz && <TestLine e={editor} n={quiz} close={() => ask(null)} />}
    </section>
  )
}

function Captions({
  e,
  blob,
  here,
  mark,
}: {
  e: Editor
  blob: Blob | null
  here?: number
  mark: () => void
}) {
  const { f, rows, update, seek } = e
  const { notice } = useApp()
  const [q, filter] = useState(''),
    [page, turn] = useState(0)
  const [error, fail] = useState(''),
    [progress, bar] = useState('')
  const [edit, choose] = useState(-1),
    [draft, type] = useState('')
  const input = useRef<HTMLInputElement>(null),
    work = useRef<AbortController | null>(null)
  const [confirm, preview] = useState<{ rows: Cue[]; message: string } | null>(null)
  const matches = useMemo(
    () => rows.filter((r) => r.text.toLowerCase().includes(q.trim().toLowerCase())),
    [q, rows],
  )
  useEffect(() => () => work.current?.abort(), [])
  async function read(file: File) {
    try {
      fail('')
      preview(null)
      if (file.size > 4 * 1024 * 1024) throw Error('字幕文件请控制在 4 MiB 以内。')
      const raw = new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer())
      const { rows, skipped } = parseCues(raw, f.duration)
      preview({
        rows,
        message:
          '可读 ' +
          rows.length +
          ' 句，忽略 ' +
          skipped +
          ' 个不完整或超时段的条目。确认后替换当前字幕，保留片段笔记。',
      })
    } catch (x) {
      fail(x instanceof TypeError ? '请使用 UTF-8 编码的字幕文件。' : errorText(x))
    }
  }
  async function listen(all: boolean) {
    if (!blob || work.current) return
    const ctrl = new AbortController()
    work.current = ctrl
    const cut = all ? { start: 0, end: f.duration } : f.window
    fail('')
    preview(null)
    bar('加载本机普通话识别…')
    e.pause()
    try {
      const next = await transcribe(blob, cut, ctrl.signal, (n) => bar('转写 ' + n + '%'))
      if (ctrl.signal.aborted) return
      const remaining = rows.filter((v) => !overlaps(v, cut))
      preview({
        rows: [...remaining, ...next].sort((a, b) => a.start - b.start),
        message:
          '草稿 ' +
          next.length +
          ' 句 · ' +
          spanLabel(cut) +
          '。将替换该时段内字幕，保留其他有效句。请回听校对。',
      })
    } catch (x) {
      if (!ctrl.signal.aborted) fail(errorText(x))
    } finally {
      bar('')
      work.current = null
    }
  }
  function shift(delta: number) {
    const value = f.shift + delta
    if (Math.abs(value) > 120000) {
      notice('偏移最多 120 秒。')
      return
    }
    void update({ shift: value })
  }
  const first = page * 10
  const cues = matches.slice(first, first + 10)
  return (
    <>
      <div className="spread">
        <input
          type="file"
          ref={input}
          aria-label="选择 SRT 或 VTT"
          hidden
          accept=".srt,.vtt,text/vtt"
          onChange={(e) => {
            const file = e.target.files?.[0]
            e.target.value = ''
            if (file) void read(file)
          }}
        />
        <button className="outline" disabled={!!progress} onClick={() => input.current?.click()}>
          <BookOpen />
          导入字幕
        </button>
        <button
          className="outline"
          disabled={!blob || !!progress}
          onClick={() => listen(f.duration <= 600000)}
        >
          <Mic />
          {f.duration <= 600000 ? '本机转写' : '转写片段'}
        </button>
      </div>
      {!f.cues.length && (
        <small>
          可用 SRT / VTT。普通话每次最多 10 分钟，首次转写需下载约 48 MB。也能不转写直接标疑。
        </small>
      )}
      {f.duration <= 600000 && blob && (
        <button className="link" disabled={!!progress} onClick={() => listen(false)}>
          只转写 {spanLabel(f.window)}
        </button>
      )}
      {progress && (
        <div className="spread">
          <small role="status">{progress}</small>
          <button className="link" onClick={() => work.current?.abort()}>
            取消转写
          </button>
        </div>
      )}
      {error && <Banner tone="warn">{error}</Banner>}
      {confirm && (
        <div className="confirm-track">
          <p>{confirm.message}</p>
          <p>
            {confirm.rows
              .slice(0, 2)
              .map((r) => r.text)
              .join(' / ')}
          </p>
          <div className="spread">
            <button className="link" onClick={() => preview(null)}>
              放弃草稿
            </button>
            <button
              className="primary"
              onClick={async () => {
                if (confirm.rows.length > 4500) {
                  fail('超过 4500 句，请分课处理。')
                  return
                }
                if (await update({ cues: confirm.rows, shift: 0 })) {
                  turn(0)
                  filter('')
                  choose(-1)
                  preview(null)
                  notice('字幕已存，目录已按文字更新。')
                }
              }}
            >
              确认使用字幕
            </button>
          </div>
        </div>
      )}
      {!!f.cues.length && (
        <>
          <div className="spread">
            <strong>精听 · {rows.length} 句</strong>
            <small>
              {rows.some((c) => c.source === 'asr' && !c.corrected)
                ? '含待校对转写'
                : '点时间跳转，句末暂停'}
            </small>
          </div>
          <input
            type="search"
            aria-label="查找字幕"
            placeholder="输入一个词，回到它出现的地方"
            maxLength={90}
            value={q}
            onChange={(e) => {
              turn(0)
              filter(e.target.value)
            }}
          />
          <div className="spread">
            <button className="link" onClick={() => shift(-500)}>
              提前 0.5 秒
            </button>
            <small>偏移 {f.shift / 1000}s</small>
            <button className="link" onClick={() => shift(500)}>
              延后 0.5 秒
            </button>
          </div>
          {here !== undefined && !cues.some((v) => v.i === here) && (
            <button
              className="link"
              onClick={() => {
                filter('')
                turn(Math.floor(rows.findIndex((c) => c.i === here) / 10))
              }}
            >
              跟到当前句
            </button>
          )}
          <div className="cue-list">
            {cues.map((c) => (
              <div key={c.i} aria-current={here === c.i ? 'time' : undefined}>
                <button className="cue-phrase" onClick={() => seek(c, !!blob)}>
                  <b>{time(c.start)}</b>
                  <span>{c.text}</span>
                </button>
                <div className="cue-tool">
                  <button
                    disabled={!blob}
                    onClick={() => {
                      seek(c, true)
                      void update({ loop: true, pause: false })
                    }}
                  >
                    循环这一句
                  </button>
                  <button
                    onClick={() => {
                      choose(c.i)
                      type(c.text)
                    }}
                  >
                    校对
                  </button>
                  <button
                    onClick={() => {
                      seek(c)
                      mark()
                    }}
                  >
                    记在这句
                  </button>
                </div>
                {edit === c.i && (
                  <div className="stack">
                    <textarea
                      aria-label="校对字幕"
                      rows={2}
                      value={draft}
                      maxLength={1200}
                      onChange={(e) => type(e.target.value)}
                    />
                    <div className="spread">
                      <button className="link" onClick={() => choose(-1)}>
                        取消
                      </button>
                      <button
                        className="primary"
                        disabled={!draft.trim()}
                        onClick={async () => {
                          if (
                            await update({
                              cues: f.cues.map((x, i) =>
                                i === c.i ? { ...x, corrected: true, text: draft.trim() } : x,
                              ),
                            })
                          )
                            choose(-1)
                        }}
                      >
                        保存校对
                      </button>
                    </div>
                  </div>
                )}
              </div>
            ))}
          </div>
          {!cues.length && <p>没有匹配的有效字幕。可以调整偏移或清空关键词。</p>}
          {matches.length > 10 && (
            <div className="spread">
              <button className="outline" disabled={page === 0} onClick={() => turn(page - 1)}>
                上一页
              </button>
              {page + 1} / {Math.ceil(matches.length / 10)}
              <button
                className="outline"
                disabled={first + 10 >= matches.length}
                onClick={() => turn(page + 1)}
              >
                下一页
              </button>
            </div>
          )}
          <div className="spread">
            <button
              className="link"
              onClick={() =>
                download(
                  new Blob([subText(f)], { type: 'text/vtt;charset=utf-8' }),
                  '拾问-校订字幕.vtt',
                )
              }
            >
              <AArrowDown />
              导出字幕
            </button>
            <button
              className="link"
              onClick={() => {
                if (window.confirm('清除字幕和校对内容？独立摘录和已保存清单不联动删除。'))
                  void update({ cues: [], shift: 0 })
              }}
            >
              <Trash2 />
              清除字幕
            </button>
          </div>
        </>
      )}
      <button className="link" onClick={mark}>
        <StepForward />
        给当前区间标疑或出题
      </button>
    </>
  )
}
