import { useMemo, useRef, useState } from 'react'
import { LockKeyhole } from 'lucide-react'
import { WordSpan } from './word-span.tsx'
import { Modal, useApp, Banner } from './ui.tsx'
import { type Entry, nice, sentences } from './model.ts'
import { answerOf, masked, terms, recallRepeats } from './retrieval.ts'
import { hasNotation } from './notation.ts'
import {
  canRecallHere,
  currentCue,
  practiceState,
  privateCues,
  privateDue,
  privateLine,
  sameCue,
  updatePrivate,
  type PrivateAction,
  type PrivateTarget,
} from './private-cues.ts'
import './passage.css'

type Session = { id: string; version: number; revision: number; target: PrivateTarget }

function session(e: Entry, target: PrivateTarget): Session {
  return { id: e.id, version: e.version, revision: e.sourceRevision ?? 1, target }
}

export function PrivateActions({
  entry,
  segment = 0,
  before,
}: {
  entry: Entry
  segment?: number
  before?: () => Promise<boolean>
}) {
  const [at, select] = useState(segment)
  const [expanded, toggle] = useState(false)
  const [running, open] = useState<Session>()
  const lines = useMemo(() => sentences(entry.text), [entry.text])
  const text = lines[at]?.text ?? ''
  const words = useMemo(() => terms(text), [text])
  if (!canRecallHere(entry) || !text) return null
  const cues = privateCues(entry)
  async function start(t: PrivateTarget) {
    if (!before || (await before())) open(session(entry, t))
  }
  return (
    <div className="passage-actions">
      <div className="spread">
        <b>只在本机练 · 遮住关键词</b>
        <button className="link" aria-expanded={expanded} onClick={() => toggle(!expanded)}>
          {expanded ? '收起' : lines[at].id + ' · 换一句'}
        </button>
      </div>
      {expanded && (
        <>
          {lines.length > 1 && (
            <select
              aria-label="换一句原文"
              value={at}
              onChange={(event) => select(+event.target.value)}
            >
              {lines.map((l, i) => (
                <option key={l.id} value={i}>
                  {l.id}　{l.text.slice(0, 48)}
                </option>
              ))}
            </select>
          )}
          <WordSpan key={at} text={text} use={(word) => void start({ ...word, segment: at })} />
        </>
      )}
      <small>点一个词自测。只把位置、核对结果和日期留在这里，不生成对外项目。</small>
      {!words.length && <small>这句没有适合遮住的词，可以换一句。</small>}
      <div className="cue-terms">
        {words.slice(0, expanded ? 16 : 4).map((w) => (
          <button key={w.begin + ':' + w.end} onClick={() => void start({ ...w, segment: at })}>
            {text.slice(w.begin, w.end)}
          </button>
        ))}
      </div>
      {!!cues.length && (
        <details>
          <summary>这份材料的回忆 · {cues.length} 项</summary>
          <div className="stack">
            {cues.map((c) => (
              <button
                key={[c.segment, c.begin, c.end].join('/')}
                className="link"
                onClick={() => void start(c)}
              >
                S{c.segment + 1} · {lines[c.segment]?.text.slice(c.begin, c.end)} ·{' '}
                {c.due ? nice(c.due) : '暂不安排'}
              </button>
            ))}
          </div>
        </details>
      )}
      {running && <PrivateReview value={running} close={() => open(undefined)} />}
    </div>
  )
}

export function PrivateCueQueue() {
  const { lib, today } = useApp()
  const [running, open] = useState<Session>()
  const tasks = useMemo(() => privateDue(lib.entries, today), [lib.entries, today])
  const first = tasks[0]
  const next = tasks.find((v) => v.id !== running?.id || !sameCue(v.target, running.target))
  function start(t: typeof first) {
    const entry = lib.entries.find((e) => e.id === t.id)
    if (entry) open(session(entry, t.target))
  }
  if (!first && !running) return null
  return (
    <>
      {first && (
        <button className="soft" onClick={() => start(first)}>
          <LockKeyhole aria-hidden /> 本机回忆 · {tasks.length} 项待练
        </button>
      )}
      {running && (
        <PrivateReview
          key={[running.id, running.target.segment, running.target.begin, running.target.end].join(
            '/',
          )}
          value={running}
          close={() => open(undefined)}
          next={next ? () => start(next) : undefined}
        />
      )}
    </>
  )
}

