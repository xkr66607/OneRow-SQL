import { useEffect, useRef, useState } from 'react'
import { Cable, CheckCircle2 } from 'lucide-react'
import { Banner, Spinner, useApp } from './ui.tsx'
import { inspectGateway, pairLocal, sameComputer, targetName } from './service.ts'

export function ModelLink({ compact = false }: { compact?: boolean }) {
  const { server, connect } = useApp()
  const [code, set] = useState('')
  const [error, fail] = useState('')
  const [busy, wait] = useState(false)
  const ctrl = useRef<AbortController | null>(null)
  useEffect(() => () => ctrl.current?.abort(), [server?.token, server?.url])
  const local = sameComputer(location.origin)
  if (!server && !local) return null
  async function check() {
    if (ctrl.current || busy) return
    const ac = new AbortController()
    ctrl.current = ac
    const timer = setTimeout(() => ac.abort(), 8000)
    fail('')
    wait(true)
    try {
      const config = server
        ? { ...server, info: await inspectGateway(server, ac.signal) }
        : await pairLocal(location.origin, code, ac.signal)
      if (!ac.signal.aborted) connect(config)
    } catch (e) {
      fail(
        ac.signal.aborted || e instanceof TypeError
          ? '未连接到拾问网关，请检查启动窗口和地址。'
          : e instanceof Error
            ? e.message
            : '未能核对网关',
      )
    } finally {
      clearTimeout(timer)
      ctrl.current = null
      wait(false)
      set('')
    }
  }
  return (
    <section className="step-link" aria-label="核对模型服务">
      {server ? (
        <>
          <div className="spread">
            <strong>
              {server.info ? (
                <>
                  <CheckCircle2 size={16} /> {targetName(server.info)}
                </>
              ) : (
                '已填网关 · 未核对模型'
              )}
            </strong>
            <button type="button" className="link" disabled={busy} onClick={check}>
              {busy ? <Spinner /> : '核对网关'}
            </button>
          </div>
          {!compact && (
            <small>
              {server.info?.remaining != null
                ? '上次核对时，本次启动还可请求 ' + server.info.remaining + ' 次。'
                : ''}
              核对只读取网关设置，不验证密钥或余额，不调用模型。
            </small>
          )}
        </>
      ) : (
        <>
          <strong>
            <Cable size={17} /> 连接这台电脑上的模型
          </strong>
          <p>输入启动窗口的 8 位连接码。5 分钟内有效，按回车换码。这里不填 API 密钥。</p>
          <div className="step-pair">
            <input
              type="password"
              inputMode="numeric"
              autoComplete="off"
              aria-label="一次性连接码"
              placeholder="8 位连接码"
              value={code}
              disabled={busy}
              onChange={(e) => {
                const v = e.currentTarget.value.trim()
                set(/^\d{0,8}$/.test(v) ? v : '')
              }}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && code.length === 8) void check()
              }}
            />
            <button
              type="button"
              className="primary"
              disabled={busy || code.length !== 8}
              onClick={check}
            >
              {busy ? <Spinner /> : '连接本机'}
            </button>
          </div>
          <small>只连接当前标签页。刷新后重新输入新码。此步不发学习资料。</small>
        </>
      )}
      {error && <Banner tone="bad">{error}</Banner>}
    </section>
  )
}
