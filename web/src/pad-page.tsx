import { useEffect, useRef, useState, useCallback } from 'react'
import { ArrowLeft, ChevronRight, LockKeyhole, RefreshCw, NotebookPen } from 'lucide-react'
import { useApp, Banner, Input, usePrevent } from './ui.tsx'
import { initial } from './model.ts'
import type { Seat } from './studio.tsx'
import { StudioError } from './studio-client.ts'
import {
  createPad,
  recovery,
  unlock,
  localCopies,
  keepLocal,
  forget,
  readPad,
  writePad,
  trashPad,
  headers,
  type Pending,
  type Pad,
  type Lock,
  type PadHead,
} from './pad-sync.ts'

const when = (n: number) => new Date(n).toLocaleString('zh-CN', { hour12: false })
const differences = { title: '标题', source: '原句', body: '笔记', cursor: '接着做' }
type Collision = { item: Pad; rev: number }
type Started = { item: Pad; base: number; saved?: Pending }

function Writing({
  seat,
  lock,
  start,
  done,
}: {
  seat: Seat
  lock: Lock
  start: Started
  done: () => void
}) {
  const { lib, add, go, block, notice } = useApp()
  const label = seat.me.devices.find((x) => x.id === seat.me.device)?.label || '浏览器'
  const [p, put] = useState<Pending>(
    () => start.saved || { item: start.item, base: start.base, op: crypto.randomUUID() },
  )
  const [auto, toggle] = useState(false),
    [dirty, mark] = useState(!!start.saved || !start.base),
    [busy, wait] = useState(false)
  const [last, say] = useState(
    start.saved
      ? '来自本机加密草稿，尚未同步。'
      : start.base
        ? '已核对服务端版本。'
        : '新接力稿，尚未发送。',
  )
  const [conflict, set] = useState<Collision | null>(null),
    [removed, stale] = useState(false)
  const [local, remember] = useState(start.saved?.op || '')
  const [key, select] = useState('')
  const mutex = useRef(false)
  const saved = useRef(start.saved?.op || '')
  const alive = useRef(true)
  const storage = useRef(Promise.resolve())
  const live = useRef(p)
  live.current = p
  const item = p.item
  const entries = lib.entries.filter(
    (e) =>
      !e.local &&
      !e.archived &&
      !e.verify &&
      e.kind !== 'audio' &&
      !e.film &&
      e.prompt.length <= 160 &&
      e.text.length <= 12000,
  )
  const error = useCallback(
    (e: unknown) => {
      if (!alive.current) return
      if (e instanceof StudioError && e.code === 401) seat.fail(e)
      else say(e instanceof Error ? e.message : '未能连接，请保留本机草稿。')
    },
    [seat],
  )
  usePrevent(dirty && local !== p.op ? '本机草稿尚未保存，确认离开？' : '')
  useEffect(() => {
    alive.current = true
    return () => {
      alive.current = false
    }
  }, [])
  const persist = useCallback(
    (x: Pending) => {
      if (!x.item.title && !x.item.body && !x.item.source && !x.item.cursor && !saved.current)
        return Promise.resolve()
      const pending = storage.current.then(async () => {
        if (saved.current === x.op) return
        await keepLocal(lock, x)
        if (saved.current) forget(lock.s, saved.current)
        saved.current = x.op
        if (alive.current) remember(x.op)
      })
      storage.current = pending.catch(() => {})
      return pending
    },
    [lock],
  )
  useEffect(() => {
    if (!dirty) return
    const timer = setTimeout(() => {
      void persist(p).catch(() => say('本机写入失败，请检查浏览器空间。'))
    }, 280)
    return () => clearTimeout(timer)
  }, [p, dirty, persist])
  async function discard() {
    await storage.current
    if (saved.current) forget(lock.s, saved.current)
    saved.current = ''
    remember('')
  }
  function edit(changes: Partial<Pad>) {
    const v = live.current
    live.current = { ...v, item: { ...v.item, ...changes, device: label }, op: crypto.randomUUID() }
    put(live.current)
    mark(true)
    say('已修改，等待同步。')
  }
  async function delivered(rev: number, record: Pad, message: string) {
    // A delayed acknowledgement covers the outgoing snapshot only.
    if (live.current.op !== p.op) {
      const next = { ...live.current, base: rev, op: crypto.randomUUID() }
      live.current = next
      put(next)
      mark(true)
      say('第 ' + rev + ' 版已收到，新输入仍在本机。')
      await persist(next)
      return
    }
    const next = { base: rev, item: record, op: crypto.randomUUID() }
    live.current = next
    put(next)
    mark(false)
    say(message)
    await discard()
  }
  async function sync(upload: boolean) {
    if (mutex.current || document.hidden) return
    if (upload && (!item.title.trim() || !dirty || removed || conflict)) return
    mutex.current = true
    wait(true)
    try {
      if (dirty) await persist(p)
      const latest = (await headers(lock)).find((x) => x.id === item.id)
      if (!alive.current) return
      if (latest?.removed || (!latest && p.base > 0)) {
        stale(true)
        toggle(false)
        say('此稿已被移除或不可访问。不会把旧版本写回。')
        return
      }
      if (latest && latest.rev !== p.base) {
        if (latest.rev < p.base) {
          say('服务端版本落后，请先检查，不会覆盖。')
          toggle(false)
          return
        }
        const peer = await readPad(lock, item.id)
        if (!alive.current) return
        if ((dirty || live.current.op !== p.op) && p.op !== peer.op) {
          set(peer)
          toggle(false)
          say('另一台设备也做了修改。保留两份，可逐项核对。')
          return
        }
        await delivered(
          peer.rev,
          peer.item,
          '已接上 ' + peer.item.device + ' 的第 ' + peer.rev + ' 版。',
        )
        return
      }
      if (!upload) {
        say(dirty ? '本机改动还没发送。' : '已是最新。')
        return
      }
      const v = await writePad(lock, p)
      if (!alive.current) return
      await delivered(v, item, '已同步第 ' + v + ' 版。')
    } catch (e) {
      if (e instanceof StudioError && e.code === 409) {
        say('有并发修改。请点“核对云端”后选择保留内容。')
        toggle(false)
      } else error(e)
    } finally {
      mutex.current = false
      if (alive.current) wait(false)
    }
  }
  const tick = useRef(sync)
  tick.current = sync
  useEffect(() => {
    if (!auto || removed || conflict) return
    const run = () => {
      if (navigator.onLine && !document.hidden) void tick.current(dirty)
    }
    const t = setInterval(run, 8000)
    const sooner = dirty ? setTimeout(run, 1800) : undefined
    window.addEventListener('online', run)
    document.addEventListener('visibilitychange', run)
    return () => {
      clearInterval(t)
      clearTimeout(sooner)
      window.removeEventListener('online', run)
      document.removeEventListener('visibilitychange', run)
    }
  }, [auto, dirty, p, removed, conflict])
  function fork() {
    put({
      ...p,
      base: 0,
      item: {
        ...item,
        id: crypto.randomUUID(),
        title: item.title.slice(0, 150) + ' · 本机副本',
        device: label,
      },
      op: crypto.randomUUID(),
    })
    mark(true)
    set(null)
    stale(false)
    toggle(false)
    say('已另起一份，原稿不变。确认后手动上传。')
  }
  return (
    <section className="stack">
      <div className="spread">
        <button
          className="link"
          disabled={busy}
          onClick={async () => {
            try {
              if (dirty) await persist(p)
              block('')
              done()
            } catch {
              say('没能保存草稿，请检查空间。')
            }
          }}
        >
          <ArrowLeft />
          接力稿列表
        </button>
        <small>
          版本 {p.base} · {item.device}
        </small>
      </div>
      <div className="studio-columns">
        <fieldset className="sheet stack">
          {!p.base && !conflict && entries.length > 0 && (
            <details>
              <summary>从本机选一份普通文字材料</summary>
              <div className="stack">
                <label className="field">
                  仅题面和原句
                  <select
                    aria-label="从本机选题面"
                    value={key}
                    onChange={(e) => select(e.target.value)}
                  >
                    <option value="">选择后预览</option>
                    {entries.map((e) => (
                      <option value={e.id} key={e.id}>
                        {e.prompt.slice(0, 70)}
                      </option>
                    ))}
                  </select>
                </label>
                {entries
                  .filter((e) => e.id === key)
                  .map((e) => (
                    <div className="stack" key={e.id}>
                      <blockquote className="studio-quote">
                        {e.prompt}
                        <br />
                        {e.text}
                      </blockquote>
                      <button
                        className="outline"
                        onClick={() => {
                          if ((!item.title && !item.source) || confirm('替换当前标题和原句？')) {
                            edit({ title: e.prompt, source: e.text })
                            select('')
                          }
                        }}
                      >
                        带入这两项
                      </button>
                    </div>
                  ))}
                <small>
                  不含答案、照片、录音、历史和附件。接力稿为独立副本，原件之后的更改不会收回此稿。
                </small>
              </div>
            </details>
          )}
          <Input label="接力稿标题" value={item.title} set={(title) => edit({ title })} max={160} />
          <Input
            label="所选原句"
            value={item.source}
            set={(source) => edit({ source })}
            multi={3}
            max={12000}
          />
          <Input
            label="我的接力笔记"
            value={item.body}
            set={(body) => edit({ body })}
            multi={6}
            max={16000}
          />
          <Input
            label="下一步做什么"
            value={item.cursor}
            set={(cursor) => edit({ cursor })}
            max={240}
          />
        </fieldset>
        <div className="stack">
          {conflict && (
            <div className="sheet stack">
              <h2>另一端 · 第 {conflict.rev} 版</h2>
              <p>
                {conflict.item.device} 也保存了修改。下方只列出不同项，未选择的项会沿用当前输入。
              </p>
              {(Object.keys(differences) as (keyof typeof differences)[])
                .filter((k) => item[k] !== conflict.item[k])
                .map((k) => (
                  <div key={k} className="studio-invite stack">
                    <b>{differences[k]}</b>
                    <p>{conflict.item[k] || '（空）'}</p>
                    <button className="outline" onClick={() => edit({ [k]: conflict.item[k] })}>
                      采用对方{differences[k]}
                    </button>
                    {k === 'body' && item.body.length + conflict.item.body.length + 2 <= 16000 && (
                      <button
                        className="link"
                        onClick={() => edit({ body: item.body + '\n\n' + conflict.item.body })}
                      >
                        把两份笔记并列
                      </button>
                    )}
                  </div>
                ))}
              <button
                className="primary"
                onClick={() => {
                  put({ ...p, base: conflict.rev, op: crypto.randomUUID() })
                  mark(true)
                  set(null)
                  say('核对完成，点击“同步此稿”发布新版本。')
                }}
              >
                按当前输入结束核对
              </button>
              <button className="link" onClick={fork}>
                把本机版另存一份
              </button>
            </div>
          )}
          <section className="studio-draft stack">
            <small>仅限普通资料。内容在本机加密，不传恢复码。</small>
            <p role="status">{last}</p>
            <small>
              {local === p.op && dirty
                ? '本机草稿已加密保存'
                : dirty
                  ? '等待本机落盘'
                  : '没有待传修改'}
            </small>
            {!removed && !conflict && (
              <>
                <label className="studio-check">
                  <input
                    type="checkbox"
                    checked={auto}
                    onChange={(e) => toggle(e.target.checked)}
                  />
                  在本页自动同步此稿，重连时先核对版本
                </label>
                <button
                  className="primary"
                  disabled={!dirty || busy || !item.title.trim()}
                  onClick={() => sync(true)}
                >
                  同步此稿
                </button>
                <button className="outline" disabled={busy} onClick={() => sync(false)}>
                  核对云端
                </button>
              </>
            )}
            {removed && (
              <button className="outline" onClick={fork}>
                保留为另一份私人稿
              </button>
            )}
          </section>
          {!removed && !conflict && (
            <button
              className="outline"
              disabled={busy || dirty || !p.base}
              onClick={async () => {
                if (
                  !confirm(
                    '将标题、原句和笔记另存可在本浏览器阅读的普通资料？不沿用接力稿加密，删除云端稿也不会移除这份副本。',
                  )
                )
                  return
                const e = initial(item.title, {
                  text: item.source,
                  note: [item.body, item.cursor].filter(Boolean).join('\n'),
                  sourceName: '本人接力稿 · 第 ' + p.base + ' 版',
                })
                if (await add([e])) {
                  notice('已另存为独立资料')
                  go('item/' + e.id)
                }
              }}
            >
              另存到本机学习
            </button>
          )}
          {p.base > 0 && !dirty && !removed && (
            <button
              className="link studio-danger"
              disabled={busy}
              onClick={async () => {
                if (
                  !confirm('删除这个接力稿的服务端正文？其他设备上已保存的本地副本不会一并消失。')
                )
                  return
                wait(true)
                toggle(false)
                try {
                  await trashPad(lock, item.id, p.base)
                  done()
                } catch (e) {
                  error(e)
                  wait(false)
                }
              }}
            >
              删除这份云端稿
            </button>
          )}
        </div>
      </div>
    </section>
  )
}

