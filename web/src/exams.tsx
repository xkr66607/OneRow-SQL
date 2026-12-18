import { useState, useRef, useEffect } from 'react'
import {
  ChevronRight,
  ChevronLeft,
  Lightbulb,
  AlarmClock,
  ArrowRight,
  Trash2,
  Check,
  Flag,
  BookOpen,
  RotateCcw,
} from 'lucide-react'
import { useApp, Title, Modal, Banner, Spinner } from './ui.tsx'
import { day, stamp, clock } from './model.ts'
import {
  catalog,
  topicBy,
  topicOf,
  ownerOf,
  problem,
  orderIn,
  scopeNotice,
  type Course,
  type Topic,
} from './catalog.ts'
import {
  reasoned,
  consult,
  wrong,
  recalls,
  paper,
  openSession,
  attach,
  correct,
  independent,
  eraseBatch,
  finish,
  compatible,
  expired,
  revise,
  reliable,
  type Form,
  type Result,
  type Session,
} from './study.ts'
import { MethodPicker } from './method-links.tsx'
import { Reminder, Pending, Timeline, useStudy } from './campus.tsx'

const forms: Record<Form, string> = {
  chapter: '章节练习',
  middle: '期中模拟',
  final: '期末模拟',
  wrong: '只练错题',
}
const modes = { practice: '课内练习', recall: '换题复测', exam: '组卷练习', wrong: '错题重练' }
export function Exam({ c, topic }: { c: Course; topic?: Topic }) {
  const { s, go, change, notice } = useStudy()
  const saved = s.scopes.find((x) => x.course === c.id)
  const all = c.lessons.map((t) => t.id)
  const [form, select] = useState<Form>(topic ? 'chapter' : 'final')
  const [version, variant] = useState<'A' | 'B'>('A')
  const [selection, choose] = useState<string[]>(
    topic ? [topic.id] : (saved?.topics.filter((id) => all.includes(id)) ?? all),
  )
  const [source, label] = useState(saved?.source || '')
  const [minutes, time] = useState(topic ? 0 : 15)
  const [amount, count] = useState(0)
  const [busy, wait] = useState(false)
  const test = form === 'middle' || form === 'final'
  const pool = paper(s, c, form, selection, version, 120)
  const target = amount || (minutes ? Math.max(1, Math.floor(minutes / 1.5)) : 10)
  const ids = pool.slice(0, target)
  const meta = c.lessons.map((t) => ({
    ...t,
    n: ids.filter((i) => topicOf(i)?.id === t.id).length,
  }))
  const coverage = meta.filter((t) => selection.includes(t.id) && t.n > 0).length
  const auto = () => choose(form === 'middle' ? all.slice(0, Math.ceil(all.length / 2)) : all)
  function preset(f: Form) {
    select(f)
    if (f === 'middle' || f === 'final') {
      choose(
        saved?.topics.filter((id) => all.includes(id)) ??
          (f === 'middle' ? all.slice(0, Math.ceil(all.length / 2)) : all),
      )
      label(saved?.source ?? '')
    } else {
      choose(topic ? [topic.id] : all)
      label('')
    }
    time(f === 'middle' ? 10 : f === 'final' ? 15 : 0)
    count(0)
  }
  async function store() {
    if (
      await change((old) => ({
        ...old,
        scopes: [
          { course: c.id, source: source.trim(), topics: selection },
          ...old.scopes.filter((x) => x.course !== c.id),
        ],
      }))
    )
      notice('已在本机记下本科目的范围，可随时改选。')
  }
  async function start() {
    if (s.session) {
      go('solve')
      return
    }
    if (!ids.length || busy) return
    wait(true)
    const ok = await change((old) =>
      attach(
        old,
        openSession(
          ids,
          form === 'wrong' ? 'wrong' : 'exam',
          c.name + ' · ' + forms[form] + (test ? ' ' + version + ' 卷' : ''),
          minutes,
        ),
      ),
    )
    if (ok) go('solve')
    else wait(false)
  }
  return (
    <>
      <Title
        title="考前练习"
        subtitle="选定要考的章节，先看覆盖情况，再开始计时。"
        back={'course/' + c.id}
      >
        <button className="outline" onClick={() => go('history')}>
          答卷与错题
        </button>
      </Title>
      <Pending />
      <div className="homegrid planner">
        <div className="sheet stack">
          <label className="select-field">
            练习课程
            <select
              aria-label="练习课程"
              value={c.id}
              onChange={(e) => go('exam/' + e.target.value)}
            >
              {catalog.map((b) => (
                <option key={b.id} value={b.id}>
                  {b.name}
                </option>
              ))}
            </select>
          </label>
          <div className="seg wrapseg">
            {(Object.keys(forms) as Form[]).map((f) => (
              <button key={f} aria-pressed={form === f} onClick={() => preset(f)}>
                {forms[f]}
              </button>
            ))}
          </div>
          <div>
            <div className="sectionhead">
              <h2>章节范围</h2>
              <div className="row">
                <button
                  className="link"
                  disabled={selection.length === all.length}
                  onClick={() => {
                    choose(all)
                    label('')
                  }}
                >
                  全选
                </button>
                <button
                  className="link"
                  disabled={!selection.length}
                  onClick={() => {
                    choose([])
                    label('')
                  }}
                >
                  清空选择
                </button>
              </div>
            </div>
            {meta.map((t) => (
              <label className="checklesson" key={t.id}>
                <input
                  type="checkbox"
                  checked={selection.includes(t.id)}
                  onChange={(e) => {
                    choose(
                      e.target.checked ? [...selection, t.id] : selection.filter((x) => x !== t.id),
                    )
                    label('')
                  }}
                />
                <span>
                  {orderIn(c, t)}　{t.title}
                </span>
                <small>{!selection.includes(t.id) ? '已排除' : t.n ? t.n + ' 题' : '未覆盖'}</small>
              </label>
            ))}
          </div>
          <details className="save-scope">
            <summary>记住老师划定的范围{saved ? ' · 有本机记录' : ''}</summary>
            <p>
              {scopeNotice(c)}{' '}
              已保存的范围是个人记录。这里的范围设置只决定组卷选题，随时可以重新勾选。
            </p>
            <input
              aria-label="范围依据"
              maxLength={120}
              value={source}
              onChange={(e) => label(e.target.value)}
              placeholder="如 周三课上老师口头通知 · 第 1、3 节"
            />
            <div className="row wrap">
              <button className="soft" onClick={store} disabled={!selection.length}>
                保存所选范围
              </button>
              <button
                className="link"
                onClick={() => {
                  auto()
                  label('')
                }}
              >
                恢复通用范围
              </button>
              {saved && (
                <button
                  className="link"
                  onClick={async () => {
                    if (
                      await change((old) => ({
                        ...old,
                        scopes: old.scopes.filter((x) => x.course !== c.id),
                      }))
                    ) {
                      label('')
                      auto()
                      notice('已移除这条依据。')
                    }
                  }}
                >
                  删除记录
                </button>
              )}
            </div>
          </details>
        </div>
        <aside className="sheet stack coverage">
          <h2>
            {c.name} · {forms[form]}
          </h2>
          {test && (
            <div className="seg">
              {(['A', 'B'] as const).map((v) => (
                <button key={v} aria-pressed={version === v} onClick={() => variant(v)}>
                  {v} 卷
                </button>
              ))}
            </div>
          )}
          <div className="scopefields">
            <label>
              可用时间
              <select aria-label="可用时间" value={minutes} onChange={(e) => time(+e.target.value)}>
                {[0, 1, 5, 10, 15, 30, 45, 60, 90].map((m) => (
                  <option key={m} value={m}>
                    {m ? m + ' 分钟' : '不限时'}
                  </option>
                ))}
              </select>
            </label>
            <label>
              目标题量
              <select aria-label="目标题量" value={amount} onChange={(e) => count(+e.target.value)}>
                {[0, 1, 3, 5, 7, 10, 15, 20, 30, 60].map((n) => (
                  <option key={n} value={n}>
                    {n ? n + ' 题' : '自动'}
                  </option>
                ))}
              </select>
            </label>
          </div>
          <div className="scope-totals">
            <strong>{ids.length} 道题</strong>
            <span>
              覆盖 {coverage} / {selection.length} 节
            </span>
          </div>
          {selection.length > 0 && ids.length > 0 && (
            <small>
              {!amount ? '自动按约 1.5 分钟一题估算。' : ''}
              {ids.length < target ? '当前范围仅有 ' + pool.length + ' 题，不重复凑数。' : ''}
              {coverage < selection.length ? '部分章节没有入卷，按左侧标注核对。' : ''}
            </small>
          )}
          {!ids.length && (
            <Banner tone="warn">
              {!selection.length
                ? '请至少选择一节。'
                : form === 'wrong'
                  ? '所选范围没有可重练的错题。'
                  : '此版本暂无可用题，请换卷或更改章节。'}
            </Banner>
          )}
          <button
            className="primary"
            disabled={(!s.session && !ids.length) || busy}
            onClick={start}
          >
            {busy ? <Spinner /> : <AlarmClock />}
            {s.session ? '继续未交练习' : minutes ? '开始计时练习' : '开始练习'}
          </button>
          <small>
            {source.trim() ? '个人范围 · ' + source.trim() + '。' : ''}
            {scopeNotice(c)} 自编试学题，待学科复核。{test ? 'A、B 卷分开选题。' : ''}
            {minutes
              ? '中途离开照常计时，到时按已存选项交卷，离线关闭后下次打开结算。'
              : '不限时，可离开后继续。'}
          </small>
        </aside>
      </div>
    </>
  )
}
function Countdown({ x }: { x: Session }) {
  const [n, tick] = useState(Date.now())
  useEffect(() => {
    if (!x.until) return
    const id = window.setInterval(() => tick(Date.now()), 300)
    return () => window.clearInterval(id)
  }, [x.until])
  return x.until ? (
    <b className="timer" role="timer">
      <AlarmClock />
      {n >= x.until ? '正在收卷' : clock(Math.max(0, x.until - n + 999))}
    </b>
  ) : null
}
function Discard({ id, close }: { id: string; close: () => void }) {
  const { change, go, notice } = useStudy()
  return (
    <Modal title="删除这份答卷？" onClose={close}>
      <p>
        只删除这份答卷和它产生的复习依据。其他答卷与个人笔记保留。本机保留无正文的编号，恢复旧备份时不会重新导入这份答卷。
      </p>
      <div className="row">
        <button className="outline" onClick={close}>
          保留答卷
        </button>
        <button
          className="primary danger"
          onClick={async () => {
            if (await change((old) => eraseBatch(old, id))) {
              notice('已删除这份答卷')
              go('history')
            }
          }}
        >
          确认删除
        </button>
      </div>
    </Modal>
  )
}
export function Solve() {
  const { s, go, change } = useStudy()
  const x = s.session
  const [busy, wait] = useState(false)
  const [modal, show] = useState('')
  const [pending, count] = useState(0)
  const [error, fail] = useState(false)
  const [memo, write] = useState(x?.reasons ?? [])
  const guard = useRef(false)
  const top = useRef<HTMLHeadingElement>(null)
  useEffect(() => {
    top.current?.focus({ preventScroll: true })
  }, [x?.index])
  if (!x)
    return (
      <section className="sheet stack">
        <h2>没有未交的练习</h2>
        <button className="soft" onClick={() => go('history')}>
          查看答卷
        </button>
        <button className="outline" onClick={() => go('courses')}>
          找课程学
        </button>
      </section>
    )
  const close = () => show('')
  if (!compatible(x))
    return (
      <section className="sheet stack">
        <h2>题目已换版</h2>
        <p>旧答卷保留，未按新答案评分。请先备份，需要重新练习可以移除此份旧答卷。</p>
        <button className="outline" onClick={() => go('settings')}>
          前往备份
        </button>
        <button className="link" onClick={() => show('discard')}>
          移除旧答卷
        </button>
        {modal && <Discard id={x.id} close={close} />}
      </section>
    )
  const i = x.index,
    q = problem(x.ids[i])!,
    t = topicOf(q.id)!,
    c = ownerOf(t.id)
  const single = x.ids.length === 1,
    remaining = x.answers.filter((n) => n === -1).length
  const chosen = x.answers[i],
    hint = x.hinted,
    exam = x.mode === 'exam' || x.mode === 'wrong'
  const changed = <T,>(arr: T[], v: T) => arr.map((a, j) => (j === i ? v : a))
  async function edit(
    part: Partial<Pick<Session, 'index' | 'help' | 'reasons' | 'answers' | 'hinted' | 'basis'>>,
  ) {
    if (guard.current || expired(x!)) return
    count((n) => n + 1)
    const ok = await change((old) => revise(old, x!, part))
    count((n) => n - 1)
    fail(!ok)
    if (ok && part.index !== undefined) window.scrollTo(0, 0)
  }
  async function submit() {
    if (guard.current || pending || expired(x!)) return
    guard.current = true
    wait(true)
    const now = Date.now()
    if (await change((old) => finish(old, x!.id, day(now), now))) go('result/' + x!.id)
    else {
      guard.current = false
      wait(false)
      close()
    }
  }
  return (
    <>
      <Title
        title={x.title}
        back={exam ? 'exam/' + c.id : 'learn/' + t.id}
        subtitle={modes[x.mode] + ' · ' + (i + 1) + ' / ' + x.ids.length}
      >
        <Countdown x={x} />
        <button className="outline" onClick={() => go('today')}>
          稍后继续
        </button>
      </Title>
      <div className={'solvegrid' + (single ? ' solo' : '')}>
        <section className="sheet stack test-question">
          <div className="sectionhead">
            <span className="pill">{c.name} · 单选</span>
            <small role="status">
              {pending ? '正在保存…' : error ? '最近一次未保存，请重试' : '进度已存本机'}
            </small>
          </div>
          <h2 ref={top} tabIndex={-1}>
            {q.prompt}
          </h2>
          <div className="answer-options" role="group" aria-label="选择答案">
            {q.options.map((v, j) => (
              <button
                key={j}
                disabled={busy || expired(x)}
                aria-pressed={chosen === j}
                onClick={() => edit({ answers: changed(x.answers, j) })}
              >
                <span>{'ABC'[j]}</span>
                <span>{v}</span>
                {chosen === j && <Check />}
              </button>
            ))}
          </div>
          {x.mode === 'recall' && q.basis && chosen >= 0 && (
            <section className="reason-check stack">
              <small>再核对一个关键条件 · 可跳过，只记录选择</small>
              <h3>{q.basis.prompt}</h3>
              <div className="answer-options basis-options" role="group" aria-label="核对依据">
                {q.basis.options.map((opt, k) => (
                  <button
                    key={k}
                    disabled={busy || expired(x)}
                    aria-pressed={x.basis === k}
                    onClick={() => edit({ basis: k === x.basis ? -1 : k })}
                  >
                    <span>{k + 1}</span>
                    <span>{opt}</span>
                    {k === x.basis && <Check />}
                  </button>
                ))}
              </div>
            </section>
          )}
          <label className="thinking">
            你的判断依据 <small>选填，留给交卷后的自己</small>
            <textarea
              aria-label="我的判断依据"
              rows={2}
              value={memo[i] ?? ''}
              maxLength={800}
              disabled={busy || expired(x)}
              placeholder="哪条条件最关键？"
              onChange={(e) => {
                const next = changed(memo, e.target.value)
                write(next)
                void edit({ reasons: next })
              }}
            />
          </label>
          {!exam && !hint && (
            <button
              className="link"
              disabled={busy}
              onClick={() => edit({ help: changed(x.help, true), hinted: true })}
            >
              <Lightbulb />
              给我一步提示
            </button>
          )}
          {x.consulted && (
            <small>今天已查过本节内容，这次会标记为有帮助。题内提示的使用另行记录。</small>
          )}
          {hint && <Banner>已使用提示。{q.hint}</Banner>}
          {exam && <small>交卷前不展示提示与答案。{x.until ? '离开页面不会暂停计时。' : ''}</small>}
          <div className="row wrap solvebuttons">
            {!single && (
              <button
                className="outline"
                disabled={!i || busy}
                onClick={() => edit({ index: i - 1 })}
              >
                <ChevronLeft />
                上一题
              </button>
            )}
            {!single && i < x.ids.length - 1 && (
              <button className="primary" disabled={busy} onClick={() => edit({ index: i + 1 })}>
                下一题
                <ChevronRight />
              </button>
            )}
            <button
              className={i === x.ids.length - 1 ? 'primary' : 'outline'}
              disabled={busy || pending > 0 || expired(x) || (single && chosen === -1)}
              onClick={() => (exam && (!single || remaining) ? show('submit') : submit())}
            >
              {busy ? (
                <>
                  <Spinner />
                  正在交卷
                </>
              ) : exam ? (
                '提交试卷'
              ) : (
                '提交答案'
              )}
            </button>
          </div>
          {single && (
            <button className="textbutton" onClick={() => show('discard')}>
              放弃本次作答
            </button>
          )}
        </section>
        {!single && (
          <aside className="sheet stack">
            <h2>
              答题卡 · 已答 {x.ids.length - remaining}/{x.ids.length}
            </h2>
            <div className="positions">
              {x.ids.map((id, j) => (
                <button
                  key={id}
                  disabled={busy}
                  aria-label={'第 ' + (j + 1) + ' 题' + (x.answers[j] === -1 ? ' 未答' : ' 已答')}
                  aria-current={i === j ? 'step' : undefined}
                  className={x.answers[j] === -1 ? '' : 'checked'}
                  onClick={() => edit({ index: j })}
                >
                  {j + 1}
                </button>
              ))}
            </div>
            <small>空白为未作答。每道题只保留最后选项。</small>
            <button className="textbutton" onClick={() => show('discard')}>
              放弃本次作答
            </button>
          </aside>
        )}
      </div>
      {modal === 'discard' && <Discard id={x.id} close={close} />}
      {modal === 'submit' && (
        <Modal title="现在交卷？" onClose={close}>
          <p>
            {remaining ? '仍有 ' + remaining + ' 题未答，会单列为未答。' : '全部题目均已作答。'}
            交卷后可以看解析、核对依据和错题重练。
          </p>
          <div className="row">
            <button className="outline" disabled={busy} onClick={close}>
              再检查
            </button>
            <button className="primary" disabled={busy} onClick={submit}>
              {busy ? '正在交卷' : '确认交卷'}
            </button>
          </div>
        </Modal>
      )}
    </>
  )
}

