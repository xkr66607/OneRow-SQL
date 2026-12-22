import { useState } from 'react'
import { RotateCcw, ArrowRight, ArrowLeft, FlaskConical } from 'lucide-react'
import { Banner, Input, useApp } from './ui.tsx'
import { initial, sentences, stamp } from './model.ts'
import {
  methods,
  methodIds,
  beginExperiment,
  inferInput,
  runExperiment,
  difference,
  replay,
  runLabel,
  summaryFor,
  showNumber,
  type Experiment,
  type Method,
  type Stroke,
  type Run,
} from './experiments.ts'
import { day } from './model.ts'
import { labSource, pendingLab } from './lab-check.ts'
import { LabCheckPanel } from './lab-check-panel.tsx'
import './experiment.css'

function Plot({ data, title, square }: { data: Stroke[]; title: string; square?: boolean }) {
  const points = data.flatMap((r) => r.dots)
  const bound = (axis: number) => {
    const values = points.map((p) => p[axis])
    const a = Math.min(0, ...values),
      b = Math.max(0, ...values)
    return b === a ? [-1, 1] : [a, b]
  }
  let [left, right] = bound(0),
    [bottom, top] = bound(1)
  if (square) {
    const x = (left + right) / 2,
      y = (top + bottom) / 2,
      unit = Math.max((right - left) / 304, (top - bottom) / 160)
    left = x - unit * 152
    right = x + unit * 152
    top = y + unit * 80
    bottom = y - unit * 80
  }
  const X = (v: number) => 18 + (304 * (v - left)) / (right - left)
  const Y = (v: number) => 176 - (160 * (v - bottom)) / (top - bottom)
  const colors = ['#075b4a', '#b34f1c', '#5643b2']
  const curve = data[0].label === 'f(x)'
  const cuts = curve ? data[2].dots : []
  const from = curve ? Math.min(cuts[0][0], cuts[3][0]) : 0
  const to = curve ? Math.max(cuts[0][0], cuts[3][0]) : 0
  const region = curve
    ? [cuts[0], ...data[0].dots.filter(([x]) => x > from && x < to), cuts[3]].sort(
        (a, b) => a[0] - b[0],
      )
    : []
  return (
    <figure className="xp-plot">
      <figcaption>{title}</figcaption>
      <svg
        viewBox="0 0 340 194"
        role="img"
        aria-label={
          title +
          '。横轴从 ' +
          showNumber(left) +
          ' 到 ' +
          showNumber(right) +
          '，纵轴从 ' +
          showNumber(bottom) +
          ' 到 ' +
          showNumber(top)
        }
      >
        {Array.from({ length: 9 }, (_, i) => (
          <path
            key={i}
            d={'M' + (18 + 38 * i) + ' 16v160 M18 ' + (16 + 20 * i) + 'h304'}
            stroke="#d9e5dd"
            strokeWidth="1"
          />
        ))}
        {region.length > 1 && (
          <polygon
            points={[[from, 0], ...region, [to, 0]].map(([x, y]) => X(x) + ',' + Y(y)).join(' ')}
            fill="#92cfaf"
            opacity=".55"
          />
        )}
        <path d={'M18 ' + Y(0) + 'h304 M' + X(0) + ' 16v160'} stroke="#839b94" strokeWidth="1.3" />
        {data.map((r, i) => (
          <g key={r.label}>
            <polyline
              points={r.dots.map(([x, y]) => X(x) + ',' + Y(y)).join(' ')}
              fill="none"
              stroke={colors[i]}
              strokeLinejoin="round"
              strokeWidth={i === 0 ? 2.7 : 2.1}
              strokeDasharray={['none', '7 4', '2 3'][i]}
            />
            {r.dots.length < 10 &&
              r.dots.map(([x, y], j) => (
                <circle
                  key={j}
                  cx={X(x)}
                  cy={Y(y)}
                  r={j === r.dots.length - 1 ? 4 : 2.8}
                  fill={colors[i]}
                  stroke="white"
                />
              ))}
          </g>
        ))}
        <text x={Math.min(316, X(0) + 3)} y={Y(0) > 159 ? Y(0) - 5 : Y(0) + 14}>
          0
        </text>
        {curve &&
          from !== to &&
          [from, to].map((v) => (
            <text key={v} x={X(v)} y={Y(0) > 159 ? 191 : Y(0) + 15} textAnchor="middle">
              {showNumber(v)}
            </text>
          ))}
        {square &&
          data.slice(0, 2).map((v, i) => {
            const q = v.dots[2]
            return (
              <text key={i} x={X(q[0])} y={Math.max(13, Y(q[1]) - 8 + i * 19)} textAnchor="middle">
                {i ? 'AB' : 'BA'}
              </text>
            )
          })}
      </svg>
      <div className="xp-legend">
        {data.map((r, i) => (
          <span key={r.label} style={{ color: colors[i] }}>
            {['━', '┅', '┄'][i]} {r.label}
          </span>
        ))}
      </div>
      <small>
        横轴 {showNumber(left)} 至 {showNumber(right)}　纵轴 {showNumber(bottom)} 至{' '}
        {showNumber(top)}
      </small>
    </figure>
  )
}

