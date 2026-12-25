import ExperimentDesk from './experiment-desk.tsx'
import { ProgramDesk } from './program-desk.tsx'
import { beginExperiment, methods } from './experiments.ts'
import FieldDesk from './field-desk.tsx'
import { countSheetFor } from './counts.ts'
import { MapPin } from 'lucide-react'
import { createProject } from './studio.ts'
import { useProject } from './method-links.tsx'
import { useEffect, useRef, useState } from 'react'
import {
  StepBack,
  StepForward,
  RotateCcw,
  ArrowRight,
  Check,
  FlaskConical,
  Trash2,
  Copy,
  Lightbulb,
  BookOpenCheck,
  ChartNoAxesCombined,
  ChevronRight,
  CodeXml,
  Quote,
} from 'lucide-react'
import { Banner, Title, useApp, usePrevent } from './ui.tsx'
import { stamp } from './model.ts'
import { growth } from './lab.ts'
import {
  trace,
  chart,
  freshChart,
  sheetFor,
  finite,
  frames,
  compareSheet,
  firstMiss,
  step,
  moveLoop,
  predict,
  monthNames,
  percent,
  valuesOf,
  assess,
  type Trace,
  type Work,
  type Sheet,
  type ChangeLab,
} from './traces.ts'

type Props<T> = { w: T; set: (v: T) => void; create: (v: Work) => void; demo: boolean }
function Timeline({ w, set, create, demo }: Props<Trace>) {
  const rows = frames(w.raw)
  const at = Math.min(w.index, rows.length)
  const current = rows[at - 1],
    next = rows[at]
  const answer = w.log.findLast((x) => x.i === at)
  const miss = firstMiss(w)
  const compare = compareSheet(w)
  const edited = w.raw !== w.input,
    ready = frames(w.input).length > 0
  const loaded = w.lineByLine && w.loaded && !!next
  const col = loaded ? 2 : at ? 3 : 1
  const ys = rows.map((row) => row.km)
  function seek(n: number) {
    set(step(w, n))
  }
  const printed = w.done && !next && !!current
  const frame = useRef<HTMLDivElement>(null)
  function directed(n: number) {
    seek(n)
    requestAnimationFrame(() => {
      frame.current?.focus({ preventScroll: true })
      frame.current?.scrollIntoView({ block: 'center' })
    })
  }
  function move(dir: 1 | -1) {
    set(moveLoop(w, dir))
    requestAnimationFrame(() => {
      frame.current?.focus({ preventScroll: true })
      frame.current?.scrollIntoView({ block: 'center' })
    })
  }
  function submit() {
    if (!ready || !edited) return
    if (demo || w.peek > 0 || w.note || w.log.length) create(trace(w.input))
    else set(trace(w.input))
  }
  return (
    <section className="trace-work">
      <div className="spread">
        <button
          className="outline"
          onClick={() => create({ ...trace(), program: { history: [] } })}
        >
          <CodeXml size={18} />
          推演我的 Python
        </button>
        <small>带自己的列表、初值和循环范围</small>
      </div>
      <div className="sim-frame" ref={frame} tabIndex={-1} aria-label="当前循环和变量">
        <div className="sim-head">
          <span>
            <i /> PYTHON　/　循环求和
          </span>
          <span>
            第 {at + (loaded ? 1 : 0)} / {rows.length} 轮
          </span>
        </div>
        <div className="code-pane">
          {[
            <>
              <em>total</em> = <b>0</b>
            </>,
            <>
              <i>for</i> <em>km</em> <i>in</i> [
              {ys.map((n, i) => (
                <span key={i}>
                  {i ? ', ' : ''}
                  <b className={at + (loaded ? 1 : 0) === i + 1 ? 'hot' : ''}>{n}</b>
                </span>
              ))}
              ]:
            </>,
            <>
              {'    '}
              <em>total</em> += <em>km</em>
            </>,
            <>
              <i>print</i>(total)
            </>,
          ].map((line, i) => (
            <div
              key={i}
              aria-current={(printed ? 4 : col) === i + 1 ? 'step' : undefined}
              className={(printed ? 4 : col) === i + 1 ? 'hot-line' : ''}
            >
              <small>{i + 1}</small>
              <code>{line}</code>
            </div>
          ))}
        </div>
        <output className="trace-read" aria-live="polite">
          <span>
            {printed
              ? '输出'
              : loaded
                ? 'km = ' + next.km
                : current
                  ? 'km = ' + current.km
                  : '初始化'}
          </span>
          <strong>
            {printed
              ? current.total
              : loaded
                ? 'total 仍为 ' + next.prev
                : current
                  ? current.prev +
                    ' + ' +
                    (current.km < 0 ? '(' + current.km + ')' : current.km) +
                    ' → ' +
                    current.total
                  : 'total = 0'}
          </strong>
        </output>
        <div className="trace-cursor">
          <span>
            {printed
              ? '已输出结果'
              : loaded
                ? '刚取值 · 下一行再累加'
                : !current
                  ? '刚初始化 · 准备取值'
                  : next
                    ? '刚累加 · 下轮取 ' + next.km
                    : '累加结束 · 下一步输出'}
          </span>
          <button
            aria-pressed={!!w.lineByLine}
            onClick={() => set({ ...w, lineByLine: !w.lineByLine, loaded: false })}
          >
            {w.lineByLine ? '切回整轮' : '拆开取值和累加'}
          </button>
        </div>
        <div className="sim-track">
          {rows.map((row) => (
            <button
              key={row.i}
              aria-label={'查看第' + row.i + '轮'}
              aria-pressed={row.i === at + (loaded ? 1 : 0)}
              className={row.i <= at ? 'reached' : ''}
              onClick={() => directed(row.i)}
            >
              <small>#{row.i}</small>
              <span>{row.km}</span>
            </button>
          ))}
        </div>
        <div className="sim-actions">
          <button aria-label="回到开头" onClick={() => directed(0)} disabled={!at && !loaded}>
            <RotateCcw />
          </button>
          <button onClick={() => move(-1)} disabled={!printed && !loaded && at < 1}>
            <StepBack />
            上一步
          </button>
          <button className="shine" onClick={() => move(1)} disabled={!rows.length || printed}>
            {next ? '下一步' : '看输出'}
            <StepForward />
          </button>
        </div>
      </div>
      <div className="trace-side">
        {next ? (
          <form
            className="guess-line"
            onSubmit={(e) => {
              e.preventDefault()
              if (w.guess.trim() && finite(w.guess) !== null) set(predict(w))
            }}
          >
            <label htmlFor="step-estimate">
              {w.peek >= next.i ? '回看' : '先猜'}第 {next.i} 轮之后的 total
            </label>
            <div className="row">
              <input
                id="step-estimate"
                aria-label="预测累计值"
                value={w.guess}
                autoComplete="off"
                maxLength={48}
                placeholder="累计值"
                onChange={(e) => set({ ...w, guess: e.target.value })}
              />
              <button className="primary" disabled={finite(w.guess) === null}>
                验证并前进
              </button>
            </div>
            {w.guess && finite(w.guess) === null && <small>填数字，最多三位小数。</small>}
          </form>
        ) : (
          current && (
            <p className="bench-line">
              <Check /> 循环结束 · 最后累计 {current.total}，再运行第 4 行。
            </p>
          )
        )}
        {current && answer && (
          <div
            className={'answerline ' + (finite(answer.raw) === current.total ? 'right' : '')}
            role="status"
          >
            {answer.seen ? '回看后填' : '你预测'} {answer.raw}。
            {finite(answer.raw) === current.total
              ? '和累计值相符。'
              : '这一步要保留上一轮的 ' + current.prev + '，再加上 ' + current.km + '。'}
          </div>
        )}
        {miss && (
          <button className="link" onClick={() => directed(miss.i)}>
            首次偏差在第 {miss.i} 轮 · 查看 {miss.raw} 为什么不对 <ArrowRight />
          </button>
        )}
        <div className="bench-strip">
          <label htmlFor="distance">
            换一组里程 <small>最多 30 个，逗号或空格分开</small>
          </label>
          <div className="row">
            <input
              id="distance"
              aria-label="每次跑步公里数"
              value={w.input}
              onChange={(e) => set({ ...w, input: e.target.value })}
              maxLength={600}
            />
            <button className="outline" onClick={submit} disabled={!edited || !ready}>
              {demo ? '用我的数据' : w.peek || w.note ? '另开一组' : '更新'}
            </button>
          </div>
          {!ready && (
            <small className="warn-ink">用 1–30 个数，每个不超过一百万，最多三位小数。</small>
          )}
        </div>
        <div className="bench-strip">
          <label htmlFor="paper">
            对一下我的演算 <small>按顺序填各轮累计值</small>
          </label>
          <div className="row">
            <input
              id="paper"
              aria-label="我算的每轮累计"
              placeholder="如 3, 8, 10, 17"
              maxLength={600}
              value={w.worksheet}
              onChange={(e) => set({ ...w, worksheet: e.target.value, compare: false })}
            />
            <button
              className="outline"
              disabled={!w.worksheet.trim()}
              onClick={() =>
                set({
                  ...w,
                  compare: true,
                  peek: compare.valid ? Math.max(w.peek, compare.at || rows.length) : w.peek,
                })
              }
            >
              找偏差
            </button>
          </div>
          {w.compare &&
            (!compare.valid ? (
              <p>本次需要 {rows.length} 个累计数。检查个数和格式。</p>
            ) : compare.at ? (
              <button className="link" onClick={() => directed(compare.at)}>
                第 {compare.at} 轮开始不同 · 你算出 {compare.submitted}，实际 {compare.expected}
                。回到这一轮
              </button>
            ) : (
              <p>逐轮都一致。</p>
            ))}
        </div>
        <small>固定求和程序，默认一步一轮。限定三位小数，采用十进制计算，不执行任意代码。</small>
        {!demo && (
          <label className="labtext">
            复盘一行
            <textarea
              aria-label="复盘一行"
              maxLength={600}
              rows={2}
              value={w.note}
              placeholder="在哪一轮忽略了上次的值？"
              onChange={(e) => set({ ...w, note: e.target.value })}
            />
          </label>
        )}
      </div>
    </section>
  )
}

