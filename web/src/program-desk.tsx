import { useEffect, useMemo, useRef, useState } from 'react'
import { ChevronLeft, ChevronRight, CodeXml, Play, RotateCcw } from 'lucide-react'
import { Banner, Input, useApp } from './ui.tsx'
import { initial, stamp } from './model.ts'
import {
  demoProgram,
  parseLoop,
  predictions,
  diagnosis,
  checkPrediction,
  compareLoops,
  type ParsedLoop,
  type ProgramRun,
  type ProgramSheet,
} from './loop-program.ts'
import './program-desk.css'

function read(raw: string) {
  try {
    return { plan: parseLoop(raw) }
  } catch (e) {
    return { error: (e as Error).message }
  }
}

function Summary({ plan: p }: { plan: ParsedLoop }) {
  return (
    <div className="loop-summary">
      <strong>
        {p.names.list} · {p.values.length} 项　{p.names.total} 初值 {p.initial}
      </strong>
      <span>
        {p.each
          ? '逐项取值'
          : p.names.cursor + ' 从 ' + p.a + ' 开始，步长 ' + p.step + '，不含 ' + p.b}{' '}
        · {p.frames.length} 轮
      </span>
      <small>
        {p.op === '=' ? '每轮覆盖上一次的值' : p.op === '+=' ? '逐次累加' : '逐次扣减'}
        {!p.frames.length && ' · 范围为空，循环体不会运行。'}
      </small>
    </div>
  )
}