function Inspector({ row, close }: { row: Result; close: () => void }) {
  const { s, change, notice } = useStudy()
  const f = s.flags.find((x) => x.question === row.question && x.edition === row.edition)
  const [reason, write] = useState(f?.reason ?? '')
  async function update(remove: boolean) {
    const ok = await change((old) => {
      const flags = old.flags.filter(
        (x) => !(x.question === row.question && x.edition === row.edition),
      )
      if (!remove)
        flags.push({
          question: row.question,
          edition: row.edition,
          reason: reason.trim(),
          at: Date.now(),
        })
      return { ...old, flags }
    })
    if (ok) {
      close()
      notice(
        remove ? '已按当前题库重新计算，原作答保留。' : '已暂停此题的练习安排和判定，原答卷保留。',
      )
    }
  }
  return (
    <Modal title="核实这道题" onClose={close}>
      <strong>{row.prompt}</strong>
      <small>
        拾问 · {row.question} · {row.edition}
      </small>
      <p>
        只在本机标记。保留答案和既有卷面记录，待核实期间暂不按此题推荐、组卷或判断进步。其他学生不会受影响。
      </p>
      <textarea
        aria-label="待核实的原因"
        rows={3}
        maxLength={500}
        value={reason}
        placeholder="疑问、适用条件或核对依据"
        onChange={(e) => write(e.target.value)}
      />
      <div className="row wrap">
        <button className="primary" disabled={!reason.trim()} onClick={() => update(false)}>
          保存待核实
        </button>
        {f && (
          <button className="outline" onClick={() => update(true)}>
            核对完成，恢复判定
          </button>
        )}
      </div>
    </Modal>
  )
}
const score = (r: Result) =>
  r.chosen < 0
    ? '未答'
    : !correct(r)
      ? '答错'
      : r.consulted && !r.hinted
        ? '查阅后答对'
        : r.help
          ? '提示后答对'
          : '未用提示答对'
