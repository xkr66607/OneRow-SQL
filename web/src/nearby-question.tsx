import { useState } from 'react'
import { Clipboard, PencilLine } from 'lucide-react'
import { Input, Banner, useApp } from './ui.tsx'
import { nickname, board, request, StudioError, type Board } from './studio-client.ts'
import type { Seat } from './studio.tsx'
import { groupedCode, nearbyDraft, questionCandidate, questionIssue } from './nearby.ts'
import './nearby.css'

type QuestionDesk = {
  b: Board
  busy: boolean
  user: string
  send: (a: string, fields?: Record<string, unknown>) => Promise<boolean>
}
export const nearbyNotice = '当面输入短时码，需要联网。未使用 NFC、定位或自动发现设备。'

export function QuestionComposer({
  seat,
  open,
  busy,
  setBusy,
  room,
}: {
  seat: Seat
  open: (id: string) => void
  busy: boolean
  setBusy: (busy: boolean) => void
  room: string
}) {
  const { lib } = useApp()
  const choices = lib.entries.filter(questionCandidate)
  const [selected, pick] = useState(''),
    [manual, write] = useState(''),
    [revision, revise] = useState<{ key: string; text: string }>(),
    [label, name] = useState('')
  const [approved, approve] = useState(''),
    [error, fail] = useState('')
  const entry = choices.find((e) => e.id === selected)
  const origin = JSON.stringify([entry?.id, entry?.version, entry?.updated, entry?.prompt])
  const editing = !!entry && revision?.key === origin
  const body = selected ? (editing ? revision.text : (entry?.prompt ?? '')) : manual
  const identity = JSON.stringify([label, body, selected, origin])
  const issue = selected && !entry ? '原题权限已变化。请重新选择。' : questionIssue(label, body)
  const previewed = !issue && approved === identity
  const [allow, agree] = useState(false)
  async function create() {
    if (!previewed || !allow || busy || document.hidden) return
    setBusy(true)
    fail('')
    try {
      const result = await request(seat.s, 'shareQuestion', nearbyDraft(room, label, body), board)
      if (!result.nearby || result.lines[0] !== body.trim())
        throw Error('请更新共读服务后重新核对题面。')
      open(result.id)
    } catch (e) {
      fail((e as Error).message)
      if (e instanceof StudioError && e.code === 401) seat.fail(e)
    } finally {
      setBusy(false)
    }
  }
  if (previewed)
    return (
      <div className="stack nq-box">
        <h3>发送前核对</h3>
        <p>
          申请前可见　{label.trim()} · {nickname(seat.me.alias, seat.me.user)} · 1 道题
        </p>
        <div className="nq-question">
          <small>同学确认后仍需你核对账号和屏幕码</small>
          <p>{body.trim()}</p>
        </div>
        <p>仅上方题面。没有答案、提示、笔记、原文件或附件。不会调用模型。</p>
        <small>
          确认后共读服务先保存快照，15
          分钟后失效。开放前对方收不到题面。可以从共读室列表直接撤销，无法收回对方截图或另存的副本。原稿修改不会同步。
        </small>
        <label className="studio-check">
          <input
            type="checkbox"
            checked={allow}
            disabled={busy}
            onChange={(e) => agree(e.target.checked)}
          />
          我有权分享，已检查只有一道题，不含答案或私人信息，同意交给当前服务。
        </label>
        {error && <Banner tone="warn">{error}</Banner>}
        <button className="primary" disabled={busy || !allow} onClick={create}>
          创建限时题面
        </button>
        <button
          className="link"
          disabled={busy}
          onClick={() => {
            approve('')
            agree(false)
            fail('')
          }}
        >
          返回修改
        </button>
      </div>
    )
  return (
    <div className="stack nq-box">
      <small>{nearbyNotice}</small>
      <Input
        label="公开课程简称"
        value={label}
        set={name}
        max={24}
        placeholder="例如，城市交通"
        help="申请前可见。请勿填写题目、答案、学号或具体班级。"
      />
      <label className="field">
        <span>选择普通文字题</span>
        <select
          aria-label="选择普通文字题"
          value={selected}
          onChange={(e) => {
            revise(undefined)
            pick(e.target.value)
          }}
        >
          <option value="">手动填写</option>
          {choices.map((e) => (
            <option key={e.id} value={e.id}>
              {e.prompt.slice(0, 72)}
            </option>
          ))}
        </select>
      </label>
      {selected ? (
        <div className="nq-question">
          {editing ? (
            <Input
              label="只发这道题"
              value={body}
              set={(text) => revise({ key: origin, text })}
              max={1800}
              multi={5}
            />
          ) : (
            <p>{body || '原题权限已变化。'}</p>
          )}
          {body && !editing && (
            <button
              className="link"
              onClick={() => {
                revise({ key: origin, text: body })
              }}
            >
              只在本次删改题面
            </button>
          )}
        </div>
      ) : (
        <Input
          label="只发这道题"
          value={manual}
          set={write}
          multi={5}
          max={1800}
          placeholder="仅题干，可附必要选项"
        />
      )}
      <small>
        只取一条普通文字题的题面，可以另写。常见的答案标记会被拦截，隐含的解法仍需本人检查。
      </small>
      {!!body.trim() && !!label.trim() && issue && <Banner tone="warn">{issue}</Banner>}
      <button
        className="primary"
        disabled={busy || !!issue}
        onClick={() => {
          agree(false)
          approve(identity)
        }}
      >
        预览实际发送内容
      </button>
    </div>
  )
}
export function QuestionAttempt({ b, invite }: { b: Board; invite: () => void }) {
  const [first, setFirst] = useState(''),
    [again, retry] = useState(''),
    [step, next] = useState(0)
  return (
    <section className="sheet nq-box stack">
      <div className="nq-question">
        <small>{b.access === 'owner' ? '只给一位同学看这一题' : '限时查看 · 只有题面'}</small>
        <p>{b.lines[0]}</p>
      </div>
      {b.access === 'owner' ? (
        <>
          <p>
            {b.members.length > 1
              ? '已开放给一位同学，可随时撤销。'
              : '请对方打开同一服务的共读室，核对课程与账号。'}
          </p>
          <button className="primary" onClick={invite}>
            {b.members.length > 1 ? '查看接收与撤销' : '当面邀请一位同学'}
          </button>
        </>
      ) : (
        <>
          <h3>
            <PencilLine /> 独立试一试
          </h3>
          <small>
            没有标准答案，不判分。作答只留在本页内存里，不发送、不计入掌握记录。离开、切到后台或访问失效时清空。
          </small>
          {step === 0 ? (
            <>
              <Input label="我的独立作答" value={first} set={setFirst} multi={4} max={1800} />
              <button className="primary" disabled={!first.trim()} onClick={() => next(1)}>
                遮住初答再试
              </button>
            </>
          ) : step === 1 ? (
            <>
              <Input label="再答一次" value={again} set={retry} multi={4} max={1800} />
              <button className="primary" disabled={!again.trim()} onClick={() => next(2)}>
                对照两次回答
              </button>
              <button className="link" onClick={() => next(0)}>
                回看初答
              </button>
            </>
          ) : (
            <>
              <div className="nq-question">
                <small>初答</small>
                <p>{first}</p>
                <small>第二次</small>
                <p>{again}</p>
              </div>
              <p>
                {first.trim() === again.trim()
                  ? '两次文字一致。请与同学核对依据。'
                  : '两次表述有变化，哪一处需要查证？'}
              </p>
            </>
          )}
          {(first || again) && (
            <button
              className="link"
              onClick={() => {
                setFirst('')
                retry('')
                next(0)
              }}
            >
              清空我的作答
            </button>
          )}
        </>
      )}
    </section>
  )
}

