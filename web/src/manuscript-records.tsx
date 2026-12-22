import { useMemo, useState } from 'react'
import { useApp, Input, Banner } from './ui.tsx'
import { type PageData, Choice, Links } from './manuscript-sources.tsx'
import { experiment, newIdea, uid, section, type DataRun, type Idea } from './dossier.ts'
import { inspect, decimal, runProblem, type Observations } from './series.ts'
import { ideaProblem, review } from './evidence.ts'
import { stamp } from './model.ts'
import { IdeaCapture } from './idea-capture.tsx'
import { InviteIdea } from './review-invite.tsx'
import { ChevronLeft, ClipboardCheck, Plus } from 'lucide-react'

function Graph({ s, unit }: { s: Observations; unit: string }) {
  const vals = s.rows.flatMap((x) => (x.value === null ? [] : [x.value]))
  const min = Math.min(0, ...vals),
    max = Math.max(0, ...vals)
  const y = (v: number) => 16 + (110 * (max - v)) / (max - min || 1)
  const [hover, show] = useState<number | null>(null)
  return (
    <figure className="ms-graph">
      <figcaption>
        {s.rows.length} 行　/　{unit || '单位待补'}
      </figcaption>
      <svg
        viewBox="0 0 360 155"
        role="img"
        aria-label={
          '有效值 ' +
          s.before.n +
          ' 个，筛选后 ' +
          s.after.n +
          ' 个，缺失 ' +
          s.missing +
          ' 个。详细读数见行表。'
        }
      >
        <path d={'M8 ' + y(0) + 'H352'} stroke="#899d91" />
        {s.rows.map((row, i) => {
          const x = 11 + (338 * i) / Math.max(s.rows.length - 1, 1)
          const fill = row.skipped ? '#8b887c' : row.odd ? '#c54512' : '#11624b'
          return (
            <g key={i} onPointerEnter={() => show(i)}>
              {row.value !== null ? (
                <>
                  <line
                    x1={x}
                    x2={x}
                    y1={y(0)}
                    y2={y(row.value)}
                    stroke={fill}
                    strokeDasharray={row.skipped ? '2 2' : undefined}
                  />
                  <circle
                    r={s.rows.length < 80 ? 4 : 1.6}
                    cx={x}
                    cy={y(row.value)}
                    fill={row.skipped ? 'white' : fill}
                    stroke={fill}
                  />
                </>
              ) : (
                <text x={x} y={145} textAnchor="middle" fill="#9a500d">
                  ×
                </text>
              )}
              <title>{row.raw}</title>
            </g>
          )
        })}
      </svg>
      <small>
        {hover !== null && s.rows[hover]
          ? '第 ' + (s.rows[hover].offset + 1) + ' 行 · ' + s.rows[hover].raw
          : '空心为手动排除，橙色为离群候选，× 表示无读数。'}
      </small>
      <dl className="ms-numbers">
        {[s.before, s.after].map((v, i) => (
          <div key={i}>
            <dt>
              {i ? '筛选副本' : '原始有效值'} · n={v.n}
            </dt>
            <dd>{decimal(v.mean)}</dd>
            <dt>均值 · 中位数 {decimal(v.median)}</dt>
          </div>
        ))}
      </dl>
      <figcaption>
        缺失 {s.missing}　重复编号 {s.duplicates} 组　离群候选 {s.suspects}　格式待核 {s.invalid}
      </figcaption>
    </figure>
  )
}
function rawResult(x: DataRun) {
  try {
    return inspect(x.raw, x.omitted)
  } catch {
    return null
  }
}
export function Measures({ page }: { page: PageData }) {
  const { d, p, update } = page
  const { lib, notice } = useApp()
  const [current, open] = useState('')
  const [start] = useState(() => experiment())
  const [at, change] = useState(0)
  const selected = d.runs.find((r) => r.id === current)
  const v = selected ?? d.recording ?? start
  const s = useMemo(() => rawResult(v), [v.raw, v.omitted])
  const patch = (k: Partial<DataRun>) => update({ recording: { ...v, ...k } })
  const block =
    runProblem(v) ||
    v.links
      .map((l) =>
        review(
          p.rounds.find((r) => r.id === l.row),
          lib.entries,
          l,
        ),
      )
      .find(Boolean)
  const stale =
    !!selected &&
    v.links.some((l) =>
      review(
        p.rounds.find((r) => r.id === l.row),
        lib.entries,
        l,
      ),
    )
  const end = s?.rows.length ?? 0
  const [issue, warn] = useState('')
  const [busy, wait] = useState(false)
  const add = async () => {
    if (block || busy) return
    wait(true)
    const row = { ...v, id: uid(), at: Date.now() }
    if (await update({ runs: [...d.runs, row], recording: undefined })) {
      open(row.id)
      notice('原始数据和排除理由已保存')
      change(0)
    }
    wait(false)
  }
  const input = (
    name: string,
    k: 'name' | 'condition' | 'why' | 'next' | 'unit' | 'failure' | 'observed',
    hint: string = '',
    big = false,
  ) => (
    <Input
      value={v[k]}
      set={(value) => patch({ [k]: value })}
      max={big ? 1200 : k === 'unit' ? 30 : 180}
      multi={big ? 2 : 0}
      label={name}
      placeholder={hint}
    />
  )
  const offset = Math.min(at, Math.max(0, Math.ceil(end / 20) - 1))
  function raw(t: string) {
    if (t.length > 16000 || t.split(/\r\n|\r|\n/).length > 1000) {
      warn('已保留原文。请按 1000 行、16000 字以内分批录入。')
      return
    }
    if (v.omitted.length && !confirm('行号会改变。保留原始编辑内容并清空筛选标记？')) return
    warn('')
    change(0)
    void patch({ raw: t, omitted: [], why: '' })
  }
  return (
    <>
      <div className="ms-spread">
        <h2>实验记录</h2>
        <button
          className="link"
          onClick={() => {
            open('')
            change(0)
          }}
        >
          <Plus />
          继续录入
        </button>
      </div>
      {d.runs.length > 0 && (
        <select
          value={current}
          aria-label="已保留的实验"
          onChange={(e) => {
            open(e.target.value)
            change(0)
          }}
        >
          <option value="">编辑中的记录</option>
          {d.runs.map((item, i) => (
            <option key={item.id} value={item.id}>
              {i + 1}　{item.name} · {stamp(item.at)}
            </option>
          ))}
        </select>
      )}
      {selected && (
        <Banner tone={stale ? 'warn' : undefined}>
          {stale
            ? '引用已失效，原记录暂不用于输出。'
            : '已存档的记录只读。可以保留失败记录，再录一次。'}
        </Banner>
      )}
      <fieldset disabled={!!selected} className="ms-grid">
        <div className="ms-two">
          {input('测量名称', 'name', '例如 北门找座时间')}
          {input('测量单位', 'unit', '分钟')}
        </div>
        {input('测量条件', 'condition', '含采样时段和对象')}
        {!selected && (
          <label className="field">
            <span>原始数据</span>
            <textarea
              aria-label="原始数据"
              rows={6}
              maxLength={16001}
              placeholder={'匿名编号,读数（每行一组）\nA01,2.7\nA02,\nA03,0'}
              value={v.raw}
              onChange={(e) => raw(e.target.value)}
              onPaste={(e) => {
                const t = e.clipboardData.getData('text'),
                  n = e.currentTarget
                e.preventDefault()
                raw(v.raw.slice(0, n.selectionStart) + t + v.raw.slice(n.selectionEnd))
              }}
            />
            <small>
              直接粘贴表格的两列，不含表头。用逗号或制表符分隔，保留缺失值。仅填有权使用的脱敏数据。
            </small>
          </label>
        )}
        {issue && <Banner tone="bad">{issue}</Banner>}
        {s && end > 0 && <Graph s={s} unit={v.unit} />}
        {s && end > 0 && (
          <>
            <small>
              至少 4 个读数时，以四分位距的 1.5
              倍标记离群候选。重复和离群仍计入均值，勾选后才从副本排除。
            </small>
            <div className="ms-readings">
              {s.rows.slice(offset * 20, (offset + 1) * 20).map((r) => (
                <label key={r.offset}>
                  <span>{r.offset + 1}</span>
                  <code>{r.raw}</code>
                  <b>
                    {[r.issue, r.repeat ? '重号' : '', r.odd ? '离群' : '']
                      .filter(Boolean)
                      .join(' · ')}
                  </b>
                  {r.value !== null && (
                    <span>
                      <input
                        type="checkbox"
                        aria-label={'排除第 ' + (r.offset + 1) + ' 行'}
                        checked={r.skipped}
                        onChange={() =>
                          patch({
                            omitted: r.skipped
                              ? v.omitted.filter((i) => i !== r.offset)
                              : v.omitted.concat(r.offset),
                          })
                        }
                      />
                      排除
                    </span>
                  )}
                </label>
              ))}
            </div>
          </>
        )}
        {s && s.removed > 0 && input('排除原因', 'why', '这次筛选如何影响结果？')}
        {input('实际观察', 'observed', '与预期有什么不同？', true)}
        {input('失败原因', 'failure', '所有读数无效时必填', true)}
        {input('下次补测', 'next', '控制哪个条件，再做一次？', true)}
        <Links p={p} value={v.links} on={(links) => patch({ links })} label="这组数据依赖的材料" />
      </fieldset>
      {end > 20 && (
        <div className="ms-spread">
          <button className="link" disabled={offset === 0} onClick={() => change(offset - 1)}>
            上一页
          </button>
          <small>
            {offset + 1} / {Math.ceil(end / 20)}
          </small>
          <button
            className="link"
            disabled={(offset + 1) * 20 >= end}
            onClick={() => change(offset + 1)}
          >
            下一页
          </button>
        </div>
      )}
      {selected ? (
        <button
          className="outline"
          onClick={() => {
            open('')
            change(0)
          }}
        >
          <ChevronLeft />
          回到录入页
        </button>
      ) : (
        <>
          {block && <small>{block}</small>}
          <button
            className="primary"
            onClick={add}
            disabled={busy || !!block || d.runs.length >= 60}
          >
            <ClipboardCheck />
            保留这次实验
          </button>
        </>
      )}
    </>
  )
}

