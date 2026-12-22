import { useEffect, useState } from 'react'
import { BookOpen, ChevronRight, GitCompareArrows, UsersRound } from 'lucide-react'
import { Input } from './ui.tsx'
import { nickname, type Board } from './studio-client.ts'
import type { Workshop, Offer, Pair } from './discipline-schema.ts'
import './discipline-desk.css'

type Desk = {
  b: Board
  user: string
  busy: boolean
  w: Workshop
  row: number
  read: (n: number) => void
  send: (action: string, payload?: Record<string, unknown>) => Promise<boolean>
}
function name(d: Desk, id: string) {
  const person = d.b.members.find((m) => m.user === id)
  return id === d.user ? '我' : nickname(person?.alias ?? '组员', id)
}
function splitTags(t: string) {
  const values = new Map<string, string>()
  for (const piece of t.split(/[,，、；;]/)) {
    const tag = piece.trim(),
      key = tag.normalize('NFKC').toLowerCase().replace(/\s+/gu, ' ')
    if (tag) values.set(key, tag)
  }
  return Array.from(values.values())
}
function tagsOk(t: string) {
  const all = splitTags(t)
  return t.length <= 220 && all.length > 0 && all.length <= 8 && all.every((s) => s.length <= 24)
}
const hint = '最多 8 项，用顿号分开，每项不超过 24 字。'
const share = '仅本房间现在及后续有批注权限的成员可看自述和方向。请勿填写学号、联系方式或受限内容。'

function Topic({ d, close }: { d: Desk; close: () => void }) {
  const { w, busy, send } = d
  const [question, ask] = useState(w.question),
    [needs, need] = useState(w.needs.join('、'))
  const valid = question.trim() && tagsOk(needs)
  return (
    <div className="sheet stack">
      <h3>{w.topic ? '重新定题' : '先约定共同问题'}</h3>
      <Input
        label="共同问题"
        value={question}
        set={ask}
        max={160}
        placeholder="例如，调整路标后，新同学能更快找到入口吗？"
      />
      <Input
        label="需要的能力"
        value={needs}
        set={need}
        help={hint}
        placeholder="现场计时、访谈、绘图"
        max={220}
      />
      {w.topic && (
        <small>
          换问题或改要求会清空这轮自述和已存方向，原批注和已发布分工保留。请先和组员商量。
        </small>
      )}
      <button
        className="primary"
        disabled={busy || !valid}
        onClick={async () => {
          if (w.topic && !confirm('重设后每人都要重新授权，原来的方向会移除。继续？')) return
          if (await send('frameProblem', { question, needs, topic: w.topic, accept: true })) close()
        }}
      >
        {w.topic ? '确认更换问题' : '发布共同问题'}
      </button>
      {w.topic && (
        <button className="link" onClick={close}>
          保留原问题
        </button>
      )}
    </div>
  )
}

