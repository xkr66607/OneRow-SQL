import { useEffect, useLayoutEffect, useRef, useState, type PointerEvent } from 'react'
import { AskHere } from './ask-here.tsx'
import {
  CirclePause,
  History,
  Undo2,
  Scan,
  PenLine,
  Trash2,
  Camera,
  ChevronLeft,
  ChevronRight,
  Check,
  Play,
  SquareArrowOutUpRight,
} from 'lucide-react'
import {
  blankInk,
  changePage,
  coord,
  rowFrame,
  eraseLast,
  inspectStep,
  adjacent,
  handPaper,
  compareHint,
  pairKey,
  sheetLines,
  splitIssue,
  splitRows,
  addPath,
  identify,
  visible,
  transcribe,
  paperModes,
  marks,
  surround,
  point,
  overlaps,
  markStep,
  stepNotes,
  guides,
  writeFact,
  sequence,
  retain,
  type Ink,
  type Stroke,
  type Frame,
  type Step,
} from './ink.ts'
import { type Entry, type Rect, initial, begin, withHelp, sentences } from './model.ts'
import { startGuide } from './guide.ts'
import { Title, Modal, useApp, Input, Banner, usePrevent, errorText } from './ui.tsx'
import { media } from './storage.ts'
import { type Sheet, recognize, useSheet, Surface } from './media.tsx'
import './ink.css'

type Change = (fn: (prior: Ink) => Ink) => Promise<boolean>
const colors = { 墨色: '#143e37', 朱红: '#b53c1b', 蓝色: '#1b5f9e' }
const frameOf = (b: Frame): Rect => ({ x: b.x / 1000, y: b.y / 1000, w: b.w / 1000, h: b.h / 1000 })
function paint(c: HTMLCanvasElement, a: Ink, img: Sheet | undefined, t?: number, temp?: Stroke) {
  const g = c.getContext('2d')!
  g.fillStyle = 'white'
  g.fillRect(0, 0, c.width, c.height)
  if (img) g.drawImage(img.canvas, 0, 0, c.width, c.height)
  for (const l of [...visible(a, t), ...(temp ? [temp] : [])]) {
    g.beginPath()
    g.lineJoin = 'round'
    g.lineCap = 'round'
    g.lineWidth = Math.max(2, c.width / 268)
    g.strokeStyle = colors[l.color]
    l.dots.forEach((p, i) => {
      const [x, y] = coord(p),
        left = (x * c.width) / 1000,
        top = (y * c.height) / 1000
      if (!i) g.moveTo(left, top)
      g.lineTo(left + 0.02, top + 0.02)
    })
    g.stroke()
  }
}
function Paper({
  a,
  sheet,
  locked,
  put,
  box,
  color,
  when,
  choose,
  onIssue,
  refCanvas,
}: {
  a: Ink
  sheet?: Sheet
  locked: boolean
  put: Change
  box: boolean
  color: Stroke['color']
  when?: number
  choose: (x: Frame) => void
  onIssue: (msg: string) => void
  refCanvas: { current: HTMLCanvasElement | null }
}) {
  const active = useRef<{ pointer: number; line: Stroke } | null>(null)
  const [frame, set] = useState<Frame>()
  const ratio = sheet ? sheet.canvas.height / sheet.canvas.width : 1.05
  const w = Math.max(1, Math.round(1280 / Math.max(1, ratio))),
    h = Math.max(1, Math.round(1280 * Math.min(1, ratio)))
  function redraw(extra?: Stroke) {
    const c = refCanvas.current
    if (c) paint(c, a, sheet, when, extra)
  }
  function cancel() {
    active.current = null
    set(undefined)
    redraw()
  }
  useLayoutEffect(() => {
    cancel()
  }, [a, sheet, locked, when, box, color])
  function move(e: PointerEvent<HTMLCanvasElement>, done: boolean) {
    const obj = active.current
    if (!obj || locked || e.pointerId !== obj.pointer) return
    const bounds = e.currentTarget.getBoundingClientRect()
    const x = (e.clientX - bounds.x) / bounds.width,
      y = (e.clientY - bounds.y) / bounds.height
    if (done && (x < 0 || x > 1 || y < 0 || y > 1)) {
      cancel()
      onIssue('已取消这次操作。')
      return
    }
    const n = point(x * 1000, y * 1000),
      l = obj.line
    if (n !== l.dots.at(-1)) l.dots.push(n)
    if (l.dots.length > 800) {
      // Downsample the in-progress stroke without ever joining consecutive pen lifts.
      l.dots = l.dots.filter((_, i) => i % 2 === 0)
    }
    if (!done) {
      if (box) set(surround(l.dots))
      else redraw(l)
      return
    }
    active.current = null
    set(undefined)
    if (box) choose(surround(l.dots))
    else
      void put((b) => addPath(b, l.color, l.dots)).then((ok) => {
        if (!ok) redraw()
      })
  }
  const focus = a.steps.find((s) => s.id === a.selected)
  const review =
    focus && !frame && when === undefined && focus.tag === '推导' && /[:：从]|换回/.test(focus.text)
      ? inspectStep(a, focus)
      : undefined
  const previousBox = review?.limits && review.paired && focus ? adjacent(a, focus)?.box : undefined
  return (
    <div className={'inkpad-paper' + (!sheet ? ' inkpad-ruled' : '')}>
      <canvas
        ref={refCanvas}
        width={w}
        height={h}
        aria-label="连续书写画布"
        style={{ touchAction: locked ? 'auto' : 'none' }}
        onPointerDown={(e) => {
          if (locked || !e.isPrimary || e.button !== 0 || active.current) return
          e.currentTarget.setPointerCapture(e.pointerId)
          active.current = {
            pointer: e.pointerId,
            line: { page: a.page, color, dots: [], start: 0, stop: 0 },
          }
          move(e, false)
        }}
        onPointerMove={(e) => move(e, false)}
        onPointerUp={(e) => move(e, true)}
        onPointerCancel={cancel}
        onLostPointerCapture={(e) => {
          if (e.pointerId === active.current?.pointer) cancel()
        }}
      />
      {previousBox && (
        <span
          className="inkpad-frame inkpad-first-bound"
          aria-hidden="true"
          style={{
            left: previousBox.x / 10 + '%',
            top: previousBox.y / 10 + '%',
            width: previousBox.w / 10 + '%',
            height: previousBox.h / 10 + '%',
          }}
        >
          <b>换元式</b>
        </span>
      )}
      {when === undefined &&
        (frame || focus) &&
        (() => {
          const b = frame ?? focus!.box
          return (
            <span
              className="inkpad-frame"
              style={{
                left: b.x / 10 + '%',
                top: b.y / 10 + '%',
                width: b.w / 10 + '%',
                height: b.h / 10 + '%',
              }}
            >
              {!frame && <b>{focus?.tag}</b>}
            </span>
          )
        })()}
    </div>
  )
}

