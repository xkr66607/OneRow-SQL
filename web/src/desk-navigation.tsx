import { useRef, useState } from 'react'
import {
  ArrowRight,
  BookOpen,
  ChevronRight,
  Compass,
  Network,
  ScanLine,
  Clock3,
  RefreshCw,
  Plus,
  ArrowUpRight,
  Star,
  Check,
} from 'lucide-react'
import { Input, Modal, Title, useApp, usePrevent } from './ui.tsx'
import {
  activity,
  connect,
  currentTask,
  draftFor,
  editPage,
  eligible,
  evidence,
  matches,
  methods,
  neighbors,
  newPage,
  plan,
  relations,
  tracks,
  type Page,
  type Relation,
  type Track,
} from './learning-desk.ts'
import { initial, sentences, type Entry, type Library } from './model.ts'
import { lookup } from './studio.ts'

export function useTask() {
  const { lib, go, save, today } = useApp()
  function modify(e: Entry, change: (v: Page) => Page, rebind = false) {
    return save((d) => editPage(d, e, change, Date.now(), rebind))
  }
  async function open(e: Entry) {
    const path = location.hash
    if (
      (!matches(currentTask(lib, e.id)?.page ?? newPage(e), e) || (await modify(e, (x) => x))) &&
      location.hash === path
    )
      go('task/' + e.id)
  }
  function suggest(e: Entry, p: Page) {
    return plan(
      e,
      p,
      neighbors(lib, e.id).some((x) => x.outgoing && x.edge.kind === 'prior'),
      today,
    )
  }
  return { modify, open, suggest }
}

export function CreateTask({ close, goal = 'study' }: { close: () => void; goal?: Track }) {
  const { save, go, block } = useApp()
  const [title, setTitle] = useState(''),
    [material, setMaterial] = useState(''),
    [course, setCourse] = useState('')
  const [mode, setMode] = useState(goal)
  const lock = useRef(false)
  const warning = title.trim() || material.trim() || course.trim()
    ? '还没有创建任务，离开后输入的内容不会保留。放弃这次输入？'
    : ''
  usePrevent(warning)
  function leave() {
    if (lock.current || (warning && !window.confirm(warning))) return
    block('')
    close()
  }
  async function start() {
    if (lock.current || !title.trim()) return
    lock.current = true
    const e = initial(title.trim(), {
      text: material.trim(),
      course: course.trim() || '我的学习',
    })
    const ok = await save((d) =>
      editPage({ ...d, entries: [e, ...d.entries], resume: e.id }, e, (x) => ({
        ...x,
        goal: mode,
      })),
    )
    lock.current = false
    if (ok) {
      block('')
      close()
      go('task/' + e.id)
    }
  }
  return (
    <Modal title="新建学习任务" onClose={leave}>
      <TrackSelector value={mode} choose={setMode} />
      <Input
        label="这次想完成什么？"
        value={title}
        set={setTitle}
        placeholder={
          {
            study: '例如，弄懂导数的几何意义',
            skill: '例如，练好一段英文演讲',
            research: '例如，查证两份报道是否同源',
          }[mode]
        }
        max={240}
        autoFocus
      />
      <Input
        label="原文或材料（可选）"
        value={material}
        set={setMaterial}
        placeholder="粘贴一段讲义、操作要求或待核实的说法"
        max={16000}
        multi={3}
      />
      <Input label="所属课程（可选）" value={course} set={setCourse} max={48} />
      <small>
        目标和材料存入当前资料库。学法草稿、关系和反思仅保存在本设备，创建不会调用模型。
      </small>
      <button type="button" className="primary" disabled={!title.trim()} onClick={start}>
        开始学习 <ArrowRight />
      </button>
    </Modal>
  )
}