function OfferForm({ d, me, close }: { d: Desk; me?: Offer; close: () => void }) {
  const { b, w, busy, send, user, read, row } = d
  const mine = b.notes.filter((n) => n.user === user && !n.alumni)
  const [note, pick] = useState(me?.note ?? ''),
    [major, setMajor] = useState(me?.major ?? '')
  const [skills, setSkills] = useState(me?.skills.join('、') ?? ''),
    [concept, setConcept] = useState(me?.concept ?? '')
  const [meaning, setMeaning] = useState(me?.meaning ?? ''),
    [boundary, setBoundary] = useState(me?.boundary ?? '')
  const [preview, show] = useState(false)
  const source = mine.find((n) => n.id === note)
  const valid =
    source && major.trim() && tagsOk(skills) && concept.trim() && meaning.trim() && boundary.trim()
  if (!mine.length)
    return (
      <div className="sheet stack">
        <h3>先留下一条自己的观察</h3>
        <p>
          选房间原文中的一段，写出你核过的材料、作品结果或疑问。提交后回来，自己选择哪一条用于比较。
        </p>
        <small>原批注对全室可见。个人资料库和文件不会自动加入。</small>
        <button className="outline" onClick={() => read(row)}>
          去对读写批注
        </button>
      </div>
    )
  if (preview && valid)
    return (
      <div className="sheet stack">
        <h3>本次授权给谁看</h3>
        <p>{share}</p>
        <b>
          {major} · {splitTags(skills).join('、')}
        </b>
        <p>
          第 {source.row} 段 · 我的批注「{source.text}」
        </p>
        <p>
          {concept} · {meaning}
        </p>
        <p>失效条件　{boundary}</p>
        <small>
          撤回后移除关联方向。原批注仍按房间约定保存，其他人另存的副本无法收回。
          {me ? '替换也会移除引用旧版的方向。' : ''}
        </small>
        <button
          className="primary"
          disabled={busy}
          onClick={async () => {
            if (
              await send('offerSkill', {
                topic: w.topic,
                note,
                major,
                skills,
                concept,
                meaning,
                boundary,
                accept: true,
              })
            )
              close()
          }}
        >
          确认授权本轮使用
        </button>
        <button className="link" disabled={busy} onClick={() => show(false)}>
          返回修改
        </button>
      </div>
    )
  return (
    <div className="sheet stack">
      <h3>{me ? '调整我的能力与材料' : '从我的批注选一条'}</h3>
      <label className="field">
        <span>我的材料</span>
        <select aria-label="我的材料" value={note} onChange={(e) => pick(e.target.value)}>
          <option value="">选择本人的房内批注</option>
          {mine.map((n) => (
            <option key={n.id} value={n.id}>
              第 {n.row} 段 · {n.text.slice(0, 42)}
            </option>
          ))}
        </select>
      </label>
      {source && (
        <div className="dc-evidence">
          <small>
            第 {source.row} 段 · {b.source}
          </small>
          <p>{b.lines[source.row - 1]}</p>
          <b>我的批注</b>
          <p>{source.text}</p>
        </div>
      )}
      <Input label="专业或学习方向" value={major} set={setMajor} max={36} />
      <Input label="我能做什么" value={skills} set={setSkills} max={220} help={hint} />
      <div className="dc-tags">
        {w.needs.map((tag) => (
          <button
            key={tag}
            className="outline"
            aria-pressed={splitTags(skills).includes(tag)}
            disabled={busy}
            onClick={() => {
              const choice = splitTags(skills)
              const change = choice.includes(tag)
                ? choice.filter((t) => t !== tag)
                : [...choice, tag]
              if (!change.length || tagsOk(change.join('、'))) setSkills(change.join('、'))
            }}
          >
            {tag}
          </button>
        ))}
      </div>
      <small>点选你能做的，也可自填。按标签匹配，不从专业推断能力。</small>
      <Input
        label="本领域的概念"
        value={concept}
        set={setConcept}
        max={48}
        placeholder="例如，到达率"
      />
      <Input
        label="材料如何体现它"
        value={meaning}
        set={setMeaning}
        max={180}
        placeholder="例如，每分钟从东门进入的人数"
      />
      <Input
        label="何时不再适用"
        value={boundary}
        set={setBoundary}
        max={160}
        placeholder="例如，临时开放了第二个入口"
      />
      <button className="primary" disabled={!valid || busy} onClick={() => show(true)}>
        预览我的授权
      </button>
      {me && (
        <button className="link" onClick={close}>
          取消修改
        </button>
      )}
    </div>
  )
}

