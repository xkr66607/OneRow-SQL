import { useEffect, useRef, useState } from 'react'
import { ArrowLeft, Pause, Play, ScanLine, Square, Video } from 'lucide-react'
import { Banner, Courses, Input, Title, usePrevent } from './ui.tsx'
import { clock, stamp } from './model.ts'
import { listClassVideos } from './class-video-store.ts'
import {
  ClassRecorder,
  freeSpace,
  initialRecord,
  recordMime,
  type RecordState,
} from './class-video-recorder.ts'
import { timeLeft, videoDuration, type ClassVideo } from './class-video-core.ts'
import { VideoReview, DeleteVideos, Thumbnail, Picture } from './class-video-review.tsx'
import './class-video.css'

export function VideoShelf({ open }: { open: (v: ClassVideo) => void }) {
  const [rows, set] = useState<ClassVideo[]>([])
  const [error, warn] = useState(false)
  const [clear, ask] = useState(false)
  useEffect(() => {
    listClassVideos()
      .then(set)
      .catch(() => warn(true))
  }, [])
  if (error) return <Banner tone="warn">录像库暂不可用，请检查此站点的存储权限。</Banner>
  if (!rows.length) return null
  return (
    <section className="cv-shelf">
      <div className="row">
        <h3 className="grow">本机录像 · {rows.length}</h3>
        <button className="link danger" onClick={() => ask(true)}>
          清空录像
        </button>
      </div>
      {rows.map((v) => (
        <button className="cv-card" key={v.id} onClick={() => open(v)}>
          <Thumbnail video={v.id} point={v.marks[0]?.id} />
          <span>
            <strong>{v.title}</strong>
            <small>
              {stamp(v.created)} · {clock(videoDuration(v))}
            </small>
            <small>
              {v.done ? '' : '未完成 · '}
              {v.marks.length} 处标记 · {v.parts.length} 段
            </small>
          </span>
        </button>
      ))}
      {clear && (
        <DeleteVideos
          rows={rows}
          all
          close={() => ask(false)}
          done={() => {
            ask(false)
            set([])
          }}
        />
      )}
    </section>
  )
}
export function ClassVideos({
  initial,
  course,
  back,
}: {
  initial: ClassVideo | 'new'
  course: string
  back: () => void
}) {
  const [review, show] = useState(initial === 'new' ? undefined : initial)
  const [resume, continueVideo] = useState<ClassVideo>()
  if (review)
    return (
      <VideoReview
        initial={review}
        back={back}
        resume={(v) => {
          continueVideo(v)
          show(undefined)
        }}
      />
    )
  return <Recorder course={resume?.title || course} resume={resume} back={back} finish={show} />
}
function Recorder({
  course,
  resume,
  back,
  finish,
}: {
  course: string
  resume?: ClassVideo
  back: () => void
  finish: (v: ClassVideo) => void
}) {
  const [state, set] = useState<RecordState>({
    ...initialRecord,
    course: resume,
    elapsed: resume ? videoDuration(resume) : 0,
  })
  const [camera] = useState(() => new ClassRecorder(set, resume))
  const [title, subject] = useState(course)
  const [allowed, consent] = useState(false)
  const [audio, sound] = useState(false)
  const [note, write] = useState('')
  const [page, setPage] = useState(resume?.marks.at(-1)?.page ?? 0)
  const [space, quota] = useState<number>()
  const [ready, startable] = useState(false)
  const player = useRef<HTMLVideoElement>(null)
  const { stage, stream, status, error, elapsed, free, last } = state
  const open = stage === 'new' || stage === 'paused'
  const live = stage === 'recording'
  const preview = stage === 'preview'
  const busy = stage === 'asking' || stage === 'closing'
  const supported = !!recordMime(audio)
  const available = free ?? space
  const left = timeLeft(available, elapsed, audio)
  const row = state.course
  camera.page = page
  usePrevent(!open && stage !== 'finished' ? '离开将停止录像。已写入的片段可回到录课堂查看。' : '')
  useEffect(() => {
    void freeSpace().then(quota)
    const hidden = () => {
      if (document.hidden) camera.interrupt('已切到后台，录制中止')
    }
    const leave = () => camera.interrupt('已离开课堂')
    document.addEventListener('visibilitychange', hidden)
    window.addEventListener('pagehide', leave)
    return () => {
      document.removeEventListener('visibilitychange', hidden)
      window.removeEventListener('pagehide', leave)
      leave()
    }
  }, [camera])
  useEffect(() => {
    const v = player.current
    startable(false)
    if (v && stream) {
      camera.video = v
      v.srcObject = stream
      void v.play().catch(() => {})
      return () => {
        v.srcObject = null
        camera.video = undefined
      }
    }
  }, [stream, camera, stage === 'asking'])
  useEffect(() => {
    if (stage === 'finished' && row) finish(row)
  }, [stage, row, finish])
  return (
    <>
      {open && (
        <div className="cv-title">
          <button className="icon" onClick={back} aria-label="返回课堂">
            <ArrowLeft />
          </button>
          <Title
            title={row ? '接着录这节课' : '录课堂视频'}
            subtitle="点一次就记下。回看默认从前一分钟到后半分钟，遇到暂停自动截断。"
          />
        </div>
      )}
      <div className="workgrid cv-studio">
        <section className="sheet stack">
          {open && (
            <>
              {row ? (
                <h2>
                  {row.title} · {clock(elapsed)}
                </h2>
              ) : (
                <Courses course={title} set={subject} />
              )}
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={audio}
                  onChange={(e) => {
                    sound(e.target.checked)
                    consent(false)
                  }}
                />
                同时录音
              </label>
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={allowed}
                  onChange={(e) => consent(e.target.checked)}
                />
                我已确认课堂允许，且相关人员同意本次{audio ? '录像和录音' : '无声录像'}
              </label>
              {!supported && (
                <Banner tone="warn">
                  此浏览器或页面不支持直录。请使用支持摄像头的 HTTPS
                  浏览器，或返回拍板书、只记文字。
                </Banner>
              )}
              <button
                className="primary"
                disabled={!supported || !allowed}
                onClick={() => camera.preview(audio)}
              >
                <ScanLine />
                {row ? '重新预览，准备继续' : '预览取景'}
              </button>
              {row && (
                <button className="outline" onClick={() => camera.stop(true)}>
                  结束并回看
                </button>
              )}
              <button className="link" onClick={back}>
                返回录音、拍板书或只记文字
              </button>
            </>
          )}
          {stream && (preview || live) && (
            <div className="cv-finder">
              <video
                ref={player}
                muted
                autoPlay
                playsInline
                onPlaying={() => startable(true)}
                aria-label="取景画面"
              />
              <div className="cv-overlay">
                <strong className={live ? 'cv-live' : ''}>
                  {live ? '正在录像' : '仅预览'} · {clock(elapsed)}
                </strong>
                <span>
                  {audio ? '含声音' : '无声'} · {row?.marks.length ?? 0} 处
                </span>
              </div>
            </div>
          )}
          {busy && (
            <p role="status">{stage === 'asking' ? '等待设备权限…' : '正在保存已录片段…'}</p>
          )}
          {stage === 'asking' && (
            <button className="outline" onClick={() => camera.interrupt('已取消预览')}>
              取消预览
            </button>
          )}
          {error && <Banner tone="warn">{error}</Banner>}
          {status && !busy && <small role="status">{status}</small>}
          <small>
            {available === undefined
              ? '浏览器未提供空间估算，剩余时长上限'
              : Math.floor(available / 1048576) + ' MiB 可用，预计还能录'}{' '}
            {clock(left)}。实际时长随画面变化。
          </small>
          {preview && (
            <>
              <p>取景只框板书或讲台，避开姓名与同学。开始后请保持当前握持方向。</p>
              <button className="primary" disabled={!ready} onClick={() => camera.start(title)}>
                <Video />
                {row ? '继续录像' : '开始录像'}
              </button>
              <button className="link" onClick={() => camera.interrupt('已关闭相机')}>
                关闭取景
              </button>
            </>
          )}
          {live && (
            <div className="cv-controls">
              <div className="cv-pair cv-markers">
                <button
                  className="primary"
                  onClick={() => {
                    if (camera.mark('疑问', note)) write('')
                  }}
                >
                  这里没听懂
                </button>
                <button
                  className="outline"
                  onClick={() => {
                    if (camera.mark('重点', note)) write('')
                  }}
                >
                  重点
                </button>
                <button
                  className="outline"
                  onClick={() => {
                    if (camera.mark('作业', note)) write('')
                  }}
                >
                  作业
                </button>
              </div>
              <div className="cv-pair">
                <button className="outline" onClick={() => camera.stop(false)}>
                  <Pause />
                  暂停录像
                </button>
                <button className="outline" onClick={() => camera.stop(true)}>
                  <Square />
                  结束录像
                </button>
              </div>
            </div>
          )}
          {(live || preview) && (
            <>
              <div className="row wrap cv-pages">
                <button className="outline" disabled={!page} onClick={() => setPage(page - 1)}>
                  上一页
                </button>
                <label>
                  课件页{' '}
                  <input
                    type="number"
                    min="0"
                    max="9999"
                    aria-label="课件页"
                    placeholder="未设"
                    value={page || ''}
                    onChange={(e) =>
                      setPage(Math.max(0, Math.min(9999, Math.trunc(Number(e.target.value)) || 0)))
                    }
                  />
                </label>
                <button
                  className="outline"
                  disabled={page === 9999}
                  onClick={() => setPage(page + 1)}
                >
                  下一页
                </button>
              </div>
              <Input
                label="随手记"
                value={note}
                set={write}
                optional
                placeholder="随下一次疑问、重点或作业一起保存"
                max={600}
              />
            </>
          )}
        </section>
        <section className="sheet stack">
          <h2>{row?.title || title || '课前准备'}</h2>
          {last && <Picture blob={last} />}
          {row?.marks
            .slice(-5)
            .reverse()
            .map((p) => (
              <div key={p.id} className="cv-notice">
                <time>{clock((row.parts.find((v) => v.id === p.part)?.offset ?? 0) + p.at)}</time>
                <span>
                  {p.topic}
                  {p.page ? ' · 第 ' + p.page + ' 页' : ''} {p.note}
                </span>
              </div>
            ))}
          {!row?.marks.length && (
            <>
              <p>默认只录像。切到后台、设备中断或空间不足时，停止采集，保留已写入的片段。</p>
              <small>
                每次最多 120
                分钟。网页无法可靠监测设备温度，发热时请暂停。暂停后会关闭设备，继续时需重新取景。
              </small>
            </>
          )}
          <small>
            仅保存在本浏览器，清理站点数据后无法恢复。画面变化是自动候选，可能包含镜头晃动。
          </small>
          {row && open && (
            <button className="outline" onClick={() => finish(row)}>
              <Play />
              回看已录部分
            </button>
          )}
        </section>
      </div>
    </>
  )
}

export function LinkedVideo({ entry, back }: { entry: string; back: () => void }) {
  const [located, set] = useState<ClassVideo | null>()
  const [continuing, record] = useState<ClassVideo>()
  useEffect(() => {
    let active = true
    listClassVideos()
      .then((rows) => {
        if (active) {
          const matched = rows.find((v) =>
            v.marks.some((m) => entry === 'mark-' + m.id || m.entries.includes(entry)),
          )
          set(matched ?? null)
        }
      })
      .catch(() => {
        if (active) set(null)
      })
    return () => {
      active = false
    }
  }, [entry])
  if (located === undefined) return <p role="status">正在找回课堂画面…</p>
  if (!located)
    return (
      <section className="sheet stack">
        <p>本机已找不到这节录像，资料仍在。</p>
        <button className="outline" onClick={back}>
          返回课堂
        </button>
      </section>
    )
  if (continuing)
    return (
      <Recorder
        course={continuing.title}
        resume={continuing}
        back={back}
        finish={(v) => {
          record(undefined)
          set(v)
        }}
      />
    )
  return <VideoReview initial={located} entry={entry} back={back} resume={record} />
}
