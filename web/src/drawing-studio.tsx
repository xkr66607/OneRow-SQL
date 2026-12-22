import { useMemo, useRef, useState } from 'react'
import {
  ArrowDown,
  ArrowLeft,
  ArrowRight,
  Check,
  ChevronLeft,
  ChevronRight,
  RotateCcw,
  RotateCw,
} from 'lucide-react'
import type { Syllabus, Topic } from './syllabus-types.ts'
import {
  begin,
  handIn,
  questions,
  recent,
  storeDraft,
  type Item,
  type Sitting,
  type Workbook,
} from './workbook.ts'
import { useWorkbook } from './workbook-ui.tsx'
import {
  parseDrawing,
  renderStacks,
  sideOrder,
  traceRay,
  validDrawing,
  viewCells,
  views,
  type Drawing,
  type ViewName,
} from './drawing-model.ts'
import './drawing-studio.css'

type Props = { course: Syllabus; lesson: Topic; leave: (route: string) => void }
type Exercise = { item: Item; d: Drawing }

function Model({
  d,
  turn = 0,
  high = false,
  ray = -1,
}: {
  d: Drawing
  turn?: number
  high?: boolean
  ray?: number
}) {
  const scene = useMemo(() => renderStacks(d, turn, high, ray), [d, turn, high, ray])
  return (
    <svg
      viewBox="0 0 320 240"
      className="ds-stack"
      role="img"
      aria-label={'方块模型。柱高从后到前 ' + d.code + '，每排从左往右。'}
    >
      {[...scene.ground, ...scene.faces].map((f, i) => (
        <polygon
          key={i}
          className={'ds-' + f.tone + (f.selected ? ' hot' : '')}
          points={f.poly.map((pair) => pair.join(',')).join(' ')}
        />
      ))}
      {scene.anchors.map((a) => (
        <g key={a.label} transform={'translate(' + a.position.join(' ') + ')'}>
          <circle r="11" />
          <text y="4" textAnchor="middle">
            {a.label}
          </text>
        </g>
      ))}
    </svg>
  )
}

function Face({ view, answer, compare }: { view: ViewName; answer: string; compare?: string }) {
  const matrix = viewCells(view, answer)
  const reference = compare ? viewCells(view, compare) : undefined
  const cols = matrix[0].length
  const w = cols * 15 + 1
  return (
    <svg
      viewBox={'0 0 ' + w + ' 46'}
      width={w * 1.2}
      height={55}
      role="img"
      aria-label={view + '图 ' + answer}
    >
      {matrix.map((r, y) =>
        r.map((v, x) => {
          const wrong = reference && reference[y][x] !== v
          return (
            <rect
              key={x + '-' + y}
              x={1 + x * 15}
              y={1 + y * 15}
              width={13}
              height={13}
              rx="1.6"
              className={wrong ? 'ds-diff' : v ? 'ds-solid' : 'ds-blank'}
            />
          )
        }),
      )}
    </svg>
  )
}

function draftOf(w: Workbook, c: Syllabus, key: string) {
  return recent(
    w.drafts.filter(
      (x) =>
        x.form === 'projection' &&
        x.course === c.id &&
        x.version === c.version &&
        x.items.length === 1 &&
        x.items[0].key === key,
    ),
  )
}
function history(w: Workbook, c: Syllabus, key: string) {
  return recent(
    w.sheets.filter(
      (x) => x.course === c.id && x.version === c.version && x.results.some((r) => r.key === key),
    ),
  )
}

