import { z } from 'zod'
import { combineAnswers, exportReview, restoreReview, sharedReview } from './review-sync.ts'
import { hasAnswerPhoto } from './answer-evidence.ts'
import {parentIds, retainPrivateCopies, sourceOpen, usableSources} from './lineage.ts'
import { fresh, initial, recordSchema, stateSchema, type Entry, type Library } from './model.ts'

export type Rows = Map<string,string>
export type Signatures = Record<string,[string,string]>
export type Checkpoint = { rev:number,op:string,seen:Signatures }
export type Clash = { id:string,here:string,there:string,stamp:string,duplicate:boolean,combine?:boolean }
export type Verdict = {stamp:string,keep:'here'|'there'|'both'}
export const emptyCheck = ():Checkpoint=>({rev:0,op:'',seen:{}})
export const address = z.string().regex(/^(?:n\/[0-9a-f-]{36}|w\/(?:joins|visits|notes|exam|ratings|dates|issues)\/[a-f0-9-]{36}|t\/(?:tasks|sessions)\/[\w-]{1,80}|[ab]\/[a-zA-Z]+(?:\/[\w.-]{1,100})?)$/)
export const parcel=z.strictObject({v:z.literal(1),rows:z.record(address,z.string())}).refine(x=>Object.keys(x.rows).length<=180000)
const workbookFields=['joins','visits','notes','drafts','sheets','ratings','dates','issues'] as const
const domains=['projects','degrees','benches','volumes'] as const
const bundled=['hand','study','growth'] as const
const key=(field:string,id:string)=>'w/'+(['drafts','sheets'].includes(field)?'exam':field)+'/'+id
const raw=(v:unknown)=>JSON.stringify(v)
const line=z.string().max(2000)
const time=z.int().nonnegative().max(8640000000000000)
const personal=z.object({
  id:z.uuid(),kind:z.enum(['note','cloze','excerpt']),course:z.string().max(48),prompt:line,text:z.string().max(50000),
  hint:line,term:line,note:z.string().max(50000),created:time,updated:time,version:z.int().positive(),
  courseLinks: z.array(z.string().trim().min(1).max(48)).max(12).optional(),
  sourceName:line,archived:z.boolean(),verify:z.boolean(),
  manual:z.union([z.iso.date(),z.literal('')]),star:z.union([z.iso.date(),z.literal('')]),
  browser:z.string(),mobile:z.string(),review:sharedReview.nullish(),privateRecall:z.never().optional()
})
function eligible(e:Entry) {
  return !e.local&&!e.media&&!e.film&&!e.lecture&&!e.ink&&!e.phone&&e.kind!=='audio'&&e.kind!=='cover'
}
function fromEntry(e:Entry,other:string) {
  return personal.parse({id:e.id,kind:e.kind,course:e.course,courseLinks:e.courseLinks,prompt:e.prompt,text:e.text,term:e.term,hint:e.hint,note:e.note,
    sourceName:e.sourceName,created:e.created,updated:e.updated,version:e.version,archived:e.archived,verify:e.verify,
    manual:e.due.manual,star:e.due.star,browser:raw({...e,permit:undefined,privateRecall:undefined}),mobile:other,review:exportReview(e)})
}
function toEntry(wire:string){
  const p=personal.parse(JSON.parse(wire))
  const x=p.browser?recordSchema.parse(JSON.parse(p.browser)):initial(p.prompt,{id:p.id})
  if(!eligible(x)||hasAnswerPhoto(x)||x.permit||x.privateRecall||x.id!==p.id)throw Error('不接受远端授权、本机练习和附件。')
  // The mobile payload normally passes through verbatim. Reject private review state there too.
  if(p.mobile.trimStart().startsWith('{')){
    const mobile = JSON.parse(p.mobile)
    if(mobile.privateRecall!=null||mobile.draft?.artwork||mobile.attempts?.some((a:{submitted?:{artwork?:string}})=>a.submitted?.artwork))
      throw Error('不接受远端的本机练习或附图。')
    const upstream = new Set(x.upstream ?? [])
    for(const link of mobile.links ?? [])upstream.add(link.ownerId)
    for(const owner of mobile.upstream ?? [])upstream.add(owner)
    if (x.restoredFrom) upstream.delete(x.restoredFrom)
    if (upstream.size) x.upstream = [...upstream]
  }
  const changed=x.version!==p.version||x.text!==p.text||x.term!==p.term
  return restoreReview(recordSchema.parse({...x,id:p.id,kind:p.kind,course:p.course,courseLinks:p.courseLinks?.length?p.courseLinks:undefined,prompt:p.prompt,text:p.text,term:p.term,hint:p.hint,
    note:p.note,sourceName:p.sourceName,created:p.created,updated:p.updated,version:p.version,archived:p.archived,
    verify:p.verify,due:{...x.due,manual:p.manual,star:p.star},favorite:p.browser&&x.due.star===p.star?x.favorite:!!p.star,
    ...(changed?{draft:null,transfer:null,sourceRevision:(x.sourceRevision??1)+1}:{})}),p.review)
}
function wire(id:string,here:string,there:string){
  if(!here||!id.startsWith('n/'))return here
  return raw(fromEntry(JSON.parse(here),there?personal.parse(JSON.parse(there)).mobile:''))
}
function local(id:string,s:string){return s&&id.startsWith('n/')?raw(toEntry(s)):s}

