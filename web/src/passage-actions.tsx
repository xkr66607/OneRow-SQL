import { useEffect, useMemo, useRef, useState } from 'react'
import { hasNotation } from './notation'
import { ArrowRight, Check, GitCompareArrows } from 'lucide-react'
import { errorText, useApp, Banner } from './ui.tsx'
import { initial, location, sentences, type Entry, nice, stamp } from './model.ts'
import {
  createProject,
  draft,
  anchor,
  saveProject,
  lookup,
  type Project,
  type Retrieval,
  type Pin,
} from './studio.ts'
import { sameLine } from './reading.ts'
import { addEvidence } from './passage-compare.ts'
import {
  beginRetrieval,
  sameTopic,
  lessonFor,
  onOpen,
  pinpoint,
  type ExcerptFocus,
  type LineFocus,
  terms,
  masked,
  checkWord,
  recallRepeats,
  answerOf,
  needPractice,
  ordered,
  retryWord,
  type Word,
} from './retrieval.ts'
import { PrivateActions } from './private-recall-view.tsx'
import { WordSpan } from './word-span.tsx'
import './passage.css'

type Source = { entry: Entry; segment?: number; before?: () => Promise<boolean>; topic?: string }
type Material = {
  title: string
  text: string
  source: string
  selection?: ExcerptFocus
  topic?: string
  before?: () => Promise<boolean>
}
export function TextActions({ title, text, source, topic, before, selection }: Material) {
  const entry = useMemo(
    () =>
      initial(title.slice(0, 2000), {
        kind: 'excerpt',
        course: '章节摘录',
        sourceName: source.slice(0, 2000),
        text,
      }),
    [title, text, source],
  )
  if (!text.trim() || text.length > 50000) return null
  const chosen = pinpoint(text, selection)
  return <InlineActions key={entry.id} entry={entry} topic={topic} chosen={chosen} segment={chosen?.segment} before={before} material />
}
export function PassageActions(props: Source) {
  const e = props.entry
  if (e.archived || e.verify || !e.text.trim()) return null
  if (e.local)
    return (
      <PrivateActions
        key={[e.id, e.version, e.sourceRevision, props.segment].join('/')}
        {...props}
      />
    )
  return <InlineActions key={e.id + ':' + e.version + ':' + props.segment} {...props} />
}
function InlineActions({
  entry,
  segment = 0,
  before,
  topic = '',
  material = false,
  chosen,
}: Source & { material?: boolean; chosen?: LineFocus }) {
  const { save, go, lib, notice } = useApp()
  const [at, select] = useState(segment)
  const [expanded, toggle] = useState(false)
  const [skipped, skip] = useState(false)
  const busy = useRef(false)
  const lines = useMemo(() => sentences(entry.text), [entry.text])
  const line = lines[at]
  const text = line?.text || ''
  const recommended = useMemo(() => terms(text), [text])
  const selected = chosen?.segment === at ? chosen.word : undefined
  const choices = selected
    ? [selected, ...recommended.filter((w) => text.slice(w.begin, w.end) !== text.slice(selected.begin, selected.end))]
    : recommended
  const route = useMemo(() => ordered(text), [text])
  const e = material
    ? (lib.entries.find(
        (x) =>
          x.kind === 'excerpt' &&
          !x.local &&
          !x.archived &&
          !x.verify &&
          x.sourceName === entry.sourceName &&
          x.text === entry.text &&
          x.prompt === entry.prompt &&
          !x.media &&
          !x.film,
      ) ?? entry)
    : entry
  const pin = anchor(e, at)
  const course = (p: Project) =>
    topic
      ? sameTopic(topic, p.topic)
      : !p.topic &&
        !!p.origin &&
        (p.origin.id === e.id ||
          (!material &&
            e.course !== '我的学习' &&
            lookup(lib.entries, p.origin)?.course === e.course))
  const pref = lib.projects.list.find((x) => x.preference && course(x))?.preference
  const current = lib.projects.list.find(
    (x) => !x.archived && x.retrieval && sameLine(x.origin, pin),
  )
  const pending = lib.projects.list.find(
    (x) =>
      !x.archived &&
      x.kind === 'research' &&
      x.rounds.length === 1 &&
      x.rounds[0].ref &&
      x.rounds[0].ref.id !== e.id &&
      lookup(lib.entries, x.rounds[0].ref),
  )
  const previous = pending?.rounds[0].ref
  const other = previous ? lookup(lib.entries, previous) : undefined
  if (!line) return null
  const hide = skipped || pref === 'off'
  async function open(words: Word[] | null, base?: Project) {
    if (busy.current) return
    busy.current = true
    try {
      const hash = window.location.hash
      if (before && !(await before())) return
      let id = ''
      const ok = await save((d) => {
        const entries =
          material && e === entry && !d.entries.some((x) => x.id === e.id)
            ? [e, ...d.entries]
            : d.entries
        if (!lookup(entries, pin)) throw Error('这份材料已更改，请重新选择。')
        const old = base ? d.projects.list.find((x) => x.id === base.id) : undefined
        if (base && (!old || old.updated !== base.updated || old.archived))
          throw Error('对照已经变化，请重新选择。')
        let p: Project
        if (words) {
          const existing = d.projects.list.find(
            (x) =>
              x.retrieval &&
              !x.archived &&
              sameLine(x.origin, pin) &&
              x.retrieval.cues.length === words.length &&
              words.every(
                (t, i) =>
                  t.begin === x.retrieval!.cues[i].begin && t.end === x.retrieval!.cues[i].end,
              ),
          )
          p =
            existing ??
            beginRetrieval(
              pin,
              topic,
              words,
              words.length === 3 ? 'route' : pref === 'card' ? 'card' : 'cloze',
            )
        } else {
          const provided = old?.rounds[0]?.ref
          p = addEvidence(
            old ?? { ...createProject('research', '', topic, pin), draft: draft() },
            entries,
            provided ? [provided, pin] : [pin],
          )
        }
        if (topic && topic !== p.topic) p = { ...p, topic }
        const review = p.retrieval
        if (review) p = { ...p, retrieval: onOpen(review) }
        id = p.id
        return {
          ...d,
          entries,
          projects: { ...saveProject(d.projects, p), returnTo: '', backPin: null },
        }
      })
      if (ok && window.location.hash === hash) go('project/' + id)
    } catch (err) {
      notice(errorText(err))
    } finally {
      busy.current = false
    }
  }
  return (
    <div className="passage-actions">
      <div className="spread">
        {!hide && choices.length > 0 ? <b>遮住关键词，试着想起来</b> : <b>从这句开始</b>}
        <button className="link" onClick={() => toggle(!expanded)} aria-expanded={expanded}>
          {expanded ? '收起' : line.id + ' · 换一句'}
        </button>
      </div>
      {chosen?.segment === at && (
        <small>{chosen.spansLines ? '已选多句，对照和自测从首句开始，可换下一句。' :
          selected ? '优先遮住刚才划出的词，保留上下文。' : '已定位划选的原句。'}</small>
      )}
      {expanded && (
        <>
          {lines.length > 1 && (
            <select
              aria-label="换一句原文"
              value={at}
              onChange={(evt) => select(+evt.target.value)}
            >
              {lines.map((l, i) => (
                <option value={i} key={l.id}>
                  {l.id}　{l.text.slice(0, 48)}
                </option>
              ))}
            </select>
          )}
          <WordSpan key={at} text={text} use={(word) => void open([word])} />
        </>
      )}
      {(!hide || expanded) && choices.length > 0 && (
        <>
          <small>
            主动回忆 · 点一个词就能自测。
            {material ? '选择后保存本节摘录，开启学习库同步后可同步。' : '不抄原文，按这版核对。'}
          </small>
          <div className="cue-terms">
            {choices.slice(0, expanded ? 16 : 4).map((w) => (
              <button key={w.begin + ':' + w.end} onClick={() => open([w])}>
                {text.slice(w.begin, w.end)}
              </button>
            ))}
          </div>
          {!!route.length && (
            <button className="link" onClick={() => open(route)}>
              三项按顺序记 · 试试空间联想
            </button>
          )}
        </>
      )}
      <div className="row wrap">
        <button className="link" onClick={() => open(null, pending)}>
          <GitCompareArrows size={17} />
          {other ? '加入上次对照' : '加入对照'}
        </button>
        {other && (
          <button className="link" onClick={() => open(null)}>
            另存一组
          </button>
        )}
        {current && (
          <button
            className="link"
            onClick={async () => {
              if (!before || (await before())) go('project/' + current.id)
            }}
          >
            继续上次回忆
          </button>
        )}
        {expanded && pref !== 'off' && (
          <button
            className="link"
            onClick={() => {
              skip(!skipped)
              toggle(false)
            }}
          >
            {skipped ? '恢复建议' : '本次跳过'}
          </button>
        )}
      </div>
      {other && (
        <small>
          上次只存了一句 · {other.prompt.slice(0, 30)}　{stamp(pending!.updated)}
        </small>
      )}
    </div>
  )
}

