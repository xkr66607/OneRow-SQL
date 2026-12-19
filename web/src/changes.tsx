import { useState } from 'react'
import { ArrowRight, Check, Minus, Star, History, SquarePen } from 'lucide-react'
import { Title, useApp } from './ui.tsx'
import { stamp, safeTitle, planLabels, resultLabel, aidLabel, tasks, type Entry } from './model.ts'

type Revision = Entry['revisions'][number]
export function DiffSlip({
  entry: e,
  rev: r,
  preview = false,
}: {
  entry: Entry
  rev: Revision
  preview?: boolean
}) {
  const kept = r.previous
    ? tasks({ ...e, due: r.previous }).filter(([key]) => key !== 'wrong' || !r.cancelledWrong)
    : []
  const removed = r.previous?.wrong && r.cancelledWrong
  const history = new Map(e.attempts.map((a) => [a.id, a]))
  return (
    <section className="errata-sheet">
      <div className="delta">
        <div>
          <small>原参考</small>
          <del>{r.before || '未设定'}</del>
        </div>
        <ArrowRight />
        <div>
          <small>更正后</small>
          <ins>{r.after}</ins>
        </div>
      </div>
      <p>
        <b>依据</b>　{r.reason}
      </p>
      <div className="tally">
        {removed && (
          <p>
            <Minus />
            {preview ? '将撤销' : '已撤销'}　{r.previous?.wrong} 的错判复习
          </p>
        )}
        {r.favorite && (
          <p>
            <Star />
            保留　手动收藏
          </p>
        )}
        {kept.map(([k, d]) => (
          <p key={k}>
            <Check />
            保留　{planLabels[k]} · {d}
          </p>
        ))}
      </div>
      <p>{r.impact}</p>
      <details open={preview}>
        <summary>对照原始作答{r.affected ? ' · ' + r.affected.length + ' 次' : ''}</summary>
        {r.affected?.length ? (
          r.affected.map((x) => {
            const a = history.get(x.id)
            return a ? (
              <div key={x.id} className="graded">
                <small>
                  {stamp(a.at)} · 第 {a.version} 版 · {aidLabel[a.help]}
                </small>
                <p>
                  我答了 <strong>{a.response}</strong>
                </p>
                {a.why && <p>{a.why}</p>}
                <b>
                  {resultLabel[x.from]} → {resultLabel[x.to]}
                </b>
              </div>
            ) : (
              <p key={x.id}>原始作答已不可用。</p>
            )
          })
        ) : (
          <p>
            {r.affected
              ? '没有可自动复判的作答。'
              : '旧版本未保存逐次改判明细。原答可在题目里核实。'}
          </p>
        )}
        {r.original && <blockquote>{r.original}</blockquote>}
      </details>
    </section>
  )
}

export default function Changes() {
  const { go, lib, id } = useApp()
  const [word, search] = useState('')
  const [active, choose] = useState(id)
  const all = lib.entries
    .filter((e) => e.revisions.length)
    .sort((a, b) => b.revisions.at(-1)!.at - a.revisions.at(-1)!.at)
  const personal = lib.entries.filter(
    (x) => !x.archived && !x.local && x.term && !x.revisions.length,
  )
  const list = all.filter((e) => safeTitle(e).toLowerCase().includes(word.trim().toLowerCase()))
  const e = list.find((x) => x.id === active) ?? list[0]
  return (
    <>
      <Title
        title="我的勘误"
        subtitle="只看自己用过的资料。每次更正保留原答和当时的安排。"
        back="review"
      >
        <button className="outline" onClick={() => go('examples/fix')}>
          看教学示例
        </button>
      </Title>
      <div className="changes-grid">
        <div className="changes-nav">
          <input
            aria-label="搜索勘误"
            value={word}
            onChange={(e) => search(e.target.value)}
            placeholder="按题目找勘误"
          />
          {list.length ? (
            list.map((x) => (
              <button key={x.id} aria-pressed={x === e} onClick={() => choose(x.id)}>
                <small>
                  {x.verify ? '待本人复核' : '第 ' + x.version + ' 版'} ·{' '}
                  {stamp(x.revisions.at(-1)!.at)}
                </small>
                <b>{safeTitle(x)}</b>
              </button>
            ))
          ) : (
            <p>{word ? '无匹配，试试另一个词。' : '还没有更正记录。'}</p>
          )}
        </div>
        <div className="stack">
          {e && (
            <section className="bound-errata">
              <div className="spread">
                <h2>{safeTitle(e)}</h2>
                <button className="primary" onClick={() => go('item/' + e.id)}>
                  {e.verify ? '去核实' : '查看这道题'}
                  <ArrowRight />
                </button>
              </div>
              {!e.local && (
                <>
                  {e.verify && (
                    <p className="answerline">旧判断需要本人复核。核对前，这道题暂停提醒。</p>
                  )}
                  {[...e.revisions].reverse().map((r, i) => (
                    <div key={e.id + i} className="revision">
                      <small>
                        <History /> 第 {e.version - i} 版 · {stamp(r.at)}
                      </small>
                      <DiffSlip entry={e} rev={r} />
                    </div>
                  ))}
                </>
              )}
            </section>
          )}
          <section className="start-fix">
            <h2>
              <SquarePen /> 修正一份新讲义
            </h2>
            <p>
              在自己的题目中选择「管理 →
              更正参考答案」。挖空卡可按原词复判，开放题由你核对。确认前会列出影响。
            </p>
            {personal.slice(0, 5).map((x) => (
              <button key={x.id} className="queueitem" onClick={() => go('item/' + x.id)}>
                {x.prompt}
                <ArrowRight />
              </button>
            ))}
            <div className="row wrap">
              <button className="outline" onClick={() => go('library')}>
                从资料库选
              </button>
              <button className="link" onClick={() => go('capture')}>
                导入新讲义
              </button>
            </div>
          </section>
        </div>
      </div>
    </>
  )
}
