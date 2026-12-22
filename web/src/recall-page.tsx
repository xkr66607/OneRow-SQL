import { useEffect, useMemo, useState } from 'react'
import { Search, ArrowRight, Layers, LibraryBig, Check, History, Quote } from 'lucide-react'
import { Title, Modal, Banner, useApp } from './ui.tsx'
import { day, type Entry } from './model.ts'
import { load, revisionChannel } from './storage.ts'
import { goTo, putVolume } from './edition.ts'
import { putFilm } from './film.ts'
import {
  authorised,
  combine,
  compact,
  differences,
  digest,
  discover,
  findKey,
  grant,
  range,
  rows,
  sameText,
  searchAll,
  terms,
  type Hit,
  type SourceField,
} from './recall.ts'
import { PictureRecall } from './picture-recall.tsx'
import { MaterialPairs } from './material-pairs.tsx'
import './recall.css'

function Permit({ e, close }: { e: Entry; close: (saved?: boolean) => void }) {
  const { edit, notice } = useApp(),
    prev = authorised(e)
  const [k, key] = useState<SourceField>(prev?.field ?? (e.note ? '笔记' : '原文'))
  const [chosen, pick] = useState<number[]>(prev?.segments ?? [])
  const [q, find] = useState(''),
    [limit, more] = useState(30)
  const all = rows(e, k),
    filtered = all.map((l, i) => ({ ...l, i })).filter((l) => compact(l.text).includes(compact(q)))
  const toggle = (i: number) =>
    pick(chosen.includes(i) ? chosen.filter((v) => v !== i) : [...chosen, i])
  async function submit() {
    if (await edit(e, (x) => grant(x, k, chosen))) {
      close(true)
      notice('已在本机授权 ' + chosen.length + ' 句。')
    }
  }
  return (
    <Modal title="选出当时的原句" onClose={() => close()}>
      <div className="stack rf">
        <strong>{e.prompt}</strong>
        <small>
          {e.course} · {day(e.created)} · v{e.version}
          。以上题名、课程、日期、版本和所选句子会用于本人查询与导出。每份限一个范围，重新授权将替换原选择。
        </small>
        <div className="row">
          {(['笔记', '原文'] as const).map((v) => (
            <button
              key={v}
              disabled={!rows(e, v).length}
              aria-pressed={v === k}
              className={v === k ? 'primary' : 'outline'}
              onClick={() => {
                if (v !== k) {
                  key(v)
                  pick([])
                  find('')
                  more(30)
                }
              }}
            >
              {v} · {rows(e, v).length} 句
            </button>
          ))}
        </div>
        <input
          aria-label="筛选待授权原句"
          placeholder="筛选待授权原句"
          value={q}
          onChange={(ev) => {
            find(ev.target.value)
            more(30)
          }}
        />
        <div className="rf-scroll">
          {filtered.slice(0, limit).map((l) => (
            <label key={l.i} className="rf-pick">
              <input
                type="checkbox"
                checked={chosen.includes(l.i)}
                disabled={chosen.length === 16 && !chosen.includes(l.i)}
                onChange={() => toggle(l.i)}
              />
              <span>
                S{l.i + 1}　{l.text}
              </span>
            </label>
          ))}
          {!filtered.length && <small>没有找到原句，试试少输几个字。</small>}
          {limit < filtered.length && (
            <button className="link" onClick={() => more(limit + 30)}>
              再看 30 句
            </button>
          )}
        </div>
        <small>只在本机按原句回答。改字、归档、标为保密或恢复备份后，需要重新授权。</small>
        {chosen.length > 0 && (
          <details>
            <summary>核对已选 {chosen.length} 句</summary>
            {chosen.map((i) => (
              <p key={i}>
                {k} S{i + 1}　{all[i]?.text}
              </p>
            ))}
          </details>
        )}
        <button disabled={!chosen.length} className="primary" onClick={submit}>
          仅授权选中 {chosen.length} 句
        </button>
      </div>
    </Modal>
  )
}
const modes = ['搜资料', '问旧笔记', '同文核对']
function where(h: Hit) {
  return [h.course, day(h.at), h.where].filter(Boolean).join(' · ')
}
const contextKey = (e: Entry) => [e.id, e.updated].join('/')
export default function Recall() {
  const { lib, edit, save, notice, go, openFile } = useApp()
  const [mode, tab] = useState(0),
    mirror = mode === 1
  const [q, find] = useState(''),
    [category, type] = useState(''),
    [course, setCourse] = useState(''),
    [from, start] = useState(''),
    [until, end] = useState(''),
    [movies, captions] = useState(false)
  const [question, ask] = useState(''),
    [chosen, pick] = useState<string[]>([])
  const [dialog, open] = useState(''),
    [filter, sort] = useState(''),
    [limit, more] = useState(12),
    [managing, manage] = useState(false)
  const [focus, show] = useState(''),
    [observed, block] = useState(0),
    [preview, view] = useState('')
  const stale = observed > lib.rev
  const pictureDates = useMemo(() => range(q, from, until), [from, until, q])
  const dates = useMemo(() => range(question, from, until), [from, until, question])
  const available = useMemo(
    () =>
      lib.entries
        .filter((e) => discover(e) && (e.text.trim() || e.note.trim()))
        .sort((a, b) => Number(!!authorised(b)) - Number(!!authorised(a)) || b.updated - a.updated),
    [lib.entries],
  )
  const signed = available.filter((e) => authorised(e))
  const candidates = available.filter((e) =>
    compact(e.course + ' ' + e.prompt).includes(compact(filter)),
  )
  const selection = available.find((e) => contextKey(e) === dialog)
  const results = useMemo(
    () =>
      !question || stale || dates.from >= dates.until
        ? []
        : searchAll(lib, dates.term, mirror, {
            ...dates,
            category: mirror ? '' : category,
            course,
            movies,
          }),
    [lib, category, course, dates, mirror, movies, question, stale],
  )
  const groups = combine(results),
    diff = mirror ? differences(results) : []
  const duplicate = useMemo(() => (mode === 2 ? sameText(lib.entries) : []), [lib.entries, mode])
  const picks = results.filter((h) => chosen.includes(findKey(h))),
    h = results.find((hit) => findKey(hit) === focus)
  const original = h && h.kind === '资料' ? available.find((e) => e.id === h.id) : undefined
  const list = h && original && h.index >= 0 ? rows(original, h.field as SourceField) : []
  function reset() {
    ask('')
    pick([])
    view('')
    show('')
  }
  function change(m: number) {
    tab(m)
    reset()
    manage(false)
    open('')
    more(12)
    sort('')
  }
  useEffect(() => {
    const bc = revisionChannel()
    let live = true
    const fresh = () => {
      if (document.hidden) return
      load()
        .then((data) => {
          if (live && data.rev > lib.rev) block(data.rev)
        })
        .catch(() => {
          if (live) block(Number.MAX_SAFE_INTEGER)
        })
    }
    if (bc)
      bc.onmessage = (ev) => {
        if (ev.data > lib.rev) block(ev.data)
      }
    window.addEventListener('focus', fresh)
    document.addEventListener('visibilitychange', fresh)
    fresh()
    return () => {
      live = false
      bc?.close()
      window.removeEventListener('focus', fresh)
      document.removeEventListener('visibilitychange', fresh)
    }
  }, [lib.rev])
  async function revoke(e: Entry) {
    if (await edit(e, (row) => ({ ...row, permit: undefined }))) {
      reset()
      notice('已撤回。这条资料仍保留在本人资料库。')
    }
  }
  async function output() {
    try {
      const current = await load()
      const body = digest(current, picks)
      if (body !== preview || current.rev !== lib.rev) {
        block(Number.MAX_SAFE_INTEGER)
        return
      }
      const url = URL.createObjectURL(
        new Blob(['\uFEFF', body], { type: 'text/plain;charset=utf-8' }),
      )
      const a = document.createElement('a')
      a.href = url
      a.download = '拾问-笔记摘录-' + day() + '.txt'
      a.click()
      setTimeout(() => URL.revokeObjectURL(url), 30000)
      view('')
    } catch {
      view('')
      block(Number.MAX_SAFE_INTEGER)
    }
  }
  async function jump(t: Hit) {
    if (t.kind === '资料') {
      go('item/' + t.id)
      return
    }
    if (t.kind === '长文') {
      if (
        await save((s) => {
          const b = s.volumes.list.find((v) => v.id === t.id)
          if (!b || b.lock || b.updated !== t.updated) throw Error('书籍已变动，请重查。')
          return {
            ...s,
            volumes: putVolume(s.volumes, {
              ...goTo(b, { v: t.edition!, i: t.index }),
              focus: true,
            }),
          }
        })
      )
        go('volume/' + t.id)
    } else if (
      await save((s) => {
        const m = s.films.list.find((v) => v.id === t.id)
        if (!m || m.updated !== t.updated) throw Error('视频已变动，请重查。')
        return {
          ...s,
          films: putFilm(
            s.films,
            { ...m, updated: Date.now(), pos: t.time!, loop: false },
            m.updated,
          ),
        }
      })
    )
      go('film/' + t.id)
  }
  if (stale)
    return (
      <Banner>
        资料或授权可能已在别处变动。
        <button className="link" onClick={() => location.reload()}>
          刷新再查
        </button>
      </Banner>
    )
  return (
    <div className="rf stack">
      <Title title="找回原句" subtitle="只查本机 · 不保存查询记录" back="library">
        <button className="outline" onClick={() => go('resources')}>
          <LibraryBig /> 公共资料
        </button>
      </Title>
      <div className="rf-tabs">
        {modes.map((v, i) => (
          <button key={v} aria-pressed={mode === i} onClick={() => change(i)}>
            {i === 0 ? <Search /> : i === 1 ? <History /> : <Layers />}
            {v}
          </button>
        ))}
      </div>
      {mode === 2 ? (
        <section>
          <h2>{duplicate.length ? duplicate.length + ' 组相同正文' : '没有完全相同的正文'}</h2>
          <small>
            对照至少八个字符的正文，合并显示连续空格和全半角差异。不同来源、大小写或备注可能很重要，原件都保留。
          </small>
          {duplicate.slice(0, limit).map((set) => (
            <div className="rf-result" key={set[0].id}>
              <blockquote>
                {set[0].text.slice(0, 240)}
                {set[0].text.length > 240 && '…'}
              </blockquote>
              {set.map((e) => (
                <button key={e.id} className="rf-line" onClick={() => go('item/' + e.id)}>
                  <span>
                    {e.prompt}
                    <small>
                      {e.course} · {day(e.created)} · v{e.version} ·{' '}
                      {e.note ? '有独立笔记' : '未另记'}
                    </small>
                  </span>
                  <ArrowRight />
                </button>
              ))}
            </div>
          ))}
          {limit < duplicate.length && (
            <button className="link" onClick={() => more(limit + 12)}>
              查看更多同文
            </button>
          )}
          <MaterialPairs entries={lib.entries} />
        </section>
      ) : (
        <>
          {mirror && (
            <section className="rf-history">
              <button
                className="rf-line"
                aria-expanded={managing || !signed.length}
                onClick={() => manage(!managing)}
              >
                <span>
                  <b>本人笔记分身</b> · 授权 {signed.length} 份
                  <small>只按选中的原句回答。历史记录不代表现在的观点。</small>
                </span>
                <strong>{managing && signed.length ? '收起' : '管理授权'}</strong>
              </button>
              {(managing || !signed.length) && (
                <div className="stack">
                  {available.length > 0 ? (
                    <>
                      <input
                        aria-label="按课程或题名筛选授权"
                        placeholder="按课程或题名筛选"
                        value={filter}
                        onChange={(ev) => {
                          sort(ev.target.value)
                          more(12)
                        }}
                      />
                      {candidates.slice(0, limit).map((e) => {
                        const p = authorised(e)
                        return (
                          <div key={e.id} className="rf-grant">
                            <span>
                              {e.prompt}
                              <small>
                                {e.course} · {day(e.created)} ·{' '}
                                {p
                                  ? p.field +
                                    ' ' +
                                    p.segments.length +
                                    ' 句 · ' +
                                    day(p.at) +
                                    ' 授权'
                                  : '未授权'}
                              </small>
                            </span>
                            <button className="outline" onClick={() => open(contextKey(e))}>
                              {p ? '核对授权' : '选句授权'}
                            </button>
                            {p && (
                              <button
                                className="link"
                                aria-label={'撤回 ' + e.prompt}
                                onClick={() => revoke(e)}
                              >
                                撤回
                              </button>
                            )}
                          </div>
                        )
                      })}
                      {limit < candidates.length && (
                        <button className="link" onClick={() => more(limit + 12)}>
                          再看 12 份
                        </button>
                      )}
                    </>
                  ) : (
                    <button className="outline" onClick={() => openFile()}>
                      先记下一段材料和疑问
                    </button>
                  )}
                  <small>
                    仅列出有正文或笔记的普通资料。保密、存档、草稿、待核查、遮挡与填空练习不参与。
                  </small>
                </div>
              )}
            </section>
          )}
          {(!mirror || signed.length > 0) && (
            <form
              className="stack"
              onSubmit={(ev) => {
                ev.preventDefault()
                reset()
                ask(q.trim())
              }}
            >
              <div className="rf-search">
                <input
                  type="search"
                  aria-label={mirror ? '问当时的记录' : '找回原句'}
                  placeholder={mirror ? '我上周怎么记的样本量？' : '试试“上周 样本量”'}
                  autoComplete="off"
                  value={q}
                  maxLength={120}
                  onChange={(ev) => {
                    find(ev.target.value)
                    reset()
                  }}
                />
                <button className="primary" disabled={!q.trim()}>
                  {mirror ? '查原句' : '查找'}
                </button>
              </div>
              <details className="rf-filter">
                <summary>
                  {course || from || until || (!mirror && (category || movies))
                    ? '已限定范围 · 调整筛选'
                    : '限定课程、日期' + (mirror ? '' : '和类型')}
                </summary>
                <div className="rf-options">
                  <label className="field">
                    课程包含
                    <input
                      type="text"
                      maxLength={48}
                      value={course}
                      onChange={(e) => {
                        setCourse(e.target.value)
                        reset()
                      }}
                    />
                  </label>
                  {!mirror && (
                    <label className="field">
                      资料类型
                      <select
                        value={category}
                        onChange={(e) => {
                          type(e.target.value)
                          reset()
                        }}
                      >
                        {['', '文字', '图片', 'PDF', '录音', '长文', '视频'].map((s) => (
                          <option value={s} key={s}>
                            {s || '所有类型'}
                          </option>
                        ))}
                      </select>
                    </label>
                  )}
                  <label className="field">
                    从哪天起
                    <input
                      type="date"
                      value={from}
                      onChange={(ev) => {
                        start(ev.target.value)
                        reset()
                      }}
                    />
                  </label>
                  <label className="field">
                    到哪天止
                    <input
                      type="date"
                      value={until}
                      onChange={(ev) => {
                        end(ev.target.value)
                        reset()
                      }}
                    />
                  </label>
                </div>
                {!mirror && (
                  <label className="rf-pick">
                    <input
                      type="checkbox"
                      checked={movies}
                      onChange={(ev) => {
                        captions(ev.target.checked)
                        reset()
                      }}
                    />{' '}
                    本次也查本机字幕
                  </label>
                )}
                <small>
                  按资料创建日、长文版本日或视频更新日。输入“上周”等时间词时会取两者交集。
                </small>
              </details>
            </form>
          )}
          {!mirror && (
            <PictureRecall
              course={course}
              category={category}
              from={pictureDates.from}
              until={pictureDates.until}
            />
          )}
          {!mirror && !question && (
            <div className="rf-lead">
              <Quote />
              <div>
                <h3>从还记得的几个字开始</h3>
                <p>
                  可查题名、正文、笔记、录音标记和已解除保密的长文。字幕需单独勾选。保密、归档、待核查和未交练习不参与。
                </p>
                <div className="row">
                  <button className="link" onClick={() => openFile()}>
                    导入讲义
                  </button>
                  <button className="link" onClick={() => go('volumes')}>
                    打开长文书架
                  </button>
                  <button className="link" onClick={() => go('films')}>
                    打开网课
                  </button>
                </div>
              </div>
            </div>
          )}
          {question && (
            <div aria-live="polite" className="stack">
              {dates.time && (
                <small>
                  按“{dates.time}”筛选　{day(dates.from)} 至 {day(dates.until - 1)}
                </small>
              )}
              {!results.length ? (
                <Banner>
                  {dates.from >= dates.until
                    ? '日期没有交集，请调整范围。'
                    : !mirror && category === '视频' && !movies
                      ? '在筛选中勾选本次也查本机字幕。'
                      : !terms(dates.term).words.length
                        ? '请补上一个具体的关键词。'
                        : mirror
                          ? '授权范围内没有找到相关原句。试试记录里的词，或核对日期与授权。'
                          : '未找到。可以缩短关键词，或检查资料是否保密、仍在草稿中。'}
                </Banner>
              ) : (
                <>
                  <div className="rf-summary">
                    <h2>
                      {mirror ? '根据当时记录' : '定位到'} · {groups.length} 处
                    </h2>
                    <small>
                      本机关键词匹配 · {mirror ? '仅摘录，不代本人表态' : '相同原句折叠显示'} · 最多
                      80 条
                    </small>
                  </div>
                  {diff.length > 0 && (
                    <aside className="rf-alert">
                      <b>数字有差异，先核对日期、单位和口径</b>
                      {diff.slice(0, 4).map((set) => (
                        <p key={findKey(set[0])}>
                          {set
                            .slice(0, 4)
                            .map((t) => day(t.at) + '　' + t.text)
                            .join('\n')}
                        </p>
                      ))}
                    </aside>
                  )}
                  {groups.map((group) => (
                    <article className="rf-result" key={findKey(group[0])}>
                      <blockquote>{group[0].text}</blockquote>
                      {group.length > 1 && (
                        <small>同句共 {group.length} 处 · 引用前分别核对来源</small>
                      )}
                      {group.map((t) => {
                        const key = findKey(t)
                        return (
                          <div key={key} className="rf-grant">
                            <button
                              className="rf-line"
                              onClick={() => (t.kind === '资料' ? show(key) : jump(t))}
                            >
                              <span>
                                {t.title}
                                <small>{where(t)}</small>
                              </span>
                              <ArrowRight />
                            </button>
                            {mirror && (
                              <button
                                className="outline"
                                aria-pressed={chosen.includes(key)}
                                disabled={chosen.length >= 16 && !chosen.includes(key)}
                                onClick={() =>
                                  pick(
                                    chosen.includes(key)
                                      ? chosen.filter((k) => k !== key)
                                      : [...chosen, key],
                                  )
                                }
                              >
                                {chosen.includes(key) ? (
                                  <>
                                    <Check />
                                    已选
                                  </>
                                ) : (
                                  '摘录'
                                )}
                              </button>
                            )}
                          </div>
                        )
                      })}
                    </article>
                  ))}
                </>
              )}
            </div>
          )}
          {mirror && picks.length > 0 && (
            <button className="primary rf-export" onClick={() => view(digest(lib, picks))}>
              预览摘录 · {picks.length} 句
            </button>
          )}
        </>
      )}
      {selection && (
        <Permit
          e={selection}
          close={(saved) => {
            open('')
            if (saved) {
              manage(false)
              sort('')
              reset()
            }
          }}
        />
      )}
      {h && original && (
        <Modal title="定位原句" onClose={() => show('')}>
          <div className="stack">
            <b>{h.title}</b>
            <small>{where(h)}</small>
            {list.length && !mirror ? (
              list.slice(Math.max(0, h.index - 1), h.index + 2).map((line) => (
                <p key={line.id}>
                  {line.id}　
                  {line.id === 'S' + (h.index + 1) ? <mark>{line.text}</mark> : line.text}
                </p>
              ))
            ) : (
              <p>{h.text}</p>
            )}
            <button className="primary" onClick={() => jump(h)}>
              打开本人原件
            </button>
          </div>
        </Modal>
      )}
      {preview && (
        <Modal title="预览本人摘录" onClose={() => view('')}>
          <div className="stack">
            <p style={{ whiteSpace: 'pre-wrap' }}>{preview}</p>
            <small>将保存未加密的文本。撤回只影响后续查询，已导出副本无法收回。</small>
            <button className="primary" onClick={output}>
              核对授权并导出 TXT
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