function DivideInk({
  a,
  s,
  text,
  put,
  busy,
  after,
}: {
  a: Ink
  s: Step
  text: string
  put: Change
  busy: boolean
  after?: () => void
}) {
  const count = sheetLines(text).length
  if (count < 2 || (s.tag !== '推导' && s.tag !== '分录')) return null
  const issue = splitIssue(a, s, text)
  return (
    <div className="inkpad-stack">
      <small>
        {issue || '按非空行均分原框，问题保留在第一行。请逐行核对位置和文字，偏移可用「重绑」。'}
      </small>
      {!issue && (
        <button
          className="outline"
          disabled={busy}
          onClick={async () => {
            if (
              await put((b) => {
                if (b.steps.find((t) => t.id === s.id) !== s)
                  throw Error('原位置已改动，请重新核对。')
                return splitRows(b, s.id, text)
              })
            )
              after?.()
          }}
        >
          拆成 {count} 行待核
        </button>
      )}
    </div>
  )
}

function RowComparison({ a, s, put, muted }: { a: Ink; s: Step; put: Change; muted: boolean }) {
  const prev = adjacent(a, s)
  const report = inspectStep(a, s)
  const [correct, edit] = useState(false)
  const [draft, setText] = useState('')
  if (!report) return null
  const bound = report.limits ? report : undefined
  const paired = bound
    ? bound.paired
    : prev &&
      s.tag === '推导' &&
      prev.checked &&
      s.checked &&
      !s.locked &&
      !prev.locked &&
      !/[=＝]/.test(prev.text + s.text)
  const fault = sequence(a).find((x) => inspectStep(a, x)?.title.includes('不相等'))
  const different = bound ? bound.mismatch : report.title.includes('不相等')
  const ignore = !!s.ignored && s.ignored === pairKey(a, s)
  const first = s.submissions?.[0]
  return (
    <div
      className="inkpad-hint"
      data-check={bound?.mismatch ? 'limits' : undefined}
      aria-live="polite"
    >
      {paired && prev && (
        <div className="inkpad-pair">
          <div>
            <small>上一步 · 标记 {a.steps.indexOf(prev) + 1}</small>
            <p>{prev.text}</p>
          </div>
          <div>
            <small>这一步 · 标记 {a.steps.indexOf(s) + 1}</small>
            <p>{s.text}</p>
          </div>
        </div>
      )}
      <strong>{report.title}</strong>
      {different && !bound && s.tag === '推导' && <p>{compareHint(paired ? prev : undefined)}</p>}
      <p>{report.detail}</p>
      {!!first && (
        <div className="inkpad-pair">
          <div>
            <small>首次交卷 · v{first.version}</small>
            <p>{first.text}</p>
          </div>
          <div>
            <small>
              {a.handed ? '本次交卷' : '当前稿'} · v{s.version}
            </small>
            <p>{s.checked && !s.locked ? s.text : '待核对'}</p>
          </div>
        </div>
      )}
      {paired && !muted && (bound ? bound.canRevert : different || ignore) && (
        <button
          className="link"
          onClick={() => put((b) => markStep(b, { ignored: ignore ? undefined : pairKey(a, s) }))}
        >
          {bound
            ? ignore
              ? '恢复换元核对'
              : '我会先换回 x'
            : ignore
              ? '恢复相邻试算'
              : '这两行无需相等'}
        </button>
      )}
      {different && !muted && !correct && (
        <button
          className="outline"
          onClick={() => {
            edit(true)
            setText(s.text)
          }}
        >
          只改这一步
        </button>
      )}
      {different && !muted && correct && (
        <>
          <Input label="修正后这一行" max={360} value={draft} set={setText} />
          <div className="inkpad-spread">
            <button className="link" onClick={() => edit(false)}>
              取消修改
            </button>
            <button
              className="primary"
              disabled={!draft.trim() || s.text === draft.trim()}
              onClick={async () => {
                if (
                  await put((b) => {
                    if (b.steps.find((t) => t.id === s.id) !== s || b.selected !== s.id)
                      throw Error('原位置已改动，请重新核对。')
                    return markStep(transcribe(b, draft.trim()), { checked: true })
                  })
                )
                  edit(false)
              }}
            >
              确认改字并复核
            </button>
          </div>
        </>
      )}
      {fault && (
        <button
          className="link"
          onClick={() => put((x) => ({ ...x, page: fault.page, selected: fault.id }))}
        >
          第一处试算不等 · 第 {fault.page + 1} 页标记 {a.steps.indexOf(fault) + 1}
        </button>
      )}
      <small>
        {s.tag === '分录'
          ? '同一框拆分的分录为一组。手工逐行标记时每页只记一笔业务。'
          : bound
            ? '根据本人确认的两行文字在本机核对。不会改写原笔迹。'
            : '只试算等式或相邻表达式，不判定解方程步骤，不代替证明。'}
      </small>
    </div>
  )
}

