import { Handout } from './source-hub.tsx'
import { useEffect, useRef, useState } from 'react'
import {
  ArrowLeft,
  ArrowRight,
  Search,
  Star,
  BookOpen,
  ChevronRight,
  ExternalLink,
  FileCheck,
  Printer,
  Trash2,
  Download,
  Check,
} from 'lucide-react'
import { Title, useApp, download, Banner, usePrevent } from './ui.tsx'
import { initial, stamp } from './model.ts'
import { LibraryNav, useShelf } from './bookmarks.tsx'
import {
  categoryOf,
  matching,
  consult,
  units,
  allUnits,
  subjects,
  sections,
  mistakes,
  paperFor,
  putPaper,
  removePaper,
  parentOf,
  subjectOf,
  chapterId,
  graded,
  numberValue,
  finish,
  reviewText,
  edition,
  type Subject,
  type Unit,
  type Paper,
  type Marker,
  type Hand,
} from './hand.ts'
const no = (i: number) => ('0' + (i + 1)).slice(-2)
const guide = ['要点', '公式与成立条件', '例题推演', '常见误区']
const methods = (u: Unit) => [u.idea, u.rule, u.example, u.trap]
function SourceList({ b }: { b: Subject }) {
  return (
    <details className="reading-links">
      <summary>外部原文与覆盖范围 · {b.ref.length} 条</summary>
      <p>{b.range}</p>
      <small>外链 · 2026-12-19 核对入口。未缓存第三方全文，课程权限与后续费用须到站外核对。</small>
      {b.ref.map((x) => (
        <a key={x.url} target="_blank" rel="noreferrer noopener" href={x.url}>
          <ExternalLink />
          {x.title} · {x.type} · {x.check}
        </a>
      ))}
    </details>
  )
}

function Range({ b, mode, chapters }: { b: Subject; mode: 'middle' | 'final'; chapters: Unit[] }) {
  const { openPaper } = useShelf()
  const [selected, pick] = useState(() =>
    chapters
      .slice(0, mode === 'middle' ? Math.ceil(chapters.length / 2) : chapters.length)
      .map((c) => c.id),
  )
  const preview = selected.length ? paperFor(b, mode, selected) : null
  return (
    <div className="range-picker">
      <div className="spread">
        <p>
          {mode === 'middle' ? '默认选当前列表的前半。' : '默认选当前列表全部。'}
          请按老师通知调整范围。
        </p>
        <button
          className="link"
          onClick={() => pick(selected.length === chapters.length ? [] : chapters.map((c) => c.id))}
        >
          {selected.length === chapters.length ? '全不选' : '全选'}
        </button>
      </div>
      <div className="toolstrip">
        {chapters.map((u) => (
          <button
            key={u.id}
            aria-pressed={selected.includes(u.id)}
            onClick={() =>
              pick(
                selected.includes(u.id)
                  ? selected.filter((id) => id !== u.id)
                  : [...selected, u.id],
              )
            }
          >
            {u.topic}
          </button>
        ))}
      </div>
      <div className="spread">
        <small>
          {selected.length} 章 · {preview?.rows.length ?? 0} 题 · 交卷后看解析
        </small>
        <button
          className="primary"
          disabled={!preview}
          onClick={() => preview && openPaper(preview)}
        >
          开始{b.name}
          {mode === 'middle' ? '期中' : '期末'}模拟
        </button>
      </div>
    </div>
  )
}

