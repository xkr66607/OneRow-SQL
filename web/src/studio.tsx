import { useEffect, useState, useCallback, useRef } from 'react'
import {
  ArrowUpRight,
  ChevronRight,
  KeyRound,
  UsersRound,
  LockKeyhole,
  Plus,
  RefreshCw,
} from 'lucide-react'
import { useApp, Title, Banner, Input, Modal, usePrevent } from './ui.tsx'
import {
  account,
  signed,
  entryList,
  board,
  roles,
  logLabels,
  preview,
  nickname,
  request,
  acknowledgement,
  serviceAddress,
  StudioError,
  type Studio,
  type UserInfo,
} from './studio-client.ts'
import { forgetAll } from './pad-sync.ts'
import BoardPage from './board-page.tsx'
import PadPage from './pad-page.tsx'
import './studio.css'
import type { z } from 'zod'

type Logged = { s: Studio; me: UserInfo }
let active: Logged | null = null
const start = 'http://127.0.0.1:8789'
type Access = z.infer<typeof preview>
type List = z.infer<typeof entryList>
export type Fail = (e: unknown) => void
export type Seat = { s: Studio; me: UserInfo; fail: Fail; refresh: () => Promise<void> }
const when = (n: number) => new Date(n).toLocaleString('zh-CN', { hour12: false })

function Login({ success }: { success: (v: Logged) => void }) {
  const [url, set] = useState(start)
  const [login, setName] = useState(''),
    [password, secret] = useState(''),
    [device, name] = useState('我的浏览器')
  const [alias, nick] = useState(''),
    [reg, mode] = useState(false),
    [invite, code] = useState('')
  const [busy, wait] = useState(false),
    [error, bad] = useState(''),
    [trust, check] = useState(false)
  const pending = useRef<AbortController | null>(null)
  useEffect(() => () => pending.current?.abort(), [])
  async function connect() {
    if (busy || !trust) return
    wait(true)
    bad('')
    const target = new AbortController()
    pending.current = target
    try {
      const base = serviceAddress(url)
      if (!/^[a-zA-Z0-9][a-zA-Z0-9._-]{3,35}$/.test(login.trim()))
        throw Error('账号用 4 至 36 位字母、数字或 . _ - ，首位为字母或数字。')
      if (password.trim().length < 12) throw Error('请使用至少 12 位独立密码。')
      const given = await request(
        { url: base, token: '' },
        reg ? 'register' : 'login',
        { login, password, device, ...(reg ? { alias, enroll: invite.trim() } : {}) },
        signed,
        target.signal,
      )
      if (target.signal.aborted) return
      const { token, ...me } = given
      secret('')
      code('')
      success({ s: { url: base, token, user: me.user }, me })
    } catch (e) {
      bad((e as Error).message)
    } finally {
      wait(false)
    }
  }
  return (
    <div className="studio-login">
      <div className="studio-splash">
        <span className="studio-kicker">自托管 · 可选服务</span>
        <h2>
          同读一份原文
          <br />
          各自留下判断
        </h2>
        <p>
          <UsersRound /> 共读、分工、署名合并，双方确认后才能查看。
        </p>
        <p>
          <LockKeyhole /> 私人接力稿另用恢复码加密，服务端无法直接阅读。
        </p>
        <p>无需账号就能使用本机学习。本站不提供公共账号服务器，也不会搬走已有资料。</p>
        <details>
          <summary>如何启用测试服务</summary>
          <p>
            开发者下载源码后，在可信电脑安装 Node.js 24，设置 STUDIO_WEB_ORIGIN 为{' '}
            <b>{location.origin}</b>，运行 <code>npm --prefix server run studio</code>
            。在另一个私人终端用 <code>npm --prefix server run enroll</code>{' '}
            获取注册口令。远程访问需独立部署 HTTPS。
          </p>
        </details>
      </div>
      <div className="sheet stack">
        <div className="studio-tabs">
          {['登录', '注册'].map((v, i) => (
            <button
              key={v}
              aria-pressed={reg === !!i}
              disabled={busy}
              onClick={() => {
                mode(!!i)
                bad('')
                secret('')
                code('')
              }}
            >
              {v}
            </button>
          ))}
        </div>
        <Input
          label="共读服务地址"
          value={url}
          set={(v) => {
            set(v)
            check(false)
          }}
          max={300}
        />
        {reg && (
          <Input
            label="服务注册口令"
            type="password"
            value={invite}
            set={code}
            max={100}
            help="由服务管理员提供，和共读邀请码分开。"
          />
        )}
        <Input
          label="个人账号"
          value={login}
          set={setName}
          max={36}
          placeholder="4 至 36 位英文或数字"
        />
        {reg && <Input label="组内称呼" value={alias} set={nick} max={28} placeholder="使用化名" />}
        <Input
          label="独立密码"
          type="password"
          value={password}
          set={secret}
          max={128}
          help="至少 12 位。不支持密码找回，请自行妥善保存。"
        />
        <Input label="本机名称" value={device} set={name} max={40} />
        <label className="studio-check">
          <input type="checkbox" checked={trust} onChange={(e) => check(e.target.checked)} />
          我信任这个服务地址。账号、设备名和共读内容由它处理，仅在此标签页内保持登录。
        </label>
        {error && <Banner tone="warn">{error}</Banner>}
        <button
          className="primary"
          disabled={
            busy ||
            !trust ||
            !device.trim() ||
            !login.trim() ||
            !password ||
            (reg && (!alias.trim() || !invite.trim()))
          }
          onClick={connect}
        >
          <KeyRound />
          {busy ? '正在核验' : reg ? '创建个人账号' : '登录服务'}
        </button>
      </div>
    </div>
  )
}

