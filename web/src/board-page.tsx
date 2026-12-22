import { useEffect, useState, useRef, useCallback } from 'react'
import { ChevronRight, RefreshCw, Copy, UsersRound, FileCheck2 } from 'lucide-react'
import { useApp, Banner, Input, usePrevent } from './ui.tsx'
import {
  request,
  board,
  acknowledgement,
  launched,
  roleName,
  types,
  nickname,
  conclusions,
  StudioError,
  type Board,
  type Note,
} from './studio-client.ts'
import type { Seat } from './studio.tsx'
import { ReportButton, CaseHistory, RoomActions } from './room-safety.tsx'
import { DisciplineDesk } from './discipline-desk.tsx'
import { MyContribution } from './my-contribution-panel.tsx'
import { QuestionAttempt, QuestionPartners } from './nearby-question.tsx'
import type { z } from 'zod'

type Mutate = (action: string, payload?: Record<string, unknown>) => Promise<boolean>
type Desk = { b: Board; user: string; send: Mutate; busy: boolean }
const date = (n: number) => new Date(n).toLocaleString('zh-CN', { hour12: false })
function Members({
  b,
  send,
  busy,
  user,
  invite,
  s,
}: Desk & { invite: () => void; s: z.infer<typeof launched> | null }) {
  const owner = b.access === 'owner'
  const transfer = b.offer
  const target = b.members.find((m) => m.user === transfer?.user)
  return (
    <div className="studio-columns">
      <section className="sheet stack">
        <h2>谁能看，谁能写</h2>
        {transfer && target && (owner || target.user === user) && (
          <div className="studio-invite stack">
            <b>
              {owner ? '等 ' + nickname(target.alias, target.user) + ' 接管' : '邀请你接管本组项目'}
            </b>
            <small>
              仅移交本房间。保留原文、分工、批注和到期日，旧邀请码全部失效。原发起人保留批注权限，个人资料不移交。
              {date(transfer.expires)} 前有效。
            </small>
            <div className="row wrap">
              {!owner && (
                <button
                  className="primary"
                  disabled={busy}
                  onClick={() => {
                    if (
                      confirm('接管「' + b.title + '」？你将负责成员管理、分工、合并与关闭房间。')
                    )
                      void send('acceptTransfer', { transfer: transfer.id })
                  }}
                >
                  确认接管
                </button>
              )}
              <button
                className="outline"
                disabled={busy}
                onClick={() => void send('cancelTransfer', { transfer: transfer.id })}
              >
                {owner ? '撤销移交' : '婉拒移交'}
              </button>
            </div>
          </div>
        )}
        {b.members.map((m) => (
          <div className="studio-item" key={m.user}>
            <div>
              <b>{nickname(m.alias, m.user)}</b>
              <small>
                {roleName(m.access, b.discussionOnly)} {m.user === user ? ' · 我' : ''}
              </small>
            </div>
            <RoomActions member={m} b={b} send={send} busy={busy} user={user} />
            {owner &&
              !transfer &&
              !b.safety?.muted.includes(m.user) &&
              b.mode === 'room' &&
              !b.discussionOnly &&
              m.access === 'edit' && (
                <button
                  className="link"
                  disabled={busy}
                  onClick={() => {
                    if (
                      confirm(
                        '把「' +
                          b.title +
                          '」移交给 ' +
                          nickname(m.alias, m.user) +
                          '？对方须在 24 小时内且房间到期前接管。届时旧邀请作废，你仅能批注和认领，不能再关闭房间。个人资料不随项目移交。',
                      )
                    )
                      void send('offerTransfer', { user: m.user })
                  }}
                >
                  移交项目
                </button>
              )}
            {owner && m.user !== user && (
              <button
                className="link studio-danger"
                disabled={busy}
                onClick={() => {
                  if (
                    confirm(
                      '移除 ' +
                        nickname(m.alias, m.user) +
                        ' 并作废未用邀请？会撤回未合并批注、释放未完成任务。',
                    )
                  )
                    void send('kick', { user: m.user })
                }}
              >
                移出成员
              </button>
            )}
          </div>
        ))}
        {b.discussionOnly ? (
          <small>
            成员只能看这一段和评议批注，不开放其他资料、下载、分工、合并或移交。退出或被移除后撤回本人批注，无法收回已留存的副本。
          </small>
        ) : (
          <>
            <p>
              成员可阅读全部共读段落与小组批注。仅发起人能邀请、分工和合并。不开放
              AI、房间内容下载或私人资料访问。可写成员可在共同稿导出本人的参与统计和另写的说明。
            </p>
            <small>
              退出或被移除后，已授权合并的署名内容和完成的任务保留到房间关闭。未合并批注会撤回，未完成任务重新开放。无法收回别人已留存的副本。
            </small>
          </>
        )}
        <button
          className="outline studio-danger"
          disabled={busy}
          onClick={() => {
            if (
              confirm(
                owner
                  ? '永久关闭房间？将清除正文、批注、全部任务与邀请，其他成员也无法访问。'
                  : b.discussionOnly
                    ? '退出并撤回我的评议批注？'
                    : '退出并撤回未合并批注？仍会保留已并入的成果与已完成任务。',
              )
            )
              void send(owner ? 'close' : 'leave')
          }}
        >
          {owner ? '关闭并删除房间' : '退出房间'}
        </button>
      </section>
      {owner && (
        <section className="sheet stack">
          <h2>双方确认后开放</h2>
          {s && b.invites.some((v) => v.id === s.invite) && (
            <div className="studio-draft stack">
              <span>一次性邀请码 · {roleName(s.access, b.discussionOnly)}</span>
              <code className="studio-code">{s.code}</code>
              <button
                className="link"
                onClick={() => navigator.clipboard?.writeText(s.code).catch(() => null)}
              >
                <Copy />
                复制邀请码
              </button>
              <small>
                {date(s.expires)} 前有效。代码不含正文。请私下交给指定同学，再当面核对账号尾标。
              </small>
            </div>
          )}
          <button className="primary" disabled={busy} onClick={invite}>
            生成短时邀请码
          </button>
          {b.invites.map((v) => (
            <article className="studio-invite stack" key={v.id}>
              <b>
                {v.user ? nickname(v.alias, v.user) + ' 申请加入' : '待接收 · ' + v.id.slice(0, 8)}
              </b>
              <small>
                {roleName(v.access, b.discussionOnly)} · {date(v.expires)} 截止
              </small>
              {v.user && (
                <button
                  className="outline"
                  disabled={busy}
                  onClick={() => {
                    if (
                      confirm(
                        '已当面确认 ' +
                          nickname(v.alias, v.user) +
                          '？将开放 ' +
                          b.lines.length +
                          ' 段原文和组内批注。权限为' +
                          roleName(v.access, b.discussionOnly) +
                          '。',
                      )
                    )
                      void send('admit', { invite: v.id, user: v.user, access: v.access })
                  }}
                >
                  确认加入
                </button>
              )}
              <button
                className="link"
                disabled={busy}
                onClick={() => send('cancel', { invite: v.id })}
              >
                作废邀请
              </button>
            </article>
          ))}
        </section>
      )}
    </div>
  )
}
function Contributions({ b, open }: { b: Board; open: (n: number) => void }) {
  const { rows, missing, contrast, unfinished } = conclusions(b)
  return (
    <div className="studio-columns">
      <section className="sheet stack">
        <h2>共同稿 · {rows.length} 条</h2>
        <small>仅合并同段、同类型且文字相同的观点。署名保留，少数意见单列。</small>
        {rows.map(({ sample: n, authors }) => (
          <article className="studio-invite stack" key={n.id}>
            <button className="link" onClick={() => open(n.row)}>
              回到原文 §{n.row}
              <ChevronRight />
            </button>
            <h3>{types[n.kind]}</h3>
            <p>{n.text}</p>
            <small>
              {authors.length > 1 ? '共同提出' : '单独提出'} · {authors.join('、')}
            </small>
          </article>
        ))}
        {!rows.length && <p>在段落旁写批注并允许留存，发起人逐条选入。</p>}
      </section>
      <section className="sheet stack">
        <h2>交付前再看</h2>
        <p>没有合并意见的段落　{missing.join('、') || '无'}</p>
        <p>同时标有支持与局限的段落　{contrast.join('、') || '无'}</p>
        <p>
          未完成分工　{unfinished.length} / {b.tasks.length}
        </p>
        {b.tasks.map((t) => (
          <small key={t.id}>
            {t.done ? '已完成' : '待办'} · {t.text} ·{' '}
            {t.alias ? nickname(t.alias, t.user) : '待认领'}
          </small>
        ))}
        <Banner>
          这份共同稿只在在线房间内展示，关闭或到期后不再提供。分工状态由成员自己确认。
        </Banner>
      </section>
    </div>
  )
}
function Notes({
  b,
  user,
  send,
  busy,
  row,
  reply,
}: { row: number; reply: (s: string) => void } & Desk) {
  const group = b.notes.filter((n) => n.row === row)
  return (
    <>
      {group.map((n) => {
        const parent = group.find((x) => x.id === n.parent)
        return (
          <article className="studio-invite stack" key={n.id}>
            <div className="spread">
              <b>{types[n.kind]}</b>
              <small>
                {nickname(n.alias, n.user)}
                {n.alumni ? ' · 已退出' : ''}
              </small>
            </div>
            {parent && (
              <small>
                回应 {parent.alias} · {parent.text.slice(0, 60)}
              </small>
            )}
            <p>{n.text}</p>
            <small>
              {n.merged
                ? '已并入 · 署名留存'
                : n.keep
                  ? '允许并入，尚未合并'
                  : '仅讨论，离开时撤回'}
            </small>
            <div className="row wrap">
              {b.access !== 'read' && !b.safety?.muted.includes(user) && !b.safety?.heldRows.includes(row) && (
                <button className="link" disabled={busy} onClick={() => reply(n.id)}>
                  回复
                </button>
              )}
              {b.access === 'owner' && n.keep && !n.merged && (
                <button
                  className="link"
                  disabled={busy}
                  onClick={() => send('merge', { id: n.id })}
                >
                  署名并入
                </button>
              )}
              <ReportButton b={b} user={user} send={send} busy={busy} row={row} note={n} />
              {!n.merged && (n.user === user || b.access === 'owner') && (
                <button
                  className="link"
                  disabled={busy}
                  onClick={() => {
                    if (confirm('撤回这条未合并的批注？')) void send('retract', { id: n.id })
                  }}
                >
                  撤回批注
                </button>
              )}
            </div>
          </article>
        )
      })}
    </>
  )
}

