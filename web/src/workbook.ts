import {z} from 'zod'
import {courseReadings,helpedBy,independentByReport,keepCourseHelp,repeatOnly,submittedEvidence,supportSchema,uncertainEvidence} from './course-aid.ts'
export {independentByReport,uncertainEvidence} from './course-aid.ts'
import {courseAdvisory, matchesRetry, needsPractice, type ReviewTarget} from './course-review.ts'
import type { Syllabus, Prompt } from './syllabus-types.ts'

// The same names and wire types are used by Kotlin. Course content is immutable and
// public. These records belong to the learner. Page visits never count as passes.
const slug=z.string().regex(/^[a-z0-9][a-z0-9.-]{0,60}$/u)
const uid=z.string().uuid()
const ref=z.string().regex(/^[a-z0-9.:-]{1,100}$/u)
const time=z.number().int().min(0).max(8_640_000_000_000_000)
const short=z.string().max(400)
const prose=z.string().max(12000)
const date=z.union([z.iso.date(),z.literal('')])
const item=z.object({id:uid,course:slug,at:time})
const scope=item.extend({version:short,lesson:slug})
const response=z.object({key:ref,pick:z.int().min(-1).max(5),answer:prose,help:z.boolean(),support:supportSchema.optional()})
const plan=scope.extend({name:short,form:short,started:time,minutes:z.int().min(0).max(1440),spent:z.int().min(0).max(86400000),index:z.int().min(0).max(99)})
const attempt=plan.extend({items:z.array(response.extend({pickedText:prose.optional()})).min(1).max(100)}).refine(x=>x.index<x.items.length && new Set(x.items.map(y=>y.key)).size===x.items.length)
const restored=z.object({right:prose,explain:prose,why:prose,version:short,at:time})
const result=response.extend({correction:restored.optional(),lesson:slug,question:prose,chosen:prose,why:prose,explain:prose,right:prose,points:z.int().positive().max(1000),rubric:z.array(short).max(50),status:z.enum(['yes','no','self','skip'])})
const report=plan.extend({results:z.array(result).min(1).max(100)})
const remark=scope.extend({sheet:uid,key:ref,rating:z.enum(['','sure','partial','again','hold','exclude']),reason:short})
const selection=item.extend({active:z.boolean(),cohort:short,chapters:z.array(slug).max(500),notice:prose,source:short,
 school:short.optional(),major:short.optional(),term:short.optional(),alias:short.optional(),edition:short.optional(),outline:prose.optional(),outlineVersion:short.optional()})
