import { TakeRecorder, RehearsalPanel } from './rehearsal.tsx'
import { lessonFor, onOpen } from './retrieval.ts'
import { comparisonOf } from './passage-compare.ts'
import { RetrievalPanel } from './passage-actions.tsx'
import { lazy, useEffect, useState, useRef } from 'react'
import { practicePair } from './practice-record.ts'
import {
  ArrowRight,
  ArrowUpRight,
  BookOpen,
  ChevronRight,
  Download,
  Trash2,
  RotateCcw,
  Check,
  Archive,
  Layers,
} from 'lucide-react'
import { useApp, Title, Modal, Banner, download, errorText, usePrevent } from './ui.tsx'
import { load } from './storage.ts'
import { Folio, OpenQuestion, EvidenceTrack, jumpTo } from './reader.tsx'
import { focusOf } from './reading.ts'
import { stamp, location, sentences, type Entry } from './model.ts'
import { Original } from './media.tsx'
import { catalog, nearby, topicBy } from './catalog.ts'
import { useStudy } from './campus.tsx'
import { useProject, pathInfo } from './method-links.tsx'
import {
  relatedRounds,
  changeCue,
  anchor,
  createProject,
  saveProject,
  lookup,
  eraseProject,
  compare,
  relation,
  report,
  labels,
  places,
  stageLabels,
  ready,
  missing,
  remember,
  cardOrder,
  addRound,
  type Project,
  type Activity,
  type Round,
  type Pin,
} from './studio.ts'

