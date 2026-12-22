import { reviewDiscussions } from './studio.tsx'
import { PaperStatus } from './paper-status-page.tsx'
import { useMemo, useState } from 'react'
import { useApp, Banner, Input, Modal } from './ui.tsx'
import type { Project, Round } from './studio.ts'
import { type EvidenceLink, type Dossier } from './dossier.ts'
import { review, citation } from './evidence.ts'
import { cited } from './reading.ts'
import type { Citation } from './dossier.ts'
import { uid } from './dossier.ts'
import { withoutSource, link, citationProblem } from './evidence.ts'
import { lookup } from './studio.ts'
import { ArrowUpRight, Scissors, ChevronRight, BookMarked } from 'lucide-react'
export type PageData = {
  p: Project
  d: Dossier
  update: (x: Partial<Dossier>) => Promise<boolean>
  put: (x: Partial<Project>) => Promise<boolean>
  move: (tab: string) => void
}
export function Choice({
  label,
  value,
  menu,
  on,
}: {
  label: string
  value: string
  menu: readonly string[]
  on: (k: string) => void
}) {
  return (
    <label className="field">
      <span>{label}</span>
      <select aria-label={label} value={value} onChange={(e) => on(e.target.value)}>
        {menu.map((x) => (
          <option key={x}>{x}</option>
        ))}
      </select>
    </label>
  )
}
export function RangeInfo({ r }: { r: Round }) {
  const { lib } = useApp()
  const c = citation(r)
  const problem = review(r, lib.entries)
  if (problem) return <p className="ms-error">{problem}</p>
  const original = r.ref ? cited(lib.entries, r.ref) : r.body
  return (
    <div className="ms-quote">
      <small>
        {c.scope}　
        {r.ref ? 'v' + r.ref.version + '　/　第 ' + (r.ref.segment + 1) + ' 句' : '本人录入'}
      </small>
      <blockquote>{original}</blockquote>
      <small>
        {c.conditions || r.method || '条件未说明'} · {r.limit || '局限待核'}
      </small>
    </div>
  )
}
export function Links({
  p,
  value,
  on,
  label = '本段证据',
}: {
  p: Project
  value: EvidenceLink[]
  on: (a: EvidenceLink[]) => void
  label?: string
}) {
  const { lib } = useApp()
  const [peek, set] = useState('')
  if (!p.rounds.length)
    return <p className="ms-muted">还没有证据。回到原文圈句，再来标明它能支持哪一段。</p>
  return (
    <section className="ms-links">
      <h3>
        {label} · {value.length}
      </h3>
      {p.rounds.map((r, i) => {
        const l = value.find((x) => x.row === r.id),
          old = review(r, lib.entries, l),
          blocked = review(r, lib.entries)
        const n = '依据 ' + (i + 1)
        return (
          <div className="ms-linkrow" key={r.id}>
            <button
              className="ms-source"
              aria-expanded={peek === r.id}
              onClick={() => set(peek === r.id ? '' : r.id)}
            >
              <span>{i + 1}</span>
              <b>{blocked ? '检查来源' : r.family || '上游待查'}</b>
              <ChevronRight />
            </button>
            <select
              aria-label={n + '的关系'}
              value={l?.side ?? ''}
              disabled={!!blocked && !l}
              onChange={(e) => {
                const others = value.filter((x) => x.row !== r.id)
                on(
                  e.target.value
                    ? [...others, link(r, e.target.value as EvidenceLink['side'])]
                    : others,
                )
              }}
            >
              <option value="">不引用</option>
              {['支持', '部分支持', '反例', '背景'].map((side) => (
                <option key={side} disabled={!!blocked}>
                  {side}
                </option>
              ))}
            </select>
            {peek === r.id && <RangeInfo r={r} />}
            {old && (
              <div className="ms-error">
                {old}
                {l && !blocked && (
                  <button className="link" onClick={() => set(peek === r.id ? '' : r.id)}>
                    重新查看
                  </button>
                )}
                {peek === r.id && l && !blocked && (
                  <button
                    className="link"
                    onClick={() => on(value.map((x) => (x.row === r.id ? link(r, l.side) : x)))}
                  >
                    确认新版依据
                  </button>
                )}
              </div>
            )}
          </div>
        )
      })}
    </section>
  )
}

