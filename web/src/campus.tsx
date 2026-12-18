import { useState, useEffect, useRef } from 'react'
import {
  ArrowRight,
  ArrowUpRight,
  ChevronRight,
  Clock3,
  BookOpen,
  Timer,
  Check,
  RotateCcw,
  FilePenLine,
} from 'lucide-react'
import { useApp, Banner } from './ui.tsx'
import { day, addDays, stamp, type Entry } from './model.ts'
import {
  catalog,
  searchLessons,
  scopeQuestion,
  nearby,
  bookBy,
  topicBy,
  ownerOf,
  orderIn,
  countOf,
  type Course,
  type Topic,
} from './catalog.ts'
import { Plot, Glyph } from './visuals.tsx'
import { normalize, observe } from './experiment.ts'
import {
  reminder,
  touch,
  attach,
  finish,
  practice,
  compatible,
  recalls,
  wrong,
  correct,
  expired,
  previous,
  journalOf,
  type Study,
  type Session,
} from './study.ts'

export function useStudy() {
  const { lib, go, save, notice, today } = useApp()
  const s = lib.study
  const change = (fn: (s: Study) => Study) => save((d) => ({ ...d, study: fn(d.study) }))
  async function launch(make: (s: Study) => Session) {
    if (s.session) {
      go('solve')
      return
    }
    if (await change((current) => attach(current, make(current)))) go('solve')
  }
  async function enter(t: Topic, values?: number[], step?: number) {
    if (
      await change((old) =>
        touch(old, t, { ...(step !== undefined ? { step } : {}), ...(values ? { values } : {}) }),
      )
    )
      go('learn/' + t.id)
  }
  function start(t: Topic, transfer = false) {
    return launch((old) => practice(old, t, transfer, day()))
  }
  return { s, change, launch, enter, start, go, today, notice }
}
export function AutoFinish() {
  const { s, change, go, notice } = useStudy()
  const { route } = useApp()
  const x = s.session
  const saving = useRef(false)
  useEffect(() => {
    if (!x?.until || !compatible(x)) return
    let stopped = false
    const submit = async () => {
      if (stopped || saving.current || !expired(x)) return
      saving.current = true
      let done = false
      const ok = await change((old) => {
        if (old.session?.id !== x.id) return old
        done = true
        const at = old.session.until
        return finish(old, x.id, day(at), at)
      })
      saving.current = false
      if (ok && done) {
        notice('时间到，已按最后保存的选项交卷。')
        if (route === 'solve' && location.hash === '#/solve') go('result/' + x.id)
      }
    }
    void submit()
    const timer = window.setInterval(submit, 600)
    document.addEventListener('visibilitychange', submit)
    return () => {
      stopped = true
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', submit)
    }
  }, [x?.id, x?.until, route])
  return null
}
export function SearchCourses({ value, close }: { value: string; close?: () => void }) {
  const { go, enter } = useStudy()
  const results = searchLessons(value)
  const exams = /模拟卷|期[中末]|考试|练习|错题|考前/.test(value)
  const books = catalog.filter((c) => !results.length || results.some((r) => r.c.id === c.id))
  const goBook = (id: string) => {
    close?.()
    go((exams ? 'exam/' : 'course/') + id)
  }
  return (
    <section className="findbooks">
      <strong>
        {exams ? '考前练习' : '公共课程'}
        <small> · 只查内置内容</small>
      </strong>
      {scopeQuestion(value) && (
        <Banner>目前无法确认本班考试范围。请向任课老师核对，以下仅为通用课程。</Banner>
      )}
      {(!value.trim() || exams || value.trim() === results[0]?.c.name) && (
        <div className="booktags">
          {books.map((b) => (
            <button key={b.id} onClick={() => goBook(b.id)}>
              {b.name}
              {exams ? ' · 选范围' : ''}
            </button>
          ))}
        </div>
      )}
      {results.slice(0, 8).map(({ t, c }) => (
        <button
          key={t.id}
          className="match"
          onClick={() => {
            close?.()
            void enter(t)
          }}
        >
          <Glyph id={c.id} />
          <span>
            <b>{t.title}</b>
            <small>
              {c.name} · 第 {orderIn(c, t)} 节 · {t.minutes} 分钟
            </small>
          </span>
          <ArrowUpRight />
        </button>
      ))}
      {!!value.trim() && !results.length && !exams && (
        <p>内置课程里还没找到。可以试试“导数”“方程组”或“线程”。</p>
      )}
    </section>
  )
}
export function Match({
  entry: e,
  open,
  more = false,
}: {
  entry: Entry
  open: () => Promise<boolean>
  more?: boolean
}) {
  const { enter, go, s, start } = useStudy()
  const [show, reveal] = useState(false)
  const m = nearby(e.prompt, e.text)
  if (!m) return null
  const { t, c } = m
  return (
    <div className="matchstudy">
      <button
        className="match"
        aria-expanded={show}
        onClick={async () => {
          if (show || (await open())) reveal(!show)
        }}
      >
        <Glyph id={c.id} />
        <span>
          <small>相关短课 · 本机匹配 · {c.name}</small>
          <b>{t.title}</b>
        </span>
        <span className="lineact">{show ? '收起' : '分步看'}</span>
      </button>
      {scopeQuestion(e.prompt) && <p>目前无法确认本班是否考查这个知识点。这里是通用讲解。</p>}
      {(show || more) && (
        <>
          <ol>
            {t.steps.map((p) => (
              <li key={p}>{p}</li>
            ))}
          </ol>
          <small>自编讲义 {c.edition} · 待学科复核 · 未发送资料</small>
          <div className="row wrap">
            <button
              className="soft"
              onClick={async () => {
                if (!more || (await open())) void enter(t, undefined, 0)
              }}
            >
              动手试一试
            </button>
            <button
              className="outline"
              onClick={async () => {
                if (!more || (await open())) void start(t)
              }}
            >
              {s.session ? '继续未交练习' : '做一道配套题'}
            </button>
            <button className="link" onClick={() => go('course/' + c.id)}>
              依据与范围
            </button>
          </div>
        </>
      )}
    </div>
  )
}
export function CourseRow({ c, detail = false }: { c: Course; detail?: boolean }) {
  const { s, go } = useStudy()
  const done = c.lessons.filter((t) =>
    s.records.some((r) => r.topic === t.id && r.chosen >= 0),
  ).length
  return (
    <button className="course-line" onClick={() => go('course/' + c.id)}>
      <Glyph id={c.id} />
      <span className="linecopy">
        <strong>
          {c.name}
          {s.joined.includes(c.id) && <Check className="enrolled" aria-label="已加入" />}
        </strong>
        <small>
          {detail
            ? c.intro
            : done
              ? '已练 ' + done + ' / ' + c.lessons.length + ' 节'
              : c.lessons[0].title}
        </small>
        {detail && (
          <small>
            {c.lessons.length} 节 · {countOf(c)} 道题 · {c.level}
          </small>
        )}
      </span>
      <ChevronRight />
    </button>
  )
}
export function CoursePanel() {
  const { go, s } = useStudy()
  return (
    <section className="sheet catalog-panel">
      <div className="sectionhead">
        <h2>公共课程</h2>
        <button className="link" onClick={() => go('courses')}>
          全部 <ChevronRight />
        </button>
      </div>
      {catalog
        .slice()
        .sort((a, b) => Number(s.joined.includes(b.id)) - Number(s.joined.includes(a.id)))
        .map((c) => (
          <CourseRow key={c.id} c={c} />
        ))}
    </section>
  )
}
export function Feature() {
  const { s, enter, today } = useStudy()
  const old = previous(s)
  const first = topicBy(old?.topic || '') ?? catalog[0].lessons[0]
  const [selected, pick] = useState(first.id)
  const t = topicBy(selected) ?? first,
    c = ownerOf(t.id)
  const j = journalOf(s, t)
  const [v, update] = useState(() => normalize(t.id, j.values))
  const initial = useRef(v)
  function switchBook(id: string) {
    const book = bookBy(id)!
    const topic =
      book.lessons.find(
        (u) => u.id === s.journals.find((j) => book.lessons.some((x) => x.id === j.topic))?.topic,
      ) ?? book.lessons[0]
    pick(topic.id)
    initial.current = normalize(topic.id, journalOf(s, topic).values)
    update(initial.current)
  }
  const linear = t.id === 'lin1'
  const avoidSpoiler = recalls(s, today).length > 0 || s.session?.mode === 'recall'
  const demo = observe(t.id, v)
  if (avoidSpoiler)
    return (
      <div className="feature">
        <CourseReview full />
      </div>
    )
  return (
    <div className="feature">
      <div className="switchbook" aria-label="选择课程">
        {catalog.map((book) => (
          <button key={book.id} aria-pressed={c.id === book.id} onClick={() => switchBook(book.id)}>
            {book.name}
          </button>
        ))}
      </div>
      <section className="chalk spotlight">
        <div className="questioncopy">
          <span className="eyeline">
            <BookOpen /> {c.name} · {orderIn(c, t)} <i /> {t.minutes} 分钟
          </span>
          <h2>
            {t.title}
            {/[吗解]$/.test(t.title) ? '？' : ''}
          </h2>
          <p>{linear ? '换个条件，交点还在吗？' : t.objective}</p>
          <button
            className="primary lime"
            onClick={() => enter(t, v, initial.current !== v ? 0 : undefined)}
          >
            {j.updated ? '继续学习' : '开始这一课'} <ArrowRight />
          </button>
        </div>
        <div className="previewlab">
          <Plot id={t.id} values={v} front />
          {linear ? (
            <div className="preset" aria-label="改变第二个方程">
              {[
                [2, 3],
                [1, 3],
                [1, 2],
              ].map(([a, b], i) => (
                <button
                  key={i}
                  aria-pressed={v[0] === a && v[1] === b}
                  onClick={() => update([a, b])}
                >
                  {['相交', '平行', '重合'][i]}
                </button>
              ))}
            </div>
          ) : (
            <strong>{demo.headline}</strong>
          )}
          <span className="sr-course" aria-live="polite">
            {demo.text}
          </span>
        </div>
      </section>
    </div>
  )
}
export function Pending() {
  const { s, go } = useStudy()
  if (!s.session) return null
  const x = s.session
  return (
    <button className="queueitem pendingone" onClick={() => go('solve')}>
      <Timer />
      <span>
        <b>继续未交练习 · {x.title}</b>
        <small>
          {x.answers.filter((n) => n !== -1).length} / {x.ids.length} 已答
          {x.until ? ' · 截止 ' + stamp(x.until) : ' · 自动存到本机'}
        </small>
      </span>
      <ArrowRight />
    </button>
  )
}
export function Reminder({ t }: { t: Topic }) {
  const { s, change, today, notice } = useStudy()
  const pref = s.reminders.find((x) => x.topic === t.id)
  const on = pref?.after
  async function plan(when?: string | null) {
    if (await change((old) => reminder(old, t.id, when)))
      notice(
        when === null
          ? '已停用本节提醒，答卷已保留'
          : when
            ? '本节最早会在 ' + when + ' 再出现'
            : '恢复本节隔日复测建议',
      )
  }
  return (
    <details className="reminder">
      <summary>
        本节复测 ·{' '}
        {s.left.includes(ownerOf(t.id).id)
          ? '课程已退出'
          : on === null
            ? '已暂停'
            : on && on > today
              ? on + ' 起'
              : '隔日建议'}
      </summary>
      <p>仅在应用内提示。查过本节或依据待补时，可以换一天再试。退出课程后需重新加入。</p>
      <div className="row wrap">
        {on !== null && (
          <>
            <button className="soft" onClick={() => plan(addDays(today, 2))}>
              推迟到后天
            </button>
            <button className="link" onClick={() => plan(null)}>
              暂停本节
            </button>
          </>
        )}
        {pref && (
          <button className="outline" onClick={() => plan()}>
            恢复隔日建议
          </button>
        )}
      </div>
    </details>
  )
}
export function CourseReview({ full = false }: { full?: boolean }) {
  const { s, start, go, today } = useStudy()
  const due = recalls(s, today)
  const failed = wrong(s)
  if (!full && !due.length && !failed.length) return null
  const latest = s.records[0]
  if (full && !latest && !s.session)
    return (
      <section className="sheet">
        <div className="sectionhead">
          <h2>课程练习</h2>
          <button className="soft" onClick={() => go('courses')}>
            选一门课
          </button>
        </div>
        <p>先做一道题。第二天，这里会留一道不同情境的题给你。</p>
      </section>
    )
  return (
    <section className="sheet course-review">
      <div className="sectionhead">
        <h2>课程复习</h2>
        <button className="link" onClick={() => go('history')}>
          答卷与错题 <ChevronRight />
        </button>
      </div>
      {full && <Pending />}
      {due.slice(0, full ? 20 : 2).map((t) => (
        <div key={t.id}>
          <button className="queueitem" onClick={() => start(t, true)}>
            <RotateCcw />
            <span>
              <b>{t.title}</b>
              <small>换一个情境，先不看旧答案</small>
            </span>
            <span className="lineact">{s.session ? '先交卷' : '隔日复测'}</span>
          </button>
          <Reminder t={t} />
        </div>
      ))}
      {failed.length > 0 && (
        <button className="queueitem" onClick={() => go('history/wrong')}>
          <FilePenLine />
          <span>
            <b>错题本 · {failed.length} 题</b>
            <small>看错因、回讲义，或重新练习</small>
          </span>
          <ChevronRight />
        </button>
      )}
      {full && latest && !due.length && <p>今天没有到期的换题复测。查看讲义和作答会分开记录。</p>}
    </section>
  )
}
export function Timeline({ take = 6 }: { take?: number }) {
  const { s, go } = useStudy()
  const groups = new Map<string, typeof s.records>()
  for (const a of s.records) {
    const rows = groups.get(a.batch) ?? []
    if (!rows.length && groups.size >= take) continue
    rows.push(a)
    groups.set(a.batch, rows)
  }
  return (
    <>
      {Array.from(groups, ([id, rows]) => {
        const a = rows[0],
          t = topicBy(a.topic)
        const right = rows.filter(correct).length
        return (
          <button key={id} className="queueitem" onClick={() => go('result/' + id)}>
            <Clock3 />
            <span>
              <b>
                {t ? ownerOf(t.id).name : '历史记录'} ·{' '}
                {rows.length > 1 ? '组卷练习' : (t?.title ?? '旧版题目')}
              </b>
              <small>
                {stamp(a.at)} · {rows.filter((x) => x.help).length ? '用过提示' : '未用提示'}
              </small>
            </span>
            <span className="lineact">
              答对 {right}/{rows.length}
            </span>
          </button>
        )
      })}
    </>
  )
}