function Chart({ w, set, create, demo }: Props<ChangeLab>) {
  const ns = valuesOf(w)
  const labels = monthNames(w.month)
  const [open, show] = useState(false)
  const [edit, join] = useState(w.data)
  const [goal, choose] = useState(w.target)
  const [month, pick] = useState(w.month)
  const initial = chart(edit, goal === 'year', month, w.unit)
  const update = valuesOf(initial)
  const forecast = finite(w.changed)
  const mod = forecast !== null && forecast >= 0 && forecast <= 1e6 ? forecast : null
  if (!ns)
    return (
      <button className="outline" onClick={() => set(chart())}>
        数据有误，恢复三个初值
      </button>
    )
  const [year, prev, current] = ns
  const max = Math.max(...ns, 1)
  const asked = w.feedback === 'probe'
  const done = w.feedback !== '' && !asked
  const comparing = w.detail && done
  const selected = w.chosen === 'year' ? 0 : w.chosen === 'month' ? 1 : -1
  const correct = w.target === 'year' ? 0 : 1
  const reset = (patch: Partial<ChangeLab>) =>
    set({
      ...w,
      feedback: '',
      asking: false,
      detail: false,
      follow: '',
      forecast: '',
      changed: w.data[0],
      ...patch,
    })
  const base = correct ? prev : year
  const message =
    w.feedback === 'clear'
      ? '选对了比较对象，无需追加追问。'
      : w.feedback === 'wrong'
        ? base === 0
          ? '基数为 0，普通增长率无定义。'
          : selected >= 0 && selected !== correct
            ? '先检查比较月份。你选了另一个时间跨度。'
            : '先算差值，再除以比较月份的 ' + base + '，最后乘 100%。'
        : w.feedback === 'reason'
          ? '数值对了，但依据和时间跨度没有对上。再选一次月份。'
          : '数值相符，比较对象暂未核实。'
  const kind = w.target === 'month' ? '环比' : '同比'
  const trial = () =>
    demo && !w.transfer
      ? set(chart(['500', '400', '460'], false, 5, '册', true))
      : create(freshChart())
  const after = forecast === null ? year : forecast
  const annual = growth(current, year)
  const monthly = growth(current, prev)
  const changed = growth(current, after)
  return (
    <div className="chart-work">
      <div className="time-chart">
        <div className="spread">
          <span>比较基准　/　{kind}</span>
          <small>单位　{w.unit}</small>
        </div>
        <h2>
          今年 {w.month} 月的{w.unit === '件' ? '销量' : w.unit === '册' ? '借阅量' : '访问量'}
          {kind}增长了多少？
        </h2>
        <p>{done ? '对照起点，核算两条路径。' : '点选用来比较的月份，也可以直接作答。'}</p>
        <div className="bars">
          {ns.map((x, i) => {
            const val = i === 0 && comparing && mod !== null ? mod : x
            const tall = Math.max(max, comparing ? (mod ?? 0) : 0)
            return (
              <button
                key={i}
                aria-label={i === 2 ? labels[i] + '本期' : '选' + labels[i] + '作基数'}
                aria-pressed={i === selected}
                disabled={i === 2 || done}
                onClick={() => set({ ...w, chosen: i === selected ? '' : i ? 'month' : 'year' })}
              >
                <small>
                  {i === 2
                    ? '本期'
                    : done && i === correct
                      ? '正确基数'
                      : i === selected
                        ? '我选的基数'
                        : i === 0
                          ? '同期'
                          : '上月'}
                </small>
                <span className="stick">
                  <strong>{val}</strong>
                  <i style={{ height: Math.max(2, Math.round((val / tall) * 88)) + 'px' }} />
                </span>
                <span className="month">{labels[i]}</span>
              </button>
            )
          })}
        </div>
        <div className="axis-path">
          {selected < 0 && !done
            ? '选择比较的起点'
            : labels[done ? correct : selected] + '　→　' + labels[2]}
        </div>
        {done ? (
          <div className="formula-row">
            {base === 0
              ? '分母是 0，增长率无定义'
              : '(' + current + ' − ' + base + ') ÷ ' + base + ' = ' + growth(current, base)}
          </div>
        ) : (
          <div className="spread">
            <button className="link" onClick={() => show(!open)} aria-expanded={open}>
              换成我的数据
            </button>
            <button className="link" onClick={() => set({ ...w, hint: true })}>
              <Lightbulb />
              提示一步
            </button>
          </div>
        )}
        {open && !done && (
          <div className="chart-input">
            <div className="toolstrip">
              {(['month', 'year'] as const).map((k) => (
                <button key={k} aria-pressed={goal === k} onClick={() => choose(k)}>
                  {k === 'year' ? '同比' : '环比'}
                </button>
              ))}
              <select
                aria-label="比较月份"
                value={month}
                onChange={(e) => pick(Number(e.target.value))}
              >
                {Array.from({ length: 11 }, (_, i) => (
                  <option key={i} value={i + 2}>
                    今年 {i + 2} 月
                  </option>
                ))}
              </select>
            </div>
            {monthNames(month).map((label, i) => (
              <label key={i}>
                {label}
                <input
                  value={edit[i]}
                  aria-label={label + '数量'}
                  maxLength={16}
                  inputMode="decimal"
                  onChange={(e) => {
                    const next: [string, string, string] = [...edit]
                    next[i] = e.target.value
                    join(next)
                  }}
                />
              </label>
            ))}
            {!update && <small>请输入 0 到 1000000 的数量，最多三位小数。</small>}
            <button
              className="primary"
              disabled={!update}
              onClick={() => {
                show(false)
                create(initial)
              }}
            >
              保存为个人实验
            </button>
          </div>
        )}
        {w.hint && !done && (
          <p className="answerline">
            {correct ? '环比只走到紧挨着的上个月。' : '同比往回找一整年，月份不变。'}
          </p>
        )}
      </div>
      <div className="chart-side">
        {!done && !asked && (
          <form
            className="draft-rate"
            onSubmit={(e) => {
              e.preventDefault()
              set(assess(w))
            }}
          >
            <label htmlFor="rate" className="spread">
              我的答案 <small>按百分数填，最多保留两位小数</small>
            </label>
            <div className="row">
              <span className="suffix">
                <input
                  id="rate"
                  aria-label="我的答案"
                  maxLength={30}
                  inputMode="decimal"
                  placeholder="如 8.25"
                  value={w.raw}
                  onChange={(e) => set({ ...w, raw: e.target.value })}
                />
                {!w.raw.includes('%') && !w.raw.includes('无') && '%'}
              </span>
              <button className="primary" disabled={percent(w.raw) === null}>
                提交作答
              </button>
            </div>
            {w.raw && percent(w.raw) === null && <small>输入百分数或选择无定义。</small>}
            <div className="spread">
              <button type="button" className="link" onClick={() => set({ ...w, raw: '无定义' })}>
                无定义
              </button>
              <label className="labtext">
                为什么用这个分母？
                <input
                  aria-label="为什么用这个分母？"
                  value={w.why}
                  maxLength={600}
                  placeholder="选填 · 可直接点月份"
                  onChange={(e) => set({ ...w, why: e.target.value })}
                />
              </label>
            </div>
          </form>
        )}
        {asked && (
          <div className="stack question-band">
            <h3>数值相符，你用的哪一个月？</h3>
            <p>
              {prev === year ? '两个起点恰好相同。' : '核对一下刚才的比较起点。'}
              点月份，或说一句理由。
            </p>
            {!w.asking ? (
              <button className="outline" onClick={() => set({ ...w, asking: true })}>
                说说理由
              </button>
            ) : (
              <label className="labtext">
                说说比较依据
                <input
                  autoFocus
                  aria-label="说说比较依据"
                  maxLength={600}
                  value={w.follow}
                  onChange={(e) => set({ ...w, follow: e.target.value })}
                />
              </label>
            )}
            <div className="row wrap">
              <button
                className="primary"
                disabled={!w.follow.trim() && !w.chosen}
                onClick={() => set(assess({ ...w, asking: true }))}
              >
                提交解释
              </button>
              <button className="link" onClick={() => set({ ...w, feedback: 'unknown' })}>
                保留为依据待核对
              </button>
            </div>
          </div>
        )}
        {done && (
          <div className="rate-feedback">
            <small>
              {w.hint ? '看过提示' : w.tries > 1 ? '订正后' : w.transfer ? '换题 · 首答' : '第一遍'}{' '}
              · 作答 {w.raw}
            </small>
            <p role="status" className={'answerline ' + (w.feedback === 'clear' ? 'right' : '')}>
              {message}
            </p>
            <small>
              {w.tries > 1 ? '首次 ' + w.last : ''} {w.follow || w.why}
            </small>
            {w.feedback !== 'clear' && (
              <button className="outline" onClick={() => reset({ chosen: '', why: '', raw: '' })}>
                改一次再核对
              </button>
            )}
            <div className="shift-probe">
              <h3>只改去年同期，谁会变？</h3>
              <div className="toolstrip">
                {(['year', 'month', 'both'] as const).map((k) => (
                  <button
                    key={k}
                    disabled={comparing}
                    aria-pressed={w.forecast === k}
                    onClick={() => set({ ...w, forecast: k })}
                  >
                    {k === 'year' ? '只有同比' : k === 'month' ? '只有环比' : '两个都变'}
                  </button>
                ))}
              </div>
              <label className="row">
                去年同期
                <input
                  aria-label="调整去年同期"
                  value={w.changed}
                  inputMode="decimal"
                  maxLength={16}
                  onChange={(e) => set({ ...w, changed: e.target.value })}
                />
              </label>
              <input
                type="range"
                aria-label="拖动去年同期"
                min={0}
                max={Math.min(1e6, Math.max(200, year * 2))}
                value={mod ?? year}
                onChange={(e) => set({ ...w, changed: e.target.value })}
              />
              <div className="row wrap">
                <button
                  className="outline"
                  disabled={mod === null || mod === year}
                  onClick={() => set({ ...w, detail: true })}
                >
                  验证变化
                </button>
                {year !== 100 && (
                  <button
                    className="link"
                    onClick={() => set({ ...w, changed: '100', detail: true })}
                  >
                    去年改为 100
                  </button>
                )}
              </div>
              {mod === null && <small>填入 0 到 1000000 的数量。</small>}
              {comparing && mod !== null && (
                <>
                  <div className="change-math">
                    <div>
                      同比
                      <span>
                        {annual} → <b>{changed}</b>
                      </span>
                    </div>
                    <div>
                      环比
                      <span>
                        {monthly} → <b>{monthly}</b>
                      </span>
                    </div>
                  </div>
                  <p>
                    {w.forecast
                      ? mod === year
                        ? '回到了原来的基数。'
                        : annual === changed
                          ? '同比显示值也没变，注意本期为零或舍入的情况。'
                          : w.forecast === 'year'
                            ? '预测相符。'
                            : '再看一次两条路径。'
                      : '已查看变化。'}
                    环比的起点始终是{labels[1]}。
                  </p>
                </>
              )}
            </div>
            <button className="primary" onClick={trial}>
              换一道题再试 <ArrowRight />
            </button>
          </div>
        )}
      </div>
    </div>
  )
}

