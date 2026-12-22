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
  roleName,
  logLabels,
  preview,
  nickname,
  request,
  acknowledgement,
  studyServiceAddress,
  StudioError,
  onSessionLost,
  type Studio,
  type UserInfo,
} from './studio-client.ts'
import { forgetAll } from './pad-sync.ts'
import { closeInvalid, forgetDiscussions, publishDiscussion, watchDiscussions, type Offer } from './discussion.ts'
import { LibraryPanel } from './library-panel.tsx'
import { endLibrary } from './library-sync.ts'
import { enterSpace, inAccountSpace } from './local-space.ts'
import { fingerprint } from './replica.ts'
import BoardPage from './board-page.tsx'
import { QuestionComposer, nearbyNotice } from './nearby-question.tsx'
import PadPage from './pad-page.tsx'
import './studio.css'
import { z } from 'zod'
import { inspectGateway, targetName } from './service.ts'

type Logged = { s: Studio; me: UserInfo }
let active: Logged | null = null
let stopReviews: (() => void) | undefined
let departure = ''
function leaveAccount(reason: string) {
  endLibrary()
  stopReviews?.()
  stopReviews = undefined
  active = null
  departure = reason
  history.replaceState(null, '', '#/studio')
  enterSpace('', true)
}
onSessionLost(session => {
  if (active?.s.token === session.token && active.s.url === session.url) {
    leaveAccount('本机登录已结束。该账号已退出，重新登录可打开原来的学习库。')
  }
})

export function discussionAccess() {
  return !active ? 'login' : active.me.discussionAvailable ? 'ready' : 'upgrade'
}

export async function discuss(offer: Offer, room: string) {
  if (!active?.me.discussionAvailable) throw Error('请登录支持单段评议的服务后重试。')
  const s = active.s
  return publishDiscussion(s, offer, room, () => active?.s === s)
}

export const reviewDiscussions = () => closeInvalid(active?.s)

// Device-only drafts follow the active workspace. Never expose credentials to local tools.
export function localWorkspaceOwner() {
  return active ? JSON.stringify([active.s.url, active.s.user]) : 'device'
}
const integrated = (location.protocol==='https:'&&!location.hostname.endsWith('.github.io'))||
    (location.hostname==='127.0.0.1'&&location.port==='8789')
const start = integrated ? location.origin : ''
type Access = z.infer<typeof preview>
type List = z.infer<typeof entryList>
export type Fail = (e: unknown) => void
export type Seat = { s: Studio; me: UserInfo; fail: Fail; refresh: () => Promise<void> }
const when = (n: number) => new Date(n).toLocaleString('zh-CN', { hour12: false })

