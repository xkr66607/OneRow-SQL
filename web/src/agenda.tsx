import { useEffect, useState, useRef, type ReactNode } from 'react'
import {
  ArrowLeft,
  ArrowRight,
  Bell,
  BellOff,
  CalendarDays,
  Check,
  ChevronRight,
  Download,
  FileText,
  Hourglass,
  Inbox,
  MapPin,
  Pause,
  Play,
  Plus,
  RotateCcw,
  Trash2,
  Undo2,
} from 'lucide-react'
import { Banner, Modal, Title, Input, download, useApp } from './ui.tsx'
import { day, stamp, type Entry } from './model.ts'
import {
  type Todo,
  type Term,
  type Proposal,
  type Witness,
  type Timer,
  alarms,
  accept,
  calendar,
  conflicts,
  detailKinds,
  dueMs,
  edits,
  proposals,
  unchangedNotice,
  elapsed,
  finishClock,
  matching,
  offset,
  ordered,
  pause,
  postponeSeries,
  putTask,
  removeTask,
  weekday,
} from './term.ts'
import { lessonState } from './preclass.ts'
import {
  noticeOverlaps,
  receiptView,
  receiptStates,
  setReceipt,
  type ReceiptState,
} from './notice-review.ts'
import { EffectivePanel } from './effective-page.tsx'
import './agenda.css'

function useAgenda() {
  const api = useApp()
  const commit = (fn: (old: Term) => Term) => api.save((l) => ({ ...l, term: fn(l.term) }))
  return { ...api, term: api.lib.term, commit }
}
const version = (e: Entry) => e.version + '.' + (e.sourceRevision ?? 1)
const accessible = (e: Entry) => !e.local && !e.archived && !e.verify && !e.attempts.at(-1)?.dispute
const describe = (v: Todo) => v.date + ' ' + weekday(v.date) + ' ' + (v.time || '全天')
function timeText(ms: number) {
  const sec = Math.ceil(Math.max(ms, 0) / 1000)
  return [Math.floor(sec / 60), sec % 60].map((x) => String(x).padStart(2, '0')).join(':')
}
function useNow(period: number) {
  const [now, tick] = useState(Date.now)
  useEffect(() => {
    const event = () => tick(Date.now())
    const h = window.setInterval(event, period)
    document.addEventListener('visibilitychange', event)
    return () => {
      clearInterval(h)
      document.removeEventListener('visibilitychange', event)
    }
  }, [period])
  return now
}
function PathLink({ to, children }: { to: string; children: ReactNode }) {
  const { go, id } = useApp()
  return (
    <button
      className={id === to ? 'chosen' : ''}
      aria-current={id === to ? 'page' : undefined}
      onClick={() => go('agenda' + (to ? '/' + to : ''))}
    >
      {children}
    </button>
  )
}
function menu(term: Term) {
  return (
    <div className="term-nav">
      <PathLink to="">
        <CalendarDays />
        日程
      </PathLink>
      <PathLink to="notice">
        <Inbox />
        拆通知
      </PathLink>
      <PathLink to="focus">
        <Hourglass />
        {term.focus ? '计时中' : '专注'}
      </PathLink>
    </div>
  )
}
export function TermRibbon() {
  const { term, go, commit, today } = useAgenda()
  const at = useNow(term.focus ? 1000 : 60000)
  const reminders = alarms(term, at)
  const first = reminders[0],
    f = term.focus
  if (!f && !first) return null
  return (
    <div className="term-ribbon">
      {f && (
        <button onClick={() => go('agenda/focus')}>
          <Hourglass />
          <span>{f.target}</span>
          <b>
            {elapsed(f, at) === f.length
              ? '计时结束'
              : (!f.started ? '暂停 ' : '') + timeText(f.length - elapsed(f, at))}
          </b>
          <ChevronRight />
        </button>
      )}
      {first && (
        <div className="spread">
          <button onClick={() => go('agenda/' + first.id)}>
            <Bell />
            <span>{first.title}</span>
            <b>
              {first.date === today ? '今天' : first.date.slice(5)} {first.time}
            </b>
          </button>
          <button
            aria-label="今天不再提醒日程"
            onClick={() => commit((t) => ({ ...t, hush: today }))}
          >
            <BellOff />
          </button>
        </div>
      )}
    </div>
  )
}