const Manuscript = lazy(() => import('./manuscript.tsx'))
type Change = (
  patch: Partial<Project>,
  added?: Entry[],
  files?: Map<string, Blob>,
) => Promise<boolean>
type Pad = { p: Project; put: Change }
function Write({
  name,
  v,
  write,
  hint = '',
  lines = 1,
  max = 240,
}: {
  name: string
  v: string
  write: (s: string) => void
  hint?: string
  lines?: number
  max?: number
}) {
  const attrs = { placeholder: hint, value: v, maxLength: max, 'aria-label': name }
  return (
    <label className="labtext">
      {name}
      {lines > 1 ? (
        <textarea {...attrs} rows={lines} onChange={(e) => write(e.target.value)} />
      ) : (
        <input {...attrs} onChange={(e) => write(e.target.value)} />
      )}
    </label>
  )
}
function Pick({
  name,
  value,
  options,
  onChange,
}: {
  name: string
  value: string
  options: string[]
  onChange: (value: string) => void
}) {
  return (
    <label className="labtext">
      {name}
      <select aria-label={name} value={value} onChange={(e) => onChange(e.target.value)}>
        {options.map((o) => (
          <option key={o}>{o}</option>
        ))}
      </select>
    </label>
  )
}
function WorkList() {
  const { go, add, book } = useProject()
  const [archived, show] = useState(false)
  const items = book.list.filter((p) => p.archived === archived)
  return (
    <>
      <Title
        title="学习项目"
        back="today"
        subtitle="选一件现在要做的事。可以随时离开，下次从这里继续。"
      >
        <button className="outline" onClick={() => go('studio')}>
          共读与接力
          <ArrowUpRight />
        </button>
      </Title>
      <div className="project-options">
        {(Object.keys(labels) as Activity[]).map((kind, i) => {
          const meta = pathInfo[kind]
          return (
            <button key={kind} onClick={() => add(createProject(kind))}>
              <span className="optiontop">
                <meta.icon />
                <ArrowUpRight />
              </span>
              <b>{meta.name}</b>
              <small>{meta.desc}</small>
              <span>
                {['试试网络分层', '记录第一版', '建立证据表'][i]} <ArrowRight />
              </span>
            </button>
          )
        })}
      </div>
      <section className="sheet recent">
        <div className="sectionhead">
          <h2>{archived ? '已结束' : '继续上次'}</h2>
          <button className="link" onClick={() => show(!archived)}>
            {archived ? '回到进行中' : '查看已结束'}
          </button>
        </div>
        {items.map((p) => (
          <button key={p.id} className="queueitem" onClick={() => go('project/' + p.id)}>
            <span>
              <b>{p.goal || labels[p.kind]}</b>
              <small>
                {labels[p.kind]} ·{' '}
                {p.kind === 'memory' ? stageLabels[p.phase] : p.rounds.length + ' 条记录'} ·{' '}
                {stamp(p.updated)}
              </small>
            </span>
            <ChevronRight />
          </button>
        ))}
        {!items.length && (
          <p>
            {archived ? '还没有结束的项目。' : '也可在疑问详情点“用这份资料继续”，从一段原文开始。'}
          </p>
        )}
      </section>
      <small>
        记录先存本机。开启学习库同步后，可在其他网页端恢复符合条件的文字项目。回忆、自评和研究依据分开记录。
      </small>
    </>
  )
}
function PinView({
  pin,
  owner,
  showMedia = false,
}: {
  pin: Pin
  owner: string
  showMedia?: boolean
}) {
  const { lib, go } = useApp()
  const { link } = useProject()
  const e = lookup(lib.entries, pin)
  if (!e)
    return <Banner tone="warn">这条依据已更改、受限或已删除。暂停展示原句，独立笔记仍在。</Banner>
  const line = sentences(e.text)[pin.segment]
  return (
    <div className="source-pin">
      <small>
        第 {pin.version} 版 · {location(e)} · {line?.id || '附件'}
      </small>
      {line ? <blockquote>{line.text}</blockquote> : !e.media && <p>{e.prompt}</p>}
      {e.media && showMedia && (
        <details>
          <summary>查看这次的原件</summary>
          <Original m={e.media} />
        </details>
      )}
      <button
        className="link"
        onClick={async () => {
          if (await link(owner, pin)) go('item/' + e.id)
        }}
      >
        回到原资料 <ArrowUpRight />
      </button>
    </div>
  )
}
function PinPicker({
  r,
  owner,
  choose,
}: {
  r: Round
  owner: string
  choose: (ref: Pin | null) => void
}) {
  const { lib } = useApp()
  const list = lib.entries.filter((e) => !e.local && !e.archived && !e.verify)
  const current = lookup(lib.entries, r.ref)
  return (
    <div className="reference-picker">
      <label className="labtext">
        关联已有资料（可选）
        <select
          value={current?.id ?? ''}
          aria-label="关联已有资料"
          onChange={(e) => {
            const entry = list.find((x) => x.id === e.target.value)
            choose(entry ? anchor(entry) : null)
          }}
        >
          <option value="">只写文字，不关联附件</option>
          {list.map((e) => (
            <option key={e.id} value={e.id}>
              {e.prompt.slice(0, 25)} · {location(e)}
            </option>
          ))}
        </select>
      </label>
      {current && current.text && (
        <label className="labtext">
          选择原句
          <select
            aria-label="引用哪一句"
            value={r.ref?.segment ?? 0}
            onChange={(e) => choose(anchor(current, +e.target.value))}
          >
            {sentences(current.text).map((t, i) => (
              <option key={i} value={i}>
                {t.id}　{t.text.slice(0, 30)}
              </option>
            ))}
          </select>
        </label>
      )}
      {r.ref && <PinView pin={r.ref} owner={owner} showMedia />}
      {!current && r.ref && (
        <button className="link" onClick={() => choose(null)}>
          解除失效引用
        </button>
      )}
    </div>
  )
}
function Room({ p, put }: Pad) {
  const current = p.point
  const shown = p.phase === 'setup'
  const full = shown || p.locked
  const clue = p.phase === 'clue' || full
  const active = p.style === 'room'
  return (
    <>
      {active && (
        <div className="room">
          <svg viewBox="0 0 560 230" role="img" aria-label="从门口走到书桌，再到窗边的路线">
            <path d="M0 0H560V230H0Z" fill="#e5efe2" />
            <path d="M0 0H157L137 151L0 190Z" fill="#c7dece" />
            <path d="M560 0H408L424 151L560 193Z" fill="#d1e5d6" />
            <path d="M0 195L137 150H424L560 195V230H0Z" fill="#e8d5b2" />
            <path
              d="M0 198L138 150H425L560 198M135 147H426"
              stroke="#fef5d8"
              strokeWidth="5"
              fill="none"
            />
            <path d="M34 180V30L123 16V155Z" fill="#275d51" />
            <path d="M46 177V42L114 31V156Z" fill="#438066" />
            <circle cx="99" cy="105" r="5" fill="#f9cb85" />
            <rect x="218" y="105" width="130" height="12" rx="3" fill="#895733" />
            <path d="M230 115V166M336 115V166" stroke="#ad7c4a" strokeWidth="11" />
            <path d="M232 102l-10-20h63l8 20" fill="#357767" />
            <path d="M291 104H330M294 98H334" stroke="#e3a650" strokeWidth="5" />
            <path
              d="M300 65l22-21 16 44"
              stroke="#436452"
              strokeWidth="4"
              strokeLinejoin="round"
              fill="none"
            />
            <path d="M309 51L281 59 303 78Z" fill="#e4a654" />
            <rect x="319" y="87" width="39" height="7" rx="4" fill="#346453" />
            <rect x="407" y="18" width="117" height="110" rx="3" fill="#fff9e3" />
            <path d="M415 26H516V120H415Z" fill="#afdeda" />
            <path d="M415 96 Q445 45 477 88 Q494 61 516 69V120H415Z" fill="#558866" />
            <path d="M465 23V124M415 70H516" stroke="#fff9ed" strokeWidth="6" />
            <path
              d="M95 188Q196 138 277 185T471 188"
              stroke="#95764e"
              strokeWidth="2.8"
              strokeDasharray="6 8"
              strokeLinecap="round"
              fill="none"
            />
          </svg>
          <div className="stations">
            {places.map((x, i) => (
              <button
                key={i}
                aria-current={i === current ? 'step' : undefined}
                aria-label={'位置 ' + x}
                disabled={!shown}
                onClick={() => put({ point: i })}
              >
                <span>{i + 1}</span>
                {x}
              </button>
            ))}
          </div>
        </div>
      )}
      <div className="memory-question">
        <small>{active ? places[current] : '卡片 ' + (current + 1)}</small>
        <h2>
          {full
            ? p.cards[current].name || '未命名'
            : clue
              ? p.cards[current].object
              : '这个位置放过哪个概念？'}
        </h2>
        {full && <p>{p.cards[current].definition}</p>}
        {clue && full && <small>联想物 · {p.cards[current].object}</small>}
      </div>
    </>
  )
}
function Memory({ p, put }: Pad) {
  const select = (i: number) => put({ point: i })
  const update = (i: number, k: 'name' | 'object' | 'definition', v: string) => {
    return put(changeCue(p, i, k, v))
  }
  const attempt = p.log[0],
    apply = p.phase === 'apply',
    setup = p.phase === 'setup'
  const logs = p.log.filter((e) => e.version === p.version)
  const recall = logs.filter((r) => r.phase !== 'apply'),
    uses = logs.filter((r) => r.phase === 'apply'),
    misses = missing(p)
  const [changed, change] = useState(false)
  function flip() {
    void put({ style: p.style === 'room' ? 'cards' : 'room' })
  }
  function turn(phase: Project['phase'], point = 0) {
    return put({ phase, point, locked: false, reason: '' })
  }
  const card = p.cards[p.point]
  const title = p.style === 'room' ? '空间记忆' : '卡片回忆'
  return (
    <>
      <div className="sectionhead">
        <h2>{apply ? '脱离场景，试试应用' : title}</h2>
        <button className="link" onClick={flip}>
          <Layers />
          {p.style === 'room' ? '换成卡片' : '换成房间'}
        </button>
      </div>
      {setup && (
        <p>给三个概念各放一件联想物，沿路回想。可替换成自己的材料，也可跳过房间，直接练卡片。</p>
      )}
      {!apply && <Room p={p} put={put} />}
      {setup ? (
        <>
          <div className="seg">
            {p.cards.map((c, i) => (
              <button key={i} aria-pressed={i === p.point} onClick={() => select(i)}>
                {i + 1 + ' ' + (c.name.slice(0, 6) || places[i])}
              </button>
            ))}
          </div>
          <details open={!ready(p) || changed} onToggle={(e) => change(e.currentTarget.open)}>
            <summary>改概念、联想物和应用题</summary>
            <div className="stack">
              <Write
                name="概念名称"
                v={card.name}
                write={(v) => update(p.point, 'name', v)}
                max={38}
              />
              <Write
                name="联想物"
                v={card.object}
                write={(v) => update(p.point, 'object', v)}
                max={80}
              />
              <Write
                name="原文定义"
                v={card.definition}
                lines={2}
                max={1000}
                write={(v) => update(p.point, 'definition', v)}
              />
              <Write
                name="应用题（可选）"
                v={p.scenario}
                lines={2}
                max={800}
                write={(scenario) => put({ scenario, version: p.version + (logs.length ? 1 : 0) })}
              />
              <label className="labtext">
                参考概念
                <select
                  value={p.answer}
                  onChange={(e) =>
                    put({ answer: +e.target.value, version: p.version + (logs.length ? 1 : 0) })
                  }
                >
                  {p.cards.map((c, i) => (
                    <option key={i} value={i}>
                      {c.name || places[i]}
                    </option>
                  ))}
                </select>
              </label>
              <Write
                name="判断依据"
                v={p.why}
                lines={2}
                max={800}
                write={(why) => put({ why, version: p.version + (logs.length ? 1 : 0) })}
              />
              <small>修改概念或题目后按新版本记录，原有练习次数保留。只换显示方式不会重置。</small>
            </div>
          </details>
          {p.needsCheck && p.scenario.trim() && (
            <Banner tone="warn">
              概念或定义已变。请展开上方设置，重新核对应用题、参考概念和依据。
              <button
                className="link"
                disabled={!ready(p)}
                onClick={() => put({ needsCheck: false })}
              >
                已核对应用题和参考
              </button>
            </Banner>
          )}
          <div className="row wrap">
            <button className="primary" disabled={!ready(p)} onClick={() => turn('clue')}>
              藏起名称
            </button>
            <button className="outline" disabled={!ready(p)} onClick={() => turn('blind')}>
              只凭位置回忆
            </button>
            <button
              className="link"
              disabled={!ready(p) || p.needsCheck || !p.scenario.trim()}
              onClick={() => turn('apply')}
            >
              直接做应用题
            </button>
          </div>
        </>
      ) : (
        <>
          {apply && (
            <>
              <h2>{p.scenario}</h2>
              <Write
                name="先写出判断理由"
                v={p.reason}
                lines={2}
                max={800}
                write={(v) => {
                  if (!p.locked) void put({ reason: v })
                }}
              />
            </>
          )}
          {!p.locked && (
            <>
              <strong>
                {apply ? '依据这个理由，你选哪一项？' : stageLabels[p.phase] + ' · 请选择对应概念'}
              </strong>
              <div className="answer-options">
                {cardOrder(p).map((i, j) => (
                  <button
                    key={i}
                    disabled={apply && !p.reason.trim()}
                    onClick={() => put(remember(p, i))}
                  >
                    <span>{'ABC'[j]}</span>
                    <span>{p.cards[i].name}</span>
                  </button>
                ))}
              </div>
            </>
          )}
          {p.locked && attempt && (
            <>
              <Banner tone={attempt.right ? 'info' : 'warn'}>
                {attempt.right
                  ? '选择正确'
                  : '这次选了「' + p.cards[attempt.choice].name + '」，请再核对'}
                。
                {apply
                  ? '参考概念　' +
                    p.cards[p.answer].name +
                    '。' +
                    p.why +
                    ' 只核对选项，理由请自行检查。'
                  : p.cards[p.point].definition}
              </Banner>
              <div className="row wrap">
                {!apply && p.point < 2 && (
                  <button className="primary" onClick={() => turn(p.phase, p.point + 1)}>
                    下一个位置
                  </button>
                )}
                {!apply && p.phase === 'clue' && (
                  <button className="outline" onClick={() => turn('blind')}>
                    再藏起物体
                  </button>
                )}
                {!apply && !p.needsCheck && p.scenario.trim() && (
                  <button className="outline" onClick={() => turn('apply')}>
                    试试应用题
                  </button>
                )}
                {apply && (
                  <button className="soft" onClick={() => turn('blind')}>
                    回到无提示回忆
                  </button>
                )}
                <button className="link" onClick={() => turn(p.phase, p.point)}>
                  重做这一步
                </button>
              </div>
            </>
          )}
          <button className="link" onClick={() => turn('setup', p.point)}>
            回到概念与定义
          </button>
        </>
      )}
      <div className="recordstats">
        <span>
          位置回忆{' '}
          <b>
            {recall.filter((a) => a.right).length}/{recall.length}
          </b>
        </span>
        <span>
          情境应用{' '}
          <b>
            {uses.filter((a) => a.right).length}/{uses.length}
          </b>
        </span>
      </div>
      <small>本版答对次数 / 作答次数。记住位置并不代表能独立运用。切换视图沿用同一份记录。</small>
      {misses.length > 0 && (
        <div className="row wrap">
          {misses.map((i) => (
            <button key={i} className="soft" onClick={() => turn('blind', i)}>
              只练{places[i]}
            </button>
          ))}
        </div>
      )}
      {!!p.log.length && (
        <details>
          <summary>查看 {p.log.length} 次记录</summary>
          {p.log.slice(0, 40).map((a, i) => (
            <p key={i}>
              {stamp(a.when)} · 第 {a.version} 版 · {a.card ? '卡片' : '房间'} ·{' '}
              {stageLabels[a.phase]} · {a.phase === 'apply' ? '应用' : places[a.slot]} ·{' '}
              {a.right ? '选对' : '选错'} {a.reason}
            </p>
          ))}
        </details>
      )}
    </>
  )
}
function Pair({ first: a, second: b, p }: { first: Round; second: Round; p: Project }) {
  const { lib } = useApp()
  const diff = compare(a, b)
  const broken = [a, b].some((r) => r.ref && !lookup(lib.entries, r.ref))
  return (
    <>
      <div className="attempt-pair">
        {[a, b].map((r) => (
          <div className="stack" key={r.id}>
            <strong>
              第 {p.rounds.indexOf(r) + 1} 次 · {r.help ? '有帮助' : '独立尝试'}
            </strong>
            <small>
              {r.condition}
              {r.uncertain ? ' · 有干扰' : ''}
            </small>
            {r.ref && <PinView pin={r.ref} owner={p.id} showMedia />}
            <pre>{r.body}</pre>
            <p>自评　{r.review}</p>
          </div>
        ))}
      </div>
      <Banner
        tone={broken || a.uncertain || b.uncertain || a.condition !== b.condition ? 'warn' : 'info'}
      >
        {broken ? '原件状态已变，暂停比较结论。' : diff.message}
      </Banner>
      {!!diff.changes.length && (
        <details open>
          <summary>文字记录有 {diff.changes.length} 行不同</summary>
          {diff.changes.slice(0, 12).map((d) => (
            <div className="change-line" key={d.i}>
              <small>第 {d.i + 1} 行</small>
              <code>{d.from || '（空）'}</code>
              <ArrowRight />
              <code>{d.to || '（空）'}</code>
            </div>
          ))}
          <small>按行号对齐，没有执行代码或识别音高。</small>
        </details>
      )}
    </>
  )
}
function RoundEditor({ p, put }: Pad) {
  const research = p.kind === 'research',
    r = p.draft
  const { lib, notice } = useApp()
  const [busy, wait] = useState(false)
  const edit = p.rounds.findIndex((x) => x.id === r.id)
  const set = (v: Partial<Round>) => put({ draft: { ...r, ...v } })
  const restricted = !!r.ref && !lookup(lib.entries, r.ref)
  async function store() {
    if (busy || restricted) return
    try {
      wait(true)
      const updated =
        edit < 0
          ? addRound(p, r)
          : {
              ...p,
              focus: r.id,
              rounds: p.rounds.map((row, i) =>
                i === edit
                  ? {
                      ...r,
                      edition: crypto.randomUUID(),
                      citation:
                        r.ref?.id === row.ref?.id && r.ref?.segment === row.ref?.segment
                          ? r.citation
                          : undefined,
                    }
                  : row,
              ),
              draft: createProject(p.kind).draft,
            }
      if (await put(updated)) {
        if (research) jumpTo('#current-evidence')
        notice(research ? '已放入证据表' : '已保存第 ' + updated.rounds.length + ' 次尝试')
      }
    } catch (e) {
      notice(errorText(e))
    } finally {
      wait(false)
    }
  }
  const [form, showForm] = useState(!!r.body || !!r.family || edit >= 0)
  return (
    <>
      {research && (
        <>
          <Folio p={p} put={put} />
          <button
            className="link capture-toggle"
            aria-expanded={form}
            onClick={() => showForm(!form)}
          >
            {form ? '收起手记' : '补充研究信息'}
          </button>
        </>
      )}
      {(!research || form) && (
        <section className="stack record-entry">
          {research && (
            <Write
              name="想弄清的问题"
              hint="可以先留原句，等有了想法再写"
              v={p.goal}
              write={(goal) => put({ goal })}
            />
          )}
          <h2>
            {research
              ? edit >= 0
                ? '编辑第 ' + (edit + 1) + ' 条依据'
                : '添加一条依据'
              : '第 ' + (p.rounds.length + 1) + ' 次尝试'}
          </h2>
          {!research && <TakeRecorder p={p} put={put} />}
          <PinPicker r={r} owner={p.id} choose={(ref) => set({ ref })} />
          {research ? (
            <>
              <div className="form2">
                <Write
                  name="上游来源"
                  hint="转述同一封信请用同一名称"
                  v={r.family}
                  write={(family) => set({ family })}
                />
                <Pick
                  name="材料范围"
                  value={r.extent}
                  options={['原句', '全文', '仅摘要', '转述', '实测记录']}
                  onChange={(extent) => set({ extent })}
                />
              </div>
              <Write
                name="对象与方法"
                hint="谁、在什么条件下、怎样得出"
                v={r.method}
                write={(method) => set({ method })}
              />
            </>
          ) : (
            <Write
              name="本次条件"
              hint="如 第 6 小节 · 每分钟 80 拍，或相同测试输入"
              v={r.condition}
              write={(condition) => set({ condition })}
            />
          )}
          <Write
            name={research ? '证据摘记' : '本次作品或观察'}
            hint={
              research
                ? '原句或观察事实，可用上面的本机引用代替。'
                : '输入、输出、实验读数、动作或片段说明。不需要开放麦克风。'
            }
            v={r.body}
            max={2000}
            lines={3}
            write={(body) => set({ body })}
          />
          <Write
            name={research ? '这条材料能说明什么' : '本次自评'}
            hint={research ? '区分原作者观点和你的推断。' : '先写下自己的判断，再看和上次的区别。'}
            v={r.review}
            max={2000}
            lines={2}
            write={(review) => set({ review })}
          />
          {research ? (
            <div className="form2">
              <Pick
                name="与假设的关系"
                value={r.stance}
                options={['待判断', '支持', '反例', '补充', '存在分歧']}
                onChange={(stance) => set({ stance })}
              />
              <Write
                name="局限"
                hint="还缺什么信息"
                v={r.limit}
                write={(limit) => set({ limit })}
              />
            </div>
          ) : (
            <>
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={r.uncertain}
                  onChange={(e) => set({ uncertain: e.target.checked })}
                />
                有噪声、遮挡或记录不完整
              </label>
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={r.help}
                  onChange={(e) => set({ help: e.target.checked })}
                />
                看过示范或得到提示
              </label>
            </>
          )}
          {!p.goal.trim() && !research && <small>先在上方写下本次要解决的问题。</small>}
          <button
            className="primary"
            disabled={
              busy ||
              restricted ||
              (!research && !p.goal.trim()) ||
              (!r.ref && !r.body.trim()) ||
              (!research && (!r.condition.trim() || !r.review.trim()))
            }
            onClick={store}
          >
            <Check />
            {research ? (edit < 0 ? '加入证据表' : '保存依据修改') : '保存这次尝试'}
          </button>
        </section>
      )}
      {research && (
        <Evidence
          p={p}
          put={put}
          edit={async (i) => {
            if (
              (r.body || r.family || r.ref) &&
              !window.confirm('用这条材料替换当前编辑草稿？原有依据仍保留。')
            )
              return
            showForm(true)
            if (await put({ draft: p.rounds[i], focus: p.rounds[i].id }))
              jumpTo('.record-entry', false)
          }}
        />
      )}
    </>
  )
}
function Skill({ p, put }: Pad) {
  const [start, from] = useState(() => practicePair(p).first)
  const [end, to] = useState(() => {
    const idx = practicePair(p).last
    return idx === p.rounds.length - 1 ? -1 : idx
  })
  const b = end < 0 ? p.rounds.length - 1 : end
  const first = p.rounds[start],
    second = p.rounds[b]
  const { add, go, book } = useProject()
  const previous = book.list.filter((x) => x.parent === p.id)
  async function investigate() {
    const next = createProject('research', '为什么两次尝试的结果不同？', p.topic)
    await add({ ...next, parent: p.id, pair: [first.id, second.id] })
  }
  return (
    <>
      <p>只改善一件事。两次使用同一段、同一输入或同一速度。没有录音和照片也能写观察记录。</p>
      <RoundEditor p={p} put={put} />
      {p.rounds.length === 1 && (
        <div>
          <h3>第一版已保留</h3>
          <p>按相同条件再做一次。先记录第二次的自评，再并列检查差异。</p>
        </div>
      )}
      {p.rounds.length >= 2 && (
        <>
          <h2>把两次尝试放在一起</h2>
          <div className="form2">
            <label className="labtext">
              较早一次
              <select aria-label="较早一次" value={start} onChange={(e) => from(+e.target.value)}>
                {p.rounds.slice(0, b).map((r, i) => (
                  <option key={r.id} value={i}>
                    第 {i + 1} 次
                  </option>
                ))}
              </select>
            </label>
            <label className="labtext">
              较晚一次
              <select aria-label="较晚一次" value={b} onChange={(e) => to(+e.target.value)}>
                {p.rounds.map(
                  (r, i) =>
                    i > start && (
                      <option key={r.id} value={i}>
                        第 {i + 1} 次
                      </option>
                    ),
                )}
              </select>
            </label>
          </div>
          <RehearsalPanel a={first} b={second} p={p} put={put} />
          <Pair first={first} second={second} p={p} />
          <Write
            name="只改哪一处"
            v={p.next}
            hint="如 只练第 6 小节，再回到原速"
            lines={2}
            max={1000}
            write={(next) => put({ next })}
          />
          <div className="row wrap">
            <button
              className="soft"
              onClick={async () => {
                to(-1)
                await put({ draft: { ...p.draft, condition: first.condition } })
                document.querySelector('.reference-picker')?.scrollIntoView({ block: 'center' })
              }}
            >
              {start === 0 ? '按第一次条件再试' : '按第 ' + (start + 1) + ' 次条件再试'}{' '}
              <RotateCcw />
            </button>
            <button className="outline" onClick={investigate}>
              把差异变成研究问题
            </button>
          </div>
          {previous.map((x) => (
            <button key={x.id} className="link" onClick={() => go('project/' + x.id)}>
              继续核对依据 · {x.goal}
            </button>
          ))}
        </>
      )}
      <details>
        <summary>已记录 {p.rounds.length} 次 · 查看与移除</summary>
        {p.rounds.map((r, i) => (
          <section key={r.id} className="log-entry">
            <b>
              第 {i + 1} 次 · {r.condition}
            </b>
            <pre>{r.body}</pre>
            <p>{r.review}</p>
            <button
              className="link danger"
              onClick={async () => {
                if (!window.confirm('移除这一次作品记录？关联的原件不受影响。')) return
                from(0)
                to(-1)
                await put({
                  rounds: p.rounds.filter((x) => x.id !== r.id),
                  rehearsal: p.rehearsal?.a === r.id || p.rehearsal?.b === r.id ? undefined : p.rehearsal,
                })
              }}
            >
              移除此条
            </button>
          </section>
        ))}
      </details>
    </>
  )
}
function Evidence({ p, put, edit }: Pad & { edit: (i: number) => void }) {
  const [preview, show] = useState(false)
  const [ok, accept] = useState(false)
  const [a, first] = useState(0)
  const [b, second] = useState(-1)
  const current = b < 0 ? p.rounds.length - 1 : b
  const left = p.rounds[a],
    right = p.rounds[current]
  const { lib, notice } = useApp()
  const active = focusOf(p)
  const compared = comparisonOf(p)
  const thought = active && compared?.ids.includes(active.id) ? compared.thought.trim() : ''
  const withdrawn = p.rounds.some((r) => r.ref && !lookup(lib.entries, r.ref))
  const stale = !!left && !!right && [left, right].some((r) => r.ref && !lookup(lib.entries, r.ref))
  return (
    <>
      {p.rounds.length > 0 && (
        <>
          <div className="sectionhead">
            <h2>证据表 · {p.rounds.length}</h2>
            <small>逐条核对</small>
          </div>
          <EvidenceTrack p={p} put={put} />
          {p.rounds.length >= 2 && (
            <>
              <div className="form2">
                <label className="labtext">
                  对照甲
                  <select aria-label="对照甲" value={a} onChange={(e) => first(+e.target.value)}>
                    {p.rounds.slice(0, current).map((r, i) => (
                      <option value={i} key={r.id}>
                        材料 {i + 1}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="labtext">
                  对照乙
                  <select
                    aria-label="对照乙"
                    value={current}
                    onChange={(e) => second(+e.target.value)}
                  >
                    {p.rounds.map(
                      (r, i) =>
                        i > a && (
                          <option key={r.id} value={i}>
                            材料 {i + 1}
                          </option>
                        ),
                    )}
                  </select>
                </label>
              </div>
              <Banner tone={stale ? 'warn' : 'info'}>
                {stale ? '原件不可用，暂停判断关联。' : relation(left, right)}
                。按你标注的上游来源比对，不判定哪种主张正确。
              </Banner>
            </>
          )}
          <div className="evidence-list">
            {p.rounds.map(
              (r, i) =>
                r === active && (
                  <article
                    id="current-evidence"
                    tabIndex={-1}
                    className="evidence-entry"
                    key={r.id}
                  >
                    <h3>
                      材料 {i + 1} · {thought && r.stance === '待判断' ? '已写对照判断' : r.stance}
                    </h3>
                    <small>
                      {r.extent} · {r.family || '上游待查'} · {stamp(r.at)}
                    </small>
                    {r.ref && <PinView pin={r.ref} owner={p.id} />}
                    {r.body && <blockquote>{r.body}</blockquote>}
                    <p className="constraint">局限　{r.limit || '暂未说明还缺什么'}</p>
                    {r.method && <p>方法　{r.method}</p>}
                    {thought && !withdrawn && <p>对照判断　{thought}</p>}
                    {(r.review || !thought) && <p>单条判断　{r.review || '可以稍后补充'}</p>}
                    <OpenQuestion p={p} put={put} active={r} />
                    <div className="row wrap">
                      <button className="link" onClick={() => edit(i)}>
                        编辑材料 {i + 1}
                      </button>
                      <button
                        className="link danger"
                        onClick={async () => {
                          if (!window.confirm('从证据表移除这条记录？原件不受影响。')) return
                          first(0)
                          second(-1)
                          await put({
                            rounds: p.rounds.filter((x) => x.id !== r.id),
                            comparisons: p.comparisons?.filter((c) => !c.ids.includes(r.id)),
                            preview: undefined,
                            ...(p.draft.id === r.id ? { draft: createProject(p.kind).draft } : {}),
                          })
                        }}
                      >
                        移除
                      </button>
                    </div>
                  </article>
                ),
            )}
          </div>
        </>
      )}
      {!active && <OpenQuestion p={p} put={put} />}
      <details className="research-notes">
        <summary>验证、反思与提纲</summary>
        <h2 id="check-evidence" tabIndex={-1}>
          验证与反思
        </h2>
        <Write
          name="我的解释"
          v={p.insight}
          lines={2}
          max={2000}
          write={(insight) => put({ insight })}
        />
        <Write
          name="其他可能的解释或反证"
          v={p.alternative}
          lines={2}
          max={2000}
          write={(alternative) => put({ alternative })}
        />
        <Write
          name="怎么验证"
          v={p.question}
          lines={2}
          max={2000}
          write={(question) => put({ question })}
        />
        <Write
          name="结果和修订理由"
          v={p.test}
          lines={2}
          max={2000}
          write={(test) => put({ test })}
        />
        <Pick
          name="当前判断"
          value={p.status}
          options={['尚未验证', '得到支持', '假设被推翻', '暂时无法判断']}
          onChange={(status) => put({ status })}
        />
        <button
          className="soft"
          disabled={!p.question.trim() || !p.test.trim()}
          onClick={() =>
            put({
              checks: [
                ...p.checks,
                { action: p.question, outcome: p.test, state: p.status, at: Date.now() },
              ],
              question: '',
              test: '',
              status: '尚未验证',
            })
          }
        >
          保存验证记录
        </button>
        {p.checks.map((x, i) => (
          <div className="log-entry" key={i}>
            <b>
              {stamp(x.at)} · {x.state}
            </b>
            <p>{x.action}</p>
            <p>{x.outcome}</p>
          </div>
        ))}

        <button
          className="outline"
          disabled={(!p.goal.trim() && !p.rounds.length) || withdrawn}
          onClick={() => {
            accept(false)
            show(true)
          }}
        >
          <Download />
          预览研究提纲
        </button>
        {withdrawn && (
          <Banner tone="warn">
            旧引用已失效。请在研究与写作中按段核对，移除失效引用后再导出。
          </Banner>
        )}
        {preview && !withdrawn && (
          <Modal title="核对导出内容" onClose={() => show(false)} wide>
            <p>
              仅下载到本机，材料只列序号、范围与关系。导出文件是明文。请逐行检查本人输入是否含有受限内容。
            </p>
            <pre className="report-preview">{report(p)}</pre>
            <label className="toggle">
              <input type="checkbox" checked={ok} onChange={(e) => accept(e.target.checked)} />
              已核实内容、署名与使用权限
            </label>
            <button
              className="primary"
              disabled={!ok}
              onClick={async () => {
                try {
                  const latest = await load()
                  const current = latest.projects.list.find((v) => v.id === p.id)
                  if (
                    !current ||
                    latest.rev !== lib.rev ||
                    current.archived ||
                    current.rounds.some((r) => r.ref && !lookup(latest.entries, r.ref)) ||
                    report(current) !== report(p)
                  ) {
                    show(false)
                    notice('原件或提纲已变化，请重新打开后核对。')
                    return
                  }
                } catch {
                  notice('无法确认当前授权，未导出。')
                  return
                }
                download(
                  new Blob([report(p)], { type: 'text/markdown;charset=utf-8' }),
                  '拾问-研究提纲.md',
                )
                show(false)
              }}
            >
              下载已核对的提纲
            </button>
          </Modal>
        )}
      </details>
    </>
  )
}
function ReadingChoice({ p }: { p: Project }) {
  const { enter } = useStudy()
  const { lib } = useApp()
  const { link, go, book } = useProject()
  const [show, toggle] = useState(false)
  const e = lookup(lib.entries, p.origin)
  const t = topicBy(p.topic) ?? nearby(p.goal, e?.text ?? '')?.t
  const [topic, pick] = useState(t?.id ?? 'cal1')
  const parent = book.list.find((item) => item.id === p.parent)
  return (
    <>
      {p.origin && (!p.rounds.length || p.kind !== 'research' || !focusOf(p)?.ref) && (
        <section className="sheet stack">
          <h2>出发点</h2>
          <PinView pin={p.origin} owner={p.id} />
        </section>
      )}
      {parent && (
        <section className="sheet stack">
          <h2>这次探索从哪儿来</h2>
          <p>{parent.goal}</p>
          <small>这里只查看原项目的本机记录，导出不会带出作品。</small>
          {relatedRounds(p, parent).map((r, i) =>
            !r || (r.ref && !lookup(lib.entries, r.ref)) ? (
              <Banner key={i} tone="warn">
                第 {i + 1} 条关联尝试或原件不可用，保留当前研究记录。
              </Banner>
            ) : (
              <div key={r.id} className="linked-attempt">
                <small>
                  第 {parent.rounds.indexOf(r) + 1} 次 · {r.condition}
                  {r.uncertain ? ' · 有干扰' : ''}
                  {r.help ? ' · 借助提示' : ''}
                </small>
                <pre>{r.body}</pre>
                <p>{r.review}</p>
              </div>
            ),
          )}
          <button className="outline" onClick={() => go('project/' + parent.id)}>
            回到两次尝试
          </button>
        </section>
      )}
      <section className="sheet stack">
        <div className="sectionhead">
          <h2>暂时卡住了？</h2>
          <BookOpen size={20} />
        </div>
        <p>先补一节短课。会记住这个项目、原句和正在写的内容。</p>
        {show ? (
          <>
            <label className="labtext">
              选一个知识点
              <select aria-label="补学内容" value={topic} onChange={(e) => pick(e.target.value)}>
                {catalog.map((c) => (
                  <optgroup key={c.id} label={c.name}>
                    {c.lessons.map((x) => (
                      <option value={x.id} key={x.id}>
                        {x.title}
                      </option>
                    ))}
                  </optgroup>
                ))}
              </select>
            </label>
            <button
              className="primary"
              onClick={async () => {
                if (
                  await link(p.id, p.kind === 'research' ? (focusOf(p)?.ref ?? p.origin) : p.origin)
                )
                  void enter(topicBy(topic)!)
              }}
            >
              去补学 <ArrowRight />
            </button>
          </>
        ) : (
          <button className="outline" onClick={() => toggle(true)}>
            补一下基础
          </button>
        )}
      </section>
    </>
  )
}
function PadPage({ initial }: { initial: Project }) {
  const { lib, save, go, notice, route } = useApp()
  const { add } = useProject()
  const [opening] = useState(() => {
    const review = initial.retrieval
    if (!review || initial.archived || !lookup(lib.entries, initial.origin)) return initial
    const resumed = onOpen(review)
    return resumed === review ? initial : { ...initial, retrieval: resumed }
  })
  const [p, set] = useState(opening)
  const [status, state] = useState('已存本机')
  const [problem, problemAt] = useState(false)
  const current = useRef(opening)
  const revision = useRef(initial.updated)
  const resetOnEntry = useRef(opening !== initial)
  const failed = useRef(false)
  const row = lib.projects.list.find((v) => v.id === p.id)
  const lesson = lessonFor(p.topic)
  const unfinished = !p.archived && p.retrieval && !p.retrieval.revealed && !p.retrieval.hint
  usePrevent(problem ? '当前修改未保存，确定放弃本页修改？' : '')
  const put: Change = async (patch, added = [], files) => {
    const draft = { ...current.current, ...patch }
    set(draft)
    current.current = draft
    if (failed.current) return false
    state('保存中…')
    const ok = await save((d) => {
      const saved = d.projects.list.find((v) => v.id === draft.id)
      if (failed.current || !saved || saved.updated !== revision.current)
        throw Error('项目有变化。已保留输入，请另存副本。')
      const projects = saveProject(d.projects, draft)
      revision.current = projects.list[0].updated
      return { ...d, projects, entries: added.length ? [...added, ...d.entries] : d.entries }
    }, files)
    if (!ok) {
      failed.current = true
      problemAt(true)
      state('未保存')
    } else if (current.current === draft) state('已存本机')
    return ok
  }
  const goal =
    p.kind === 'memory' ? '这次想记什么' : p.kind === 'skill' ? '这次只想改进什么' : '想弄清的问题'
  const hint =
    p.kind === 'memory'
      ? '例如 网络分层'
      : p.kind === 'skill'
        ? '例如 第 6 小节不抢拍'
        : '例如 两篇论文为什么结论相反？'
  const remove = async () => {
    if (
      !window.confirm(
        '删除整个项目、练习记录和草稿？不删除原资料。本机保留无正文编号，旧备份不能自动恢复此项目。',
      )
    )
      return
    if (await save((d) => ({ ...d, projects: eraseProject(d.projects, p.id) }))) {
      notice('已删除这份项目记录')
      go('projects')
    }
  }
  useEffect(() => {
    if (!resetOnEntry.current) return
    resetOnEntry.current = false
    void put({ retrieval: opening.retrieval })
  }, [opening])
  useEffect(() => {
    if (!row) state('此项目已移除')
  }, [row])
  if (route === 'manuscript')
    return (
      <>
        {problem && (
          <Banner tone="bad">
            修改未保存。请核对空间和其他窗口后复制保留输入。
            <button
              className="link"
              onClick={() => add({ ...p, id: crypto.randomUUID(), created: Date.now() })}
            >
              另存项目副本
            </button>
          </Banner>
        )}
        <Manuscript p={p} status={status} put={put} />
      </>
    )
  return (
    <>
      <div className="project-heading">
        <Title
          title={labels[p.kind]}
          subtitle={p.archived ? '已结束 · 可随时继续' : status}
          back={lesson ? undefined : 'projects'}
        >
          {lesson && (
            <button
              className="soft"
              onClick={async () => {
                if (
                  unfinished &&
                  p.retrieval &&
                  !(await put({ retrieval: { ...p.retrieval, hint: true } }))
                )
                  return
                go('semester/' + lesson.course + '~' + lesson.lesson)
              }}
            >
              <BookOpen /> 回本节{unfinished ? ' · 记为帮助' : ''}
            </button>
          )}
          <button className="outline" onClick={() => put({ archived: !p.archived })}>
            <Archive />
            {p.archived ? '继续这个项目' : '结束项目'}
          </button>
          <button className="icon" aria-label="删除项目" onClick={remove}>
            <Trash2 />
          </button>
        </Title>
      </div>
      {problem && (
        <Banner tone="bad">
          项目修改未存入本机，请核对空间和其他窗口。
          <button
            className="link"
            onClick={() => add({ ...p, id: crypto.randomUUID(), created: Date.now() })}
          >
            另存副本
          </button>
        </Banner>
      )}
      <div className="homegrid studio-grid">
        <section
          className={'sheet stack project-pad' + (p.kind === 'research' ? ' research-desk' : '')}
        >
          <fieldset disabled={p.archived} className="stack">
            {p.kind !== 'research' && !p.retrieval && (
              <Write name={goal} hint={hint} v={p.goal} write={(goal) => put({ goal })} />
            )}
            {p.retrieval ? (
              <RetrievalPanel p={p} put={put} />
            ) : p.kind === 'memory' ? (
              <Memory p={p} put={put} />
            ) : p.kind === 'skill' ? (
              <Skill p={p} put={put} />
            ) : (
              <RoundEditor p={p} put={put} />
            )}
          </fieldset>
        </section>
        <aside className="sidecol">
          {p.kind === 'research' && (
            <button
              className="outline"
              disabled={problem || p.archived}
              onClick={async () => {
                if (await put({})) go('manuscript/' + p.id)
              }}
            >
              <BookOpen />
              研究与写作 <ArrowRight />
            </button>
          )}
          {!p.retrieval && <ReadingChoice p={p} />}
          <small>
            项目先存本机。开启学习库同步后，符合条件的文字项目可在其他网页端恢复。受限原句和录音项目留在本机。
          </small>
        </aside>
      </div>
    </>
  )
}
export default function Workshop() {
  const { id, route, lib } = useApp()
  const p = lib.projects.list.find((x) => x.id === id)
  if (route === 'projects') return <WorkList />
  return p ? <PadPage key={p.id} initial={p} /> : <Title title="本机未找到这份项目" back="projects" />
}