function Shelf({ seat, lock, exit }: { seat: Seat; lock: Lock; exit: () => void }) {
  const [active, set] = useState<Started | null>(null)
  const [rows, list] = useState<PadHead[]>([]),
    [mine, update] = useState<Pending[]>([]),
    [msg, say] = useState('')
  const [names, fill] = useState<Record<string, string>>({})
  const [limit, count] = useState(10)
  const me = seat.me.devices.find((d) => d.id === seat.me.device)?.label || '我的设备'
  const seq = useRef(0)
  const refresh = useCallback(async () => {
    const n = ++seq.current
    try {
      const copies = await localCopies(lock)
      if (n !== seq.current) return
      update(copies.list)
      say(copies.skipped ? '部分本机草稿无法校验，未删除。' : '')
      const tips = (await headers(lock)).filter((v) => !v.removed)
      if (n !== seq.current) return
      list(tips)
      fill({})
      for (const h of tips.slice(0, limit)) {
        if (n !== seq.current) return
        const v = await readPad(lock, h.id)
        if (n === seq.current) fill((old) => ({ ...old, [h.id]: v.item.title }))
      }
    } catch (e) {
      if (n !== seq.current) return
      if (e instanceof StudioError && e.code === 401) seat.fail(e)
      else say('云端暂时不可读。本机草稿仍可继续。')
    }
  }, [seat.fail, lock, limit])
  useEffect(() => {
    if (!active) void refresh()
    return () => {
      seq.current++
    }
  }, [active, refresh])
  if (active) return <Writing seat={seat} lock={lock} start={active} done={() => set(null)} />
  return (
    <div className="stack">
      <div className="spread">
        <h2>我的接力稿</h2>
        <button className="link" onClick={exit}>
          <LockKeyhole />
          锁定接力区
        </button>
      </div>
      <p>
        只接力独立文字稿。标题在本机解密，不会扫描或上传资料库。草稿使用恢复码加密，清理浏览器数据前先同步。
      </p>
      {msg && <Banner tone="warn">{msg}</Banner>}
      <div className="studio-columns">
        <section className="stack">
          <button className="primary" onClick={() => set({ item: createPad(me), base: 0 })}>
            <NotebookPen />
            新建接力稿
          </button>
          <div className="spread">
            <h3>已同步 · {rows.length}</h3>
            <button className="link" onClick={refresh}>
              <RefreshCw />
              刷新接力稿
            </button>
          </div>
          {rows.slice(0, limit).map((h) => (
            <button
              className="studio-entry"
              key={h.id}
              onClick={async () => {
                try {
                  const v = await readPad(lock, h.id)
                  set({ item: v.item, base: v.rev })
                } catch (e) {
                  seat.fail(e)
                }
              }}
            >
              <span>
                <small>
                  第 {h.rev} 版 · {when(h.updated)}
                </small>
                <b>{names[h.id] || '加密稿 ' + h.id.slice(0, 8)}</b>
              </span>
              <ChevronRight />
            </button>
          ))}
          {limit < rows.length && (
            <button className="link" onClick={() => count(limit + 10)}>
              再读十份
            </button>
          )}
        </section>
        <section className="sheet stack">
          <h3>待同步的本机草稿 · {mine.length}</h3>
          {mine.map((x) => (
            <div key={x.op} className="studio-item">
              <button
                className="link"
                onClick={() => set({ item: x.item, base: x.base, saved: x })}
              >
                {x.item.title || '无标题草稿'} · 本机
              </button>
              <button
                className="link studio-danger"
                onClick={() => {
                  if (confirm('永久丢弃未同步的输入？')) {
                    forget(lock.s, x.op)
                    void refresh()
                  }
                }}
              >
                丢弃
              </button>
            </div>
          ))}
          <small>
            请在私人设备上解锁。切换页面会锁定接力区，登录口令与恢复码分开保管。已同步内容不会自动写进普通资料库。
          </small>
        </section>
      </div>
    </div>
  )
}

