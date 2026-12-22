import { useMemo, useState } from 'react'
import { Modal, useApp } from './ui.tsx'
import { type Project, type Rehearsal, lookup } from './studio.ts'
import { sources, putWork, type Work, type Link, type Growth } from './trail.ts'
import {
  practiceFacts,
  practiceSummary,
  practiceWork,
  editablePractice,
  ownPractice,
  practicePair,
} from './practice-record.ts'

function priorWork(g: Growth, id: string) {
  return g.works.find((x) => x.ref?.id === id && x.ref.kind === '项目')
}
export function PracticeRecord({
  project: p,
  view: r,
  blocked,
  retain,
}: {
  project: Project
  view: Rehearsal
  blocked: boolean
  retain: () => void
}) {
  const { lib, go, notice } = useApp()
  const [preview, show] = useState<Link>()
  const current = lib.projects.list.find((x) => x.id === p.id)
  if (!current || current.archived || current.needsCheck) return null
  const previous = priorWork(lib.growth, p.id)
  const archive = (
    <button className="link" onClick={() => go('portfolio')}>
      查看成长档案
    </button>
  )
  const pair = practicePair(current)
  const selected = current.rounds[pair.first]?.id === r.a && current.rounds[pair.last]?.id === r.b
  const own = [r.a, r.b].every((id) => {
    const ref = current.rounds.find((x) => x.id === id)?.ref
    return !!ref && !lib.blocked.includes(ref.id) && ownPractice(lookup(lib.entries, ref))
  })
  if (!own)
    return <small>仅在这里新录的两版个人练习可存档。课堂录音、外部材料和受限原件不能替代。</small>
  if (!selected)
    return (
      <div className="stack">
        <small>
          这组对照还未保留。先保存版本和回听位置，下次可继续练。
          {blocked ? '请先保存当前尝试。' : ''}
        </small>
        <button className="outline" disabled={blocked} onClick={retain}>
          保留这组对照
        </button>
      </div>
    )
  const facts = practiceFacts(current, lib)
  if (!facts) return <small>请用本人两次不同的有效录音，再记录到成长档案。</small>
  const linked = previous?.ref?.version === String(current.updated)
  const protectedWork = previous && !editablePractice(previous)
  function start() {
    const link = sources(lib).find((x) => x.ref.kind === '项目' && x.ref.id === p.id)
    if (!link?.practice) return notice('请先核对练习使用的全部录音、材料和权限。')
    show(link)
  }
  return (
    <div className="stack">
      <strong>我的两版练习</strong>
      <small>{practiceSummary(facts)}</small>
      {previous?.revoked ? (
        <small>已撤回展示。是否恢复请到成长档案核对。</small>
      ) : protectedWork ? (
        <small>这份练习已另行记入档案，保留你写的内容。请在档案中核对。</small>
      ) : linked ? (
        <small>这组练习已在档案中，按自评保存。</small>
      ) : (
        <>
          {previous && <small>练习有更新。旧证明需重新核对，同一条记录不会重复计入。</small>}
          <button className="outline" onClick={start} disabled={blocked}>
            {previous ? '重新核对档案记录' : '记录这两版到档案'}
          </button>
        </>
      )}
      {previous && archive}
      {preview && preview.ref.version === String(current.updated) && (
        <PracticePreview link={preview} old={previous} close={() => show(undefined)} />
      )}
    </div>
  )
}

function PracticePreview({ link, old, close }: { link: Link; old?: Work; close: () => void }) {
  const { save, notice } = useApp()
  const [help, choose] = useState<Work['help'] | ''>('')
  const [agree, check] = useState(false)
  const [busy, wait] = useState(false)
  const [issue, warn] = useState('')
  const f = link.practice!
  const modes = (['独立完成', '有提示', '借助 AI', '同伴协作'] as const).filter(
    (x) => x !== '独立完成' || !f.aided,
  )
  const entry = useMemo(() => help && practiceWork(link, old, help), [link, old, help])
  async function commit() {
    if (!agree || !entry || busy) return
    wait(true)
    const ok = await save((d) => {
      const last = priorWork(d.growth, link.ref.id)
      if (
        last?.id !== old?.id ||
        last?.updated !== old?.updated ||
        last?.revoked ||
        !sources(d).some(
          (x) =>
            x.practice &&
            x.ref.kind === '项目' &&
            x.ref.id === link.ref.id &&
            x.ref.version === link.ref.version &&
            JSON.stringify(x.practice) === JSON.stringify(f),
        )
      )
        throw Error('练习或档案已更新，请重新核对。')
      return { ...d, growth: putWork(d.growth, entry) }
    })
    if (ok) {
      close()
      notice('已保存这份个人练习。可在成长档案中核对、撤回或预览公开范围。')
    } else {
      warn('保存失败。请返回练习核对版本和权限。')
      wait(false)
    }
  }
  return (
    <Modal
      title="核对本人练习"
      onClose={() => {
        if (!busy) close()
      }}
    >
      <div className="stack">
        <p>{practiceSummary(f)}</p>
        <small>
          只保存本人的练习摘要和本机关联。不会自动带入视频、字幕、录音、项目名和自评原文。对外使用请在档案中另行选择并确认公开范围。
        </small>
        {old && <small>确认后将使用下方内容更新旧记录，原项目仍保留每一版。</small>}
        {f.aided && <small>至少一版借助了提示。请记录实际帮助程度。</small>}
        <label className="field">
          这两版的参与方式
          <select
            aria-label="这两版的参与方式"
            value={help}
            onChange={(e) => {
              choose(e.target.value as Work['help'] | '')
              check(false)
            }}
          >
            <option value="">请选择</option>
            {modes.map((x) => (
              <option key={x}>{x}</option>
            ))}
          </select>
        </label>
        {entry && (
          <>
            <p>
              {entry.title} · {entry.term} · {entry.skill}
            </p>
            <small>{entry.role} 参与方式记录本人分工，不能代替能力复测。</small>
            <label className="check">
              <input type="checkbox" checked={agree} onChange={(e) => check(e.target.checked)} />
              两版都是我的录音，我有权保留这份练习摘要
            </label>
          </>
        )}
        {issue && <small role="alert">{issue}</small>}
        <button className="primary" disabled={!entry || !agree || busy} onClick={commit}>
          {old ? '确认更新同一份档案' : '确认记入个人档案'}
        </button>
        <button className="link" disabled={busy} onClick={close}>
          返回练习
        </button>
      </div>
    </Modal>
  )
}