export function TrackSelector({ value, choose }: { value: Track; choose: (x: Track) => void }) {
  return (
    <div className="sw1-segments" role="group" aria-label="学习目标">
      {(Object.keys(tracks) as Track[]).map((k) => (
        <button type="button" key={k} aria-pressed={value === k} onClick={() => choose(k)}>
          {tracks[k]}
        </button>
      ))}
    </div>
  )
}
export function PlanOptions({ e, p, close }: { e: Entry; p: Page; close: () => void }) {
  const { today } = useApp()
  const { modify, suggest } = useTask()
  const [next, choose] = useState(p)
  const recommended = suggest(e, {
    ...next,
    paused: false,
    skip: '',
    chosen: null,
  })
  const apply = async (patch: Partial<Page>) => {
    if (
      await modify(e, (x) => ({
        ...x,
        goal: next.goal,
        budget: next.budget,
        ...patch,
      }))
    )
      close()
  }
  return (
    <Modal title="调整这一步" onClose={close}>
      <TrackSelector value={next.goal} choose={(goal) => choose({ ...next, goal })} />
      <div className="sw1-segments" role="group" aria-label="可以学习多久">
        {([3, 10, 25] as const).map((n) => (
          <button
            key={n}
            aria-pressed={n === next.budget}
            onClick={() => choose({ ...next, budget: n })}
          >
            {n} 分钟
          </button>
        ))}
      </div>
      {recommended && (
        <div className="sw1-suggestion">
          <small>根据目标和记录在本机推荐</small>
          <h3>
            {recommended.label} · {recommended.minutes} 分钟
          </h3>
          <p>{recommended.reason}</p>
          <button
            className="primary"
            onClick={() => apply({ paused: false, chosen: null, skip: '' })}
          >
            采用建议
          </button>
        </div>
      )}
      <h3>也可以自己选</h3>
      <div className="sw1-choice">
        {methods.map((m) => (
          <button key={m.id} onClick={() => apply({ chosen: m.id, skip: '' })}>
            <span>
              {m.name}
              {draftFor(next, m.id) && <small> · 有草稿</small>}
            </span>
            <ChevronRight size={17} />
          </button>
        ))}
      </div>
      <div className="row wrap">
        {!p.paused && (
          <button
            className="outline"
            onClick={() => apply({ chosen: null, skip: p.skip === today ? '' : today })}
          >
            {p.skip === today ? '恢复今天的建议' : '今天跳过'}
          </button>
        )}
        <button
          className="link"
          onClick={() => apply({ chosen: null, paused: !p.paused, skip: '' })}
        >
          {p.paused ? '开启本任务推荐' : '关闭本任务推荐'}
        </button>
      </div>
      <small>换法会保留原文和每一步的草稿。跳过不会改变学习评价。</small>
    </Modal>
  )
}
export function HomePlan({ task }: { task: { entry: Entry; page: Page } }) {
  const { entry: e, page: p } = task
  const { go } = useApp()
  const { suggest, open } = useTask()
  const [opts, change] = useState(false)
  const a = suggest(e, p)
  const old = !matches(p, e)
  const line = sentences(e.text)[p.segment]
  return (
    <section className="sw1-hero sw1-return">
      <div className="sw1-tag">
        <span>
          {tracks[p.goal]}　/　{e.course}
        </span>
        {a && (
          <span>
            <Clock3 size={15} /> 约 {a.minutes} 分钟
          </span>
        )}
      </div>
      <h2>
        <button className="sw1-original" title="查看原资料" onClick={() => go('item/' + e.id)}>
          {e.prompt}
          <ArrowUpRight size={16} />
        </button>
      </h2>
      {line && e.kind === 'note' && !old && a && a.action.id !== 'rebuild' && (
        <p className="sw1-ellipsis">
          S{p.segment + 1}　{line.text}
        </p>
      )}
      <p>
        {old ? (
          '原件已变更，先确认是否沿用新版本。'
        ) : a ? (
          <>
            <b>{a.label}</b>　{a.reason}
          </>
        ) : p.paused ? (
          '本任务已关闭推荐，可以按自己的方法继续。'
        ) : (
          '今天已跳过建议，任务和草稿都在。'
        )}
      </p>
      <div className="row wrap">
        <button className="primary lime" onClick={() => open(e)}>
          {old ? '核对版本' : '继续这一步'}
          <ArrowRight />
        </button>
        {!old && (
          <button className="sw1-quiet" onClick={() => change(true)}>
            <RefreshCw size={16} />
            换个学法
          </button>
        )}
      </div>
      {opts && <PlanOptions e={e} p={p} close={() => change(false)} />}
    </section>
  )
}