function PrivateReview({
  value,
  close,
  next,
}: {
  value: Session
  close: () => void
  next?: () => void
}) {
  const { lib, edit } = useApp()
  const [typed, type] = useState('')
  const [revealed, reveal] = useState(false)
  const [error, alert] = useState('')
  const [removing, remove] = useState(false)
  const busy = useRef(false)
  const { target } = value
  const entry = lib.entries.find(
    (e) =>
      e.id === value.id &&
      value.version === e.version &&
      (e.sourceRevision ?? 1) === value.revision,
  )
  const text = entry ? privateLine(entry, target) : ''
  if (!entry || !text)
    return (
      <Modal title="本机回忆" onClose={close}>
        <div className="private-reader">原件已变化或暂不可用，已停止练习。</div>
      </Modal>
    )
  const cue = currentCue(entry, target)
  const review = practiceState(cue)
  const repeated = recallRepeats(review)
  const last = cue.log[0]
  async function store(action: PrivateAction) {
    if (!entry || busy.current) return
    busy.current = true
    alert('')
    try {
      if (!privateCues(entry).some((c) => sameCue(c, target)) && privateCues(entry).length >= 64)
        return alert('这份材料已存 64 项回忆，请先移除一项。')
      if (!(await edit(entry, (e) => updatePrivate(e, target, action))))
        return alert('尚未保存。请检查原件和本机空间，再试一次。')
      if (action.type === 'answer') {
        type('')
        reveal(true)
      }
      if (action.type === 'remove') close()
    } finally {
      busy.current = false
    }
  }
  return (
    <Modal title="本机回忆" onClose={close}>
      <div className="private-reader retrieval">
        <small>
          第 {entry.version} 版 · S{target.segment + 1}　输入内容不保存
        </small>
        {error && <Banner tone="warn">{error}</Banner>}
        {revealed && last ? (
          <>
            <blockquote>{text}</blockquote>
            <strong>
              {last.help ? '借助提示' : '未用提示'} · {last.right ? '原词一致' : '这次没对上'}　
              {answerOf(text, review)}
            </strong>
            <small>
              只核对原词。
              {last.help || !last.right ? '今天再试一次。' : '隔日再试，跨日首答未用提示写对再延后 3 天。'}
            </small>
            <div className="row wrap">
              <button className="primary" onClick={() => reveal(false)}>
                再试一次
              </button>
              {next && (
                <button className="soft" onClick={next}>
                  练下一项
                </button>
              )}
            </div>
            <label className="labtext">
              这项下次练习
              <input
                aria-label="这项下次练习"
                type="date"
                value={cue.due}
                onChange={(ev) => void store({ type: 'date', due: ev.target.value })}
              />
            </label>
            <small>{cue.due ? nice(cue.due) + ' · 在复习页找回' : '已取消安排'}</small>
            {cue.due && (
              <button className="link" onClick={() => void store({ type: 'date', due: '' })}>
                取消这次安排
              </button>
            )}
          </>
        ) : (
          <>
            <blockquote>{masked(text, review)}</blockquote>
            {cue.hint && (
              <small>
                已记下使用帮助 · 共 {Array.from(answerOf(text, review)).length} 个字符。
              </small>
            )}
            {hasNotation(text) && <small>公式区分大小写。用 ^ 标上标，用 _ 标下标，多位加括号。</small>}
            <form
              className="stack"
              onSubmit={(ev) => {
                ev.preventDefault()
                void store({ type: 'answer', typed })
              }}
            >
              <input
                autoComplete="off"
                aria-label="回忆原词"
                placeholder="写下被遮住的词"
                maxLength={320}
                spellCheck={false}
                autoCorrect="off"
                value={typed}
                onChange={(ev) => type(ev.target.value)}
              />
              <div className="row wrap">
                <button className="primary" type="submit">
                  {typed.trim() ? '核对这次回忆' : '想不起来，看原词'}
                </button>
                {!cue.hint && (
                  <button
                    type="button"
                    className="link"
                    onClick={() => void store({ type: 'help' })}
                  >
                    给一步提示
                  </button>
                )}
              </div>
            </form>
          </>
        )}
        {!!cue.log.length && (
          <small>
            最近 {cue.log.length} 次 · 未用提示写对{' '}
            {cue.log.filter((x) => x.right && !x.help).length} 次 · 提示后写对{' '}
            {cue.log.filter((x) => x.right && x.help).length} 次
          </small>
        )}
        {repeated && <small>{repeated}</small>}
        {!!(cue.log.length || cue.hint) &&
          (removing ? (
            <div className="row wrap">
              <small>只删除这项回忆和日期，保留原件。</small>
              <button className="link" onClick={() => remove(false)}>
                保留
              </button>
              <button className="link" onClick={() => void store({ type: 'remove' })}>
                确认移除
              </button>
            </div>
          ) : (
            <button className="link" onClick={() => remove(true)}>
              移除这项回忆
            </button>
          ))}
      </div>
    </Modal>
  )
}
