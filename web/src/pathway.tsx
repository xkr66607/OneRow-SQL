import { useRef, useState } from 'react'
import {
  ArrowRight,
  ChevronRight,
  Clock3,
  BookOpen,
  Route,
  GraduationCap,
  Check,
  CalendarDays,
  NotebookPen,
  Plus,
  Download,
  FileCheck2,
} from 'lucide-react'
import { Banner, Title, Input, Modal, download, useApp } from './ui.tsx'
import { type Todo, offset } from './term.ts'
import { lessonState, lessonVersion, upcomingLessons } from './preclass.ts'
import { stamp } from './model.ts'
import { allUnits, units, subjects } from './hand.ts'
import {
  type Settings,
  type Trail,
  type Work,
  type Link,
  type Step,
  type Growth,
  type Preview,
  patterns,
  courseTerm,
  inspect,
  putTrail,
  putWork,
  createTrail,
  suggestGoal,
  sources,
  levels,
  credited,
  removeGrowth,
  plan,
  portfolio,
  toFile,
  importWorks,
  previewFor,
  putPreview,
} from './trail.ts'
import { ProjectCourse, openProjectGoal, ProjectLink } from './project-course-page.tsx'
import { goalKind, names } from './project-course.ts'
import { load as loadLibrary } from './storage.ts'
import {
  canNotify, matchesWork, participation, proofGap, publicText, rankWork,
} from './portfolio-tools.ts'
import { Involvement, NotifyWithdrawal, PublicCards, RecallCopy } from './portfolio-panels.tsx'
import './pathway.css'

