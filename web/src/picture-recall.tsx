import { useEffect, useMemo, useState } from 'react'
import { ArrowRight, Images, Link2 } from 'lucide-react'
import { allCourses, courseNames, day, type Entry } from './model.ts'
import { media } from './storage.ts'
import { compact, discover } from './recall.ts'
import { acceptsPicture, colors, linkCourse, measure, side } from './picture-finder.ts'
import { useApp } from './ui.tsx'
import './picture-recall.css'

export function RelatedCourses({ entry: e }: { entry: Entry }) {
  const { edit, lib } = useApp()
  const [name, setName] = useState('')
  if (!discover(e)) return null
  const links = e.courseLinks ?? []
  const known = courseNames(e).map(compact)
  const valid = links.length < 12 && !!compact(name) && !known.includes(compact(name))
  return (
    <details className="picture-course">
      <summary>
        <Link2 size={16} /> {links.length ? '也关联到 ' + links.join('、') : '关联其它课程'}
      </summary>
      <div className="stack">
        <small>
          主课程为「{e.course}」。只增加查找入口，原件和考试范围不变。
          {e.permit ? '为避免沿用旧范围，改动后请重新授权笔记。' : ''}
        </small>
        {links.map((t) => (
          <div className="pc-name" key={t}>
            <span>{t}</span>
            <button
              className="link"
              aria-label={'移除关联 ' + t}
              onClick={() => edit(e, (x) => linkCourse(x, t, true))}
            >
              移除关联
            </button>
          </div>
        ))}
        {links.length < 12 && (
          <form
            className="pc-line"
            onSubmit={async (ev) => {
              ev.preventDefault()
              if (valid && (await edit(e, (x) => linkCourse(x, name)))) setName('')
            }}
          >
            <input
              maxLength={48}
              value={name}
              placeholder="输入或选另一门课"
              autoComplete="off"
              aria-label="关联课程名称"
              list="related-courses"
              onChange={(ev) => setName(ev.target.value)}
            />
            <datalist id="related-courses">
              {allCourses(lib)
                .filter((c) => !known.includes(compact(c)))
                .map((c) => (
                  <option key={c} value={c} />
                ))}
            </datalist>
            <button className="outline" disabled={!valid}>
              添加关联
            </button>
          </form>
        )}
        {name.trim() && known.includes(compact(name)) && <small>已经在这门课中了。</small>}
      </div>
    </details>
  )
}

async function sample(id: string) {
  const blob = await media(id)
  const image = await createImageBitmap(blob, {
    resizeWidth: side,
    resizeHeight: side,
    resizeQuality: 'medium',
  })
  try {
    const canvas = document.createElement('canvas')
    canvas.height = canvas.width = side
    const c = canvas.getContext('2d')
    if (!c) throw Error()
    c.drawImage(image, 0, 0, side, side)
    return measure(c.getImageData(0, 0, side, side).data)
  } finally {
    image.close()
  }
}
type Summary = Map<string, ReturnType<typeof measure> | null>
type Scope = { from: number; until: number; course: string; category: string }
export function PictureRecall({ course, from, until, category }: Scope) {
  const { lib, go } = useApp()
  const [open, setOpen] = useState(false),
    [tone, pick] = useState(0),
    [ground, toggle] = useState(false),
    [size, limit] = useState(8)
  const [result, report] = useState<{ source: Entry[]; rows: Summary }>()
  const items = useMemo(
    () =>
      !open || (category && category !== '图片')
        ? []
        : lib.entries.filter((e) => acceptsPicture(e, course, from, until)),
    [open, lib.entries, course, from, until, category],
  )
  useEffect(() => {
    if (!open) {
      report(undefined)
      return
    }
    let stop = false
    const cache: Summary = new Map()
    async function scan() {
      for (const e of items) {
        if (stop) return
        let data
        try {
          data = await sample(e.media!.id)
        } catch {
          data = null
        }
        if (stop) return
        cache.set(e.id, data)
        if (cache.size % 8 === 0 || cache.size === items.length)
          report({ source: items, rows: new Map(cache) })
      }
    }
    void scan()
    return () => {
      stop = true
    }
  }, [open, items])
  const rows = result?.source === items ? result.rows : (new Map() as Summary)
  const failed = [...rows.values()].filter((x) => !x).length
  const hits = items
    .flatMap((e) => {
      const entry = rows.get(e.id)?.[tone]
      return entry && entry.area >= 8 && (!ground || entry.ground) ? [{ e, ...entry }] : []
    })
    .sort((a, b) => b.score - a.score || b.e.created - a.e.created)
  const finished = rows.size === items.length
  const color = colors[tone][0]
  return (
    <div className="picture-recall">
      <button
        className="pr-open"
        aria-expanded={open}
        onClick={() => {
          setOpen(!open)
          limit(8)
        }}
      >
        <Images size={19} />
        凭颜色找图 <span>{open ? (finished ? '收起' : '停止查找') : '只查本机'}</span>
      </button>
      {open && (
        <div className="pr-body">
          <small>
            只看符合上方课程和日期的普通图片。无需关键词，保密、草稿和练习不查。按缩略图估计，颜色少于约
            8% 不显示。
          </small>
          <div className="pr-tones">
            {colors.map(([label, hex], i) => (
              <button
                key={label}
                aria-pressed={tone === i}
                onClick={() => {
                  pick(i)
                  limit(8)
                }}
              >
                <i style={{ backgroundColor: hex }} />
                {label}
              </button>
            ))}
          </div>
          <label className="rf-pick">
            <input
              type="checkbox"
              checked={ground}
              onChange={(x) => {
                toggle(x.target.checked)
                limit(8)
              }}
            />
            只找可能是{color}背景的图
          </label>
          <small role="status">
            {!finished
              ? '已查 ' + rows.size + ' / ' + items.length
              : category && category !== '图片'
                ? '请先把资料类型切换为图片或全部。'
                : from >= until
                  ? '日期没有交集。'
                  : !items.length
                    ? '当前范围没有可查的图片。'
                    : hits.length + ' 张符合 · 已查 ' + items.length + ' 张'}
            {failed > 0 && '，其中 ' + failed + ' 张无法读取原图'}
          </small>
          {hits.slice(0, size).map(({ e, area, border, ground }) => (
            <button className="rf-line" key={e.id} onClick={() => go('item/' + e.id)}>
              <span>
                <b>{e.prompt}</b>
                <small>
                  {e.course} · {day(e.created)} · v{e.version}
                </small>
                <small>
                  {color}约 {area}% · 边缘约 {border}% {ground ? ' · 可能为背景' : ''}
                </small>
              </span>
              <ArrowRight />
            </button>
          ))}
          {hits.length > size && (
            <button className="link" onClick={() => limit(size + 8)}>
              再看 8 张
            </button>
          )}
        </div>
      )}
    </div>
  )
}
