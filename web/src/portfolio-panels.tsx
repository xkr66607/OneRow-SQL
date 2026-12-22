import { useState } from 'react'
import { Banner, Input, Modal } from './ui.tsx'
import { inspect, type Work, type Link, type Growth } from './trail.ts'
import {
  publicRoles,
  publicText,
  retireImported,
  withdrawalCode,
  lanes,
} from './portfolio-tools.ts'
import './portfolio.css'

export function Involvement({
  kinds,
  lane,
  select,
}: {
  kinds: string[]
  lane: string
  select: (name: string) => void
}) {
  if (!kinds.length) return null
  return (
    <div className="folio-lanes" aria-label="按参与方式筛选">
      {lanes.map((name) => {
        const n = kinds.filter((x) => x === name).length
        if (!n && lane !== name) return null
        return (
          <button
            key={name}
            type="button"
            aria-pressed={name === lane}
            onClick={() => select(lane === name ? '' : name)}
          >
            {name} <b>{n}</b>
          </button>
        )
      })}
    </div>
  )
}

export function PublicCards({
  rows,
  links,
  close,
  save,
}: {
  rows: Work[]
  links: Link[]
  close: () => void
  save: (roles: Record<string, string>) => void
}) {
  const [chosen, pick] = useState<Record<string, string>>({})
  const [agree, check] = useState(false)
  return (
    <Modal wide title="公开版 · 只保留本人参与" onClose={close}>
      <p>
        可逐项选出愿意公开的分工。下方正文不带原题、署名、原文、标题、日期或手填说明。不会改写私人档案。
      </p>
      {rows.map((w, i) => {
        const link = inspect(w, links).link
        const options = publicRoles(link)
        return (
          <label className="field" key={w.id}>
            作品 {i + 1} · {link?.ref.kind || '线下证明'} · {w.help}
            <select
              aria-label={'公开分工 ' + (i + 1)}
              value={chosen[w.id] ?? options[0]}
              onChange={(e) => {
                pick({ ...chosen, [w.id]: e.target.value })
                check(false)
              }}
            >
              {options.map((r) => (
                <option key={r}>{r}</option>
              ))}
            </select>
          </label>
        )
      })}
      <pre className="proof-text">{publicText(rows, links, chosen)}</pre>
      <label className="check">
        <input type="checkbox" checked={agree} onChange={(e) => check(e.target.checked)} />
        已核对本人分工与公开范围，知晓文件下载后无法远程收回
      </label>
      <button className="primary" disabled={!agree} onClick={() => save(chosen)}>
        导出公开版文字
      </button>
    </Modal>
  )
}

export function RecallCopy({
  work,
  close,
  change,
}: {
  work: Work
  close: () => void
  change: (fn: (g: Growth) => Growth) => Promise<boolean>
}) {
  const [code, set] = useState('')
  const [agree, check] = useState(false)
  const [warning, warn] = useState('')
  const [busy, wait] = useState(false)
  async function apply() {
    if (busy || !agree) return
    wait(true)
    try {
      const remove = await retireImported(work, code, agree)
      if (!remove) {
        warn('核对码与本条来源、署名或版本不符，已保留原记录。')
        return
      }
      if (await change(remove)) close()
      else warn('档案已变化。请返回核对导入副本。')
    } catch {
      warn('无法完成核对，已保留原记录。')
    } finally {
      wait(false)
    }
  }
  return (
    <Modal title="核对一条撤回请求" onClose={close}>
      <p>
        {work.term} · {work.title} · {work.by || '未署名'}
      </p>
      <p>
        只处理本机这份未核对的导入副本。确认后将移除它，同编号旧文件不能再次导入。核对码只能匹配记录，无法证明发件人身份。
      </p>
      <Input
        label="原作者提供的撤回核对码"
        value={code}
        set={(v) => {
          set(v)
          check(false)
          warn('')
        }}
        max={60}
      />
      <label className="check">
        <input type="checkbox" checked={agree} onChange={(e) => check(e.target.checked)} />
        我已向原作者核实，同意移除本机这份导入副本
      </label>
      {warning && <Banner tone="warn">{warning}</Banner>}
      <button className="primary" disabled={busy || !agree || !code.trim()} onClick={apply}>
        核对并移除这份副本
      </button>
    </Modal>
  )
}

export function NotifyWithdrawal({ work, close }: { work: Work; close: () => void }) {
  const [code, set] = useState('')
  return (
    <Modal title="向持有旧档案的人说明撤回" onClose={close}>
      <p>
        通过你们认识的联系方式单独转交核对码。接收人需在对应的未核对导入记录选择“核对撤回”。这里只辅助比对，不会联系他人或收回已下载文件。
      </p>
      {code ? (
        <p className="folio-code">{code}</p>
      ) : (
        <button
          className="outline"
          onClick={() =>
            withdrawalCode(work)
              .then(set)
              .catch(() => set('本环境无法生成。请联系接收者自行删除对应记录。'))
          }
        >
          生成本条核对码
        </button>
      )}
    </Modal>
  )
}