function Devices({ seat, clear }: { seat: Seat; clear: () => void }) {
  const { s, me, fail, refresh } = seat
  const [password, set] = useState(''),
    [erase, show] = useState(false)
  const [busy, wait] = useState(false)
  async function end(action: 'erase' | 'logout' | 'revoke', device = '') {
    wait(true)
    try {
      await request(s, action, action === 'erase' ? { password } : { device }, acknowledgement)
      if (action === 'erase') {
        try {
          forgetAll(s)
        } finally {
          clear()
        }
      } else if (action === 'logout') clear()
      else await refresh()
    } catch (e) {
      if (action === 'erase' && e instanceof StudioError && e.code === 401) set('')
      fail(e)
    } finally {
      wait(false)
    }
  }
  return (
    <div className="studio-columns">
      <section className="sheet stack">
        <div className="spread">
          <h2>登录设备</h2>
          <button className="link" onClick={refresh}>
            <RefreshCw />
            更新清单
          </button>
        </div>
        <small>
          {s.url} · {me.login}
        </small>
        {me.devices.map((d) => (
          <div className="studio-item" key={d.id}>
            <div>
              <b>
                {d.label}
                {d.id === me.device ? ' · 此设备' : ''}
              </b>
              <small>最近活动 {when(d.seen)}</small>
            </div>
            {d.id !== me.device && (
              <button
                className="link"
                disabled={busy}
                onClick={() => {
                  if (confirm('终止设备 ' + d.label + ' 的登录？已另存的副本无法远程擦除。'))
                    void end('revoke', d.id)
                }}
              >
                终止登录
              </button>
            )}
          </div>
        ))}
        <button className="outline" disabled={busy} onClick={() => end('logout')}>
          退出本机登录
        </button>
        <button className="link" onClick={clear}>
          只清除此标签页凭据
        </button>
        <small>清除凭据不会终止服务端会话。失联设备可在其他终端撤销。已保存的本地副本仍在。</small>
        <button className="link studio-danger" onClick={() => show(true)}>
          申请注销账号
        </button>
      </section>
      <section className="sheet stack">
        <h2>近期账号活动</h2>
        {me.events.map((event, i) => (
          <div className="spread" key={i}>
            <span>{logLabels[event.kind] || '操作'}</span>
            <small>{when(event.at)}</small>
          </div>
        ))}
      </section>
      {erase && (
        <Modal
          title="注销这个服务账号？"
          onClose={() => {
            set('')
            show(false)
          }}
        >
          <div className="stack">
            <p>
              将立即删除所有会话、服务端私人接力稿和你创建的房间，清除此浏览器内该账号的接力草稿。其他房间中授权合并的内容会匿名保留至到期。已有离线副本和本机资料库不变。不可恢复。
            </p>
            <Input label="重新输入账号密码" type="password" value={password} set={set} max={128} />
            <button
              className="outline studio-danger"
              disabled={busy || password.length < 12}
              onClick={() => end('erase')}
            >
              确认永久注销
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}

function Create({
  seat,
  close,
  open,
}: {
  seat: Seat
  close: () => void
  open: (id: string) => void
}) {
  const { lib } = useApp()
  const [card, mode] = useState(false),
    [title, name] = useState(''),
    [source, label] = useState(''),
    [body, type] = useState(''),
    [days, period] = useState(7)
  const [allow, agree] = useState(false),
    [busy, wait] = useState(false),
    [error, say] = useState('')
  const [room] = useState(() => crypto.randomUUID())
  const [selected, pick] = useState('')
  const eligible = lib.entries.filter(
    (x) =>
      !x.archived &&
      !x.local &&
      !x.verify &&
      !x.film &&
      x.kind === 'note' &&
      x.prompt.length <= 1800 &&
      !x.media,
  )
  const base = eligible.find((x) => x.id === selected)
  const raw = card && selected ? base?.prompt || '' : body
  usePrevent(title || raw ? '未发布的分享草稿将丢失，确认离开？' : '')
  async function create() {
    if (!raw || !allow || busy) return
    wait(true)
    say('')
    try {
      const r = await request(
        seat.s,
        'createRoom',
        { room, title, source, body: raw, mode: card ? 'card' : 'room', days },
        board,
      )
      close()
      open(r.id)
    } catch (e) {
      say((e as Error).message)
      if (e instanceof StudioError && e.code === 401) seat.fail(e)
    } finally {
      wait(false)
    }
  }
  const toggle = (v: boolean) => {
    if (v === card || busy) return
    mode(v)
    type('')
    pick('')
    agree(false)
    label('')
    name('')
  }
  return (
    <Modal
      title="准备分享范围"
      wide
      onClose={() => {
        if (!busy && (!(raw || title) || confirm('丢弃未发布的草稿？'))) close()
      }}
    >
      <div className="stack" onChangeCapture={() => agree(false)}>
        <div className="studio-tabs">
          <button aria-pressed={!card} onClick={() => toggle(false)}>
            共读一份原文
          </button>
          <button aria-pressed={card} onClick={() => toggle(true)}>
            只分享题面
          </button>
        </div>
        <Input
          label="邀请标题"
          value={title}
          set={name}
          max={72}
          help="对方确认前可见，请勿填写敏感信息。"
        />
        <Input
          label="来源与版本"
          value={source}
          set={label}
          max={100}
          placeholder="自己的实验记录 · 第二次测量"
        />
        {card && (
          <label className="field">
            选择普通文字题
            <select
              aria-label="选择普通文字题"
              value={selected}
              onChange={(e) => pick(e.target.value)}
            >
              <option value="">手动填写</option>
              {eligible.map((x) => (
                <option value={x.id} key={x.id}>
                  {x.prompt.slice(0, 72)}
                </option>
              ))}
            </select>
          </label>
        )}
        {!card || !selected ? (
          <Input
            label={card ? '只发这道题' : '共读正文'}
            multi={6}
            value={body}
            set={type}
            max={card ? 1800 : 12000}
            placeholder={card ? '不含答案或提示' : '一行一段，最多 160 段。'}
          />
        ) : (
          <blockquote className="studio-quote">{raw || '原题权限已改变，不能发送。'}</blockquote>
        )}
        {card ? (
          <Banner>仅读 15 分钟。不会附带笔记、答案和附件，请核对题面本身未泄露答案。</Banner>
        ) : (
          <label className="field">
            留存期限
            <select
              aria-label="留存期限"
              value={days}
              onChange={(e) => period(Number(e.target.value))}
            >
              {[1, 7, 30].map((v) => (
                <option value={v} key={v}>
                  {v} 天
                </option>
              ))}
            </select>
          </label>
        )}
        <small>
          共读只保存上方快照，不跟随私人原稿修改。服务端可处理正文，不提供 AI
          调用或导出入口。撤销不影响他人自行保存的副本。
        </small>
        <label className="studio-check">
          <input type="checkbox" checked={allow} onChange={(e) => agree(e.target.checked)} />
          我有权分享，已去除私人和受限内容，同意将以上内容交给此服务。
        </label>
        {error && <Banner tone="warn">{error}</Banner>}
        <button
          className="primary"
          disabled={busy || !title.trim() || !source.trim() || !raw.trim() || !allow}
          onClick={create}
        >
          {card ? '创建限时题面' : '创建共读室'}
        </button>
      </div>
    </Modal>
  )
}

function Lobby({ seat, open }: { seat: Seat; open: (id: string) => void }) {
  const { s, me, fail } = seat
  const [creating, set] = useState(false),
    [value, code] = useState(''),
    [view, show] = useState<Access | null>(null)
  const [list, sync] = useState<List | null>(null),
    [busy, wait] = useState(false),
    [notice, say] = useState('')
  const seq = useRef(0)
  const refresh = useCallback(async () => {
    const n = ++seq.current
    try {
      const v = await request(s, 'rooms', {}, entryList)
      if (n === seq.current) sync(v)
    } catch (e) {
      if (n === seq.current) {
        sync(null)
        fail(e)
      }
    }
  }, [s, fail])
  useEffect(() => {
    const update = () => {
      if (document.hidden) {
        seq.current++
        sync(null)
        show(null)
      } else void refresh()
    }
    update()
    const t = setInterval(() => {
      if (!document.hidden) void refresh()
    }, 7000)
    document.addEventListener('visibilitychange', update)
    return () => {
      seq.current++
      clearInterval(t)
      document.removeEventListener('visibilitychange', update)
    }
  }, [refresh])
  async function check(join = false) {
    if (busy) return
    wait(true)
    say('')
    try {
      const r = await request(
        s,
        join ? 'request' : 'peek',
        { code: value, invite: view?.invite, accept: join },
        preview,
      )
      if (join) {
        code('')
        show(null)
        say('等待对方核对称呼并确认。批准前不会传送正文。')
        await refresh()
      } else show(r)
    } catch (e) {
      show(null)
      fail(e)
    } finally {
      wait(false)
    }
  }
  return (
    <div className="studio-columns">
      <section className="stack">
        <div className="spread">
          <h2>共读与限时题面</h2>
          <button className="link" onClick={refresh}>
            <RefreshCw />
            刷新列表
          </button>
        </div>
        <button className="primary" onClick={() => set(true)}>
          <Plus />
          发起共读或分享
        </button>
        {list?.rooms.map((r) => (
          <button className="studio-entry" key={r.id} onClick={() => open(r.id)}>
            <span>
              <small>
                {r.mode === 'card' ? '限时题面' : roles[r.access]} · {when(r.expires)} 到期
              </small>
              <strong>{r.title}</strong>
            </span>
            <ChevronRight />
          </button>
        ))}
        {list && !list.rooms.length && (
          <p>还没有参与的共读。可以邀请同学，或输入对方当面出示的短时码。</p>
        )}
      </section>
      <section className="sheet stack">
        <h2>当面核对</h2>
        <small>我的称呼　{nickname(me.alias, me.user)}</small>
        <Input
          label="共读邀请码"
          value={value}
          set={(v) => {
            code(v)
            show(null)
            say('')
          }}
          max={40}
        />
        <button className="outline" disabled={!value.trim() || busy} onClick={() => check()}>
          先看邀请范围
        </button>
        {view && (
          <div className="studio-draft stack">
            <h3>{view.title}</h3>
            <p>
              {nickname(view.alias, view.host)} 邀请你
              {view.mode === 'card' ? '查看一道题' : '读 ' + view.count + ' 段原文'} ·{' '}
              {roles[view.access]}
            </p>
            <small>{when(view.expires)} 前有效。申请只发送你的化名和账号标识。</small>
            <button className="primary" disabled={busy} onClick={() => check(true)}>
              核对无误，申请加入
            </button>
            <button
              className="link"
              onClick={() => {
                show(null)
                code('')
              }}
            >
              拒绝并清空
            </button>
          </div>
        )}
        {notice && <Banner>{notice}</Banner>}
        {list?.waiting.map((v) => (
          <div className="studio-item" key={v.id}>
            <span>
              等待确认 · {roles[v.access]}
              <small>{when(v.expires)} 到期</small>
            </span>
            <button
              className="link"
              onClick={async () => {
                try {
                  await request(s, 'cancel', { invite: v.id }, acknowledgement)
                  say('申请已取消。')
                  await refresh()
                } catch (e) {
                  fail(e)
                }
              }}
            >
              取消申请
            </button>
          </div>
        ))}
        <small>邀请码通过当面展示或私下传递。服务不使用定位、通讯录或自动发现。</small>
      </section>
      {creating && <Create seat={seat} close={() => set(false)} open={open} />}
    </div>
  )
}

export default function StudioPage() {
  const { go, route, id, block } = useApp()
  const [logged, set] = useState<Logged | null>(active)
  const [message, say] = useState('')
  const clear = useCallback(() => {
    active = null
    set(null)
  }, [])
  const fail = useCallback(
    (e: unknown) => {
      if (e instanceof StudioError && e.code === 401) clear()
      say(e instanceof Error ? e.message : '操作中断，请刷新核对。')
    },
    [clear],
  )
  const s = logged?.s
  const refresh = useCallback(async () => {
    if (!s) return
    try {
      const me = await request(s, 'self', {}, account)
      if (active?.s === s) {
        active = { s, me }
        set(active)
      }
    } catch (e) {
      if (active?.s === s) fail(e)
    }
  }, [s, fail])
  useEffect(() => {
    if (s) void refresh()
  }, [refresh, s, route])
  const seat = logged ? { ...logged, fail, refresh } : null
  const section = route === 'room' ? 'studio' : route
  return (
    <div className="studio-page stack">
      <Title
        title={route === 'room' ? '小组共读' : '协作与接力'}
        back={route === 'room' ? 'studio' : 'projects'}
        subtitle={logged ? nickname(logged.me.alias, logged.me.user) : '本地资料继续保存在本机。'}
      >
        {logged && route !== 'devices' && (
          <button className="link" onClick={() => go('devices')}>
            管理设备
            <ArrowUpRight />
          </button>
        )}
      </Title>
      {seat && (
        <div className="studio-tabs">
          {(
            [
              ['studio', '共读室'],
              ['pads', '私人接力'],
              ['devices', '账号'],
            ] as const
          ).map(([key, label]) => (
            <button
              key={key}
              aria-pressed={section === key}
              onClick={() => {
                say('')
                go(key)
              }}
            >
              {key === 'studio' && <UsersRound />}
              {label}
            </button>
          ))}
        </div>
      )}
      {message && (
        <div className="studio-warn" role="alert">
          {message}
          <button className="link" onClick={() => say('')}>
            关闭提示
          </button>
        </div>
      )}
      {!seat ? (
        <Login
          success={(v) => {
            active = v
            set(v)
            say('')
          }}
        />
      ) : route === 'devices' ? (
        <Devices seat={seat} clear={clear} />
      ) : route === 'pads' ? (
        <PadPage seat={seat} />
      ) : route === 'room' ? (
        <BoardPage key={id} seat={seat} id={id} />
      ) : (
        <Lobby
          seat={seat}
          open={(key) => {
            block('')
            go('room/' + key)
          }}
        />
      )}
    </div>
  )
}