type Props = {
  data: ProgramSheet
  save: (s: ProgramSheet) => void
  dirty: (d: boolean) => void
  saved: (id: string) => void
}
export function ProgramDesk({ data, save, dirty, saved }: Props) {
  const { add } = useApp()
  const [idx, pick] = useState(0)
  const { history } = data
  const row = history[idx]
  const [editing, edit] = useState(!row)
  const [source, setSource] = useState('')
  const [guess, predict] = useState('')
  const [why, ask] = useState('')
  const [error, setError] = useState('')
  const [saving, lock] = useState(false)
  const result = useRef<HTMLDivElement>(null)
  const input = useRef<HTMLTextAreaElement>(null)
  const parsed = useMemo(
    () => read(editing ? source : (row?.source ?? '')),
    [editing, source, row?.source],
  )
  const draft =
    !!why.trim() || (editing && (!!guess.trim() || (!!source.trim() && source !== row?.source)))
  useEffect(() => {
    dirty(draft)
  }, [dirty, draft])

  function showRun(index: number) {
    setError('')
    edit(false)
    pick(index)
    setSource('')
    predict('')
    requestAnimationFrame(() => result.current?.focus())
  }
  function submit() {
    if (!parsed.plan) return
    try {
      predictions(guess, parsed.plan.frames.length)
    } catch (e) {
      setError((e as Error).message)
      return
    }
    if (
      history.length === 12 &&
      !confirm('已有 12 次记录。继续会移除最早一次的输入和复盘，是否继续？')
    )
      return
    save({
      history: [
        { at: Date.now(), source, prediction: guess, reflection: '', atTurn: 0 },
        ...history.slice(0, 11),
      ],
    })
    showRun(0)
  }
  if (editing || !row)
    return (
      <div className="sheet stack sw-program">
        <div className="spread">
          <h2>推演我的 Python</h2>
          <button
            className="link"
            onClick={() => {
              if (source.trim() && !confirm('用示例替换这次尚未保存的输入？')) return
              setSource(demoProgram)
              predict('')
              setError('')
              input.current?.focus()
            }}
          >
            填入示例
          </button>
        </div>
        <p>
          仅在本机按列表循环规则逐步计算。不会执行脚本或导入库。保存的实验不自动同步，可随个人备份导出。
        </p>
        <label className="field">
          <span>我的 Python 代码</span>
          <textarea
            aria-label="我的 Python 代码"
            className="loop-editor"
            ref={input}
            spellCheck={false}
            rows={7}
            autoComplete="off"
            autoCapitalize="off"
            value={source}
            placeholder={demoProgram}
            maxLength={4096}
            onChange={(e) => {
              setSource(e.target.value)
              setError('')
            }}
          />
        </label>
        <details>
          <summary>支持哪些写法？</summary>
          <p>
            先写一行整数列表，再写一行初值。用 for 遍历列表或用 range
            指定下标。范围支持起点、终点、步长和 len(列表名)。循环体缩进一行，用 +=、-= 或 =
            更新。结尾可加一行 print 输出累计量。
          </p>
          <p>
            最多 64 项、64 轮，整数绝对值不超过 100 万。请使用英文变量名，先移除注释和其他语句。
          </p>
        </details>
        {parsed.plan ? (
          <Summary plan={parsed.plan} />
        ) : (
          source.trim() && <Banner tone="warn">{parsed.error}</Banner>
        )}
        <Input
          label="预测运行结果"
          value={guess}
          set={(s) => {
            predict(s)
            setError('')
          }}
          max={1024}
          placeholder="最终值，或用空格分开每轮的值"
          help="逐轮填写，能看到第一次算错的位置。确认后才会保存程序和预测。"
        />
        {error && <Banner tone="bad">{error}</Banner>}
        <div className="row wrap">
          <button className="primary" disabled={!parsed.plan} onClick={submit}>
            <Play />
            提交预测并推演
          </button>
          {row && (
            <button
              className="link"
              onClick={() => {
                if (!draft || confirm('放弃尚未保存的改动？')) showRun(idx)
              }}
            >
              返回上次结果
            </button>
          )}
        </div>
      </div>
    )
  if (!parsed.plan) return <Banner tone="warn">暂时无法核对这份记录。{parsed.error}</Banner>
  const p = parsed.plan
  const prior = history[idx + 1]
  const current = p.frames[row.atTurn - 1]
  const end = row.atTurn === p.frames.length
  const update = (value: Partial<ProgramRun>) => {
    save({ history: history.map((v, i) => (i === idx ? { ...v, ...value } : v)) })
  }
  function move(atTurn: number) {
    update({ atTurn })
  }
  const predicted = predictions(row.prediction, p.frames.length)
  const response = diagnosis(p, predicted)
  const challenge = checkPrediction(p, predicted)
  const diff = prior ? compareLoops(parseLoop(prior.source), p) : ''
  const evidence = [
    current
      ? '第 ' +
        row.atTurn +
        ' 轮 · ' +
        p.names.cursor +
        ' = ' +
        current.variable +
        '，' +
        p.names.list +
        '[' +
        current.index +
        '] = ' +
        current.value +
        '，' +
        p.names.total +
        ' ' +
        current.before +
        ' → ' +
        current.after
      : '初始化 · ' + p.names.total + ' = ' + p.initial,
    '我的预测　' + row.prediction,
    response,
    diff,
  ]
    .filter(Boolean)
    .join('\n')
  async function question() {
    if (!why.trim() || saving) return
    lock(true)
    try {
      const item = initial(why.trim(), {
        course: '我的实验',
        sourceName: 'Python 循环推演 · ' + stamp(row.at),
        local: true,
        text: evidence,
      })
      if (await add([item])) {
        ask('')
        dirty(false)
        saved(item.id)
      }
    } finally {
      lock(false)
    }
  }
  return (
    <div className="stack sw-program" inert={saving} aria-busy={saving}>
      <div className="sheet stack">
        <div className="spread">
          <label className="field">
            <span>回放已保存的代码</span>
            <select
              aria-label="回放已保存的代码"
              value={idx}
              onChange={(e) => {
                if (why.trim() && !confirm('切换记录会放弃未保存的追问。继续？')) return
                ask('')
                showRun(Number(e.target.value))
              }}
            >
              {history.map((v, i) => (
                <option key={i} value={i}>
                  第 {history.length - i} 次 · {stamp(v.at)}
                </option>
              ))}
            </select>
          </label>
          <button
            className="outline"
            onClick={() => {
              if (why.trim() && !confirm('改条件会放弃未保存的追问。继续？')) return
              ask('')
              edit(true)
              setSource(row.source)
              predict('')
              setError('')
              requestAnimationFrame(() => input.current?.focus())
            }}
          >
            改一个条件
          </button>
        </div>
        <div className="loop-code" ref={result} tabIndex={-1} aria-label="逐行推演">
          <div>
            <CodeXml size={19} /> Python　·　第 {row.atTurn} / {p.frames.length} 轮
          </div>
          {p.lines.map((line, i) => (
            <div key={line.line} aria-current={i === (current ? 3 : 1) ? 'step' : undefined}>
              <span>{line.line}</span>
              <code>{line.source}</code>
            </div>
          ))}
        </div>
        <div className="loop-values" aria-label="整数列表">
          {p.values.map((v, i) => (
            <span key={i} aria-current={current?.index === i ? 'true' : undefined}>
              <small>[{i}]</small>
              {v}
            </span>
          ))}
        </div>
        <div className="loop-summary" aria-live="polite">
          {current ? (
            <>
              <span>
                {p.names.cursor} = {current.variable}　{p.names.list}[{current.index}] ={' '}
                {current.value}
              </span>
              <strong>
                {p.names.total}　{current.before} → {current.after}
              </strong>
              <small>
                {p.op === '='
                  ? '这次直接覆盖了旧值。'
                  : current.before + ' ' + p.op[0] + ' (' + current.value + ') = ' + current.after}
              </small>
            </>
          ) : (
            <strong>
              尚未进入循环　{p.names.total} = {p.initial}
            </strong>
          )}
          {end && <strong>最终值 {p.output}</strong>}
        </div>
        <div className="row wrap">
          <button className="outline" disabled={!row.atTurn} onClick={() => move(row.atTurn - 1)}>
            <ChevronLeft />
            上一步
          </button>
          <button className="primary" disabled={end} onClick={() => move(row.atTurn + 1)}>
            下一步
            <ChevronRight />
          </button>
          <button className="link" disabled={!row.atTurn} onClick={() => move(0)}>
            <RotateCcw size={16} />
            回到初值
          </button>
        </div>
        {!!p.frames.length && (
          <label className="field">
            <span>直接停在第几轮</span>
            <select
              aria-label="直接停在第几轮"
              value={row.atTurn}
              onChange={(e) => move(Number(e.target.value))}
            >
              <option value={0}>初始状态</option>
              {p.frames.map((f) => (
                <option key={f.turn} value={f.turn}>
                  第 {f.turn} 轮 · {p.names.cursor} = {f.variable}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      <section className="sheet stack">
        <h2>对照我的演算</h2>
        <p>我的预测　{row.prediction}</p>
        <Banner>{response}</Banner>
        {challenge && <p>{challenge}</p>}
        {prior && (
          <details open>
            <summary>与上次保存的程序对照</summary>
            <p>{diff}</p>
            <div className="loop-compare">
              {[prior, row].map((v, i) => (
                <div key={i}>
                  <small>
                    {i ? '当前' : '上次'} · {stamp(v.at)}
                  </small>
                  <pre>{v.source}</pre>
                  <b>
                    {parseLoop(v.source)
                      .frames.map((f) => f.after)
                      .join(' → ') || '未进入循环'}
                  </b>
                </div>
              ))}
            </div>
          </details>
        )}
        <Input
          max={600}
          multi={2}
          label="这次为什么不同"
          value={row.reflection}
          set={(reflection) => update({ reflection })}
          placeholder="例如，终点变成 4 后，多读取了下标 3。"
        />
        <details>
          <summary>从这次差异继续提问</summary>
          <Input multi={2} label="准备追问" value={why} set={ask} max={500} />
          <p style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{evidence}</p>
          <small>
            只将上面的推演摘要和问题另存为本机疑问。不会附带整段程序或自动发给模型。删除实验不会同时删除疑问。
          </small>
          <button className="outline" disabled={!why.trim() || saving} onClick={question}>
            确认存为本机疑问
          </button>
        </details>
      </section>
    </div>
  )
}
