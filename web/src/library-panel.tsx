import {useEffect,useState,useSyncExternalStore,useRef,useMemo} from 'react'
import {Cloud,CloudCheck,CloudOff,TriangleAlert} from 'lucide-react'
import type { Seat } from './studio.tsx'
import {CarryPanel} from './carry-panel.tsx'
import { useApp,Input,Modal,errorText } from './ui.tsx'
import { aidLabel, type Entry } from './model.ts'
import { type Clash,project } from './replica.ts'
import { recovery,unlock } from './pad-sync.ts'
import { request,account } from './studio-client.ts'
import { currentStatus,subscribeSync,liveLibrary,startLibrary,endLibrary } from './library-sync.ts'

function summary(raw:string){
 if(!raw)return '已从学习库移除'
 const x=JSON.parse(raw)
 const lines=[x.course,x.prompt,x.name,x.title,x.text,x.note,x.body,x.answer,x.term,x.lesson,x.reason,
   ...(x.items??x.results??[]).map((a:{key:string,answer:string,pick:number})=>a.key+' · '+(a.answer||(a.pick>=0?'选项 '+(1+a.pick):'未答')))]
 return lines.filter(Boolean).join('\n')||'展开查看详细版本'
}
function NewSubmissions({here,there}:{here:string,there:string}){
 const old=new Set((JSON.parse(there) as Entry).attempts.map(a=>a.id))
 const added=(JSON.parse(here) as Entry).attempts.filter(a=>!old.has(a.id))
 return <div className="studio-invite stack">
   <b>独有作答 · {added.length} 次</b>
   {added.slice(-3).map(a=><div key={a.id}>
     <small>{new Date(a.at).toLocaleString('zh-CN',{hour12:false})} · {aidLabel[a.help]}</small>
     <p>提交内容　{a.response}</p>
     {a.initialAnswer&&a.initialAnswer.response!==a.response&&<small>提示前　{a.initialAnswer.response}</small>}
   </div>)}
   {added.length>3&&<small>还可展开详细版本查阅早期作答。</small>}
 </div>
}
function Compare({clash,end}:{clash:Clash,end:()=>void}){
 const busy=useSyncExternalStore(subscribeSync,currentStatus).busy
 function pick(which:'here'|'there'|'both'){
  liveLibrary()?.resolve(clash,which)
  end()
 }
 return <Modal title="两端都改过这条记录" onClose={end} wide>
  <p>请核对内容。选用单个版本将替换另一个版本。如果继续编辑，稍后会重新核对。</p>
  {clash.duplicate&&clash.id.startsWith('n/')&&<p className="muted">只采用一版时，另一版的笔记和可跨端作答不会保留。还要核对原答，请选“两份都留”。</p>}
  {clash.combine&&<p className="muted">同一张挖空卡有不同作答。选“两份都留”会把笔记分段保存在同一张卡，分别保留原答与提示记录。复习列表只出现一项，按较早日期提醒。</p>}
  <div className="studio-columns">
   {([['这台设备',clash.here],['另一端',clash.there]] as const).map(([label,value])=><div key={label} className="replica-side">
     <b>{label}</b><p>{summary(value)}</p>
     {clash.combine&&<NewSubmissions here={value} there={value===clash.here?clash.there:clash.here}/>}
     {!!value&&<details><summary>查看详细版本</summary><pre>{JSON.stringify(JSON.parse(value),null,2)}</pre></details>}
    </div>)}
  </div>
  <div className="row wrap">
   {clash.duplicate&&<button className="primary" disabled={busy} onClick={()=>pick('both')}>两份都留</button>}
   <button className="outline" disabled={busy} onClick={()=>pick('here')}>{clash.here?'采用本机版':'确认本机删除'}</button>
   <button className="outline" disabled={busy} onClick={()=>pick('there')}>{clash.there?'采用另一版':'确认另一端删除'}</button>
  </div>
 </Modal>
}
export function LibraryPanel({seat}:{seat:Seat}){
 const {save,lib}=useApp()
 const status=useSyncExternalStore(subscribeSync,currentStatus)
 const [show,expand]=useState(false),[pending,wait]=useState(false),[trouble,say]=useState('')
 const [raw,set]=useState(''),[phrase,make]=useState(''),[agreed,agree]=useState(false)
 const [ask,clear]=useState(false),[clash,view]=useState<Clash|null>(null)
 const generation=useRef(0)
 const session=liveLibrary()
 const count=useMemo(()=>show?project(lib).rows.size:0,[show,lib])
 function reset(){
  generation.current++
  set('');make('');agree(false);clear(false);view(null);wait(false)
 }
 useEffect(()=>{
  const hide=()=>{if(document.hidden)reset()}
  document.addEventListener('visibilitychange',hide)
  return ()=>{generation.current++;document.removeEventListener('visibilitychange',hide)}
 },[])
 async function begin(){
  if(!agreed||(!seat.me.proof&&(!phrase||raw.trim()!==phrase))){say('请保存后按原样输入学习恢复码。');return}
  const token=++generation.current
  wait(true)
  say('')
  try{
   const me=await request(seat.s,'self',{},account)
   if(me.user!==seat.me.user||token!==generation.current)return
   const lock=await unlock(seat.s,raw,me.proof)
   if(token!==generation.current)return
   await startLibrary(lock,save,()=>token===generation.current)
   if(token===generation.current)reset()
   void seat.refresh()
  }catch(e){if(token===generation.current)say(errorText(e))}
  finally{if(token===generation.current)wait(false)}
 }
 const Icon=status.clashes.length?TriangleAlert:status.phase==='error'?CloudOff:session?CloudCheck:Cloud
 return <section className="sync-library">
   <button className="sync-toggle" aria-expanded={show} onClick={()=>{if(show)reset();expand(!show)}}>
    <Icon/><span><b>自动同步学习库</b>
    <small>{!session&&status.phase!=='error'?'换设备接着学 · 默认关闭':status.text}</small></span>
    <strong>{show?'收起':session?'查看':'设置'}</strong>
   </button>
   {show&&<div className="sync-control stack">
    <p>这台设备有 {count} 条可同步记录。开启后，前台会自动对齐普通文字资料、课程笔记、答卷、日程与专注记录。教材文字、项目、短课和成长记录按相同平台恢复。</p>
    <small>只在本机、保密夹、录音录像与附件、账号设置、发送记录和 AI 记忆授权留在本机。涉及受限原句的项目也留在本机。关闭同步不会移除已保存的副本。</small>
    {session?<div className="stack">
     <div role="status" className="sync-state"><b>{status.text}</b>{!!status.at&&<small>第 {status.rev} 版 · {new Date(status.at).toLocaleTimeString()}</small>}</div>
     {status.clashes.map(c=><button key={c.id} className="outline" onClick={()=>view(c)}>核对版本 · {summary(c.here||c.there).slice(0,36)}</button>)}
     {clash&&<Compare clash={clash} end={()=>view(null)}/>}
     <div className="row wrap">
      {status.phase==='erased'?<button className="primary" onClick={()=>session.resumeAfterClear()}>确认用本机资料重新同步</button>:
      <button className="outline" disabled={status.busy} onClick={()=>session.again()}>立即核对</button>}
      <button className="outline" onClick={endLibrary}>停止同步并上锁</button>
      {!!status.rev&&status.phase!=='erased'&&<button className="link" disabled={status.busy} onClick={()=>clear(true)}>移除云端学习库</button>}
     </div>
     {ask&&<Modal title="移除云端学习库？" onClose={()=>clear(false)}>
      <p>云端所有版本的同步资料将从服务的活动数据表移除，已登录设备会停止自动上传。各设备的离线副本、私人接力稿和共读室会保留。</p>
      <button className="outline" disabled={status.busy} onClick={()=>{clear(false);void session.erase()}}>确认移除并暂停</button>
     </Modal>}
    </div>:<>
     {!pending&&!phrase&&!raw&&<CarryPanel login={seat.me.login}/>}
     <b>{seat.me.proof?'解锁已建立的加密区':'先把学习恢复码保存到安全的地方'}</b>
     <small>学习库和私人接力稿共用学习恢复码。它与登录恢复码不同，服务无法找回。关闭网页或退出后需重新解锁。服务只能看到密文大小和同步时间等信息。</small>
     {!seat.me.proof&&(!phrase?<button className="outline" onClick={()=>make(recovery())}>生成学习恢复码</button>:<code className="sync-phrase">{phrase}</code>)}
     {(seat.me.proof||phrase)&&<>
      <Input label={seat.me.proof?'学习恢复码':'输入已另存的学习恢复码'} value={raw} set={set} max={46} type="password"/>
      <label className="sync-consent"><input type="checkbox" checked={agreed} onChange={e=>agree(e.target.checked)}/>这是我的私人设备。我同意将这份本机学习库绑定到当前账号，并在前台自动同步上述范围。</label>
      <button className="primary" disabled={!agreed||raw.trim().length!==43||pending} onClick={()=>void begin()}>{pending?'正在核对…':'解锁并开启自动同步'}</button>
     </>}
     {trouble&&<p role="alert">{trouble}</p>}
    </>}
   </div>}
 </section>
}