function VerifyInk({
  a,
  tip,
  step,
  put,
  canvas,
  stop,
}: {
  a: Ink
  tip: boolean
  step: Step
  put: Change
  canvas: HTMLCanvasElement
  stop: () => void
}) {
  const [extra, load] = useState<File | null>(null)
  const [part, crop] = useState<Rect>()
  const { sheet, err } = useSheet(extra)
  const [status, wait] = useState('')
  const [warning, warn] = useState('')
  const [text, write] = useState('')
  const [zoom] = useState(() => {
    const b = frameOf(step.box),
      out = document.createElement('canvas')
    out.width = Math.max(1, Math.round(b.w * canvas.width))
    out.height = Math.max(1, Math.round(b.h * canvas.height))
    out.getContext('2d')!.drawImage(canvas, -b.x * canvas.width, -b.y * canvas.height)
    return out
  })
  const view = useRef<HTMLCanvasElement>(null)
  useLayoutEffect(() => {
    view.current?.getContext('2d')?.drawImage(zoom, 0, 0)
  }, [zoom])
  async function read() {
    if (status || (extra && !sheet)) return
    wait('准备本机识别…')
    warn('')
    try {
      const box: Sheet = sheet ?? {
        canvas: zoom,
        angle: 0,
        page: 1,
        pages: 1,
        content: '',
        url: '',
        source: new Blob(),
      }
      const value = await recognize(box, extra ? part : undefined, wait)
      if (!value) warn('没有读清文字。可以补拍或直接校正。')
      else if (value.length > 360) warn('内容超过 360 字，请缩小选区。')
      else write(value)
    } catch {
      warn('本机识别资源未就绪。可以直接输入，稍后下载离线包。')
    } finally {
      wait('')
    }
  }
  return (
    <Modal title="核对这一步" onClose={stop}>
      <canvas
        className="inkpad-crop"
        ref={view}
        width={zoom.width}
        height={zoom.height}
        aria-label="选中的原位置"
      />
      <label className="outline">
        <Camera />
        补拍或选择局部图片
        <input
          className="inkpad-file"
          disabled={!!status}
          aria-label="补拍局部"
          type="file"
          accept="image/jpeg,image/png,image/webp"
          onChange={(e) => {
            const f = e.target.files?.[0]
            if (!f) return
            if (!/^image\/(png|webp|jpeg)$/.test(f.type) || f.size > 24 * 1024 * 1024) {
              warn('请选 24 MiB 以内的常见图片。')
              return
            }
            load(f)
            crop(undefined)
            write('')
            warn('')
          }}
        />
      </label>
      {sheet && (
        <Surface
          sheet={sheet}
          rects={part ? [part] : []}
          mark={(b) => {
            if (!status) {
              crop(b)
              write('')
            }
          }}
          compact
        />
      )}
      {extra && (
        <button
          className="link"
          disabled={!!status}
          onClick={() => {
            load(null)
            crop(undefined)
            write('')
          }}
        >
          改用原选区
        </button>
      )}
      <small>补图只用于核对文字，不存图。手写、上下标和分式易误识别，请对照后再确认。</small>
      <button className="outline" disabled={!!status || (!!extra && !sheet)} onClick={read}>
        {status || '本机识别这一处'}
      </button>
      {(warning || err) && <Banner tone="warn">{warning || err}</Banner>}
      <Input
        label="校正后文字"
        value={text}
        multi={2}
        max={360}
        set={write}
        placeholder={tip ? '例如 (x+1)^2' : '也可以手动输入'}
      />
      <button
        className="primary"
        disabled={
          !!status ||
          !text.trim() ||
          ((step.tag === '推导' || step.tag === '分录') && sheetLines(text).length > 1)
        }
        onClick={async () => {
          if (
            await put((b) => {
              if (b.selected !== step.id) throw Error('当前标记已切换，请重试。')
              return markStep(transcribe(b, text), { locked: false, checked: true })
            })
          )
            stop()
        }}
      >
        确认并替换这行
      </button>
      <DivideInk a={a} s={step} text={text} put={put} busy={!!status} after={stop} />
    </Modal>
  )
}