function SavedToggle({
  value,
  apply,
  disabled,
}: {
  value: boolean
  apply: (v: boolean) => Promise<boolean | undefined>
  disabled?: boolean
}) {
  const [optimistic, pending] = useState<boolean | null>(null)
  return (
    <input
      type="checkbox"
      checked={optimistic ?? value}
      disabled={disabled || optimistic !== null}
      onChange={async (e) => {
        const checked = e.target.checked
        pending(checked)
        try {
          await apply(checked)
        } finally {
          pending(null)
        }
      }}
    />
  )
}
function FormFields({
  data: x,
  on,
  title,
}: {
  data: Pick<Todo, 'date' | 'time' | 'place' | 'minutes' | 'person' | 'title'>
  on: (v: Partial<Pick<Todo, 'date' | 'time' | 'place' | 'minutes' | 'person' | 'title'>>) => void
  title: string
}) {
  return (
    <>
      <Input label={'任务名称' + title} value={x.title} set={(title) => on({ title })} max={140} />
      <div className="date-pair">
        <Input type="date" label={'日期' + title} value={x.date} set={(date) => on({ date })} />
        <Input type="time" label={'时刻' + title} value={x.time} set={(time) => on({ time })} />
      </div>
      <div className="date-pair">
        <Input label={'地点' + title} value={x.place} set={(place) => on({ place })} max={140} />
        <Input
          type="number"
          label={'预计分钟' + title}
          value={x.minutes ? String(x.minutes) : ''}
          set={(v) => on({ minutes: +v })}
        />
      </div>
      <Input
        label={'分工或负责人' + title}
        value={x.person}
        set={(person) => on({ person })}
        max={140}
      />
    </>
  )
}
function Split({ audio = '' }: { audio?: string }) {
  const { term, save, notice, go, today, lib } = useAgenda()
  const [requested, index] = audio.split('~')
  const first = audio ? lib.entries.find((e) => e.id === requested && accessible(e)) : undefined
  const [course, subject] = useState(first?.course || term.course),
    [body, type] = useState(term.draft)
  const [source, from] = useState(requested),
    [rows, list] = useState<Proposal[]>([])
  const [error, warn] = useState(''),
    [busy, set] = useState(false)
  const ref = useRef<HTMLDivElement>(null)
  const items = lib.entries.filter((e) => accessible(e) && (e.text || e.prompt)).slice(0, 500)
  const chosen = lib.entries.find((x) => x.id === source && accessible(x))
  const fromAudio = !!audio && source === requested
  const selectedQuote = fromAudio ? chosen?.lecture?.verified?.[Number(index)] : undefined
  const material = fromAudio
    ? selectedQuote && chosen?.media?.kind === 'audio' && chosen.text.includes(selectedQuote.text)
      ? selectedQuote.text
      : ''
    : chosen
      ? chosen.text || chosen.prompt
      : source
        ? ''
        : body
  const dateBase = chosen?.media?.kind === 'audio' ? new Date(chosen.created) : null
  const [excluded, retain] = useState<string[]>([])
  const [stamp, stampPreview] = useState(-1)
  const [reviewed, rememberTasks] = useState<Todo[]>([])
  const scheduleChanged =
    !!rows.length &&
    (reviewed.length !== term.tasks.length ||
      term.tasks.some((v, i) => reviewed[i].id !== v.id || reviewed[i].updated !== v.updated))
  const warnings = rows.length ? noticeOverlaps(term.tasks, rows) : []
  const stale = !!source && (!chosen || !material || (rows.length > 0 && chosen.updated !== stamp))
  if (chosen && !items.includes(chosen)) items.unshift(chosen)
  const page = chosen?.media
  const basis: Omit<Witness, 'body' | 'at'> = chosen
    ? {
        type: page?.kind === 'audio' ? '录音' : page ? '截图' : '其他',
        from: chosen.id,
        version: version(chosen),
      }
    : { type: '文字', from: '', version: '' }
  const selected = rows.filter((r) => r.checked)
  function draft(next: string, course: string) {
    type(next)
    subject(course)
    list([])
    warn('')
    void save((d) => ({ ...d, term: { ...d.term, course, draft: next } }))
  }
  function split() {
    if (!material.trim() || !course.trim()) {
      warn('先填课程和通知内容。')
      return
    }
    try {
      const base = dateBase ? day(dateBase) : today
      const preview = edits(term, course, material, base)
      const fixed = proposals(material, base)
        .filter((v) => unchangedNotice(v.raw))
        .map((v) => v.raw)
      retain(fixed)
      stampPreview(chosen?.updated ?? -1)
      if (!preview.length) throw Error(fixed.length ? '通知未要求改动日程。' : '没有可用的任务行')
      rememberTasks(term.tasks)
      list(preview)
      warn('')
      requestAnimationFrame(() => ref.current?.scrollIntoView({ block: 'start' }))
    } catch (e) {
      warn((e as Error).message)
    }
  }
  function update(i: number, data: Partial<Proposal>) {
    list(rows.map((r, j) => (i === j ? { ...r, ...data, checked: data.checked ?? false } : r)))
    warn('')
  }
  async function submit() {
    if (busy || !selected.length || stale || scheduleChanged) return
    set(true)
    try {
      const plan = accept(term, course, rows, basis)
      const ok = await save((state) => {
        const d = state.term
        if (
          source &&
          !state.entries.some((e) => e.id === source && accessible(e) && e.updated === stamp)
        )
          throw Error('原件已变化，重新选择并核对。')
        if (
          d.tasks.length !== term.tasks.length ||
          d.tasks.some((v, i) => v.id !== term.tasks[i].id || v.updated !== term.tasks[i].updated)
        )
          throw Error('日程有更新，请重看预览')
        return {
          ...state,
          term: {
            ...d,
            tasks: plan.term.tasks,
            course,
            draft: chosen
              ? d.draft
              : rows
                  .filter((r) => !r.checked)
                  .map((r) => r.raw)
                  .join('\n'),
          },
        }
      })
      if (!ok) return
      const saved =
        '新增 ' + plan.added + ' 项 · 合并 ' + plan.merged + ' 项 · 变更 ' + plan.changed + ' 项'
      if (selected.length < rows.length) {
        rememberTasks(plan.term.tasks)
        list(rows.filter((r) => !r.checked))
        if (!chosen)
          type(
            rows
              .filter((r) => !r.checked)
              .map((r) => r.raw)
              .join('\n'),
          )
        notice(saved + '，请继续检查余项。')
      } else {
        go('agenda')
        notice(saved)
      }
    } catch (e) {
      warn((e as Error).message)
    } finally {
      set(false)
    }
  }
  return (
    <div className="term-split">
      <section className="stack term-editor">
        <h2>一条通知，拆成几件事</h2>
        <Input
          label="所属课程或项目"
          value={course}
          set={(val) => draft(body, val)}
          placeholder="例如 田野调查"
          max={100}
        />
        {items.length > 0 && (
          <label className="field">
            从个人资料提取
            <select
              aria-label="从个人资料提取"
              value={source}
              onChange={(ev) => {
                const v = ev.target.value
                from(v)
                list([])
                warn('')
                const e = items.find((x) => x.id === v)
                if (e && !course) subject(e.course)
              }}
            >
              <option value="">用下面的文字</option>
              {items.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.course} · {e.prompt.slice(0, 50)}
                </option>
              ))}
            </select>
          </label>
        )}
        {chosen ? (
          <>
            {fromAudio && (
              <small>
                只从这句已校对的录音提取。相对日期按录音当天 {dateBase && day(dateBase)} 推算。
              </small>
            )}
            <blockquote>
              {material.slice(0, 600)}
              {material.length > 600 ? '…' : ''}
            </blockquote>
            <small>保留这条资料的位置，任务名与时间将独立保存。请勿复制需要保密的内容。</small>
          </>
        ) : (
          <Input
            label="通知原文"
            value={body}
            set={(v) => draft(v, course)}
            placeholder={'周五18:00交报告、周一下午3点展示，地点 A309\n每周三晚8点读文献'}
            multi={5}
            max={5000}
          />
        )}
        {stale && <Banner tone="warn">原件或授权已变化，重新选择并核对。</Banner>}
        {rows.length > 0 && excluded.map((s, i) => <small key={i}>保持原安排 · {s}</small>)}
        <small>
          按逗号、顿号或换行分项，建议一项写一个时间。用本机规则拆解，时间按设备时区。空时刻按全天。
        </small>
        <div className="row wrap">
          <button className="primary" onClick={split} disabled={busy}>
            拆开核对 <ArrowRight />
          </button>
          <button className="outline" onClick={() => go('capture')}>
            从照片取字
          </button>
        </div>
        {!rows.length && error && <Banner tone="warn">{error}</Banner>}
      </section>
      <section className="stack" ref={ref}>
        {!rows.length ? (
          <div className="term-hint">
            <b>先核对，再加入</b>
            <p>
              拖延了展示时间？重新粘贴更正，选择只更新展示。交付、展示和每周阅读各有自己的日程。
            </p>
            <p>课程、类型、题名和时间相同会合并。可以打开原通知，找到每条安排的依据。</p>
          </div>
        ) : (
          <>
            <div className="spread">
              <h2>逐项核对 · {rows.length}</h2>
              <small>勾选后才会加入</small>
            </div>
            {rows.map((r, i) => {
              const k = ' ' + (i + 1)
              const candidates = matching(term, course, r).same
              const prior = candidates.find((t) => t.id === r.update)
              const overlaps = warnings[i]
              return (
                <article key={i} className={'notice-row' + (r.checked ? ' selected' : '')}>
                  <p className="evidence-notice">
                    <FileText />
                    {r.raw}
                  </p>
                  <label className="field">
                    类型{k}
                    <select
                      aria-label={'类型' + k}
                      value={r.kind}
                      onChange={(e) =>
                        update(i, { kind: e.target.value as Todo['kind'], update: '' })
                      }
                    >
                      {detailKinds.map((v) => (
                        <option key={v}>{v}</option>
                      ))}
                    </select>
                  </label>
                  <FormFields data={r} on={(p) => update(i, p)} title={k} />
                  {r.reason && <small>{r.reason}</small>}
                  {candidates.length > 0 && (
                    <label className="field">
                      合入哪一项{k}
                      <select
                        aria-label={'合入哪一项' + k}
                        value={r.update}
                        onChange={(e) => update(i, { update: e.target.value, repeat: 1 })}
                      >
                        <option value="">另建任务，同名同时间则合并</option>
                        {candidates.map((t) => (
                          <option value={t.id} key={t.id}>
                            {t.title} · {describe(t)}
                          </option>
                        ))}
                      </select>
                    </label>
                  )}
                  {prior ? (
                    <p className="before-date">
                      原定 {describe(prior)} {prior.done ? '· 已完成，保留完成状态' : ''}
                    </p>
                  ) : (
                    <Input
                      label={'重复周数' + k}
                      type="number"
                      value={r.repeat ? String(r.repeat) : ''}
                      set={(v) => update(i, { repeat: +v })}
                      help="1 至 20 周，从当前日期开始"
                    />
                  )}
                  {i > 0 && !prior && (
                    <label className="check">
                      <input
                        type="checkbox"
                        checked={r.link}
                        onChange={(e) => update(i, { link: e.target.checked })}
                      />
                      依赖前一条勾选的任务
                    </label>
                  )}
                  {!!overlaps.length && (
                    <Banner tone="warn">
                      时间重叠 · {overlaps.slice(0, 3).join('、')}
                      {overlaps.length > 3 ? ' 等 ' + overlaps.length + ' 处' : ''}
                      。可改时间或仅勾选本次需要的安排。
                    </Banner>
                  )}
                  <label className="check">
                    <input
                      type="checkbox"
                      checked={r.checked}
                      onChange={(e) => update(i, { checked: e.target.checked })}
                    />
                    已核对第 {i + 1} 项 {weekday(r.date)} {r.time}
                  </label>
                </article>
              )
            })}
            {scheduleChanged && <Banner tone="warn">已有日程发生变化，请重新拆开核对。</Banner>}
            {error && <Banner tone="warn">{error}</Banner>}
            <button
              className="primary"
              disabled={busy || !selected.length || stale || scheduleChanged}
              onClick={submit}
            >
              保存勾选的 {selected.length} 项
            </button>
          </>
        )}
      </section>
    </div>
  )
}