function Evidence({ d, p }: { d: Desk; p: Offer }) {
  const item = d.b.notes.find((n) => n.id === p.note)!
  return (
    <article className="dc-evidence">
      <small>
        {name(d, p.user)} · {p.major}
      </small>
      <h3>{p.concept}</h3>
      <p>{p.meaning}</p>
      <p className="dc-limit">边界　{p.boundary}</p>
      <small>自选能力　{p.skills.join('、')}</small>
      <details>
        <summary>依据 · 第 {item.row} 段</summary>
        <small>{d.b.source}</small>
        <p>{d.b.lines[item.row - 1]}</p>
        <b>本人的批注</b>
        <p>{item.text}</p>
        <button className="link" onClick={() => d.read(item.row)}>
          核对第 {item.row} 段<ChevronRight />
        </button>
      </details>
    </article>
  )
}
function MyWork({ d }: { d: Desk }) {
  const me = d.w.people.find((x) => x.user === d.user)
  const [editing, edit] = useState(false)
  if (!me || editing) return <OfferForm d={d} me={me} close={() => edit(false)} />
  const note = d.b.notes.find((n) => n.id === me.note)!
  return (
    <div className="sheet stack">
      <h3>已授权本轮使用</h3>
      <Evidence d={d} p={me} />
      <p>{share}</p>
      <button className="outline" onClick={() => edit(true)}>
        修改能力与材料
      </button>
      <button
        className="link"
        disabled={d.busy}
        onClick={() => {
          if (confirm('撤回后会移除我的自述和相关方向，保留原批注和已发布任务。继续？'))
            void d.send('withdrawSkill', { id: me.id, topic: d.w.topic })
        }}
      >
        撤回我的授权
      </button>
      {!note.merged && (
        <button
          className="link"
          disabled={d.busy}
          onClick={() => {
            if (confirm('同时删除未并入的原批注，涉及它的方向也会移除。继续？'))
              void d.send('retract', { id: note.id })
          }}
        >
          撤回并删除原批注
        </button>
      )}
      <small>
        {note.merged
          ? '这条批注已按本人约定署名并入，保留到房间关闭或到期。'
          : '原批注独立于本轮授权。'}
        无法收回他人已经另存的副本。
      </small>
    </div>
  )
}