export function Ideas({ page, ready }: { page: PageData; ready: boolean }) {
  const { d, p, update } = page,
    { lib, notice } = useApp()
  const [newOne] = useState(() => newIdea(d.draft.author))
  const v = d.thought ?? newOne
  const set = (k: Partial<Idea>) => update({ thought: { ...v, ...k } })
  const field = (
    key: 'author' | 'angle' | 'common' | 'difference' | 'counter' | 'measure' | 'cost' | 'reason',
    label: string,
    help: string = '',
    big = false,
  ) => (
    <Input
      label={label}
      value={v[key]}
      set={(x) => set({ [key]: x })}
      placeholder={help}
      multi={big ? 2 : 0}
      max={big ? 1200 : 180}
    />
  )
  const block =
    ideaProblem(v) ||
    v.links
      .map((l) =>
        review(
          p.rounds.find((r) => r.id === l.row),
          lib.entries,
          l,
        ),
      )
      .find(Boolean)
  const [busy, wait] = useState(false)
  const directions = [
    ['换个条件', '保持其他因素相同，只改变一个条件，原来的观察还会发生吗？'],
    ['追查反例', '把与预期相反的记录单独列出，哪些情况解释不了？'],
    ['改变测量', '换一个可直接观察的指标，两次结论还一致吗？'],
  ]
  const save = async () => {
    if (busy || block) return
    wait(true)
    const item = { ...v, id: uid(), at: Date.now() },
      chosen = item.status === '选为课题'
    const part = {
      ...section(item.angle),
      text: item.difference,
      reason: item.counter,
      links: item.links,
      speak: item.measure,
    }
    const draft = chosen ? { ...d.draft, paragraphs: [...d.draft.paragraphs, part] } : d.draft
    if (
      await update({
        ideas: [...d.ideas, item],
        draft,
        thought: newIdea(d.draft.author || item.author),
      })
    ) {
      notice(chosen ? '已转入正文，保留原始想法' : '已保留判断与理由')
      if (chosen) page.move('正文/' + part.id)
    }
    wait(false)
  }
  return (
    <>
      <h2>从疑问到课题</h2>
      <p>{p.goal}</p>
      <small>可先打开关联依据，对照笔记或论文。这里未联网查新。</small>
      <IdeaCapture key={v.id} v={v} set={set} />
      <div className="ms-options">
        {directions.map(([name, text]) => (
          <button
            key={name}
            className="outline"
            onClick={() => {
              if ((v.angle || v.measure) && !confirm('替换当前方向和最小验证问题？')) return
              void set({ angle: name + ' · ' + p.goal.slice(0, 140), measure: text })
            }}
          >
            {name}
          </button>
        ))}
      </div>
      {field('angle', '候选方向')}
      {field('author', '想法作者')}
      {field('common', '已有工作', '同类产品、论文已经做到哪一步？', true)}
      {field('difference', '差异假设', '预期改变什么？', true)}
      {field('counter', '可能的反例', '什么现象会推翻想法？', true)}
      {field('measure', '最小验证', '记录什么结果，达到怎样的标准？', true)}
      {field('cost', '需要的资源')}
      <Links p={p} value={v.links} label="关联依据" on={(links) => set({ links })} />
      <Choice
        label="当前选择"
        value={v.status}
        menu={['待验证', '选为课题', '暂时淘汰']}
        on={(status) => set({ status: status as Idea['status'] })}
      />
      {field('reason', '保留或淘汰理由')}
      {block && <small>{block}</small>}
      <button
        className="primary"
        disabled={
          busy ||
          !!block ||
          d.ideas.length >= 100 ||
          (v.status === '选为课题' && d.draft.paragraphs.length >= 36)
        }
        onClick={save}
      >
        {v.status === '选为课题' ? '保留并转入正文' : '记录这次判断'}
      </button>
      {d.ideas.length > 0 && <h3>历次判断</h3>}
      {[...d.ideas].reverse().map((x) => (
        <details key={x.id} className="ms-decision">
          <summary>
            {x.status} · {x.angle}
          </summary>
          <small>
            {x.author} · {stamp(x.at)} · 同一想法共{' '}
            {d.ideas.filter((y) => y.origin === x.origin).length} 版
          </small>
          {[x.reason, x.common, x.difference, x.counter, x.measure, x.cost].map((t, i) =>
            t ? (
              <p key={i}>
                {['理由', '已有工作', '差异假设', '反例', '验证', '资源'][i]}　{t}
              </p>
            ) : null,
          )}
          <small>
            关联 {x.links.length} 项，其中{' '}
            {
              x.links.filter((l) =>
                review(
                  p.rounds.find((r) => r.id === l.row),
                  lib.entries,
                  l,
                ),
              ).length
            }{' '}
            项需核对。
          </small>
          <button
            className="link"
            onClick={() => {
              if (v.angle && !confirm('将当前编辑区替换为这版想法？')) return
              void set({ ...x, id: uid(), reason: '' })
              window.scrollTo(0, 0)
            }}
          >
            在此基础上修订
          </button>
          <InviteIdea page={page} idea={x} ready={ready} />
        </details>
      ))}
    </>
  )
}