// Only text explicitly included in the sync screen can leave the device.
// Account, permissions, timers, memos for AI, media and vault keys have no wire field.
export function project(d:Library) {
  const rows:Rows=new Map(), privateIds=new Set<string>(), pausedAnswers=new Set<string>()
  const block=new Set(d.blocked)
  const reusable=usableSources(d.entries, e=>eligible(e)&&sourceOpen(e)&&!block.has(e.id))
  // An ordinary card can carry its own archive state, but never opens a derived copy.
  for (const e of d.entries) if(!eligible(e)||(parentIds(e).size&&!reusable.has(e.id)))block.add(e.id)
  for(const id of block)privateIds.add('n/'+id)
  for(const e of d.entries)if(!block.has(e.id)){
    if(hasAnswerPhoto(e)) pausedAnswers.add('n/'+e.id)
    else rows.set('n/'+e.id,raw({...e,permit:undefined,privateRecall:undefined}))
  }
  for(const f of workbookFields)for(const r of d.workbook[f])rows.set(key(f,r.id),raw(r))
  for(const f of ['tasks','sessions'] as const)for(const r of d.term[f])rows.set('t/'+f+'/'+r.id,raw(r))
  for(const id of d.term.blocked)privateIds.add('t/tasks/'+id)
  for(const f of domains)for(const id of d[f].removed)privateIds.add('b/'+f+'/'+id)
  for(const p of d.projects.list){
    // Exclude rehearsal clips and projects referencing off-device or withdrawn sources.
    const links=[p.origin,p.draft.ref,p.excerpt?.left,p.excerpt?.right,...p.preview??[],...p.sources??[],...p.rounds.map(r=>r.ref)]
    if(p.rehearsal||links.some(pin=>pin&&(pin.detached||!reusable.has(pin.id))))
      privateIds.add('b/projects/'+p.id)
    else rows.set('b/projects/'+p.id,raw(p))
  }
  for(const v of d.volumes.list){
    if(v.lock)privateIds.add('b/volumes/'+v.id)
    else rows.set('b/volumes/'+v.id,raw({...v,receipts:[]}))
  }
  for(const x of d.degrees.list) rows.set('b/degrees/'+x.id,raw(x))
  for(const x of d.benches.list) {
    if((x.work.kind==='experiment' && x.work.parent)||(x.work.kind==='trace'&&x.work.program)) privateIds.add('b/benches/'+x.id)
    else rows.set('b/benches/'+x.id,raw(x))
  }
  const blank=fresh()
  for(const name of bundled){
    const x= name==='hand'?{...d.hand,query:''}:d[name]
    if(stable(raw(x))!==stable(raw(blank[name])))rows.set('b/'+name,raw(x))
  }
  return {rows,privateIds,pausedAnswers}
}
function materialize(d:Library,changes:Rows) {
  if(!changes.size)return d
  const next=structuredClone(d), grouped=new Map<string,Map<string,unknown>>()
  for(const [id,body] of changes){
    const parts=id.split('/'), last=parts.pop()!,prefix=parts.join('/')
    const x=body?JSON.parse(body):null
    if(prefix==='b') {
      const group=bundled.find(f=>last===f)
      if(!group)throw Error('请升级到支持此类资料的版本。')
      const value=x??fresh()[group]
      Object.assign(next,{[group]:group==='hand'?{...value,query:d.hand.query}:value})
      continue
    }
    if(body&&x?.id!==last)throw Error('资料编号与内容不一致。')
    if(!grouped.has(prefix))grouped.set(prefix,new Map())
    grouped.get(prefix)!.set(last,x)
  }
  function apply<T extends {id:string}>(prefix:string,list:T[],choose:(x:T)=>boolean=()=>true) {
    const delta=grouped.get(prefix)
    if(!delta)return list
    const put=[...delta.values()].filter(x=>x&&choose(x as T)) as T[]
    return [...put,...list.filter(x=>!delta.has(x.id))]
  }
  next.entries=apply('n',next.entries)
  next.term.tasks=apply('t/tasks',next.term.tasks)
  next.term.sessions=apply('t/sessions',next.term.sessions)
  const tasks=new Set(next.term.tasks.map(x=>x.id))
  for(const x of next.term.tasks)if(x.prereq&&!tasks.has(x.prereq))x.prereq=''
  for(const f of workbookFields){
    const k=key(f,'').slice(0,-1)
    const records=apply<{id:string,at:number}>(k,next.workbook[f],x=> f==='drafts'?'items' in x:f==='sheets'?'results' in x:true)
    if(grouped.has(k))Object.assign(next.workbook,{[f]:records.sort((a,b)=>b.at-a.at)})
  }
  for(const f of domains) {
    const k='b/'+f
    if(grouped.has(k))Object.assign(next[f],{list:apply<{id:string}>(k,next[f].list)})
  }
  const volumesById=new Map(d.volumes.list.map(v=>[v.id,v]))
  for(const p of next.volumes.list){
    const prior=volumesById.get(p.id)
    if(p.lock&&!prior?.lock)throw Error('远端不能开启本机私密标记。')
    p.receipts=prior?.receipts??[]
  }
  const byId=new Map(d.entries.map(e=>[e.id,e]))
  for(const e of next.entries){
    const old=byId.get(e.id)
    if(old?.permit&&old.version===e.version&&old.sourceRevision===e.sourceRevision&&old.prompt===e.prompt&&old.note===e.note&&old.text===e.text&&old.term===e.term&&old.hint===e.hint)e.permit=old.permit
  }
  for(const [k,v] of changes)if(!v) {
    if(k.startsWith('n/')) {
      const id=k.slice(2)
      if(next.resume===id)next.resume=''
      if(next.pinned===id)next.pinned=''
    }
  }
  next.entries=retainPrivateCopies(next.entries)
  return stateSchema.parse(next)
}
export async function fingerprint(value:string) {
  if(!value)return ''
  const bytes=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(value))
  return Array.from(new Uint8Array(bytes),x=>x.toString(16).padStart(2,'0')).join('')
}
const stable=(s:string):string=>{
  if(!s)return ''
  return JSON.stringify(JSON.parse(s),(_,x)=>x&&typeof x==='object'&&!Array.isArray(x)?
    Object.fromEntries(Object.keys(x).sort().map(k=>[k,x[k]])):x)
}
const signature=(x:string)=>fingerprint(stable(x))
export async function reconcile(lib:Library,remote:Rows,base:Checkpoint,answers:Record<string,Verdict>={}) {
  const {rows,privateIds,pausedAnswers}=project(lib), merged=new Map(remote), changes:Rows=new Map()
  const seen:Signatures={}, conflicts:Clash[]=[]
  const ids=[...new Set([...rows.keys(),...remote.keys(),...Object.keys(base.seen)])]
  let pushed=0
  // Compare the local projection separately from the sealed-wire representation.
  // This prevents normalization (e.g. Kotlin defaults) from echoing an edit.
  for(let start=0;start<ids.length;start+=64)await Promise.all(ids.slice(start,start+64).map(async id=>{
    if(id.startsWith('a/'))return
    const here=rows.get(id)??'',there=remote.get(id)??'',last=base.seen[id]
    if(privateIds.has(id)){
      if(there&&last?.[1]){merged.set(id,'');pushed++}
      return
    }
    // A drawing is a local pause, never a remote delete. Retain the last shared
    // baseline so conflicting edits/deletions are detected once it is removed.
    if(pausedAnswers.has(id)){
      if(last) seen[id]=last
      return
    }
    const [a,b]=await Promise.all([signature(here),fingerprint(there)])
    const l=a!==(last?.[0]??''),r=b!==(last?.[1]??'')
    const temp=local(id,there)
    let replaceReview=false
    const same=here===temp||stable(here)===stable(temp)
    if(!same&&(l&&r||l&&!last&&remote.has(id)&&!there)) {
      const stamp=a+'|'+b,answer=answers[id]
      const duplicate=!!here&&!!there&&(id.startsWith('n/')||id.startsWith('w/notes/')||id.startsWith('w/exam/'))
      const joined=duplicate && id.startsWith('n/') && last?.[0] && last[1]
        ? combineAnswers(here,temp) : undefined
      if(answer?.stamp!==stamp||(answer.keep==='both'&&!duplicate)){
        conflicts.push({id,here,there:temp,stamp,duplicate,combine:!!joined})
        if(last)seen[id]=last
        return
      }
      if(answer.keep==='both' && joined){
        const combined=raw(joined)
        const body=wire(id,combined,there)
        changes.set(id,combined)
        merged.set(id,body)
        seen[id]=[await signature(combined),await fingerprint(body)]
        pushed++
        return
      }
      if(answer.keep==='both'){
        const freshId=crypto.randomUUID(),copyKey=id.slice(0,id.lastIndexOf('/')+1)+freshId
        const copy=raw({...JSON.parse(here),id:freshId})
        changes.set(copyKey,copy)
        const next=wire(copyKey,copy,'')
        merged.set(copyKey,next)
        seen[copyKey]=[await signature(copy),await fingerprint(next)]
        pushed++
      }
      if(answer.keep!=='here') {
        changes.set(id,temp)
        seen[id]=[await signature(temp),b]
        return
      }
      // An explicit single-version choice excludes the discarded typed answers
      // from the other platform extension too. Never discard it on a normal push.
      replaceReview=duplicate && id.startsWith('n/') && !!personal.parse(JSON.parse(there)).review
    }
    if(!same&&l){
      const next=wire(id,here,replaceReview?'':there)
      merged.set(id,next)
      pushed++
      seen[id]=[a,await fingerprint(next)]
    }else if(!same&&r){
      changes.set(id,temp)
      seen[id]=[await signature(temp),b]
    }else seen[id]=[a,b]
  }))
  const next=materialize(lib,changes)
  if(changes.size){
    const actual=project(next).rows
    for(const id of changes.keys())seen[id][0]=await signature(actual.get(id)??'')
  }
  return {next,merged,conflicts,seen,pushed,pulled:changes.size,paused:pausedAnswers.size}
}