export function useCreate() {
  const { save, go } = useApp(),
    busy = useRef(false)
  return async (v: Work) => {
    if (busy.current) return
    busy.current = true
    const row = sheetFor(v)
    const hash = location.hash
    const ok = await save((d) => {
      if (d.benches.list.length >= 400) throw Error('最多保留 400 组实验，请先整理一组。')
      return { ...d, benches: { ...d.benches, list: [row, ...d.benches.list] } }
    })
    busy.current = false
    if (ok && location.hash === hash) go('lab/' + row.id)
  }
}

function LabIndex() {
  const { add } = useProject()
  const { lib, go, save } = useApp()
  const create = useCreate()
  const [search, filter] = useState('')
  const list = lib.benches.list.filter((x) =>
    [
      x.title,
      x.work.kind === 'trace' ? x.work.note : x.work.why,
      x.work.kind === 'experiment'
        ? x.work.input.fields.join(' ')
        : x.work.kind === 'field'
          ? [x.work.a, x.work.b, x.work.aim].join(' ')
          : x.work.kind === 'trace'
            ? x.work.program
              ? x.work.program.history.map((r) => r.reflection).join(' ')
              : x.work.raw
            : x.work.data.join(' '),
    ].some((s) => s.toLowerCase().includes(search.trim().toLowerCase())),
  )
  async function remove(x: Sheet) {
    if (!confirm('删除这组实验和预测记录？旧备份不会自动恢复。')) return
    await save((d) => ({
      ...d,
      benches: {
        list: d.benches.list.filter((r) => r.id !== x.id),
        removed: [...new Set([...d.benches.removed, x.id])],
      },
    }))
  }
  return (
    <>
      <Title
        title="实验室"
        subtitle="用自己的数据做预测或核对。实验记录和草稿自动留在本机。"
        back="today"
      />
      <nav className="sw1-quick" aria-label="实践与研究">
        <button onClick={()=>go('projects')}>技能与研究</button>
        <button onClick={()=>go('films')}>网课与跟读</button>
        <button onClick={()=>go('paths')}>实践课程</button>
      </nav>
      <nav className="lab-menu">
        <button onClick={() => create(beginExperiment())}>
          <FlaskConical />
          <b>改条件做实验</b>
          <small>函数、运动、矩阵与电路</small>
        </button>
        <button onClick={() => create(trace())}>
          <CodeXml />
          <b>跑一段循环</b>
          <small>自己的 Python 或逐轮求和</small>
        </button>
        <button onClick={() => create(chart())}>
          <ChartNoAxesCombined />
          <b>比两个时段</b>
          <small>点基期，测变化</small>
        </button>
        <button onClick={() => create(countSheetFor())}>
          <MapPin />
          <b>双时段观察</b>
          <small>采数、补测、调占比</small>
        </button>
        <button onClick={() => add(createProject('research'))}>
          <Quote />
          <b>用原文对读</b>
          <small>研究项目中并读材料</small>
        </button>
        <button onClick={() => go('changes')}>
          <BookOpenCheck />
          <b>我的勘误</b>
          <small>核对改判和保留项</small>
        </button>
      </nav>
      <div className="shelf-lines">
        <div className="spread">
          <h2>实验记录 · {list.length}</h2>
          <button className="link" onClick={() => go('examples')}>
            只玩演示 <ChevronRight />
          </button>
        </div>
        {lib.benches.list.length > 4 && (
          <input
            placeholder="搜标题、数字或复盘"
            aria-label="筛选我的实验"
            value={search}
            onChange={(e) => filter(e.target.value)}
          />
        )}
        {!list.length && (
          <p>{search ? '没有匹配的记录。' : '选择上方一种方法，新建你的第一次实验。'}</p>
        )}
        {list.map((x) => (
          <div className="labrow" key={x.id}>
            <button onClick={() => go('lab/' + x.id)}>
              <b>{x.title}</b>
              <small>
                {x.recovered && '恢复副本 · '}
                {x.work.kind === 'experiment'
                  ? methods[x.work.input.method].label + ' · ' + x.work.history.length + ' 轮'
                  : x.work.kind === 'field'
                    ? x.work.a + ' / ' + x.work.b + ' · ' + x.work.history.length + ' 次'
                    : x.work.kind === 'trace'
                      ? x.work.program
                        ? '个人代码 · ' + x.work.program.history.length + ' 次 · 仅本机'
                        : '第 ' + x.work.index + ' 轮 · ' + x.work.raw.slice(0, 50)
                      : (x.work.target === 'month' ? '环比' : '同比') +
                        ' · ' +
                        x.work.data.join(' / ')}
                　{stamp(x.updated)}
              </small>
            </button>
            <button aria-label={'删除实验 ' + x.title} className="icon" onClick={() => remove(x)}>
              <Trash2 />
            </button>
          </div>
        ))}
      </div>
    </>
  )
}

