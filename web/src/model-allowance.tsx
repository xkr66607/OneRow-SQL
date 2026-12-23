import { useEffect, useRef, useState } from 'react'
import { inspectGateway, targetName, type Server } from './service.ts'

export function ModelAllowance({ server, busy }: { server: Server; busy: boolean }) {
  const controller = useRef<AbortController | null>(null)
  const [waiting, setWaiting] = useState(false)
  const [message, setMessage] = useState('')
  useEffect(() => {
    setMessage('')
    setWaiting(false)
    return () => {
      controller.current?.abort()
      controller.current = null
    }
  }, [server.url, server.token, busy])
  async function verify() {
    if (waiting || busy) return
    const current = new AbortController()
    controller.current = current
    setWaiting(true)
    setMessage('')
    const timer = window.setTimeout(() => current.abort(), 8000)
    try {
      const result = await inspectGateway(server, current.signal)
      if (current.signal.aborted) return
      const label = targetName(result)
      setMessage(
        server.info && targetName(server.info) !== label
          ? '模型已更换，请重新连接后再发送。'
          : label +
              (result.remaining == null
                ? ' · 网关未设次数上限'
                : ' · 查询时剩余 ' +
                  result.remaining +
                  ' 次' +
                  (result.remaining === 0 ? '。可以先用本机辅导，稍后再核对。' : '')),
      )
    } catch {
      if (current === controller.current) setMessage('暂时查不到余量，未向模型提交问题。')
    } finally {
      clearTimeout(timer)
      if (current === controller.current) setWaiting(false)
    }
  }
  return (
    <div>
      <small>
        网关按请求计次。发出后取消或超时仍可能占用一次，再试会重新计次。次数不代表账户余额。
      </small>
      <div className="row wrap">
        <button className="link" onClick={verify} disabled={busy || waiting}>
          {waiting ? '正在查询…' : '核对剩余次数'}
        </button>
        <small role="status">{message}</small>
      </div>
    </div>
  )
}
