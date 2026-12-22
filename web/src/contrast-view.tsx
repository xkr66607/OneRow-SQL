import { useState } from 'react'
import { ArrowUpRight, PencilLine, FilePlus2, Bookmark, Highlighter } from 'lucide-react'
import { Banner, useApp, errorText } from './ui.tsx'
import {
  addEvidence,
  amendComparison,
  comparisonOf,
  confirmOrigin,
  displayPins,
  excerpt,
  includeInReport,
  inspect,
  recordFor,
} from './passage-compare.ts'
import { sameLine, originMap, emptyClip } from './reading.ts'
import { useProject } from './method-links.tsx'
import type { ResearchProps } from './reader.tsx'
import { lookup, type Pin, type Project } from './studio.ts'

function Marked({ text, marks }: { text: string; marks: string[] }) {
  const blocks = []
  let start = 0
  const keyed = marks.filter(Boolean).sort((a, b) => b.length - a.length)
  while (start < text.length) {
    const match = keyed.find((x) => text.startsWith(x, start))
    if (match) {
      blocks.push(<mark key={start}>{match}</mark>)
      start += match.length
    } else {
      let end = start + 1
      while (end < text.length && !keyed.some((x) => text.startsWith(x, end))) end++
      blocks.push(text.slice(start, end))
      start = end
    }
  }
  return <>{blocks}</>
}