function axis(method: Method, i: number) {
  if (method === 'circuit') return i === 2 ? [1, 1000, 1] : [0.1, 10, 0.1]
  return method === 'motion' ? [-20, 20, 0.5] : [-10, 10, 0.25]
}
function Parameter({
  method,
  field,
  index: i,
  value,
  edit,
}: {
  method: Method
  field: string
  index: number
  value: string
  edit: (x: string) => void
}) {
  const [drag, set] = useState<string | null>(null)
  const [min, max, step] = axis(method, i)
  const multi = (method === 'matrix' && i < 2) || i === 4
  const change = (s: string) => {
    set(null)
    if (s !== value) edit(s)
  }
  return (
    <div className={multi ? 'xp-wide' : ''}>
      <Input
        label={field}
        value={drag ?? value}
        max={i === 4 ? 2300 : 140}
        set={change}
        multi={multi ? (i === 4 ? 4 : 2) : undefined}
        placeholder={methods[method].samples[i] || '仅数字，用逗号、空格或换行分隔'}
      />
      {methods[method].axis.includes(i) && (
        <input
          className="xp-slider"
          type="range"
          min={min}
          max={max}
          step={step}
          aria-label={'滑动调节' + field}
          value={Number.isFinite(Number(drag ?? value)) ? Number(drag ?? value) : min}
          onChange={(e) => set(e.target.value)}
          onPointerUp={(e) => change(e.currentTarget.value)}
          onPointerCancel={() => set(null)}
          onBlur={(e) => {
            if (drag != null) change(e.currentTarget.value)
          }}
          onKeyUp={(e) => {
            if (drag != null) change(e.currentTarget.value)
          }}
        />
      )}
    </div>
  )
}

function describe(row: Run) {
  return row.input.fields
    .slice(0, 4)
    .map((x) => x.trim().replace(/\s+/g, ' '))
    .join('  ·  ')
}