export function QuestionPartners({
  d,
  ticket,
}: {
  d: QuestionDesk
  ticket: { invite: string; code: string } | null
}) {
  const { b, send, busy } = d
  const [pin, write] = useState('')
  const [copied, copy] = useState(false)
  const sender = b.members.find((m) => m.access === 'owner')
  const peer = b.members.find((m) => m.access === 'read')
  const v = b.invites[0]
  return (
    <section className="sheet nq-box stack">
      <h3>{b.access === 'owner' ? '当面核对一位同学' : '这道题来自'}</h3>
      {sender && <p>发起人　{nickname(sender.alias, sender.user)}</p>}
      {peer && <p>收件人　{nickname(peer.alias, peer.user)}</p>}
      <small>{nearbyNotice}</small>
      {b.access === 'owner' && (
        <>
          {!peer && !v && (
            <button
              className="primary"
              disabled={busy}
              onClick={() => void send('invite', { access: 'read' })}
            >
              生成当面邀请码
            </button>
          )}
          {v && !v.user && (
            <div className="nq-question stack">
              {ticket?.invite === v.id ? (
                <>
                  <small>请对方在「共读邀请码」输入，只含随机码。</small>
                  <code className="nq-code">{groupedCode(ticket.code)}</code>
                  <button
                    className="link"
                    onClick={async () => {
                      try {
                        await navigator.clipboard.writeText(ticket.code)
                        copy(true)
                      } catch {
                        copy(false)
                      }
                    }}
                  >
                    <Clipboard />
                    {copied ? '已复制邀请码' : '复制邀请码'}
                  </button>
                </>
              ) : (
                <p>邀请码只显示一次。如需重新出示，请先作废。</p>
              )}
              <small>
                有效至 {new Date(v.expires).toLocaleTimeString('zh-CN')}，等待对方申请。
              </small>
            </div>
          )}
          {v?.user && (
            <>
              <b>申请人　{nickname(v.alias, v.user)}</b>
              <small>
                当面核对对方屏幕上的称呼和账号标识，再输入对方等待页的 6
                位核对码。请勿只按同名称呼放行。
              </small>
              <Input
                label="对方屏幕核对码"
                value={pin}
                set={(s) => write(s.replace(/\D/g, ''))}
                max={6}
              />
              <div className="nq-question">
                <small>将开放「{b.title}」中的一道题</small>
                <p>{b.lines[0]}</p>
              </div>
              <button
                className="primary"
                disabled={busy || pin.length !== 6}
                onClick={() => {
                  if (
                    confirm(
                      '确认给 ' +
                        nickname(v.alias, v.user) +
                        ' 仅读这一题？不带答案，已另存的副本无法收回。',
                    )
                  )
                    void send('admit', {
                      invite: v.id,
                      user: v.user,
                      access: 'read',
                      accept: true,
                      mark: pin,
                    })
                }}
              >
                核对无误，开放题面
              </button>
            </>
          )}
          {v && (
            <button
              className="outline"
              disabled={busy}
              onClick={() => void send('cancel', { invite: v.id })}
            >
              {v.user ? '拒绝并作废邀请' : '作废此次邀请码'}
            </button>
          )}
          {peer && (
            <button
              className="outline"
              disabled={busy}
              onClick={() => {
                if (
                  confirm(
                    '撤销 ' + nickname(peer.alias, peer.user) + ' 的访问？无法收回已另存的副本。',
                  )
                )
                  void send('kick', { user: peer.user })
              }}
            >
              撤销对方访问
            </button>
          )}
        </>
      )}
      <small>只读这份快照。不附带笔记、答案或附件。截图、手抄及另存副本无法收回。</small>
      <button
        className="link studio-danger"
        disabled={busy}
        onClick={() => {
          if (
            confirm(
              b.access === 'owner'
                ? '撤销并删除此题？所有邀请同时失效。'
                : '退出后无法继续查看，作答也会清空。',
            )
          )
            void send(b.access === 'owner' ? 'close' : 'leave')
        }}
      >
        {b.access === 'owner' ? '撤销并删除此题' : '退出此题'}
      </button>
    </section>
  )
}
