import { useEffect, useState } from 'react'
import type { Attempt, Entry } from './model.ts'
import { media } from './storage.ts'
import { mistakeHint, photoKey, reasons, removePicture, trackReason } from './answer-evidence.ts'
import { Input, Modal, useApp } from './ui.tsx'

export function AnswerPhoto({ id, compact = false }: { id: string; compact?: boolean }) {
  const [url, view] = useState('')
  const [error, warn] = useState(false)
  const [zoom, enlarge] = useState(false)
  useEffect(() => {
    let open = true,
      active = ''
    view('')
    warn(false)
    media(photoKey(id))
      .then((file) => {
        if (!open) return
        if (!file.type.startsWith('image/')) throw Error()
        active = URL.createObjectURL(file)
        view(active)
      })
      .catch(() => {
        if (open) warn(true)
      })
    return () => {
      open = false
      if (active) URL.revokeObjectURL(active)
    }
  }, [id])
  if (error || !url)
    return <small>{error ? '找不到本机附图，可继续核对文字。' : '读取附图…'}</small>
  return (
    <>
      <button
        className="link"
        style={{
          display: compact ? 'flex' : 'block',
          alignItems: 'center',
          gap: 12,
          width: '100%',
        }}
        onClick={() => enlarge(true)}
      >
        <img
          alt="我的手写答卷"
          src={url}
          style={{
            width: compact ? '36%' : '100%',
            maxHeight: compact ? '84px' : '26dvh',
            objectFit: 'contain',
            border: '1px solid #dce6de',
            borderRadius: 8,
          }}
        />
        放大附图
      </button>
      {zoom && (
        <Modal wide title="手写答卷" onClose={() => enlarge(false)}>
          <div style={{ overflow: 'auto' }}>
            <img
              alt="放大的手写答卷"
              src={url}
              style={{ maxWidth: 'none', width: 'max(100%, 720px)' }}
            />
          </div>
        </Modal>
      )}
    </>
  )
}

export function AnswerRecord({
  entry: e,
  answer: a,
  current = false,
}: {
  entry: Entry
  answer: Attempt
  current?: boolean
}) {
  const { edit, notice } = useApp()
  const [opened, open] = useState(current)
  const prior = a.initialAnswer
  const n = current ? e.attempts.findIndex((x) => x.id === a.id) : 0
  const origin = e.attempts
    .slice(0, n)
    .findLast((x) => !x.variation && x.version === a.version && !x.dispute && !x.changed)
  const sameDay = origin && new Date(a.at).toDateString() === new Date(origin.at).toDateString()
  const sameCondition = origin && origin.prompt.replace(/\s+/g, '') === a.prompt.replace(/\s+/g, '')
  const usable = !e.archived && !e.verify
  return (
    <>
      {a.dictated && <small>采用过校对后的口述 · 未保留原声</small>}
      {prior && (
        <div>
          <strong>首次求助前</strong>
          {prior.response && <p className="prose">{prior.response}</p>}
          {prior.why && <p>当时的理由 · {prior.why}</p>}
          {prior.pictured && <small>当时已附图　</small>}
          {prior.dictated && <small>当时已采用口述</small>}
        </div>
      )}
      {a.help !== 'none' ? (
        <small>本次用过帮助，不计为独立复测。</small>
      ) : (
        origin && (
          <small>
            {!a.variation || sameCondition
              ? '原题重做，不计为换条件复测。'
              : sameDay
                ? '同日换题，未验证隔日独立完成。'
                : '换题作答由本人核对，不能据此认定已经掌握。'}
          </small>
        )
      )}
      {a.artwork && usable && (
        <>
          {!opened ? (
            <button className="link" onClick={() => open(true)}>
              查看手写答卷
            </button>
          ) : (
            <>
              <AnswerPhoto id={a.artwork} compact={!!a.response.trim()} />
              <small>附图只在本机。此条暂停同步，其他设备保留此前文字。</small>
              <button
                className="link"
                onClick={async () => {
                  if (
                    !window.confirm(
                      '移除这张本机附图并保留文字记录？移除后无法恢复原图。若已没有其他附图，普通资料可重新同步。',
                    )
                  )
                    return
                  if (
                    await edit(e, (x) => ({
                      ...x,
                      attempts: x.attempts.map((v) => (v.id === a.id ? removePicture(v) : v)),
                    }))
                  )
                    notice('已移除本机附图，保留本次记录。')
                }}
              >
                移除本次附图
              </button>
            </>
          )}
        </>
      )}
      {a.detached && !a.artwork && <small>此记录未含原附图。</small>}
      {a.mistake && (
        <p>
          我的错因 · {a.mistake}
          {a.takeaway ? '　' + a.takeaway : ''}
        </p>
      )}
      {a.remarks && <p>{a.remarks}</p>}
    </>
  )
}

export function MistakeEditor({ entry: e, answer: a }: { entry: Entry; answer: Attempt }) {
  const { edit, notice } = useApp()
  const [reason, setReason] = useState(a.mistake ?? '')
  const [note, write] = useState(a.takeaway ?? '')
  return (
    <>
      <small>{mistakeHint(a)}</small>
      <details>
        <summary>回顾并记录错因</summary>
        <div className="row wrap">
          {reasons.map((x) => (
            <button
              key={x}
              className={x === reason ? 'primary' : 'outline'}
              aria-pressed={x === reason}
              onClick={() => setReason(x)}
            >
              {x}
            </button>
          ))}
        </div>
        <Input label="下次提醒自己" optional multi={2} value={note} set={write} max={260} />
        <button
          className="link"
          disabled={!reason}
          onClick={async () => {
            if (await edit(e, (x) => trackReason(x, a.id, reason, note)))
              notice('已记录错因，保留原答与判断。')
          }}
        >
          保存本次错因
        </button>
      </details>
    </>
  )
}