export function DrawingStudio(props: Props) {
  const { course: c, lesson: l } = props
  const { w } = useWorkbook()
  const home = useRef<HTMLButtonElement>(null)
  const start = useRef<HTMLDivElement>(null)
  const bank = useMemo(() => questions(c), [c])
  const list = useMemo(
    () =>
      l.tasks?.flatMap((t, i) => {
        const item = bank.get('l:' + l.id + ':' + i)
        const d = parseDrawing(t.question)
        return d && item ? [{ item, d }] : []
      }) ?? [],
    [bank, l],
  )
  const [open, toggle] = useState(false)
  const [index, select] = useState(0)
  if (!list.length) return null
  const submitted = list.filter(({ item }) => history(w, c, item.key)).length
  const pending = list.findIndex(({ item }) => draftOf(w, c, item.key))
  const untried = list.findIndex(({ item }) => !history(w, c, item.key))
  const pick = pending >= 0 ? pending : Math.max(0, untried)
  const jump = (n: number) => {
    select(n)
    toggle(true)
    requestAnimationFrame(() => {
      start.current?.focus({ preventScroll: true })
      start.current?.scrollIntoView({ block: 'start' })
    })
  }
  const close = () => {
    toggle(false)
    requestAnimationFrame(() => {
      home.current?.focus({ preventScroll: true })
      home.current?.scrollIntoView({ block: 'center' })
    })
  }
  const part = list[index] ?? list[0]
  if (!open)
    return (
      <button
        ref={home}
        className="ds-launch"
        onClick={() => jump(pick)}
        aria-label="打开三视图实验台"
      >
        <Model d={list[pick].d} />
        <span>
          <strong>三视图实验台</strong>
          <small>旋转模型，补一张投影图</small>
          <small>
            {pending >= 0 ? '有草稿 · ' : ''}已作答 {submitted} / {list.length}
          </small>
        </span>
        <ChevronRight aria-hidden />
      </button>
    )
  return (
    <div className="ds-frame" role="region" aria-label="三视图实验台" ref={start} tabIndex={-1}>
      <div className="ds-flex">
        <strong>三视图实验台</strong>
        <button className="link" onClick={close}>
          回到本节
        </button>
      </div>
      <div className="ds-steps">
        {list.map((it, i) => (
          <button key={it.item.key} aria-pressed={i === index} onClick={() => jump(i)}>
            {i + 1} · {it.d.view}
            {history(w, c, it.item.key) ? ' ✓' : draftOf(w, c, it.item.key) ? ' ·' : ' '}
          </button>
        ))}
      </div>
      <ExercisePane
        key={part.item.key}
        exercise={part}
        {...props}
        next={index + 1 < list.length ? () => jump(index + 1) : close}
        last={index + 1 === list.length}
      />
    </div>
  )
}