function Section({
  b,
  chapters,
  category,
}: {
  b: Subject
  chapters: Unit[]
  category: Hand['category']
}) {
  const { h, go, openPaper } = useShelf()
  const wrong = mistakes(h, b.id)
  const { lib } = useApp()
  const target =
    category === '我的标注'
      ? chapters.filter((u) => h.marks.some((m) => m.unit === u.id && (m.star || m.text.trim())))
      : chapters
  if (!target.length) return null
  const exam = category === '期中模拟' || category === '期末模拟'
  return (
    <section className={'subject-sheets subject-' + b.id}>
      <header>
        <div>
          <small>自编全文　·　离线可读</small>
          <h2>{b.name}</h2>
        </div>
        <small>
          {target.length} 章 · {target.length * 3} 题
        </small>
      </header>
      <SourceList b={b} />
      {exam ? (
        <Range b={b} mode={category === '期中模拟' ? 'middle' : 'final'} chapters={target} />
      ) : (
        <>
          {b.sections.map((sec, i) => {
            const start = b.sections.slice(0, i).reduce((n, x) => n + x.size, 0)
            const rows = b.chapters.slice(start, start + sec.size).filter((c) => target.includes(c))
            if (!rows.length) return null
            return (
              <div className="chapter-section" key={sec.title}>
                <h3>{sec.title}</h3>
                {rows.map((c) => {
                  const n = b.chapters.indexOf(c)
                  const m = h.marks.find((x) => x.unit === c.id)
                  const count = lib.hand.papers.filter(
                    (x) => x.finished && x.rows.some((r) => chapterId(r.id) === c.id),
                  ).length
                  const tip =
                    category === '公式与方法'
                      ? c.rule
                      : category === '复习提纲'
                        ? c.idea + '　易错 · ' + c.trap
                        : category === '我的标注'
                          ? m?.text
                          : ''
                  return (
                    <button
                      className="chapter-link"
                      key={c.id}
                      onClick={() => go('reader/' + c.id)}
                    >
                      <span className="line-no">{no(n)}</span>
                      <span>
                        <b>
                          {c.topic} {m?.star && '★'}
                        </b>
                        {tip ? <p>{tip}</p> : count > 0 ? <small>已作答 {count} 份</small> : null}
                      </span>
                      <ChevronRight />
                    </button>
                  )
                })}
              </div>
            )
          })}
        </>
      )}
      {wrong.length > 0 && (
        <button
          className="link"
          onClick={() =>
            openPaper(
              paperFor(
                b,
                'mistake',
                b.chapters.map((c) => c.id),
                wrong,
              ),
            )
          }
        >
          只练这门课的错题 · {wrong.length} <ArrowRight />
        </button>
      )}
    </section>
  )
}
function Public() {
  const { h, change, go } = useShelf()
  const [q, search] = useState(h.query)
  const [subject, pick] = useState(h.subject)
  const [expanded, toggle] = useState(false)
  const [category, view] = useState(h.category)
  const groups = matching(q, subject)
  const onlyMine = category === '我的标注'
  const empty =
    !groups.length ||
    (onlyMine &&
      !groups.some((x) =>
        x.chapters.some((c) =>
          h.marks.some((m) => m.unit === c.id && (m.text.trim() || m.star || m.other?.length)),
        ),
      ))
  function apply(query = q, filter = subject, next = category) {
    if (filter !== subject) toggle(false)
    search(query)
    pick(filter)
    view(next)
    void change((old) => ({ ...old, query, subject: filter, category: next }))
  }
  useEffect(() => {
    const p = Number(sessionStorage.getItem('handbook.offset') || 0)
    const t = requestAnimationFrame(() => {
      if (p > 0) window.scrollTo({ top: p, behavior: 'instant' })
    })
    function keep() {
      sessionStorage.setItem('handbook.offset', String(scrollY))
    }
    window.addEventListener('scroll', keep)
    return () => {
      cancelAnimationFrame(t)
      window.removeEventListener('scroll', keep)
    }
  }, [])
  return (
    <section className="open-shelf">
      <Title title="资料库" subtitle="自编复习资料 · 无需上传和登录" back="today">
        <button className="outline" onClick={() => go('courses')}>
          <BookOpen />
          互动短课
        </button>
      </Title>
      <LibraryNav />
      <button className="link" onClick={() => go('sources')}>
        <Search />
        跨库找资料 · 校内与外部入口
      </button>
      <div className="catalogue">
        <aside>
          <label className="book-search">
            <Search />
            <input
              type="search"
              value={q}
              maxLength={80}
              onChange={(e) => apply(e.target.value, subject, categoryOf(e.target.value, category))}
              placeholder="找讲义、公式和练习"
              aria-label="搜索公共资料"
            />
          </label>
          <div className="compact-subjects">
            <b>{subjectOf(subject)?.name ?? '全部学科'}</b>
            <button className="link" aria-expanded={expanded} onClick={() => toggle(!expanded)}>
              {expanded ? '收起学科' : '展开 ' + subjects.length + ' 个学科'}
            </button>
          </div>
          <div className={'subject-filter' + (expanded ? ' expanded' : '')}>
            <button aria-pressed={!subject} onClick={() => apply(q, '')}>
              全部学科 <span>{allUnits.length}</span>
            </button>
            {subjects.map((b) => (
              <button key={b.id} aria-pressed={subject === b.id} onClick={() => apply(q, b.id)}>
                {b.name}
                <span>{b.chapters.length}</span>
              </button>
            ))}
          </div>
          <small className="folio-note">
            本地免费阅读。短讲、方法卡和模拟题待教师复核，未含整本教材、真实考卷和本校通知。模拟与章节练习共用题库。
          </small>
        </aside>
        <div>
          <div className="toolstrip tab-rail">
            {sections.map((c) => (
              <button key={c} aria-pressed={c === category} onClick={() => apply(q, subject, c)}>
                {c}
              </button>
            ))}
          </div>
          {!empty && (
            <div className="reading-grid">
              {groups.map((g) => (
                <Section key={g.b.id + category + q} {...g} category={category} />
              ))}
            </div>
          )}
          {empty && (
            <div className="absent">
              <h2>{onlyMine ? '这里收好你的星标和页边笔记' : '没有找到对应专题'}</h2>
              <p>
                {onlyMine
                  ? '在讲义里点“收藏这一章”或写一句笔记，再回这里找。'
                  : '试试“导数”“实验”或“写作”。已选的学科也会限制范围。'}
              </p>
              <button className="outline" onClick={() => apply('', '', '讲义')}>
                查看全部讲义
              </button>
            </div>
          )}
        </div>
      </div>
    </section>
  )
}

