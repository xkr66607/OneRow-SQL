import { useLayoutEffect, useRef, useState } from 'react'
import { FileDown } from 'lucide-react'
import { request, type Board } from './studio-client.ts'
import { download, Input, useApp } from './ui.tsx'
import type { Seat } from './studio.tsx'
import {
  contribution,
  contributionText,
  countNotes,
  summaryProblem,
  type Contribution,
} from './my-contribution.ts'

export function MyContribution({
  seat,
  b,
  refresh,
}: {
  seat: Seat
  b: Board
  refresh: () => Promise<void>
}) {
  const { notice } = useApp()
  const [preview, setPreview] = useState<Contribution | null>(null)
  const [withText, include] = useState(false)
  const [text, write] = useState('')
  const [approved, confirm] = useState(false)
  const [busy, wait] = useState(false)
  const pending = useRef<AbortController | null>(null)
  useLayoutEffect(
    () => () => {
      pending.current?.abort()
      pending.current = null
    },
    [seat.s.token, seat.s.url, b.rev, b.id],
  )
  const issue = withText ? summaryProblem(text, b) : ''
  const hasWork = preview && countNotes(preview) + preview.assigned > 0
  const body = hasWork ? contributionText(preview, withText ? text : '') : ''
  function reset() {
    setPreview(null)
    write('')
    include(false)
    confirm(false)
  }
  async function check(save: boolean) {
    if (pending.current || document.hidden || (save && (!body || issue || !approved))) return
    const c = new AbortController()
    pending.current = c
    wait(true)
    try {
      const result = await request(
        seat.s,
        'myContribution',
        { room: b.id, rev: b.rev },
        contribution,
        c.signal,
      )
      if (c.signal.aborted || document.hidden || !navigator.onLine) return
      if (result.rev !== b.rev || Date.now() >= b.expires) throw Error()
      if (save) {
        if (contributionText(result, withText ? text : '') !== body) throw Error()
        download(new Blob([body], { type: 'text/plain;charset=utf-8' }), '拾问-我的贡献.txt')
        reset()
        notice('已请求下载。保存后的文件无法随房间撤回。')
      } else setPreview(result)
    } catch {
      if (c.signal.aborted) return
      reset()
      notice('未能核对版本或权限，没有导出。请联网刷新后重新预览。')
      void refresh()
    } finally {
      if (pending.current === c) {
        pending.current = null
        wait(false)
      }
    }
  }
  return (
    <section className="sheet stack">
      <div className="spread">
        <h2>仅导出我的贡献</h2>
        <FileDown />
      </div>
      <small>
        本次入组的批注与任务统计。文件不含房间标题、原文、成员身份、批注和任务正文。换版本、离开页面或断网后需重新预览。
      </small>
      {!preview ? (
        <button className="outline" onClick={() => void check(false)} disabled={busy}>
          预览本人贡献
        </button>
      ) : (
        <>
          {hasWork ? (
            <>
              <label className="studio-check">
                <input
                  type="checkbox"
                  disabled={busy}
                  checked={withText}
                  onChange={(e) => {
                    include(e.target.checked)
                    write('')
                    confirm(false)
                  }}
                />
                附上本人原创说明
              </label>
              {withText && !busy && (
                <Input
                  label="本人原创说明"
                  value={text}
                  set={(v) => {
                    write(v)
                    confirm(false)
                  }}
                  max={160}
                  help="仅在此处填写，不上传。请勿包含姓名、联系方式或私料。自动检查可能有遗漏。"
                />
              )}
              {issue && <small role="alert">{issue}</small>}
              <b>文件全文预览</b>
              <div
                className="studio-invite"
                style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}
              >
                {body}
              </div>
              <label className="studio-check">
                <input
                  type="checkbox"
                  disabled={busy || !!issue}
                  checked={approved}
                  onChange={(e) => confirm(e.target.checked)}
                />
                已核对不含私料，知道副本无法撤回
              </label>
              <button
                className="primary"
                disabled={busy || !!issue || !approved}
                onClick={() => void check(true)}
              >
                复核并保存贡献
              </button>
            </>
          ) : (
            <p>本次入组尚无本人批注或认领记录。</p>
          )}
          <button className="link" disabled={busy} onClick={reset}>
            取消预览
          </button>
        </>
      )}
    </section>
  )
}
