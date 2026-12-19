import { useRef, useState } from 'react'
import {
  ArrowLeft,
  ArrowRight,
  BookOpen,
  ChevronRight,
  Waypoints,
  Layers,
  AudioLines,
  GitCompareArrows,
} from 'lucide-react'
import { useApp, Modal, Banner } from './ui.tsx'
import { sentences, location, stamp, type Entry } from './model.ts'
import {
  anchor,
  createProject,
  saveProject,
  lookup,
  referenced,
  labels,
  type Pin,
  type Project,
  type Activity,
} from './studio.ts'
import { topicBy, type Topic } from './catalog.ts'
import { useStudy } from './campus.tsx'

export const pathInfo = {
  memory: { icon: Layers, name: '帮我记住', desc: '把三个概念放进房间，或用卡片回忆。' },
  skill: { icon: AudioLines, name: '对比两次尝试', desc: '对齐两次的条件和结果，只练一个难点。' },
  research: {
    icon: GitCompareArrows,
    name: '对照原句',
    desc: '查清材料是否同源，记录支持和反例。',
  },
}
export function useProject() {
  const { go, save, lib } = useApp()
  const creating = useRef(false)
  async function add(p: Project) {
    if (creating.current) return
    creating.current = true
    const locationAtTap = window.location.hash
    try {
      const ok = await save((d) => {
        if (p.origin && !lookup(d.entries, p.origin)) throw Error('原资料已更改，请重新选择。')
        return { ...d, projects: { ...saveProject(d.projects, p), returnTo: '', backPin: null } }
      })
      if (ok && window.location.hash === locationAtTap) go('project/' + p.id)
    } finally {
      creating.current = false
    }
  }
  async function link(id: string, backPin: Pin | null = null) {
    return save((d) => ({ ...d, projects: { ...d.projects, returnTo: id, backPin } }))
  }
  return { go, add, link, book: lib.projects }
}
export function MethodPicker({
  entry,
  topic,
  before,
}: {
  entry?: Entry
  topic?: Topic
  before?: () => Promise<boolean>
}) {
  const { book, add, go } = useProject()
  const [open, show] = useState(false)
  const [i, pick] = useState(0)
  const rows = entry ? sentences(entry.text) : []
  const personal = entry && !entry.local && !entry.archived && !entry.verify
  const related = book.list.filter((p) =>
    entry ? referenced(p, entry.id) : topic && p.topic === topic.id,
  )
  async function make(kind: Activity) {
    if (before && !(await before())) return
    const p = createProject(kind, '', topic?.id, personal ? anchor(entry, i) : null)
    await add(p)
  }
  return (
    <>
      <button className="link moreways" onClick={() => show(true)}>
        <Waypoints />
        {entry ? '用这份资料继续' : topic ? '换个学法' : '开始一个项目'}
        <ChevronRight />
      </button>
      {open && (
        <Modal title="接下来想做什么？" onClose={() => show(false)}>
          {personal && (
            <>
              <small>只保留指向原件的位置。修改原文、限制使用或删除后，需要重新核对。</small>
              {rows.length > 0 && (
                <label>
                  选择原句
                  <select aria-label="选择原句" value={i} onChange={(e) => pick(+e.target.value)}>
                    {rows.map((r, j) => (
                      <option value={j} key={r.id}>
                        {r.id}　{r.text.slice(0, 40)}
                      </option>
                    ))}
                  </select>
                </label>
              )}
            </>
          )}
          {entry && !personal && (
            <Banner>这份材料受限。可创建独立的空白项目，不带入原文和附件。</Banner>
          )}
          {entry && <small>打开项目前会先把当前笔记保存到这条疑问。</small>}
          {(Object.keys(pathInfo) as Activity[]).map((k) => {
            const item = pathInfo[k]
            return (
              <button key={k} className="queueitem" onClick={() => make(k)}>
                <item.icon />
                <span>
                  <b>{item.name}</b>
                  <small>{item.desc}</small>
                </span>
                <ArrowRight />
              </button>
            )
          })}
          {related.map((p) => (
            <button
              className="queueitem"
              key={p.id}
              onClick={async () => {
                if (!before || (await before())) go('project/' + p.id)
              }}
            >
              <span>
                <b>继续 · {labels[p.kind]}</b>
                <small>{stamp(p.updated)}</small>
              </span>
              <ArrowRight />
            </button>
          ))}
        </Modal>
      )}
    </>
  )
}
export function ProjectLink() {
  const { go, lib } = useApp()
  const active = lib.projects.list.find((p) => !p.archived)
  return (
    <section className="study-paths">
      <div className="sectionhead">
        <h2>学习项目</h2>
        <button className="link" onClick={() => go('projects')}>
          全部 <ChevronRight />
        </button>
      </div>
      {active ? (
        <button className="queueitem" onClick={() => go('project/' + active.id)}>
          <Waypoints />
          <span>
            <b>继续 · {labels[active.kind]}</b>
            <small>{stamp(active.updated)} · 只在本机</small>
          </span>
          <ArrowRight />
        </button>
      ) : (
        <button className="queueitem" onClick={() => go('projects')}>
          <Waypoints />
          <span>
            <b>试试其他学法</b>
            <small>空间回忆、两次尝试、对照证据</small>
          </span>
          <ArrowRight />
        </button>
      )}
    </section>
  )
}
export function ReturnPoint() {
  const { route, id, lib } = useApp()
  const { go, book, link } = useProject()
  const { enter } = useStudy()
  if (
    !book.returnTo ||
    !['learn', 'course', 'solve', 'result', 'item', 'projects', 'today', 'history'].includes(route)
  )
    return null
  const p = book.list.find((x) => x.id === book.returnTo)
  if (!p) return null
  const pin = book.backPin ?? p.origin
  const e = lookup(lib.entries, pin)
  const t = topicBy(p.topic)
  return (
    <div className="returnpoint">
      <button
        className="link"
        onClick={async () => {
          if (await link('')) go('project/' + p.id + (p.kind === 'research' ? '/resume' : ''))
        }}
      >
        <ArrowLeft />
        回到{labels[p.kind]}
      </button>
      {e && !(route === 'item' && id === e.id) && (
        <button
          className="link"
          onClick={async () => {
            if (await link(p.id, pin)) go('item/' + e.id)
          }}
        >
          <BookOpen />
          回到原句 · {location(e)}
        </button>
      )}
      {!e && pin && <small>原件已更改、删除或受限，独立记录保留。</small>}
      {!pin && t && route !== 'learn' && (
        <button className="link" onClick={() => enter(t)}>
          回到原课
        </button>
      )}
      <button className="link" onClick={() => link('')}>
        收起
      </button>
    </div>
  )
}