const problem=scope.extend({key:z.union([ref,z.literal('')]),note:prose,closed:z.boolean()})
const focus=z.object({pinned:short,skip:short,until:date})
const memo=scope.extend({body:prose,star:z.boolean()})
const event=scope.extend({due:date,paused:z.boolean()})
const visit=scope.extend({section:short,alsoReadAt:time.optional(),opened:z.object({concept:prose.optional(),conditions:prose.optional(),example:prose.optional(),trap:prose.optional()}).optional()})
const unique=<T extends z.ZodType<{id:string}>>(x:T)=>z.array(x).max(40000).refine(rows=>rows.length===new Set(rows.map(i=>i.id)).size)
export const workbookSchema=z.object({
  joins:unique(selection),visits:unique(visit),notes:unique(memo),drafts:unique(attempt),sheets:unique(report),ratings:unique(remark),dates:unique(event),issues:unique(problem),focus
}).refine(s=>!s.drafts.some(d=>s.sheets.some(r=>r.id===d.id)))
export type Workbook=z.infer<typeof workbookSchema>
export type Sitting=Workbook['drafts'][number]
export type Sheet=Workbook['sheets'][number]
export type Answer=Sheet['results'][number]
export type Rating=Workbook['ratings'][number]
export type Selection=Workbook['joins'][number]
export type Visit=Workbook['visits'][number]
export const emptyWorkbook=():Workbook=>({joins:[],visits:[],notes:[],drafts:[],sheets:[],ratings:[],dates:[],issues:[],focus:{pinned:'',skip:'',until:''}})
export function recent<T extends {at:number}>(rows:T[]):T|undefined{
 return rows.reduce<T|undefined>((p,x)=>!p||x.at>p.at?x:p,undefined)
}
export function putFirst<T extends {id:string}>(list:T[],row:T){return [row,...list.filter(it=>it.id!==row.id)]}
export function patch<T extends {id:string}>(prior:T|undefined):{id:string;at:number}{
 return {id:prior?.id??crypto.randomUUID(),at:Date.now()}
}
export function scopeOf(c:Syllabus,lesson:string){
 return {course:c.id,version:c.version,lesson}
}
export type Item={key:string;lesson:string;task:Prompt;name:string}
export function questions(c:Syllabus){
 const all:Item[]=[]
 function add(key:string,lesson:string,task:Prompt,name:string){all.push({key,lesson:task.lesson||lesson,task,name})}
 for(const ch of c.chapters){
  for(const l of ch.lessons){
   l.steps?.forEach((t,i)=>add('s:'+l.id+':'+i,l.id,t,'推演 · 第 '+(i+1)+' 步'))
   add('t:'+l.id,l.id,l.training,'随堂训练')
   add('v:'+l.id,l.id,l.transfer,'换情境')
   l.tasks?.forEach((t,i)=>add('l:'+l.id+':'+i,l.id,t,'专项训练'))
  }
  add('c:'+ch.id,ch.lessons.at(-1)!.id,ch.challenge,'章末综合')
  ch.tasks?.forEach((t,i)=>add('b:'+ch.id+':'+i,ch.lessons[0].id,t,'章节练习'))
 }
 c.exams.forEach((e,i)=>e.tasks.forEach((t,j)=>add('e:'+i+':'+j,c.chapters[0].lessons[0].id,t,e.title)))
 return new Map(all.map(x=>[x.key,x]))
}
export function begin(c:Syllabus,items:Item[],name:string,form:string,minutes=0,help=false):Sitting{
 if(!items.length||items.length>100)throw Error('请选 1 至 100 道题。')
 const now=Date.now()
 const replies=items.map(({key})=>({key,pick:-1,answer:'',help:false}))
 return {id:crypto.randomUUID(),at:now,started:now,...scopeOf(c,items[0].lesson),index:0,minutes,spent:0,name,form,items:help?replies.map(a=>helpedBy(a,'repeat')):replies}
}
// The display order is stable for one sitting and on a second device. Stored picks always use source indices.
export function displayOrder(id:string, key:string, count:number) {
 let state=0
 const seed=key+'/'+id
 for(let i=0;i<seed.length;i++)state=(Math.imul(31,state)+seed.charCodeAt(i))|0
 const order=Array.from({length:count},(_,i)=>i)
 for(let end=count-1;end>0;end--){
   state=(Math.imul(state,1664525)+1013904223)|0
   const dest=Math.floor((state>>>0)/4294967296*(end+1))
   const last=order[end]
   order[end]=order[dest]
   order[dest]=last
 }
 return order
}
export function hasReply(x:Sitting['items'][number]){return x.pick!==-1 || !!x.answer.trim()}
export function storeDraft(w:Workbook,x:Sitting):Workbook{
 if(w.sheets.some(s=>s.id===x.id))return w
 const old=w.drafts.find(d=>d.id===x.id)
 const draft=old?{...x,items:x.items.map((a,i)=>keepCourseHelp(a,old.items[i]))}:x
 return {...w,drafts:putFirst(w.drafts,draft)}
}
export function handIn(w:Workbook,c:Syllabus,x:Sitting,now=Date.now()):Workbook{
 if(w.sheets.some(s=>s.id===x.id))return w
 const draft=w.drafts.find(d=>d.id===x.id)
 if(!draft||draft.course!==x.course||draft.version!==x.version||draft.items.length!==x.items.length||draft.items.some((a,i)=>a.key!==x.items[i].key))throw Error('草稿已变动，请重新打开核对。')
 if(x.version!==c.version||x.course!==c.id)throw Error('课程有新版本，原稿已保留。请先核对题号。')
 const bank=questions(c)
 const readings=courseReadings(w,draft)
 const shown=new Set(w.sheets.filter(s=>s.course===x.course&&s.version===x.version&&s.at>=draft.started).flatMap(s=>s.results.map(r=>r.key)))
 const {items,...info}=x
 const results=items.map(({pickedText,...a},i):Answer=>{
  const it=bank.get(a.key)
  if(!it)throw Error('有题目暂时无法核对，作答仍在草稿中。')
  const {task:t,lesson}=it
  const choice=t.options!==undefined
  const status=(choice?a.pick<0:!a.answer.trim())?'skip':!choice?'self':a.pick===t.correct?'yes':'no'
  if(pickedText&&pickedText!==t.options?.[a.pick])throw Error('选项内容有变化，原答案仍在草稿中。')
  if(choice&&a.pick>=t.options!.length||!choice&&a.pick>=0)throw Error('选项变动，请重新打开题面。')
  const evidence=submittedEvidence(a,draft.items[i],readings.get(lesson)??0,shown.has(a.key))
  return {key:a.key,pick:a.pick,answer:a.answer,...evidence,lesson,status,question:t.question,points:t.points??1,chosen:t.options?.[a.pick]??a.answer,right:t.options?.[t.correct??-1]??'',explain:t.explain,why:t.feedback?.[a.pick]??'',rubric:t.rubric??[]}
 })
 return {...w,drafts:w.drafts.filter(s=>s.id!==x.id),sheets:[{...info,at:now,results},...w.sheets]}
}
export function ratingOf(w:Workbook,s:Sheet,r:Answer){
 return recent(w.ratings.filter(x=>x.sheet===s.id&&x.key===r.key))
}
export function marked(w:Workbook,s:Sheet,r:Answer,rating:Rating['rating'],reason:string):Workbook{
 const old=ratingOf(w,s,r)
 return {...w,ratings:putFirst(w.ratings,{...patch(old),course:s.course,lesson:r.lesson,version:s.version,sheet:s.id,key:r.key,rating,reason})}
}
export const frozen=(rating?:Rating)=>rating?.rating==='exclude'||rating?.rating==='hold'
export function grading(w:Workbook,s:Sheet){
 const list=s.results.filter(r=>!frozen(ratingOf(w,s,r))&&!courseAdvisory(s,r)?.exempt)
 const closed=list.filter(r=>r.right)
 const points=(rows:Answer[])=>rows.reduce((n,r)=>n+r.points,0)
 return {score:points(closed.filter(x=>x.status==='yes')),max:points(closed),open:points(list.filter(r=>!r.right)),skipped:list.filter(r=>r.status==='skip').length,held:s.results.length-list.length}
}
export function feedback(r:Answer,m?:Rating){
 if(m?.rating==='exclude')return '本人撤销计分'
 if(m?.rating==='hold')return '待核实'
 const prefix = repeatOnly(r)?'原题重做 · ':r.help?'借助帮助 · ':uncertainEvidence(r)?'查阅待确认 · ':independentByReport(r)?'自报未参考 · ':''
 const self=({sure:'符合要点',partial:'还不完整',again:'需要重做'} as Record<string,string>)[m?.rating||'']
 return prefix+{yes:'选择正确',no:'选择有误',self:self?'自评 · '+self:'对照要点自评',skip:'未作答'}[r.status]
}
export function ymd(ms:number,offset=0){
 const d=new Date(ms)
 d.setDate(d.getDate()+offset)
 return [d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-')
}
export type Follow=ReviewTarget & {due:string;reason:string;paused:boolean;pending:ReviewTarget[]}
export function follow(w:Workbook){
 const rates=new Map(w.ratings.slice().sort((a,b)=>a.at-b.at).map(m=>[m.sheet+'/'+m.key,m]))
 const dates=new Map(w.dates.slice().sort((a,b)=>a.at-b.at).map(m=>[m.course+'/'+m.version+'/'+m.lesson,m]))
 const sections=new Map<string,ReviewTarget[]>()
 const latest=new Map<string,ReviewTarget>()
 const seen=new Set<string>()
 for(const sheet of [...w.sheets].sort((a,b)=>b.at-a.at)){
  for(const r of sheet.results.slice().reverse()){
   const rating=rates.get(sheet.id+'/'+r.key)
   if(frozen(rating)||r.status==='skip')continue
   const section=sheet.course+'/'+sheet.version+'/'+r.lesson
   const identity=section+'/'+r.key
   if(seen.has(identity))continue
   seen.add(identity)
   const target={sheet,r,rating}
   const date=dates.get(section)
   const scheduled=date&&date.at>=sheet.at&&(date.paused||date.due)
   const advisory=courseAdvisory(sheet,r)
   if(advisory?.exempt&&!scheduled)continue
   const key=sheet.course+'/'+r.lesson+'/'+r.key
   const later=latest.get(key)
   if(!later)latest.set(key,target)
   else if(!scheduled&&matchesRetry(target,later.sheet.version,later.r.question))continue
   // Completing a guided step never settles a different question or certifies mastery.
   if(r.key.startsWith('s:')&&!needsPractice(r,rating))continue
   const rows=sections.get(section)??[]
   rows.push(target)
   sections.set(section,rows)
  }
 }
 const out:Follow[]=[]
 for(const [section,rows] of sections){
  const pending=rows.filter(t=>needsPractice(t.r,t.rating)&&!courseAdvisory(t.sheet,t.r)?.exempt).reverse()
  const {sheet,r,rating}=pending[0]??rows[0]
  const when=dates.get(section)
  const manual=when&&when.at>=sheet.at?when:undefined
  const wrong=pending.length>0
  const unsure=uncertainEvidence(r)
  const why=wrong?'上次有疑点，先复盘再重做':unsure?'阅读与本题的关联未确认':repeatOnly(r)?'已出过本题解析，换题再试':r.help?'上次借助了帮助':r.status==='self'?'上次为本人自评':independentByReport(r)?'自报未参考讲义，换题再试':'上次独立答对，再换个情境'
  const auto=ymd(sheet.at,wrong?0:r.status==='yes'&&!r.help&&!unsure?3:1)
  const reason=manual?.due||manual?.paused?'按你的安排':why
  out.push({sheet,r,rating,due:manual?.due||auto,reason,paused:manual?.paused??false,pending})
 }
 return out.sort((a,b)=>a.due.localeCompare(b.due)||b.sheet.at-a.sheet.at)
}
export function mergeWorkbook(a:Workbook,b:Workbook):Workbook{
 function merge<T extends {id:string;at:number}>(left:T[],right:T[]){
  const used=new Map(left.map(x=>[x.id,x]))
  for(const it of right)if(!used.has(it.id))used.set(it.id,it)
  return Array.from(used.values()).sort((l,r)=>r.at-l.at)
 }
 const sheets=merge(a.sheets,b.sheets)
 const done=new Set(sheets.map(s=>s.id))
 return {joins:merge(a.joins,b.joins),visits:merge(a.visits,b.visits),notes:merge(a.notes,b.notes),dates:merge(a.dates,b.dates),issues:merge(a.issues,b.issues),ratings:merge(a.ratings,b.ratings),sheets,drafts:merge(a.drafts,b.drafts).filter(d=>!done.has(d.id)),focus:a.focus}
}