function Login({ success }: { success: (v: Logged, owner: string) => void }) {
  const [personal, reuse] = useState(false)
  const [url, set] = useState(start)
  const { go } = useApp()
  const base = studyServiceAddress(url)
  const [login, setName] = useState(''),
    [password, secret] = useState(''),
    [device, name] = useState('我的浏览器')
  const [alias, nick] = useState(''),
    [reg, mode] = useState(false),
    [invite, code] = useState('')
  const [busy, wait] = useState(false),
    [error, bad] = useState(''),
    [trust, check] = useState(false)
  const [reset,resetMode]=useState(false)
  const [recovery,recover]=useState('')
  const [complete,succeed]=useState(false)
  const pending = useRef<AbortController | null>(null)
  useEffect(() => () => pending.current?.abort(), [])
  async function connect() {
    if (busy || !trust || !base || pending.current) return
    wait(true)
    bad('')
    const target = new AbortController()
    pending.current = target
    try {
      if (!/^[a-zA-Z0-9][a-zA-Z0-9._-]{3,35}$/.test(login.trim()))
        throw Error('账号用 4 至 36 位字母、数字或 . _ - ，首位为字母或数字。')
      if (password.trim().length < 12) throw Error('请使用至少 12 位独立密码。')
      if(reset){
        if(!/^[\w-]{43}$/.test(recovery.trim()))throw Error('请填写先前单独保存的登录恢复码。')
        await request({url:base,token:''},'recover',{login,password,recovery:recovery.trim()},acknowledgement,target.signal)
        if(!target.signal.aborted){recover('');secret('');resetMode(false);succeed(true)}
        return
      }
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
      const owner = personal ? '' : await fingerprint(me.user + '\n' + base)
      if (!target.signal.aborted) success({ s: { url: base, token, user: me.user }, me }, owner)
    } catch (e) {
      if (target.signal.aborted) return
      bad(reg&&e instanceof StudioError&&e.code===403?'请核对服务地址和单次注册口令。若上次注册时掉线，先试登录。口令失效请联系管理员重发。':(e as Error).message)
    } finally {
      if (pending.current === target) {
        pending.current = null
        wait(false)
      }
    }
  }
  function cancelLogin() {
    pending.current?.abort()
    pending.current = null
    wait(false)
    secret('')
    recover('')
    code('')
    check(false)
    bad('已停止等待。若刚才在注册或重置密码，请先尝试登录，核对操作是否已生效。')
  }
  return (
    <div className="studio-login">
      <div className="studio-splash">
        <span className="studio-kicker">拾问 · 团队学习服务</span>
        <h2>换台设备接着学</h2>
        <p>用老师或队友提供的地址登录，可开启加密同步、共同批注，或连接团队提供的 AI。</p>
        <button className="guest-course" disabled={busy} onClick={() => go('courses')}>
          先不登录，去找课 <ChevronRight size={17} />
        </button>
        <details>
          <summary>怎样加入团队？</summary>
          <p><UsersRound />首次注册请向管理员领取单次注册口令。已有账号可直接登录。共读邀请只用于加入小组。</p>
          <p><LockKeyhole />私人接力稿另用恢复码加密。共读内容由服务处理，个人资料要先选定范围才能分享。</p>
          <p>
            开发者下载源码后，在可信电脑安装 Node.js 24，设置 STUDIO_WEB_ORIGIN 为{' '}
            <b>{location.origin}</b>，运行 <code>npm --prefix server run studio</code>
            。在另一个私人终端用 <code>npm --prefix server run enroll</code>{' '}
            为每人签发单次口令。如需账号模型，请先配置好服务端，再用 <code>npm --prefix server run study</code> 启动。远程访问需独立部署 HTTPS。
          </p>
        </details>
      </div>
      <div className="sheet stack">
        <fieldset className="studio-gate stack" disabled={busy}>
        <div className="studio-tabs">
          {['登录', '注册'].map((v, i) => (
            <button
              key={v}
              aria-pressed={reg === !!i}
              disabled={busy}
              onClick={() => {
                resetMode(false)
                succeed(false)
                recover('')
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
          placeholder="粘贴团队提供的学习网址"
          value={url}
          set={(v) => {
            if(v!==url){secret('');recover('');code('');bad('');succeed(false)}
            set(v)
            check(false)
          }}
          max={300}
        />
        {url.trim() && !base && <small role="status">请使用团队的 HTTPS 根地址或以 /#/studio 结尾的学习网址。地址里不能有账号、口令或其他参数。</small>}
        {reg && (
          <Input
            label="服务注册口令"
            type="password"
            value={invite}
            set={code}
            max={100}
            help="向管理员单独领取。30 分钟内有效，注册成功后失效。共读邀请码不能用来注册。"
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
          label={reset?"新密码":"独立密码"}
          type="password"
          value={password}
          set={secret}
          max={128}
          help="至少 12 位。登录后可在账号页生成独立的登录恢复码。"
        />
        {reset?<><Input label="登录恢复码" value={recovery} set={recover} max={43} type="password" />
          <small>重置后所有设备退出登录。登录恢复码只能使用一次，无法解开加密资料。</small></>:<Input label="本机名称" value={device} set={name} max={40} />}
        {!reg&&<button type="button" className="link" disabled={busy} onClick={()=>{recover('');secret('');succeed(false);resetMode(!reset);bad('')}}>{reset?'返回登录':'使用登录恢复码重置密码'}</button>}
        {complete&&<p role="status">密码已重置。请使用新密码登录，再生成新恢复码。</p>}
        {!reset && <div className="stack">
          <label className="studio-check"><input type="checkbox" disabled={busy} checked={personal} onChange={e => reuse(e.target.checked)}/>沿用本机库（仅个人设备）</label>
          <small>{personal ? "退出后本机学习记录仍可见。共用设备请取消勾选。" : "默认打开独立账号库。退出或刷新回到本机库，重登同一账号可继续。共用电脑仍建议分开系统账号。"}</small>
        </div>}
        <label className="studio-check">
          <input type="checkbox" disabled={!base} checked={trust} onChange={(e) => check(e.target.checked)} />
          <span>我信任这个服务地址{base && <strong> {base} </strong>}。账号、设备名和共读内容由它处理，仅在此标签页内保持登录。</span>
        </label>
        {error && <Banner tone="warn">{error}</Banner>}
        <button
          className="primary"
          disabled={
            busy ||
            !trust ||
            !base ||
            (!reset&&!device.trim()) ||
            (reset&&!recovery.trim()) ||
            !login.trim() ||
            !password ||
            (reg && (!alias.trim() || !invite.trim()))
          }
          onClick={connect}
        >
          <KeyRound />
          {busy ? '正在核验' : reset?'重置密码并退出所有设备':reg ? '创建个人账号' : '登录服务'}
        </button>
        </fieldset>
        {busy && <div className="studio-wait" role="status">
          正在核验账号…
          <button className="outline" onClick={cancelLogin}>取消等待</button>
        </div>}
      </div>
    </div>
  )
}

function AccountModel({seat}:{seat:Seat}){
 const {server,connect}=useApp()
 const [note,message]=useState('')
 const [busy,wait]=useState(false)
 const {s,me}=seat
 const connected=server?.account===me.user&&server?.url===s.url&&server.token===s.token
 const check=useRef<AbortController|null>(null)
 useEffect(()=>()=>check.current?.abort(),[s])
 if(!me.aiAvailable&&!connected)return null
 async function open(){
    const ac=new AbortController()
    check.current=ac
    wait(true)
    message('')
    try{
        const info=await inspectGateway(s,ac.signal)
        if(active?.s===s&&!ac.signal.aborted)connect({url:s.url,token:s.token,info,account:s.user})
    }catch{if(!ac.signal.aborted)message('连接失败。请核对登录状态，或询问管理员是否已启用模型。')}
    finally{if(!ac.signal.aborted)wait(false)}
 }
 return <section className="sheet stack">
   <div className="spread"><h2>{connected?targetName(server.info):'用学习账号连接 AI'}</h2>
   {connected?<button className="link" onClick={()=>connect(null)}>断开账号模型</button>:
    <button className="primary" disabled={busy} onClick={open}>{busy?'核对中…':'连接账号模型'}</button>}</div>
   <small>{connected?'当前标签页已连接。上次核对时剩余 '+(server.info?.remaining??'未配置')+' 次。':'由已登录的学习服务提供，无需个人密钥。'+(server?'连接后会替换本页已设置的网关。':'')}只在你逐次确认后发送所选原句。</small>
   {note&&<p role="alert">{note}</p>}
 </section>
}
function ResetCode({seat}:{seat:Seat}){
 const [open,setOpen]=useState(false)
 const [pass,password]=useState('')
 const [secret,show]=useState('')
 const [pending,wait]=useState(false)
 const [error,fail]=useState('')
 async function issue(){
    if(!pass||pending)return
    wait(true)
    fail('')
    try{
      const data=await request(seat.s,'resetCode',{password:pass},z.object({recovery:z.string().regex(/^[\w-]{43}$/)}))
      if(active?.s===seat.s)show(data.recovery)
    }catch{fail('生成失败，请核对密码和登录状态。')}
    finally{password('');wait(false)}
 }
 function close(){password('');show('');fail('');setOpen(false)}
 useEffect(()=>{
   const hide=()=>{if(document.hidden)close()}
   document.addEventListener('visibilitychange',hide)
   return ()=>document.removeEventListener('visibilitychange',hide)
 },[])
 return <><button className="link" onClick={()=>setOpen(true)}>生成登录恢复码</button>
   {open&&<Modal title="找回登录密码" onClose={close}>
   <p>这是一次性登录恢复码。新码生效后旧码失效，不能用于解密接力稿和学习库。</p>
   {secret?<><code style={{overflowWrap:'anywhere',userSelect:'all'}}>{secret}</code>
   <p>请用自己的密码管理器安全保存，不要发给别人。关闭或切到后台后隐藏。</p>
   <button className="primary" onClick={close}>已保存并关闭</button></>:
   <><Input label="核对当前密码" type="password" value={pass} set={password} max={128}/>
   <button className="primary" onClick={issue} disabled={pending||pass.length<12}>生成新恢复码</button>
   {error&&<p role="alert">{error}</p>}</>}
   </Modal>}</>
}
function Devices({ seat, clear }: { seat: Seat; clear: () => void }) {
  const { go } = useApp()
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
          forgetDiscussions(s)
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
        <ResetCode seat={seat}/>
        <small>{inAccountSpace() ? "独立账号库留在此浏览器。重新登录可访问，未同步的内容只在此处。" : "正在沿用本机库，退出后这台设备上的学习记录仍然可见。"}</small>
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
              注销后将无法通过此账号重新打开独立账号库，请先导出或移除要处理的资料。将立即删除所有会话、服务端私人接力稿和你创建的房间，清除此浏览器内该账号的接力草稿。其他房间中授权合并的内容会匿名保留至到期。已有离线副本和本机资料库不变。不可恢复。
            </p>
            <p>
              实作课的表格、照片与作品留在各台设备，注销后无法再登录找回。请先在用过的设备上另存或删除。
            </p>
            <button className="outline" disabled={busy} onClick={() => {
              set('')
              show(false)
              go('paths/works')
            }}>先整理本机实作课</button>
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
  const [card, mode] = useState(false),
    [title, name] = useState(''),
    [source, label] = useState(''),
    [body, type] = useState(''),
    [days, period] = useState(7)
  const [allow, agree] = useState(false),
    [busy, wait] = useState(false),
    [error, say] = useState('')
  const [room] = useState(() => crypto.randomUUID())
  const raw = body
  usePrevent(title || raw || card ? '未发布的分享草稿将丢失，确认离开？' : '')
  async function create() {
    if (!raw || !allow || busy) return
    wait(true)
    say('')
    try {
      const r = await request(
        seat.s,
        'createRoom',
        { room, title, source, body: raw, mode: 'room', days },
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
    say('')
    agree(false)
    label('')
    name('')
  }
  return (
    <Modal
      title="准备分享范围"
      wide
      onClose={() => {
        if (!busy && (!(raw || title || card) || confirm('丢弃未发布的草稿？'))) close()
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
        {card ? (
          <QuestionComposer
            seat={seat}
            busy={busy}
            setBusy={wait}
            room={room}
            open={(id) => {
              close()
              open(id)
            }}
          />
        ) : (
          <>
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
            <Input
              label="共读正文"
              multi={6}
              value={body}
              set={type}
              max={12000}
              placeholder="一行一段，最多 160 段。"
            />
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
              创建共读室
            </button>
          </>
        )}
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
      if (me.discussionAvailable) {
        const status = await closeInvalid(s)
        if (status && n === seq.current) say(status)
      }
      const v = await request(s, 'rooms', {}, entryList)
      if (n === seq.current) sync(v)
    } catch (e) {
      if (n === seq.current) {
        sync(null)
        fail(e)
      }
    }
  }, [s, fail, me.discussionAvailable])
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
  async function declineQuestion(invite: string) {
    if (busy || !confirm('拒收后此邀请码将作废。不会收到题面。')) return
    wait(true)
    try {
      await request(s, 'declineQuestion', { invite, code: value, decline: true }, acknowledgement)
      code('')
      show(null)
      say('已拒收，此邀请码已作废。')
      await refresh()
    } catch (e) {
      show(null)
      fail(e)
    } finally {
      wait(false)
    }
  }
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
        say(
          r.nearby
            ? '已申请，请当面出示核对码。未开放前看不到题面。'
            : '等待对方核对称呼并确认。批准前不会传送正文。',
        )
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
        <small>请同学只批注一段？在研究与写作里保存一版，再到“检查与导出”选段评议。</small>
        {list?.rooms.map((r) => (
          <div className="stack" key={r.id}>
            <button className="studio-entry" onClick={() => open(r.id)}>
              <span>
                <small>
                  {r.nearby
                    ? r.access === 'owner'
                      ? '我分享的单题'
                      : '收到的单题'
                    : r.mode === 'card'
                      ? '限时题面'
                      : roleName(r.access, r.discussionOnly)}{' '}
                  · {when(r.expires)} 到期
                </small>
                <strong>{r.title}</strong>
              </span>
              <ChevronRight />
            </button>
            {r.nearby && r.access === 'owner' && (
              <button
                className="link studio-danger"
                disabled={busy}
                onClick={async () => {
                  if (
                    busy ||
                    !confirm(
                      '撤销「' + r.title + '」并删除单题？所有邀请及访问将失效，无法收回另存副本。',
                    )
                  )
                    return
                  wait(true)
                  try {
                    await request(s, 'close', { room: r.id, rev: r.rev }, acknowledgement)
                    say('已撤销此次单题分享。')
                    await refresh()
                  } catch (e) {
                    fail(e)
                    await refresh()
                  } finally {
                    wait(false)
                  }
                }}
              >
                撤销这次分享
              </button>
            )}
          </div>
        ))}
        {list && !list.rooms.length && (
          <p>还没有参与的共读。可以邀请同学，或输入对方当面出示的短时码。</p>
        )}
      </section>
      <section className="sheet stack">
        <h2>当面核对</h2>
        <small>{nearbyNotice}</small>
        <small>我的称呼　{nickname(me.alias, me.user)}</small>
        <Input
          label="共读邀请码"
          value={value}
          set={(v) => {
            if (busy) return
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
              {roleName(view.access, view.discussionOnly)}
            </p>
            <small>{when(view.expires)} 前有效。申请只发送你的化名和账号标识。</small>
            {view.nearby && (
              <small>
                一题，仅读。没有答案、提示或附件。限时访问可撤销，独立作答只在本页保留。
              </small>
            )}
            {view.copy ? (
              <>
                <p>已有这道题的访问记录，不再创建副本。</p>
                <button className="primary" onClick={() => open(view.copy!)}>
                  打开已收到的题
                </button>
              </>
            ) : view.pending ? (
              <small>已经申请过，请在等待记录中出示核对码。</small>
            ) : (
              <button className="primary" disabled={busy} onClick={() => check(true)}>
                {view.nearby ? '申请接收这道题' : '核对无误，申请加入'}
              </button>
            )}
            {view.nearby && !view.copy && !view.pending ? (
              <button className="link" disabled={busy} onClick={() => declineQuestion(view.invite)}>
                拒收并作废此码
              </button>
            ) : (
              <button
                disabled={busy}
                className="link"
                onClick={() => {
                  show(null)
                  code('')
                }}
              >
                {view.nearby ? '清空输入' : '拒绝并清空'}
              </button>
            )}
          </div>
        )}
        {notice && <Banner>{notice}</Banner>}
        {list?.waiting.map((v) => (
          <div className={v.mark ? 'nq-question stack' : 'studio-item'} key={v.id}>
            {v.mark && (
              <>
                <b>
                  {v.title} · {nickname(v.alias!, v.user!)}
                </b>
                <small>请出示给当面的发起人 · 我的标识 {nickname(me.alias, me.user)}</small>
                <code className="nq-code nq-pin">{v.mark}</code>
                <small>单题核对码。请勿转发。认错人请立即取消申请。</small>
              </>
            )}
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
  const { go, route, id, block, notice } = useApp()
  const [logged, set] = useState<Logged | null>(active)
  const [message, say] = useState(departure)
  useEffect(() => {
    departure = ''
    if (logged?.me.discussionAvailable && active?.s === logged.s && !stopReviews)
      stopReviews = watchDiscussions(logged.s, notice)
  }, [logged, notice])
  const s = logged?.s
  const clear = useCallback(() => {
    if (s && active?.s === s) leaveAccount('')
  }, [s])
  const fail = useCallback(
    (e: unknown) => {
      if (e instanceof StudioError && e.code === 401) clear()
      say(e instanceof Error ? e.message : '操作中断，请刷新核对。')
    },
    [clear],
  )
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
        subtitle={logged ? nickname(logged.me.alias, logged.me.user) + (inAccountSpace() ? ' · 独立账号库' : ' · 本机库') : '本地资料继续保存在本机。'}
      >
        {logged && route !== 'devices' && (
          <button className="link" onClick={() => go('devices')}>
            管理设备
            <ArrowUpRight />
          </button>
        )}
      </Title>
      {seat&&route==='studio'&&<AccountModel seat={seat}/>}
      {seat&&(route==='studio'||route==='devices')&&<LibraryPanel key={seat.s.user} seat={seat}/>}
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
          success={(v, owner) => {
            stopReviews?.()
            stopReviews = undefined
            departure = ''
            active = v
            enterSpace(owner, true)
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