export default function BoardPage({ seat, id }: { seat: Seat; id: string }) {
  const { s, fail } = seat
  const { go, block, notice } = useApp()
  const [b, set] = useState<Board | null>(null),
    [hidden, cover] = useState(document.hidden)
  const [tab, show] = useState(0),
    [access, role] = useState('read'),
    [ticket, issue] = useState<z.infer<typeof launched> | null>(null)
  const [pending, wait] = useState(false),
    [error, say] = useState('')
  const [row, select] = useState(1),
    [kind, mode] = useState<Note['kind']>('support'),
    [text, write] = useState(''),
    [keep, allow] = useState(false)
  const [task, name] = useState(''),
    [parent, reply] = useState(''),
    [why, limit] = useState('')
  const seq = useRef(0),
    sending = useRef(false),
    last = useRef(0)
  const marker = useRef<HTMLDivElement>(null)
  const noteKey = useRef(crypto.randomUUID()),
    taskKey = useRef(crypto.randomUUID())
  usePrevent(text || task || why ? '当前批注或分工尚未提交，离开将丢失输入。' : '')
  const refresh = useCallback(async () => {
    if (sending.current || document.hidden) return
    const n = ++seq.current
    try {
      const r = await request(s, 'room', { room: id }, board)
      if (n !== seq.current || document.hidden) return
      set(r)
      last.current = Date.now()
      say('')
    } catch (e) {
      if (n !== seq.current) return
      set(null)
      say((e as Error).message)
      if (e instanceof StudioError && e.code === 401) fail(e)
    }
  }, [id, s, fail])
  useEffect(() => {
    function check() {
      if (document.hidden) {
        seq.current++
        cover(true)
        set(null)
        issue(null)
      } else {
        cover(false)
        void refresh()
      }
    }
    check()
    function offline() {
      seq.current++
      set(null)
      issue(null)
      say('已离线，暂停展示共读内容。重新连接后再检查权限。')
    }
    document.addEventListener('visibilitychange', check)
    window.addEventListener('offline', offline)
    window.addEventListener('online', check)
    const t = setInterval(() => {
      if (Date.now() - last.current > 12500) {
        set(null)
        issue(null)
      }
      if (!document.hidden) void refresh()
    }, 4300)
    return () => {
      seq.current++
      clearInterval(t)
      document.removeEventListener('visibilitychange', check)
      window.removeEventListener('offline', offline)
      window.removeEventListener('online', check)
    }
  }, [refresh])
  useEffect(() => {
    if (ticket && !b?.invites.some((v) => v.id === ticket.invite)) issue(null)
  }, [b, ticket])
  useEffect(() => {
    if (!b) return
    const t = setTimeout(
      () => {
        set(null)
        issue(null)
        void refresh()
      },
      Math.max(0, Math.min(2000000000, b.expires - Date.now())),
    )
    return () => clearTimeout(t)
  }, [b, refresh])
  async function send(action: string, fields: Record<string, unknown> = {}) {
    if (!b || sending.current || document.hidden) return false
    sending.current = true
    wait(true)
    say('')
    const n = ++seq.current
    const payload = { ...fields, room: b.id, rev: b.rev }
    try {
      if (action === 'invite' || action === 'cancel') {
        const v = action === 'invite' ? await request(s, action, payload, launched) : null
        if (!v) await request(s, action, payload, acknowledgement)
        const r = await request(s, 'room', { room: id }, board)
        if (n === seq.current) {
          issue(v)
          set(r)
        }
      } else if (action === 'leave' || action === 'close') {
        await request(s, action, payload, acknowledgement)
        if (n === seq.current) {
          block('')
          set(null)
          go('studio')
        }
      } else {
        const r = await request(s, action, payload, board)
        if (n === seq.current) set(r)
      }
      last.current = Date.now()
      return n === seq.current
    } catch (e) {
      if (n !== seq.current) return false
      if (e instanceof StudioError && e.code === 401) fail(e)
      if (e instanceof StudioError && [0, 401, 403].includes(e.code)) {
        set(null)
        issue(null)
      } else notice((e as Error).message)
      say((e as Error).message)
      return false
    } finally {
      wait(false)
      sending.current = false
    }
  }
  function pick(n: number) {
    if (n !== row && (text || why) && !confirm('更换段落会清空这条未提交的批注。继续？')) return
    if (n !== row) {
      write('')
      limit('')
      reply('')
      allow(false)
      noteKey.current = crypto.randomUUID()
    }
    select(n)
    show(0)
    requestAnimationFrame(() => marker.current?.scrollIntoView({ block: 'start' }))
  }
  if (!b || hidden)
    return (
      <div className="sheet stack">
        <p>{error || '核对在线阅读权限…'}</p>
        <button className="outline" onClick={refresh}>
          重新核对
        </button>
        <button className="link" onClick={() => go('studio')}>
          返回共读室
        </button>
      </div>
    )
  const owner = b.access === 'owner',
    writer = b.access !== 'read',
    card = b.mode === 'card'
  const tabs = card
    ? (b.nearby ? [owner ? '发送内容' : '独立作答', owner ? '当面核对' : '接收与退出'] : ['只看题面', '成员与邀请'])
    : b.discussionOnly
      ? ['单段评议', '成员与邀请']
      : ['对读', '成员与邀请', '分工', '共同稿', ...(b.workshop ? ['跨科协作'] : [])]
  const desk = { b, user: s.user, send, busy: pending }
  const parentNote = b.notes.find((x) => x.id === parent)
  return (
    <>
      <div className="studio-banner">
        <div>
          <small>
            {roleName(b.access, b.discussionOnly)} · {date(b.expires)} 到期
          </small>
          <h2>{b.title}</h2>
          <p>
            {b.discussionOnly ? '仅限确认的这一段 · 不开放原件或整稿' : b.source + ' · 固定版本'}
          </p>
        </div>
        <button className="link" onClick={refresh}>
          <RefreshCw />
          刷新房间
        </button>
      </div>
      {error && <Banner tone="warn">{error}</Banner>}
      <div className="studio-tabs">
        {tabs.map((t, i) => (
          <button key={t} aria-pressed={i === tab} onClick={() => show(i)}>
            {i === 1 && <UsersRound />}
            {t}
            {i === 1 &&
              (b.offer?.user === s.user
                ? ' · 待接管'
                : b.invites.some((v) => v.user)
                  ? ' · 待核对'
                  : '')}
          </button>
        ))}
      </div>
      <CaseHistory {...desk} />
      {tab === 0 &&
        (b.nearby ? (
          <QuestionAttempt key={id} b={b} invite={() => show(1)} />
        ) : card ? (
          <div className="sheet stack">
            <small>本次只收到了题面。</small>
            <blockquote className="studio-quote">{b.lines[0]}</blockquote>
          </div>
        ) : (
          <div className="studio-columns">
            <article className="studio-reading sheet">
              <h2>{b.discussionOnly ? '待评原段' : '原文 · ' + b.lines.length + ' 段'}</h2>
              {b.discussionOnly ? (
                <blockquote className="studio-quote">{b.lines[0]}</blockquote>
              ) : (
                b.lines.map((v, i) => (
                  <button
                    className="studio-line"
                    key={i}
                    aria-pressed={row === i + 1}
                    onClick={() => pick(i + 1)}
                  >
                    <small>§{i + 1}</small>
                    <span>{v}</span>
                  </button>
                ))
              )}
            </article>
            <div className="stack studio-margin" ref={marker}>
              <h2>{b.discussionOnly ? '给作者的批注' : '§' + row + ' 的批注'}</h2>
              {!b.discussionOnly && (
                <blockquote className="studio-quote">{b.lines[row - 1]}</blockquote>
              )}
              <ReportButton key={row} {...desk} row={row} />
              {b.safety?.heldRows.includes(row) ? (
                <Banner tone="warn">本段已暂停展示和互动。可在其他段落继续学习。</Banner>
              ) : b.safety?.muted.includes(s.user) ? (
                <Banner tone="warn">你在本组已被禁言，仍可阅读或退出。</Banner>
              ) : writer && (
                <div className="sheet stack">
                  <div className="studio-tabs">
                    {(Object.keys(types) as Note['kind'][]).map((v) => (
                      <button key={v} aria-pressed={v === kind} onClick={() => mode(v)}>
                        {types[v]}
                      </button>
                    ))}
                  </div>
                  {parent && (
                    <button className="link" onClick={() => reply('')}>
                      取消回复 {parentNote?.alias || '已撤回批注'}
                    </button>
                  )}
                  {b.discussionOnly && (
                    <small>
                      {
                        {
                          support: '哪一句能支持这项判断？适用范围是什么？',
                          limit: '哪个条件变了，结论就未必成立？',
                          question: '需要作者补充哪个时间、样本或出处？',
                          connection: '从你的专业看，什么关系相似？哪里不一样？',
                        }[kind]
                      }
                    </small>
                  )}
                  <Input
                    label={kind === 'connection' ? '类比依据' : '我的批注'}
                    value={text}
                    set={(v) => {
                      write(v)
                      noteKey.current = crypto.randomUUID()
                    }}
                    multi={3}
                    max={kind === 'connection' ? 460 : 1000}
                  />
                  {kind === 'connection' && (
                    <Input label="类比何时失效" value={why} set={limit} multi={2} max={460} />
                  )}
                  {b.discussionOnly ? (
                    <small>同室成员可见。请勿粘贴受限材料或个人信息。</small>
                  ) : (
                    <label className="studio-check">
                      <input
                        type="checkbox"
                        checked={keep}
                        onChange={(e) => allow(e.target.checked)}
                      />
                      同意署名并入。合并后到房间关闭前保留，退出也不会撤回。
                    </label>
                  )}
                  <button
                    className="primary"
                    disabled={
                      pending ||
                      !text.trim() ||
                      (kind === 'connection' && !why.trim()) ||
                      (!!parent && !parentNote)
                    }
                    onClick={async () => {
                      const body =
                        kind === 'connection' ? text.trim() + '\n失效条件　' + why.trim() : text
                      if (
                        await send('post', {
                          id: noteKey.current,
                          kind,
                          text: body,
                          row,
                          keep: !b.discussionOnly && keep,
                          parent,
                        })
                      ) {
                        write('')
                        limit('')
                        reply('')
                        allow(false)
                        noteKey.current = crypto.randomUUID()
                        notice('批注已贴在原段')
                      }
                    }}
                  >
                    提交批注
                  </button>
                </div>
              )}
              <Notes
                {...desk}
                row={row}
                reply={(v) => {
                  reply(v)
                  marker.current?.scrollIntoView({ block: 'start' })
                }}
              />
            </div>
          </div>
        ))}
      {tab === 1 && (
        <>
          {owner && !card && (
            <label className="field">
              新成员权限
              <select value={access} aria-label="新成员权限" onChange={(e) => role(e.target.value)}>
                <option value="read">仅读</option>
                <option value="edit">{roleName('edit', b.discussionOnly)}</option>
              </select>
            </label>
          )}
          {b.nearby ? (
            <QuestionPartners key={b.id + (b.invites[0]?.id ?? '')} d={desk} ticket={ticket} />
          ) : <Members {...desk} s={ticket} invite={() => send('invite', { access })} />}
        </>
      )}
      {tab === 2 && (
        <div className="sheet stack">
          <div className="spread">
            <h2>
              分工 · {b.tasks.filter((t) => t.done).length} / {b.tasks.length} 已完成
            </h2>
            <FileCheck2 />
          </div>
          {owner && (
            <>
              <Input
                label="新增分工"
                value={task}
                set={(v) => {
                  name(v)
                  taskKey.current = crypto.randomUUID()
                }}
                max={180}
              />
              <button
                className="outline"
                disabled={!task.trim() || pending}
                onClick={async () => {
                  if (await send('task', { id: taskKey.current, text: task })) {
                    name('')
                    taskKey.current = crypto.randomUUID()
                  }
                }}
              >
                发布任务
              </button>
            </>
          )}
          {b.tasks.map((t) => (
            <div className="studio-item" key={t.id}>
              <div>
                <b>{t.text}</b>
                <small>
                  {t.done ? '已完成 · ' : ''}
                  {t.alias ? nickname(t.alias, t.user) : '待认领'}
                </small>
              </div>
              {writer && (
                <div className="row wrap">
                  {!t.done && !t.user && (
                    <button
                      className="link"
                      disabled={pending}
                      onClick={() => send('claim', { id: t.id })}
                    >
                      认领
                    </button>
                  )}
                  {!t.done && t.user === s.user && (
                    <button
                      className="link"
                      disabled={pending}
                      onClick={() => send('finish', { id: t.id })}
                    >
                      我已完成
                    </button>
                  )}
                  {!t.done && t.user && (owner || t.user === s.user) && (
                    <button
                      className="link"
                      disabled={pending}
                      onClick={() => send('release', { id: t.id })}
                    >
                      释放
                    </button>
                  )}
                  {t.done && owner && (
                    <button
                      className="link"
                      disabled={pending}
                      onClick={() => send('reopen', { id: t.id })}
                    >
                      重新打开
                    </button>
                  )}
                </div>
              )}
            </div>
          ))}
        </div>
      )}
      {tab === 3 && writer && !card && !b.discussionOnly && (
        <MyContribution key={s.user + b.rev} seat={seat} b={b} refresh={refresh} />
      )}
      {tab === 3 && <Contributions b={b} open={pick} />}
      {tab === 4 && b.workshop && (
        <DisciplineDesk key={id + b.workshop.topic} {...desk} w={b.workshop} row={row} read={pick} />
      )}
    </>
  )
}