function useJournal() {
  const api = useApp()
  const data = api.lib.growth
  const change = (fn: (g: Growth) => Growth) => api.save((x) => ({ ...x, growth: fn(x.growth) }))
  return { ...api, data, change, refs: sources(api.lib) }
}
function Schedule({
  options: v,
  set,
}: {
  options: Pick<Settings, 'start' | 'deadline' | 'daily'>
  set: (p: Partial<Settings>) => void
}) {
  return (
    <div className="week-spec">
      <Input label="起始日期" type="date" value={v.start} set={(start) => set({ start })} />
      <Input
        label="目标日期"
        type="date"
        value={v.deadline}
        set={(deadline) => set({ deadline })}
      />
      <Input
        label="每天分钟"
        type="number"
        value={v.daily ? String(v.daily) : ''}
        set={(s) => set({ daily: Number(s) })}
      />
    </div>
  )
}
function Form() {
  const { go, today, change, id } = useJournal()
  const initial = patterns.find((x) => id === 'new-' + x.id)
  const [v, write] = useState<Settings>({
    term: courseTerm(today),
    goal: initial?.goal || '',
    topic: initial?.id || '',
    base: '',
    tools: '',
    start: today,
    deadline: offset(today, 29),
    daily: 40,
    custom: '',
  })
  const [saving, wait] = useState(false)
  function set(p: Partial<Settings>) {
    write({ ...v, ...p })
  }
  const topic = patterns.find((t) => t.id === v.topic)
  let candidate: Trail | undefined,
    warning = ''
  if (v.topic && v.goal.trim()) {
    try {
      candidate = createTrail(v)
    } catch (e) {
      warning = (e as Error).message
    }
  }
  async function start() {
    if (saving || !candidate) return
    wait(true)
    const t = candidate
    if (await change((g) => putTrail(g, t))) go('paths/' + t.id)
    else wait(false)
  }
  return (
    <div className="path-grid">
      <section className="stack">
        <h2>从最后要交的作品倒推</h2>
        <Input
          label="我想做到"
          value={v.goal}
          set={(goal) => set({ goal })}
          placeholder="会计大一，想用手机学人像摄影"
          max={140}
          multi={2}
        />
        {goalKind(v.goal) && (
          <button
            className="primary"
            onClick={() => {
              openProjectGoal(v.goal)
              go('paths/works')
            }}
          >
            用这句话开课 · {names[goalKind(v.goal)!]}
          </button>
        )}
        <div className="row wrap">
          <button
            className="outline"
            disabled={!v.goal.trim()}
            onClick={() => set({ topic: suggestGoal(v.goal).id })}
          >
            匹配可用路线
          </button>
          <small>本机关键词匹配，可自行换课或写步骤。</small>
        </div>
        <label className="field">
          起步路线
          <select
            aria-label="起步路线"
            value={v.topic}
            onChange={(e) => {
              const topic = e.target.value
              const p = patterns.find((t) => t.id === topic)
              set({
                topic,
                goal:
                  v.goal && v.goal !== patterns.find((x) => x.id === v.topic)?.goal
                    ? v.goal
                    : p?.goal || '',
              })
            }}
          >
            <option value="">选择内容</option>
            {patterns.map((x) => (
              <option key={x.id} value={x.id}>
                {x.name}
              </option>
            ))}
            <option value="mine">用我自己的步骤</option>
          </select>
        </label>
        {v.topic === 'mine' && (
          <Input
            label="步骤清单"
            value={v.custom || ''}
            set={(custom) => set({ custom })}
            placeholder="能力 | 实际任务 | 通过条件 | 分钟"
            multi={5}
            max={8000}
            help="每行一项，用竖线隔开。"
          />
        )}
        <Input label="所属学期" value={v.term} set={(term) => set({ term })} max={140} />
        <div className="week-spec">
          <Input
            label="已有基础"
            value={v.base}
            set={(base) => set({ base })}
            max={140}
            placeholder="可选"
          />
          <Input
            label="设备与限制"
            value={v.tools}
            set={(tools) => set({ tools })}
            max={140}
            placeholder="可选"
          />
        </div>
        <Schedule options={v} set={set} />
        <small>
          每天可投入的时间用于排完成日期。基础、设备和预算作为个人备注，选材前自行核对。
        </small>
        {warning && <Banner tone="warn">{warning}</Banner>}
      </section>
      <section className="path-preview stack">
        <small>路线预览　/　{topic?.name || '自定目标'}</small>
        {candidate ? (
          <>
            <p>{candidate.advice}</p>
            {candidate.steps.map((s, i) => (
              <div className="path-outline" key={i}>
                <b>{i + 1}</b>
                <span>{s.label}</span>
                <small>
                  {s.minutes} 分钟 · {s.date ? s.date.slice(5) : '排不下'}
                </small>
              </div>
            ))}
            {candidate.steps.some((s) => !s.date) && (
              <Banner tone="warn">有步骤排不进期限，确认后仍可调整，所有步骤会保留。</Banner>
            )}
            <button className="primary" onClick={start} disabled={saving}>
              建立这条路线 <ArrowRight />
            </button>
          </>
        ) : (
          <p>选一条合适的路线，预览每个阶段的目标与时间。真正做完后，拿自己的作品记录进展。</p>
        )}
      </section>
    </div>
  )
}
function NewWork({
  close,
  previous,
  term,
  skill,
  save,
}: {
  close: () => void
  previous?: Work
  term: string
  skill: string
  save?: (g: Growth, w: Work) => Growth
}) {
  const { refs, change, notice } = useJournal()
  const [w, put] = useState<Work>(
    () =>
      previous || {
        id: crypto.randomUUID(),
        title: '',
        term,
        skill,
        role: '',
        review: '',
        help: '独立完成',
        ref: null,
        imported: false,
        revoked: false,
        retained: false,
        by: '',
        at: Date.now(),
        updated: Date.now(),
      },
  )
  const [query, filter] = useState(''),
    [busy, wait] = useState(false)
  const [agree, check] = useState(false)
  function update(p: Partial<Work>) {
    put({ ...w, ...p })
  }
  const checkRef = (x: Link) => x.ref.id + ':' + x.ref.kind + ':' + x.ref.version
  const key = w.ref ? w.ref.id + ':' + w.ref.kind + ':' + w.ref.version : ''
  const selected = refs.find((q) => checkRef(q) === key)
  const assisted = !!(selected?.quiz?.helped || selected?.practice?.aided)
  const stale = previous?.ref && !refs.some((q) => checkRef(q) ===
    [previous.ref?.id, previous.ref?.kind, previous.ref?.version].join(':'))
  const eligible = refs.filter(
    (x) =>
      x === selected ||
      (x.label + x.info + x.ref.kind).toLowerCase().includes(query.trim().toLowerCase()),
  )
  const ok =
    w.title.trim() &&
    w.term.trim() &&
    w.skill.trim() &&
    w.role.trim() &&
    (selected || (!stale && w.retained)) &&
    (!assisted || w.help !== '独立完成') &&
    (!previous?.imported || agree)
  async function commit() {
    if (!ok || busy) return
    wait(true)
    const row = {
      ...w,
      title: w.title.trim(),
      imported: false,
      updated: Date.now(),
      ref: selected?.ref || null,
      retained: !selected,
    }
    const done = await change((g) => {
      const next = putWork(g, row)
      return save ? save(next, row) : next
    })
    if (done) {
      notice('成果已保存在个人档案。')
      close()
    } else wait(false)
  }
  return (
    <Modal wide title={previous ? '核对这份成果' : '记录自己的成果'} onClose={close}>
      <div className="stack work-entry">
        {previous?.imported && (
          <Banner>
            来自文件的自述，原附件与权限未随记录导入。重新选择原件，或核对自己有权保留的线下证明。
          </Banner>
        )}
        <div className="week-spec">
          <Input label="成果名称" value={w.title} set={(title) => update({ title })} max={140} />
          <Input label="能力" value={w.skill} set={(skill) => update({ skill })} max={140} />
        </div>
        <div className="week-spec">
          <Input label="学期" value={w.term} set={(term) => update({ term })} max={140} />
          <label className="field">
            参与方式
            <select
              aria-label="参与方式"
              value={w.help}
              onChange={(e) => update({ help: e.target.value as Work['help'] })}
            >
              {levels.map((level) => (
                <option key={level} disabled={assisted && level === '独立完成'}>{level}</option>
              ))}
            </select>
          </label>
        </div>
        <Input
          label="我做了什么"
          value={w.role}
          set={(role) => update({ role })}
          placeholder="个人负责哪一步，如何验证"
          multi={2}
          max={800}
        />
        <Input label="署名" value={w.by} set={(by) => update({ by })} max={140} optional />
        <Input
          label="不足与改进"
          value={w.review}
          set={(review) => update({ review })}
          max={800}
          multi={2}
          optional
        />
        <h3>用什么说明？</h3>
        {refs.length > 12 && <Input label="查找可用记录" value={query} set={filter} max={90} />}
        <label className="field">
          关联本机记录
          <select
            aria-label="关联本机记录"
            value={selected ? key : ''}
            onChange={(e) => {
              const item = refs.find((q) => checkRef(q) === e.target.value)
              update({
                ref: item?.ref || null,
                retained: false,
                help: (item?.quiz?.helped || item?.practice?.aided) && w.help === '独立完成' ? '有提示' : w.help,
              })
            }}
          >
            <option value="">选择一份记录，或确认线下保留</option>
            {eligible.map((x) => (
              <option value={checkRef(x)} key={checkRef(x)}>
                {x.ref.kind} · {x.label.slice(0, 64)}
              </option>
            ))}
          </select>
        </label>
        {selected ? (
          <small>{selected.info}{assisted ? '。曾用提示，请保留真实参与方式。' : ''}</small>
        ) : (
          <>
            {w.ref && (
              <Banner tone="warn">
                原件已更改或不可用。请重新选择有效记录，原版本不会自动沿用。
              </Banner>
            )}
            {stale ? <small>原件失效后不能直接转为线下证明。若另有本人作品，请单独补录。</small> :
            <label className="check">
              <input
                type="checkbox"
                checked={w.retained}
                onChange={(e) => update({ retained: e.target.checked, ref: null })}
              />
              我在线下保留了本人有权使用的证明
            </label>}
          </>
        )}
        {previous?.imported && (
          <label className="check">
            <input type="checkbox" checked={agree} onChange={(e) => check(e.target.checked)} />
            已核对本人的贡献和署名
          </label>
        )}
        <small>只表示本人自述，手动确认不会变成第三方认证。</small>
        <button className="primary" disabled={!ok || busy} onClick={commit}>
          保存成果
        </button>
      </div>
    </Modal>
  )
}
function Adjust({ x, done, close }: { x: Trail; done: number[]; close: () => void }) {
  const { today, change } = useJournal()
  const [prefs, modify] = useState({ start: today, deadline: x.deadline, daily: x.daily })
  const [steps, update] = useState(x.steps)
  let preview: ReturnType<typeof plan> | undefined,
    warning = ''
  try {
    preview = plan({ ...x, steps }, done, prefs.start, prefs.deadline, prefs.daily)
  } catch (e) {
    warning = (e as Error).message
  }
  const next = preview
  return (
    <Modal title="重排剩余任务" onClose={close} wide>
      <div className="stack">
        <p>已有 {done.length} 步附了可用证明，保留原日期和作品。勾选暂缓的步骤，随时可以加回来。</p>
        <Schedule options={prefs} set={(p) => modify({ ...prefs, ...p })} />
        {steps.map(
          (s, i) =>
            !done.includes(i) && (
              <label className="check" key={i}>
                <input
                  type="checkbox"
                  checked={s.waive}
                  onChange={(e) =>
                    update(steps.map((v, k) => (i === k ? { ...v, waive: e.target.checked } : v)))
                  }
                />
                暂缓 {s.label} · {s.minutes} 分钟
              </label>
            ),
        )}
        {next ? (
          <>
            <b>
              剩余 {next.required} 分钟 · {next.short ? '差 ' + next.short + ' 分钟' : '时间足够'}
            </b>
            {next.short > 0 && (
              <>
                <Banner tone="warn">排不下　{next.late.map((s) => s.label).join('、')}</Banner>
                <div className="row wrap">
                  <button
                    className="outline"
                    onClick={() => modify({ ...prefs, deadline: next.extend })}
                  >
                    延至 {next.extend}
                  </button>
                  {next.raise <= 300 && (
                    <button
                      className="outline"
                      onClick={() => modify({ ...prefs, daily: next.raise })}
                    >
                      改为每天 {next.raise} 分钟
                    </button>
                  )}
                </div>
              </>
            )}
            <button
              className="primary"
              onClick={async () => {
                if (await change((g) => putTrail(g, next.trail))) close()
              }}
            >
              确认新安排
            </button>
          </>
        ) : (
          <Banner tone="warn">{warning}</Banner>
        )}
      </div>
    </Modal>
  )
}

