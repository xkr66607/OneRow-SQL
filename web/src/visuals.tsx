import { useId, useRef, useEffect, useState, type ReactNode } from 'react'
import { RotateCcw, ChevronLeft, ChevronRight } from 'lucide-react'
import { observe, controls, normalize, counter } from './experiment.ts'
import { type Topic } from './catalog.ts'
const mint = '#c3f490',
  gold = '#ffce83',
  ink = '#124c40',
  mist = '#abdaca'
export function Glyph({ id }: { id: string }) {
  return (
    <svg
      className={'glyph ink-' + id}
      viewBox="0 0 60 60"
      fill="none"
      aria-hidden="true"
      stroke="currentColor"
      strokeWidth="1.9"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      {id === 'linear' ? (
        <>
          <path fill="currentColor" opacity=".12" d="M12 25 34 12 48 21 26 34v15l-14-9z" />
          <path d="M12 25 34 12 48 21 26 34 12 25v15l14 9 22-13V21M26 34v15" />
          <path d="M34 12v15L12 40m22-13 14 9" strokeDasharray="2 3" />
        </>
      ) : id === 'calculus' ? (
        <>
          <path d="M10 39h39M28 11v39" opacity=".52" />
          <path d="M10 35C18 50 22 8 32 26S46 40 49 12M11 49 44 11" />
          <circle cx="21" cy="37" r="3" fill="currentColor" />
        </>
      ) : id === 'physics' ? (
        <>
          <path d="M12 11h36m-17 0L16 38M31 11v32m0-32 12 22" strokeDasharray="3 3" />
          <path d="m31 11 14 25M13 38q16 15 35 0" />
          <circle cx="45" cy="36" r="5" fill="currentColor" />
          <circle cx="16" cy="38" r="5" />
        </>
      ) : id === 'policy' ? (
        <>
          <circle cx="30" cy="30" r="18" />
          <ellipse cx="30" cy="30" rx="8" ry="18" />
          <path d="M12 30h36M15 20q15 8 30 0M15 40q15-8 30 0" />
        </>
      ) : (
        <>
          <rect x="17" y="17" width="26" height="26" rx="5" />
          <path d="M24 24h12v12H24zM23 11v6m7-6v6m7-6v6M23 43v6m7-6v6m7-6v6M11 23h6m-6 7h6m-6 7h6m26-14h6m-6 7h6m-6 7h6" />
        </>
      )}
    </svg>
  )
}
export function Plot({
  id,
  values,
  front = false,
}: {
  id: string
  values: number[]
  front?: boolean
}) {
  const [a, b] = normalize(id, values)
  const uid = useId().replace(/[^a-z0-9]/gi, '')
  let field: ReactNode = null,
    grid = true
  function label(x: number, y: number, s: string, c = mist, size = 14) {
    return (
      <text x={x} y={y} textAnchor="middle" fill={c} fontSize={size} fontWeight="550">
        {s}
      </text>
    )
  }
  function line(x: number, y: number, u: number, v: number, c = mint, dash = '', w = 2.7) {
    return (
      <line
        x1={x}
        x2={u}
        y1={y}
        y2={v}
        stroke={c}
        strokeDasharray={dash}
        strokeWidth={w}
        strokeLinecap="round"
      />
    )
  }
  function dot(x: number, y: number, c = mint) {
    return (
      <g>
        <circle cx={x} cy={y} r={11} fill={c} opacity=".18" />
        <circle cx={x} cy={y} r={4.8} stroke={ink} strokeWidth="1.3" fill={c} />
      </g>
    )
  }
  function axes(x: number, y: number) {
    return (
      <g opacity=".65">
        <path
          d={'M10 ' + y + 'H312l-6 -4m6 4-6 4 M' + x + ' 184V10l4 6m-4-6-4 6'}
          stroke={mist}
          strokeWidth="1.1"
          fill="none"
        />
        {label(309, y + 17, 'x')}
        {label(x - 13, 15, 'y')}
      </g>
    )
  }
  function box(x: number, y: number, w: number, s: string, c = mint) {
    return (
      <g>
        <rect x={x} y={y} width={w} height={32} rx={5} fill={c} opacity=".13" />
        <rect x={x} y={y} width={w} height={32} rx={5} stroke={c} fill="none" />
        {label(x + w / 2, y + 21, s, c)}
      </g>
    )
  }
  if (id === 'lin1') {
    const scale = 25,
      x = 126,
      y = 126,
      u = (b - 2) / (a - 1)
    const xx = x + (2 - u) * scale,
      yy = y - u * scale
    const eq = (k: number, h: number, c: string, dash = '') =>
      line(x + (h - 6 * k) * scale, y - 6 * scale, x + (h + 3 * k) * scale, y + 3 * scale, c, dash)
    field = (
      <>
        {axes(x, y)}
        {eq(1, 2, mint)}
        {eq(a, b, gold, a === 1 && b === 2 ? '8 8' : '')}
        {a !== 1 && (
          <>
            {line(xx, y, xx, yy, mist, '4 4', 1)}
            {line(x, yy, xx, yy, mist, '4 4', 1)}
            {dot(xx, yy, '#fff')}
            {label(
              xx > 205 ? xx - 32 : xx + 32,
              yy < 28 ? yy + 21 : yy - 12,
              '(' + (2 - u) + ', ' + u + ')',
              '#fff',
              front ? 18 : 14,
            )}
          </>
        )}
        {label(246, 26, 'x + y = 2', mint, front ? 21 : 15)}
        {label(
          65,
          180,
          (a === 0 ? 'x' : 'x + ' + (a === 1 ? '' : a) + 'y') + ' = ' + b,
          gold,
          front ? 21 : 15,
        )}
      </>
    )
  } else if (['lin2', 'lin3', 'lin4', 'lin6'].includes(id)) {
    const [x, y, r] =
      id === 'lin2'
        ? [78, 158, 28]
        : id === 'lin3'
          ? [120, 141, 42]
          : id === 'lin4'
            ? [163, 98, 35]
            : [163, 140, 42]
    const [u, v, w, z] =
      id === 'lin2'
        ? [2 * a, 1, 2, a]
        : id === 'lin3'
          ? [2, 1, 1, a]
          : id === 'lin4'
            ? [a, 0, b, b]
            : [b, 1, a * b, 1]
    const sum = id === 'lin3' || id === 'lin4'
    const X = (d: number) => x + d * r,
      Y = (d: number) => y - d * r
    field = (
      <>
        {axes(x, y)}
        {sum && (
          <>
            <path
              d={
                'M' +
                x +
                ' ' +
                y +
                'L' +
                X(u) +
                ' ' +
                Y(v) +
                'L' +
                X(u + w) +
                ' ' +
                Y(v + z) +
                'L' +
                X(w) +
                ' ' +
                Y(z) +
                'Z'
              }
              fill={mint}
              opacity=".16"
            />
            {line(X(u), Y(v), X(u + w), Y(v + z), gold, '5 5')}
            {line(X(w), Y(z), X(u + w), Y(v + z), mint, '5 5')}
            {dot(X(w + u), Y(v + z), '#fff')}
          </>
        )}
        {line(x, y, X(u), Y(v), mint)}
        {line(x, y, X(w), Y(z), gold, '4 4')}
        {dot(X(u), Y(v))}
        {dot(X(w), Y(z), gold)}
        {label(38, 22, id === 'lin2' ? 'ABv' : id === 'lin6' ? 'v' : 'u', mint)}
        {label(282, 22, id === 'lin2' ? 'BAv' : id === 'lin6' ? 'Av' : 'v', gold)}
      </>
    )
  } else if (id === 'lin5') {
    grid = false
    field = (
      <>
        {[0, 1, 2, 3].map((i) => (
          <g key={i}>
            {[0, 1, 2, 3].map((j) => (
              <g key={j}>
                {label(
                  87 + j * 49,
                  47 + i * 37,
                  String(j === 3 ? (i === 3 ? b : i < a ? 1 : 0) : i === j && i < a ? 1 : 0),
                  i === 3 && b ? gold : i === j && i < a ? mint : mist,
                  19,
                )}
              </g>
            ))}
          </g>
        ))}
        <path
          d="M62 22H50V174H62M260 22h12v152h-12M209 22v152"
          stroke={mist}
          fill="none"
          strokeWidth="2"
        />
      </>
    )
  } else if (id === 'lin7') {
    const xs = Array.from({ length: 65 }, (_, i) => i / 16 - 2)
    field = (
      <>
        {axes(160, 130)}
        {[1, -1].map((v, i) => (
          <path
            key={i}
            d={xs
              .map(
                (x, j) =>
                  (j ? 'L' : 'M') + (160 + 65 * x) + ' ' + (130 - 16 * (2 + 2 * a * v) * x * x),
              )
              .join('')}
            fill="none"
            strokeWidth="2.6"
            opacity={v === (b ? 1 : -1) ? 1 : 0.36}
            stroke={i ? mint : gold}
          />
        ))}
        {label(78, 23, 'y = −x', mint)}
        {label(242, 23, 'y = x', gold)}
        {dot(225, 130 - 16 * (2 + 2 * a * (b ? 1 : -1)), b ? gold : mint)}
      </>
    )
  } else if (id === 'cal1' || id === 'cal2') {
    const cusp = id === 'cal2',
      n = cusp ? 0 : 1,
      k = cusp ? Math.sign(a) : 2 + a
    const f = (x: number) => (cusp ? Math.abs(x) : x * x)
    const X = (x: number) => (cusp ? 160 : 91) + x * (cusp ? 94 : 78),
      Y = (y: number) => 163 - y * (cusp ? 83 : 33)
    field = (
      <>
        {axes(X(0), 163)}
        <path
          d={Array.from({ length: 121 }, (_, i) => {
            const x = i / 20 - 3
            return (i ? 'L' : 'M') + X(x) + ' ' + Y(f(x))
          }).join('')}
          stroke={mint}
          strokeWidth={3}
          fill="none"
        />
        {(!cusp || a !== 0) &&
          line(X(-2), Y(f(n) + (-2 - n) * k), X(3), Y(f(n) + (3 - n) * k), gold, '7 4')}
        {dot(X(n), Y(f(n)))}
        {dot(X(n + a), Y(f(n + a)), gold)}
        {label(160, 21, cusp ? 'y = |x|' : 'y = x²', mint, 18)}
      </>
    )
  } else if (id === 'phy1') {
    const h = 142 * a
    field = (
      <>
        <path d={'M90 166H232V' + (166 - h) + 'Z'} fill={mint} opacity=".2" />
        {line(90, 166, 232, 166 - h)}
        {line(62, 166, 270, 166, mist)}
        <g
          transform={
            'translate(161 ' + (166 - h / 2) + ')rotate(' + (-Math.atan(a) * 180) / Math.PI + ')'
          }
        >
          <rect x="-19" y="-38" width="38" height="38" rx="4" fill={gold} />
          {a > b ? (
            <path d="M-26 -15h-40l8 -6m-8 6 8 6" fill="none" stroke={gold} strokeWidth="3" />
          ) : (
            <path d="M26 -15h40l-8 -6m8 6-8 6" fill="none" stroke={mint} strokeWidth="3" />
          )}
        </g>
        {label(63, 21, 'μₛ = ' + b, mint, 16)}
      </>
    )
  } else if (id === 'phy2') {
    grid = false
    field = (
      <>
        {[50, 50 - a, a].map((v, i) => (
          <g key={i}>
            <rect
              x={36 + i * 96}
              y={140 - 2 * v}
              width="56"
              height={2 * v}
              rx="5"
              fill={[mist, mint, gold][i]}
            />
            {label(64 + i * 96, 129 - 2 * v, v + ' J', '#fff', 15)}
            {label(64 + i * 96, 167, ['势能减少', '末动能', '内能增加'][i])}
          </g>
        ))}
      </>
    )
  } else if (id.startsWith('soc')) {
    grid = false
    const pct = id === 'soc1'
    field = (
      <>
        {label(160, 27, pct ? '全国常住人口城镇化率' : '全国城镇常住人口 · 万人', mist, 15)}
        {box(21, 67, 120, pct ? '67.00%' : '94,350')}
        {box(179, 67, 120, pct ? '67.89%' : '95,380', gold)}
        {line(145, 83, 175, 83, mist, '4 4', 1.5)}
        {label(82, 130, '2024 年末')}
        {label(238, 130, '2025 年末')}
        {label(160, 173, '国家统计局 · 年度统计公报', mist, 12)}
      </>
    )
  } else if (id === 'os1') {
    grid = false
    field = (
      <>
        {[0, 1].map((i) => (
          <g key={i}>
            {box(22 + i * 145, 128, 130, '线程 ' + (i ? 'B' : 'A'), mist)}
            {(i ? a >= 2 && a < 4 : a >= 1) &&
              box(22 + i * 145, 90, 130, i ? 'f (9)' : 'f (2)', i ? gold : mint)}
          </g>
        ))}
        {(a === 3 || a === 4) && box(22, 52, 130, 'g ( )')}
        {label(160, 25, '共享代码段 · f / g')}
      </>
    )
  } else if (id === 'os2') {
    grid = false
    const { local, shared } = counter(a, !!b)
    field = (
      <>
        {box(95, 22, 130, '共享值 ' + shared, mist)}
        {[0, 1].map((i) => (
          <g key={i}>
            {line(160, 54, 82 + i * 156, 108, mist, '4 4', 1.4)}
            {box(
              17 + i * 156,
              108,
              130,
              (i ? 'B' : 'A') + ' 局部 ' + (local[i] === -1 ? '—' : local[i]),
              i ? gold : mint,
            )}
          </g>
        ))}
        {label(160, 177, '第 ' + a + ' / 6 步')}
      </>
    )
  }
  return (
    <svg className={'diagram' + (front ? ' front' : '')} viewBox="0 0 320 194" aria-hidden="true">
      <defs>
        <pattern id={uid} width="25" height="25" patternUnits="userSpaceOnUse">
          <path d="M 0 25 V 0 H 25" fill="none" stroke="white" opacity=".15" strokeWidth="1.2" />
        </pattern>
      </defs>
      {grid && <rect width="320" height="194" fill={'url(#' + uid + ')'} />}
      {field}
    </svg>
  )
}