export function RetrievalPanel({
  p,
  put,
}: {
  p: Project
  put: (changes: Partial<Project>) => Promise<boolean>
}) {
  const { lib, go, save } = useApp()
  const pin = p.origin
  const e = lookup(lib.entries, pin)
  const r = p.retrieval!
  const text = pin && e ? (sentences(e.text)[pin.segment]?.text ?? '') : ''
  const answer = answerOf(text, r)
  const repeated = useMemo(() => recallRepeats(r), [r.log])
  // Browser Back can return to a visible answer without using the explicit lesson button.
  useEffect(() => {
    if (p.archived || r.revealed || r.hint || !pin || !answer) return
    const lesson = lessonFor(p.topic)
    const source = '#/item/' + pin.id
    const chapter = lesson ? '#/semester/' + lesson.course + '~' + lesson.lesson : ''
    function returned(event: HashChangeEvent) {
      const dest = new URL(event.newURL).hash
      if (dest !== source && !dest.startsWith(source + '/') && (!chapter || dest !== chapter)) return
      void save((d) => {
        const row = d.projects.list.find((entry) => entry.id === p.id)
        const current = row?.retrieval
        if (!row || !current || row.archived || current.revealed || current.hint ||
          current.active !== r.active || current.log[0]?.at !== r.log[0]?.at) return d
        return { ...d, projects: saveProject(d.projects, { ...row, retrieval: { ...current, hint: true } }) }
      })
    }
    window.addEventListener('hashchange', returned, true)
    return () => window.removeEventListener('hashchange', returned, true)
  }, [answer, p.archived, p.id, p.topic, pin, r.active, r.hint, r.log, r.revealed, save])
  if (!e || !pin || !answer)
    return <Banner tone="warn">原件已更改、删除或受限，暂停回忆。原来的作答统计保留。</Banner>
  const last = r.log[0]
  const item = r.cues[r.active]
  const missing = needPractice(r)
  const next = r.cues.findIndex((_, i) => !r.log.some((t) => t.index === i))
  const write = (v: Partial<Retrieval>) => put({ retrieval: { ...r, ...v } })
  const at = r.active
  const route = r.mode === 'route'
  const places = ['门口', '书桌', '窗边']
  const score = (help: boolean) =>
    r.log.filter((t) => t.help === help && t.right).length +
    ' / ' +
    r.log.filter((t) => t.help === help).length
  async function back(pin: Pin) {
    if (!r.revealed && !r.hint && !(await write({ hint: true }))) return
    if (await save((d) => ({ ...d, projects: { ...d.projects, returnTo: p.id, backPin: pin } })))
      go('item/' + pin.id)
  }
  return (
    <section className="retrieval">
      <small>
        {r.revealed ? location(e) : '原句'} · 第 {pin.version} 版 · S{pin.segment + 1}
      </small>
      <h2>{route ? '空间联想 · ' + places[at] : r.mode === 'card' ? '关键词卡片' : '主动回忆'}</h2>
      {r.cues.length > 1 && (
        <div className="cue-terms">
          {places.map((v, i) => (
            <button
              key={v}
              aria-pressed={at === i}
              disabled={at === i || (!r.revealed && !!(r.hint || r.typed))}
              onClick={() => write(retryWord(r, i))}
            >
              {route ? v : '第 ' + (i + 1) + ' 项'}
              {missing.includes(i) ? ' · 待练' : ''}
            </button>
          ))}
        </div>
      )}
      {r.revealed ? (
        <>
          <blockquote>{text}</blockquote>
          <strong>
            {last.help ? '借助提示' : '未用提示'} · {last.right ? '原词一致' : '这次没对上'}　
            {answer}
          </strong>
          <small>只核对原词。近义表达可对照原句，记对不代表会应用。</small>
          <div className="row wrap">
            {next >= 0 && (
              <button className="primary" onClick={() => write(retryWord(r, next))}>
                回忆下一项 <ArrowRight />
              </button>
            )}
            {missing.map((i) => (
              <button className="soft" key={i} onClick={() => write(retryWord(r, i))}>
                {r.cues.length === 1 ? '只练这个词' : '只练第 ' + (i + 1) + ' 项'}
              </button>
            ))}
            {!missing.includes(at) && (
              <button className="link" onClick={() => write(retryWord(r))}>
                再试一次
              </button>
            )}
          </div>
          <label className="labtext">
            这项下次练习
            <input
              type="date"
              aria-label="这项下次练习"
              value={item.due}
              onChange={(ev) =>
                write({
                  cues: r.cues.map((v, i) => (i === at ? { ...v, due: ev.target.value } : v)),
                })
              }
            />
          </label>
          <small>
            {item.due ? nice(item.due) : '已取消'} ·{' '}
            {last.help || !last.right
              ? '这次用了帮助或有遗漏，先不延后。'
              : '本次未用提示。跨日首答未用提示写对，再延后 3 天。'}
          </small>
          {item.due && (
            <button
              className="link"
              onClick={() =>
                write({ cues: r.cues.map((v, i) => (i === at ? { ...v, due: '' } : v)) })
              }
            >
              取消这次安排
            </button>
          )}
        </>
      ) : (
        <>
          <p>
            {r.log.find((t) => t.index === at)?.help
              ? '上次看了提示，这次先自己做。'
              : '看见空缺，先凭记忆补上原词。'}
          </p>
          <blockquote className={r.mode === 'card' ? 'keyword-card' : ''}>
            {route && !r.hint ? '沿着门口、书桌、窗边回想。这里是哪一项？' : masked(text, r)}
          </blockquote>
          {r.hint && <small>已经记下使用帮助 · 共 {Array.from(answer).length} 个字符。</small>}
          <form
            className="stack"
            onSubmit={(ev) => {
              ev.preventDefault()
              void write(checkWord(text, r))
            }}
          >
            <input
              autoComplete="off"
              aria-label="回忆原词"
              placeholder="写下被遮住的词"
              maxLength={320}
              value={r.typed}
              onChange={(ev) => write({ typed: ev.target.value })}
            />
            {hasNotation(text) && <small>公式区分大小写。用 ^ 标上标，用 _ 标下标，多位加括号。</small>}
            <div className="row wrap">
              <button className="primary" type="submit">
                <Check />
                {r.typed.trim() ? '核对这次回忆' : '想不起来，看原词'}
              </button>
              {!r.hint && (
                <button type="button" className="link" onClick={() => write({ hint: true })}>
                  给一步提示
                </button>
              )}
            </div>
          </form>
        </>
      )}
      <div className="row wrap">
        <button
          className="link"
          onClick={() =>
            write({ mode: r.mode === 'card' ? (r.cues.length === 3 ? 'route' : 'cloze') : 'card' })
          }
        >
          {r.mode === 'card' ? (r.cues.length === 3 ? '换回空间联想' : '换回原句') : '换成卡片'}
        </button>
        <button className="link" onClick={() => back(pin)}>
          回原文{r.revealed ? '' : ' · 记为帮助'}
        </button>
      </div>
      <small>
        未用提示写对 {score(false)}　有帮助写对 {score(true)}
      </small>
      {repeated && <small>{repeated}</small>}
      <details>
        <summary>本课偏好与作答记录</summary>
        <select
          aria-label="本课回忆建议"
          value={p.preference ?? 'cloze'}
          onChange={(evt) => put({ preference: evt.target.value as Project['preference'] })}
        >
          <option value="cloze">默认遮词</option>
          <option value="card">本课固定卡片</option>
          <option value="off">本课不再推荐回忆</option>
        </select>
        {r.log.slice(0, 24).map((x, i) => (
          <p key={i}>
            {stamp(x.at)} · 第 {x.index + 1} 项 · {x.help ? '有帮助' : '独立'} ·{' '}
            {x.right ? '原词一致' : '待复习'}
          </p>
        ))}
      </details>
    </section>
  )
}
