import { useEffect, useMemo, useState } from 'react'
import { Video } from 'lucide-react'
import { useApp } from './ui.tsx'
import { listClassVideos } from './class-video-store.ts'
import { videoMatches } from './class-video-match.ts'
import { directory } from './syllabus-index.ts'
import { practicePath, shelfPath } from './syllabus-search.ts'
import { needsReview } from './model.ts'

export function VideoOrigin({ entry }: { entry: string }) {
  const { go, lib } = useApp()
  const [source, locate] = useState<string | false>()
  const [open, expand] = useState(false)
  const current = lib.entries.find((e) => e.id === entry)
  const course = current?.course || ''
  const eligible =
    current &&
    !current.archived &&
    !current.draft &&
    !needsReview(current) &&
    current.text === source
  const picks = useMemo(
    () => (eligible && source ? videoMatches(directory, course, source) : []),
    [eligible, course, source],
  )
  useEffect(() => {
    let active = true
    listClassVideos()
      .then((rows) => {
        if (!active) return
        const mark = rows.flatMap((v) => v.marks).find((m) => m.entries.includes(entry))
        locate(mark ? [mark.board.trim(), mark.caption.trim()].filter(Boolean).join('\n') : false)
      })
      .catch(() => {
        if (active) locate(false)
      })
    return () => {
      active = false
    }
  }, [entry])
  if (source === undefined) return null
  if (source === false) return <small>原录像不在本机，仍可使用校对过的内容。</small>
  return (
    <>
      <button className="outline" onClick={() => go('record/' + entry)}>
        <Video />
        回到课堂画面
      </button>
      {!!picks.length && (
        <div className="stack">
          <button className="link" aria-expanded={open} onClick={() => expand(!open)}>
            从「{picks[0].term}」找讲义和练习
          </button>
          {open && (
            <>
              <small>按校对文字在本机找到了这些小节。可看讲义，也可直接做题。</small>
              {picks.map((p) => (
                <div className="stack" key={p.course + '/' + p.lesson}>
                  <b>
                    {p.title} {p.lesson} · {p.topic}
                    {p.elective && '（选学）'}
                  </b>
                  <div className="row wrap">
                    <button className="outline" onClick={() => go(shelfPath(p.course, p.lesson))}>
                      看 {p.lesson} 讲义
                    </button>
                    <button className="soft" onClick={() => go(practicePath(p.course, p.lesson))}>
                      练 {p.lesson}
                    </button>
                  </div>
                </div>
              ))}
              <button className="link" onClick={() => expand(false)}>
                不相关，收起
              </button>
            </>
          )}
        </div>
      )}
    </>
  )
}
