import { useState } from 'react'
import { ChevronRight, BookOpen, Mic, Camera, Clock } from 'lucide-react'
import { type Entry, clock } from './model.ts'
import { type Topic, topics, lastMinutes } from './classroom.ts'
import { useApp, Input, Banner } from './ui.tsx'
import './classroom.css'

export function Timeline({ e }: { e: Entry }) {
  const { lib, edit, notice, go } = useApp()
  const l = e.lecture!
  const [role, set] = useState(l.speaker)
  const [section, name] = useState(l.chapter ?? '')
  const [topic, change] = useState<Topic>(l.topic)
  const [recent, five] = useState(false)
  const [filter, by] = useState('')
  const [ready, wait] = useState(false)
  const entries = lib.entries
    .filter(
      (v) =>
        v.lecture?.session === l.session &&
        !v.archived &&
        !v.verify &&
        !v.attempts.at(-1)?.dispute &&
        (v.id === e.id ||
          !v.local ||
          (e.local && v.media?.kind === 'audio' && v.media.id === e.media?.id) ||
          (e.local && l.peer === v.id && v.lecture?.peer === e.id)),
    )
    .sort((x, y) => x.lecture!.at - y.lecture!.at)
  const peer = entries.find(
    (v) => v.id === l.peer && v.lecture?.peer === e.id && v.lecture.at === l.at,
  )
  const list = (recent ? lastMinutes(entries, l.at) : entries).filter(
    (v) => !filter || v.lecture?.chapter === filter,
  )
  const groups = Array.from(
    new Set(entries.map((v) => v.lecture?.chapter).filter((v): v is string => !!v)),
  )
  async function store() {
    wait(true)
    try {
      if (
        await edit(e, (v) => ({
          ...v,
          lecture: { ...v.lecture!, topic, speaker: role.trim(), chapter: section.trim() },
        }))
      )
        notice('已保存标记分类和章节')
    } finally {
      wait(false)
    }
  }
  return (
    <div className="classmap">
      <div className="classpoint">
        <span>{clock(l.at)}</span>
        <strong>{l.topic}</strong>
        {l.speaker && <span>{l.speaker}</span>}
        {l.chapter && <span>{l.chapter}</span>}
      </div>
      {peer ? (
        <button className="outline" onClick={() => go('item/' + peer.id)}>
          {l.side ? (
            <>
              <Mic />
              回到对应录音
            </>
          ) : (
            <>
              <Camera />
              在这一秒看板书
            </>
          )}
        </button>
      ) : l.peer ? (
        <small>同一时刻的另一条记录已不可用或访问受限。</small>
      ) : null}
      {e.media?.kind !== 'audio' && !peer && !l.side && (
        <small>此标记只有文字、手写或图片，没有保存音频。</small>
      )}
      <details>
        <summary>改说话人、标记和章节</summary>
        <div className="stack">
          <Input label="说话人" value={role} set={set} max={48} placeholder="例如 授课老师" />
          <Input
            label="所属章节"
            value={section}
            set={name}
            max={64}
            placeholder="例如 第三讲 · 边际效应"
          />
          {l.topic !== '私人想法' && !l.side && (
            <label>
              标记分类{' '}
              <select value={topic} onChange={(e) => change(e.target.value as Topic)}>
                {topics
                  .filter((t) => t !== '私人想法')
                  .map((t) => (
                    <option key={t}>{t}</option>
                  ))}
              </select>
            </label>
          )}
          <button className="soft" disabled={ready} onClick={store}>
            保存标记信息
          </button>
        </div>
      </details>
      <details>
        <summary>同一堂课 · {entries.length} 条可查看</summary>
        <div className="stack">
          <div className="row wrap">
            <button onClick={() => five(!recent)} className="soft" aria-pressed={recent}>
              <Clock />
              {recent ? '整堂标记' : '回顾此前五分钟'}
            </button>
            {!!groups.length && (
              <select aria-label="按章节筛选" value={filter} onChange={(e) => by(e.target.value)}>
                <option value="">全部章节</option>
                {groups.map((v) => (
                  <option key={v}>{v}</option>
                ))}
              </select>
            )}
          </div>
          {recent && (
            <Banner>
              截至 {clock(l.at)}，按有效录音时间筛选。只列本人标过的内容，不推测缺失讲解。
            </Banner>
          )}
          {list.length ? (
            list.map((v) => (
              <button
                key={v.id}
                className="classitem"
                aria-current={e.id === v.id ? 'true' : undefined}
                onClick={() => go('item/' + v.id)}
              >
                <time>{clock(v.lecture!.at)}</time>
                <span>
                  <small>
                    {[v.lecture?.topic, v.lecture?.speaker, v.lecture?.chapter]
                      .filter(Boolean)
                      .join(' · ')}
                  </small>
                  <strong>{v.prompt}</strong>
                  {recent && v.lecture?.verified?.some((c) => v.text.includes(c.text)) && (
                    <small>
                      {v.lecture.verified
                        .filter((c) => v.text.includes(c.text))
                        .map((c) => c.text)
                        .join(' ')
                        .slice(0, 160)}
                    </small>
                  )}
                </span>
                {e.id === v.id ? <BookOpen /> : <ChevronRight />}
              </button>
            ))
          ) : (
            <small>这一段没有相符的标记。</small>
          )}
        </div>
      </details>
    </div>
  )
}
