import { useDeferredValue, useMemo, useState } from 'react'
import { day, type Entry } from './model.ts'
import { useApp } from './ui.tsx'
import { nearDocuments } from './nearby-materials.ts'
import './material-pairs.css'
export function MaterialPairs({ entries }: { entries: Entry[] }) {
  const { go } = useApp()
  const [input, filter] = useState('')
  const [limit, more] = useState(4)
  const deferred = useDeferredValue(input)
  const { count, pairs } = useMemo(() => nearDocuments(entries, deferred), [entries, deferred])
  return (
    <section className="near-materials stack">
      <h2>相似材料，哪里改了？</h2>
      <input
        type="search"
        aria-label="在相似材料中筛选"
        placeholder="按题名、文件名或课程筛选"
        maxLength={80}
        value={input}
        onChange={(e) => {
          filter(e.target.value)
          more(4)
        }}
      />
      <small>
        在筛出的 {count} 份普通原件里，对照最近 48 份各前 3,000
        字。按连续四字找线索，逐句列出只在一份里出现的内容。日期或数字不同也会列出，原件全部保留。
      </small>
      {input !== deferred ? (
        <small>正在核对…</small>
      ) : pairs.length === 0 ? (
        <p>没有足够相似且有差异的材料。可换个关键词，或回原件核对。</p>
      ) : (
        pairs.slice(0, limit).map(({ shared, both, pair }) => (
          <article className="near-match" key={pair.map((v) => v.entry.id).join(':')}>
            <div>
              <b>可能相关 · {shared} 个相同四字片段</b>
              {both && (
                <p>
                  两份都有 · {both.original.slice(0, 120)}
                  {both.original.length > 120 ? '…' : ''}
                </p>
              )}
            </div>
            <div className="near-sides">
              {pair.map(({ entry: e, only, short }) => (
                <section key={e.id}>
                  <small>
                    {e.course} · {day(e.created)} · v{e.version}
                  </small>
                  <b>{e.prompt}</b>
                  <strong>
                    {only.length ? '仅这份有 · ' + only.length + ' 句' : '未见独有句子'}
                  </strong>
                  {only.slice(0, 3).map((t) => (
                    <p key={t.index}>
                      第 {t.index} 句 · {t.original}
                    </p>
                  ))}
                  {(short || only.length > 3) && <small>仅展示片段，打开原件查看其余内容。</small>}
                  <button className="link" onClick={() => go('item/' + e.id)}>
                    打开原件 · {e.prompt.slice(0, 25)}
                  </button>
                </section>
              ))}
            </div>
          </article>
        ))
      )}
      {limit < pairs.length && (
        <button className="outline" onClick={() => more(limit + 4)}>
          再看 4 组差异
        </button>
      )}
    </section>
  )
}
