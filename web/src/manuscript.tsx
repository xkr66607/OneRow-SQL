import { useEffect, useMemo, useRef, useState } from 'react'
import {
  Plus,
  ChevronUp,
  ChevronDown,
  Download,
  Trash2,
  CornerUpLeft,
  Presentation,
  Check,
  FilePenLine,
  ArrowRight,
} from 'lucide-react'
import { Title, Input, useApp, Banner, Modal, download, errorText } from './ui.tsx'
import { load } from './storage.ts'
import { type Project } from './studio.ts'
import { type Draft, type Paragraph, section, newManuscript } from './dossier.ts'
import { stamp } from './model.ts'
import { Links, Choice, ResearchShelf, RangeInfo, type PageData } from './manuscript-sources.tsx'
import { defenseRoles, resumeReply, replyFor, recordReply } from './defense.ts'
import { Ideas, Measures } from './manuscript-records.tsx'
import {
  chooseEdit,
  suggestions,
  preview,
  documentText,
  paperReview,
  publishVersion,
  restoreVersion,
  diffDraft,
  questions,
  review,
  bibliographic,
  linksFor,
  type Proof,
} from './evidence.ts'
import { slides } from './slides.ts'
import { powerpoint } from './powerpoint.ts'
import { PaperRecord } from './paper-record.tsx'
import { researchLinks } from './paper-credit.ts'
import { InviteReview } from './review-invite.tsx'
import { stats } from './series.ts'
import './manuscript.css'

