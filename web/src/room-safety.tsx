import { useState, type KeyboardEvent } from 'react'
import { Flag, ShieldCheck } from 'lucide-react'
import { Banner, Input, Modal, useApp } from './ui.tsx'
import { nickname, safetyReasons, safetyStates, type Board, type Note } from './studio-client.ts'

type Desk = {
  b: Board
  user: string
  send: (action: string, payload: Record<string, unknown>) => Promise<boolean>
  busy: boolean
}

// Evidence never goes in the learner's notes or activity feed.
export function ReportButton({
  b,
  user,
  send,
  busy,
  row,
  note,
}: Desk & { row: number; note?: Note }) {
  const { notice } = useApp()
  const [open, toggle] = useState(false)
  const [reason, choose] = useState('')
  const [quote, select] = useState('')
  const [error, warn] = useState(false)
  if (
    !b.safety ||
    b.mode !== 'room' ||
    b.safety.heldRows.includes(row) ||
    (note ? note.user === user : !b.safety.canReportLines)
  )
    return null
  const source = note ? note.text : b.lines[row - 1]
  if (!source?.trim()) return null
  const part = quote.trim()
  const valid = !!part && part.length <= 160 && source.includes(part)
  function selected(node: HTMLTextAreaElement) {
    const { selectionStart: a, selectionEnd: z } = node
    if (z > a) select(node.value.slice(a, z))
  }
  // Some mobile browsers keep the caret fixed in a read-only text box.
  // Support keyboard selection without opening an editable copy of the source.
  function move(e: KeyboardEvent<HTMLTextAreaElement>) {
    if (e.altKey || e.ctrlKey || e.metaKey || e.nativeEvent.isComposing) return
    const el = e.currentTarget
    const { selectionStart: a, selectionEnd: z, value } = el
    const backward = el.selectionDirection === 'backward'
    const head = backward ? a : z
    const anchor = backward ? z : a
    let to: number
    switch (e.key) {
      case 'ArrowLeft':
        to =
          !e.shiftKey && a !== z ? a : head - (Array.from(value.slice(0, head)).at(-1)?.length ?? 0)
        break
      case 'ArrowRight':
        to = !e.shiftKey && a !== z ? z : head + ((value.codePointAt(head) ?? 0) > 65535 ? 2 : 1)
        break
      case 'Home':
        to = 0
        break
      case 'End':
        to = value.length
        break
      default:
        return
    }
    e.preventDefault()
    const from = e.shiftKey ? anchor : to
    el.setSelectionRange(Math.min(from, to), Math.max(from, to), from > to ? 'backward' : 'forward')
    selected(el)
  }
  const kind = note ? '批注' : '原段'
  function close() {
    toggle(false)
    select('')
    choose('')
    warn(false)
  }
  return (
    <>
      <button
        className="link room-flag"
        disabled={busy}
        onClick={() => {
          select(source.length <= 160 ? source : '')
          toggle(true)
        }}
      >
        <Flag aria-hidden size={15} />
        举报{kind}
      </button>
      {open && (
        <Modal
          title={'举报' + kind + ' · 第 ' + row + ' 段'}
          onClose={() => {
            if (!busy) close()
          }}
        >
          <label className="field">
            <span>举报原因</span>
            <select aria-label="举报原因" value={reason} onChange={(e) => choose(e.target.value)}>
              <option value="">请选择原因</option>
              {Object.entries(safetyReasons).map(([id, label]) => (
                <option value={id} key={id}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>在原文中选中要提交的部分</span>
            <textarea
              readOnly
              rows={3}
              aria-label="选择举报片段"
              value={source}
              onKeyDown={move}
              onSelect={(e) => selected(e.currentTarget)}
              onKeyUp={(e) => selected(e.currentTarget)}
              onPointerUp={(e) => selected(e.currentTarget)}
            />
          </label>
          <Input
            multi={3}
            label="证据预览"
            value={quote}
            max={160}
            set={select}
            placeholder="选中或粘贴一处连续原文"
            help={part.length + ' / 160 · 可删去两端信息，保留最短必要片段。'}
          />
          {part && !valid && <Banner tone="warn">请保留不超过 160 字的连续原文。</Banner>}
          <small>
            提交会记录原因、此处证据和定位所需标识，供服务方复核。系统不向其他成员显示举报人身份。小组成员仍可能从上下文猜到你。请勿提交无关的个人信息。
          </small>
          {error && <Banner tone="bad">未确认提交结果。请先刷新房间查看进度。</Banner>}
          <div className="row wrap">
            <button
              className="primary"
              disabled={busy || !reason || !valid}
              onClick={async () => {
                if (
                  await send('report', {
                    row,
                    reason,
                    quote: part,
                    kind: note ? 'note' : 'line',
                    ...(note ? { id: note.id } : {}),
                  })
                ) {
                  close()
                  notice('已提交。可在本组的举报与申诉中查看进度。')
                } else warn(true)
              }}
            >
              确认提交举报
            </button>
            <button className="link" disabled={busy} onClick={close}>
              取消
            </button>
          </div>
        </Modal>
      )}
    </>
  )
}

export function RoomActions({
  b,
  user,
  send,
  busy,
  member,
}: Desk & { member: Board['members'][number] }) {
  if (!b.safety || b.mode !== 'room' || member.user === user) return null
  const blocked = b.safety.blocked.includes(member.user)
  const muted = b.safety.muted.includes(member.user)
  const who = nickname(member.alias, member.user)
  return (
    <div className="row wrap">
      <button
        className="link"
        disabled={busy}
        onClick={() => {
          if (blocked || confirm('在本组屏蔽 ' + who + ' 的批注？你仍会看到共读原段和成员名单。'))
            void send('blockMember', { user: member.user, enabled: !blocked })
        }}
      >
        {blocked ? '取消屏蔽' : '屏蔽批注'}
      </button>
      {b.access === 'owner' && member.access === 'edit' && (
        <button
          className="link"
          disabled={busy}
          onClick={() => {
            if (muted || confirm('在本组禁止 ' + who + ' 继续发言？不撤回已有批注。'))
              void send('muteMember', { user: member.user, enabled: !muted })
          }}
        >
          {muted ? '解除禁言' : '禁言'}
        </button>
      )}
    </div>
  )
}

export function CaseHistory({ b, send, busy }: Desk) {
  if (!b.safety?.cases.length) return null
  return (
    <details className="sheet room-cases">
      <summary>
        <ShieldCheck aria-hidden size={17} />
        举报与申诉 · {b.safety.cases.length}
      </summary>
      <small>初审后 48 小时内可申请复核。房间关闭、到期或退出后无法从这里查询。</small>
      {b.safety.cases.map((c) => (
        <article className="studio-item" key={c.id}>
          <div>
            <b>
              {c.role === 'author' ? '涉及我发布的内容' : '我提交的举报'} · 第 {c.row} 段
              {c.kind === 'note' ? '批注' : '原文'}
            </b>
            <span>
              {safetyReasons[c.reason]} · {safetyStates[c.status]}
              {c.outcome === 'restored'
                ? ' · 恢复展示'
                : c.outcome === 'restricted'
                  ? ' · 维持限制'
                  : ''}
            </span>
            <small>
              {new Date(c.at).toLocaleString('zh-CN', { hour12: false })} · {c.id.slice(0, 8)}
            </small>
          </div>
          {c.canAppeal && (
            <button
              className="outline"
              disabled={busy}
              onClick={() => {
                if (confirm('对这条处理结果申请复核？将使用已有证据，不发送其他资料。'))
                  void send('appeal', { caseId: c.id })
              }}
            >
              提出申诉
            </button>
          )}
        </article>
      ))}
    </details>
  )
}
