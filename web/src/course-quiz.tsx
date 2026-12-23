import {useEffect,useMemo,useRef,useState} from 'react'
import { CourseLine } from './course-line'
import {ArrowLeft,ArrowRight,BookOpen,Check,ChevronRight,Lightbulb,Pause,Play,Send,Volume2} from 'lucide-react'
import type {Syllabus,Prompt} from './syllabus-types.ts'
import {useWorkbook} from './workbook-ui.tsx'
import {courseReadings,declareReading,evidenceNote,helpedBy,readingChoice} from './course-aid.ts'
import {matchesRetry} from './course-review.ts'
import {displayOrder,follow,handIn,hasReply,questions,recent,storeDraft,type Sitting,type Item} from './workbook.ts'
import {questionHistory} from './question-history.ts'
import {classPlan,classNameOf,sameClassForm} from './class-outline.ts'
import {joined,shelfPath} from './syllabus-search.ts'
import {Modal,useApp} from './ui.tsx'

export function Assessment({c}:{c:Syllabus}){
 const {w,go,launch}=useWorkbook()
 const [form,choose]=useState(0)
 const [custom,toggle]=useState(false)
 const [limit,range]=useState(12),[unseen,limitTo]=useState(false)
 const selection=joined(w,c.id)
 const plan=classPlan(c,selection)
 const defaults=plan.ready?plan.chapters:[]
 const [restrict,limitScope]=useState(plan.active)
 const scoped=restrict&&plan.active
 const [chapters,select]=useState(plan.active?defaults:c.chapters.map(ch=>ch.id))
 const exam=c.exams[form]
 const bank=useMemo(()=>questions(c),[c])
 const prior=useMemo(()=>questionHistory(w,c,bank),[w,c,bank])
 const drafts=w.drafts.filter(x=>x.course===c.id)
 const byChapter=c.chapters.filter(ch=>chapters.includes(ch.id)).map(ch=>{
   const own=new Set(ch.lessons.filter(l=>!scoped||(plan.ready&&plan.sections.has(l.id))).map(l=>l.id))
   const full=own.size===ch.lessons.length
   return Array.from(bank.values()).filter(q=>!q.key.startsWith('s:')&&!q.key.startsWith('e:')&&own.has(q.lesson)&&(full||!/^(c|b):/u.test(q.key))&&(!unseen||prior.fresh(q.key)))
 })
 const chosen=byChapter.flatMap((x,i)=>x.map((it,j)=>({it,pos:j*byChapter.length+i}))).sort((a,b)=>a.pos-b.pos).slice(0,limit).map(v=>v.it)
 const formal=exam.tasks.map((_,i)=>bank.get('e:'+form+':'+i)!)
 const items=custom?chosen:formal
 const counts=prior.counts(items)
 const fresh=counts.new+counts.related
 const minutesDefault=custom?0:exam.minutes||0
 const [minutes,duration]=useState(minutesDefault)
 const covered=new Set(items.map(it=>c.chapters.find(ch=>ch.lessons.some(l=>l.id===it.lesson))?.id))
 const classId=custom&&scoped&&selection?'class:'+selection.id:custom?'mix':'exam'
 const title=custom&&scoped&&selection?(classNameOf(selection)+' · 班内练习').slice(0,390):custom?'章节自测':exam.title
 const waiting=recent(drafts.filter(d=>sameClassForm(d.form,classId)&&d.version===c.version&&items.length===d.items.length&&d.items.every((a,i)=>a.key===items[i].key)))
 return <section className="sw-semester">
 <div className="sw-breadcrumb"><button onClick={()=>go(shelfPath(c.id))}><ArrowLeft/>回课程</button><span>{c.title}</span></div>
 <div className="sw-console">
 <div className="sw-main-col">
 <h1>考核与练习</h1>
 <div className="sw-slices">
 <button aria-pressed={!custom} onClick={()=>{toggle(false);duration(exam.minutes||0)}}>独立命题</button>
 <button aria-pressed={custom} onClick={()=>{toggle(true);duration(0)}}>章节组卷</button>
 </div>
 {custom?<div className="sw-copy">
 <p>从章节训练、迁移题和综合任务中选题。优先让每个所选章都有练习，不调用模型。</p>
 <div className="sw-actions"><button className="outline" onClick={()=>{limitScope(false);select(chapters.length?[]:c.chapters.map(x=>x.id))}}>{chapters.length?'清空所选':'全选章节'}</button>
 {!!defaults.length&&<button className="outline" onClick={()=>{select(defaults);limitScope(true)}} aria-pressed={scoped}>按我的班级范围</button>}</div>
 {scoped&&<div className="sw-preview"><p>{plan.ready?'只从本班匹配的 '+plan.sections.size+' 节中选题。未选完整章时跳过跨节综合题。':'本班范围未匹配或版本已变，请回课程核对。'}</p><button className="link" onClick={()=>{limitScope(false);select(c.chapters.map(x=>x.id))}}>改从完整目录选题</button></div>}
 {!scoped&&<fieldset className="sw-scope"><legend>章节范围</legend>
 {c.chapters.map(ch=><label key={ch.id}><input type="checkbox" checked={chapters.includes(ch.id)} onChange={e=>select(e.target.checked?[...chapters,ch.id]:chapters.filter(x=>x!==ch.id))}/>{ch.id}　{ch.title}</label>)}</fieldset>}
 <label className="sw-inline-field"><input type="checkbox" checked={unseen} onChange={e=>limitTo(e.target.checked)}/>排除原题和旧版同号待核题</label>
 <label>目标题量<input type="number" min={1} max={100} value={limit||''} onChange={e=>range(Math.max(0,Math.min(100,Math.floor(Number(e.target.value)))))}/></label>
 <p>覆盖 {covered.size} / {chapters.length} 个所选章。{items.length<limit?'符合条件的题数不足，未用重复题填补。':''}</p>
 </div>:<>
 <div className="sw-exams">
 {c.exams.map((e,i)=><button key={i} aria-pressed={i===form} onClick={()=>{choose(i);duration(e.minutes||0)}}>
 <span><strong>{e.title}</strong><small>{e.tasks.length} 题 · {e.tasks.reduce((n,t)=>n+(t.points??1),0)} 分</small></span>{i===form?<Check size={18}/>:<ChevronRight size={16}/>}</button>)}</div>
 <div className="sw-copy">
 <h2>考核范围</h2><p>{exam.scope}</p>
 <details open><summary>复习提纲</summary><p>{exam.review}</p></details>
 </div></>}
 </div>
 <aside className="sw-side">
 <h2>{custom?'我的章节卷':exam.title}</h2>
 <p>{items.length} 题 · {fresh} 题无入卷记录</p>
 <small>已入卷 {counts.same} 题 · 新题中同节练过 {counts.related} 题{counts.unknown?' · 旧稿同号待核 '+counts.unknown+' 题':''}。本课含草稿，跨版按题面查重。只统计现有记录。</small>
 <p>客观题 {items.filter(i=>i.task.options).length} 道，其他对照量规自评。交卷前不显示答案。</p>
 <small>自编练习 · 未经教师审定。未纳入本班通知的范围不能当作考试安排。</small>
 <label>计时提醒（分钟）<input type="number" min={0} max={1440} value={minutes||''} placeholder="不计时" onChange={e=>duration(Math.min(1440,Math.max(0,Math.floor(Number(e.target.value)))))}/></label>
 <small>离开时暂停，时间到只提醒。可随时继续，个人练习不向学校提交。</small>
 <small>作答期间读过同版同节讲义，可在对应题目说明是否参考。只影响复习建议，不扣分。</small>
 <button className="primary" disabled={!items.length} onClick={()=>waiting?go('sitting/'+waiting.id):launch(c,items,title,classId,minutes)}>{waiting?'继续未交答卷':'开始作答'}<ArrowRight/></button>
 {!!drafts.length&&<button className="link" onClick={()=>go('workbook/'+c.id)}>查看本课 {drafts.length} 份未交卷</button>}
 </aside>
 </div></section>
}
export function Trial({c,lesson}:{c:Syllabus;lesson:string}){
 const {w,go,launch}=useWorkbook()
 const bank=useMemo(()=>questions(c),[c])
 const title=c.chapters.flatMap(ch=>ch.lessons).find(l=>l.id===lesson)?.title
 const prior=useMemo(()=>questionHistory(w,c,bank),[w,c,bank])
 const history=w.sheets.filter(s=>s.course===c.id&&s.version===c.version).sort((a,b)=>b.at-a.at).flatMap(s=>s.results.filter(r=>r.lesson===lesson).map(r=>r.key))
 const choices=['v:'+lesson,'t:'+lesson,...[...bank.values()].filter(x=>x.lesson===lesson&&/^[lcb]:/.test(x.key)).map(x=>x.key)]
 const key=choices.find(prior.fresh)||choices.find(x=>x!==history[0])||choices[0]
 const item=bank.get(key)
 const pending=useMemo(()=>{
   const todo=new Map<string,Item>()
   for(const row of follow(w)){
    if(row.sheet.course!==c.id||row.r.lesson!==lesson)continue
    for(const t of row.pending){
     const candidate=bank.get(t.r.key)
     if(candidate?.lesson===lesson&&matchesRetry(t,c.version,candidate.task.question))todo.set(candidate.key,candidate)
    }
   }
   return [...todo.values()]
 },[w,c,lesson,bank])
 return <section className="sw-quiz">
 <div className="sw-breadcrumb"><button onClick={()=>go('workbook')}><ArrowLeft/>答卷记录</button><span>{c.title}</span></div>
 <div className="sw-pad">
 <h1>{title||'课程目录已更新'}</h1>
 {!!pending.length&&<div className="sw-exposition">
 <h2>本节还有 {pending.length} 题待巩固</h2>
 <p>先试原题，交卷后再看上次的依据。每题单独记录。</p>
 {pending.map(t=><div key={t.key}>
 <p><CourseLine course={c.id} value={t.task.question}/></p>
 <button className="outline" onClick={()=>launch(c,[t],title+' · '+t.name+'重答','review')}>重做这题 · {t.name}<ArrowRight/></button>
 </div>)}</div>}
 {!pending.some(p=>p.key===key)&&<>
 <p>{item?!prior.fresh(key)?'本节没有可确认的新题。原题或旧稿同号题按重做练习。':'先不看上次的答案，试一道没有入卷记录的题。':'未找到对应题目，历史作答仍可回看。'}</p>
 {item&&<button className="primary" onClick={()=>launch(c,[item],title+' · '+item.name,'follow')}>{prior.fresh(key)?'独立试一次':'重做一次'}<ArrowRight/></button>}
 </>}
 <button className="link" onClick={()=>go(shelfPath(c.id,lesson))}>先回讲义</button></div></section>
}
function English({task,onHelp}:{task:Prompt;onHelp:()=>Promise<boolean>}){
 const [msg,set]=useState(''),[text,read]=useState(false)
 useEffect(()=>()=>{if('speechSynthesis' in window)speechSynthesis.cancel()},[])
 function play(){
  if(!task.listen||!('speechSynthesis' in window)){set('设备没有可用的朗读服务，可展开文字稿。');return}
  speechSynthesis.cancel()
  const voice=speechSynthesis.getVoices().find(v=>v.localService&&/^en[-_]/i.test(v.lang))
  if(!voice){set('未找到本机英文语音，可用文字稿练习。');return}
  const x=new SpeechSynthesisUtterance(task.listen)
  x.voice=voice;x.lang=voice.lang;x.rate=.93;x.onend=()=>set('已读完，可再次播放。');x.onerror=()=>set('朗读中断，可展开文字稿。')
  speechSynthesis.speak(x);set('正在本机朗读…')
 }
 return <div className="sw-copy">
 {task.listen&&<><div className="sw-actions"><button className="outline" onClick={play}><Volume2/>播放听力</button>
 <button className="link" onClick={async()=>{if(text||await onHelp())read(!text)}}>{text?'收起文字稿':'看文字稿 · 记为帮助'}</button></div>
 {msg&&<small role="status">{msg}</small>}{text&&<p lang="en">{task.listen}</p>}</>}
 {task.speak&&<small>先按题目大声表达，再记下自己的要点。可在「对照作品」录两遍比较，口语按要点自评。</small>}
 </div>
}
export function SittingPage({c,initial}:{c:Syllabus;initial:Sitting}){
 const {write,go,w}=useWorkbook()
 const [x,view]=useState(initial)
 const readings=useMemo(()=>courseReadings(w,initial),[w.visits,initial.course,initial.version,initial.started])
 const [ok,stored]=useState('进度已存本机')
 const active=useRef(x)
 const [committed,publish]=useState(initial)
 const {block}=useApp()
 const livePage=useRef(true)
 useEffect(()=>{
  livePage.current=true
  return ()=>{livePage.current=false;block('')}
 },[block])
 const session=useRef(Date.now())
 const [elapsed,tick]=useState(x.spent)
 const [paused,stop]=useState(false)
 const [confirm,ask]=useState(false)
 const lock=useRef(false)
 const bank=useMemo(()=>questions(c),[c])
 const item=x.items[x.index],current=bank.get(item.key),t=current?.task
 const timed=!!x.minutes
 const multi=['mix','exam'].includes(x.form)
 const diff=()=>Math.min(86400000,active.current.spent+(session.current?Math.max(0,Date.now()-session.current):0))
 async function update(next:Sitting,freeze=false){
  if(lock.current)return false
  const spent=timed?diff():0
  session.current=freeze?0:Date.now()
  const at=Math.max(Date.now(),active.current.at+1)
  const record={...next,spent,at}
  active.current=record
  view(record)
  tick(spent)
  stored('保存中…')
  if(livePage.current)block('正在保存作答，现在离开可能丢失最后一次修改。确定离开？')
  const ok=await write(w=>storeDraft(w,record))
  if(ok)publish(record)
  if(record===active.current&&livePage.current){
    block(ok?'':'当前修改尚未写入。确定放弃修改并离开？')
    stored(ok?'进度已存本机':'尚未保存 · 请重试')
  }
  return ok
 }
 useEffect(()=>{
  if(!timed)return
  const interval=setInterval(()=>{if(session.current)tick(diff())},1000)
  const hide=()=>{if(document.hidden&&session.current){stop(true);void update(active.current,true)}}
  document.addEventListener('visibilitychange',hide)
  return ()=>{clearInterval(interval);document.removeEventListener('visibilitychange',hide);if(session.current&&!lock.current)void update(active.current,true)}
 },[timed])
 function answer(patch:Partial<Sitting['items'][number]>){
  const live=active.current
  return update({...live,items:live.items.map((i,k)=>live.index===k?{...i,...patch}:i)})
 }
 function turn(index:number){
  void update({...active.current,index})
  document.getElementById('sw-prompt')?.focus()
  window.scrollTo(0,0)
 }
 async function submit(){
  if(lock.current)return
  lock.current=true
  const complete={...active.current,spent:timed?diff():0}
  const ok=await write(w=>handIn(w,c,complete))
  if(ok){if(livePage.current){block('');go('marked/'+x.id)}return}
  if(livePage.current)block('交卷未完成。确定放弃当前修改并离开？')
  lock.current=false
  stored('未能交卷，请保留本页文字再试')
  ask(false)
 }
 if(x.version!==c.version||x.items.some(a=>!bank.has(a.key)||a.pickedText&&a.pickedText!==bank.get(a.key)?.task.options?.[a.pick])||!current||!t)return <div className="sheet stack"><h2>原题版本已变，未交卷保留</h2><p>原版 {x.version} / 当前 {c.version}</p>{x.items.map(i=><p key={i.key}>{i.key} · {i.pick>=0?(i.pickedText||'原题库选项 '+(i.pick+1)):''} {i.answer}</p>)}<button className="outline" onClick={()=>go('workbook')}>回答卷记录</button></div>
 const saved=committed.items[x.index]
 const readAt=readings.get(current.lesson)??0
 const opinion=readingChoice(item,readAt)
 const related=x.items.filter(a=>{
   const at=readings.get(bank.get(a.key)!.lesson)
   return !a.help&&hasReply(a)&&at&&!readingChoice(a,at)
 }).length
 const reading=!!readAt&&!item.help&&<div role="group" aria-label="本题与讲义的关联">
 <b>作答期间读过本节，这题参考了吗？</b>
 <div className="sw-strip">{(['yes','no'] as const).map(v=>
 <button key={v} aria-pressed={opinion===v} onClick={()=>answer(declareReading(item,readAt,opinion===v?'':v))}>{v==='yes'?'参考了讲义':'这题没参考'}</button>)}</div>
 <small>{opinion?'仅记在这道题。再次点选可撤回。':'可不选，保留为查阅待确认。不算独立答对，也不扣分。'}</small>
 </div>
 const done=x.items.filter(hasReply).length
 const left=Math.ceil((x.minutes*60000-elapsed)/1000)
 return <section className="sw-quiz">
 <div className="sw-breadcrumb">
 <button onClick={async()=>{if(await update(active.current,true))go('workbook/'+c.id)}}><ArrowLeft/>保存退出</button>
 <span role="status">{ok}</span>
 {timed&&<button onClick={()=>{if(paused){session.current=Date.now();stop(false)}else{stop(true);void update(active.current,true)}}}>
 {paused?<Play/>:<Pause/>}{paused?'继续计时':left>0?Math.floor(left/60)+':'+String(left%60).padStart(2,'0'):'时间到 · 可继续'}</button>}
 </div>
 <div className="sw-pad">
 <div className="sw-title"><small>{c.title} · {x.name}{!current.key.startsWith('e:')&&' · '+current.lesson+' 节'}</small><strong>{x.index+1} / {x.items.length}</strong></div>
 <progress aria-label="当前题号" max={x.items.length} value={x.index+1}/>
 {paused?<><h2>练习暂停，草稿仍在</h2><button className="primary" onClick={()=>{session.current=Date.now();stop(false)}}><Play/>继续计时</button></>:<>
 <h1 id="sw-prompt" tabIndex={-1} className="sw-question"><CourseLine course={c.id} value={t.question}/></h1>
 {(t.listen||t.speak)&&<English key={item.key} task={t} onHelp={()=>answer(helpedBy(item,'transcript'))}/>}
 {t.options&&<div className="sw-options">{displayOrder(x.id,item.key,t.options.length).map((i,pos)=>
  <button key={i} aria-pressed={item.pick===i && saved?.pick===i} data-storing={item.pick===i && saved?.pick!==i || undefined} onClick={()=>answer({pick:item.pick===i?-1:i,pickedText:item.pick===i?undefined:t.options![i]})}><span>{'ABCDEF'[pos]}</span><span><CourseLine course={c.id} value={t.options![i]}/></span>{item.pick===i&&saved?.pick===i&&<Check/>}</button>)}</div>}
 {t.options&&reading}
 <label className="sw-response">{t.options?'我的依据（可选）':'我的回答'}
 <textarea maxLength={8000} rows={t.options?2:6} value={item.answer} placeholder={t.options?'哪些条件让你这样选？':'写出自己的步骤、证据或作品说明…'} onChange={e=>answer({answer:e.target.value})}/></label>
 {!t.options&&reading}
 {saved.help&&<small>{evidenceNote(saved)}</small>}
 {!multi&&<div className="sw-help">
 {saved.support?.sources.includes('hint')?<p><b>已用帮助</b>　{t.hint||c.chapters.flatMap(ch=>ch.lessons).find(l=>l.id===current.lesson)?.conditions}</p>:
 <button className="link" disabled={item.help&&ok.startsWith("保存中")} onClick={()=>answer(helpedBy(item,'hint'))}><Lightbulb size={17}/>给我一个提示</button>}
 <button className="link" onClick={async()=>{
  if(await answer(helpedBy(item,'lesson')))go(shelfPath(c.id,current.lesson))
 }}><BookOpen size={17}/>回讲义 · 记为帮助</button>
 </div>}
 <div className="sw-quiz-tools">
 {x.index>0&&<button className="outline" onClick={()=>turn(x.index-1)}>上一题</button>}
 {x.index<x.items.length-1?<button className="primary" onClick={()=>turn(x.index+1)}>下一题<ArrowRight/></button>:
 <button className="primary" disabled={!multi&&!hasReply(item)} onClick={()=>multi?ask(true):submit()}><Send/>{multi?'准备交卷':'提交再看解析'}</button>}
 </div>
 {multi&&<details className="sw-more"><summary>答题卡 · 已作答 {done} / {x.items.length}</summary><div className="sw-numbers">
 {x.items.map((i,j)=><button aria-current={j===x.index?'step':undefined} key={i.key} onClick={()=>turn(j)}>{j+1}{hasReply(i)?' ✓':''}</button>)}</div>
 <button className="link" onClick={()=>ask(true)}>提前交卷</button></details>}
 {(ok.startsWith('尚未')||ok.startsWith('未能'))&&<button className="outline" onClick={()=>update(active.current)}>重试保存</button>}
 </>}
 </div>
 {confirm&&<Modal title="交卷后显示解析" onClose={()=>ask(false)}>
 <p>已答 {done} 题，剩余 {x.items.length-done} 题未答。保留原稿，未作答单独标明。</p>
 {related>0&&<p>{related} 道已答题有关联阅读，未确认是否参考。可回到题目说明，也可直接交卷，不扣分。</p>}
 <button className="primary" onClick={submit}>确认交卷</button><button className="link" onClick={()=>ask(false)}>回去检查</button></Modal>}
 </section>
}
