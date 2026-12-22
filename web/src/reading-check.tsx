import { useMemo, useState } from 'react'
import { type Spot, heading, locator } from './edition.ts'
import { alterSelection, chapterDifferences, pageClues, sectionId } from './edition-audit.ts'
import { type ReaderProps } from './volume-tools.tsx'

export function CurrentRead({ b, revise }: Pick<ReaderProps, 'b' | 'revise'>) {
  const { v, i } = b.now
  const head = heading(b.editions[v], i)
  const done = b.readSections?.some((x) => x.v === v && x.i === head.i) ?? false
  return (
    <button
      className="link"
      aria-pressed={done}
      onClick={() =>
        void revise((book) => alterSelection(book, 'readSections', { v, i: head.i }, !done))
      }
    >
      {done ? '本节已读完 · 撤销' : '我已读完本节'}
    </button>
  )
}

export function PageCheck({ b, open }: Pick<ReaderProps, 'b' | 'open'>) {
  const v = b.now.v
  const e = b.editions[v]
  const { labels, gaps } = useMemo(() => pageClues(e), [e])
  const [take, more] = useState(5)
  return (
    <div className="ink-check">
      <strong>印刷页码跳号 · {gaps.length} 处待核对</strong>
      <small>
        {labels < 2
          ? '独立的印刷页码不足两处，无法判断是否缺页。'
          : '只比对页首或页尾明确的印刷页码和文件页序，重新编号也可能跳号。'}
      </small>
      {gaps.slice(0, take).map(({ left, right, shortBy }) => (
        <div key={left.i}>
          <p>
            文件页 {left.file} → {right.file}　印刷页 {left.print} → {right.print}，相差 {shortBy}{' '}
            页
          </p>
          <div className="row wrap">
            <button className="link" onClick={() => open({ v, i: left.i })}>
              查前一处
            </button>
            <button className="link" onClick={() => open({ v, i: right.i })}>
              查后一处
            </button>
          </div>
        </div>
      ))}
      {gaps.length > take && (
        <button className="link" onClick={() => more(take + 10)}>
          更多跳号
        </button>
      )}
    </div>
  )
}

export function ReadingCheck({ b, revise, open, other }: ReaderProps & { other: number }) {
  const v = b.now.v
  const [side, pick] = useState(v)
  const j = side === other && b.editions[other] ? other : v
  const k = j === v ? other : v
  const e = b.editions[j],
    compare = b.editions[k]
  const rows = useMemo(() => chapterDifferences(e, compare), [e, compare])
  const [filter, change] = useState('all')
  const [take, more] = useState(8)
  const done = new Set(b.readSections?.map(sectionId))
  const list = b.readingList ?? []
  const selected = new Set(list.map(sectionId))
  const next = list.find((x) => !done.has(sectionId(x)))
  const read = (i: number) => done.has(sectionId({ v: j, i }))
  const untouched = rows.filter((x) => !read(x.i))
  const shown =
    filter === 'all' ? rows : filter === 'later' ? untouched : rows.filter((x) => x.examples.length)
  function toggle(s: Spot, on: boolean) {
    void revise((book) => alterSelection(book, 'readingList', s, on))
  }
  return (
    <>
      <div className="ink-check">
        <strong>互补章节 · 已选 {list.length} 节</strong>
        <small>按选择顺序读，不移动或删除原件。只有自己点过“我已读完本节”才算已读。</small>
        {next && (
          <button className="outline" onClick={() => open(next)}>
            继续读所选章节
          </button>
        )}
        {list.length > 0 && (
          <details>
            <summary>查看已选章节</summary>
            {list.map((s, n) => (
              <div className="ink-check-row" key={sectionId(s)}>
                <button className="link" onClick={() => open(s)}>
                  {n + 1} · {done.has(sectionId(s)) ? '已读' : '未读'} · {locator(b, s)}
                </button>
                <button className="link" onClick={() => toggle(s, false)}>
                  移出清单
                </button>
              </div>
            ))}
          </details>
        )}
      </div>
      {compare ? (
        <div className="row wrap">
          {[v, other].map((value) => (
            <button
              className="outline"
              key={value}
              aria-pressed={j === value}
              onClick={() => {
                pick(value)
                more(8)
              }}
            >
              {value === v ? '本版' : '对照版'} · {b.editions[value].label}
            </button>
          ))}
        </div>
      ) : (
        <small>要对读两份讲义，可用“加入新版”把第二份作为补充版，单独命名。</small>
      )}
      <strong>
        {e.label} · 未标读完 {untouched.length} / {rows.length} 节
      </strong>
      <select
        aria-label="筛选阅读范围"
        value={filter}
        onChange={(event) => {
          change(event.target.value)
          more(8)
        }}
      >
        <option value="all">全部章节</option>
        <option value="later">只看未读</option>
        {compare && <option value="new">有独有例题候选</option>}
      </select>
      {shown.length === 0 && <small>该范围暂时没有章节。</small>}
      <div>
        {shown.slice(0, take).map(({ i, h, end, same, examples }) => {
          const s = { v: j, i }
          const included = selected.has(sectionId(s))
          const first = same[0]
          return (
            <article key={i} className="ink-check-row">
              <button className="link" onClick={() => open(s)}>
                {h} · 第 {i + 1}–{end} 句
              </button>
              <small>
                {read(i) ? '已读' : '未标读完'}
                {same.length ? ' · 共用原句 ' + same.length + ' 处' : ''}
                {examples.length ? ' · 独有例题候选 ' + examples.length + ' 条' : ''}
              </small>
              {first && (
                <details>
                  <summary>核对一处共同表述</summary>
                  <p>{e.lines[first.here].t}</p>
                  <div className="row wrap">
                    <button className="link" onClick={() => open({ v: j, i: first.here })}>
                      本节位置
                    </button>
                    <button className="link" onClick={() => open({ v: k, i: first.there })}>
                      另一份的位置
                    </button>
                  </div>
                </details>
              )}
              {examples.length > 0 && (
                <button className="ink-result" onClick={() => open({ v: j, i: examples[0] })}>
                  {e.lines[examples[0]].t}
                </button>
              )}
              <div className="row wrap">
                <button
                  className="link"
                  onClick={() => toggle(s, !included)}
                  disabled={!included && list.length >= 200}
                >
                  {included ? '移出清单' : '加入互补清单'}
                </button>
                <button
                  className="link"
                  onClick={() =>
                    void revise((book) => alterSelection(book, 'readSections', s, !read(i)))
                  }
                >
                  {read(i) ? '改回未读' : '我已读完本节'}
                </button>
              </div>
            </article>
          )
        })}
      </div>
      {take < shown.length && (
        <button className="link" onClick={() => more(take + 12)}>
          再看 12 节
        </button>
      )}
      {list.length >= 200 && <small>已选 200 节，请先移除不需要的章节。</small>}
      <small>
        共用原句仅统计去除空白差异后文字相同的较长句子，不代表两份材料观点一致。例题换一种写法也可能被列为候选。
      </small>
    </>
  )
}