function Editor({ page, active }: { page: PageData; active: string }) {
  const { d, p, update, move } = page,
    doc = d.draft
  const set = (k: Partial<Draft>) => update({ draft: { ...doc, ...k } })
  const { lib } = useApp()
  const result = paperReview(p, lib.entries, d)
  const a = doc.paragraphs
  const part = a.find((x) => x.id === active) ?? a[0],
    i = a.indexOf(part)
  const current = result.byPart[i]
  const change = (k: Partial<Paragraph>) =>
    set({ paragraphs: a.map((x) => (x.id === part.id ? { ...x, ...k } : x)) })
  const reorder = (by: number) => {
    const next = a.slice()
    next.splice(i, 1)
    next.splice(i + by, 0, part)
    void set({ paragraphs: next })
  }
  const editTitle = (k: 'author' | 'audience' | 'title' | 'limit', label: string, hint = '') => (
    <Input
      label={label}
      value={doc[k]}
      set={(v) => set({ [k]: v })}
      max={k === 'limit' ? 6 : 180}
      placeholder={hint}
    />
  )
  const jump = (id: string) => move('正文/' + id)
  useEffect(() => {
    if (!active || !part || active !== part.id) return
    const frame = requestAnimationFrame(() => {
      const t = document.querySelector<HTMLTextAreaElement>('.ms-copy')
      t?.closest('.ms-paper')?.scrollIntoView({ block: 'start' })
      document
        .querySelector('.ms-toc [aria-pressed="true"]')
        ?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
    })
    return () => cancelAnimationFrame(frame)
  }, [active, part?.id])
  const shift = useRef(false)
  const [showBrief, brief] = useState(!doc.author)
  async function add() {
    if (shift.current) return
    shift.current = true
    const next = section('第 ' + (a.length + 1) + ' 段')
    if (await set({ paragraphs: [...a, next] })) jump(next.id)
    shift.current = false
  }
  return (
    <div className="ms-layout">
      <aside className="ms-side">
        <details
          open={showBrief}
          onToggle={(e) => brief(e.currentTarget.open)}
          className="ms-decision"
          key={p.id}
        >
          <summary>{doc.author ? '作品设置 · ' + doc.author : '标题和署名'}</summary>
          {editTitle('title', '作品标题')}
          {editTitle('author', '本人署名')}
          {editTitle('audience', '目标听众')}
          {editTitle('limit', '正文字数上限', '仅统计非空白字符')}
          <Input
            label="任务要求和评分标准"
            value={doc.rubric}
            set={(rubric) => set({ rubric })}
            multi={2}
            max={1200}
          />
        </details>
        <div className="ms-spread">
          <h3>段落</h3>
          <button className="link" onClick={add} disabled={a.length >= 36}>
            <Plus />
            加一段
          </button>
        </div>
        <div className="ms-toc">
          {result.byPart.map((x) => (
            <button
              key={x.part.id}
              aria-pressed={x.part === part}
              aria-label={'编辑第 ' + x.number + ' 段'}
              onClick={() => jump(x.part.id)}
            >
              <b>{x.number}</b>
              <span>{x.part.heading || '待命名'}</span>
              <small>{x.issues.length ? '需核对' : x.alerts.length ? '有提示' : '已自查'}</small>
            </button>
          ))}
        </div>
      </aside>
      {part && (
        <div className="ms-grid">
          <section className="ms-paper">
            <div className="ms-spread">
              <strong>
                第 {i + 1} 段　/　{a.length}
              </strong>
              <div className="ms-options">
                <button
                  className="icon"
                  aria-label="上移这一段"
                  disabled={i === 0}
                  onClick={() => reorder(-1)}
                >
                  <ChevronUp />
                </button>
                <button
                  className="icon"
                  aria-label="下移这一段"
                  disabled={i === a.length - 1}
                  onClick={() => reorder(1)}
                >
                  <ChevronDown />
                </button>
                <button
                  className="icon"
                  aria-label="删除这一段"
                  disabled={a.length <= 1}
                  onClick={async () => {
                    if (!confirm('从草稿中移除这一段？已留存的版本不受影响。')) return
                    const next = a.filter((x) => x !== part)
                    if (await set({ paragraphs: next })) jump(next[Math.max(0, i - 1)].id)
                  }}
                >
                  <Trash2 />
                </button>
              </div>
            </div>
            <input
              className="ms-h"
              value={part.heading}
              aria-label="段落标题"
              placeholder="这段要说什么"
              maxLength={180}
              onChange={(e) => change({ heading: e.target.value })}
            />
            <textarea
              className="ms-copy"
              rows={6}
              maxLength={3000}
              placeholder="先写自己的判断，再从下方挑选依据。"
              aria-label="本段正文"
              value={part.text}
              onChange={(e) => change({ text: e.target.value, ignored: [] })}
            />
            <div className="ms-spread">
              <small>{[...part.text.replace(/\s/gu, '')].length} 字 · 本机文字检查</small>
              <small>{current.evidence} 个已标出处</small>
            </div>
            {suggestions(part).map((x) => (
              <div className="ms-suggestion" key={x.from}>
                <span>
                  {x.label}　<del>{x.from}</del> → <ins>{x.to}</ins>
                </span>
                <button className="link" onClick={() => change(chooseEdit(part, x.from, true))}>
                  接受替换
                </button>
                <button className="link" onClick={() => change(chooseEdit(part, x.from, false))}>
                  保留原话
                </button>
              </div>
            ))}
          </section>
          <Links p={p} value={part.links} on={(links) => change({ links })} />
          {d.runs.length > 0 ? (
            <label className="field">
              <span>插入实测摘要</span>
              <select
                aria-label="插入实测摘要"
                value={part.run}
                onChange={(e) => change({ run: e.target.value })}
              >
                <option value="">不插入</option>
                {d.runs.map((r, j) => (
                  <option key={r.id} value={r.id}>
                    {j + 1} · {r.name}
                  </option>
                ))}
              </select>
            </label>
          ) : (
            <button className="link" onClick={() => move('实测')}>
              去记录一组数据 <ArrowRight />
            </button>
          )}
          {current.run && !current.issues.length && (
            <blockquote className="ms-quote">{stats(current.run).join('\n')}</blockquote>
          )}
          <Input
            label="条件差异与局限"
            value={part.reason}
            set={(reason) => change({ reason })}
            multi={2}
            max={1200}
            placeholder={
              current.opposite
                ? '支持和反例同时存在，比较样本、条件或未解之处'
                : '哪些情况不能外推？'
            }
          />
          <Input
            label="口头讲解"
            value={part.speak}
            set={(speak) => change({ speak })}
            multi={2}
            max={1200}
            placeholder="讲给不熟悉这门课的同学听"
          />
          {current.issues.length > 0 && <Banner tone="bad">{current.issues.join('。')}</Banner>}
          {current.alerts.length > 0 && <small>{current.alerts.join('。')}</small>}
          <button className="outline" onClick={() => move('检查与导出')}>
            检查整篇 <ArrowRight />
          </button>
        </div>
      )}
    </div>
  )
}
function History({ page }: { page: PageData }) {
  const { d, update, move, p } = page
  const { notice, lib } = useApp()
  const [note, write] = useState('')
  const [pos, set] = useState(-1)
  const [busy, wait] = useState(false)
  const i = pos < 0 ? d.versions.length - 1 : pos,
    old = d.versions[i]
  const changes = old ? diffDraft(old.draft, d.draft) : []
  const limited = old ? paperReview(p, lib.entries, d, old.draft).blocked.map((x) => x.number) : []
  async function submit(restore = false) {
    if (
      busy ||
      (restore && !confirm('保留当前版本，再把所选内容作为新版本？过去的引用仍会重新核对。'))
    )
      return
    wait(true)
    try {
      const value = restore ? restoreVersion(d, i) : publishVersion(d, note)
      if (await update(value)) {
        notice('已保留第 ' + value.versions.length + ' 版')
        write('')
        set(-1)
      }
    } catch (e) {
      notice(errorText(e))
    } finally {
      wait(false)
    }
  }
  return (
    <>
      <h2>修订记录</h2>
      <p>输入自动保存在本机。需要对照或恢复时，给这一版留个说明。</p>
      <Input
        label="这次改动"
        value={note}
        set={write}
        max={180}
        placeholder="例如 修正样本范围，补一条反例"
      />
      <button
        className="primary"
        disabled={busy || !note.trim() || d.versions.length >= 40}
        onClick={() => submit()}
      >
        保留为第 {d.versions.length + 1} 版
      </button>
      {old && (
        <>
          <h3>与当前草稿对照</h3>
          <select aria-label="对照版本" value={i} onChange={(e) => set(Number(e.target.value))}>
            {d.versions.map((v, j) => (
              <option key={j} value={j}>
                第 {j + 1} 版　{v.reason}
              </option>
            ))}
          </select>
          <small>
            {stamp(old.at)}　{old.draft.author}　{old.reason}
          </small>
          {limited.length > 0 && (
            <Banner tone="warn">
              按当前权限与证据，第 {limited.join('、')} 段需重核。恢复不会重新授权。
            </Banner>
          )}
          {changes.length === 0 && <p>文字与引用没有变化。</p>}
          {changes.map((c, j) => (
            <div className="ms-diff" key={j}>
              <h3>{c.label}</h3>
              <del>{c.before || '空'}</del>
              <ins>{c.after || '空'}</ins>
            </div>
          ))}
          <div className="ms-spread">
            <button
              className="outline"
              disabled={!changes.length || busy}
              onClick={() => submit(true)}
            >
              <CornerUpLeft />
              从第 {i + 1} 版恢复
            </button>
            <button className="link" onClick={() => move('正文')}>
              回到正文
            </button>
          </div>
        </>
      )}
    </>
  )
}