function FieldStudy({ s, put }: { s: Step; put: Change }) {
  const { item, lens, note } = stepNotes(s)
  const [more, set] = useState(false)
  return (
    <>
      <div className="inkpad-row">
        <label className="field">
          <span>本人确认的对象</span>
          <select
            aria-label="本人确认的对象"
            value={item.object}
            onChange={(e) => {
              const target = guides.find((g) => g.object === e.target.value)!
              void put((a) => markStep(a, { object: target.object, lens: target.lenses[0].name }))
            }}
          >
            {guides.map((g) => (
              <option key={g.object}>{g.object}</option>
            ))}
          </select>
        </label>
        <label className="field">
          <span>观察角度</span>
          <select
            aria-label="观察角度"
            value={lens.name}
            onChange={(e) => put((a) => markStep(a, { lens: e.target.value }))}
          >
            {item.lenses.map((x) => (
              <option key={x.name}>{x.name}</option>
            ))}
          </select>
        </label>
      </div>
      <p>{lens.look}</p>
      <small>角度只提供观察问题。只写图中能指出的细节，把解释填在猜想栏，无法辨认可留空。</small>
      <Input
        label="直接看见或听见的"
        value={note.fact}
        set={(v) => put((a) => writeFact(a, 'fact', v))}
        max={360}
        multi={2}
      />
      <Input
        label="我的猜想"
        value={note.guess}
        set={(v) => put((a) => writeFact(a, 'guess', v))}
        max={360}
        multi={2}
      />
      <Banner tone="warn">{lens.limit}</Banner>
      <Input
        label="下次怎样核对"
        value={note.check}
        set={(v) => put((a) => writeFact(a, 'check', v))}
        placeholder={lens.next}
        max={360}
        multi={2}
      />
      <button className="link" onClick={() => set(!more)}>
        {more ? '收起' : '所有角度 · ' + s.notes.length}
      </button>
      {more &&
        s.notes.map((x) => (
          <button
            key={x.object + x.lens}
            className="inkpad-fact"
            onClick={() => put((a) => markStep(a, { object: x.object, lens: x.lens }))}
          >
            {x.object} · {x.lens}　{x.fact || '待观察'}
          </button>
        ))}
      <small>提示按你选择的对象提供。切换角度会分别保存记录，不读取地理位置。</small>
    </>
  )
}