function TaskView({ task: x }: { task: Todo }) {
  const { term, commit, lib, go, notice } = useAgenda()
  const lesson = lessonState(x, lib.growth.previews)
  const receipt = receiptView(x)
  const [note, chooseNote] = useState<ReceiptState | ''>('')
  const [mode, panel] = useState(''),
    [draft, set] = useState(x),
    [part, write] = useState(''),
    [all, series] = useState(false)
  const [error, warn] = useState(''),
    [busy, wait] = useState(false)
  const after = term.tasks.filter((t) => t.prereq === x.id)
  const before = term.tasks.find((t) => t.id === x.prereq)
  const linked = term.tasks.filter(
    (t) => t.series && t.series === x.series && t.date > x.date && !t.done && !t.closed,
  )
  const overlaps = conflicts(term.tasks, mode === 'move' ? draft : x)
  async function change(fn: (row: Todo) => Todo) {
    if (busy) return
    wait(true)
    try {
      return await commit((t) => {
        const latest = t.tasks.find((y) => y.id === x.id)
        if (!latest) throw Error('记录已移除')
        return putTask(t, { ...fn(latest), updated: Date.now() })
      })
    } finally {
      wait(false)
    }
  }
  function done() {
    panel('')
    warn('')
    series(false)
  }
  async function apply() {
    if (!Number.isInteger(draft.minutes) || draft.minutes < 1 || draft.minutes > 1440) {
      warn('时长须为 1 到 1440 分钟。')
      return
    }
    try {
      postponeSeries(term, x, draft, all)
      if (await commit((t) => postponeSeries(t, x, draft, all))) done()
    } catch (e) {
      warn((e as Error).message)
    }
  }
  const clock = useNow(60000)
  return (
    <div className="term-split">
      <section className="stack term-task">
        <small>
          {x.course}　/　{x.kind}　{x.done ? '已完成' : x.closed ? '已取消' : ''}
        </small>
        <h2>{x.title}</h2>
        <EffectivePanel task={x} now={clock} />
        <small>完成状态由本人记录。学校是否收到提交，请以提交平台回执为准。</small>
        <p className="term-date">
          <CalendarDays />
          {describe(x)} · {x.minutes} 分钟
        </p>
        {x.place && (
          <p>
            <MapPin />
            {x.place}
          </p>
        )}
        {x.person && <p>分工　{x.person}</p>}
        {before && (
          <button className="link" onClick={() => go('agenda/' + before.id)}>
            前置　{before.title} · {before.closed ? '已取消' : before.done ? '已完成' : '待处理'}{' '}
            <ChevronRight />
          </button>
        )}
        {after.map((v) => (
          <button className="link" key={v.id} onClick={() => go('agenda/' + v.id)}>
            后续　{v.title} · {describe(v)}
            <ChevronRight />
          </button>
        ))}
        {!!overlaps.length && (
          <Banner tone="warn">时间重叠　{overlaps.map((x) => x.title).join('、')}</Banner>
        )}
        {mode === 'move' && (
          <>
            <FormFields data={draft} on={(p) => set({ ...draft, ...p })} title="" />
            {!!linked.length && (
              <label className="check">
                <input type="checkbox" checked={all} onChange={(e) => series(e.target.checked)} />
                一起调整后续 {linked.length} 周未完成项的时间、地点和时长
              </label>
            )}
            <small>
              更新范围只包括本项{all ? '和本系列后续未完成安排' : ''}。其他任务日期保持不动。
            </small>
            {error && <Banner tone="warn">{error}</Banner>}
            <div className="row wrap">
              <button className="primary" onClick={apply}>
                确认改期
              </button>
              <button className="outline" onClick={done}>
                放弃更改
              </button>
            </div>
          </>
        )}
        {mode !== 'move' && (
          <>
            <div className="row wrap">
              {!x.closed && (
                <>
                  <button
                    className="primary"
                    disabled={busy}
                    onClick={() => change((v) => ({ ...v, done: v.done ? 0 : Date.now() }))}
                  >
                    {x.done ? (
                      <>
                        <Undo2 />
                        恢复待办
                      </>
                    ) : (
                      <>
                        <Check />
                        标记完成
                      </>
                    )}
                  </button>
                  <button
                    className="outline"
                    onClick={() => {
                      set(x)
                      panel('move')
                    }}
                  >
                    更改安排
                  </button>
                  {!x.done && (
                    <button
                      className="link"
                      onClick={async () => {
                        if (term.focus) notice('先处理正在计时的专注。')
                        else if (
                          await commit((t) => ({
                            ...t,
                            focus: {
                              id: crypto.randomUUID(),
                              target: x.title,
                              started: Date.now(),
                              spent: 0,
                              length: Math.min(180, x.minutes) * 60000,
                              note: '',
                            },
                          }))
                        )
                          go('agenda/focus')
                      }}
                    >
                      <Hourglass />
                      为此专注
                    </button>
                  )}
                </>
              )}
              <button
                className="link"
                disabled={busy}
                onClick={() =>
                  x.closed ? change((v) => ({ ...v, closed: false })) : panel('close')
                }
              >
                {x.closed ? '恢复安排' : '取消安排'}
              </button>
            </div>
            {(lesson.active || lesson.earlier.length > 0) && (
              <button className="link" onClick={() => go('preclass/' + x.id)}>
                {lesson.status} <ChevronRight />
              </button>
            )}
            <h3>
              拆成小步　{x.parts.filter((p) => p.done).length} / {x.parts.length}
            </h3>
            {x.parts.map((p, i) => (
              <label key={i} className="check">
                <SavedToggle
                  value={p.done}
                  disabled={busy}
                  apply={(checked) =>
                    change((v) => ({
                      ...v,
                      parts: v.parts.map((z, k) => (k === i ? { ...z, done: checked } : z)),
                    }))
                  }
                />
                {p.name}
              </label>
            ))}
            {x.parts.length < 60 && (
              <div className="task-part">
                <Input label="下一小步" value={part} set={write} max={140} />
                <button
                  className="outline"
                  disabled={busy || !part.trim()}
                  onClick={async () => {
                    if (
                      await change((v) => ({
                        ...v,
                        parts: [...v.parts, { name: part.trim(), done: false }],
                      }))
                    )
                      write('')
                  }}
                >
                  添加
                </button>
              </div>
            )}
            <div className="spread">
              <label className="check">
                <SavedToggle
                  value={x.alert}
                  apply={(checked) => change((v) => ({ ...v, alert: checked, quiet: 0 }))}
                />
                本项提醒
              </label>
              {x.alert && (
                <button
                  className="link"
                  onClick={() =>
                    change((v) => ({ ...v, quiet: v.quiet > clock ? 0 : Date.now() + 3600000 }))
                  }
                >
                  {x.quiet > clock ? '恢复提醒' : '推迟提醒 1 小时'}
                </button>
              )}
            </div>
          </>
        )}
      </section>
      <section className="stack">
        {(x.kind === '交付' || receipt.note) && (
          <>
            <h2>学校回执摘记</h2>
            <p>
              {x.done ? '本人已完成' : '本人尚未标记完成'} ·{' '}
              {receipt.note
                ? '本人摘记为“' + receipt.state + '” · ' + stamp(receipt.note.at)
                : '未记录学校回执'}
            </p>
            <small>
              未连接学校系统。请自行到提交平台核对。只保存状态和摘记时间，随日程备份，更新会替换旧摘记。
            </small>
            {receipt.outdated && (
              <Banner tone="warn">安排已变更，此前摘记只对应旧安排，请重新核对。</Banner>
            )}
            {receipt.notices.length >= 40 ? (
              <small>已达到依据数量上限，原通知保留。</small>
            ) : (
              !x.closed && (
                <>
                  <label className="field">
                    本人看到的平台状态
                    <select
                      aria-label="本人看到的平台状态"
                      value={note}
                      onChange={(e) => chooseNote(e.target.value as ReceiptState | '')}
                    >
                      <option value="">核对后选择</option>
                      {receiptStates.map((s) => (
                        <option key={s}>{s}</option>
                      ))}
                    </select>
                  </label>
                  <button
                    className="outline"
                    disabled={!note || busy}
                    onClick={async () => {
                      if (note && (await change((row) => setReceipt(row, note)))) chooseNote('')
                    }}
                  >
                    仅保存回执摘记
                  </button>
                </>
              )
            )}
            {receipt.note && (
              <button
                className="link"
                disabled={busy}
                onClick={async () => {
                  if (await change((row) => setReceipt(row, ''))) chooseNote('')
                }}
              >
                清除摘记
              </button>
            )}
          </>
        )}
        <h2>通知依据 · {receipt.notices.length}</h2>
        {receipt.notices.map((r, i) => {
          const linked = lib.entries.find(
            (e) => r.from === e.id && accessible(e) && version(e) === r.version,
          )
          return (
            <div className="term-quote" key={i}>
              <small>
                {r.type} · {stamp(r.at)}
              </small>
              {!r.from ? (
                <p>{r.body}</p>
              ) : r.version === 'class-video-v1' && /^mark-[\w-]{1,80}$/.test(r.from) ? (
                <button className="link" onClick={() => go('record/' + r.from)}>
                  回到本机作业片段 <ChevronRight />
                </button>
              ) : linked ? (
                <button className="link" onClick={() => go('item/' + r.from)}>
                  {linked.prompt} <ChevronRight />
                </button>
              ) : (
                <p>原件已经更正、删除或受限，请重新核对。</p>
              )}
            </div>
          )
        })}
        {!!x.history.length && (
          <>
            <h3>修改前的安排</h3>
            {x.history.map((h, i) => (
              <div key={i} className="term-quote">
                <small>{stamp(h.at)} 修订</small>
                <p>
                  {h.title}　{h.date} {h.time}　{h.place}
                </p>
              </div>
            ))}
          </>
        )}
        <button className="link" onClick={() => panel('delete')}>
          <Trash2 />
          彻底移除这条安排
        </button>
        {['close', 'delete'].includes(mode) && (
          <Modal title={mode === 'close' ? '取消这项安排？' : '移除后无法恢复'} onClose={done}>
            <p>
              {mode === 'close'
                ? '记录仍可恢复。'
                : '本项日程及通知依据会被删除，已导出的文件和独立资料保留。'}
              {after.length
                ? '与 ' + after.map((v) => v.title).join('、') + ' 有前后关系，后续时间不变。'
                : ''}
              不会通知其他人。
            </p>
            <button
              className="primary"
              onClick={async () => {
                if (mode === 'close') {
                  await change((v) => ({ ...v, closed: true }))
                  done()
                } else if (await commit((t) => removeTask(t, x.id))) go('agenda')
              }}
            >
              {mode === 'close' ? '确认取消' : '确认移除'}
            </button>
          </Modal>
        )}
      </section>
    </div>
  )
}
function Diary() {
  const { term, today, go, commit, notice } = useAgenda()
  const [filter, tab] = useState('todo'),
    [date, set] = useState(''),
    [start, jump] = useState(today)
  const [file, save] = useState(false)
  const doing = ordered(term)
  const done = term.tasks.filter((v) => v.done || v.closed).sort((a, b) => b.updated - a.updated)
  const now = useNow(30000)
  const base = filter === 'todo' ? doing : done
  const visible = base.filter((x) => !date || x.date === date)
  const [size, limit] = useState(32)
  const days = Array.from({ length: 7 }, (_, i) => offset(start, i))
  return (
    <>
      <section className="strip-week">
        <div className="spread">
          <div className="row">
            <button className="icon" aria-label="前七天" onClick={() => jump(offset(start, -7))}>
              <ArrowLeft />
            </button>
            <b>
              {start.slice(0, 4)} 年 {Number(start.slice(5, 7))} 月
            </b>
            <button className="icon" aria-label="后七天" onClick={() => jump(offset(start, 7))}>
              <ArrowRight />
            </button>
          </div>
          <button
            className="link"
            onClick={() => {
              jump(today)
              set('')
            }}
          >
            回到今天
          </button>
        </div>
        <div className="week-days">
          {days.map((d) => {
            const count = base.filter((t) => t.date === d).length
            return (
              <button
                key={d}
                aria-label={d + ' ' + count + ' 项'}
                aria-pressed={date === d}
                className={today === d ? 'current' : ''}
                onClick={() => set(date === d ? '' : d)}
              >
                <span>{d === today ? '今天' : weekday(d)}</span>
                <b>{Number(d.slice(8))}</b>
                <small aria-hidden="true">{count || '·'}</small>
              </button>
            )
          })}
        </div>
      </section>
      <EffectivePanel now={now} />
      <div className="term-split timeline-split">
        <section className="stack">
          <div className="spread">
            <div className="row">
              <button
                className={'link ' + (filter === 'todo' ? 'active' : '')}
                aria-pressed={filter === 'todo'}
                onClick={() => tab('todo')}
              >
                待办 {doing.length}
              </button>
              <button
                className={'link ' + (filter !== 'todo' ? 'active' : '')}
                aria-pressed={filter !== 'todo'}
                onClick={() => tab('done')}
              >
                已结束 {done.length}
              </button>
            </div>
            <button className="link" onClick={() => go('agenda/notice')}>
              <Plus />
              加安排
            </button>
          </div>
          {date && (
            <button className="link" onClick={() => set('')}>
              {date} · 查看全部日期
            </button>
          )}
          <div className="day-tasks">
            {visible.slice(0, size).map((t) => {
              const overdue = dueMs(t) < now && !t.done && !t.closed
              const receipt = receiptView(t)
              const required = term.tasks.find((v) => v.id === t.prereq && !v.done)
              return (
                <button
                  className={'day-slot' + (overdue ? ' late' : '')}
                  key={t.id}
                  onClick={() => go('agenda/' + t.id)}
                >
                  <span>
                    {t.date.slice(5)}
                    <b>{t.time || '全天'}</b>
                    {weekday(t.date)}
                  </span>
                  <i />
                  <span>
                    <small>
                      {t.course} · {t.kind}
                      {t.series ? ' · 周计划' : ''}
                    </small>
                    <b>{t.title}</b>
                    <small>
                      {[
                        overdue ? '时间已过' : '',
                        t.place,
                        t.closed ? '已取消' : t.done ? '已完成' : '',
                        required ? '前置未完成' : '',
                        conflicts(term.tasks, t).length ? '有重叠' : '',
                        receipt.notices.length > 1 ? receipt.notices.length + ' 处依据' : '',
                        receipt.note
                          ? receipt.outdated
                            ? '旧摘记待复核'
                            : '摘记 · ' + receipt.state
                          : '',
                      ]
                        .filter(Boolean)
                        .join(' · ')}
                    </small>
                  </span>
                  <ChevronRight />
                </button>
              )
            })}
          </div>
          {visible.length > size && (
            <button className="outline" onClick={() => limit(size + 32)}>
              再看 32 条
            </button>
          )}
          {!visible.length && (
            <div className="term-hint">
              <h3>
                {date
                  ? '这天没有对应的安排'
                  : filter === 'todo'
                    ? '下一个截止时间是什么？'
                    : '还没有结束的安排'}
              </h3>
              <p>把一条课程通知贴进来，交稿、展示和阅读会分开列出。每项核对之后再提醒。</p>
              <button className="primary" onClick={() => go('agenda/notice')}>
                <Inbox />
                粘贴通知
              </button>
            </div>
          )}
        </section>
        <aside className="stack term-settings">
          <h3>只在拾问里提醒</h3>
          <label className="check">
            <SavedToggle
              value={term.alarms}
              apply={(checked) => commit((t) => ({ ...t, alarms: checked, hush: '' }))}
            />
            首页显示未来 24 小时与逾期事项
          </label>
          <small>按本机时间计算，没有后台推送。每条可单独关闭。</small>
          {term.hush === today && (
            <button className="link" onClick={() => commit((t) => ({ ...t, hush: '' }))}>
              恢复今天的提醒
            </button>
          )}
          {doing.length > 0 && (
            <button className="outline" onClick={() => save(true)}>
              <Download />
              导出待办日历
            </button>
          )}
          {file && (
            <Modal title="导出到个人日历？" onClose={() => save(false)}>
              <p>
                包含 {doing.length}{' '}
                个待办的课程、标题、时间与地点。不会导出原文、分工与历史，文件未加密。导入后不会自动同步，重新导入可能重复。
              </p>
              <button
                className="primary"
                onClick={() => {
                  download(
                    new Blob([calendar(term)], { type: 'text/calendar;charset=utf-8' }),
                    '拾问-待办.ics',
                  )
                  save(false)
                  notice('已发起日历下载')
                }}
              >
                下载 ICS
              </button>
            </Modal>
          )}
          <button className="link" onClick={() => go('degree')}>
            <CalendarDays />
            选课与学分
          </button>
          <button className="link" onClick={() => go('review')}>
            <RotateCcw />
            知识点复习计划
          </button>
        </aside>
      </div>
    </>
  )
}