function ExercisePane({
  exercise,
  course: c,
  leave,
  next,
  last,
}: Props & { exercise: Exercise; next: () => void; last: boolean }) {
  const { d, item } = exercise
  const k = item.key,
    t = item.task
  const { w, write } = useWorkbook()
  const draft = draftOf(w, c, k)
  const chosen = draft?.items[0].pick ?? -1
  const [turn, rotate] = useState(0)
  const [high, lift] = useState(false)
  const [busy, wait] = useState(false)
  const [ray, focus] = useState(-1)
  const [sheet, finish] = useState('')
  const [issue, warn] = useState('')
  const pick = traceRay(d, ray)
  const latest = history(w, c, k)
  const submitted = w.sheets.find((x) => x.id === sheet)
  const reply = submitted?.results.find((r) => r.key === k)
  const started = useRef(Date.now())
  const valid = validDrawing(d, t.options, t.correct)
  const active = reply?.pick ?? chosen
  const assisted = draft?.items[0].help || !!latest
  const target = d.projection[d.view]
  function current(book: Workbook) {
    const row = draftOf(book, c, k)
    if (
      row?.id !== draft?.id ||
      row?.at !== draft?.at ||
      row?.items[0].pick !== draft?.items[0].pick
    )
      throw Error('草稿已变化，请核对最新作答。')
    return row
  }
  async function task(make: (prior: Workbook) => Workbook) {
    if (busy || !valid) return false
    warn('')
    wait(true)
    try {
      const ok = await write(make)
      if (!ok) warn('没有保存，请核对可用空间后重试。')
      return !!ok
    } catch {
      warn('未能写入，请重新打开本节核对最新草稿。')
      return false
    } finally {
      wait(false)
    }
  }
  async function store(p: number, hint = false) {
    if (reply || busy) return
    const id = begin(c, [item], '三视图 · ' + d.name, 'projection')
    const saved = await task((book) => {
      const row = current(book) ?? { ...id, started: started.current }
      const help = hint || row.items[0].help || !!history(book, c, k)
      const updated: Sitting = {
        ...row,
        at: Date.now(),
        items: [{ key: k, pick: p, answer: '', help }],
      }
      return storeDraft(book, updated)
    })
    if (saved && hint) focus(0)
  }
  async function grade() {
    if (!draft || chosen < 0 || reply || busy) return
    const ok = await task((book) => {
      const x = current(book)
      if (!x || !validDrawing(d, t.options, t.correct)) throw Error('答案与当前模型不一致。')
      return handIn(book, c, x)
    })
    if (ok) {
      finish(draft.id)
      const guess = t.options![chosen].replaceAll('/', '')
      focus([...target.replaceAll('/', '')].findIndex((v, i) => guess[i] !== v))
    }
  }
  if (!valid) return <p role="alert">题面和几何复算不一致，已暂停这道题。可回到本节反馈勘误。</p>
  const roll = (step: number) => rotate((turn) => (turn + step + 8) % 8)
  return (
    <>
      <h3>
        {d.name} · 补{d.view}图
      </h3>
      <p>
        每柱自底向上堆叠，无悬空。模型可转，图上的前后左右不变。目标是
        {d.view === '俯视' ? '从上方看每一格是否有方块。' : '沿视线查看每一列的轮廓高度。'}
      </p>
      <div className="ds-view">
        <div className="ds-figure">
          <Model d={d} turn={turn} high={high} ray={ray} />
          <div className="ds-turn">
            <button onClick={() => roll(-1)} aria-label="向左转动模型">
              <RotateCcw size={17} />
              左转
            </button>
            <button onClick={() => lift(!high)} aria-pressed={high}>
              <ArrowDown size={17} />
              {high ? '降低视角' : '抬高视角'}
            </button>
            <button onClick={() => roll(1)} aria-label="向右转动模型">
              <RotateCw size={17} />
              右转
            </button>
          </div>
        </div>
        <div className="ds-known">
          {views
            .filter((v) => v !== d.view)
            .map((v) => (
              <div key={v}>
                <strong>{v}</strong>
                <Face view={v} answer={d.projection[v]} />
                <small>{sideOrder(v)}</small>
              </div>
            ))}
        </div>
      </div>
      <details className="ds-data">
        <summary>核对原始柱高与方位</summary>
        <p>三排从后到前读，每排从左到右。数字是该位置的方块数。</p>
        {d.matrix.map((r, y) => (
          <div key={y}>
            {['后排', '中排', '前排'][y]}　{r.join('　')}
          </div>
        ))}
        <small>
          第一角画法。主视从前看，左视从左看，俯视从上看。这里仅核对投影占位，不考轮廓线型。
        </small>
      </details>
      <div className="ds-flex">
        <strong>
          {d.view} · {sideOrder(d.view)}
        </strong>
        {ray < 0 ? (
          <button
            className="link"
            disabled={busy}
            onClick={() => (reply ? focus(0) : store(chosen, true))}
          >
            {reply ? '逐格复核' : '沿投射线看 · 记提示'}
          </button>
        ) : (
          <button className="link" onClick={() => focus(-1)}>
            收起投射线
          </button>
        )}
      </div>
      {ray >= 0 && (
        <div className="ds-ray" aria-live="polite">
          <button
            onClick={() => focus((pick.index + pick.range - 1) % pick.range)}
            aria-label="上一条投射线"
          >
            <ChevronLeft />
          </button>
          <div>
            <b>{pick.label}</b>
            <span>{pick.hint}</span>
          </div>
          <button onClick={() => focus((pick.index + 1) % pick.range)} aria-label="下一条投射线">
            <ChevronRight />
          </button>
        </div>
      )}
      <div className="ds-choices">
        {t.options!.map((answer, i) => {
          const selected = active === i,
            correct = !!reply && answer === target
          const missed = !!reply && selected && !correct
          return (
            <button
              key={answer}
              aria-pressed={selected}
              className={correct ? 'ds-match' : missed ? 'ds-wrong' : ''}
              aria-label={'选项 ' + 'ABCD'[i] + ' ' + answer}
              onClick={() => store(i)}
              disabled={busy || !!reply}
            >
              <b>{'ABCD'[i]}</b>
              <Face view={d.view} answer={answer} compare={missed ? target : undefined} />
              <span>{correct ? <Check size={16} /> : missed ? '×' : ''}</span>
            </button>
          )
        })}
      </div>
      {reply ? (
        <div className="ds-verdict" role="status">
          <strong>
            {reply.status === 'yes' ? '与模型投影一致' : '橙色格与模型不符'} · 正确图{' '}
            {'ABCD'[t.correct!]}
          </strong>
          <p>
            {reply.status === 'no' && reply.why + ' '}
            {reply.explain}
          </p>
          <small>
            {reply.help ? '已记录为看过提示或重做' : '首次作答 · 未看投射线提示'} · 只核这次投影
          </small>
          <div className="ds-flex">
            <button
              className="link"
              onClick={() => {
                finish('')
                focus(-1)
                started.current = Date.now()
              }}
            >
              <ArrowLeft size={16} />
              重新作图
            </button>
            <button className="outline" onClick={next}>
              {last ? '回到本节讲义' : '下一幅'}
              <ArrowRight size={16} />
            </button>
          </div>
        </div>
      ) : (
        <>
          <small aria-live="polite">
            {busy ? '保存中…' : draft ? '草稿已保存 · ' : ''}
            {assisted ? '会保留提示或重做记录' : '旋转查看不计提示'}
          </small>
          <button className="primary" onClick={grade} disabled={busy || chosen < 0}>
            核对这张投影图
          </button>
        </>
      )}
      {issue && <p role="alert">{issue}</p>}
      {(submitted || latest) && (
        <button className="link" onClick={() => leave('marked/' + (submitted ?? latest)!.id)}>
          查看这道题的答卷
        </button>
      )}
    </>
  )
}