export function Welcome({ drag }: { drag: boolean }) {
  const { go, openFile } = useApp()
  return (
    <section className="sw1-hero sw1-welcome">
      <svg className="sw1-illustration" aria-hidden="true" viewBox="0 0 260 242" fill="none">
        <circle cx="142" cy="104" r="82" stroke="#d7f9ca" strokeDasharray="3 6" opacity=".6" />
        <path d="M8 141Q134 8 242 39Q271 65 132 129T8 141Z" stroke="#e8f4cb" opacity=".8" />
        <circle cx="135" cy="83" r="43" fill="#e7edb3" />
        <path
          d="M96 62C110 76 148 76 155 45M92 83C119 97 153 86 175 67M105 112C129 110 159 113 177 87"
          stroke="#e6ac65"
          strokeWidth="6"
          opacity=".75"
        />
        <path
          d="M73 106Q82 122 149 101T190 65"
          stroke="#ffda99"
          strokeWidth="7"
          strokeLinecap="round"
        />
        <path d="M25 195L49 142Q104 127 132 156Q159 127 211 137L237 194L135 222Z" fill="#8ccaa3" />
        <path d="M38 191L56 134Q91 129 130 158L132 210Q85 182 38 191Z" fill="#fff6d8" />
        <path d="M217 186L202 130Q165 127 130 158L132 210Q164 183 217 186Z" fill="#f2d9a4" />
        <path
          d="M61 150Q95 148 122 170M58 163Q85 160 115 178M143 166Q166 147 197 147M144 178Q165 162 186 161"
          stroke="#ad8c58"
          strokeWidth="2"
          strokeLinecap="round"
        />
        <path d="M164 203L172 178L185 174L178 199L171 197Z" fill="#d36a42" />
        <path
          d="M35 44L39 60L55 64L39 68L35 85L31 68L15 64L31 60Z M217 93L220 104L231 107L220 110L217 122L214 110L203 107L214 104Z"
          fill="#dfef90"
        />
        <circle cx="70" cy="29" r="4" fill="#ffcf84" />
        <circle cx="67" cy="127" r="5" fill="#edab61" />
      </svg>
      <span className="sw1-eyebrow">从一份材料开始</span>
      <h2>今天，想学会什么？</h2>
      <p>
        圈出卡住的地方，选一种学法。
        <br />
        试过之后，留下自己的发现。
      </p>
      <div className="row wrap">
        <button className="primary lime" onClick={() => openFile()}>
          <ScanLine />
          {drag ? '松开导入' : '拍题或导入'}
        </button>
        <button className="sw1-quiet" onClick={() => go('courses')}>
          直接找课 <ArrowUpRight size={16} />
        </button>
      </div>
    </section>
  )
}
export function RecentTasks({ lib, active }: { lib: Library; active?: string }) {
  const { open } = useTask()
  const { go, library } = useApp()
  const entries = eligible(lib),
    idx = new Map(lib.desk?.pages.map((p) => [p.id, p]))
  const ordered = entries
    .filter((e) => e.id !== active)
    .sort((a, b) => (idx.get(b.id)?.at ?? b.updated) - (idx.get(a.id)?.at ?? a.updated))
  const [more, set] = useState(false)
  if (!ordered.length) return null
  return (
    <section className="sw1-section">
      <div className="sectionhead">
        <h2>最近任务</h2>
        <button className="link" onClick={() => library()}>
          资料库 <ChevronRight />
        </button>
      </div>
      {ordered.slice(0, more ? ordered.length : 4).map((e) => (
        <button key={e.id} className="sw1-row" onClick={() => open(e)}>
          <BookOpen />
          <span>
            {e.prompt}
            <small>
              {e.course}　·　{tracks[idx.get(e.id)?.goal ?? 'study']}
            </small>
          </span>
          <ArrowUpRight />
        </button>
      ))}
      {ordered.length > 4 && (
        <button className="link" onClick={() => set(!more)}>
          {more ? '收起任务' : '显示更多任务'}
        </button>
      )}
      <button className="link" onClick={() => go('stars')}>
        查看知识关系
      </button>
    </section>
  )
}
export function TaskEntry({ e }: { e: Entry }) {
  const { lib } = useApp()
  const { open } = useTask()
  if (!currentTask(lib, e.id)) return null
  return (
    <button className="sw1-row sw1-continue" onClick={() => open(e)}>
      <Compass />
      <span>
        {lib.desk?.pages.some((x) => x.id === e.id) ? '回到学习任务' : '从这份材料开始学习'}
      </span>
      <ArrowRight />
    </button>
  )
}

// Only show a return path when the linked work still resolves in this library.
export function ReturnToTask() {
  const { lib, route, id, go } = useApp()
  const project =
    route === 'project' || route === 'manuscript'
      ? lib.projects.list.find((p) => p.id === id)
      : undefined
  let owner = project?.origin
    ? lookup(lib.entries, project.origin)?.id
    : route === 'guide'
      ? id
      : undefined
  if (['labs', 'capture', 'settings'].includes(route)) owner = currentTask(lib)?.entry.id
  if (route === 'lab') {
    const lab = lib.benches.list.find((l) => l.id === id)
    if (lab?.work.kind === 'experiment') owner = lab.work.parent?.id
  }
  if (!owner || !lib.desk?.pages.some((p) => p.id === owner) || !currentTask(lib, owner))
    return null
  return (
    <button className="link sw1-return-link" onClick={() => go('task/' + owner)}>
      <Compass size={18} />
      回到学习任务
    </button>
  )
}