export default function ExperimentDesk({
  w,
  set,
}: {
  w: Experiment
  set: (w: Experiment) => void
}) {
  const { lib, go, add } = useApp()
  const [message, fail] = useState('')
  const [position, choose] = useState<number | undefined>(() => {
    const p = pendingLab(w, day())
    return p >= 0 ? p : undefined
  })
  const [focused, focus] = useState(false)
  const [revealed, show] = useState(1)
  const [why, ask] = useState('')
  const [open, expand] = useState(false)
  const { method, fields } = w.input,
    def = methods[method]
  const slot = position ?? w.history.length - 1
  const row = w.history[slot],
    prior = w.history[slot - 1]
  const result = row && replay(row)
  const parent = w.parent
  const original = lib.entries.find((e) => e.id === parent?.id)
  const allowed = labSource(lib.entries, parent)
  const usable = parent && original && allowed
  const panel = row && (
    <LabCheckPanel
      key={slot}
      allowed={allowed}
      focused={focused}
      focus={focus}
      w={w}
      slot={slot}
      set={set}
    />
  )
  const ready =
    row?.check && !row.check.submitted && (!!row.check.opened || day() > row.check.created)
  if (focused && allowed && row?.check) return <div className="xp">{panel}</div>
  const parts = usable && !parent.localOnly ? sentences(original.text) : []
  const candidate =
    parent && usable && !parent.localOnly
      ? inferInput(
          (parent.segment < 0 ? parts.slice(0, 2) : parts.slice(parent.segment, parent.segment + 1))
            .map((x) => x.text)
            .join('\n'),
        )
      : null
  function update(v: Partial<Experiment>) {
    fail('')
    set({ ...w, ...v })
  }
  function replace(input: Experiment['input'], basis: Experiment['basis']) {
    if (
      fields.some((x) => x.trim()) &&
      (!row || JSON.stringify(w.input) !== JSON.stringify(row.input)) &&
      !confirm('替换尚未核对的输入？已保存的各轮仍可回看。')
    )
      return
    update({ input, basis, prediction: '' })
  }
  function change(i: number, v: string) {
    const arr = [...fields]
    arr[i] = v
    update({ input: { method, fields: arr }, basis: 'self' })
  }
  function execute() {
    try {
      const next = runExperiment(w)
      set(next)
      choose(undefined)
      show(1)
      fail('')
      expand(false)
    } catch (e) {
      fail((e as Error).message)
    }
  }
  function step(i: number) {
    choose(i)
    show(1)
    expand(false)
  }
  async function follow() {
    if (!row || !why.trim()) return
    const item = initial(why.trim(), {
      text: summaryFor(w, slot),
      course: '我的实验',
      sourceName: '实验记录 · 第 ' + (slot + 1) + ' 轮',
      local: true,
    })
    if (await add([item])) go('guide/' + item.id)
  }

  return (
    <div className="xp">
      {parent && (
        <aside className="xp-origin">
          <div className="spread">
            <b>
              {usable && parent.localOnly
                ? '本机实验 · 手填条件'
                : usable
                  ? '来自第 ' +
                    (parent.segment >= 0 ? parent.segment + 1 + ' 句' : ' 1–2 句') +
                    ' · v' +
                    parent.version
                  : '原句已变更或暂停'}
            </b>
            {usable && (
              <button
                className="link"
                onClick={() => go('guide/' + original.id + '/' + parent.guide)}
              >
                回到原题 <ArrowRight size={15} />
              </button>
            )}
          </div>
          {candidate ? (
            <>
              <p>
                {methods[candidate.method].label}　{candidate.fields.filter(Boolean).join('  ·  ')}
              </p>
              <button className="outline" onClick={() => replace(candidate, 'material')}>
                核对后采用这些条件
              </button>
            </>
          ) : (
            <small>
              {usable && parent.localOnly
                ? '保密资料只留返回位置。请手动填写条件，实验输入不随分享、同步或备份带出。'
                : usable
                  ? '没有找到能可靠读取的式子或位移，请按原文核对后手填。'
                  : '不再读取来源，保留你已确认的条件和个人复盘。'}
            </small>
          )}
          <small>从原题进入的实验只存本机，不随同步或备份带出。</small>
        </aside>
      )}
      {ready && panel}
      <section className="xp-form">
        <div className="xp-options" role="group" aria-label="选择实验">
          {methodIds.map((k) => (
            <button
              key={k}
              aria-pressed={method === k}
              onClick={() => {
                if (k !== method) replace(beginExperiment(k).input, 'self')
              }}
            >
              {methods[k].label}
            </button>
          ))}
        </div>
        <p>{def.help}</p>
        <div className="row wrap">
          <button
            className="link"
            onClick={() => replace({ method, fields: [...def.samples] }, 'sample')}
          >
            试用示例
          </button>
          <button className="link" onClick={() => replace(beginExperiment(method).input, 'self')}>
            <RotateCcw size={15} />
            重置输入
          </button>
        </div>
        <div className="xp-grid">
          {def.fields.map((s, i) => (
            <Parameter
              field={s}
              key={s}
              index={i}
              method={method}
              value={fields[i]}
              edit={(v) => change(i, v)}
            />
          ))}
        </div>
        <Input
          label="预测这次的变化"
          value={w.prediction}
          set={(prediction) => update({ prediction })}
          max={280}
          placeholder={def.ask}
        />
        <div className="spread">
          <small>
            {runLabel[w.basis]} · {w.history.length} / 24 轮
          </small>
          <button className="primary" onClick={execute}>
            <FlaskConical size={17} />
            计算并核对
          </button>
        </div>
        {message && <Banner tone="warn">{message}</Banner>}
      </section>
      {row && (
        <section className="xp-result">
          <div className="spread">
            <button
              aria-label="回看上一轮"
              className="outline"
              disabled={slot === 0}
              onClick={() => step(slot - 1)}
            >
              <ArrowLeft size={17} />
            </button>
            <b>
              第 {slot + 1} / {w.history.length} 轮 · {methods[row.input.method].label}
            </b>
            <button
              aria-label="回看下一轮"
              className="outline"
              disabled={slot === w.history.length - 1}
              onClick={() => step(slot + 1)}
            >
              <ArrowRight size={17} />
            </button>
          </div>
          <small>
            {stamp(row.at)} · {runLabel[row.basis]}
            {JSON.stringify(w.input) !== JSON.stringify(row.input) ? ' · 上方输入与此轮不同' : ''}
          </small>
          <p>当时的预测　{row.prediction}</p>
          <div className="xp-comparison" role="status">
            {prior && (
              <div>
                <small>上轮　{describe(prior)}</small>
                <b>{prior.summary}</b>
              </div>
            )}
            <div>
              <small>本轮　{describe(row)}</small>
              <b>{row.summary}</b>
            </div>
          </div>
          {prior && <p className="xp-diff">{difference(prior.input, row.input)}</p>}
          {result ? (
            <>
              <Plot
                data={result.lines}
                title={row.input.method === 'circuit' ? '时间（ms） / 电压（V）' : '输入对应的图形'}
                square={row.input.method === 'matrix'}
              />
              {result.spectrum && <Plot data={result.spectrum} title="单边频谱 · Hz / V" />}
              {result.steps.slice(0, revealed).map((v, i) => (
                <p className="xp-step" key={i}>
                  <b>{i + 1}</b>
                  {v}
                </p>
              ))}
              {result.caution && <small>{result.caution}</small>}
              <div className="row wrap">
                {revealed > 1 && (
                  <button className="link" onClick={() => show(revealed - 1)}>
                    退一步
                  </button>
                )}
                {revealed < result.steps.length && (
                  <button className="outline" onClick={() => show(revealed + 1)}>
                    看下一步
                  </button>
                )}
                <button className="link" onClick={() => replace(row.input, row.basis)}>
                  复用这组输入
                </button>
              </div>
            </>
          ) : (
            <Banner tone="warn">当前规则不能复现旧值，保留原记录，重新试算后再引用。</Banner>
          )}
          {result && !ready && panel}
          <Input
            label="这几轮的差异说明"
            multi={2}
            value={w.why}
            set={(why) => update({ why })}
            max={600}
            placeholder="哪项假设改变了结论？"
          />
          <button className="outline" onClick={() => expand(!open)}>
            {open ? '收起追问' : '带着差异追问'}
          </button>
          {open && (
            <>
              <p className="prose">{summaryFor(w, slot)}</p>
              <Input
                label="准备追问"
                max={280}
                value={why}
                set={ask}
                placeholder="先把哪一处差别讲清楚？"
              />
              <small>
                以上文字将另存为仅本机的疑问，可以进入分步辅导和个人报告。不会自动发给模型。
              </small>
              <button
                className="primary"
                disabled={!why.trim() || !result}
                onClick={() => void follow()}
              >
                确认存为本机疑问
              </button>
            </>
          )}
        </section>
      )}
    </div>
  )
}