function Journey({ x }: { x: Trail }) {
  const { data, refs, change, go, notice } = useJournal()
  const done = credited(x, data, refs)
  const [i, pick] = useState(() => {
    const target = Number(sessionStorage.getItem('step/' + x.id) ?? -1)
    return Number.isInteger(target) && target >= 0 && target < x.steps.length
      ? target
      : Math.max(
          0,
          x.steps.findIndex((v, k) => !done.includes(k) && !v.waive),
        )
  })
  const [panel, show] = useState('')
  const [budget, gap] = useState(10)
  const [mode, style] = useState('可书写')
  const place = useRef<HTMLDivElement>(null)
  const s = x.steps[i]
  const [notes, write] = useState(s.personal)
  const [revision, state] = useState('')
  const [query, search] = useState('')
  const proof = data.works.find((w) => w.id === s.proof)
  const check = inspect(proof, refs)
  const gapText = proof && check.ok ? proofGap(x, s, proof, check.link) : ''
  const chapter = units.get(s.unit)
  function attach(g: Growth, t: Trail, i: number, part: Partial<Step>) {
    const current = g.items.find((v) => v.id === t.id)
    if (!current) throw Error('路线已移除')
    return putTrail(g, {
      ...current,
      steps: current.steps.map((s, k) => (k === i ? { ...s, ...part } : s)),
    })
  }
  function update(value: Partial<Step>) {
    return change((g) => attach(g, x, i, value))
  }
  function to(n: number) {
    sessionStorage.setItem('step/' + x.id, String(n))
    token.current++
    pick(n)
    show('')
    write(x.steps[n].personal)
    state('')
    search('')
    requestAnimationFrame(() => {
      place.current?.focus({ preventScroll: true })
      place.current?.scrollIntoView({ block: 'start' })
    })
  }
  const token = useRef(0)
  async function note(personal: string) {
    const n = ++token.current
    write(personal)
    state('正在保存')
    const ok = await update({ personal })
    if (n === token.current) state(ok ? '已存本机' : '保存失败，请保留文字重试')
  }
  const eligible = panel === 'reuse' ? data.works.flatMap((w) => {
    const { ok, link } = inspect(w, refs)
    if (!ok || !matchesWork(w, link, query)) return []
    const gap = proofGap(x, s, w, link)
    return [{ w, link, gap, rank: rankWork(s, w, link) + (gap ? 4 : 0) }]
  }).sort((a, b) => a.rank - b.rank) : []
  const next = x.steps.findIndex((v, j) => j > i && !done.includes(j) && !v.waive)
  return (
    <div className="journey">
      <div className="path-cover">
        <div>
          <small>
            {x.term} · {x.start} 至 {x.deadline}
          </small>
          <h2>{x.goal}</h2>
          <p>{[x.base, x.tools].filter(Boolean).join(' · ') || x.advice}</p>
        </div>
        <div className="path-tally">
          <b>
            {done.length} <small>/ {x.steps.length}</small>
          </b>
          <small>有实践证明</small>
        </div>
      </div>
      <div className="path-rail">
        <div className="spread">
          <span>每天 {x.daily} 分钟</span>
          <button className="link" onClick={() => show('adjust')}>
            <CalendarDays />
            重排时间
          </button>
        </div>
        <div className="route-line">
          {x.steps.map((item, n) => {
            const ok = done.includes(n)
            return (
              <button
                key={n}
                className={i === n ? 'active' : ''}
                aria-pressed={i === n}
                onClick={() => to(n)}
              >
                <b className={ok ? 'checked' : ''}>{ok ? <Check /> : n + 1}</b>
                <span>
                  {item.label}
                  <small>
                    {ok
                      ? '有证明'
                      : item.proof
                        ? '待补证'
                        : item.waive
                          ? '暂缓'
                          : item.date
                            ? item.date.slice(5) + ' 前'
                            : '待重排'}
                  </small>
                </span>
              </button>
            )
          })}
        </div>
        {!!x.history.length && (
          <details>
            <summary>调整记录 · {x.history.length}</summary>
            {x.history.map((h, i) => (
              <p key={i}>
                {stamp(h.at)} 调整前　{h.start} 至 {h.deadline} · 每天 {h.daily} 分钟
              </p>
            ))}
          </details>
        )}
      </div>
      <div className="path-stage stack" ref={place} tabIndex={-1}>
        <small>
          第 {i + 1} 步　/　{s.minutes} 分钟 · {s.date || '未安排'}
        </small>
        <h2>{s.label}</h2>
        <p>{s.task}</p>
        <div className="pass-criterion">
          <FileCheck2 />
          <div>
            <b>完成标准</b>
            <p>{s.check}</p>
          </div>
        </div>
        <div className="row wrap">
          {chapter && (
            <button className="primary" onClick={() => go('reader/' + s.unit)}>
              <BookOpen />
              {chapter.topic}
            </button>
          )}
          <button
            className="outline"
            onClick={() =>
              go(x.topic === 'portrait' ? 'films' : x.topic === 'analysis' ? 'labs' : 'projects')
            }
          >
            {x.topic === 'portrait'
              ? '对照两次作品'
              : x.topic === 'analysis'
                ? '打开实验'
                : '打开学习项目'}{' '}
            <ChevronRight />
          </button>
        </div>
        <details className="short-practice">
          <summary>
            <Clock3 /> 只有几分钟，做什么？
          </summary>
          <div className="week-spec">
            <label className="field">
              空档
              <select
                aria-label="空档"
                value={budget}
                onChange={(e) => gap(Number(e.target.value))}
              >
                {[1, 3, 5, 8, 10, 20, 30, 45, 60].map((m) => (
                  <option key={m} value={m}>
                    {m} 分钟
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              场景
              <select aria-label="场景" value={mode} onChange={(e) => style(e.target.value)}>
                {['可书写', '静音阅读', '只听'].map((m) => (
                  <option key={m}>{m}</option>
                ))}
              </select>
            </label>
          </div>
          <p>
            {mode === '只听'
              ? '回听自己的录课或网课标记，结束后说出一条仍需验证的条件。'
              : budget === 1
                ? '合上资料，回忆这一步要解决的问题。'
                : budget <= 8
                  ? chapter?.questions[0].prompt || '先指出一个会让本步失败的条件，再想想如何检验。'
                  : mode === '静音阅读'
                    ? chapter?.example || s.check
                    : budget >= s.minutes
                      ? s.task
                      : '先记录输入与限制，留下一处待验证的细节。'}
          </p>
          {mode === '只听' && (
            <button className="link" onClick={() => go('films')}>
              回听本机片段
            </button>
          )}
          <small>临时练习可以留在本步笔记里，不会自动算作完成。</small>
        </details>
        <Input
          label="本步草稿与下一件事"
          value={notes}
          set={note}
          multi={3}
          max={2000}
          help={revision}
        />
        <div className="path-proof">
          <div className="spread">
            <b>{proof?.title || '实践证明'}</b>
            <small>{check.text}</small>
          </div>
          {proof && check.ok && <p>{proof.role} · {participation(proof, check.link)}</p>}
          {gapText && <Banner tone="warn">{gapText}</Banner>}
          {!check.ok && <small>缺少可用证明，暂不判断是否掌握。</small>}
          {check.link && (
            <button className="link" onClick={() => go(check.link!.route)}>
              查看原始记录 <ArrowRight />
            </button>
          )}
          <div className="row wrap">
            <button className="primary" onClick={() => show('work')}>
              <Plus />
              留一份成果
            </button>
            <button className="outline" onClick={() => show('reuse')}>
              用已有作品
            </button>
            {s.proof && (
              <button className="link" onClick={() => update({ proof: '' })}>
                取消关联
              </button>
            )}
          </div>
        </div>
        <div className="spread">
          <button className="link" disabled={i === 0} onClick={() => to(i - 1)}>
            上一步
          </button>
          <button className="link" onClick={() => go('portfolio')}>
            成长档案
          </button>
          {next !== -1 && (
            <button className="link" onClick={() => to(next)}>
              下个待办 <ArrowRight />
            </button>
          )}
        </div>
        <small>{x.advice} 进度基于自述与关联状态，不代表独立掌握。</small>
        <button className="link" onClick={() => show('remove')}>
          移除路线
        </button>
      </div>
      {panel === 'work' && (
        <NewWork
          skill={s.label}
          term={x.term}
          close={() => show('')}
          save={(g, w) => attach(g, x, i, { proof: w.id, waive: false })}
        />
      )}
      {panel === 'adjust' && <Adjust x={x} done={done} close={() => show('')} />}
      {panel === 'reuse' && (
        <Modal title="核对旧成果能否覆盖这一步" onClose={() => show('')}>
          <p>{s.check}</p>
          <Input label="按学期、能力或标题找作品" value={query} set={search} max={100} />
          <small>也可输入课程或本人分工。相近能力优先，是否达到本步标准由你核对。</small>
          {eligible.slice(0, 40).map(({ w, link, gap }) => (
            <div className="term-quote" key={w.id}>
              <b>{w.title}</b>
              <small>
                {w.term} · {w.skill} · {w.help} · {participation(w, link)}
              </small>
              <p>{w.role}</p>
              {link?.quiz && <small>{link.info}</small>}
              {gap && <p>{gap}</p>}
              <button
                className="link"
                onClick={async () => {
                  if (await update({ proof: w.id, waive: false })) {
                    show('')
                    notice('已附上旧成果，参与方式仍按原记录。')
                  }
                }}
              >
                {gap ? '只记录练习，不抵扣本步' : '符合本步标准，关联此项'}
              </button>
            </div>
          ))}
          {eligible.length > 40 && <small>先显示 40 条，可按学期或分工继续查找。</small>}
          {!eligible.length && <p>没有符合条件的可用作品。检查关联资料，或先补一条独立记录。</p>}
        </Modal>
      )}
      {panel === 'remove' && (
        <Modal title="移除整条路线？" onClose={() => show('')}>
          <p>移除所有步骤、草稿与调整记录。已录入成长档案的作品保留。</p>
          <button
            className="primary"
            onClick={async () => {
              if (await change((g) => removeGrowth(g, x.id))) go('paths')
            }}
          >
            确认移除路线
          </button>
        </Modal>
      )}
    </div>
  )
}
function Collection() {
  const { today, refs, data, change, notice, go, lib } = useJournal()
  const [term, select] = useState(''),
    [selected, pick] = useState<string[]>([])
  const [panel, show] = useState(''),
    [resume, mode] = useState(true)
  const [message, say] = useState(''),
    [query, filter] = useState('')
  const edit = data.works.find((w) => w.id === panel)
  const [incoming, load] = useState<unknown>()
  const [lane, setLane] = useState('')
  const records = data.works.map((w) => {
    const status = inspect(w, refs)
    const kind = status.ok || status.text.startsWith('仅观摩') ? participation(w, status.link) : '待核实'
    return {w,status,kind}
  })
  const filtered = records.filter(({w,status}) =>
    (!term || w.term === term) && matchesWork(w, status.link, query),
  )
  const works = filtered.filter((row) => !lane || row.kind === lane)
  const sharing = records.filter(({w,status}) => selected.includes(w.id) && status.ok).map(row=>row.w)
  const hidden = sharing.length - works.filter(({w,status}) => status.ok && selected.includes(w.id)).length
  const notify = records.find(({w,status})=>panel==='notify/'+w.id && canNotify(w,status.ok))?.w
  const recall = records.find(({w})=>panel==='recall/'+w.id && w.imported)?.w
  const preview = sharing.length ? toFile(sharing, refs) : undefined
  async function exportSelected(archive: boolean, publicRoles?: Record<string,string>) {
    if (!preview || (archive && resume)) return
    try {
      const current = await loadLibrary()
      const ids = new Set(sharing.map((w) => w.id))
      const rows = current.growth.works.filter((w) => ids.has(w.id))
      const links = sources(current)
      const fresh = toFile(rows, links)
      if (current.rev !== lib.rev || JSON.stringify(fresh) !== JSON.stringify(preview))
        throw Error()
      if (publicRoles)
        download(
          new Blob([publicText(rows, links, publicRoles)], { type: 'text/plain' }),
          '拾问-公开作品选录.txt',
        )
      else if (archive)
        download(
          new Blob([JSON.stringify(fresh)], { type: 'application/json' }),
          '拾问-个人档案.swfolio',
        )
      else
        download(
          new Blob([portfolio(fresh, resume)], { type: 'text/plain' }),
          '拾问-个人经历.txt',
        )
    } catch {
      show('')
      notice('资料或贡献记录已变化，请重新预览并核对。')
    }
  }
  const summary = incoming ? importWorks(data, incoming) : undefined
  async function read(file?: File) {
    if (!file) return
    say('')
    load(undefined)
    try {
      if (file.size > 3000000) throw Error()
      const raw = JSON.parse(await file.text())
      importWorks(data, raw)
      load(raw)
    } catch {
      say('无法读入，请选择拾问导出的 .swfolio 文件，最多 3 MB。')
    }
  }
  async function accept() {
    if (!incoming) return
    if (await change((g) => importWorks(g, incoming).next)) {
      load(undefined)
      say('已导入，线下证明需要重新核对。')
    }
  }
  // Omit the private list while a public preview is open, including full-page screenshots.
  if (panel === 'public' && preview) return (
    <PublicCards
      key={sharing.map((w)=>w.id+'/'+w.updated).join(',')}
      rows={sharing}
      links={refs}
      close={()=>show('')}
      save={(roles)=>void exportSelected(false, roles)}
    />
  )
  return (
    <section className="stack">
      <div className="spread">
        <button className="primary" onClick={() => show('new')}>
          <NotebookPen />
          补录成果
        </button>
        <button className="link" onClick={() => go('paths')}>
          我的路线 <ArrowRight />
        </button>
      </div>
      <div className="week-spec">
        <label className="field">
          查看学期
          <select
            aria-label="查看学期"
            value={term}
            onChange={(e) => {
              select(e.target.value)
              setLane('')
            }}
          >
            <option value="">全部学期</option>
            {[...new Set(data.works.map((v) => v.term))].map((t) => (
              <option key={t}>{t}</option>
            ))}
          </select>
        </label>
        <Input
          label="查能力或贡献"
          value={query}
          set={(v) => {
            filter(v)
            setLane('')
          }}
          max={100}
        />
      </div>
      <Involvement kinds={filtered.map(row=>row.kind)} lane={lane} select={setLane} />
      {filtered.length>0 && <small>按参与记录区分，不能据此认定独立掌握。查找也可输入学期、课程或分工。</small>}
      <div className="spread">
        <span>
          共 {works.length} 条 · 可选 {works.filter((row) => row.status.ok).length} 条
        </span>
        <button className="outline" disabled={!sharing.length} onClick={() => {mode(true);show('preview')}}>
          <Download />
          预览所选 {sharing.length} 条
        </button>
      </div>
      {sharing.length>0 && <aside className="folio-picks">
        <div className="spread">
          <b>本次选录 · {sharing.length} 条</b>
          <button className="link" onClick={()=>pick([])}>清空选择</button>
        </div>
        {hidden>0 && <small>已选中 {hidden} 条不在当前筛选范围</small>}
        <ol>{sharing.map((w) => <li key={w.id}>
          <span>{w.term} · {w.title}</span>
          <button className="link" aria-label={'取消选入 '+w.title}
            onClick={()=>pick(selected.filter(id=>id!==w.id))}>移出</button>
        </li>)}</ol>
        <button className="primary" onClick={()=>show('public')}>预览公开版</button>
      </aside>}
      {message && <Banner>{message}</Banner>}
      <div className="folio-wall">
        {works.map(({w,status,kind}) => {
          return (
            <article className="folio-leaf" key={w.id}>
              <div className="spread">
                <small>
                  {w.term}　/　{w.skill}
                </small>
                <label className="check">
                  <input
                    type="checkbox"
                    disabled={!status.ok || (!selected.includes(w.id) && selected.length >= 200)}
                    checked={status.ok && selected.includes(w.id)}
                    onChange={(e) =>
                      pick(
                        e.target.checked ? [...selected, w.id] : selected.filter((k) => w.id !== k),
                      )
                    }
                  />
                  选入
                </label>
              </div>
              <h3>{w.title}</h3>
              <p>{w.role}</p>
              <strong>{status.text}</strong>
              <small>{kind} · 版本 {stamp(w.updated)}{w.imported ? ' · 原署名 ' + (w.by || '未填写') : ''}</small>
              <div className="folio-steps">
                {data.items.flatMap((t) => t.steps.flatMap((step, index) =>
                  step.proof === w.id ? [<button key={t.id+':'+index} className="link" onClick={() => {
                    sessionStorage.setItem('step/'+t.id,String(index))
                    go('paths/'+t.id)
                  }}>
                    {t.goal} · {step.label} · {!status.ok ? '待补证' : proofGap(t,step,w,status.link) ? '需复测' : '已关联'}
                  </button>] : [],
                ))}
              </div>
              {status.link && (
                <button className="link" onClick={() => go(status.link!.route)}>
                  {status.link.info} <ChevronRight />
                </button>
              )}
              <div className="row wrap">
                <button className="link" onClick={() => show(w.id)}>
                  核对与更正
                </button>
                {w.imported ? null : !w.revoked ? (
                  <button
                    className="link"
                    onClick={async () => {
                      if (
                        await change((g) =>
                          putWork(g, { ...w, revoked: true, updated: Date.now() }),
                        )
                      )
                        pick(selected.filter((v) => v !== w.id))
                    }}
                  >
                    撤回展示
                  </button>
                ) : (
                  <button
                    className="link"
                    onClick={() =>
                      change((g) => putWork(g, { ...w, revoked: false, updated: Date.now() }))
                    }
                  >
                    恢复展示
                  </button>
                )}
                {canNotify(w,status.ok) && <button className="link" onClick={()=>show('notify/'+w.id)}>通知旧副本</button>}
                {w.imported && <button className="link" onClick={()=>show('recall/'+w.id)}>核对撤回</button>}
                <button className="link" onClick={() => show('drop-' + w.id)}>
                  删除证明
                </button>
              </div>
            </article>
          )
        })}
      </div>
      {!works.length && (
        <Banner>没有对应经历。可以补录自己负责的部分，或者沿学习路线提交本步作品。</Banner>
      )}
      <aside className="term-hint">
        <h3>带回自己的档案</h3>
        <p>
          导入拾问 .swfolio，按记录编号合并。同编号内容不同时保留本机版本，已删除的记录不会恢复。
        </p>
        <label className="field">
          选择档案文件
          <input
            aria-label="选择档案文件"
            type="file"
            accept=".swfolio"
            onChange={(e) => {
              void read(e.target.files?.[0])
              e.target.value = ''
            }}
          />
        </label>
      </aside>
      {summary && (
        <Modal title="合并前核对" onClose={() => load(undefined)}>
          <p>
            可添加 {summary.added} 条 · 已存在或已删 {summary.duplicates} 条 · 内容冲突{' '}
            {summary.conflicts} 条
          </p>
          {summary.next.works.slice(0, summary.added).map((v) => (
            <p key={v.id}>
              {v.term} · {v.title}
            </p>
          ))}
          <p>导入内容先按未核对处理，不会取代已有证明。</p>
          <button className="primary" disabled={!summary.added} onClick={accept}>
            确认导入档案
          </button>
        </Modal>
      )}
      {notify && <NotifyWithdrawal work={notify} close={()=>show('')}/>}
      {recall && <RecallCopy work={recall} close={()=>show('')} change={change}/>}
      {panel === 'preview' && preview && (
        <Modal title="检查导出内容" onClose={() => show('')} wide>
          <label className="check">
            <input type="checkbox" checked={resume} onChange={(e) => mode(e.target.checked)} />
            简历节选，隐藏署名与个人复盘
          </label>
          <p>
            这里仍包含手填内容，文件未加密。给他人看时建议选公开版。撤回展示不会收回已下载的文件。
          </p>
          <pre className="proof-text">{portfolio(preview, resume)}</pre>
          <button
            className="primary"
            onClick={() => void exportSelected(false)}
          >
            导出文字
          </button>
          {!resume && (
            <>
              <p>可重导入的版本另含本人选中记录的编号和时间，不包含原件、私有路径和权限。</p>
              <button
                className="outline"
                onClick={() => void exportSelected(true)}
              >
                下载个人档案
              </button>
            </>
          )}
        </Modal>
      )}
      {(panel === 'new' || edit) && (
        <NewWork term={courseTerm(today)} skill="" previous={edit} close={() => show('')} />
      )}
      {panel.startsWith('drop-') && (
        <Modal title="删除自己的证明？" onClose={() => show('')}>
          <p>关联路线将显示待补证。独立原件与已经导出的文件不变。</p>
          <button
            className="primary"
            onClick={async () => {
              if (await change((g) => removeGrowth(g, panel.slice(5)))) {
                notice('证明已移除')
                show('')
              }
            }}
          >
            确认删除证明
          </button>
        </Modal>
      )}
    </section>
  )
}

function Preclass({ task }: { task: Todo }) {
  const { lib, data, go, change } = useJournal()
  const { earlier, current, latest: last, active, changed } = lessonState(task, data.previews)
  const match = changed ? undefined : allUnits.find((u) => task.title.includes(u.topic))
  const [unit, pick] = useState(last?.unit || match?.id || '')
  const [replace, approve] = useState('')
  const row = current.find((x) => x.unit === unit)
  const stale =
    !row && earlier.some((x) => x.day === task.date && x.unit === unit) && replace !== unit
  const suggestion = previewFor(unit, lib.hand)
  const [reply, type] = useState(row?.reply || '')
  const [show, reveal] = useState(!!row?.score && row.score !== '跳过')
  const question = suggestion?.question
  function store(reply: string, score: Preview['score']) {
    return change((g) =>
      putPreview(g, {
        id: task.id,
        day: task.date,
        title: task.title,
        unit,
        reply,
        score,
        updated: Date.now(),
      }),
    )
  }
  return (
    <div className="stack">
      <h2>{task.title}</h2>
      <small>
        {task.course} · {task.date} {task.time} · 课前自评单独记录，不计作正式答卷。
      </small>
      {!active ? (
        <Banner>本次安排已结束或取消，预习不再提醒。</Banner>
      ) : (
        <>
          {changed && <Banner>上课安排已变，旧预习不再提醒。请按新通知重选章节。</Banner>}
          <label className="field">
            本节范围
            <select
              aria-label="本节范围"
              value={unit}
              onChange={(e) => {
                const u = e.target.value
                pick(u)
                approve('')
                const stored = current.find((x) => x.unit === u)
                type(stored?.reply || '')
                reveal(!!stored?.score && stored.score !== '跳过')
              }}
            >
              <option value="">选择对应章节</option>
              {subjects.map((b) => (
                <optgroup label={b.name} key={b.id}>
                  {b.chapters.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.topic}
                    </option>
                  ))}
                </optgroup>
              ))}
            </select>
          </label>
          {suggestion?.held ? (
            <Banner>待补章节有未交卷练习，请交卷后再看课前题与解析。</Banner>
          ) : stale ? (
            <div className="stack">
              <p>今天同一章节已有调课前的尝试。再次作答会替换这一份记录。</p>
              <button className="outline" onClick={() => approve(unit)}>
                开始本次预习
              </button>
            </div>
          ) : (
            suggestion &&
            question && (
              <>
                <div className="path-preview stack">
                  <small>
                    先查一处基础 · {suggestion.why} · 读两分钟，独立试答两分钟，再用一分钟核对
                  </small>
                  <h3>{suggestion.item.topic}</h3>
                  <p>{suggestion.item.idea}</p>
                  <p>{suggestion.item.example}</p>
                  <b>{question.prompt}</b>
                  <Input
                    label="我的课前尝试"
                    value={reply}
                    set={(v) => {
                      type(v)
                      reveal(false)
                      void store(v, '')
                    }}
                    max={800}
                    multi={2}
                  />
                  {show ? (
                    <>
                      <p>
                        参考　{question.answer}。{question.why}
                      </p>
                      <div className="row wrap">
                        <button className="outline" onClick={() => store(reply, '复习')}>
                          还要复习
                        </button>
                        <button className="outline" onClick={() => store(reply, '了解')}>
                          已经了解
                        </button>
                        <button className="link" onClick={() => go('reader/' + suggestion.item.id)}>
                          去补这章
                        </button>
                      </div>
                    </>
                  ) : (
                    <div className="row wrap">
                      <button
                        className="primary"
                        disabled={!reply.trim()}
                        onClick={() => reveal(true)}
                      >
                        核对课前题
                      </button>
                      <button className="link" onClick={() => store(reply, '跳过')}>
                        跳过预习
                      </button>
                    </div>
                  )}
                </div>
                <button className="link" onClick={() => go('reader/' + unit)}>
                  直接去本节讲义 <ArrowRight />
                </button>
              </>
            )
          )}
        </>
      )}
      {!!earlier.length && <h3>历次预习</h3>}
      {earlier.map((q) => (
        <p key={q.day + q.unit}>
          {!current.includes(q) && '调课前 · '}
          {q.day}　{units.get(q.unit)?.topic || q.title} · {q.score || '草稿'}　{q.reply}
        </p>
      ))}
    </div>
  )
}
export default function Pathway() {
  const { route, id, data, refs, lib, go } = useJournal()
  const x = data.items.find((t) => t.id === id)
  const task = lib.term.tasks.find((t) => t.id === id)
  const upcoming = route === 'preclass' && !id ? upcomingLessons(lib.term.tasks) : []
  if (route === 'paths' && id === 'works') return <ProjectCourse />
  return (
    <div className="pathway">
      <Title
        title={
          route === 'portfolio'
            ? '成长档案'
            : route === 'preclass'
              ? '五分钟预习'
              : id.startsWith('new')
                ? '设计学习路线'
                : x
                  ? '沿路线学习'
                  : '学习路线'
        }
        back={
          route === 'preclass' ? 'agenda/' + id : route === 'portfolio' || !id ? 'today' : 'paths'
        }
      />
      {route === 'portfolio' ? (
        <Collection />
      ) : route === 'preclass' ? (
        task ? (
          <Preclass key={task.id + '-' + lessonVersion(task)} task={task} />
        ) : !id ? (
          <div className="stack">
            <h2>哪一讲要预习？</h2>
            {!upcoming.length && <p>先从课表或通知中记下上课安排，再选章节核对基础。</p>}
            {upcoming.map((t, i) => (
              <button className="route-card" key={t.id} onClick={() => go('preclass/' + t.id)}>
                <strong>
                  {i === 0 && t.kind === '上课' ? '下一课 · ' : ''}
                  {t.title}
                </strong>
                <small>
                  {t.course} · {t.date} {t.time} · {lessonState(t, data.previews).status}
                </small>
              </button>
            ))}
            <button className="soft" onClick={() => go('agenda/notice')}>
              从课表或通知新建
            </button>
            <button className="link" onClick={() => go('resources')}>
              先读一章讲义
            </button>
          </div>
        ) : (
          <Banner>安排已移除，不能继续这项预习。</Banner>
        )
      ) : id.startsWith('new') ? (
        <Form />
      ) : x ? (
        <Journey x={x} />
      ) : (
        <>
          <div className="path-grid">
            <section className="stack">
              <div className="spread">
                <button className="primary" onClick={() => go('paths/new')}>
                  <Plus />
                  新路线
                </button>
                <button className="link" onClick={() => go('portfolio')}>
                  <GraduationCap />
                  成长档案
                </button>
              </div>
              <ProjectLink />
              {data.items.map((t) => {
                const done = credited(t, data, refs)
                const next = t.steps.find((s, i) => !done.includes(i) && !s.waive)
                return (
                  <button className="route-card" key={t.id} onClick={() => go('paths/' + t.id)}>
                    <small>
                      {t.term} · {t.deadline} 前
                    </small>
                    <b>
                      {t.goal}
                      <ChevronRight />
                    </b>
                    <progress value={done.length} max={t.steps.length} />
                    <span>
                      {done.length} / {t.steps.length} 步有证明 ·{' '}
                      {next ? '接着做 ' + next.label : '可以检查作品了'}
                    </span>
                  </button>
                )
              })}
              {!data.items.length && (
                <div className="path-intro">
                  <Route />
                  <h2>想学会什么？</h2>
                  <p>写下你最终想交出的作品。把每一步落到一次练习上，已有成果也可作为证明。</p>
                  <button className="outline" onClick={() => go('paths/new')}>
                    从目标开始 <ArrowRight />
                  </button>
                </div>
              )}
            </section>
            <aside className="stack">
              <h3>可直接选用</h3>
              {patterns.slice(0, 4).map((x) => (
                <details key={x.id} className="path-example">
                  <summary>
                    {x.name}　·　{x.stages.length} 步
                  </summary>
                  <p>{x.advice}</p>
                  <ol>
                    {x.stages.map((v) => (
                      <li key={v.label}>
                        {v.label}　{v.minutes} 分钟
                      </li>
                    ))}
                  </ol>
                  <button className="link" onClick={() => go('paths/new-' + x.id)}>
                    用这条路线
                  </button>
                </details>
              ))}
              <p>另外可按十二门公共资料的章节安排复习，或自己写出任务和检查标准。</p>
            </aside>
          </div>
        </>
      )}
    </div>
  )
}
