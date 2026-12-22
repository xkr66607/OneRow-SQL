import {useEffect,useMemo,useRef,useState} from 'react'
import { CourseLine } from './course-line'
import { ArrowLeft, ArrowRight, BookOpen, Check, ChevronRight, Download, ExternalLink, FilePenLine, Flag, ListTree, MessageCircleQuestion, Star } from 'lucide-react'
import {Spinner,Modal,useApp,download,errorText} from './ui.tsx'
import {initial} from './model.ts'
import {TextActions} from './method-links.tsx'
import {selectionInBlock,type ExcerptFocus} from './retrieval.ts'
import {getSyllabus,infoOf} from './syllabus-index.ts'
import {scopeOf,recent,questions,putFirst,patch} from './workbook.ts'
import {useWorkbook} from './workbook-ui.tsx'
import {Changes} from './course-changes.tsx'
import type {Syllabus,Topic,Unit} from './syllabus-types.ts'
import {classPlan} from './class-outline.ts'
import {ClassRange} from './class-range.tsx'
import {joined,shelfPath,sizeOf,readCount} from './syllabus-search.ts'
import {Cover} from './course-finder.tsx'
import {Assessment, SittingPage,Trial} from './course-quiz.tsx'
import {Marked,Papers} from './course-results.tsx'
import './semester.css'
import {localScope} from './local-space.ts'
import { DrawingStudio } from './drawing-studio.tsx'

export default function Semester(){
 const {id,route,lib:{workbook:w},go}=useApp()
 const draft=w.drafts.find(s=>s.id===id)
 const finished=w.sheets.find(s=>s.id===id)
 const [slug,section='']=id.split('~')
 const key=route==='sitting'?draft?.course:slug
 const [c,show]=useState<Syllabus>()
 const [err,set]=useState('')
 const [tryId,retry]=useState(0)
 useEffect(()=>{
  if(!key||route==='workbook'||route==='marked')return
  let alive=true
  getSyllabus(key).then(data=>{if(alive)show(data)},e=>{if(alive)set(errorText(e))})
  return ()=>{alive=false}
 },[key,tryId,route])
 if(route==='workbook')return <Papers tab={id}/>
 if(route==='marked'||(route==='sitting'&&finished))return <Marked id={id}/>
 if(err||!key)return <div className="sheet stack"><h1>课程暂时没有打开</h1><p role="alert">{err||'未找到本机答卷，可能已在另一台设备提交。'}</p>
 {key&&<button className="primary" onClick={()=>{set('');retry(x=>x+1)}}>再试一次</button>}
 <button className="link" onClick={()=>go('workbook')}>查看答卷记录</button><button className="link" onClick={()=>go('courses')}>回到课程</button></div>
 if(!c)return <div className="boot" role="status"><Spinner/>正在打开讲义…</div>
 if(route==='sitting'&&draft)return <SittingPage key={draft.id} c={c} initial={draft}/>
 if(route==='assess')return <Assessment c={c}/>
 if(route==='trial')return <Trial c={c} lesson={section}/>
 const chapter=c.chapters.find(ch=>ch.lessons.some(l=>l.id===section))
 const lesson=chapter?.lessons.find(l=>l.id===section)
 return chapter&&lesson?<Reader c={c} l={lesson} ch={chapter}/>:<Contents c={c} section={section}/>
}

