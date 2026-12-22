import './step.css'
import { useEffect, useRef, useState } from 'react'
import { Conflict, stepScratch } from './storage.ts'
import { blankScratch, hasScratch, scratchKey, type Scratch } from './step-scratch.ts'
import { ArrowRight, CalendarClock, PencilLine } from 'lucide-react'
import { Banner, Input, Modal, useApp } from './ui.tsx'
import { day, type Entry } from './model.ts'
import {
  labels,
  numeric,
  outcome,
  nextStep,
  stepAction,
  usable,
  type Exchange,
} from './step-check.ts'

export function StepCheck({
  entry: e,
  chat: c,
  solo = false,
}: {
  entry: Entry
  chat: Exchange
  solo?: boolean
}) {
  const { edit, today } = useApp()
  const [busy, wait] = useState(false)
  const p = c.probe
  if (!p) return null
  if (!usable(e, c))
    return <small>当前已暂停这道题。已有记录保留，请先核对原句或待核实的回答。</small>
  async function save(action: Parameters<typeof stepAction>[2]) {
    if (busy) return
    wait(true)
    try {
      await edit(e, (x) => stepAction(x, c, action))
    } finally {
      wait(false)
    }
  }
  const done = p.submitted != null
  const opened = p.opened != null
  return (
    <section className="step-try" aria-label="换一个条件试试">
      <div className="step-line">
        <PencilLine size={18} />{' '}
        {done ? '核对你的思路' : opened ? '换一个条件试试' : '还有一道新题'}
      </div>
      <small>
        {p.calculation
          ? '程序出题 · 分别核算两个数值，理由请自行核对'
          : '模型拟题 · 尚未复核，如有问题请标记回答存疑'}
      </small>
      {!opened ? (
        <>
          <p>
            {p.due
              ? p.due > today
                ? '已留到 ' + p.due + '，届时从「今日」直接作答。'
                : '这道题已经到期，试试不用上次的提示。'
              : '可以现在试，也可以留到明天。打开前不会展示题面，作答之前不显示参考。'}
          </p>
          <div className="row wrap">
            <button className="primary" disabled={busy} onClick={() => void save({ type: 'open' })}>
              现在试一道
            </button>
            <button
              className="outline"
              disabled={busy}
              onClick={() => void save({ type: p.due ? 'cancel' : 'later' })}
            >
              {p.due ? '取消提醒' : '留到明天'}
            </button>
          </div>
        </>
      ) : (
        <>
          <p className="prose">{p.prompt}</p>
          {done ? (
            <>
              <strong>我的作答</strong>
              {p.calculation && p.values && (
                <div className="step-values">
                  {outcome(p.calculation, p.values).map((result, i) => (
                    <div key={i}>
                      <small>{result}</small>
                      <strong>{p.values?.[i]}</strong>
                    </div>
                  ))}
                </div>
              )}
              <p className="prose">{p.response}</p>
              <small>
                {day(p.opened!) > day(c.at) ? '跨日首次打开' : '当日已看题'} ·{' '}
                {p.usedHelp ? '本人报告用过帮助' : '本人报告未用帮助'}
              </small>
              <strong>{p.calculation ? '计算过程 · 核对理由' : '模型参考 · 请对照核实'}</strong>
              <p className="prose">{p.reference}</p>
              <small>已保存在原疑问的问答记录里。未自动判分，不改动原答卷。</small>
            </>
          ) : (
            <DraftAnswer
              key={scratchKey(e, c)}
              entry={e}
              chat={c}
              solo={solo}
              busy={busy}
              save={save}
            />
          )}
        </>
      )}
    </section>
  )
}