export function ResultPage({ batch }: { batch: string }) {
  const { s, go, start, enter, today, change } = useStudy()
  const [deleting, remove] = useState(false)
  const [review, inspect] = useState<Result>()
  const [only, errors] = useState(false)
  const rows = s.records.filter((x) => x.batch === batch)
  const head = rows[0]
  useEffect(() => {
    if (head)
      void change((old) =>
        consult(
          old,
          rows.map((r) => r.topic),
          day(),
        ),
      )
  }, [batch])
  if (!head)
    return (
      <>
        <Title title="这份答卷已移除" back="history" />
        <button className="primary" onClick={() => go('history')}>
          查看其他答卷
        </button>
      </>
    )
  const n = rows.filter(correct).length
  const blank = rows.filter((r) => r.chosen < 0).length
  const multiple = rows.length > 1
  const ok = rows.filter((r) => reliable(s, r)).length
  const latest = independent(s, head.topic)
  const progress = latest?.id === head.id
  const next =
    topicBy(head.topic) &&
    ownerOf(head.topic).lessons[
      ownerOf(head.topic).lessons.findIndex((t) => t.id === head.topic) + 1
    ]
  const previous = (row: Result) =>
    s.records
      .slice(s.records.findIndex((a) => a.id === row.id) + 1)
      .find((r) => r.batch !== batch && r.topic === row.topic && r.chosen >= 0)
  const upcoming = recalls(s, today)
  return (
    <>
      <Title title="答卷回顾" back="history" subtitle={modes[head.mode] + ' · ' + stamp(head.at)}>
        <button className="outline" onClick={() => go('review')}>
          复习计划
        </button>
        <button className="icon" aria-label="删除本卷" onClick={() => remove(true)}>
          <Trash2 />
        </button>
      </Title>
      <div className="recap">
        <section className="scorebox">
          <div>
            <small>本次卷面 · 已保存在本机</small>
            <h2>
              {multiple
                ? '答对 ' + n + ' / ' + rows.length
                : progress
                  ? '隔日独立答对'
                  : score(head)}
            </h2>
            <p>
              {multiple
                ? '答错 ' + (rows.length - blank - n) + ' 题 · 未答 ' + blank + ' 题'
                : progress
                  ? '隔日换题，判断与依据都选对了。本次未查本节内容，也未点提示。'
                  : head.mode === 'recall' && !reasoned(head)
                    ? '判断和依据分开记录。把关键条件补清楚，再找一天换题试试。'
                    : '这次结果只代表这一题。隔日换一道题再验证。'}
            </p>
          </div>
          <button className="soft" onClick={() => go('history/wrong')}>
            我的错题本 <ChevronRight />
          </button>
        </section>
        {ok < rows.length && (
          <Banner tone="warn">
            {rows.length - ok} 道题存在异议、版本变化或内容不符。保留原卷面，暂不纳入后续判断。
          </Banner>
        )}
        {multiple && (
          <label className="toggle">
            <input type="checkbox" checked={only} onChange={(e) => errors(e.target.checked)} />
            只看错题与未答
          </label>
        )}
        {rows.map((r, i) => {
          if (only && correct(r)) return null
          const t = topicBy(r.topic),
            p = problem(r.question),
            before = previous(r)
          const flag = s.flags.find((f) => f.question === r.question && f.edition === r.edition)
          const valid = reliable(s, r)
          const due = upcoming.some((t) => t.id === r.topic)
          return (
            <article className="sheet stack breakdown" key={r.id}>
              <div className="sectionhead">
                <span className={'judgement ' + (correct(r) ? 'pass' : 'miss')}>
                  {multiple ? i + 1 + ' · ' : ''}
                  {score(r)}
                </span>
                <small>{t?.title ?? '历史题目'}</small>
              </div>
              <h2>{r.prompt}</h2>
              <div className="contrasts">
                <div>
                  <small>我的选择</small>
                  <strong>{r.selected || '没有作答'}</strong>
                </div>
                <div>
                  <small>当时的参考答案</small>
                  <strong>{r.key}</strong>
                </div>
              </div>
              {r.proof && (
                <section className="reason-check stack">
                  <strong>
                    {!r.proof.selected
                      ? '依据未答'
                      : r.proof.selected === r.proof.key
                        ? '依据选对'
                        : '依据需要核对'}
                  </strong>
                  <p>{r.proof.prompt}</p>
                  {r.proof.selected && <small>我的选择　{r.proof.selected}</small>}
                  <p>参考依据　{r.proof.key}</p>
                  <p>{r.proof.why}</p>
                </section>
              )}
              {(r.consulted || r.hinted) && (
                <small>
                  {[r.consulted && '复测前或途中查阅过本节', r.hinted && '点开了题内提示']
                    .filter(Boolean)
                    .join(' · ')}
                </small>
              )}
              {r.reason && <blockquote>我的依据　{r.reason}</blockquote>}
              <div>
                <h3>判断依据</h3>
                <p>{r.why}</p>
              </div>
              {t && valid && !correct(r) && (
                <div className="fallacy">
                  <strong>检查这一步</strong>
                  <p>{t.trap}</p>
                </div>
              )}
              {before && (
                <details className="past-evidence">
                  <summary>
                    对比上一次 · {stamp(before.at)} · {score(before)}
                  </summary>
                  <p>{before.prompt}</p>
                  <p>
                    当时选择　{before.selected}　{before.reason}
                  </p>
                  <small>
                    {before.day === r.day
                      ? '同日作答'
                      : before.question === r.question
                        ? '同题重做'
                        : '不同日期、不同题目'}{' '}
                    · {r.help ? '本次用过帮助' : '本次未用提示'}
                  </small>
                </details>
              )}
              {flag && <Banner tone="warn">已暂停判定 · {flag.reason}</Banner>}
              <small>
                拾问自编 · {r.question} · {r.edition} · 待学科复核
                {valid && p
                  ? ' · ' +
                    (p.type === 'transfer' ? '迁移题' : p.type === 'basic' ? '基础题' : '综合题')
                  : ''}
              </small>
              <div className="row wrap">
                {t && (
                  <button className="outline" onClick={() => enter(t, undefined, 1)}>
                    <BookOpen />
                    {valid ? '回到对应讲义' : '查当前版讲义'}
                  </button>
                )}
                {t && (
                  <button className="soft" onClick={() => start(t, due)}>
                    <RotateCcw />
                    {s.session ? '继续未交练习' : due ? '隔日复测' : '换一道练习'}
                  </button>
                )}
                <button className="link" onClick={() => inspect(r)}>
                  <Flag />
                  {flag ? '处理待核实' : '这题有疑问'}
                </button>
              </div>
            </article>
          )
        })}
        {only && n === rows.length && <p>这份答卷没有错题或未答题。</p>}
        {!multiple && topicBy(head.topic) && <Reminder t={topicBy(head.topic)!} />}
        <div className="row wrap">
          {!multiple && next && (
            <button className="primary" onClick={() => enter(next)}>
              下一节 · {next.title} <ArrowRight />
            </button>
          )}
          {!multiple && <MethodPicker topic={topicBy(head.topic)} />}{' '}
          <button className="outline" onClick={() => go('today')}>
            回到今日
          </button>
        </div>
      </div>
      {deleting && <Discard id={batch} close={() => remove(false)} />}
      {review && <Inspector row={review} close={() => inspect(undefined)} />}
    </>
  )
}
export function History() {
  const { id } = useApp()
  const { s, go, launch, change } = useStudy()
  const [tab, show] = useState(id === 'wrong' ? 1 : 0)
  const [take, more] = useState(20)
  const [review, inspect] = useState<Result>()
  const misses = wrong(s)
  return (
    <>
      <Title
        title="答卷与错题"
        subtitle="按作答时间留存，错题只看同一题最近一次有效选择。"
        back="review"
      />
      <Pending />
      <div className="recap">
        <div className="seg">
          {['全部答卷', '错题本 ' + misses.length, '待核实 ' + s.flags.length].map((text, i) => (
            <button key={i} aria-pressed={tab === i} onClick={() => show(i)}>
              {text}
            </button>
          ))}
        </div>
        <section className="sheet">
          {tab === 0 ? (
            <>
              <Timeline take={take} />
              {new Set(s.records.map((r) => r.batch)).size > take && (
                <button className="link" onClick={() => more(take + 20)}>
                  再看 20 份
                </button>
              )}
            </>
          ) : tab === 1 ? (
            misses.map((r) => (
              <div key={r.id} className="miss-row">
                <button className="queueitem" onClick={() => go('result/' + r.batch)}>
                  <span>
                    <b>{r.prompt}</b>
                    <small>
                      {topicBy(r.topic)?.title} · {stamp(r.at)}
                    </small>
                  </span>
                  <ChevronRight />
                </button>
                <button
                  className="soft"
                  onClick={() => launch(() => openSession([r.question], 'wrong', '错题重练'))}
                >
                  {s.session ? '继续答卷' : '重做'}
                </button>
              </div>
            ))
          ) : (
            s.flags.map((f) => {
              const r = s.records.find((a) => a.edition === f.edition && a.question === f.question)
              return (
                <button
                  key={f.question + f.edition}
                  className="queueitem"
                  onClick={() =>
                    r
                      ? inspect(r)
                      : change((old) => ({
                          ...old,
                          flags: old.flags.filter(
                            (x) => x.question !== f.question || x.edition !== f.edition,
                          ),
                        }))
                  }
                >
                  <span>
                    <b>{r?.prompt ?? '答卷已删除 · 点击移除这条标记'}</b>
                    <small>{f.reason}</small>
                  </span>
                  <ChevronRight />
                </button>
              )
            })
          )}
          {((!tab && !s.records.length) ||
            (tab === 1 && !misses.length) ||
            (tab === 2 && !s.flags.length)) && (
            <div className="stack">
              <p>
                {['还没交过课程答卷。', '目前没有待重练的错题。', '目前没有暂停判定的题。'][tab]}
              </p>
              <button className="soft" onClick={() => go('courses')}>
                找课程学
              </button>
            </div>
          )}
        </section>
        <small>
          隔日独立答对要求在另一天完成不同的迁移题，同时选对答案与依据，未在当天查阅本节讲义、旧解析或使用题内提示。这里只记录应用内的操作，不能判断是否查过其他资料。
        </small>
      </div>
      {review && <Inspector row={review} close={() => inspect(undefined)} />}
    </>
  )
}