function BookSources({c}:{c:Syllabus}){
 const info=infoOf(c.id)!
 function guide(){
  const txt=[c.title+' · 章节速查',c.version+' · 拾问自编 · 未经教师审定',c.scope,...c.chapters.flatMap(ch=>['第 '+ch.id+' 章 '+ch.title,ch.summary,...ch.lessons.map(l=>l.id+' '+l.title+(l.elective?'（选学）':l.electivePart?'（选读 · '+l.electivePart+'）':'')+'\n'+l.concept+'\n'+l.conditions)]),'公开依据',...c.sources.map(s=>s.title+' '+s.url+'\n'+s.proof+' · '+s.rights+' · '+(s.access||'链接待核实'))].join('\n\n')
  download(new Blob([txt],{type:'text/plain;charset=utf-8'}),'拾问-'+c.title+'-速查.txt')
 }
 return <details className="sw-more"><summary>教材版本、公开依据与使用范围</summary>
 <div className="sw-copy">
 <p>{c.scope}</p>
 <small>核对记录反映当次可取得的资料。题录只说明找到发布记录，第三方网页可能需要登录。点击链接才会前往原站。</small>
 {c.books.map(b=><div key={b.id}><strong>{b.title} · {b.edition}</strong><p>{b.authors} · {b.publisher}</p>{b.isbn&&<p>ISBN {b.isbn}</p>}</div>)}
 {c.sources.map(s=><div key={s.id}><a href={s.url} target="_blank" rel="noreferrer noopener">{s.title}<ExternalLink size={14}/></a><p>{s.proof}</p><small>{s.access||'链接待核实'} · {s.rights}</small></div>)}
 <small>拾问课程组 · {c.version} · 自编内容，未获教师审定。全课正文及练习 {Math.ceil(info.bytes/1024)} KB，第三方教材不在包内。</small>
 <button className="outline" onClick={guide}><Download/>下载自编速查表</button>
 </div></details>
}
function Contents({c,section}:{c:Syllabus;section:string}){
 const {w,write,go,launch,notice}=useWorkbook()
 const info=infoOf(c.id)!
 const record=joined(w,c.id)
 const seen=w.visits.filter(x=>x.course===c.id&&x.version===c.version)
 const last=recent(seen)
 const pending=w.drafts.filter(x=>x.course===c.id&&(!x.form.startsWith('class:')||x.form==='class:'+record?.id))
 const chosen=section.startsWith('@')?section.slice(1):c.chapters.find(ch=>ch.lessons.some(l=>l.id===last?.lesson))?.id||c.chapters[0].id
 const slot='shiwen:outline:'+localScope()+':'+c.id+':'+c.version
 const activeLesson=useRef<HTMLButtonElement|null>(null)
 const [resume]=useState(()=>{
   try{
     const cache=JSON.parse(sessionStorage.getItem(slot)||'null') as {filter:string,chapter:string,lesson:string}|null
     if(!cache||typeof cache.filter!=='string'||cache.filter.length>120)return
     if(section!==('@'+cache.chapter)&&history.state?.swOutline!==cache.lesson)return
     const ch=c.chapters.find(x=>x.id===cache.chapter)
     if(!ch?.lessons.some(l=>l.id===cache.lesson))return
     return cache
   }catch{return}
 })
 const [current,select]=useState(resume?.chapter||chosen)
 const [leaving,leave]=useState(false)
 const [filter,query]=useState(resume?.filter||'')
 useEffect(()=>{
   if(!resume)return
   const tick=requestAnimationFrame(()=>{
     activeLesson.current?.scrollIntoView({block:'center',behavior:'instant'})
     activeLesson.current?.focus({preventScroll:true})
   })
   return ()=>cancelAnimationFrame(tick)
 },[resume])
 function openLesson(ch:Unit,l:Topic){
   // Only a match in this published outline can be remembered. Never save free-form misses.
   try{
     const outline={filter:filter.slice(0,120),chapter:ch.id,lesson:l.id}
     sessionStorage.setItem(slot,JSON.stringify(outline))
     history.replaceState({...history.state,swOutline:l.id},'')
   }catch{/* the directory still works in private browsing */}
   go(shelfPath(c.id,l.id))
 }
 const [only,onlyShow]=useState(false)
 const plan=classPlan(c,record)
 const limited=only&&plan.ready
 const available=limited?c.chapters.filter(ch=>plan.chapters.includes(ch.id)).map(ch=>({...ch,lessons:ch.lessons.filter(l=>plan.sections.has(l.id))})):c.chapters
 const relevant=available.filter(ch=>!filter||ch.title.includes(filter)||ch.lessons.some(l=>l.title.includes(filter)||l.id.startsWith(filter)))
 const first=c.chapters[0].lessons[0].id
 const bank=useMemo(()=>questions(c),[c])
 async function toggle(){
  const ok=await write(prev=>{
   const old=joined(prev,c.id)
   const row={cohort:'',notice:'',source:'',chapters:[],...old,...patch(old),course:c.id,active:!record?.active}
   return {...prev,joins:putFirst(prev.joins,row)}
  })
  if(ok){leave(false);if(record?.active)notice('已移出在学，笔记和答卷仍在。')}
 }
 return <section className="sw-semester">
 <div className="sw-breadcrumb"><button onClick={()=>go('courses')}><ArrowLeft/>全部课程</button><span>{c.group}</span></div>
 <header className="sw-book-head">
 <Cover info={info}/>
 <div><h1>{c.title}</h1>
 <span className="sw-edition">{c.books[0].authors} · {c.books[0].edition}</span>
 <p>{c.chapters.length} 章 · {sizeOf(info)} 节{info.elective?'（选学 '+info.elective+' 节）':''} · {info.training} 道练习</p>
 <p>{c.hours?c.hours+' 学时 · ':''}已打开 {readCount(w,info)} / {sizeOf(info)} 节</p></div>
 <button className="outline" onClick={()=>record?.active?leave(true):toggle()}>{record?.active?<Check/>:<Star/>}{record?.active?'已加入':'加入在学'}</button>
 </header>
 <div className="sw-start-sources"><BookSources c={c}/></div>
 <Changes course={c}/>
 {leaving&&<Modal title="从在学课程移出？" onClose={()=>leave(false)}><p>本机的章节笔记、范围、答卷和复习安排都会保留。</p><button className="danger primary" onClick={toggle}>确认移出在学</button></Modal>}
 <div className="sw-console">
 <div className="sw-main-col">
 {pending.map(s=><button className="sw-return-line" key={s.id} onClick={()=>go('sitting/'+s.id)}><FilePenLine size={17}/>续答 · {s.name}<ChevronRight size={16}/></button>)}
 <div className="sw-actions">
 <button className="primary" onClick={()=>go(shelfPath(c.id,last?.lesson||first))}><BookOpen/>{last?'续读 '+last.lesson:'从第一节开始'}</button>
 <button className="outline" onClick={()=>go('assess/'+c.id)}><FilePenLine/>考核与组卷 · {c.exams.length}</button>
 </div>
 <ClassRange c={c} only={limited} filter={v=>{onlyShow(v);if(v){select(plan.chapters[0]??chosen);query('')}}}/>
 <div className="sw-chapters">
 <div className="sectionhead"><h2>课程目录</h2><input type="search" aria-label="在目录中查找" maxLength={120} placeholder="搜节号或标题" value={filter} onChange={e=>query(e.target.value.trim())}/></div>
 {!relevant.length&&<p>{limited?'本班范围内未找到，取消「只看本班」可查通用目录。':'没有这个节号或标题。可输入关键词的一部分。'}</p>}
 {relevant.map(ch=>{
 const expanded=!!filter||current===ch.id
 return <div className="sw-chapter" key={ch.id}>
 <button className="sw-unit" aria-expanded={expanded} onClick={()=>{query('');select(expanded?'':ch.id)}}>
 <span>{ch.id.padStart(2,'0')}</span><strong>{ch.title}</strong><small>{ch.lessons.length} 节</small><ChevronRight size={18}/></button>
 {expanded&&<div>
 {ch.lessons.filter(l=>!filter||ch.title.includes(filter)||l.title.includes(filter)||l.id.startsWith(filter)).map(l=>{
 const visited=seen.some(v=>v.lesson===l.id)
 const tried=w.sheets.some(s=>s.course===c.id&&s.version===c.version&&s.results.some(r=>r.lesson===l.id&&r.status!=='skip'))
 return <button className="sw-lesson-line" key={l.id} ref={resume?.lesson===l.id?activeLesson:undefined} aria-current={last?.lesson===l.id?'location':undefined} onClick={()=>openLesson(ch,l)}><span>{l.id}</span><span>{l.title}{l.elective?<small> · 选学</small>:l.electivePart?<small> · 含选读</small>:null}</span>
 <small>{tried?'练过':visited?'已读':'阅读'}</small></button>})}
 {(!limited||c.chapters.find(u=>u.id===ch.id)?.lessons.length===ch.lessons.length)&&<details><summary>本章回顾与综合练习</summary><p>{ch.summary}</p><button className="link" onClick={()=>launch(c,[bank.get('c:'+ch.id)!],ch.title+' · 章末综合','chapter')}>做综合任务<ArrowRight/></button></details>}
 </div>}
 </div>})}
 </div>
 </div>
 <aside className="sw-side">
 <h2>这门课学什么</h2><p>{c.objectives||c.scope}</p>
 {c.prerequisite&&<p>先修 · {c.prerequisite}</p>}

 <button className="sw-settings-line" onClick={()=>go('workbook/'+c.id)}><span>我的答卷、批注与勘误</span><ChevronRight/></button>
 </aside>
 </div>
 </section>
}
export function ReportIssue({c,l,taskKey=''}:{c:Syllabus;l:string;taskKey?:string}){
 const {write,notice}=useWorkbook()
 const [open,toggle]=useState(false),[body,edit]=useState('')
 async function submit(){
  const row={...patch(undefined),...scopeOf(c,l),key:taskKey,note:body.trim(),closed:false}
  if(!row.note)return
  if(await write(prev=>({...prev,issues:[row,...prev.issues]}))){
   edit('');toggle(false);notice('已存入本机勘误，可在答卷页查看和导出。')
  }
 }
 return <><button className="link" onClick={()=>toggle(true)}><Flag size={16}/>这处有疑问</button>
 {open&&<Modal title="标记待核实" onClose={()=>toggle(false)}><p>{c.title} · {l} · {c.version} {taskKey}</p>
 <textarea aria-label="疑点说明" placeholder="哪一个条件、答案或出处需要再查？" maxLength={2000} value={body} onChange={e=>edit(e.target.value)}/>
 <p>先保存在本机，不会擅自发布个人材料。</p><button className="primary" onClick={submit} disabled={!body.trim()}>保存勘误</button></Modal>}</>
}