function Read({ u, b }: { u: Unit; b: Subject }) {
  const { go, change, h, openPaper } = useShelf()
  const { lib, add, notice, block } = useApp()
  const [m, set] = useState<Marker>(
    () =>
      h.marks.find((x) => x.unit === u.id) ?? {
        unit: u.id,
        where: 0,
        at: 0,
        text: '',
        star: false,
      },
  )
  const last = useRef(m)
  const [status, say] = useState('')
  const fail = useRef(false)
  const [ask, edit] = useState('')
  const i = b.chapters.indexOf(u)
  const pending = h.papers.find((x) => !x.finished && x.rows.some((r) => chapterId(r.id) === u.id))
  usePrevent(status === '未保存' || ask.trim() ? '有笔记或提问尚未保存，确定离开？' : '')
  const put = (v: Partial<Marker>, first = false) => {
    const now = { ...last.current, ...v, at: Date.now() }
    last.current = now
    set(now)
    say('保存中…')
    void change((s) => {
      if (fail.current) throw Error('写入失败，请先保留这份笔记。')
      const current = first ? consult(s, u.id) : s
      return {
        ...current,
        cleared: current.cleared?.filter((x) => x !== u.id),
        marks: [now, ...s.marks.filter((x) => x.unit !== now.unit)],
      }
    }).then((ok) => {
      if (!ok) {
        fail.current = true
        say('未保存')
      } else if (last.current === now) say('已存本机')
    })
  }
  useEffect(() => {
    put({}, true)
    if (m.where > 0)
      requestAnimationFrame(() =>
        document.getElementById('paragraph-' + m.where)?.scrollIntoView({ block: 'start' }),
      )
  }, [])
  async function capture() {
    const text = methods(u)[m.where],
      prompt = ask.trim() || '怎样理解「' + u.topic + '」的' + guide[m.where] + '？'
    const prev = lib.entries.find(
      (x) =>
        x.prompt === prompt && x.text === text && x.course === b.name && !x.local && !x.archived,
    )
    if (prev) {
      edit('')
      block('')
      go('item/' + prev.id)
      return
    }
    const e = initial(prompt, {
      text,
      course: b.name,
      sourceName: '拾问 · ' + edition + ' / ' + u.topic + ' / ' + guide[m.where],
    })
    if (await add([e])) {
      edit('')
      block('')
      notice('已将所选一段存到个人资料库')
      go('item/' + e.id)
    }
  }
  return (
    <div className="reading-station">
      <Title
        title={u.topic}
        subtitle={b.name + ' · 第 ' + (i + 1) + ' 章 / ' + b.chapters.length}
        back="resources"
      >
        <button className="outline" aria-pressed={m.star} onClick={() => put({ star: !m.star })}>
          <Star />
          {m.star ? '取消本章收藏' : '收藏这一章'}
        </button>
      </Title>
      {pending && (
        <Banner>
          正在答卷中查阅 · 本章相关题目会标记为借助讲义。
          <button className="link" onClick={() => go('paper/' + pending.id)}>
            返回未交答卷
          </button>
        </Banner>
      )}
      <div className="page-spread">
        <article className="chapter-copy">
          <div className="spread">
            <small>拾问　自编讲义 · {edition}</small>
            <small>点一段，留下问题</small>
          </div>
          {methods(u).map((s, k) => (
            <button
              id={'paragraph-' + k}
              key={k}
              className="paragraph"
              aria-pressed={m.where === k}
              onClick={() => put({ where: k })}
            >
              <b>{guide[k]}</b>
              <span>{s}</span>
            </button>
          ))}
          <div className="spread">
            <button
              className="link"
              disabled={!i}
              onClick={() => go('reader/' + b.chapters[i - 1].id)}
            >
              <ArrowLeft />
              上一章
            </button>
            <button className="primary" onClick={() => openPaper(paperFor(b, 'drill', [u.id]))}>
              做这章的 3 道题 <ArrowRight />
            </button>
            <button
              className="link"
              disabled={i === b.chapters.length - 1}
              onClick={() => go('reader/' + b.chapters[i + 1].id)}
            >
              下一章
              <ArrowRight />
            </button>
          </div>
          <Handout u={u} />
          {u.id === 'rprob5' && (
            <button className="link" onClick={() => go('labs')}>
              去做双时段观察
            </button>
          )}
          <SourceList b={b} />
        </article>
        <aside className="pagemargin">
          <div className="spread">
            <h2>页边笔记</h2>
            <small role="status">{status}</small>
          </div>
          <textarea
            aria-label="本章笔记"
            rows={4}
            value={m.text}
            maxLength={4000}
            placeholder="用自己的话解释一遍…"
            onChange={(e) => put({ text: e.target.value })}
          />
          {m.other?.map((text, i) => (
            <details key={text} className="reading-links">
              <summary>备份里的另一份笔记 · {i + 1}</summary>
              <p>{text}</p>
              <button
                className="link"
                onClick={() =>
                  put({
                    text,
                    other: [m.text, ...(m.other ?? []).filter((x) => x !== text)].filter(Boolean),
                  })
                }
              >
                和当前笔记互换
              </button>
            </details>
          ))}
          <button
            className="link"
            onClick={async () => {
              if (!confirm('清除本章的页边笔记、恢复副本、收藏和阅读位置？不影响答卷与独立疑问。'))
                return
              if (
                await change((s) => ({
                  ...s,
                  marks: s.marks.filter((x) => x.unit !== u.id),
                  cleared: [...new Set([...(s.cleared ?? []), u.id])],
                  last: s.last === u.id ? '' : s.last,
                }))
              )
                go('resources')
            }}
          >
            清除本章记录
          </button>
          <label className="labtext">
            就这段提问 · {guide[m.where]}
            <blockquote>{methods(u)[m.where]}</blockquote>
            <input
              aria-label="围绕所选段落提问"
              value={ask}
              maxLength={360}
              onChange={(e) => edit(e.target.value)}
              placeholder="想问什么？"
            />
          </label>
          <button className="outline" onClick={capture}>
            转成我的疑问
          </button>
          <small>只复制选中段落与问题。可继续制卡或请求讲解，不会自动发送给模型。</small>
        </aside>
      </div>
    </div>
  )
}