export function Lab({
  topic: t,
  values,
  change,
  contrast,
}: {
  topic: Topic
  values: number[]
  change: (v: number[]) => void
  contrast?: { point: number }
}) {
  const [v, set] = useState(() => normalize(t.id, values))
  const last = useRef(v)
  const emit = useRef(change)
  emit.current = change
  const handler = useRef<number | undefined>(undefined)
  const pending = useRef(false)
  function commit() {
    window.clearTimeout(handler.current)
    if (!pending.current) return
    pending.current = false
    emit.current(last.current)
  }
  useEffect(() => {
    window.addEventListener('pagehide', commit)
    return () => {
      window.removeEventListener('pagehide', commit)
      commit()
    }
  }, [])
  const update = (a: number[]) => {
    set(a)
    last.current = a
    pending.current = true
    window.clearTimeout(handler.current)
    handler.current = window.setTimeout(commit, 180)
  }
  const applied = useRef(contrast)
  useEffect(() => {
    if (!contrast || applied.current === contrast) return
    applied.current = contrast
    const next = [1, contrast.point]
    window.clearTimeout(handler.current)
    pending.current = false
    set(next)
    last.current = next
    emit.current(next)
  }, [contrast])
  const read = observe(t.id, v)
  return (
    <div className="workbench">
      <figure className="chalk">
        <Plot id={t.id} values={v} />
        <figcaption aria-live="polite">{read.headline}</figcaption>
      </figure>
      <div className="knobs">
        <div className="sectionhead">
          <strong>动手试一试</strong>
          <button
            className="link"
            aria-label="重置参数"
            onClick={() => update(normalize(t.id, []))}
          >
            <RotateCcw />
            重置
          </button>
        </div>
        {controls[t.id].map(([name, min, max, , step = 1, choices], i) => {
          const apply = (n: number) =>
            update(
              normalize(
                t.id,
                v.map((old, j) => (i === j ? n : old)),
              ),
            )
          return (
            <div key={name}>
              <div className="sectionhead">
                <span>{name}</span>
                {!choices && <output>{v[i]}</output>}
              </div>
              {choices ? (
                <div className="seg">
                  {choices.map((c, j) => (
                    <button key={c} aria-pressed={v[i] === j} onClick={() => apply(j)}>
                      {c}
                    </button>
                  ))}
                </div>
              ) : (
                <div className="adjust">
                  <button
                    aria-label={'减小' + name}
                    disabled={v[i] <= min}
                    onClick={() => apply(v[i] - step)}
                  >
                    <ChevronLeft />
                  </button>
                  <input
                    type="range"
                    aria-label={name}
                    value={v[i]}
                    min={min}
                    max={max}
                    step={step}
                    onChange={(e) => apply(e.currentTarget.valueAsNumber)}
                    onPointerUp={commit}
                    onBlur={commit}
                  />
                  <button
                    aria-label={'增大' + name}
                    disabled={v[i] >= max}
                    onClick={() => apply(v[i] + step)}
                  >
                    <ChevronRight />
                  </button>
                </div>
              )}
            </div>
          )
        })}
        <p>{read.text}</p>
      </div>
    </div>
  )
}