export function ConsoleLab({ example, row }: { example?: 'trace' | 'ratio'; row?: Sheet }) {
  const { save, go } = useApp()
  const [sheet, swap] = useState(() => row ?? sheetFor(example === 'trace' ? trace() : chart()))
  const [status, mark] = useState('已存本机')
  const failed = useRef(false),
    clock = useRef(sheet.updated),
    active = useRef(sheet)
  const [dirtyProgram, setDirtyProgram] = useState(false)
  const [follow, setFollow] = useState('')
  usePrevent(status === '未保存' || dirtyProgram ? '修改尚未写入。确定离开？' : '')
  // Wait for usePrevent to clear the draft guard after committing a question.
  useEffect(() => {
    if (!follow || dirtyProgram || status === '保存中…') return
    setFollow('')
    go('guide/' + follow)
  }, [dirtyProgram, follow, status, go])
  const begin = useCreate()
  const [pending, lock] = useState(false)
  async function create(v: Work) {
    if (pending) return
    lock(true)
    try {
      await begin(v)
    } finally {
      lock(false)
    }
  }
  function update(changes: Partial<Sheet>) {
    const next = {
      ...active.current,
      ...changes,
      updated: Math.max(active.current.updated + 1, Date.now()),
    }
    active.current = next
    swap(next)
    if (example || failed.current) return
    mark('保存中…')
    void save((d) => {
      if (failed.current || d.benches.list.find((r) => r.id === next.id)?.updated !== clock.current)
        throw Error('另一窗口已修改，请另存当前实验。')
      clock.current = next.updated
      return {
        ...d,
        benches: { ...d.benches, list: [next, ...d.benches.list.filter((r) => r.id !== next.id)] },
      }
    }).then((ok) => {
      if (!ok) {
        failed.current = true
        mark('未保存')
      } else if (active.current === next) mark('已存本机')
    })
  }
  const w = sheet.work
  const shared = { set: (v: Work) => update({ work: v }), create, demo: !!example }
  return (
    <section className="bench" inert={pending} aria-busy={pending}>
      {pending && <span role="status">正在保存新实验…</span>}
      {example ? (
        <div className="spread demo-door">
          <small>练手 · 不留记录</small>
          <button className="link" onClick={() => create(w)}>
            <Copy /> 保存到我的实验
          </button>
        </div>
      ) : (
        <>
          <Title
            title={
              w.kind === 'experiment'
                ? '改条件做实验'
                : w.kind === 'field'
                  ? '双时段观察'
                  : w.kind === 'trace'
                    ? w.program
                      ? '我的 Python 循环'
                      : '循环推演'
                    : '同比与环比'
            }
            subtitle={status}
            back="labs"
          >
            <button
              className="outline"
              onClick={() =>
                create(
                  w.kind === 'experiment'
                    ? { ...w, history: [], why: '', prediction: '' }
                    : w.kind === 'field'
                      ? countSheetFor()
                      : w.kind === 'trace'
                        ? w.program
                          ? { ...trace(), program: { history: [] } }
                          : trace(w.raw)
                        : chart(w.data, w.target === 'year', w.month, w.unit),
                )
              }
            >
              <Copy />
              另做一次
            </button>
          </Title>
          <input
            className="sheet-name"
            aria-label="实验名称"
            value={sheet.title}
            maxLength={80}
            placeholder="给这组实验起名"
            onChange={(e) => update({ title: e.target.value })}
          />
          {failed.current && (
            <Banner tone="bad">
              未写入本机。
              <button className="link" onClick={() => create(w)}>
                另存这一组
              </button>
            </Banner>
          )}
        </>
      )}
      {w.kind === 'experiment' ? (
        <ExperimentDesk w={w} key={sheet.id} set={shared.set} />
      ) : w.kind === 'field' ? (
        <FieldDesk {...shared} w={w} />
      ) : w.kind === 'trace' ? (
        w.program ? (
          <ProgramDesk
            data={w.program}
            dirty={setDirtyProgram}
            saved={setFollow}
            save={(program) => shared.set({ ...w, program })}
          />
        ) : (
          <Timeline {...shared} w={w} />
        )
      ) : (
        <Chart {...shared} w={w} />
      )}
      <button className="link all-labs" onClick={() => go('labs')}>
        <FlaskConical />
        查看我的实验 <ArrowRight />
      </button>
    </section>
  )
}
export default function Labs() {
  const { lib, id, go } = useApp()
  if (!id) return <LabIndex />
  const row = lib.benches.list.find((s) => s.id === id)
  if (!row)
    return (
      <Banner>
        本机未找到这组实验。
        <button className="link" onClick={() => go('labs')}>
          回到列表
        </button>
      </Banner>
    )
  return <ConsoleLab row={row} />
}