function Defense({ page }: { page: PageData }) {
  const { d, p, update } = page
  const { lib } = useApp()
  const [initial] = useState(() => resumeReply(d))
  const [role, change] = useState(initial?.role ?? defenseRoles[0])
  const [selected, choose] = useState(initial?.para ?? '')
  const [expanded, show] = useState(false)
  const part = d.draft.paragraphs.find((x) => x.id === selected) ?? d.draft.paragraphs[0]
  if (!part) return null
  const question = questions(part, role)
  const note = replyFor(d, part, role)
  const full = !note && d.practice.length >= 80
  const links = linksFor(part, d).filter(
    (l, i, a) => a.findIndex((v) => v.row === l.row && v.edition === l.edition) === i,
  )
  const edit = (patch: Parameters<typeof recordReply>[3], done = false) =>
    void update({ practice: recordReply(d, part, role, patch, done) })
  return (
    <>
      <h2>模拟答辩</h2>
      <small>
        追问由本机生成。未完成的回答按段落和提问者暂存，跟随项目同步，不随报告或评议发送。
      </small>
      <Choice
        label="提问者"
        value={role}
        menu={defenseRoles}
        on={(next) => {
          change(next)
          show(false)
        }}
      />
      <select
        aria-label="练习段落"
        value={part.id}
        onChange={(e) => {
          choose(e.target.value)
          show(false)
        }}
      >
        {d.draft.paragraphs.map((x, j) => (
          <option key={x.id} value={x.id}>
            {j + 1} · {x.heading}
          </option>
        ))}
      </select>
      <blockquote className="ms-quote">{question}</blockquote>
      {full ? (
        <Banner tone="warn">已保存 80 条回答。可继续未交的草稿，或删除不用的记录。</Banner>
      ) : (
        <>
          {note && <small>{note.consulted ? '未答完 · 已回看依据' : '未答完 · 已暂存'}</small>}
          <Input
            key={part.id + role}
            label="我的回答"
            set={(reply) => edit({ reply })}
            value={note?.reply ?? ''}
            multi={4}
            max={1200}
          />
          <label className="toggle">
            <input
              type="checkbox"
              checked={!!note?.retry}
              onChange={(e) => edit({ retry: e.target.checked })}
            />
            下次再练
          </label>
        </>
      )}
      <button
        className="link"
        aria-expanded={expanded}
        onClick={() => {
          if (!expanded && !full) edit({ consulted: true })
          show(!expanded)
        }}
      >
        {expanded ? '收起依据，继续作答' : '回看本段与依据'}
      </button>
      {expanded && (
        <section aria-label="作答时核对依据" className="sheet stack">
          <strong>本人工作稿</strong>
          <p>{part.text || '本段尚未写入正文。'}</p>
          {!links.length && <small>这一段还没有引用原句。</small>}
          {links.map((l, i) => {
            const idx = p.rounds.findIndex((v) => v.id === l.row)
            const r = p.rounds[idx]
            const error = review(r, lib.entries, l)
            return (
              <div key={i}>
                {error || !r ? (
                  <small className="ms-error">
                    {l.side} · {error}
                  </small>
                ) : (
                  <>
                    <small>
                      {l.side} · {bibliographic(r, idx, lib.entries)}
                    </small>
                    <RangeInfo r={r} />
                  </>
                )}
              </div>
            )
          })}
        </section>
      )}
      {!full && (
        <button
          className="primary"
          disabled={!note?.reply.trim()}
          onClick={() => {
            edit({}, true)
            show(false)
          }}
        >
          记录这一轮
        </button>
      )}
      {!!d.practice.length && <h3>回答记录</h3>}
      {[...d.practice].reverse().map((x, j) => {
        const idx = d.draft.paragraphs.findIndex((a) => a.id === x.para)
        const target = d.draft.paragraphs[idx]
        return (
          <details key={x.para + x.role + x.at + j} className="ms-decision">
            <summary>
              {x.role} · {stamp(x.at)} · {x.pending ? '未答完' : x.retry ? '待重练' : '已练'}
            </summary>
            <p>{x.question}</p>
            <b>{x.reply || '尚未输入回答'}</b>
            {x.consulted !== undefined && (
              <p>{x.consulted ? '本轮回看过依据' : '本轮未展开依据'}</p>
            )}
            {x.pending &&
              (target &&
              defenseRoles.includes(x.role) &&
              questions(target, x.role) === x.question ? (
                <button
                  className="link"
                  onClick={() => {
                    choose(x.para)
                    change(x.role)
                    show(false)
                    window.scrollTo(0, 0)
                  }}
                >
                  继续第 {idx + 1} 段回答
                </button>
              ) : (
                <small>原段落或追问已变化，草稿仅供回看。</small>
              ))}
            <button
              className="link ms-danger"
              onClick={() => {
                if (confirm('只删除这条回答？稿件和原件保留。')) {
                  if (x === note) show(false)
                  void update({ practice: d.practice.filter((v) => v !== x) })
                }
              }}
            >
              删除这条回答
            </button>
          </details>
        )
      })}
    </>
  )
}

