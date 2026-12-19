import { useEffect, useRef, useState } from 'react'
import { LockKeyhole, Plus, ShieldCheck, ArrowRight, Trash2, Eye, EyeOff } from 'lucide-react'
import { Title, Modal, Banner, useApp } from './ui.tsx'
import {
  autoLock,
  readCards,
  openCards,
  LocalSession,
  changed,
  type LockedNote,
  type PrivateCards,
} from './locker.ts'
import { stamp } from './model.ts'
import './locker.css'

function PrivateDesk({ session, lock }: { session: LocalSession; lock: () => void }) {
  const [cards, show] = useState(session.current.cards)
  const [id, select] = useState(''),
    [q, find] = useState(''),
    [asking, quiz] = useState(false),
    [answer, write] = useState(''),
    [see, reveal] = useState(false)
  const [confirm, request] = useState(false),
    [state, update] = useState('已加密保存')
  const latest = useRef(0)
  const selected = cards.list.find((v) => v.id === id)
  const filtered = cards.list.filter((v) =>
    [v.cue, v.body].some((s) => s.toLowerCase().includes(q.trim().toLowerCase())),
  )
  function save(next: PrivateCards) {
    show(next)
    const at = ++latest.current
    update('正在加密…')
    session
      .write(next)
      .then(() => {
        if (latest.current === at) update('已加密保存')
      })
      .catch(() => update('未写入。其他窗口或磁盘状态有变，新输入仅在当前页面。请勿继续录入。'))
  }
  function edit(v: LockedNote) {
    save(changed(cards, v))
  }
  function open(x: string) {
    select(x)
    quiz(false)
    write('')
    reveal(false)
  }
  function create() {
    const item = { id: crypto.randomUUID(), cue: '', body: '', updated: Date.now() }
    edit(item)
    open(item.id)
  }
  const blocked = state.startsWith('未写入')
  return (
    <div className="stack">
      <div className="safe-top">
        <span role="status" className={blocked ? 'safe-fail' : ''}>
          {state}
        </span>
        <button className="outline" onClick={lock}>
          <LockKeyhole />
          立即上锁
        </button>
      </div>
      {selected ? (
        <section className="stack">
          <div className="spread">
            <button className="link" onClick={() => open('')}>
              返回夹内目录
            </button>
            <button
              className="icon"
              aria-label="删除本张"
              onClick={() => request(true)}
              disabled={blocked}
            >
              <Trash2 />
            </button>
          </div>
          {asking ? (
            <>
              <h2>{selected.cue || '试着复述这张卡'}</h2>
              <label className="field">
                先凭记忆写下回答
                <textarea
                  rows={4}
                  maxLength={12000}
                  autoComplete="off"
                  spellCheck={false}
                  autoCorrect="off"
                  value={answer}
                  onChange={(ev) => write(ev.target.value)}
                />
              </label>
              <small>本次回答只用于自己对照。退出练习或上锁即清除，不计分。</small>
              <button className="primary" onClick={() => reveal(!see)}>
                {see ? (
                  <>
                    <EyeOff />
                    合起原文
                  </>
                ) : (
                  <>
                    <Eye />
                    对照原文
                  </>
                )}
              </button>
              {see && <blockquote>{selected.body}</blockquote>}
              <button className="link" onClick={() => open(id)}>
                结束本次自测
              </button>
            </>
          ) : (
            <>
              <label className="field">
                问题或标题
                <input
                  aria-label="问题或标题"
                  autoComplete="off"
                  autoCorrect="off"
                  spellCheck={false}
                  maxLength={160}
                  placeholder="如，为什么第二次访谈换了问法？"
                  value={selected.cue}
                  disabled={blocked}
                  onChange={(ev) => edit({ ...selected, cue: ev.target.value })}
                />
              </label>
              <label className="field">
                保密正文
                <textarea
                  aria-label="保密正文"
                  rows={9}
                  maxLength={12000}
                  autoComplete="off"
                  spellCheck={false}
                  autoCorrect="off"
                  value={selected.body}
                  disabled={blocked}
                  onChange={(ev) => edit({ ...selected, body: ev.target.value })}
                />
              </label>
              <small>{selected.body.length} / 12000　看到“已加密保存”再关闭浏览器。</small>
              <button
                className="primary"
                onClick={() => quiz(true)}
                disabled={!selected.body.trim() || blocked}
              >
                遮住原文自测
              </button>
            </>
          )}
          {confirm && (
            <Modal title="删除这张私密卡？" onClose={() => request(false)}>
              <div className="stack">
                <p>删除后无法通过普通备份找回，其余卡片会保留。</p>
                <button className="outline" onClick={() => request(false)}>
                  取消
                </button>
                <button
                  className="primary"
                  onClick={() => {
                    save({ list: cards.list.filter((e) => e.id !== id) })
                    request(false)
                    open('')
                  }}
                >
                  确认删除本张
                </button>
              </div>
            </Modal>
          )}
        </section>
      ) : (
        <>
          <div className="spread">
            <h2>私密卡片 · {cards.list.length}</h2>
            <button
              className="primary"
              onClick={create}
              disabled={cards.list.length >= 80 || blocked}
            >
              <Plus />
              新建私密卡
            </button>
          </div>
          {!cards.list.length ? (
            <div className="safe-tip">
              <ShieldCheck />
              <div>
                <b>独立存放，使用口令打开</b>
                <p>
                  可以写个人反思或获准保存的采访要点。这里的文字不进入资料库、AI、同步或普通备份。最多
                  80 张。
                </p>
              </div>
            </div>
          ) : (
            <>
              <input
                type="search"
                aria-label="仅在夹内查找"
                placeholder="仅在夹内查找"
                spellCheck={false}
                autoComplete="off"
                value={q}
                onChange={(ev) => find(ev.target.value)}
              />
              {filtered.map((v, i) => (
                <button className="safe-item" key={v.id} onClick={() => open(v.id)}>
                  <span>
                    {v.cue || '未命名卡片 ' + (i + 1)}
                    <small>{stamp(v.updated)}</small>
                  </span>
                  <ArrowRight />
                </button>
              ))}
              {!filtered.length && <p>没有匹配的私密卡片。</p>}
            </>
          )}
        </>
      )}
    </div>
  )
}
export default function LockerPage() {
  const { notice } = useApp()
  const [exists, mark] = useState<boolean>(),
    [busy, progress] = useState(false),
    [error, warn] = useState('')
  const [current, set] = useState<LocalSession>()
  const token = useRef(0),
    active = useRef<LocalSession | undefined>(undefined),
    pending = useRef(false),
    root = useRef<HTMLDivElement>(null)
  const [password, entry] = useState(''),
    [repeat, confirm] = useState(''),
    [agree, permit] = useState(false)
  function clean() {
    entry('')
    confirm('')
    permit(false)
  }
  async function refresh(n: number) {
    try {
      const b = await readCards()
      if (n === token.current) mark(b !== undefined)
    } catch {
      if (n === token.current) warn('无法读取本机保密夹，检查浏览器的站点存储权限。')
    }
  }
  function lock() {
    const n = ++token.current,
      s = active.current
    active.current = undefined
    pending.current = false
    set(undefined)
    progress(false)
    clean()
    if (s) {
      mark(true)
      void s.complete().catch(() => {
        if (n === token.current) warn('有改动未加密保存，请重新打开核对。')
      })
    } else void refresh(n)
  }
  useEffect(() => {
    void refresh(token.current)
    let timer: number,
      deadline = Date.now() + autoLock
    function hide() {
      if (root.current) root.current.style.visibility = 'hidden'
      lock()
    }
    function reset() {
      if (document.hidden) return
      if (Date.now() > deadline && active.current) lock()
      if (root.current) root.current.style.visibility = 'visible'
      deadline = Date.now() + autoLock
      window.clearTimeout(timer)
      timer = window.setTimeout(lock, autoLock)
    }
    function visible() {
      if (document.hidden) hide()
      else reset()
    }
    const actions = ['pointerdown', 'keydown', 'input', 'wheel', 'touchstart', 'focus']
    actions.forEach((k) => window.addEventListener(k, reset, { passive: true }))
    document.addEventListener('visibilitychange', visible)
    document.addEventListener('freeze', hide)
    document.addEventListener('resume', visible)
    window.addEventListener('blur', hide)
    window.addEventListener('pagehide', hide)
    window.addEventListener('pageshow', visible)
    reset()
    return () => {
      window.clearTimeout(timer)
      token.current++
      active.current = undefined
      actions.forEach((k) => window.removeEventListener(k, reset))
      document.removeEventListener('visibilitychange', visible)
      document.removeEventListener('freeze', hide)
      document.removeEventListener('resume', visible)
      window.removeEventListener('blur', hide)
      window.removeEventListener('pagehide', hide)
      window.removeEventListener('pageshow', visible)
    }
  }, [])
  async function unlock() {
    if (pending.current || exists === undefined || document.hidden) return
    if (password.replace(/\s/g, '').length < 12) {
      warn('口令至少需要 12 个非空白字符。')
      return
    }
    if (!exists && (password !== repeat || !agree)) {
      warn('请核对两次口令，并确认已了解遗失风险。')
      return
    }
    const n = token.current
    pending.current = true
    progress(true)
    warn('')
    try {
      const sealed = await readCards()
      if (n !== token.current) return
      if ((sealed !== undefined) !== exists) {
        mark(!!sealed)
        clean()
        warn('其他窗口已改动保密夹，请重新打开。')
        return
      }
      const session = new LocalSession(await openCards(password, sealed))
      if (n !== token.current || document.hidden) return
      if (!sealed) await session.write({ list: [] })
      if (n !== token.current || document.hidden) return
      clean()
      mark(true)
      active.current = session
      set(session)
    } catch {
      if (n === token.current) {
        clean()
        void refresh(n)
        warn(
          exists
            ? '口令不匹配或内容无法验证，未改动原件。'
            : '未能创建，请核对其他窗口与存储空间。',
        )
      }
    } finally {
      if (n === token.current) {
        pending.current = false
        progress(false)
      }
    }
  }
  return (
    <div
      className="safe-cards stack"
      ref={root}
      onCopy={(e) => {
        e.preventDefault()
        notice('保密夹不提供复制。')
      }}
      onCut={(e) => e.preventDefault()}
      onDragStart={(e) => e.preventDefault()}
    >
      <Title title="本机保密夹" back="settings" subtitle="独立口令 · 离开窗口或闲置 90 秒上锁" />
      {current ? (
        <PrivateDesk session={current} lock={lock} />
      ) : (
        <form
          className="stack"
          onSubmit={(e) => {
            e.preventDefault()
            void unlock()
          }}
          autoComplete="off"
        >
          <div className="safe-tip">
            <LockKeyhole />
            <div>
              <h2>
                {exists ? '保密夹已锁定' : exists === false ? '创建独立保密夹' : '正在检查本机存储'}
              </h2>
              <p>
                只用于获准保留的文字。夹内记录只保存在本机，不进入全局搜索、AI、同步或普通备份。外部输入法、系统截屏和外拍仍可能留下副本。
              </p>
            </div>
          </div>
          {exists !== undefined && (
            <>
              <label className="field">
                独立口令
                <input
                  type="password"
                  autoComplete="off"
                  placeholder="至少 12 个非空白字符"
                  maxLength={128}
                  value={password}
                  onChange={(ev) => entry(ev.target.value)}
                />
              </label>
              {!exists && (
                <>
                  <label className="field">
                    再输一次口令
                    <input
                      type="password"
                      autoComplete="new-password"
                      value={repeat}
                      maxLength={128}
                      onChange={(ev) => confirm(ev.target.value)}
                    />
                  </label>
                  <label className="safe-check">
                    <input
                      type="checkbox"
                      checked={agree}
                      onChange={(ev) => permit(ev.target.checked)}
                    />
                    我了解遗失口令或清除站点数据后无法恢复，已自行保留原件。
                  </label>
                </>
              )}
              <button className="primary" disabled={busy}>
                {busy ? '正在核对…' : exists ? '解锁保密夹' : '创建并打开'}
              </button>
            </>
          )}
          {error && <Banner tone="bad">{error}</Banner>}
          <small>
            这里与资料库的“仅在本机学习”分开。不会自动迁移、删除或加密资料库里的旧记录。
          </small>
        </form>
      )}
    </div>
  )
}
