import {useState} from 'react'
import {ArrowRight, Clock, Pin, Repeat2,ArrowUpRight} from 'lucide-react'
import {useApp,Modal} from './ui.tsx'
import {studyStops} from './bookmarks.tsx'
import {dueOn,resume,safeTitle, type Library} from './model.ts'
import {currentGuide} from './guide.ts'
import {recalls} from './study.ts'
import {nextStep} from './step-check.ts'
import {pendingLab,labSource} from './lab-check.ts'
import {infoOf} from './syllabus-index.ts'
import {practicePath,shelfPath} from './syllabus-search.ts'
import {recent,follow,ymd} from './workbook.ts'
import {useWorkbook} from './workbook-ui.tsx'
import {topicBy,bookBy} from './catalog.ts'
import {dueIndex} from './retrieval.ts'
import {lookup} from './studio.ts'
import type {ClassVideo} from './class-video-core.ts'
type Pick={dest:string;name:string;tip:string;at:number;priority:number;label?:string;kind?:'personal'|'course'|'due'|'pending'|'review'|'project'|'video'|'personalReview'}
export function nextTasks(lib:Library,today:string,video?:ClassVideo){
 const w=lib.workbook
 const picks:Pick[]=studyStops(lib).map(x=>({...x,priority:x.dest.startsWith('paper/')&&x.tip.startsWith('做到')?75:20}))
 const step=nextStep(lib.entries,today)
 const old=lib.study
 const e=resume(lib)
 if(step)picks.push({kind:'due',dest:'step/'+step.e.id,name:'先独立试一次',tip:step.e.course,priority:96,at:step.c.at})
 if(old.session)picks.push({kind:'pending',dest:'solve',name:old.session.title,tip:'继续未交练习',priority:93,at:old.session.started})
 else if(recalls(old,today).length)picks.push({kind:'review',dest:'review',name:'短课隔日复测',tip:'先不看提示，试一道新题',priority:80,at:0})
 else {
  const j=old.journals[0]
  const short=topicBy(j?.topic??'')||bookBy(old.joined[0]||'')?.lessons[0]
  if(short)picks.push({kind:'course',dest:'learn/'+short.id,name:short.title,tip:'互动短课',priority:lib.study.layout==='subjects'?36:20,at:j?.updated??0})
 }
 const dueEntries=dueOn(lib.entries,today).filter(x=>!x.verify&&!x.archived&&x.id!==step?.e.id)
 for(const x of dueEntries)picks.push({kind:'personalReview',dest:'test/'+x.id,name:x.local?'本机疑问':safeTitle(x),tip:x.draft?'继续作答':'今天到期 · 先独立试一次',priority:x.id===lib.pinned?100:x.draft?85:83,at:x.updated})
 if(e&&e.id!==step?.e.id&&!dueEntries.some(x=>x.id===e.id)){
  const anchor=e.guidance?.find(g=>currentGuide(e,g))
  const guiding=anchor&&!anchor.done&&anchor.tried.trim()&&!e.draft?.response&&!e.draft?.why&&!e.draft?.variation&&!e.attempts.at(-1)?.dispute
  picks.push({kind:'personal',name:e.local?'本机资料':safeTitle(e),dest:(guiding?'guide/':e.draft&&!e.verify?'test/':'item/')+e.id,tip:e.local?'本机留存':e.course,priority:e.id===lib.pinned?100:e.draft?85:guiding?72:30,at:e.updated})
 }
 for(const d of w.drafts)picks.push({dest:'sitting/'+d.id,name:d.name,tip:'未交卷 · 做到第 '+(d.index+1)+' 题',priority:92,at:d.at,label:'继续作答'})
 for(const {sheet:s,r,reason} of follow(w).filter(x=>!x.paused&&x.due<=today)){
   const c=infoOf(s.course)
   if(!c||c.version!==s.version)continue
   const lesson=c.chapters.flatMap(ch=>ch.lessons).find(t=>t.id===r.lesson)
   if(lesson)picks.push({dest:practicePath(s.course,r.lesson),name:lesson.title,tip:c.title+' · '+reason,at:s.at,priority:81,label:'独立试一次'})
 }
 const done=recent(w.sheets)
 if(done?.form==='step'&&infoOf(done.course)?.version===done.version){
   picks.push({dest:'marked/'+done.id,name:done.name,tip:'上一步作答已保存，再试下一步',priority:60,at:done.at,label:'继续推演'})
 }
 for(const v of w.visits){
  const c=infoOf(v.course)
  const l=c?.chapters.flatMap(ch=>ch.lessons).find(t=>t.id===v.lesson)
  if(!l||!c||v.version!==c.version)continue
  picks.push({dest:shelfPath(c.id,l.id),name:l.title,tip:c.title+' · 第 '+l.id+' 节',priority:old.layout==='subjects'?36:28,at:v.at,label:'继续这节'})
 }
 const p=lib.projects.list.find(x=>!x.archived&&x.retrieval&&lookup(lib.entries,x.origin)&&dueIndex(x.retrieval)>=0)??lib.projects.list.find(x=>!x.archived)
 if(p)picks.push({dest:'project/'+p.id,kind:'project',name:'学习项目 · '+({skill:'练习对比',memory:'主动回忆',research:'原文对读'})[p.kind],tip:({skill:'对比两段作品',memory:'回忆练习',research:'核对证据与局限'})[p.kind],priority:p.retrieval&&dueIndex(p.retrieval)>=0?82:31,at:p.updated})
 if(video)picks.push({kind:'video',dest:'video/'+video.id,name:'这节课标了 '+video.marks.length+' 处',tip:'回到本机课堂录像',priority:ymd(video.created)===today?62:23,at:video.created})
 for(const lab of lib.benches.list){
  if(lab.work.kind!=='experiment') continue
  const i=pendingLab(lab.work,today)
  if(i<0||!labSource(lib.entries,lab.work.parent))continue
  const dest='lab/'+lab.id
  const oldPick=picks.findIndex(x=>x.dest===dest)
  if(oldPick>=0)picks.splice(oldPick,1)
  picks.push({dest,name:'只换一个条件',tip:'实验换题 · 第 '+(i+1)+' 轮',priority:97,at:lab.updated,label:lab.work.history[i].check?.opened?'接着做':'独立试一次'})
 }
 const pref=w.focus
 const rank=(x:Pick)=>x.dest===pref.pinned?110:x.priority
 return picks.filter(x=>!(pref.skip===x.dest&&pref.until>today)).sort((a,b)=>rank(b)-rank(a)||b.at-a.at)
}
export function FocusLine({picks,children}:{picks:Pick[];children?:React.ReactNode}){
 const {w,write,go,notice}=useWorkbook()
 const {lib}=useApp()
 const [dialog,show]=useState(false)
 const x=picks[0]
 const pinned=w.focus.pinned===x?.dest
 async function update(path:string,later=false){
  const ok=await write(b=>({...b,focus:later?{pinned:'',skip:path,until:ymd(Date.now(),1)}:{...b.focus,pinned:path}}))
  if(ok){show(false);notice(later?'今天先收起，原任务保留。':path?'已置顶到今日':'已取消置顶')}
 }
 if(!x){
   if(w.focus.skip&&w.focus.until>ymd(Date.now()))return <button className="link" onClick={()=>write(b=>({...b,focus:{...b.focus,skip:'',until:''}}))}>恢复今天收起的任务</button>
   return null
 }
 return <div className="sw-focus">
 <div className="sectionhead">
  <small>{pinned?'已置顶':'接下来'}　·　{lib.study.layout==='tasks'?'任务优先':'课程优先'}</small>
  <button className="link" onClick={()=>show(true)}><Repeat2 size={16}/>更换或稍后</button>
 </div>
 {x.kind?children:<button className="sw-focus-go" onClick={()=>go(x.dest)}><span><small>{x.tip}</small><strong>{x.name||'上次的学习'}</strong></span><span>{x.label||'继续'}<ArrowRight size={18}/></span></button>}
 {dialog&&<Modal title="今天先做什么" onClose={()=>show(false)}>
  <p>优先恢复你固定的内容、已开始的作答和到期复测，其他练习留在复习页。</p>
  <div className="sw-actions"><button className="outline" onClick={()=>update(pinned?'':x.dest)}><Pin/>{pinned?'取消置顶':'置顶当前任务'}</button><button className="outline" onClick={()=>update(x.dest,true)}><Clock/>明天再说</button></div>
  {picks.slice(1,8).map(y=><div className="sw-choice" key={y.dest}><button onClick={()=>{show(false);if(['review','due','project','video'].includes(y.kind??''))void update(y.dest);else go(y.dest)}}><span>{y.name}<small>{y.tip}</small></span><ArrowUpRight size={16}/></button>
   <button className="link" onClick={()=>update(y.dest)}>置顶</button></div>)}
  {w.focus.skip&&<button className="link" onClick={()=>{void write(b=>({...b,focus:{...b.focus,skip:'',until:''}}));show(false)}}>撤销稍后处理</button>}
 </Modal>}
 </div>
}
