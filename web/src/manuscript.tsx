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
import { Links, Choice, ResearchShelf, type PageData } from './manuscript-sources.tsx'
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
  type Proof,
} from './evidence.ts'
import { slides } from './slides.ts'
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
  const { d, update, move } = page
  const [role, change] = useState('方法评委')
  const [i, choose] = useState(0)
  const part = d.draft.paragraphs[i]
  const [s, type] = useState('')
  const [again, flag] = useState(false)
  if (!part) return null
  const question = questions(part, role)
  return (
    <>
      <h2>模拟答辩</h2>
      <small>按角色给出本机追问，练习结果由自己标记。</small>
      <Choice
        label="提问者"
        value={role}
        menu={['方法评委', '跨专业同学', '组会导师']}
        on={change}
      />
      <select aria-label="练习段落" value={i} onChange={(e) => choose(Number(e.target.value))}>
        {d.draft.paragraphs.map((x, j) => (
          <option key={x.id} value={j}>
            {j + 1} · {x.heading}
          </option>
        ))}
      </select>
      <blockquote className="ms-quote">{question}</blockquote>
      <button className="link" onClick={() => move('正文/' + part.id)}>
        回看本段与依据
      </button>
      <Input label="我的回答" set={type} value={s} multi={4} max={1200} />
      <label className="toggle">
        <input type="checkbox" checked={again} onChange={(e) => flag(e.target.checked)} />
        下次再练
      </label>
      <button
        className="primary"
        disabled={!s.trim() || d.practice.length >= 80}
        onClick={async () => {
          if (
            await update({
              practice: [
                ...d.practice,
                { at: Date.now(), role, para: part.id, question, reply: s, retry: again },
              ],
            })
          ) {
            type('')
            flag(false)
          }
        }}
      >
        记录这一轮
      </button>
      {[...d.practice].reverse().map((x, j) => (
        <details key={j} className="ms-decision">
          <summary>
            {x.role} · {stamp(x.at)} · {x.retry ? '待重练' : '已练'}
          </summary>
          <p>{x.question}</p>
          <b>{x.reply}</b>
        </details>
      ))}
    </>
  )
}

function CheckPage({ page, ready }: { page: PageData; ready: boolean }) {
  const { lib, notice } = useApp()
  const { p, d, move } = page
  const summary = paperReview(p, lib.entries, d)
  const [proof, open] = useState<Proof>()
  const [consent, set] = useState(false)
  const [kind, choose] = useState<'talk' | 'text'>('text')
  const [error, warn] = useState('')
  async function verify(output = false) {
    warn('')
    try {
      if (!ready) throw Error('请先等待本机保存。')
      const fresh = await load()
      const latest = fresh.projects.list.find((x) => x.id === p.id)
      if (!latest || latest.archived || fresh.rev !== lib.rev || !latest.dossier)
        throw Error('记录已变化，请重新打开这份项目核对。')
      const value = preview(latest, fresh.entries, latest.dossier)
      if (!output) {
        open(value)
        set(false)
        return
      }
      if (!consent || !proof || JSON.stringify(proof) !== JSON.stringify(value))
        throw Error('请重新预览并核对权限。')
      const deck = kind === 'talk'
      download(
        new Blob([deck ? slides(value) : documentText(value)], {
          type: deck ? 'text/html;charset=utf-8' : 'text/plain;charset=utf-8',
        }),
        deck ? '拾问-研究汇报.html' : '拾问-研究报告.txt',
      )
      open(undefined)
      notice('已请求浏览器下载，请核对下载目录')
    } catch (e) {
      open(undefined)
      warn(errorText(e))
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
      {summary.byPart.map((x) => (
        <button className="ms-review" key={x.part.id} onClick={() => move('正文/' + x.part.id)}>
          <strong>
            第 {x.number} 段　{x.part.heading}
          </strong>
          <span>
            {x.linked.length} 项引用 · {x.evidence} 个已标出处{x.run ? ' · 1 组数据' : ''}
          </span>
          {x.issues.map((s) => (
            <b key={s} className="ms-error">
              {s}
            </b>
          ))}
          {x.alerts.map((s) => (
            <small key={s}>{s}</small>
          ))}
        </button>
      ))}
      <small>
        仅检查引用定位、版本和填写情况。论点是否成立、署名和使用范围需要本人核对。明文文件含正文、讲稿、引用索引和选中的统计摘要，不带原件和原始数据行。
      </small>
      {!summary.allow && <Banner tone="bad">还有未解决的项目。点上方段落处理后再导出。</Banner>}
      {error && <Banner tone="bad">{error}</Banner>}
      <div className="ms-options">
        <button
          className="primary"
          disabled={!ready || !summary.allow}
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
          disabled={!ready || !summary.allow}
          onClick={() => {
            choose('talk')
            void verify()
          }}
        >
          <Presentation />
          预览演示
        </button>
      </div>
      {proof && (
        <Modal
          title={kind === 'talk' ? '离线演示预览' : '报告预览'}
          onClose={() => open(undefined)}
          wide
        >
          {kind === 'talk' ? (
            <iframe className="ms-deck" sandbox="" title="演示页" srcDoc={slides(proof)} />
          ) : (
            <pre className="ms-proof">{documentText(proof)}</pre>
          )}
          <label className="toggle">
            <input type="checkbox" checked={consent} onChange={(e) => set(e.target.checked)} />
            我已核实内容、引用权限和署名
          </label>
          <button className="primary" disabled={!consent} onClick={() => verify(true)}>
            <Download />
            {kind === 'talk' ? '下载离线演示' : '下载报告'}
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
          <Ideas page={page} />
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