function Reader({c,l,ch}:{c:Syllabus;l:Topic;ch:Unit}){
 const {w,go,write,launch,notice}=useWorkbook()
 const {lib,add}=useApp()
 const bank=useMemo(()=>questions(c),[c])
 const lessons=c.chapters.flatMap(v=>v.lessons)
 const index=lessons.findIndex(x=>x.id===l.id)
 const prev=lessons[index-1],next=lessons[index+1]
 const origin=scopeOf(c,l.id)
 const related=(v:{course:string;version:string;lesson:string})=>v.course===c.id&&v.version===c.version&&v.lesson===l.id
 const notes=w.notes.filter(related).sort((a,b)=>b.at-a.at)
 const [chosen,readNote]=useState(notes[0]?.id??'')
 const note=notes.find(x=>x.id===chosen)??notes[0]
 const [draft,set]=useState(note?.body||'')
 const [focus,select]=useState(recent(w.visits.filter(related))?.section||'concept')
 const [selection,highlight]=useState<ExcerptFocus>()
 const [ask,askFor]=useState(false)
 const [q,edit]=useState(l.question)
 const [saving,working]=useState(false)
 const [status,statusOf]=useState('')
 const area=useRef<HTMLDivElement>(null)
 const name=c.title+' · '+l.id+' '+l.title
 const edition=c.books.find(b=>b.id===ch.book)!
 const source=[name,edition.edition,c.version].join(' / ')
 const blocks=[['concept','概念',l.concept],['conditions','成立条件',l.conditions],['example','例题推演',l.example],['trap','常见错解',l.trap]]
 const now=blocks.find(b=>b[0]===focus)??blocks[0]
 const picked=selection?.source===now[2]?now[2].slice(selection.begin,selection.end).trim().slice(0,5000):''
 const steps=l.steps?.map((_,i)=>bank.get('s:'+l.id+':'+i)!)||[]
 const seenSteps=new Set(w.sheets.filter(r=>r.course===c.id&&r.version===c.version).flatMap(s=>s.results).filter(x=>x.lesson===l.id).map(x=>x.key))
 const ready=steps.find(x=>!seenSteps.has(x.key))
 const returnDraft=recent(w.drafts.filter(d=>d.course===c.id&&(!d.form.startsWith('class:')||d.form==='class:'+joined(w,c.id)?.id)&&d.items.some(a=>bank.get(a.key)?.lesson===l.id)&&d.version===c.version))
 const refId=useRef(note?.id||crypto.randomUUID())
 const lastWritten=useRef(note?.body)
 useEffect(()=>{
  if(!note||note.id===refId.current&&lastWritten.current===note.body)return
  if(draft!==(lastWritten.current??'')){statusOf('另一个版本已到达，先保留你的输入。');return}
  refId.current=note.id
  lastWritten.current=note.body
  set(note.body)
  statusOf('已读入最新版本')
 },[note?.id,note?.body])
 useEffect(()=>{
  void write(b=>{
   const old=recent(b.visits.filter(related))
   const visits=putFirst(b.visits,{...patch(old),...origin,section:focus,opened:{...old?.opened,[now[0]]:now[2]}})
   const drafts=b.drafts.map(d=>{
    if(d.course!==c.id||d.version!==c.version)return d
    const items=d.items.map(a=>bank.get(a.key)?.lesson===l.id&&!a.help?{...a,help:true}:a)
    return {...d,items}
   })
   return {...b,visits,drafts}
  })
 },[c.id,l.id,focus])
 async function store(body=draft,star?:boolean){
  if(!note&&!body&&!star)return true
  const id=refId.current
  const ok=await write(b=>{
   const local=b.notes.find(v=>v.id===id)
   const row={...origin,id,at:Date.now(),body,star:star??local?.star??false}
   if(local&&local.body===body&&local.star===row.star)return b
   // Do not overwrite a revision that arrived while this editor was open.
   if(local&&local.body!==lastWritten.current&&local.body!==body)throw Error('笔记已在其他位置改动。请先核对两份文字。')
   lastWritten.current=body
   return {...b,notes:putFirst(b.notes,row)}
  })
  statusOf(ok?'已存本机':'还没存好，请重试')
  return ok
 }
 useEffect(()=>{
  if(!draft&&!note?.body||draft===note?.body)return
  statusOf('正在保存…')
  const timer=setTimeout(()=>void store(),160)
  const flush=()=>{if(document.hidden)void store()}
  document.addEventListener('visibilitychange',flush)
  return ()=>{clearTimeout(timer);document.removeEventListener('visibilitychange',flush)}
 },[draft])
 async function leave(path:string){
  if(await store())go(path)
 }
 function choose(key:string){select(key);highlight(undefined)}
 function focusText(){
  const range=area.current&&selectionInBlock(area.current,now[2],window.getSelection())
  if(range)highlight(range)
 }
 async function guide(){
  if(saving||!q.trim())return
  working(true)
  const part=picked||now[2]
  const e=initial(q.trim(),{text:part,course:c.title,sourceName:source+' · '+now[1]})
  const prior=lib.entries.find(x=>!x.local&&!x.archived&&!x.verify&&x.text===e.text&&x.sourceName===e.sourceName&&x.prompt===e.prompt)
  if(await store()&&(prior||await add([e])))go('guide/'+(prior?.id||e.id))
  working(false)
 }
 const course=shelfPath(c.id)+'~@'+ch.id
 return <div className="sw-semester">
 <div className="sw-breadcrumb">
 <button onClick={()=>leave(course)}><ListTree/>课程目录</button><span>{c.title}　/　{ch.title}</span></div>
 <div className="sw-console">
 <article className="sw-article">
 <span className="sw-section-index">第 {l.id} 节{l.elective?' · 选学':''}</span>
 <h1>{l.title}</h1>
 {l.electivePart&&<small>节内选读 · {l.electivePart}</small>}
 <p className="sw-lead"><CourseLine course={c.id} value={l.question}/></p>
 {!!l.prereq.length&&<div className="sw-prereq"><span>先修</span>{l.prereq.map((item,j)=>{
   const found=lessons.find(x=>x.id===item||x.title===item)
   return found&&found!==l?<button key={j} className="link" onClick={()=>leave(shelfPath(c.id,found.id))}>{found.title} ↗</button>:<small key={j}>{item}</small>
 })}</div>}
 <div className="sw-slices" aria-label="阅读内容">{blocks.map(([key,title])=><button key={key} aria-pressed={now[0]===key} onClick={()=>choose(key)}>{title}</button>)}</div>
 <div className={'sw-exposition sw-'+now[0]} tabIndex={0} ref={area} onPointerUp={focusText} onKeyUp={focusText} onTouchEnd={focusText}>
 {now[2].split('\n').map((s,i)=><p key={i}><CourseLine course={c.id} value={s}/></p>)}</div>
 {picked&&<button className="sw-selected" onClick={()=>highlight(undefined)}>已选「{picked.slice(0,48)}」 · 取消</button>}
 <div className="sw-inline">
 <button className="link" onClick={()=>askFor(true)}><MessageCircleQuestion size={17}/>{picked?'只问选中文字':'问这一步'}</button>
 <button className="link" onClick={()=>store(draft,!note?.star)}><Star size={17} fill={note?.star?'currentColor':'none'}/>{note?.star?'已收藏':'收藏'}</button>
 <ReportIssue c={c} l={l.id}/>
 </div>
 <TextActions key={[now[0],selection?.begin,selection?.end].join(':')} title={name} source={source+' · '+now[1]} text={now[2]} selection={selection} topic={'course:'+c.id+'~'+l.id} before={()=>store()}/>
 <div className="sw-actions">
 {now!==blocks[3]&&<button className="outline" onClick={()=>choose(blocks[blocks.indexOf(now)+1][0])}>看{blocks[blocks.indexOf(now)+1][1]}<ArrowRight size={16}/></button>}
 {returnDraft?<button className="primary" onClick={()=>leave('sitting/'+returnDraft.id)}>继续上次作答</button>:
 <button className="primary" onClick={async()=>{if(await store())await launch(c,[ready||bank.get('t:'+l.id)!],l.title+' · '+(ready?.name||'随堂训练'),ready?'step':'lesson',0,!ready&&seenSteps.has('t:'+l.id))}}>{ready?ready.name:'做随堂练习'}<ArrowRight/></button>}
 </div>
 {c.id==='drawing'&&l.tasks?.length ? <DrawingStudio key={l.id} course={c} lesson={l} leave={leave}/> : null}
   <details className="sw-more"><summary>分步练、换情境与章节挑战</summary><div className="sw-copy">
 {[...steps,bank.get('t:'+l.id)!,bank.get('v:'+l.id)!,...Array.from(bank.values()).filter(x=>x.key.startsWith('l:'+l.id+':')),bank.get('c:'+ch.id)!].map(it=>
 <button key={it.key} className="sw-settings-line" onClick={async()=>{if(await store())await launch(c,[it],l.title+' · '+it.name,it.key.startsWith('s:')?'step':it.key.startsWith('v:')?'transfer':'lesson',0,seenSteps.has(it.key))}}>
 <span><b>{it.name}</b><small>{seenSteps.has(it.key)?'练过 · 可重做':'还未提交'}</small></span><ChevronRight size={17}/></button>)}
 </div></details>
 <div className="sw-pager">
 <button disabled={!prev} onClick={()=>leave(shelfPath(c.id,prev?.id))}><ArrowLeft/>上一节</button>
 {next?<button onClick={()=>leave(shelfPath(c.id,next.id))}>下一节 · {next.title}<ArrowRight/></button>:<button onClick={()=>leave('assess/'+c.id)}>进入考核<ArrowRight/></button>}
 </div>
 </article>
 <aside className="sw-side">
 <details className="sw-more"><summary>本节依据</summary>
 {!l.sources?.length&&<p>依据本章指定版本的教学范围编写，未单列原书页码。</p>}
 {c.sources.filter(s=>l.sources?.length?l.sources.includes(s.id):c.books.find(b=>b.id===ch.book)?.source===s.id).map(s=><div className="sw-copy" key={s.id}>
 <a target="_blank" rel="noreferrer noopener" href={s.url}>{s.title} <ExternalLink size={14}/></a>
 <p>{s.proof}</p><small>{s.access||'链接待核实'} · {s.rights}</small>
 </div>)}</details>
 <h2>我的页边笔记</h2>
 {notes.length>1&&<div className="stack"><small>本节有 {notes.length} 份笔记，分别保留</small>
 {notes.map((n,i)=><button key={n.id} className="soft" aria-pressed={n.id===note?.id} onClick={async()=>{
  if(n.id===note?.id||!(await store()))return
  refId.current=n.id;lastWritten.current=n.body;readNote(n.id);set(n.body)
 }}>第 {i+1} 份 · {n.body.slice(0,32)||'仅收藏'}</button>)}</div>}
 <textarea rows={4} aria-label="本节批注" maxLength={6000} placeholder="哪条条件容易漏？记下自己的理解…" value={draft} onChange={e=>set(e.target.value)} onBlur={()=>void store()}/>
 <div className="sectionhead"><small role="status">{status||'先存本机'}</small><button className="link" onClick={async()=>{if(await store())notice('已核对本机笔记。')}}>保存笔记</button></div>
 <button className="sw-settings-line" onClick={()=>leave('workbook/'+c.id)}><span>答卷与本课疑问</span><ChevronRight/></button>
 <h3>本章回顾</h3><p>{ch.summary}</p><BookSources c={c}/>
 <small>{source} · 自编讲义</small>
 </aside>
 </div>
 {ask&&<Modal title="问这一步" onClose={()=>askFor(false)}>
 <p>{source} · {now[1]}</p>
 <blockquote>{picked||now[2]}</blockquote>
 <label>我想问<textarea rows={2} maxLength={600} value={q} onChange={e=>edit(e.target.value)}/></label>
 <small>先把所选原文和问题存入本机。使用联网辅导前还能再选原句并确认。</small>
 <button className="primary" disabled={!q.trim()||saving} onClick={guide}>带着原句去提问</button>
 </Modal>}
 </div>
}