function StepBody({
  e,
  a,
  s,
  put,
  canvas,
  muted,
}: {
  e: Entry
  a: Ink
  s: Step
  put: Change
  canvas: { current: HTMLCanvasElement | null }
  muted: boolean
}) {
  const [verify, open] = useState(false)
  const [accepted, set] = useState(false)
  const { save, notice, go } = useApp()
  const multi = (s.tag === '推导' || s.tag === '分录') && sheetLines(s.text).length > 1
  const patch = (k: Partial<Step>) => put((b) => markStep(b, k))
  async function ask() {
    if (accepted || !s.checked || !s.text || s.locked) return
    if (
      !confirm(
        '把已确认的一行文字和问题另存为仅本机疑问？仅一句时将它选为依据并记录已读。原图和笔迹不复制，只在本机保留返回位置。原稿改字、撤权或删除后，已确认的副本仍可独立使用。',
      )
    )
      return
    set(true)
    const prompt = s.ask.trim() || (s.tag === '推导' ? '如何核对这步算式？' : '')
    const question = initial(prompt || '草稿里圈出的一句话', {
      text: s.text,
      course: e.course,
      local: true,
      inkReturn: {
        owner: e.id,
        version: e.version,
        revision: e.sourceRevision ?? 1,
        step: s.id,
        edit: s.version,
      },
      sourceName: '本人核对的草稿 · 第 ' + (s.page + 1) + ' 页 · v' + s.version,
    })
    if (sentences(question.text).length === 1) {
      question.guidance = [{ ...startGuide(question, prompt), segment: 0, checked: true }]
      question.draft = withHelp(begin(question, false), 'read')
    }
    if (
      await save((d) => {
        const owner = d.entries.find((x) => x.id === e.id)
        const part = owner?.ink?.steps.find((y) => y.id === s.id)
        if (
          !owner ||
          owner.version !== e.version ||
          (owner.sourceRevision ?? 1) !== (e.sourceRevision ?? 1) ||
          owner.ink?.selected !== s.id ||
          owner.archived ||
          owner.verify ||
          owner.draft ||
          owner.attempts.at(-1)?.dispute ||
          owner.kind === 'cover' ||
          owner.kind === 'cloze' ||
          owner.ink?.paused ||
          (owner.ink?.mode === '独立训练' && !owner.ink.handed) ||
          !part?.checked ||
          part.locked ||
          part.text !== s.text ||
          part.version !== s.version ||
          part.ask !== s.ask
        )
          throw Error('草稿已变更，请先核对。')
        return { ...d, entries: [question, ...d.entries], resume: question.id }
      })
    ) {
      notice('已另存这行文字，仅在本机学习')
      go('guide/' + question.id)
    }
    set(false)
  }
  return (
    <section className="inkpad-step">
      <div className="inkpad-row">
        <strong>
          第 {s.page + 1} 页 · 标记 {a.steps.indexOf(s) + 1}
        </strong>
        <small>第 {s.version} 次校对</small>
      </div>
      <fieldset disabled={muted} className="inkpad-stack">
        <div className="inkpad-options">
          {marks.map((t) => (
            <button key={t} aria-pressed={s.tag === t} onClick={() => patch({ tag: t })}>
              {t}
            </button>
          ))}
        </div>
        {s.tag === '现场观察' ? (
          <FieldStudy s={s} put={put} />
        ) : (
          <>
            <Input
              label={s.tag === '推导' ? '这步算式' : s.tag === '分录' ? '本笔分录' : '框内文字'}
              value={s.text}
              multi={2}
              max={360}
              placeholder={
                s.tag === '推导' ? '每行写一个表达式，例如 (x+1)^2' : '核对框中内容，可直接改字'
              }
              set={(x) => put((b) => transcribe(b, x))}
            />
            {(s.tag === '推导' || s.tag === '分录') && (
              <small>
                在一个选区里逐行输入，或识别后按行拆分。
                {s.tag === '分录' ? '一组记一笔人民币业务，每行填借贷方向、科目、金额。' : ''}
              </small>
            )}
            {s.tag === '推导' && (a.mode === '边写边查' || a.handed) && (
              <details className="inkpad-bound-format">
                <summary>两行核对换元上下限</summary>
                <p>
                  第一行写 <code>u=2x+1，x:0→2</code>，第二行写自己算出的 <code>u:下限→上限</code>
                  。在同一页由上至下分别确认。也可在一个框内换行后拆成两行。
                </p>
                <small>
                  支持 u 或 t，非零整数倍的 x 或 x² 加减整数。系数、常数、原界绝对值最多
                  999。若先换回原变量再代入，可以说明做法。
                </small>
              </details>
            )}
            <DivideInk a={a} s={s} text={s.text} put={put} busy={muted} />
            <div className="inkpad-spread">
              <button
                className="link"
                disabled={muted}
                onClick={() => {
                  if (canvas.current) open(true)
                }}
              >
                <Camera />
                识别或补拍局部
              </button>
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={s.locked}
                  onChange={(x) => patch({ locked: x.target.checked, checked: false })}
                />
                看不清
              </label>
            </div>
            <button
              className="outline"
              disabled={!s.text.trim() || s.locked || s.checked || multi}
              onClick={() => patch({ checked: true })}
            >
              {s.checked ? '这行已确认' : '确认这行文字'}
              <Check />
            </button>
            <Input
              label="指着这里想问什么"
              placeholder="例如 这里为什么少了一项？"
              value={s.ask}
              set={(ask) => patch({ ask })}
              max={420}
            />
            {!muted && <AskHere key={s.version} write={(ask) => patch({ ask })} />}
            {s.prior.length > 0 && (a.mode !== '独立训练' || a.handed) && (
              <details>
                <summary>核对前的文字 · {s.prior.length}</summary>
                {s.prior.map((v) => (
                  <p key={v.version}>
                    v{v.version}　{v.text}
                  </p>
                ))}
              </details>
            )}
          </>
        )}
      </fieldset>
      <RowComparison a={a} s={s} put={put} muted={muted} />
      {s.tag !== '现场观察' && !a.paused && (a.mode !== '独立训练' || a.handed) && (
        <button
          className="outline"
          disabled={!s.checked || s.locked || !s.text.trim() || accepted}
          onClick={ask}
        >
          <SquareArrowOutUpRight />
          另存并用本机提示
        </button>
      )}
      <button
        className="link inkpad-danger"
        disabled={muted}
        onClick={() => {
          if (confirm('删除这处标记及校对文字？原笔迹保留。'))
            void put((b) => ({ ...b, selected: '', steps: b.steps.filter((y) => y.id !== s.id) }))
        }}
      >
        <Trash2 />
        移除标记
      </button>
      {verify && canvas.current && !muted && (
        <VerifyInk
          a={a}
          step={s}
          tip={s.tag === '推导'}
          stop={() => open(false)}
          put={put}
          canvas={canvas.current}
        />
      )}
    </section>
  )
}
export function NewInk({ course, stop }: { course: string; stop: () => void }) {
  const [name, set] = useState(''),
    [busy, wait] = useState(false)
  const { go, add } = useApp()
  return (
    <Modal title="多页推导草稿" onClose={stop}>
      <p>先写几步，再圈出想核对的地方。笔迹和校对记录在本机保存，过程回放默认关闭。</p>
      <Input label="草稿名称" value={name} set={set} max={120} placeholder="例如 二项式展开" />
      <button
        className="primary"
        disabled={busy || !name.trim()}
        onClick={async () => {
          wait(true)
          const record = initial(name.trim(), {
            course: course || '我的学习',
            local: true,
            ink: blankInk(),
          })
          if (await add([record])) {
            stop()
            go('ink/' + record.id)
          }
          wait(false)
        }}
      >
        打开空白纸
      </button>
    </Modal>
  )
}
export default function InkPage({ entry: e }: { entry: Entry }) {
  const { save, notice, go } = useApp()
  const [a, set] = useState(e.ink ?? blankInk()),
    ref = useRef(a),
    revision = useRef(e.updated),
    failed = useRef(false)
  const [flag, state] = useState(e.ink ? '已存本机' : '写第一笔后保存')
  const [source, load] = useState<Blob | null>(null),
    [error, warn] = useState('')
  const [tool, select] = useState('写字'),
    [color, paintWith] = useState<Stroke['color']>('墨色')
  const [rect, options] = useState<Frame>()
  const [when, replay] = useState<number>(),
    [playing, start] = useState(false)
  const picture = e.media?.kind === 'image' || e.media?.kind === 'pdf' ? e.media : null
  const { sheet, err } = useSheet(source, picture?.page, picture?.angle)
  const paper = useRef<HTMLCanvasElement>(null)
  const image = a.page === 0 ? sheet : undefined
  const waiting = a.page === 0 && picture !== null && !image
  const frozen = a.mode === '独立训练' && a.handed
  const locked = a.paused || when !== undefined || waiting || frozen
  const active = a.steps.find((s) => s.id === a.selected)
  const unavailable =
    e.archived ||
    !!e.draft ||
    e.verify ||
    !!e.attempts.at(-1)?.dispute ||
    e.kind === 'cover' ||
    e.kind === 'cloze' ||
    (!e.ink && !picture)
  usePrevent(failed.current ? '修改还没有保存，离开会丢失本页更改。' : '')
  useEffect(() => {
    if (picture && !unavailable) {
      let done = false
      media(picture.id)
        .then((x) => {
          if (!done) load(x)
        })
        .catch(() => warn('原件无法读取，请回资料库检查。'))
      return () => {
        done = true
      }
    }
  }, [picture?.id, unavailable])
  useEffect(() => {
    if (when === undefined || !playing || when >= a.tick) {
      start(false)
      return
    }
    const h = setTimeout(() => replay(when + 1), 360)
    return () => clearTimeout(h)
  }, [when, playing, a.tick])
  const put: Change = async (fn) => {
    if (failed.current) return false
    let next: Ink
    try {
      next = fn(ref.current)
    } catch (err) {
      notice(errorText(err))
      return false
    }
    if (next === ref.current) return true
    ref.current = next
    set(next)
    state('保存中…')
    const ok = await save((d) => {
      const old = d.entries.find((r) => r.id === e.id)
      if (
        !old ||
        failed.current ||
        old.archived ||
        old.draft ||
        old.verify ||
        old.kind === 'cover' ||
        old.kind === 'cloze' ||
        old.attempts.at(-1)?.dispute ||
        old.updated !== revision.current
      )
        throw Error('原件或其他窗口有改动，请重新核对。')
      const updated = Math.max(Date.now(), old.updated + 1)
      revision.current = updated
      return {
        ...d,
        entries: [{ ...old, ink: next, updated }, ...d.entries.filter((r) => r.id !== old.id)],
        resume: old.id,
      }
    })
    if (!ok) {
      failed.current = true
      state('尚未保存')
    } else if (next === ref.current) state('已存本机')
    return ok
  }
  function mark(box: Frame, force = false) {
    if (locked) return
    if (!force && tool !== '重绑' && overlaps(a, box).length) {
      options(box)
      return
    }
    void put((b) => identify(b, box, tool === '重绑')).then((ok) => {
      if (ok) {
        select('写字')
        options(undefined)
      }
    })
  }
  function pick(s: Step) {
    if (a.paused) return
    options(undefined)
    select('写字')
    void put((b) => ({ ...b, page: s.page, selected: s.id }))
  }
  function page(i: number) {
    options(undefined)
    select('写字')
    void put((b) => changePage(b, i))
  }
  if (unavailable)
    return (
      <>
        <Title title="推导草稿" back="library" />
        <Banner tone="warn">原件正在核对、已归档或有独立练习未提交。回原件处理后再继续。</Banner>
      </>
    )
  return (
    <div className="inkpad">
      <Title back={'item/' + e.id} title="推导草稿" subtitle={e.prompt + ' · ' + flag}>
        <button className="link" onClick={() => go('library')}>
          资料库
        </button>
      </Title>
      {failed.current && (
        <Banner tone="bad">本次更改未保存，请保留当前页面，先核对其他窗口与存储空间。</Banner>
      )}
      <fieldset disabled={failed.current} className="inkpad-grid">
        <div className="inkpad-stack">
          <div className="inkpad-spread">
            <select
              aria-label="书写模式"
              disabled={a.paused || (a.mode === '独立训练' && !a.handed) || when !== undefined}
              value={a.mode}
              onChange={(e) => {
                const mode = e.target.value as Ink['mode']
                void put((b) => ({ ...b, mode, handed: false }))
              }}
            >
              {paperModes.map((m) => (
                <option key={m}>{m}</option>
              ))}
            </select>
            <button
              className="link"
              disabled={when !== undefined}
              onClick={() => put((b) => ({ ...b, paused: !b.paused }))}
            >
              {a.paused ? <Play /> : <CirclePause />}
              {a.paused ? '继续书写' : '暂停'}
            </button>
          </div>
          {a.paused && <Banner>已暂停，当前不记录笔迹或修改。</Banner>}
          <div className="inkpad-bar">
            <div className="inkpad-options">
              {['写字', '圈这里', '重绑'].map((x, i) => (
                <button
                  key={x}
                  disabled={locked || (i === 2 && !active)}
                  aria-pressed={tool === x}
                  onClick={() => select(x)}
                >
                  {i === 0 ? <PenLine /> : i === 1 ? <Scan /> : null}
                  {x}
                </button>
              ))}
            </div>
            <button
              className="icon"
              aria-label="撤销末笔"
              disabled={locked || !visible(a).length}
              onClick={() => put(eraseLast)}
            >
              <Undo2 />
            </button>
          </div>
          {(err || error) && <Banner tone="bad">{err || error}</Banner>}
          <div className="inkpad-area">
            {waiting ? (
              <p>正在打开这一页…</p>
            ) : (
              <Paper
                a={a}
                sheet={image}
                locked={locked}
                put={put}
                color={color}
                when={when}
                refCanvas={paper}
                box={tool !== '写字'}
                choose={mark}
                onIssue={notice}
              />
            )}
          </div>
          <div className="inkpad-spread">
            <div className="inkpad-options inkpad-color">
              {(Object.keys(colors) as Stroke['color'][]).map((name) => (
                <button
                  key={name}
                  disabled={locked}
                  aria-label={name}
                  aria-pressed={name === color}
                  onClick={() => {
                    paintWith(name)
                    select('写字')
                  }}
                >
                  <i style={{ background: colors[name] }} />
                </button>
              ))}
            </div>
            <div className="inkpad-options">
              <button
                aria-label="上一页草稿"
                disabled={!a.page || a.paused || when !== undefined}
                onClick={() => page(a.page - 1)}
              >
                <ChevronLeft />
              </button>
              <span>
                {a.page + 1} / {a.total}
              </span>
              <button
                aria-label={a.page === a.total - 1 ? '添一页草稿' : '下一页草稿'}
                disabled={
                  a.paused ||
                  a.page === 7 ||
                  when !== undefined ||
                  (frozen && a.page === a.total - 1)
                }
                onClick={() => page(a.page + 1)}
              >
                {a.page === a.total - 1 ? '＋页' : <ChevronRight />}
              </button>
            </div>
          </div>
          {when === undefined && (
            <>
              <small>
                {tool === '重绑'
                  ? '拖框或按行号，把当前标记移到新位置。'
                  : tool === '圈这里'
                    ? '在纸上拖出范围，也可以直接按行号。'
                    : '按住写字，松手断笔。滑出后松手取消，暂停后可滑动浏览。'}
              </small>
              <div className="inkpad-options inkpad-lines">
                {[0, 1, 2, 3, 4].map((n) => (
                  <button key={n} disabled={locked} onClick={() => mark(rowFrame(n))}>
                    第{n + 1}行
                  </button>
                ))}
              </div>
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={a.history}
                  disabled={a.paused || frozen}
                  onChange={(e) => {
                    const on = e.target.checked
                    if (
                      confirm(
                        on
                          ? '从现在开始保存新笔迹的顺序，包括之后撤销的笔画？以前的笔画不进入回放。'
                          : '停止并清除回放和已撤销笔迹？保留当前可见笔迹。',
                      )
                    )
                      void put((b) => retain(b, on))
                  }}
                />
                保留后续书写过程
              </label>
              {a.history && a.tick > 0 && (
                <button className="outline" disabled={a.paused} onClick={() => replay(0)}>
                  <History />
                  回放此页新笔迹
                </button>
              )}
            </>
          )}
          {when !== undefined && (
            <>
              <input
                type="range"
                aria-label="笔画进度"
                min={0}
                max={a.tick}
                value={when}
                onChange={(e) => {
                  start(false)
                  replay(+e.target.value)
                }}
              />
              <div className="inkpad-spread">
                <button
                  className="outline"
                  onClick={() => {
                    if (when === a.tick) replay(0)
                    start(!playing)
                  }}
                >
                  {playing ? '暂停回放' : '播放笔迹'}
                </button>
                <span>
                  {when} / {a.tick}
                </span>
                <button className="link" onClick={() => replay(undefined)}>
                  返回当前稿
                </button>
              </div>
            </>
          )}
          {a.mode === '独立训练' && !a.handed && (
            <small>
              交卷仅在本机记录已确认的推导和分录，保留首次及最近一次文字。移除标记时一起删除。
            </small>
          )}
          {a.mode === '独立训练' && (
            <button
              className="primary"
              disabled={a.paused || when !== undefined}
              onClick={() => put(handPaper)}
            >
              {a.handed ? '重新作答' : '交卷并试算'}
            </button>
          )}
        </div>
        <div className="inkpad-stack">
          {a.steps.length > 0 && (
            <div className="inkpad-options inkpad-marks">
              {a.steps.map((s, i) => (
                <button
                  disabled={a.paused || when !== undefined}
                  key={s.id}
                  aria-pressed={s === active}
                  onClick={() => pick(s)}
                >
                  标记 {i + 1} · {s.tag}
                </button>
              ))}
            </div>
          )}
          {active && when === undefined ? (
            <StepBody
              key={active.id}
              e={e}
              a={a}
              s={active}
              put={put}
              muted={locked}
              canvas={paper}
            />
          ) : (
            <aside>
              <h2>把问题留在纸上</h2>
              <p>
                点行号或选「圈这里」标出一步。标记为推导后，选择「边写边查」试算相邻两行；独立训练等到交卷才给提示。
              </p>
              <small>本机保存，最多 8 页。现场照片可选择观察角度，分别记下事实和猜想。</small>
            </aside>
          )}
        </div>
      </fieldset>
      {rect && (
        <Modal title="这里已有标记" onClose={() => options(undefined)}>
          <p>选择已有位置，或单独标记这次圈选。</p>
          {overlaps(a, rect).map((s) => (
            <button className="outline" key={s.id} onClick={() => pick(s)}>
              回到标记 {a.steps.indexOf(s) + 1} · {s.tag}
            </button>
          ))}
          <button className="primary" onClick={() => mark(rect, true)}>
            仍然新建标记
          </button>
        </Modal>
      )}
    </div>
  )
}