import { FocusReminder } from './comfort.tsx'
import { FocusAids } from './focus-aids.tsx'

function Focus() {
  const { term, commit, notice } = useAgenda()
  const now = useNow(term.focus ? 500 : 60000)
  const f = term.focus
  const [target, set] = useState(''),
    [minutes, time] = useState('25'),
    [on, track] = useState(true),
    [confirm, ask] = useState(false)
  const [note, write] = useState(f?.note || '')
  const logs = term.sessions.filter((v) => now - v.at < 7 * 86400000 && v.at <= now)
  const active = f ? elapsed(f, now) : 0
  const finished = f && active >= f.length
  function change(fn: (v: Timer) => Timer) {
    return commit((t) => (t.focus && t.focus.id === f?.id ? { ...t, focus: fn(t.focus) } : t))
  }
  function start() {
    if (!target.trim() || !/^\d{1,3}$/.test(minutes) || +minutes < 1 || +minutes > 180) return
    write('')
    track(true)
    void commit((t) =>
      t.focus
        ? t
        : {
            ...t,
            focus: {
              target: target.trim(),
              id: crypto.randomUUID(),
              note: '',
              spent: 0,
              started: Date.now(),
              length: +minutes * 60000,
            },
          },
    )
  }
  return (
    <div className="term-split">
      <section className="stack">
        {f ? (
          <>
            <article className="clockface">
              <small>
                {finished ? '计时结束' : !f.started ? '暂停中' : '正在专注'}　·　
                {term.memory ? '记录已开' : '本次临时'}
              </small>
              <h2>{f.target}</h2>
              <strong role="timer">{timeText(f.length - active)}</strong>
              <progress aria-label="本次专注进度" value={active} max={f.length} />
              {!finished && (
                <button
                  className="outline"
                  onClick={() =>
                    change((t) => (t.started ? pause(t) : { ...t, started: Date.now() }))
                  }
                >
                  {f.started ? (
                    <>
                      <Pause />
                      暂停专注
                    </>
                  ) : (
                    <>
                      <Play />
                      接着计时
                    </>
                  )}
                </button>
              )}
            </article>
            <FocusAids
              key={f.id}
              running={!!f.started && !finished}
              finished={!!finished}
              remaining={Math.max(0, f.length - active)}
            />
            <Input
              label="实际完成了什么"
              value={note}
              set={(v) => {
                write(v)
                void change((t) => ({ ...t, note: v }))
              }}
              placeholder="只听完一遍，推导还没复现…"
              max={700}
              multi={3}
            />
            <label className="check">
              <input type="checkbox" checked={on} onChange={() => track(!on)} />
              计入有效投入（查书、补测也可以）
            </label>
            <div className="row wrap">
              <button
                className="primary"
                onClick={async () => {
                  if (await commit((t) => finishClock(t, on)))
                    notice(
                      term.memory
                        ? '已记下本次投入，原任务仍由你确认。'
                        : '临时计时已结束，未留下专注日志。',
                    )
                }}
              >
                {term.memory ? '结束并记下' : '结束临时专注'}
              </button>
              <button className="link" onClick={() => commit((t) => ({ ...t, focus: null }))}>
                紧急结束，不记录
              </button>
            </div>
          </>
        ) : (
          <>
            <h2>这段时间，只做一件事</h2>
            <small>计时不用摄像头和麦克风，查词、停顿都不影响学习判断。</small>
            <Input
              label="这次要做什么"
              value={target}
              set={set}
              max={140}
              placeholder="复现例题里的第二步"
            />
            <div className="term-nav">
              {[8, 15, 25, 45].map((v) => (
                <button
                  key={v}
                  aria-pressed={v === Number(minutes)}
                  onClick={() => time(String(v))}
                >
                  {v} 分钟
                </button>
              ))}
            </div>
            <Input label="自定分钟" type="number" value={minutes} set={time} help="1 到 180 分钟" />
            <button
              className="primary"
              disabled={
                !target.trim() || !/^\d{1,3}$/.test(minutes) || +minutes < 1 || +minutes > 180
              }
              onClick={start}
            >
              <Play />
              开始专注
            </button>
          </>
        )}
      </section>
      <aside className="stack term-settings">
        <FocusReminder />
        <label className="check">
          <SavedToggle
            value={term.memory}
            apply={(checked) => commit((t) => ({ ...t, memory: checked }))}
          />
          记住我的专注经历
        </label>
        <small>
          计时中会暂存目标、时长和输入，切后台继续计时。关闭记录后，结束时清除本次内容。不会自动判为已掌握。
        </small>
        <label className="check">
          <SavedToggle
            value={term.nag}
            apply={(checked) => commit((t) => ({ ...t, nag: checked }))}
          />
          反复回看时提供学习建议
        </label>
        <small>只看本次播放的重复次数。可以说明在抄笔记，关闭不影响复习或成绩。</small>
        {term.sessions.length > 0 && (
          <>
            <h3>近七天 · {logs.length} 次</h3>
            <p>
              有效投入{' '}
              {Math.floor(logs.filter((x) => x.onTrack).reduce((n, x) => n + x.spent, 0) / 60000)}{' '}
              分钟
            </p>
            {term.sessions.slice(0, 15).map((v) => (
              <div className="term-quote" key={v.id}>
                <small>
                  {stamp(v.at)}　{timeText(v.spent)}
                </small>
                <b>{v.target}</b>
                {v.result && <p>{v.result}</p>}
                <button
                  className="link"
                  onClick={() =>
                    commit((t) => ({
                      ...t,
                      sessions: t.sessions.map((x) =>
                        x.id === v.id ? { ...x, onTrack: !x.onTrack } : x,
                      ),
                    }))
                  }
                >
                  {v.onTrack ? '不计入有效投入' : '改为有效投入'}
                </button>
              </div>
            ))}
            <button className="link" onClick={() => ask(true)}>
              清空专注经历
            </button>
            {confirm && (
              <Modal title="删除本机的专注经历？" onClose={() => ask(false)}>
                <p>
                  全部 {term.sessions.length}{' '}
                  条记录将移除。正在计时的过程、任务及已导出的个人备份不变。
                </p>
                <button
                  className="primary"
                  onClick={async () => {
                    if (await commit((t) => ({ ...t, sessions: [] }))) ask(false)
                  }}
                >
                  确认清空经历
                </button>
              </Modal>
            )}
          </>
        )}
      </aside>
    </div>
  )
}
export default function Agenda() {
  const { id, term } = useAgenda()
  const v = term.tasks.find((x) => x.id === id)
  const split = id === 'notice' || id.startsWith('notice~')
  return (
    <div className="term-page">
      <Title
        title={v ? '查看安排' : split ? '核对通知' : id === 'focus' ? '专注一会儿' : '学习日程'}
        back={id ? 'agenda' : 'today'}
      />
      {menu(term)}
      {split ? (
        <Split key={id} audio={id.slice(7)} />
      ) : id === 'focus' ? (
        <Focus />
      ) : v ? (
        <TaskView key={v.id} task={v} />
      ) : (
        <Diary />
      )}
    </div>
  )
}
