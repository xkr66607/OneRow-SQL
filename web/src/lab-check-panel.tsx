import { useState } from 'react'
import { CalendarPlus, ChevronRight } from 'lucide-react'
import { day } from './model.ts'
import { Banner, Input } from './ui.tsx'
import { methods, showNumber, type Experiment, type LabCheck } from './experiments.ts'
import { dueLab, labTask, labMark, pendingLab, scheduleLab, submitLab } from './lab-check.ts'

export function LabCheckPanel({
  w,
  slot,
  set,
  allowed,
  focused,
  focus,
}: {
  w: Experiment
  slot: number
  set: (w: Experiment) => void
  allowed: boolean
  focused: boolean
  focus: (v: boolean) => void
}) {
  const [error, fail] = useState('')
  const row = w.history[slot],
    c = row.check
  const write = (value?: LabCheck) => {
    fail('')
    set({ ...w, history: w.history.map((r, i) => (i === slot ? { ...r, check: value } : r)) })
  }
  function trySave(fn: () => LabCheck) {
    try {
      write(fn())
    } catch (e) {
      fail((e as Error).message)
    }
  }
  if (!allowed)
    return c ? <Banner tone="warn">原材料有变，暂停这次换题。原答仍留在本机。</Banner> : null
  if (!c && pendingLab(w) !== -1) return null
  if (!c)
    return (
      <div className="xp-later">
        <div>
          <b>把这轮留到明天</b>
          <p>只换一个条件，先算再看结果。</p>
        </div>
        <button className="outline" onClick={() => trySave(() => scheduleLab(w, slot, day()))}>
          <CalendarPlus size={16} />
          留一道明天练
        </button>
        {error && <Banner tone="warn">{error}</Banner>}
      </div>
    )
  const start = () => {
    const now = day()
    if (now < c.created || (c.opened && now < c.opened)) {
      fail('请先检查设备日期。')
      return
    }
    if (!c.opened) write({ ...c, opened: now })
    focus(true)
    window.requestAnimationFrame(() =>
      document.querySelector('.xp-quiz')?.scrollIntoView({ block: 'start' }),
    )
  }
  if (!focused)
    return (
      <div className="xp-later">
        <div>
          <b>
            {c.submitted
              ? '已交卷 · ' + c.submitted
              : '第 ' + (slot + 1) + ' 轮换题 · ' + dueLab(c)}
          </b>
          <p>
            {c.submitted
              ? (labMark(w, slot)?.label ?? '待复核')
              : c.opened
                ? '首次打开于 ' + c.opened
                : day() < dueLab(c)
                  ? '届时会在首页提醒。提前打开会留下记录。'
                  : '先独立作答，再核对原理。'}
          </p>
        </div>
        <div className="row wrap">
          {!c.opened && (
            <button className="link" onClick={() => write()}>
              取消留题
            </button>
          )}
          <button className="outline" onClick={start}>
            {c.submitted
              ? '回看换题'
              : c.opened
                ? '继续换题'
                : day() < dueLab(c)
                  ? '提前开题'
                  : '开始换题'}
            <ChevronRight size={16} />
          </button>
        </div>
        {error && <Banner tone="warn">{error}</Banner>}
      </div>
    )
  const task = labTask(row)
  const mark = c.submitted && labMark(w, slot)
  const end = (
    <button className="link" onClick={() => focus(false)}>
      {c.submitted ? '回到实验' : '先保存，回到实验'}
    </button>
  )
  if (!task || (c.submitted && !mark))
    return (
      <div>
        <Banner tone="warn">旧记录无法复算，暂停判定。原答仍保留。</Banner>
        {end}
      </div>
    )
  return (
    <section className="xp-form xp-quiz" aria-label="实验换题">
      <div className="spread">
        <strong>只换一个条件 · 第 {slot + 1} 轮</strong>
        {end}
      </div>
      <small className="row wrap">
        <span>留题 {c.created}</span>
        <span>首次打开 {c.opened}</span>
        {c.submitted && <span>交卷 {c.submitted}</span>}
      </small>
      <div className="xp-given">
        <b>{task.changed}</b>
        {task.fields.slice(0, 4).map(
          (v, i) =>
            i !== task.k && (
              <div key={i}>
                {methods[task.method].fields[i]}　<span>{v}</span>
              </div>
            ),
        )}
      </div>
      {task.method === 'circuit' && (
        <p>只预测理想 RC 的稳态输出，输入峰值 1 V。原录入波形不沿用。</p>
      )}
      {task.method === 'motion' && <p>从原点出发，向右为正，两段各自不折返。</p>}
      {task.method === 'matrix' && <p>用列向量。分别算两种顺序的最终横坐标。</p>}
      {mark ? (
        <div className="xp-judged" role="status">
          <b>
            {mark.matches.every(Boolean) ? '两项数值都对' : '再核对一遍'} · {mark.label}
          </b>
          {task.ask.map((name, i) => (
            <p key={i}>
              {name}　{[c.first, c.second][i]}　{mark.matches[i] ? '✓ 相符' : '需复核'} · 参考{' '}
              {showNumber(task.result.metrics[i])}
            </p>
          ))}
          <p>我的思路　{c.why}</p>
          <strong>按新条件复算</strong>
          {task.result.steps.map((step, i) => (
            <p key={i} className="xp-step">
              <b>{i + 1}</b>
              {step}
            </p>
          ))}
          {task.result.caution && <small>{task.result.caution}</small>}
        </div>
      ) : (
        <>
          <small>
            可以填分数或小数。数值允许 0.01% 相对误差或 0.000001 绝对误差。思路留给自己复看。
          </small>
          <div className="xp-grid">
            <Input
              label={task.ask[0]}
              max={40}
              value={c.first}
              set={(first) => write({ ...c, first })}
            />
            <Input
              label={task.ask[1]}
              max={40}
              value={c.second}
              set={(second) => write({ ...c, second })}
            />
          </div>
          <Input
            label="这次怎么算的"
            value={c.why}
            multi={2}
            set={(why) => write({ ...c, why })}
            max={360}
          />
          <div className="row wrap">
            {[false, true].map((helped) => (
              <button
                key={String(helped)}
                aria-pressed={c.helped === helped}
                className={c.helped === helped ? 'primary' : 'outline'}
                onClick={() => write({ ...c, helped })}
              >
                {helped ? '我用过帮助' : '我没用帮助'}
              </button>
            ))}
          </div>
          <small>按本机日期和本组记录核对。交卷后保留第一次答案。</small>
          {error && <Banner tone="warn">{error}</Banner>}
          <button className="primary" onClick={() => trySave(() => submitLab(w, slot, day()))}>
            交卷并复算
          </button>
        </>
      )}
    </section>
  )
}
