import { useEffect, useRef, useState } from 'react'
import { ChevronLeft, ChevronRight, Scan } from 'lucide-react'
import { Modal } from './ui.tsx'
import { Surface, type Sheet } from './media.tsx'
import type { Rect } from './model.ts'

const units = ['左边', '上边', '右边', '下边']
type Borders = [number, number, number, number]
function sides(r: Rect): Borders {
  const pos = [r.x, r.y, r.x + r.w, r.y + r.h].map((v) => Math.round(v * 1000))
  return [
    Math.min(pos[0], pos[2] - 12),
    Math.min(pos[1], pos[3] - 6),
    Math.min(1000, pos[2]),
    Math.min(1000, pos[3]),
  ]
}
export function FineRegion({
  sheet,
  rects,
  disabled,
  apply,
}: {
  sheet: Sheet
  rects: Rect[]
  disabled: boolean
  apply: (rect: Rect) => void
}) {
  const [open, toggle] = useState(false)
  return (
    <>
      <button className="textbutton" disabled={disabled} onClick={() => toggle(true)}>
        <Scan />
        {rects.length ? '精调选区' : '不用拖动，框选一行'}
      </button>
      {open && (
        <Editor
          sheet={sheet}
          rects={rects}
          cancel={() => toggle(false)}
          apply={(r) => {
            apply(r)
            toggle(false)
          }}
        />
      )}
    </>
  )
}
function Editor({
  sheet,
  rects,
  apply,
  cancel,
}: {
  sheet: Sheet
  rects: Rect[]
  apply: (rect: Rect) => void
  cancel: () => void
}) {
  const original = rects.at(-1) ?? { x: 0.05, y: 0.42, w: 0.9, h: 0.16 }
  const [box, draw] = useState<Borders>(() => sides(original))
  const patch = useRef<HTMLCanvasElement>(null)
  const [l, t, r, b] = box
  const next = { x: l / 1000, y: t / 1000, w: (r - l) / 1000, h: (b - t) / 1000 }
  const ranges = [
    [0, r - 12],
    [0, b - 6],
    [l + 12, 1000],
    [t + 6, 1000],
  ]
  useEffect(() => {
    const c = patch.current
    if (!c) return
    const { canvas: src } = sheet
    const w = (src.width * (r - l)) / 1000,
      h = (src.height * (b - t)) / 1000
    const scale = Math.min(1200 / w, 390 / h)
    c.width = Math.max(1, Math.round(w * scale))
    c.height = Math.max(1, Math.round(h * scale))
    c.getContext('2d')!.drawImage(
      src,
      (src.width * l) / 1000,
      (src.height * t) / 1000,
      w,
      h,
      0,
      0,
      c.width,
      c.height,
    )
  }, [l, t, r, b, sheet])
  return (
    <Modal title="精调选区" onClose={cancel}>
      <small>只调整最后一处。拖动边界，或点左右按钮移动 0.2%。确认后再识别。</small>
      <div className="framing">
        <Surface compact sheet={sheet} rects={[next]} mark={(v) => draw(sides(v))} />
        <div className="sample-crop">
          <canvas ref={patch} aria-label="当前选中内容的放大预览" />
        </div>
      </div>
      {units.map((name, i) => {
        const v = box[i],
          [min, max] = ranges[i]
        const nudge = (n: number) =>
          draw(
            (old) => old.map((x, j) => (i === j ? Math.max(min, Math.min(max, n)) : x)) as Borders,
          )
        return (
          <div className="fine-edge" key={name}>
            <label htmlFor={'edge-' + i}>
              {name} <small>{v / 10}%</small>
            </label>
            <button
              className="icon"
              aria-label={'减小' + name}
              disabled={v === min}
              onClick={() => nudge(v - 2)}
            >
              <ChevronLeft />
            </button>
            <input
              type="range"
              id={'edge-' + i}
              aria-label={name}
              min={min}
              max={max}
              value={v}
              aria-valuetext={v / 10 + '%'}
              onChange={(e) => nudge(e.currentTarget.valueAsNumber)}
            />
            <button
              className="icon"
              aria-label={'增大' + name}
              disabled={v === max}
              onClick={() => nudge(v + 2)}
            >
              <ChevronRight />
            </button>
          </div>
        )
      })}
      <div className="row wrap">
        <button className="outline" onClick={cancel}>
          取消
        </button>
        <button className="link" onClick={() => draw(sides(original))}>
          还原
        </button>
        <button className="primary" onClick={() => apply(next)}>
          使用此选区
        </button>
      </div>
    </Modal>
  )
}