const relationName = (kind: Relation['kind'], outgoing: boolean) =>
  outgoing
    ? relations[kind]
    : (
        {
          prior: '后续学习',
          example: '应用来源',
          contrast: '对照',
          citation: '被引用',
        } as const
      )[kind]
export function StarStrip({ e }: { e: Entry }) {
  const { go, lib } = useApp()
  const links = neighbors(lib, e.id)
  return (
    <section className="sw1-section">
      <div className="sectionhead">
        <h2>局部星图</h2>
        <button className="link" onClick={() => go('stars/' + e.id)}>
          查看星图 <ArrowRight />
        </button>
      </div>
      <button className="sw1-node" onClick={() => go('stars/' + e.id)}>
        <Star />
        <span>{e.prompt}</span>
      </button>
      {links.slice(0, 3).map(({ entry, edge, outgoing }) => (
        <button
          key={edge.from + edge.to + edge.kind}
          className="sw1-branch"
          onClick={() => go('stars/' + entry.id)}
        >
          <small>{relationName(edge.kind, outgoing)}</small>
          <span>{entry.prompt}</span>
        </button>
      ))}
      {!links.length && (
        <button className="sw1-branch" onClick={() => go('stars/' + e.id)}>
          <Plus />
          关联先修或另一份材料
        </button>
      )}
    </section>
  )
}