type DraftState = 'loading' | 'writing' | 'saved' | 'conflict' | 'failed'
function DraftAnswer({
  entry,
  chat,
  solo,
  busy,
  save,
}: {
  entry: Entry
  chat: Exchange
  solo: boolean
  busy: boolean
  save: (action: Parameters<typeof stepAction>[2]) => Promise<void>
}) {
  const p = chat.probe!
  const key = scratchKey(entry, chat),
    id = entry.id,
    at = chat.at
  const [draft, set] = useState(blankScratch)
  const [status, show] = useState<DraftState>('loading')
  const [retry, load] = useState(0)
  const [checking, check] = useState(false)
  const stamp = useRef(''),
    loaded = useRef(false)
  const latest = useRef(draft),
    writing = useRef(false)
  useEffect(() => {
    let alive = true
    stepScratch(id, at, key)
      .then((r) => {
        if (!alive) return
        stamp.current = r.stamp
        latest.current = r
        loaded.current = true
        set(r)
        show('saved')
      })
      .catch((err) => {
        if (alive) show(err instanceof Conflict ? 'conflict' : 'failed')
      })
    return () => {
      alive = false
    }
  }, [at, id, key, retry])
  async function persist() {
    if (writing.current) return
    writing.current = true
    show('writing')
    try {
      // Keep one write in flight. Navigating away does not drop a final keystroke.
      for (;;) {
        const pending = latest.current
        const stored = await stepScratch(id, at, key, { ...pending, stamp: stamp.current })
        stamp.current = stored.stamp
        if (pending === latest.current) break
      }
      show('saved')
    } catch (err) {
      show(err instanceof Conflict ? 'conflict' : 'failed')
    } finally {
      writing.current = false
    }
  }
  function update(patch: Partial<Scratch>) {
    if (busy || checking || !loaded.current) return
    const value = { ...latest.current, ...patch }
    latest.current = value
    set(value)
    if (status !== 'conflict') void persist()
  }
  function restore() {
    if (
      loaded.current &&
      hasScratch(latest.current) &&
      !confirm('放弃本页未保存的输入，读取本机最新草稿？')
    )
      return
    loaded.current = false
    show('loading')
    load((x) => x + 1)
  }
  const { text, first: a, second: b, help: used } = draft
  async function submit() {
    if (checking || busy || writing.current || used == null || status !== 'saved') return
    check(true)
    try {
      const stored = await stepScratch(id, at, key)
      if (stamp.current !== stored.stamp) {
        show('conflict')
        return
      }
      await save({ type: 'answer', text, usedHelp: used, values: [a, b] })
    } catch (err) {
      show(err instanceof Conflict ? 'conflict' : 'failed')
    } finally {
      check(false)
    }
  }
  if (status === 'loading') return <small>正在读取本机草稿…</small>
  const problem = status === 'conflict' || status === 'failed'
  return (
    <>
      {problem && (
        <Banner tone="warn">
          {status === 'conflict'
            ? '另一页已改动题目或草稿，本页不会覆盖。'
            : '草稿暂时无法保存，请检查本机空间。'}
          {loaded.current && status === 'failed' && (
            <button className="link" onClick={() => void persist()}>
              重试保存
            </button>
          )}
          <button className="link" onClick={restore}>
            读取本机草稿
          </button>
        </Banner>
      )}
      {loaded.current && (
        <>
          {p.calculation && (
            <>
              <div className="step-values">
                {labels(p.calculation).map((label, i) => (
                  <Input
                    key={i}
                    label={label}
                    max={20}
                    value={i ? b : a}
                    set={(v) => update(i ? { second: v } : { first: v })}
                    placeholder="填数字"
                  />
                ))}
              </div>
              <small>单位已标好，只填数值。负数保留负号。</small>
            </>
          )}
          <Input
            label="这一次我会怎么做"
            placeholder="写下判断和理由"
            multi={3}
            max={1200}
            value={text}
            set={(v) => update({ text: v })}
          />
          <div className="step-help" role="group" aria-label="作答时是否用过帮助">
            {[false, true].map((v) => (
              <button
                key={String(v)}
                className="outline"
                aria-pressed={used === v}
                onClick={() => update({ help: v })}
              >
                {v ? '我用过帮助' : '我没用帮助'}
              </button>
            ))}
          </div>
          <button
            className="primary"
            disabled={
              busy ||
              checking ||
              status !== 'saved' ||
              !text.trim() ||
              used === undefined ||
              (!!p.calculation && [a, b].some((v) => numeric(v) == null))
            }
            onClick={() => void submit()}
          >
            提交再看参考
          </button>

          <div className="spread">
            <small aria-live="polite">
              {status === 'writing'
                ? '正在保存…'
                : problem
                  ? '本页输入未保存'
                  : hasScratch(draft)
                    ? '草稿已存本机'
                    : '未交内容自动存入本机'}
            </small>
            {hasScratch(draft) && !problem && (
              <button
                className="link"
                disabled={busy || checking}
                onClick={() => {
                  if (confirm('清空这道题的数字、理由和帮助选择？'))
                    update({ ...blankScratch(), help: undefined })
                }}
              >
                清空草稿
              </button>
            )}
          </div>
          <small>
            草稿不发给模型，也不随同步和备份带走。交题后清除。{solo ? '关闭后可回原疑问继续。' : ''}
          </small>
        </>
      )}
    </>
  )
}

export function StepDue({ show = true }: { show?: boolean } = {}) {
  const { lib, today, go } = useApp()
  const [key, set] = useState<{ id: string; at: number }>()
  const next = nextStep(lib.entries, today)
  const e = lib.entries.find((x) => x.id === key?.id)
  const c = e?.chat.find((c) => c.at === key?.at)
  if (key)
    return (
      <Modal title="先独立试一次" onClose={() => set(undefined)}>
        {e && c && usable(e, c) ? (
          <>
            <StepCheck entry={e} chat={c} solo />
            <button className="link" onClick={() => go('item/' + e.id)}>
              回到这条疑问
            </button>
          </>
        ) : (
          <Banner>原资料已变化，暂时不能打开。</Banner>
        )}
      </Modal>
    )
  if (!show || !next) return null
  return (
    <button className="step-due" onClick={() => set({ id: next.e.id, at: next.c.at })}>
      <span>
        <CalendarClock size={19} /> {next.e.course} · 上次的换题
      </span>
      <strong>{next.c.probe?.opened ? '继续这道未交的新题' : '今天试试，不看提示能做吗？'}</strong>
      <span>
        {next.c.probe?.opened ? '回到题目' : '先独立作答'} <ArrowRight size={17} />
      </span>
    </button>
  )
}
