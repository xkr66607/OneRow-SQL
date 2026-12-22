import { useState } from 'react'
import { Plus, Minus, ArrowRight, Download, RotateCcw, MapPin } from 'lucide-react'
import { Input, Modal, Banner } from './ui.tsx'
import { stamp } from './model.ts'
import {
  activeRows,
  captureCount,
  checkCount,
  countSheetFor,
  countText,
  countChanges,
  countSummary,
  decimal,
  freezeCount,
  measure,
  namesOf,
  outcomes,
  validPlan,
  validReading,
  type FieldSheet,
} from './counts.ts'
import './counts.css'

function Bars({ w, n, weight }: { w: FieldSheet; n: number; weight: number }) {
  const m = measure(w, n, weight)
  if (!m) return <Banner>这组条件不全，无法比较。</Banner>
  const max = Math.max(...m.data.flat(), 0.01)
  return (
    <div className="field-bars">
      <div className="pair-key">
        <b>甲　{w.a}</b>
        <b>乙　{w.b}</b>
      </div>
      <small>每分钟{w.unit} · 最多保留三位小数，方向按原始分数判定</small>
      {m.data.map((row, i) => (
        <div className={'pair-row row-' + i} key={i}>
          <div>
            <strong>{[w.early, w.late, '按实际时长合并', '统一占比后 · 假设'][i]}</strong>
            <b>乙比甲{[m.early, m.late, m.result, m.fixed][i]}</b>
          </div>
          {row.map((x, j) => (
            <div className="bar-value" key={j}>
              <span>{j ? '乙' : '甲'}</span>
              <i aria-hidden>
                <em style={{ width: (100 * x) / max + '%' }} />
              </i>
              <b>{decimal(x)}</b>
            </div>
          ))}
        </div>
      ))}
      <div className="pair-hint">
        <b>{m.reversal ? '分开看和合起来看，方向相反' : '两段的比较没有同时反转'}</b>
        <p>
          {w.early}占甲的 {decimal(m.share[0])}%，占乙的 {decimal(m.share[1])}
          %。把每处的总次数除以总分钟数，会给观察更久的时段更大的权重。
        </p>
      </div>
      <details>
        <summary>核对算式与适用条件</summary>
        {m.totals.map((v, i) => (
          <p key={i}>
            {i ? '乙' : '甲'}　{v.events} × 60 ÷ {v.seconds} 秒 = {decimal(m.data[2][i])}
            。统一占比后是 {decimal(m.data[0][i])} × {weight}% ＋ {decimal(m.data[1][i])} ×{' '}
            {100 - weight}%。
          </p>
        ))}
        <small>
          统一占比只回答假设问题。务必核对同向计数、时段和天气等条件。客流量本身不能判断效率或证明因果。
        </small>
      </details>
    </div>
  )
}
export default function FieldDesk({
  w,
  set,
  create,
}: {
  w: FieldSheet
  set: (v: FieldSheet) => void
  create: (v: FieldSheet) => void
}) {
  const [open, plan] = useState(false),
    [sampling, enter] = useState(false),
    [detail, view] = useState<number>()
  const names = namesOf(w),
    rows = activeRows(w),
    m = measure(w)
  const filled = rows.filter((v) => v && !v.reason).length,
    locked = !!w.history.length
  const dirty = !!(w.events || w.seconds || w.condition || w.skip)
  const patch = (part: Partial<FieldSheet>) => set({ ...w, ...part })
  const last = w.snapshots.at(-1)
  const frozen =
    last?.n === w.history.length && last.weight === w.weight && last.explanation === w.why.trim()
  const next = !w.revealed || frozen
  const batch = detail == null ? undefined : w.snapshots[detail]
  const download = (summary = false) => {
    if (!batch || detail === undefined) return
    const link = document.createElement('a')
    link.href = URL.createObjectURL(
      new Blob(['\uFEFF', summary ? countSummary(w, detail) : countText(w, detail)], {
        type: 'text/plain;charset=utf-8',
      }),
    )
    link.download = (summary ? '拾问-匿名计数-' : '拾问-双时段观察-') + (detail + 1) + '.txt'
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 30000)
  }
  return (
    <div className="field-study stack">
      <div className="field-goal">
        <div>
          <MapPin />
          <strong>
            {w.demo ? '练习数据 · 不计入本人采集' : '校园实测 · ' + filled + ' / 4 组'}
          </strong>
        </div>
        <h2>分时段看和合在一起看，结论一样吗？</h2>
        <p>{w.aim}。用手机或纸笔，在两处、两个时段各计一次。只记总数，不拍人脸。</p>
        <button className="link" onClick={() => create(countSheetFor(!w.demo))}>
          {w.demo ? '另开我的观察' : '另开一组练习数据'} <ArrowRight />
        </button>
      </div>
      {!w.demo && (
        <details open={open || !validPlan(w)} onToggle={(e) => plan(e.currentTarget.open)}>
          <summary>{locked ? '查看已固定的采集口径' : '改地点、时段、单位和规则'}</summary>
          {locked ? (
            <p>
              甲 {w.a} / 乙 {w.b} · {w.early} / {w.late} · {w.unit}。要变更口径，请另开实验。
            </p>
          ) : (
            <div className="field-settings">
              {(
                [
                  ['a', '甲地点'],
                  ['b', '乙地点'],
                  ['early', '时段一'],
                  ['late', '时段二'],
                  ['unit', '计数单位'],
                  ['aim', '记录规则'],
                ] as const
              ).map(([k, title]) => (
                <Input
                  key={k}
                  label={title}
                  value={w[k]}
                  max={k === 'aim' ? 160 : 40}
                  set={(v) => patch({ [k]: v })}
                />
              ))}
            </div>
          )}
          {!validPlan(w) && <p>填写全部信息，两个地点和两个时段要能区分。</p>}
        </details>
      )}
      <div className="count-layout">
        <section className="stack">
          <div className="count-table">
            <b>地点</b>
            <b>{w.early}</b>
            <b>{w.late}</b>
            {[0, 1].map((j) => (
              <div className="group" key={j}>
                <strong>
                  {j ? '乙' : '甲'}
                  <small>{j ? w.b : w.a}</small>
                </strong>
                {[j * 2, j * 2 + 1].map((i) => {
                  const v = rows[i]
                  return (
                    <button
                      key={i}
                      className="slot"
                      aria-label={names[i]}
                      aria-pressed={!w.demo && w.cell === i}
                      disabled={w.demo || !next || (dirty && w.cell !== i)}
                      onClick={() => {
                        patch({ cell: i })
                        enter(true)
                      }}
                    >
                      {v ? (
                        v.reason ? (
                          <b>需补测</b>
                        ) : (
                          <>
                            <b>
                              {v.events} {w.unit}
                            </b>
                            <small>{v.seconds} 秒</small>
                          </>
                        )
                      ) : (
                        <span>待记录</span>
                      )}
                    </button>
                  )
                })}
              </div>
            ))}
          </div>
          {!w.demo && m && !dirty && !sampling && next && (
            <button className="link" onClick={() => enter(true)}>
              选择一格补测
            </button>
          )}
          {!w.demo && next && (!m || dirty || sampling) && (
            <section className="count-box stack">
              <div className="spread">
                <b>
                  {names[w.cell]}
                  {rows[w.cell] ? ' · 补测' : ''}
                </b>
                {dirty && <small>草稿固定当前格</small>}
              </div>
              <div className="count-input">
                <button
                  className="outline"
                  aria-label="撤回一次计数"
                  disabled={!Number(w.events)}
                  onClick={() => patch({ events: String(Number(w.events) - 1) })}
                >
                  <Minus />
                </button>
                <label>
                  通过{w.unit}
                  <input
                    aria-label="本次数量"
                    inputMode="numeric"
                    placeholder="0"
                    value={w.events}
                    onChange={(ev) =>
                      patch({ events: ev.target.value.replace(/\D/g, '').slice(0, 4) })
                    }
                  />
                </label>
                <button
                  className="primary"
                  aria-label="加一次计数"
                  disabled={Number(w.events) >= 9999}
                  onClick={() => patch({ events: String(1 + Number(w.events)) })}
                >
                  <Plus />
                </button>
              </div>
              <Input
                label="观察秒数"
                max={4}
                value={w.seconds}
                placeholder="10 至 3600，1 分钟为 60"
                set={(v) => patch({ seconds: v.replace(/\D/g, '') })}
              />
              <Input
                label="观察时间与条件"
                max={160}
                value={w.condition}
                placeholder="周二 11:50，晴，单向进门"
                set={(condition) => patch({ condition })}
              />
              <label className="check">
                <input
                  type="checkbox"
                  checked={w.skip}
                  onChange={(e) => patch({ skip: e.target.checked })}
                />
                本次漏计或口径不一致
              </label>
              {w.skip ? (
                <>
                  <Input
                    label="需补测的原因"
                    value={w.reason}
                    max={160}
                    set={(reason) => patch({ reason })}
                  />
                  <small>失败记录不会当作零。补测前暂停本格比较，保留上次原数。</small>
                </>
              ) : (
                <small>没看见人通过时请明确填 0。补测会保留原始记录。</small>
              )}
              <button
                className="primary"
                disabled={!next || !validReading(w)}
                onClick={() => {
                  set(captureCount(w))
                  enter(false)
                }}
              >
                {w.skip ? '保留失败记录' : '记下本次观察'}
              </button>
              {dirty && (
                <button
                  className="link"
                  onClick={() =>
                    patch({ events: '', seconds: '', condition: '', reason: '', skip: false })
                  }
                >
                  <RotateCcw />
                  清空本格未提交输入
                </button>
              )}
            </section>
          )}
          {w.history.length > 0 && (
            <details className="count-history">
              <summary>
                原始记录 {w.history.length} 次 · 失败 {w.history.filter((v) => v.reason).length} 次
              </summary>
              {w.history.map((v, i) => (
                <div key={i}>
                  <b>
                    #{i + 1} {names[v.cell]}
                  </b>
                  <small>
                    {stamp(v.at)} 录入 · {v.condition || '条件缺失'}
                  </small>
                  {v.reason
                    ? '失败 · ' + v.reason + '，不算零'
                    : v.events +
                      w.unit +
                      ' / ' +
                      v.seconds +
                      ' 秒　' +
                      (v === rows[v.cell] ? '采用' : '已被后测替代')}
                </div>
              ))}
            </details>
          )}
        </section>
        <section className="stack">
          {!m ? (
            <div className="field-empty">
              <b>再完成 {4 - filled} 组，就可以作预测</b>
              <p>两处按同一口径计数。若一处碰到下雨或临时封路，保留失败原因，找相同时段补测。</p>
            </div>
          ) : !w.revealed ? (
            <div className="stack">
              <h3>先猜一下</h3>
              <p>两段时间合起来，乙地点每分钟{w.unit}比甲地点如何？</p>
              <div className="choices">
                {outcomes.map((s) => (
                  <button
                    key={s}
                    className={s === w.guess ? 'primary' : 'outline'}
                    onClick={() => patch({ guess: s })}
                  >
                    {s}
                  </button>
                ))}
              </div>
              <button
                className="primary"
                disabled={!w.guess || dirty}
                onClick={() => set(checkCount(w))}
              >
                验证预测
              </button>
              {dirty && <small>请先记下或清空未提交的观察。</small>}
            </div>
          ) : (
            <>
              <div className="field-final">
                你的预测　乙比甲{w.guess}　<b>{w.guess === m.result ? '预测相符' : '与结果不同'}</b>
              </div>
              <label className="field">
                统一时段占比　{w.early} {w.weight}% / {w.late} {100 - w.weight}%
                <input
                  type="range"
                  aria-label="时段一的统一占比"
                  min={0}
                  max={100}
                  step={1}
                  value={w.weight}
                  onChange={(e) => patch({ weight: Number(e.target.value) })}
                />
              </label>
              <Bars w={w} n={w.history.length} weight={w.weight} />
              <Input
                label="我的解释与还需核实的条件"
                value={w.why}
                max={600}
                set={(why) => patch({ why })}
                multi={3}
                placeholder="固定了哪项比例？还有什么可能影响结果？"
              />
              <button
                className="primary"
                disabled={!w.why.trim() || frozen || w.snapshots.length >= 80}
                onClick={() => set(freezeCount(w))}
              >
                {frozen ? '已记录本次对照' : '保存对照与解释'}
              </button>
              {!w.demo && !frozen && (
                <small>保存本次对照后可补测。改变占比可保留另一组解释。</small>
              )}
            </>
          )}
          {w.snapshots.length > 0 && (
            <div>
              <h3>重放与导出</h3>
              {w.snapshots.map((s, i) => (
                <button key={i} className="link" onClick={() => view(i)}>
                  回看第 {i + 1} 次 · {s.weight}% <ArrowRight />
                </button>
              ))}
            </div>
          )}
        </section>
      </div>
      {batch && detail !== undefined && (
        <Modal title={'回看第 ' + (detail + 1) + ' 次'} onClose={() => view(undefined)}>
          <div className="stack">
            <Bars w={w} n={batch.n} weight={batch.weight} />
            <p>{batch.explanation}</p>
            {detail > 0 && (
              <div className="sheet">
                {countChanges(w, detail)
                  .split('\n')
                  .map((line) => (
                    <p key={line}>{line}</p>
                  ))}
              </div>
            )}
            <details>
              <summary>预览匿名计数摘要</summary>
              {countSummary(w, detail)
                .split('\n')
                .map((line) => (
                  <p key={line}>{line}</p>
                ))}
            </details>
            <small>
              仅保留编号与统计量，省略地点、日期、原始备注及个人解释。小样本仍需自行核对能否分享。
            </small>
            <button className="primary" onClick={() => download(true)}>
              <Download />
              导出匿名计数摘要
            </button>
            <small>
              明文含本轮截至当时的计数、地点、条件与失败原因，不含其他实验。仅导出允许保留的汇总记录。
            </small>
            <button className="outline" onClick={() => download(false)}>
              <Download />
              导出本次 TXT
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