const pairKey = (p: Pick<Pair, 'left' | 'right'>) => p.left + '/' + p.right
function Describe({ d, option }: { d: Desk; option: Pair }) {
  const { w, user, b, send, busy } = d
  const left = w.people.find((p) => p.id === option.left)!,
    right = w.people.find((p) => p.id === option.right)!
  const [style, setStyle] = useState('compare'),
    [bridge, explain] = useState(''),
    [limit, cut] = useState('')
  const mine = w.paths.some(
    (p) => p.user === user && p.style === style && pairKey(p) === pairKey(option),
  )
  return (
    <>
      <small>{option.reason}</small>
      <div className="dc-sides">
        <Evidence d={d} p={left} />
        <Evidence d={d} p={right} />
      </div>
      <h3>试两个方向</h3>
      <button
        className="dc-method"
        aria-pressed={style === 'compare'}
        onClick={() => setStyle('compare')}
      >
        <b>对照机制</b>同一条件变化时，「{left.concept}」与「{right.concept}」会一起变化吗？
      </button>
      <button
        className="dc-method"
        aria-pressed={style === 'check'}
        onClick={() => setStyle('check')}
      >
        <b>相互检验</b>观察到怎样的「{right.concept}」，会让我们重新解释「{left.concept}」？
      </button>
      <div className="dc-guide">
        {style === 'compare' ? (
          <>
            <b>试着分头记录</b>
            <p>
              {name(d, left.user)}用「{left.skills[0]}」看{left.concept}，{name(d, right.user)}用「
              {right.skills[0]}」看{right.concept}。先核对两份材料的对象、时间和单位是否可比。
            </p>
          </>
        ) : (
          <>
            <b>试着找反例</b>
            <p>
              先检查「{right.boundary}」这个条件。若它成立，第一份材料的「{left.meaning}
              」还能支持原判断吗？请在同一批对象上再核一次。
            </p>
          </>
        )}
      </div>
      {mine ? (
        <small>这个方向你已经保存过，可以选另一个，或移除原方向后重写。</small>
      ) : (
        <>
          <Input label="两条依据怎样联系" value={bridge} set={explain} max={180} />
          <Input label="联系何时失效" value={limit} set={cut} max={160} />
          <small>只写这两条依据的联系。双方来源随方向保留，任一变更，旧方向就会移除。</small>
          <button
            className="primary"
            disabled={busy || !bridge.trim() || !limit.trim() || w.paths.length >= 24}
            onClick={async () => {
              if (
                await send('linkFields', {
                  topic: w.topic,
                  left: option.left,
                  right: option.right,
                  style,
                  bridge,
                  limit,
                  accept: true,
                })
              ) {
                explain('')
                cut('')
              }
            }}
          >
            保存这个方向
          </button>
        </>
      )}
      {w.paths.length >= 24 && <small>最多 24 个方向，请先一起核对旧方向。</small>}
      {w.paths
        .filter((p) => pairKey(p) === pairKey(option))
        .map((p) => (
          <div className="dc-saved" key={p.id}>
            <b>
              {name(d, p.user)} · {p.style === 'compare' ? '对照机制' : '相互检验'}
            </b>
            <p>{p.bridge}</p>
            <p className="dc-limit">失效条件　{p.limit}</p>
            {(p.user === user || b.access === 'owner') && (
              <button
                className="link"
                disabled={busy}
                onClick={() => {
                  if (confirm('移除此方向？两人的原材料不变。'))
                    void send('unlinkFields', { topic: w.topic, id: p.id })
                }}
              >
                移除方向
              </button>
            )}
          </div>
        ))}
    </>
  )
}
function Links({ d }: { d: Desk }) {
  const { w } = d
  // Another person's change can reorder suggestions while a draft is being typed.
  const [key, select] = useState(() => (w.options[0] ? pairKey(w.options[0]) : ''))
  const chosen = w.options.find((p) => pairKey(p) === key) ?? w.options[0]
  const active = chosen ? pairKey(chosen) : ''
  useEffect(() => {
    if (active !== key) select(active)
  }, [active, key])
  const offer = (id: string) => w.people.find((p) => p.id === id)!
  const title = (o: Pair) => offer(o.left).concept + ' × ' + offer(o.right).concept
  if (!chosen)
    return (
      <div className="sheet stack">
        <h3>需要两位成员先授权</h3>
        <p>
          每人从本人的房间批注里选一条材料。成员退出、改授权或撤回原批注后，涉及旧材料的方向会移除。
        </p>
      </div>
    )
  return (
    <div className="sheet stack">
      <h3>对照两份材料</h3>
      <small>优先展示不同学习方向、同段批注和能覆盖需求的组合。以下是待验证的问题。</small>
      {w.paths.length > 0 && (
        <div className="dc-tags">
          {w.options
            .filter((o) => w.paths.some((p) => pairKey(p) === pairKey(o)))
            .map((o) => (
              <button className="outline" key={pairKey(o)} onClick={() => select(pairKey(o))}>
                已存 · {title(o)}
              </button>
            ))}
        </div>
      )}
      <label className="field">
        <span>可比较的组合 · {w.options.length} 组</span>
        <select
          aria-label="选择两份材料"
          value={pairKey(chosen)}
          onChange={(e) => select(e.target.value)}
        >
          {w.options.map((o) => (
            <option key={pairKey(o)} value={pairKey(o)}>
              {title(o)} · {name(d, offer(o.left).user)} / {name(d, offer(o.right).user)}
            </option>
          ))}
        </select>
      </label>
      <Describe key={pairKey(chosen)} d={d} option={chosen} />
    </div>
  )
}
function Roles({ d }: { d: Desk }) {
  const { w, b, user, send, busy } = d
  const missing = w.roles.filter((r) => !r.users.length)
  const next = w.roles.filter((r) => !r.task)
  return (
    <div className="sheet stack">
      <h3>{missing.length ? '缺 ' + missing.length + ' 项能力' : '每项都有人自报会做'}</h3>
      {missing.length > 0 && (
        <p className="dc-limit">
          {missing.map((r) => r.skill).join('、')} · 先找同伴或补练，别根据专业指定人选。
        </p>
      )}
      <small>只按自选标签匹配，能否胜任由成员判断。认领和释放会同时更新房间的「分工」。</small>
      {next.length > 0 &&
        (b.access === 'owner' ? (
          <>
            <button
              className="outline"
              disabled={busy || !w.paths.length || b.tasks.length + next.length > 64}
              onClick={() => {
                if (
                  confirm(
                    '将未发布的能力名称作为房间任务。全室可见，不带个人自述，换问题或撤回授权后任务仍保留，新题的同名任务也需重新认领。继续？',
                  )
                )
                  void send('openRoles', { topic: w.topic, accept: true })
              }}
            >
              发布待认领分工
            </button>
            {!w.paths.length && <small>先在「找联系」保存一个有依据的方向。</small>}
            {b.tasks.length + next.length > 64 && <small>房间剩余任务名额不足，最多 64 项。</small>}
          </>
        ) : (
          <small>待发起人发布分工后，即可认领。</small>
        ))}
      {w.roles.map((r) => {
        const t = b.tasks.find((t) => t.id === r.task)
        return (
          <article key={r.skill} className="dc-role">
            <h3>{r.skill}</h3>
            <p>
              {r.users.length
                ? '自选此能力　' + r.users.map((u) => name(d, u)).join('、')
                : '暂无成员自选此能力'}
            </p>
            {r.users.map((u) => {
              const p = w.people.find((person) => person.user === u)!
              return (
                <details key={p.id}>
                  <summary>
                    核对{name(d, u)}的依据 · {p.concept}
                  </summary>
                  <Evidence d={d} p={p} />
                </details>
              )
            })}
            {t && (
              <>
                <small>
                  {!t.user && !t.done
                    ? '待认领'
                    : (t.done ? '已完成 · ' : '已认领 · ') + (t.user ? name(d, t.user) : t.alias)}
                </small>
                {!t.done && !t.user && (
                  <button
                    className="link"
                    disabled={busy}
                    onClick={() => void send('claim', { id: t.id })}
                  >
                    认领{r.skill}
                  </button>
                )}
                {!t.done && t.user && (t.user === user || b.access === 'owner') && (
                  <button
                    className="link"
                    disabled={busy}
                    onClick={() => void send('release', { id: t.id })}
                  >
                    释放{r.skill}
                  </button>
                )}
                {!t.done && t.user === user && (
                  <button
                    className="link"
                    disabled={busy}
                    onClick={() => void send('finish', { id: t.id })}
                  >
                    完成{r.skill}
                  </button>
                )}
              </>
            )}
          </article>
        )
      })}
    </div>
  )
}
export function DisciplineDesk(d: Desk) {
  const { w, b, user } = d
  const [editing, edit] = useState(false),
    [stage, to] = useState(0)
  const owner = b.access === 'owner'
  const me = w.people.find((x) => x.user === user)
  if (!w.topic || (editing && owner))
    return (
      <section className="dc-desk">
        {owner ? (
          <Topic d={d} close={() => edit(false)} />
        ) : (
          <div className="sheet stack">
            <h3>等发起人确定共同问题</h3>
            <p>先在「对读」留一条自己的观察。定题后，选择能力和愿意用于比较的材料。</p>
          </div>
        )}
      </section>
    )
  return (
    <section className="dc-desk stack">
      <header>
        <small>
          共同问题 · {w.people.length} 人授权 · {w.paths.length} 个已存方向
        </small>
        <h2>{w.question}</h2>
        <p>需要　{w.needs.join('、')}</p>
        {owner && (
          <button className="link" onClick={() => edit(true)}>
            修改问题与要求
          </button>
        )}
      </header>
      <nav aria-label="跨科协作步骤">
        {['我的材料', '找联系', '谁来做'].map((s, i) => {
          const Icon = [BookOpen, GitCompareArrows, UsersRound][i]
          return (
            <button key={s} aria-pressed={stage === i} onClick={() => to(i)}>
              <Icon />
              {s}
            </button>
          )
        })}
      </nav>
      {stage === 0 && <MyWork key={me?.id ?? ''} d={d} />}
      {stage === 1 && <Links d={d} />}
      {stage === 2 && <Roles d={d} />}
    </section>
  )
}