export default function PadPage({ seat }: { seat: Seat }) {
  const [lock, set] = useState<Lock | null>(null),
    [raw, type] = useState(''),
    [created, make] = useState(''),
    [msg, say] = useState(''),
    [busy, wait] = useState(false)
  const proof = seat.me.proof
  async function enter() {
    if (busy) return
    if (!proof && (!created || created !== raw.trim())) {
      say('两次恢复码不一致。')
      return
    }
    wait(true)
    say('')
    try {
      const key = await unlock(seat.s, raw, proof)
      make('')
      type('')
      if (!proof) await seat.refresh()
      set(key)
    } catch (e) {
      if (e instanceof StudioError) seat.fail(e)
      else say((e as Error).message)
    } finally {
      wait(false)
    }
  }
  if (lock) return <Shelf seat={seat} lock={lock} exit={() => set(null)} />
  return (
    <div className="studio-columns">
      <section className="studio-splash">
        <LockKeyhole />
        <h2>接着写上次的稿</h2>
        <p>
          这片空间只认你的恢复码。每次打开都要重新解锁，服务端只存密文和同步所需的账号、设备、编号、版本、大小和时间。
        </p>
        <p>
          遗失恢复码后，登录也无法解开旧稿。请离线保管，不要发到共读室。任何拿到恢复码和密文的人都可能读取原文。
        </p>
      </section>
      <section className="sheet stack">
        <h2>{proof ? '在此设备解锁' : '首次启用'}</h2>
        {!proof &&
          (!created ? (
            <button className="outline" onClick={() => make(recovery())}>
              生成个人恢复码
            </button>
          ) : (
            <>
              <small>仅显示这一次。请单独保存下方 43 位字符。</small>
              <code className="studio-code">{created}</code>
            </>
          ))}
        {(!!proof || !!created) && (
          <>
            <Input
              label={proof ? '输入恢复码' : '再次输入已保存的恢复码'}
              type="password"
              value={raw}
              set={type}
              max={60}
            />
            {msg && <Banner tone="warn">{msg}</Banner>}
            <button className="primary" disabled={busy || !raw.trim()} onClick={enter}>
              {proof ? '解锁接力稿' : '验证并启用'}
            </button>
          </>
        )}
      </section>
    </div>
  )
}