export function StarPage() {
  const { lib, go, id, save, notice } = useApp()
  const { open } = useTask()
  const [search, filter] = useState(''),
    [linking, link] = useState(false)
  const [kind, select] = useState<Relation['kind']>('prior'),
    [removed, undo] = useState<Relation>()
  const [creating, create] = useState(false)
  const current = currentTask(lib, id)
  const entries = eligible(lib)
  const choices = entries.filter(
    (e) =>
      e.id !== current?.entry.id &&
      (e.course + ' ' + e.prompt).toLowerCase().includes(search.trim().toLowerCase()),
  )
  async function update(edge: Relation, remove = false) {
    if (await save((d) => connect(d, edge, remove))) {
      undo(remove ? edge : undefined)
      link(false)
      filter('')
      notice(remove ? '关系已移除，两份原件都保留' : '关系已保存')
    }
  }
  if (!current)
    return (
      <>
        <Title title="个人知识星图" back="today" />
        <section className="sw1-empty">
          <Network size={42} />
          <h2>{id ? '这条材料暂不可用' : '从自己的第一份材料开始'}</h2>
          <p>
            {id
              ? '材料可能受限、需要复核或正在作答。请回资料库检查。'
              : '没有记录时保留未知。加入自己的任务，关联前提和应用，再回查每一步。'}
          </p>
          <div className="row wrap">
            <button className="primary" onClick={() => create(true)}>
              新建任务
            </button>
            <button className="outline" onClick={() => go('library')}>
              资料库
            </button>
            <button className="link" onClick={() => go('review')}>
              复习计划
            </button>
          </div>
          {creating && <CreateTask close={() => create(false)} />}
        </section>
      </>
    )
  const { entry: e, page: p } = current
  const neighborsOf = neighbors(lib, e.id)
  const labs = lib.benches.list.filter((x) => {
    const parent = x.work.kind === 'experiment' ? x.work.parent : undefined
    return (
      parent?.id === e.id &&
      parent.version === e.version &&
      parent.revision === (e.sourceRevision ?? 1) &&
      !parent.localOnly &&
      e.guidance?.some(
        (g) => g.id === parent.guide && (g.checked ? g.segment : -1) === parent.segment,
      )
    )
  })
  return (
    <div className="sw1-main">
      <Title title="个人知识星图" back={id ? 'task/' + e.id : 'today'}>
        <button className="outline" onClick={() => go('review')}>
          到期复习
        </button>
      </Title>
      <div className="sw1-grid">
        <div>
          <div className="sw1-graph">
            <small>
              {e.course}　·　原件 v{e.version}
            </small>
            <button className="sw1-node" onClick={() => open(e)}>
              <Star />
              <span>{e.prompt}</span>
            </button>
            {neighborsOf.map(({ entry, edge, outgoing }) => (
              <div key={edge.from + edge.to + edge.kind} className="sw1-edge">
                <button className="sw1-branch" onClick={() => go('stars/' + entry.id)}>
                  <small>{relationName(edge.kind, outgoing)}</small>
                  <span>{entry.prompt}</span>
                </button>
                <button className="link" onClick={() => update(edge, true)}>
                  移除
                </button>
              </div>
            ))}
            {!neighborsOf.length && <p>还没有关系。可以把同一概念在不同课程中的用法连起来。</p>}
            {removed && (
              <button className="link" onClick={() => update(removed)}>
                撤销移除
              </button>
            )}
            <div className="row wrap">
              <button className="primary" onClick={() => open(e)}>
                继续这一步 <ArrowRight />
              </button>
              {matches(p, e) && (
                <button
                  className="outline"
                  onClick={() => {
                    filter('')
                    link(true)
                  }}
                >
                  <Plus />
                  添加关系
                </button>
              )}
            </div>
          </div>
          <section className="sw1-section">
            <h2>依据与进度</h2>
            <p>{evidence(e, p)}</p>
            <small>来自当前资料、本人作答和练习记录。关联由你指定，未作答没有能力评分。</small>
            <button className="sw1-row" onClick={() => go('item/' + e.id)}>
              <BookOpen />
              <span>
                回查原件与作答
                <small>
                  {e.attempts.length} 次作答　·　{e.chat.length} 条辅导记录
                </small>
              </span>
              <ChevronRight />
            </button>
            {p.rounds.slice(0, 5).map((r, i) => (
              <div className="sw1-line" key={i}>
                <Check size={16} />
                {activity(r.method).name}　·　{r.help ? '借助帮助' : '本人自述'}
                　·　v{r.version}
              </div>
            ))}
            {labs.map((x) => (
              <button key={x.id} className="sw1-row" onClick={() => go('lab/' + x.id)}>
                <Network />
                <span>
                  关联实验<small>{x.title}</small>
                </span>
                <ChevronRight />
              </button>
            ))}
            {lib.projects.list
              .filter((x) => !x.archived && x.origin?.id === e.id && lookup(lib.entries, x.origin))
              .map((x) => (
                <button key={x.id} className="sw1-row" onClick={() => go('project/' + x.id)}>
                  <Network />
                  <span>{x.goal || '关联作品'}</span>
                  <ChevronRight />
                </button>
              ))}
          </section>
        </div>
        <aside className="sw1-side">
          <h2>切换材料</h2>
          <Input label="搜索课程或问题" value={search} set={filter} max={150} />
          {choices.slice(0, 40).map((x) => (
            <button key={x.id} className="sw1-row" onClick={() => go('stars/' + x.id)}>
              <span>
                {x.prompt}
                <small>{x.course}</small>
              </span>
              <ChevronRight />
            </button>
          ))}
          {choices.length > 40 && <p>显示前 40 条，请缩小搜索范围。</p>}
          <button className="link" onClick={() => create(true)}>
            <Plus />
            新建学习任务
          </button>
        </aside>
      </div>
      {linking && (
        <Modal title="添加知识关系" onClose={() => link(false)}>
          <p>为「{e.prompt}」关联另一份材料。</p>
          <div className="row wrap">
            {(Object.keys(relations) as Relation['kind'][]).map((k) => (
              <button
                className={kind === k ? 'soft' : 'outline'}
                key={k}
                aria-pressed={kind === k}
                onClick={() => select(k)}
              >
                {relations[k]}
              </button>
            ))}
          </div>
          <small>
            {
              {
                prior: '选择学习当前问题前需要先理解的内容。',
                example: '选择能用到当前知识的任务。',
                contrast: '选择要与当前内容对比的材料。',
                citation: '选择当前说法所引用的来源。',
              }[kind]
            }
          </small>
          <Input label="筛选要关联的材料" value={search} set={filter} />
          {choices.slice(0, 40).map((x) => (
            <button
              key={x.id}
              className="sw1-row"
              onClick={() => update({ from: e.id, to: x.id, kind, at: Date.now() })}
            >
              <span>
                {x.prompt}
                <small>{x.course}</small>
              </span>
              <Plus />
            </button>
          ))}
          {!choices.length && (
            <p>没有其他符合条件的资料。可以先新建一个任务，或在资料库中核对权限。</p>
          )}
        </Modal>
      )}
      {creating && <CreateTask close={() => create(false)} />}
    </div>
  )
}