export function ContrastView({ p, put, add }: ResearchProps & { add: () => void }) {
  const { lib, go, notice } = useApp()
  const { link } = useProject()
  const [busy, lock] = useState(false)
  const [message, tell] = useState('')
  const pins = displayPins(p)
  if (!pins.length) return null
  const entries = lib.entries
  const lines = pins.map((t) => excerpt(entries, t))
  const pair = lines[0] && lines[1] ? inspect(lines[0].text, lines[1].text) : null
  const aligned = recordFor(p, pins)
  const saved = aligned.every(Boolean)
  const record = comparisonOf(p, pins)
  const choice = record?.source ?? 'unknown'
  const stale = lines.some((x) => !x)
  const manual = aligned.some((r) => r?.family && !r.family.startsWith('学生确认同源 · '))
  const { names, conflicts } = originMap(p, entries)
  const disputed = aligned.some((row) => row && conflicts.has(row.id))
  const linked = aligned.length === 2 && aligned[0] && aligned[1] &&
    !!names.get(aligned[0].id) && names.get(aligned[0].id) === names.get(aligned[1].id)
  const choices = p.rounds.flatMap((row, i) => {
    const entry = row.ref && lookup(entries, row.ref)
    return entry && row.ref ? [{ id: row.id, pin: row.ref, label: '材料 ' + (i + 1) + ' · S' + (row.ref.segment + 1) + ' ' + (entry.sourceName || entry.prompt).slice(0, 28) }] : []
  })
  const heading = pair ? '把两句放在一起读' : '先留住这句话'
  async function view(pin: Pin) {
    const row = p.rounds.find((x) => sameLine(x.ref, pin))
    if (row && !(await put({ focus: row.id }))) return
    if (await link(p.id, pin)) go('item/' + pin.id + '/pair')
  }
  async function keep(build: () => Project, msg: string) {
    if (busy) return
    lock(true)
    try {
      const next = build()
      if (await put(next)) {
        tell(msg)
        notice(msg)
      }
    } catch (err) {
      notice(errorText(err))
    } finally {
      lock(false)
    }
  }
  const dimensions = pair
    ? [
        ['指标', pair.left.measure, pair.right.measure],
        ['基期', pair.left.basis, pair.right.basis],
        ['对象', pair.left.object, pair.right.object],
        ['样本', pair.left.sample, pair.right.sample],
        ['时间', pair.left.period, pair.right.period],
        ['方法', pair.left.method, pair.right.method],
      ]
    : []
  return (
    <section className="contrast" tabIndex={-1} aria-label="对照阅读">
      <div className="spread">
        <h3>{heading}</h3>
        <small>{saved ? '已存依据' : '待确认 · 可换句'}</small>
      </div>
      {saved && choices.length > 2 && (
        <details className="saved-pair">
          <summary>切换已存依据 · {choices.length} 条</summary>
          <small>切换后只显示这组原文对应的判断。曾经写过的判断按原样保留。</small>
          {['甲','乙'].map((side, i) => (
            <label key={side}>
              <span>{side}</span>
              <select
                aria-label={'对照材料' + side}
                disabled={busy}
                value={choices.some((c) => c.id === aligned[i]?.id) ? aligned[i]?.id : ''}
                onChange={async (event) => {
                  const next = choices.find((c) => c.id === event.target.value)
                  if (!next || pins[1 - i]?.id === next.pin.id) return
                  const preview = [...pins]
                  preview[i] = next.pin
                  tell('')
                  await put({ preview, focus: next.id, excerpt: emptyClip() })
                }}
              >
                <option value="" disabled>选择一条可用的原文</option>
                {choices.filter((c) => c.pin.id !== pins[1 - i]?.id)
                  .map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
              </select>
            </label>
          ))}
        </details>
      )}
      <div className="comparison-lines">
        {lines.map((x, i) => {
          const facts = i ? pair?.right : pair?.left
          return (
            <article key={i}>
              <small>
                <b>{i ? '乙' : '甲'}</b>　{x?.at ?? '引用暂停'}
              </small>
              {x ? (
                <>
                  <blockquote>
                    <Marked
                      text={x.text}
                      marks={facts ? [facts.measure, facts.source, facts.trend] : []}
                    />
                  </blockquote>
                  <div className="row wrap">
                    <button className="link" onClick={() => view(x.pin)}>
                      回原文 {i ? '乙' : '甲'} <ArrowUpRight />
                    </button>
                    {(x.before || x.after) && (
                      <details>
                        <summary>上下文</summary>
                        {x.before && <p>上句　{x.before}</p>}
                        {x.after && <p>下句　{x.after}</p>}
                      </details>
                    )}
                  </div>
                </>
              ) : (
                <p>旧版已更改、删除或受限，暂停展示原句。</p>
              )}
            </article>
          )
        })}
      </div>
      {stale ? (
        <Banner tone="warn">有原件不可用，暂停判断关联。更正只影响引用这份原件的段落。</Banner>
      ) : pair ? (
        <div className="read-observation">
          <small>本机规则 · 仅识别两句中的明确信息</small>
          <p>{pair.finding}</p>
          {pair.source && (
            <p>两处都引用了「{pair.source}」，可能用了同一份数据。先核实版本和出处。</p>
          )}
          <details>
            <summary>对象、样本、时间和方法</summary>
            <table>
              <thead>
                <tr>
                  <th scope="col">原句</th>
                  <th scope="col">甲</th>
                  <th scope="col">乙</th>
                </tr>
              </thead>
              <tbody>
                {dimensions.map(([key, a, b]) => (
                  <tr key={key}>
                    <th scope="row">{key}</th>
                    <td>{a || '未识别'}</td>
                    <td>{b || '未识别'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <small>原句未识别到的项目，请看上下文，在证据表补正。不能据此认定全文没有披露。</small>
          </details>
          {!manual && (
            <div className="source-vote">
              <small>
                {pair.source ? '是否来自同一份材料？' : choice === 'unknown' && !linked && !disputed ? '上游待核实，不能当作两份独立证据。' : '本人核对的上游关系'}
              </small>
              <div className="cue-terms">
                {(['same', 'different', 'unknown'] as const).map((value, i) => (
                  <button
                    key={value}
                    aria-pressed={choice === value}
                    disabled={busy}
                    onClick={() =>
                      keep(
                        () => confirmOrigin(p, entries, value),
                        ['已标同源', '已记录不同来源，仍需核对独立性', '保留待核实'][i],
                      )
                    }
                  >
                    {['同一来源', '不同来源', '暂不确定'][i]}
                  </button>
                ))}
              </div>
              {disputed && <Banner tone="warn">多组来源标注互相矛盾，已暂停合并。请切换已存依据，核对后再改。</Banner>}
              {!disputed && linked && choice === 'unknown' && <small>其他两两标注连接到同一来源，当前两句尚未单独核对。</small>}
              {!disputed && !linked && choice === 'unknown' && pair.source && (
                <small>上游待核实，不能当作两份独立证据。</small>
              )}
              {!disputed && choice === 'same' && <small>本人核对 · 同源转述，不能重复计作独立支持。</small>}
              {!disputed && choice === 'different' && <small>本人标注来源不同，数据独立性仍需核对。</small>}
            </div>
          )}
          {manual && <small>以证据表中手动填写的上游来源为准。</small>}
        </div>
      ) : (
        <small>可单独收藏，不用先写研究问题。再加一份原文，就能比较两句的统计口径和来源。</small>
      )}
      {!stale && !saved && (
        <button
          className="primary"
          disabled={busy}
          onClick={() =>
            keep(
              () => addEvidence(p, entries, pins),
              pair ? '两条依据已保存' : '已存一条，等你补第二份',
            )
          }
        >
          <Highlighter />
          加入对照
        </button>
      )}
      {!stale && !pair && saved && (
        <button className="soft" onClick={add}>
          加第二份原文
        </button>
      )}
      {saved && (
        <>
          <label className="labtext">
            <span>
              <PencilLine size={16} /> 我的判断
            </span>
            <textarea
              aria-label="我的判断"
              placeholder="这两句能说明什么？也可以先保留疑问。"
              value={record?.thought ?? ''}
              maxLength={2000}
              rows={2}
              disabled={stale}
              onChange={(event) => {
                tell('')
                try {
                  void put(amendComparison(p, entries, { thought: event.target.value }))
                } catch (err) {
                  notice(errorText(err))
                }
              }}
            />
          </label>
          {record?.note && (
            <details>
              <summary>查看已存笔记</summary>
              <p>{record.note}</p>
            </details>
          )}
          <div className="row wrap">
            <button
              className="link"
              disabled={busy || stale || !record?.thought.trim()}
              onClick={() =>
                keep(
                  () => amendComparison(p, entries, { note: record!.thought.trim() }),
                  '已存为本项目笔记',
                )
              }
            >
              <Bookmark />
              存到笔记
            </button>
            <button
              className="link"
              disabled={busy || stale}
              onClick={async () => {
                if (
                  record?.reported &&
                  p.dossier?.draft.paragraphs.some((x) => x.id === record.reported)
                )
                  go('manuscript/' + p.id)
                else
                  await keep(
                    () => includeInReport(p, entries),
                    '已作为背景引用加入报告，仅带本人判断和依据编号',
                  )
              }}
            >
              <FilePlus2 />
              {record?.reported && p.dossier?.draft.paragraphs.some((x) => x.id === record.reported)
                ? '查看报告'
                : '加入报告'}
            </button>
          </div>
          {message && <small role="status">{message}</small>}
        </>
      )}
    </section>
  )
}
