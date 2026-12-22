import { z } from 'zod'
import type { Change } from './ui.tsx'
import { request, acknowledgement, StudioError } from './studio-client.ts'
import { type Lock, seal, decode, aad } from './pad-sync.ts'
import { libraryMark, load, Conflict } from './storage.ts'
import { emptyCheck, reconcile, parcel, fingerprint, type Rows, type Clash, type Checkpoint, type Verdict } from './replica.ts'

const head=z.strictObject({
  rev:z.int().nonnegative(),op:z.union([z.uuidv4(),z.literal('')]),parts:z.int().min(0).max(192),
  updated:z.int().nonnegative(),floor:z.int().nonnegative()
}).refine(x=>x.floor<=x.rev&&(!x.rev?!x.op&&!x.parts:!!x.op&&(!x.parts?x.floor===x.rev:x.rev>x.floor)))
const piece=z.strictObject({box:z.string().regex(/^[A-Za-z0-9_-]{44,180000}$/)})
type Head=z.infer<typeof head>
const label=(user:string,h:Head,i:number)=>aad(user,'library/'+h.op+'/'+h.parts+'/'+i,h.rev)
export function splitSnapshot(body:string){
 const parts:string[]=[]
 for(let start=0;start<body.length;){
  let end=Math.min(start+40000,body.length)
  if(end<body.length&&/[\ud800-\udbff]/.test(body[end-1]))end--
  parts.push(body.slice(start,end).padEnd(8,' '))
  start=end
  if(parts.length>192)throw Error('加密学习库已超过 192 片。未替换云端版本，请先归档或减少资料。')
 }
 return parts
}
type Status={busy:boolean,text:string,clashes:Clash[],at:number,rev:number,phase:'waiting'|'syncing'|'ready'|'error'|'erased'}
const initial:Status={busy:false,text:'未开启',clashes:[],at:0,rev:0,phase:'waiting'}
let active:LibrarySession|undefined
const listeners=new Set<()=>void>()
let last=initial
function emit(x:Status){
 last=x
 listeners.forEach(f=>f())
}
export const currentStatus=()=>last
export function subscribeSync(fn:()=>void){listeners.add(fn);return ()=>{listeners.delete(fn)}}
export const liveLibrary=()=>active
export function endLibrary(){
 active?.stop()
 active=undefined
 emit(initial)
}
export async function startLibrary(lock:Lock,save:Change,current:()=>boolean){
 const owner=await fingerprint(lock.s.user+'\n'+lock.s.url)
 if(!current())return
 await libraryMark(owner)
 if(!current())return
 endLibrary()
 active=new LibrarySession(lock,owner,save)
 active.run()
}
export class LibrarySession{
 private lock:Lock
 private owner:string
 private save:Change
 private timer=0
 private bump=0
 private stopToken=new AbortController()
 private cached:{rev:number,op:string,rows:Rows}|null=null
 private choices:Record<string,Verdict>={}
 private floorAllowed=0
 private failures=0
 private ready=false
 private worked=-1
 private serial=-1
 private schedule=(delay=400)=>{
  if(active!==this)return
  window.clearTimeout(this.timer)
  this.timer=window.setTimeout(()=>void this.tick(),delay)
 }
 private wake=()=>{if(!document.hidden)this.schedule()}
 private edit=()=>{this.bump++;this.schedule(1300)}
 constructor(lock:Lock,owner:string,save:Change){this.lock=lock;this.owner=owner;this.save=save}
 run(){
  window.addEventListener('shiwen-study-edited',this.edit)
  window.addEventListener('online',this.wake)
  document.addEventListener('visibilitychange',this.wake)
  this.schedule(0)
 }
 stop(){
  this.stopToken.abort()
  window.clearTimeout(this.timer)
  window.removeEventListener('shiwen-study-edited',this.edit)
  window.removeEventListener('online',this.wake)
  document.removeEventListener('visibilitychange',this.wake)
  this.cached=null
  this.choices={}
 }
 again(){this.ready=false;this.schedule(0)}
 resumeAfterClear(){this.floorAllowed=last.rev;this.again()}
 resolve(c:Clash,keep:Verdict['keep']){
   this.choices[c.id]={stamp:c.stamp,keep}
   this.again()
 }
 private check(){if(active!==this||this.stopToken.signal.aborted||document.hidden)throw new Conflict('已暂停，本机改动仍保留。')}
 private rpc<T>(action:string,payload:Record<string,unknown>,type:z.ZodType<T>){
  this.check()
  return request(this.lock.s,'library'+action,{...payload,capability:this.lock.capability},type,this.stopToken.signal)
 }
 private async read(h:Head){
  if(this.cached&&this.cached.op===h.op&&this.cached.rev===h.rev)return this.cached.rows
  const {key,s}=this.lock
  const strings:string[]=[]
  for(let i=0;i<h.parts;i++){
   const value=await this.rpc('Read',{rev:h.rev,op:h.op,parts:h.parts,index:i},piece)
   strings.push(await decode(key,label(s.user,h,i),value.box))
  }
  const rows:Rows=h.parts?new Map(Object.entries(parcel.parse(JSON.parse(strings.join(''))).rows)):new Map()
  this.cached={op:h.op,rev:h.rev,rows}
  return rows
 }
 private async push(prior:Head,data:Rows,unchanged:()=>void){
  const {s,key}=this.lock
  const chunks=splitSnapshot(JSON.stringify(parcel.parse({v:1,rows:Object.fromEntries(data)})))
  const packet={rev:prior.rev,parts:chunks.length,op:crypto.randomUUID()}
  const next={...prior,...packet,rev:prior.rev+1}
  for(const [index,str] of chunks.entries()){
   const box=await seal(key,label(s.user,next,index),str)
   unchanged()
   await this.rpc('Write',{...packet,index,box},acknowledgement)
  }
  unchanged()
  const receipt=await this.rpc('Commit',packet,head)
  if(receipt.op!==packet.op||receipt.rev!==prior.rev+1||receipt.parts!==packet.parts||receipt.floor!==prior.floor)
    throw Error('未收到完整版本确认，正在重新核对。')
  this.cached={op:packet.op,rev:receipt.rev,rows:data}
  return receipt
 }
 private async tick(erase=false){
  if(last.busy||active!==this||document.hidden)return
  if(!navigator.onLine){
   emit({...last,phase:'waiting',text:'已离线，改动已留在这台设备。重新联网后自动核对。'})
   this.schedule(9000)
   return
  }
  const started=this.bump
  const unchanged=()=>{
   this.check()
   if(started!==this.bump)throw new Conflict('正在保存新的改动，稍后重试。')
  }
  const before=last
  emit({...last,busy:true,phase:'syncing',text:erase?'正在移除云端副本…':'正在核对两端的版本…'})
  let delay=7500
  try {
   const mark=await libraryMark(this.owner)
   const h=await this.rpc('Head',{},head)
   const labelLocal=(rev:number)=>aad(this.lock.s.user,'library-local/'+this.owner,rev)
   let c:Checkpoint=mark.box?JSON.parse(await decode(this.lock.key,labelLocal(mark.rev),mark.box)):emptyCheck()
   if(c.rev!==mark.rev||h.rev<c.rev||c.rev===h.rev&&c.op!==h.op)throw Error('收到过旧或矛盾的版本，已停止覆盖。')
   if(erase){
     if(h.rev!==before.rev)throw new Conflict('云端已有更新，请核对后重新确认。')
     const removal=await this.rpc('Erase',{op:crypto.randomUUID(),rev:h.rev},head)
     if(removal.parts||removal.floor!==h.rev+1)throw Error('未确认云端移除。')
     this.check()
     this.cached=null
     this.ready=false
     this.floorAllowed=0
     emit({...initial,rev:removal.rev,phase:'erased',text:'云端学习库已移除。本机和其他设备上的离线副本仍在，已暂停自动上传。'})
     return
   }
   if(h.floor>c.rev){
    if(h.floor>this.floorAllowed){
     this.check()
     emit({...initial,rev:h.rev,phase:'erased',text:'该账号曾清空云端学习库。确认前不会把旧资料重新上传。'})
     return
    }
    c=emptyCheck()
   }
   const lib=await load()
   if(this.ready&&this.worked===lib.rev&&c.rev===h.rev&&this.serial===mark.serial&&before.phase==='ready'){
     this.check()
     emit({...before,busy:false})
     return
   }
   const remote=await this.read(h)
   const result=await reconcile(lib,remote,c,this.choices)
   unchanged()
   const receipt=result.pushed?await this.push(h,result.merged,unchanged):h
   unchanged()
   if(result.next!==lib){
    const ok=await this.save(d=>{
     unchanged()
     if(d.rev!==lib.rev)throw new Conflict('资料刚有变化，请稍候。')
     return result.next
    })
    if(!ok)throw new Conflict('当前窗口有新资料，已保留本机内容。')
   }
   this.check()
   const checkpoint:Checkpoint={rev:receipt.rev,op:receipt.op,seen:result.seen}
   const box=await seal(this.lock.key,labelLocal(receipt.rev),JSON.stringify(checkpoint))
   this.check()
   const saved=await libraryMark(this.owner,{rev:receipt.rev,box,prior:mark.serial})
   this.check()
   this.serial=saved.serial
   this.worked=lib.rev+(result.next===lib?0:1)
   this.choices={}
   this.ready=true
   this.failures=0
   const n=result.conflicts.length
   emit({busy:false,phase:'ready',at:Date.now(),rev:receipt.rev,clashes:result.conflicts,
     text:(n?n+' 处需要你选版本。其余内容已同步。':'已同步 · 发出 '+result.pushed+' 条，接收 '+result.pulled+' 条')+
       (result.paused?' 有 '+result.paused+' 条疑问因答卷附图暂停同步。':'')})
  } catch(err) {
   if(active!==this)return
   this.ready=false
   const retry=err instanceof Conflict||err instanceof StudioError&&err.code===409
   const revoked=err instanceof StudioError&&[401,403].includes(err.code)
   const text=revoked?'登录失效或设备已撤销。自动同步已停止，本机内容仍保留。':
    retry?'两端有新变化，正在核对。':err instanceof StudioError?err.message:
    err instanceof Error&&/[\u4e00-\u9fff]/.test(err.message)?err.message:'无法核对加密版本，保留本机内容并稍后重试。'
   if(revoked){endLibrary();emit({...initial,phase:'error',text});return}
   emit({...before,busy:false,phase:'error',text})
   delay=retry?1600:Math.min(60000,3000*2**Math.min(5,++this.failures))
  } finally {
   if(active===this&&last.phase!=='erased')this.schedule(started!==this.bump?1500:delay)
  }
 }
 erase(){return this.tick(true)}
}