function CheckPage({ page, ready }: { page: PageData; ready: boolean }) {
  const { lib, notice } = useApp()
  const { p, d, move } = page
  const summary = paperReview(p, lib.entries, d)
  const records = researchLinks(p, lib.entries)
  const [proof, open] = useState<Proof>()
  const [consent, set] = useState(false)
  const [kind, choose] = useState<'talk' | 'text' | 'pptx'>('text')
  const [excluded, exclude] = useState<string[]>([])
  const [busy, working] = useState(false)
  const only = d.draft.paragraphs.map((x) => x.id).filter((id) => !excluded.includes(id))
  const allow =
    only.length > 0 &&
    !summary.errors.length &&
    !summary.blocked.some((x) => only.includes(x.part.id))
  const [error, warn] = useState('')
  const task = useRef<AbortController | undefined>(undefined)
  useEffect(() => () => task.current?.abort(), [])
  function cancel() {
    task.current?.abort()
    open(undefined)
  }
  async function verify(output = false) {
    if (task.current) return
    const operation = new AbortController()
    task.current = operation
    working(true)
    warn('')
    async function snapshot() {
      const fresh = await load()
      const latest = fresh.projects.list.find((x) => x.id === p.id)
      if (!latest || latest.archived || fresh.rev !== lib.rev || !latest.dossier)
        throw Error('记录已变化，请重新打开这份项目核对。')
      return preview(latest, fresh.entries, latest.dossier, only)
    }
    try {
      if (!ready) throw Error('请先等待本机保存。')
      const value = await snapshot()
      if (operation.signal.aborted) return
      if (!output) {
        open(value)
        set(false)
        return
      }
      if (!consent || !proof || JSON.stringify(proof) !== JSON.stringify(value))
        throw Error('请重新预览并核对权限。')
      if (kind === 'pptx') {
        const file = await powerpoint(value, operation.signal)
        const latest = await snapshot()
        if (operation.signal.aborted) return
        if (JSON.stringify(proof) !== JSON.stringify(latest))
          throw Error('依据已改变，请重新核对。')
        download(file, '拾问-研究汇报.pptx')
      } else {
        const deck = kind === 'talk'
        download(
          new Blob([deck ? slides(value) : documentText(value)], {
            type: deck ? 'text/html;charset=utf-8' : 'text/plain;charset=utf-8',
          }),
          deck ? '拾问-研究汇报.html' : '拾问-研究报告.txt',
        )
      }
      open(undefined)
      notice('已请求浏览器下载，请核对下载目录')
    } catch (e) {
      open(undefined)
      if (!operation.signal.aborted) warn(errorText(e))
    } finally {
      if (task.current === operation) task.current = undefined
      working(false)
    }
  }
  return (
    <>
      <h2>交付前检查</h2>
      <div className="ms-spec">
        <strong>{d.draft.title}</strong>
        <p>
          {d.draft.author || '待署名'} · {d.draft.audience || '听众未指定'} · {summary.chars} 字
          {d.draft.limit ? ' / ' + d.draft.limit : ''}
        </p>
        {d.draft.rubric && <p>{d.draft.rubric}</p>}
      </div>
      {summary.errors.length > 0 && <Banner tone="bad">{summary.errors.join('。')}</Banner>}
      {summary.alerts.length > 0 && <small>{summary.alerts.join('。')}</small>}
      <small>想让同学只看一段？先到“版本”保存当前稿，再单独预览该段的评议范围。</small>
      <small>本次只导出勾选的段落及其引用。若某段有问题，可保留私人草稿，单独导出其他段落。</small>
      {summary.byPart.map((x) => (
        <div key={x.part.id}>
          <label className="toggle">
            <input
              type="checkbox"
              disabled={busy}
              checked={only.includes(x.part.id)}
              onChange={(e) =>
                exclude(
                  e.target.checked
                    ? excluded.filter((id) => id !== x.part.id)
                    : [...excluded, x.part.id],
                )
              }
            />
            导出第 {x.number} 段
          </label>
          <button className="ms-review" onClick={() => move('正文/' + x.part.id)}>
            <strong>
              第 {x.number} 段　{x.part.heading}
            </strong>
            <span>
              {x.linked.length} 项引用 · {x.evidence} 个已标出处{x.run ? ' · 1 组数据' : ''}
            </span>
            {x.issues.length > 0 && <b className="ms-error">第 {x.number} 段及对应演示页须复核</b>}
            {x.issues.map((s) => (
              <b key={s} className="ms-error">
                {s}
              </b>
            ))}
            {x.alerts.map((s) => (
              <small key={s}>{s}</small>
            ))}
          </button>
          <div className="row wrap">
            <InviteReview
              page={page}
              number={x.number}
              ready={ready && !busy && !x.issues.length}
            />
            {records
              .filter(
                (link) =>
                  link.ref.id === x.part.id &&
                  !x.issues.length &&
                  JSON.stringify(x.part) ===
                    JSON.stringify(
                      d.versions.at(-1)?.draft.paragraphs.find((q) => q.id === x.part.id),
                    ),
              )
              .map((link) => (
                <PaperRecord
                  key={link.ref.id + link.ref.version}
                  project={p.id}
                  item={link}
                  ready={ready && !busy}
                />
              ))}
          </div>
        </div>
      ))}
      <small>
        仅检查引用定位、版本和填写情况。论点是否成立、署名和使用范围需要本人核对。明文文件含正文、讲稿、引用索引和选中的统计摘要，不带原件和原始数据行。
      </small>
      {!allow && (
        <Banner tone="bad">
          {!only.length ? '至少选择一段。' : '请先处理所选段落和作品信息。'}
        </Banner>
      )}
      <small>已经下载或另行转发的文件无法收回。撤回依据后请通知接收人停止使用旧文件。</small>
      {error && <Banner tone="bad">{error}</Banner>}
      <div className="ms-options">
        <button
          className="primary"
          disabled={!ready || !allow || busy}
          onClick={() => {
            choose('text')
            void verify()
          }}
        >
          <FilePenLine />
          预览报告
        </button>
        <button
          className="outline"
          disabled={!ready || !allow || busy}
          onClick={() => {
            choose('talk')
            void verify()
          }}
        >
          <Presentation />
          预览演示
        </button>
        <button
          className="outline"
          disabled={!ready || !allow || busy}
          onClick={() => {
            choose('pptx')
            void verify()
          }}
        >
          <Presentation />
          预览可编辑 PPT
        </button>
      </div>
      {proof && (
        <Modal
          title={
            kind === 'talk' ? '离线演示预览' : kind === 'pptx' ? 'PowerPoint 内容预览' : '报告预览'
          }
          onClose={cancel}
          wide
        >
          {kind === 'pptx' && (
            <small>
              标题和正文可在 PowerPoint 里修改。长段自动续页，口头讲解写入备注。以下为导出文字。
            </small>
          )}
          {kind === 'talk' ? (
            <iframe className="ms-deck" sandbox="" title="演示页" srcDoc={slides(proof)} />
          ) : (
            <pre className="ms-proof">{documentText(proof)}</pre>
          )}
          <label className="toggle">
            <input
              type="checkbox"
              disabled={busy}
              checked={consent}
              onChange={(e) => set(e.target.checked)}
            />
            我已核实内容、引用权限和署名
          </label>
          <button className="primary" disabled={!consent || busy} onClick={() => verify(true)}>
            <Download />
            {busy
              ? '生成中…'
              : kind === 'talk'
                ? '下载离线演示'
                : kind === 'pptx'
                  ? '下载可编辑 PPT'
                  : '下载报告'}
          </button>
        </Modal>
      )}
    </>
  )
}
export default function Manuscript({
  p,
  put,
  status,
}: {
  p: Project
  put: PageData['put']
  status: string
}) {
  const { lib, go } = useApp()
  const original = useMemo(() => newManuscript(p.goal), [p.id])
  const d = p.dossier ?? original
  const [, , , code, active] = location.hash.split('/')
  const tabs = ['对照', '实测', '想法', '正文', '版本', '答辩', '检查与导出']
  const tab = tabs[Number(code)] ?? tabs[0]
  const move = (t: string) => {
    const [dest, id] = t.split('/')
    const target = 'manuscript/' + p.id + '/' + tabs.indexOf(dest) + (id ? '/' + id : '')
    if (location.hash === '#/' + target) {
      window.scrollTo(0, 0)
      return
    }
    go(target)
  }
  const page: PageData = {
    d,
    p,
    update: (patch) => put({ dossier: { ...d, ...patch } }),
    put,
    move,
  }
  const check = paperReview(p, lib.entries, d)
  if (p.kind !== 'research' || p.archived)
    return <Title title="请在进行中的对读项目内写作" back={'project/' + p.id} />
  return (
    <div className="ms">
      <Title title="研究与写作" subtitle={status} back={'project/' + p.id} />
      <header className="ms-mast">
        <div>
          <small>研究问题　/　{p.rounds.length} 条依据</small>
          <h2>{p.goal || '回到项目写下问题'}</h2>
        </div>
        <button onClick={() => move('检查与导出')}>
          <Check />
          {check.blocked.length ? check.blocked.length + ' 段待核' : '检查全文'}
          <ArrowRight />
        </button>
      </header>
      <nav className="ms-tools" aria-label="研究工具">
        {tabs.map((x) => (
          <button
            key={x}
            aria-current={tab === x ? 'page' : undefined}
            aria-label={x}
            onClick={() => move(x)}
          >
            {x === '检查与导出' ? (
              <>
                <span className="ms-switch-short">导出</span>
                <span className="ms-switch-all">{x}</span>
              </>
            ) : (
              x
            )}
          </button>
        ))}
      </nav>
      <section className="ms-body" key={tab}>
        {tab === '对照' ? (
          <ResearchShelf page={page} />
        ) : tab === '想法' ? (
          <Ideas page={page} ready={status === '已存本机'} />
        ) : tab === '正文' ? (
          <Editor page={page} active={active} />
        ) : tab === '版本' ? (
          <History page={page} />
        ) : tab === '实测' ? (
          <Measures page={page} />
        ) : tab === '答辩' ? (
          <Defense page={page} />
        ) : (
          <CheckPage page={page} ready={status === '已存本机'} />
        )}
      </section>
    </div>
  )
}