const statuses = { skip: '未填写', pass: '数值相符', retry: '再练一次', open: '等你核对' }
function Papers() {
  const { h, go, change } = useShelf()
  const [q, set] = useState('')
  return (
    <>
      <Title title="我的卷夹" subtitle="按上次改动排序。未交卷可以接着写。" back="resources" />
      <LibraryNav />
      <section className="shelf-lines">
        {h.papers.length > 5 && (
          <input
            placeholder="按课程筛选"
            aria-label="搜索答卷"
            value={q}
            onChange={(e) => set(e.target.value)}
          />
        )}
        {h.papers
          .filter((p) => p.name.includes(q.trim()))
          .map((p) => (
            <div key={p.id} className="labrow">
              <button onClick={() => go('paper/' + p.id)}>
                <b>{p.name}</b>
                <small>
                  {p.recovered && '恢复副本 · '}
                  {p.finished ? '已交卷 · 核对解析' : '未交卷'} · 已填{' '}
                  {p.rows.filter((x) => x.reply.trim()).length}/{p.rows.length} · {stamp(p.updated)}
                </small>
              </button>
              <button
                className="icon"
                aria-label={'删除答卷 ' + p.name}
                onClick={() => {
                  if (confirm('删除这份答卷及对应错题？旧备份不会自动恢复它。'))
                    void change((s) => removePaper(s, p.id))
                }}
              >
                <Trash2 />
              </button>
            </div>
          ))}
        {!h.papers.length && <p>到公共资料里选期中、期末模拟，或从一章讲义开始做题。</p>}
        <button className="link" onClick={() => go('resources')}>
          回公共资料 <ArrowRight />
        </button>
      </section>
    </>
  )
}
function SheetView({ initial: p0 }: { initial: Paper }) {
  const { go, change } = useShelf()
  const [p, set] = useState(p0)
  const active = useRef(p0)
  const [status, say] = useState('已存本机')
  const failure = useRef(false),
    revision = useRef(p0.updated)
  const done = !!p.finished
  const filled = p.rows.filter((r) => r.reply.trim()).length
  const b = subjectOf(p.book)
  usePrevent(status === '未保存' ? '答卷尚未保存。确定离开？' : '')
  async function update(next: Paper) {
    if (failure.current) return false
    const record = { ...next, updated: Math.max(Date.now(), active.current.updated + 1) }
    const handing = !active.current.finished && record.finished
    active.current = record
    if (!handing) set(record)
    say('保存中…')
    const ok = await change((s) => {
      const old = s.papers.find((x) => x.id === record.id)
      if (!old || old.updated !== revision.current || failure.current)
        throw Error('检测到另一窗口的更改，请先保留输入。')
      revision.current = record.updated
      return putPaper(s, record)
    })
    if (!ok) {
      failure.current = true
      say('未保存')
    } else if (active.current === record) {
      set(record)
      say('已存本机')
    }
    return ok
  }
  function row(index: number, patch: Partial<Paper['rows'][number]>) {
    const current = active.current
    if (current.finished && ('reply' in patch || 'help' in patch)) return
    return update({
      ...current,
      rows: current.rows.map((r, k) => (k === index ? { ...r, ...patch } : r)),
    })
  }
  async function handIn() {
    if (failure.current || active.current.finished || !filled) return
    if (
      filled < p.rows.length &&
      !confirm('还剩 ' + (p.rows.length - filled) + ' 题没写。交卷后保留空白，仍要提交？')
    )
      return
    if (await update(finish(active.current))) window.scrollTo(0, 0)
  }
  function turn(i: number) {
    if (active.current.finished) return
    void update({ ...active.current, index: i })
    document.querySelector('.student-answer')?.scrollIntoView({ block: 'start' })
  }
  const question = p.rows[p.index]
  const count = (v: string) => p.rows.filter((x) => graded(x) === v).length
  const checked = p.rows.filter((r) => !r.self && graded(r) === 'pass').length
  return (
    <section className="print-area">
      <Title
        title={p.name}
        subtitle={(done ? '已交卷' : '已填 ' + filled + ' / ' + p.rows.length) + ' · ' + status}
        back="papers"
      >
        {done ? (
          <div className="row wrap">
            <button className="outline" onClick={() => window.print()}>
              <Printer />
              打印
            </button>
            <button
              className="primary"
              onClick={() =>
                download(
                  new Blob([reviewText(p)], { type: 'text/plain;charset=utf-8' }),
                  '拾问-本人答卷.txt',
                )
              }
            >
              <Download />
              导出核对版
            </button>
          </div>
        ) : (
          <button className="outline" onClick={() => go('papers')}>
            稍后再做
          </button>
        )}
      </Title>
      {failure.current && (
        <Banner tone="bad">这次更改未存入本机。复制输入后重新打开，避免覆盖其他窗口。</Banner>
      )}
      {!done ? (
        <div className="exam-spread">
          <section className="student-answer">
            <div className="spread">
              <b>
                {no(p.index)} / {p.rows.length}
              </b>
              <small>{question.help ? '已借助讲义' : '先自己试一遍'}</small>
            </div>
            <h2>{question.prompt}</h2>
            <textarea
              key={p.index}
              aria-label="本题作答"
              rows={4}
              maxLength={1600}
              value={question.reply}
              placeholder="数值题按所问单位填数字，简答题写出依据。"
              onChange={(e) => row(p.index, { reply: e.target.value })}
            />
            <div className="spread">
              <button className="link" disabled={p.index === 0} onClick={() => turn(p.index - 1)}>
                <ArrowLeft />
                上一题
              </button>
              <button
                className="link"
                onClick={async () => {
                  if (await row(p.index, { help: true })) go('reader/' + chapterId(question.id))
                }}
              >
                查这章讲义
              </button>
              {p.index < p.rows.length - 1 ? (
                <button className="primary" onClick={() => turn(p.index + 1)}>
                  下一题 <ArrowRight />
                </button>
              ) : (
                <button
                  className="primary"
                  disabled={!filled || !!failure.current}
                  onClick={handIn}
                >
                  交卷看解析
                </button>
              )}
            </div>
          </section>
          <aside className="pagemargin">
            <h3>答题进度</h3>
            <div className="toolstrip">
              {p.rows.map((r, i) => (
                <button
                  key={r.id}
                  aria-pressed={i === p.index}
                  aria-label={'转到第' + (i + 1) + '题'}
                  onClick={() => turn(i)}
                >
                  {i + 1}
                  {r.reply.trim() && ' ✓'}
                </button>
              ))}
            </div>
            <small>在卷内查讲义会标记本章所有相关题目，计入借助资料。没有接入监考。</small>
            {p.index < p.rows.length - 1 && (
              <button className="outline" onClick={handIn} disabled={!filled || !!failure.current}>
                提前交卷
              </button>
            )}
          </aside>
        </div>
      ) : (
        <>
          <div className="answer-stats">
            <FileCheck />
            <span>数值相符 {checked}</span>
            <span>需重练 {count('retry')}</span>
            <span>待自评 {count('open')}</span>
            <span>未填 {count('skip')}</span>
            <span>自评通过 {p.rows.filter((r) => r.self === 'pass').length}</span>
          </div>
          <small>
            自编试题 · {p.edition} · {stamp(p.finished)}
            。仅比较纯数值或分数，条件与过程请按解析自查。
          </small>
          <div className="paper-grid">
            {p.rows.map((r, i) => {
              const grade = graded(r)
              const auto = numberValue(r.reply) !== null && numberValue(r.answer) !== null
              return (
                <article className="by-question" key={r.id}>
                  <div className="spread">
                    <b>
                      {no(i)}　{r.self === 'pass' ? '自评已理解' : statuses[grade]}
                    </b>
                    <small>{r.help ? '借助讲义' : '未从卷中求助'}</small>
                  </div>
                  <h3>{r.prompt}</h3>
                  <p className="submitted">我的作答　{r.reply || '未填'}</p>
                  <p>
                    <strong>参考</strong>　{r.answer}
                  </p>
                  <p>{r.why}</p>
                  {!auto && r.reply.trim() && (
                    <div className="toolstrip">
                      <button
                        aria-pressed={r.self === 'pass'}
                        onClick={() => row(i, { self: 'pass' })}
                      >
                        <Check /> 自评已理解
                      </button>
                      <button
                        aria-pressed={r.self === 'retry'}
                        onClick={() => row(i, { self: 'retry' })}
                      >
                        再练一次
                      </button>
                    </div>
                  )}
                  {b && p.edition === edition && (
                    <button className="link" onClick={() => go('reader/' + chapterId(r.id))}>
                      返回本章依据 <ChevronRight />
                    </button>
                  )}
                </article>
              )
            })}
          </div>
        </>
      )}
    </section>
  )
}
export default function Handbook() {
  const { id, route, lib } = useApp()
  const u = units.get(id),
    b = parentOf(id)
  const p = lib.hand.papers.find((x) => x.id === id)
  if (route === 'reader')
    return u && b ? <Read u={u} b={b} /> : <Title title="这个专题不在当前版本" back="resources" />
  if (route === 'paper')
    return p ? <SheetView initial={p} /> : <Title title="未找到这份答卷" back="papers" />
  if (route === 'papers') return <Papers />
  return <Public />
}
