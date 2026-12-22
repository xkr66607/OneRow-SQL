import { useState } from 'react'
import { useApp, Modal } from './ui.tsx'
import { courseTerm, levels, putWork, type Work } from './trail.ts'
import { paperCredit, researchLinks, rolesFor, type PaperLink } from './paper-credit.ts'

export function PaperRecord({
  item,
  project,
  ready,
}: {
  item: PaperLink
  project: string
  ready: boolean
}) {
  const { lib, save, go, notice } = useApp()
  const [open, show] = useState(false),
    [busy, wait] = useState(false)
  const [role, choose] = useState(''),
    [help, assistance] = useState<Work['help']>()
  const [consent, agree] = useState(false)
  const matches = (row: Work) =>
    row.ref?.kind === '研究段' && row.ref.id === item.ref.id && row.ref.version === item.ref.version
  const known = lib.growth.works.find(matches)
  if (known)
    return (
      <button className="link" onClick={() => go('portfolio')}>
        {known.revoked ? '已撤回此条贡献' : '查看已记贡献'} · 第 {item.number} 段
      </button>
    )
  const term = courseTerm()
  async function record() {
    if (!ready || busy || !role || !help || !consent) return
    wait(true)
    try {
      const ok = await save((l) => {
        const p = l.projects.list.find((x) => x.id === project)
        const current =
          p &&
          researchLinks(p, l.entries).find(
            (x) => x.ref.id === item.ref.id && x.ref.version === item.ref.version,
          )
        if (!current || current.info !== item.info || l.growth.works.some(matches))
          throw Error('依据或贡献记录已变化，请先返回重核。')
        return { ...l, growth: putWork(l.growth, paperCredit(current, role, help, term)) }
      })
      if (ok) {
        show(false)
        notice('已加入成长档案。原件失效时将暂停这条贡献的展示。')
      }
    } finally {
      wait(false)
    }
  }
  return (
    <>
      <button
        className="link"
        disabled={!ready}
        onClick={() => {
          choose('')
          assistance(undefined)
          agree(false)
          show(true)
        }}
      >
        记本人贡献
      </button>
      {open && (
        <Modal
          title="研究写作 · 本人贡献"
          onClose={() => {
            if (!busy) show(false)
          }}
        >
          <strong>{item.label}</strong>
          <small>
            {term} · {item.info}。仅记录本人参与，不证明结论成立。版次按这一段上次定稿计。
          </small>
          <p>这一段里你具体做了什么？</p>
          <div className="row wrap">
            {rolesFor(item).map((v) => (
              <button
                key={v}
                className="outline"
                aria-pressed={role === v}
                onClick={() => {
                  choose(v)
                  agree(false)
                }}
              >
                {v}
              </button>
            ))}
          </div>
          <p>怎么完成这一步的？</p>
          <div className="row wrap">
            {levels
              .filter((v) => v !== '仅观摩')
              .map((v) => (
                <button
                  key={v}
                  className="outline"
                  aria-pressed={help === v}
                  onClick={() => {
                    assistance(v)
                    agree(false)
                  }}
                >
                  {v}
                </button>
              ))}
          </div>
          <small>
            仅登记上面的数字摘要、学期和本人自述。原件、题录、稿件、署名和讲稿不进入这条贡献。任何引用失效后，暂停该条展示。去成长档案可撤回或选择导出。
          </small>
          {role && help && (
            <label className="toggle">
              <input type="checkbox" checked={consent} onChange={(e) => agree(e.target.checked)} />
              确认为本人贡献 · {role} · {help}
            </label>
          )}
          <button
            className="primary"
            disabled={!role || !help || !consent || busy || !ready}
            onClick={record}
          >
            记入成长档案
          </button>
        </Modal>
      )}
    </>
  )
}