function SourceForm({ page, r, stop }: { page: PageData; r: Round; stop: () => void }) {
  const { p, put } = page,
    { lib, notice, go, edit } = useApp()
  const [form, set] = useState(citation(r)),
    [pending, busy] = useState(false)
  const index = p.rounds.indexOf(r),
    e = lookup(lib.entries, r.ref)
  const blocked = !!r.ref && !e
  const error = citationProblem(form)
  const write = (patch: Partial<Citation>) => set({ ...form, ...patch })
  const input = (k: keyof Citation, name: string, hint = '', max = 180) => (
    <Input
      label={name}
      value={form[k]}
      placeholder={hint}
      max={max}
      set={(s) => write({ [k]: s })}
    />
  )
  async function submit() {
    if (error || pending) return
    if (JSON.stringify(form) === JSON.stringify(citation(r))) {
      stop()
      return
    }
    busy(true)
    const updated = { ...r, citation: form, edition: uid() }
    if (
      await put({
        rounds: p.rounds.map((row) => (row.id === r.id ? updated : row)),
        ...(p.draft.id === r.id
          ? { draft: { ...p.draft, citation: form, edition: updated.edition } }
          : {}),
      })
    ) {
      stop()
      notice('已保存题录。引用过旧记录的段落会提示重核。' + (await reviewDiscussions()))
    }
    busy(false)
  }
  return (
    <Modal title={'核对依据 ' + (index + 1)} onClose={stop} wide>
      {blocked ? (
        <Banner tone="warn">原文已变更或受限。请回到项目重新标句。</Banner>
      ) : (
        <>
          {form.scope !== '仅题录' && <RangeInfo r={{ ...r, citation: form }} />}
          <div className="ms-two">
            {input('title', '文献题名', e?.prompt?.slice(0, 42) || '按原件填写')}
            {input('author', '作者或机构')}
            {input('year', '发表年份', '未知请留空', 12)}
            {input('page', '页码或表号', '如 表 2，第 10 页')}
            {input('sample', '披露样本数', '未披露请留空', 12)}
            <Choice
              label="可读范围"
              value={form.scope}
              menu={['原文片段', '全文', '仅摘要', '仅题录', '本人实测']}
              on={(scope) => write({ scope: scope as Citation['scope'] })}
            />
          </div>
          {input('conditions', '观察条件', '受试对象、时间、干预方式')}
          <small>未披露的样本不会补零。只有题录时不能用于正文举证。</small>
          {error && <Banner tone="bad">{error}</Banner>}
          <button className="primary" onClick={submit} disabled={pending || !!error}>
            保存题录
          </button>
        </>
      )}
      <button
        className="outline"
        onClick={async () => {
          if (await put({ focus: r.id })) go('project/' + p.id + '/resume')
        }}
      >
        回到对读位置 <ArrowUpRight />
      </button>
      {e && (
        <button
          className="link ms-danger"
          onClick={async () => {
            if (
              !confirm(
                '撤回这份原文的所有引用并归档原件？会暂停其他项目中的旧引用。个人判断和已下载文件不变。以后恢复原件也要重新选句。',
              )
            )
              return
            if (await edit(e, (old) => ({ ...old, archived: true }))) {
              stop()
              notice('已归档原件，引用关系已重核。' + (await reviewDiscussions()))
            }
          }}
        >
          撤回引用并归档原文
        </button>
      )}
    </Modal>
  )
}
export function ResearchShelf({ page }: { page: PageData }) {
  const { p, d } = page,
    { lib, go } = useApp()
  const [id, set] = useState(''),
    [text, search] = useState(''),
    [removed, simulate] = useState('')
  const selected = p.rounds.find((x) => x.id === id)
  const items = useMemo(
    () => p.rounds.map((r, i) => ({ r, i, meta: citation(r), problem: review(r, lib.entries) })),
    [p.rounds, lib.entries],
  )
  const visible = items.filter(
    ({ r, meta, problem }) =>
      !text.trim() ||
      (!problem &&
        [r.family, r.method, meta.conditions, meta.title, meta.author, meta.year]
          .join(' ')
          .toLowerCase()
          .includes(text.trim().toLowerCase())),
  )
  const effects = removed ? withoutSource(p, d, lib.entries, removed) : []
  const old = d.versions
    .map((v, i) => ({ n: i + 1, total: withoutSource(p, d, lib.entries, removed, v.draft).length }))
    .filter((x) => x.total)
  return (
    <>
      <div className="ms-spread">
        <h2>材料对照</h2>
        <button className="link" onClick={() => go('project/' + p.id)}>
          <BookMarked />
          去原文圈句
        </button>
      </div>
      <PaperStatus page={page} />
      {!items.length ? (
        <p>从对读页导入自己的文章，圈选原句，再来按作者、样本和方法比较。</p>
      ) : (
        <>
          <input
            type="search"
            aria-label="筛选依据"
            placeholder="查作者、年份、方法或条件"
            value={text}
            onChange={(e) => search(e.target.value)}
          />
          <div className="ms-matrix">
            <div className="ms-colheads">
              <b>上游 / 可读范围</b>
              <b>样本</b>
              <b>条件与方法</b>
            </div>
            {visible.map(({ r, i, meta, problem }) => (
              <button
                className="ms-study"
                key={r.id}
                onClick={() => set(r.id)}
                aria-label={'核对依据 ' + (i + 1)}
              >
                <span>
                  <b>
                    {i + 1}　{problem ? '核对来源' : r.family || '上游待查'}
                  </b>
                  <small>
                    {problem || meta.scope + ' · ' + (meta.author || '作者待补') + ' ' + meta.year}
                  </small>
                </span>
                <strong>{problem ? '—' : meta.sample || '未披露'}</strong>
                <span>
                  {problem ? '暂停引用' : meta.conditions || r.method || '待说明'}
                  <ChevronRight />
                </span>
              </button>
            ))}
            {!visible.length && <p>未找到这份材料，试试其他条件。</p>}
          </div>
          <small>点击样本回查原句。转述可能来自同一次测量，表中不自动合计。</small>
          <section className="ms-stress">
            <h3>
              <Scissors />
              如果拿走一份来源
            </h3>
            <p>暂时拿掉同一上游和同一原件的引用，观察哪些段落要补证。原文和稿件都不会改动。</p>
            <select
              aria-label="模拟拿走来源"
              value={removed}
              onChange={(e) => simulate(e.target.value)}
            >
              <option value="">选择上游来源</option>
              {items.map(({ r, i, problem }) => (
                <option value={r.id} key={r.id}>
                  {i + 1}　{problem ? '原依据已停用' : r.family || '上游待查'}
                </option>
              ))}
            </select>
            {removed && (
              <div role="status">
                {effects.map((x) => (
                  <article key={x.part.id}>
                    <b>
                      第 {x.number} 段 · {x.part.heading}
                    </b>
                    <p>
                      {x.status}
                      {x.removed ? '，统计图也需核对' : ''}
                    </p>
                    <button className="link" onClick={() => page.move('正文/' + x.part.id)}>
                      回这一段
                    </button>
                  </article>
                ))}
                {!effects.length && <p>当前草稿没有直接引用这组材料。</p>}
                {!!old.length && (
                  <small>
                    也曾引用于{' '}
                    {old.map((x) => '第 ' + x.n + ' 版（' + x.total + ' 段）').join('、')}
                  </small>
                )}
              </div>
            )}
          </section>
        </>
      )}
      {selected && <SourceForm r={selected} page={page} stop={() => set('')} />}
    </>
  )
}
