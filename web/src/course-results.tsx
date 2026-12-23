import {useMemo,useState} from 'react'
import { courseAdvisory, needsPractice } from './course-review.ts'
import { CourseLine } from './course-line'
import {evidenceNote} from './course-aid.ts'
import {ArrowLeft,ArrowRight,BookOpen,ChevronRight,Clock3,Download,FilePenLine,Flag,Star} from 'lucide-react'
import {Modal,download,useApp} from './ui.tsx'
import {recent,putFirst,patch,questions,feedback,grading,follow,uncertainEvidence,independentByReport,ratingOf,frozen,marked,type Rating,type Answer,type Sheet,type Follow} from './workbook.ts'
import {getSyllabus,infoOf} from './syllabus-index.ts'
import {practicePath,shelfPath} from './syllabus-search.ts'
import {useWorkbook} from './workbook-ui.tsx'
import {stamp} from './model.ts'

const shortDate=(ms:number)=>new Date(ms).toLocaleString('zh-CN',{month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'})
function Revise({s,r}:{s:Sheet;r:Answer}){
 const {w,write,notice}=useWorkbook()
 const m=ratingOf(w,s,r)
 const [reason,update]=useState(m?.reason||'')
 async function rate(value:Rating['rating'],text=reason){
   const ok=await write(b=>marked(b,s,r,value,text))
   if(ok)notice(value==='exclude'?'已移出计分，原稿保留。':value==='hold'?'已暂停判定，保留原题和原答。':'已保存这次核对。')
 }
 return <div className="sw-correct">
 {r.status==='self'&&!frozen(m)&&<>
 <div className="sw-strip">{([['sure','符合要点'],['partial','还不完整'],['again','需要重做']] as const).map(([key,text])=>
 <button key={key} aria-pressed={key===m?.rating} onClick={()=>rate(key)}>{text}</button>)}</div>
 <small>自评只记录你对照量规的结果，不计入客观分。</small></>}
 <details className="sw-more">
 <summary>{m?.reason||'标记错因或暂停计分'}</summary>
 <div className="sw-copy">
 <div className="sw-strip">{['漏了条件','概念混淆','读题','计算','缺证据','参考有误'].map(v=>
 <button key={v} aria-pressed={reason===v} onClick={()=>update(v)}>{v}</button>)}</div>
 <textarea aria-label="我的核对说明" value={reason} onChange={e=>update(e.target.value)} maxLength={400} placeholder="补一句自己的解释或争议点" rows={2}/>
 <div className="sw-actions">
 <button className="outline" onClick={()=>rate(m?.rating||'')}>保存说明</button>
 {!frozen(m)&&<button className="outline" onClick={()=>rate('hold')}>待核实，暂停判定</button>}
 {m?.rating==='hold'&&<button className="outline" onClick={()=>rate('exclude')}>个人撤销计分</button>}
 {frozen(m)&&<button className="outline" onClick={()=>rate('')}>恢复原判定</button>}
 </div></div></details>
 </div>
}
function Schedule({row}:{row:Follow}){
 const {w,write,notice,go}=useWorkbook()
 const {r,sheet}=row
 const [due,set]=useState(row.due)
 async function change(paused:boolean,date:string){
   const ok=await write(prev=>{
    const last=recent(prev.dates.filter(x=>x.course===sheet.course&&x.version===sheet.version&&x.lesson===r.lesson))
    return {...prev,dates:putFirst(prev.dates,{...patch(last),course:sheet.course,version:sheet.version,lesson:r.lesson,due:date,paused})}
   })
   if(ok)notice(paused?'这项复习已暂停。':'已更新本机复习安排。')
 }
 return <details className="sw-more"><summary>{row.paused?'已暂停复习':'下次 '+row.due} · {row.reason}</summary>
 <div className="sw-copy">
 {!!row.pending.length&&<>
 <b>本节还有 {row.pending.length} 题待巩固</b>
 {row.pending.map(t=><button className="link" key={t.r.key} onClick={()=>go('marked/'+t.sheet.id)}>
 查看原答 · {t.r.question.slice(0,52)}{t.r.question.length>52?'…':''}</button>)}</>}
 <label>调整日期<input value={due} type="date" onChange={e=>set(e.target.value)}/></label>
 <div className="sw-actions">
 <button className="outline" disabled={!due} onClick={()=>change(false,due)}>按新日期复习</button>
 <button className="link" onClick={()=>change(!row.paused,row.due)}>{row.paused?'继续提醒':'暂停这项复习'}</button>
 </div>
 <button className="link" onClick={()=>change(false,'')}>恢复建议</button>
 <small>仅调整本节下一次复习，不删除 {w.sheets.filter(x=>x.course===sheet.course&&x.results.some(i=>i.lesson===r.lesson)).length} 份历史作答。</small>
 </div></details>
}
function Next({sheet:s,result:r}:{sheet:Sheet;result:Answer}){
 const {w,go,launch,notice}=useWorkbook()
 const info=infoOf(s.course)
 const advisory=courseAdvisory(s,r)
 const [waiting,wait]=useState(false)
 const step=r.key.match(/^s:([a-z0-9.-]+):(\d+)$/)
 async function run(retry=false){
  if(waiting)return
  wait(true)
  try{
   const c=await getSyllabus(s.course)
   const bank=questions(c)
   const next=step?bank.get('s:'+r.lesson+':'+(Number(step[2])+1)):undefined
   const task=retry?bank.get(r.key):step?next||bank.get('t:'+r.lesson):bank.get('v:'+r.lesson)
   if(!task||task.lesson!==r.lesson||advisory&&c.version!==advisory.edition)throw Error()
   const l=c.chapters.flatMap(ch=>ch.lessons).find(l=>l.id===r.lesson)
   if(advisory){
    await launch(c,[task],l?.title+' · 修订题重答','revision')
    return
   }
   await launch(c,[task],l?.title+' · '+task.name,task.key.startsWith('s:')?'step':task.key.startsWith('v:')?'transfer':'redo',0,retry)
  }catch{notice('版本或资源有变化，原答卷仍可查看。')}finally{wait(false)}
 }
 if(advisory&&info?.version===advisory.edition)return <div className="sw-actions">
 <button className="primary" disabled={waiting} onClick={()=>run(true)}>用修订题重答<ArrowRight/></button>
 <small>另存一份答卷，保留原题、原答和日期。</small></div>
 if(!info||info.version!==s.version)return <p>目录已有变化。原答卷按 {s.version} 保存，不自动套用新版答案。</p>
 const helped=r.help||r.status==='no'
 const previous=w.sheets.filter(x=>x.course===s.course&&x.version===s.version&&x.at<s.at&&x.results.some(a=>a.lesson===r.lesson)).sort((a,b)=>b.at-a.at)[0]
 const seen=w.sheets.some(x=>x.course===s.course&&x.version===s.version&&x.results.some(a=>a.key==='v:'+r.lesson))
 return <>
 <div className="sw-actions">
 {step&&r.status==='no'&&<button className="outline" disabled={waiting} onClick={()=>run(true)}>这一步再试</button>}
 {step?<button className="primary" disabled={waiting} onClick={()=>run()}>接着推演<ArrowRight/></button>:
 !seen?<button className="primary" disabled={waiting} onClick={()=>run()}>换个情境试试<ArrowRight/></button>:
 <button className="outline" onClick={()=>go('assess/'+s.course)}>再练一组</button>}
 <button className="link" onClick={()=>go(shelfPath(s.course,r.lesson))}><BookOpen size={17}/>{helped?'回讲义补这一步':'回到 '+r.lesson}</button>
 </div>
 {previous&&<details className="sw-more"><summary>对比上一次 · {shortDate(previous.at)}</summary>
 {previous.results.filter(a=>a.lesson===r.lesson).map(a=><div key={a.key}><p>{a.question}</p><p>{a.chosen} · {courseAdvisory(previous,a)?.exempt?'原题有歧义 · 暂不计分':feedback(a,ratingOf(w,previous,a))}</p></div>)}
 <button className="link" onClick={()=>go('marked/'+previous.id)}>看当时的依据</button></details>}
 </>
}
export function Marked({id}:{id:string}){
 const {w,go}=useWorkbook()
 const s=w.sheets.find(x=>x.id===id)
 const rows=useMemo(()=>follow(w),[w])
 if(!s)return <button className="outline" onClick={()=>go('workbook')}>找不到这次提交，查看本机答卷</button>
 const g=grading(w,s)
 return <section className="sw-quiz">
 <div className="sw-breadcrumb"><button onClick={()=>go('workbook/'+s.course)}><ArrowLeft/>本课答卷</button><span>{shortDate(s.at)} · {s.version}</span></div>
 <div className="sw-summary"><h1>{s.name}</h1>
 {g.max>0&&<b>客观题 {g.score} / {g.max} 分</b>}
 {g.open>0&&<p>开放题另有 {g.open} 分，按要点自评。</p>}
 <small>未作答 {g.skipped} 题 · 未计入 {g.held} 题 · 一次答对只记录本次表现</small></div>
 {s.results.map((r,i)=>{
 const m=ratingOf(w,s,r)
 const advisory=courseAdvisory(s,r)
 const row=rows.find(f=>f.sheet.id===s.id&&f.r.key===r.key)
 const other=rows.find(f=>f.sheet.course===s.course&&f.sheet.version===s.version&&f.r.lesson===r.lesson)?.pending.length
 return <div className="sw-pad sw-marked" key={r.key}>
 <div className="sw-title"><strong>第 {i+1} 题　·　{r.points} 分</strong><b className={r.status==='no'||frozen(m)?'sw-warn':''}>{advisory?.exempt?advisory.title:feedback(r,m)}</b></div>
 {evidenceNote(r)&&<small>{evidenceNote(r)}</small>}
 <h2><CourseLine course={s.course} value={r.question}/></h2>
 <div className="sw-mine"><small>我的作答</small><p>{r.pick>=0?<CourseLine course={s.course} value={r.chosen||'未填'}/>:r.chosen||'未填'}</p>{r.pick>=0&&r.answer&&<p>{r.answer}</p>}</div>
 {advisory&&<div className="sw-exposition">
 <h3>{advisory.exempt?'为什么不扣分？':advisory.title}</h3><p>{advisory.detail}</p>
 <details className="sw-more"><summary>查看当时的反馈与参考</summary>
 <p>{feedback(r,m)}{r.right?' · 原参考 '+r.right:''}</p>
 {r.why&&<p>{r.why}</p>}<p>{r.explain}</p>{r.rubric.map((v,i)=><p key={i}>{v}</p>)}
 </details></div>}
 {!advisory&&<>
 {r.why&&r.why.trim()!==r.explain.trim()&&<p className="sw-why"><CourseLine course={s.course} value={r.why}/></p>}
 {r.right&&<p><b>参考选项　</b><CourseLine course={s.course} value={r.right}/></p>}
 {r.correction&&<details><summary>已按 {r.correction.version} 恢复计分 · 看原判</summary><p>原判有误，原参考为 {r.correction.right}</p><p>{r.correction.explain}</p><p>{r.correction.why}</p><button className="link" onClick={()=>go(shelfPath(s.course))}>到课程目录核对或撤销</button></details>}
 <div className="sw-exposition"><h3>核对依据 · {r.lesson}</h3><p><CourseLine course={s.course} value={r.explain}/></p></div>
 {r.rubric.length>0&&<ul>{r.rubric.map((point,j)=><li key={j}><CourseLine course={s.course} value={point}/></li>)}</ul>}
 </>}
 {advisory?.exempt ? (m?.reason&&<p>当时的说明 · {m.reason}</p>) : <Revise s={s} r={r}/>}
 {row&&<Schedule row={row}/>}
 {!!other&&!frozen(m)&&r.status==='yes'&&!r.help&&!uncertainEvidence(r)&&
 <button className="link" onClick={()=>go(practicePath(s.course,r.lesson))}>
 {independentByReport(r)?'本题自报未参考讲义':'本题独立答对'} · 同节还有 {other} 题待巩固<ArrowRight size={16}/></button>}
 {(!frozen(m)||advisory)&&<Next sheet={s} result={r}/>}
 </div>})}
 <div className="sw-actions"><button className="outline" onClick={()=>go(shelfPath(s.course))}>课程目录</button><button className="link" onClick={()=>go('today')}>回到今日</button></div>
 </section>
}

export function WorkbookDue(){
 const {lib:{workbook:w},go,today}=useApp()
 const rows=follow(w).filter(x=>!x.paused&&x.due<=today)
 return <div className="sw-matches">
 <button onClick={()=>go('workbook')}><span>按章学习</span><span><b>答卷与错题</b><small>待复习 {rows.length} 节 · 未交卷 {w.drafts.length} 份</small></span><ChevronRight size={17}/></button>
 {rows.slice(0,3).map(row=><button key={row.r.key+row.sheet.id} onClick={()=>go(practicePath(row.sheet.course,row.r.lesson))}><span>{row.r.lesson}</span>
 <span><b>{infoOf(row.sheet.course)?.title||row.sheet.name}</b><small>{row.reason}</small></span><ArrowRight size={17}/></button>)}
 </div>
}

export function Papers({tab}:{tab:string}){
 const {w,go,write,notice}=useWorkbook()
 const [section,choose]=useState(0)
 const [confirm,ask]=useState('')
 const [withdraw,selectWithdrawal]=useState('')
 const info=infoOf(tab)
 const relevant=(x:{course:string})=>!info||x.course===info.id
 const previous=w.sheets.filter(relevant).sort((a,b)=>b.at-a.at)
 const pending=w.drafts.filter(relevant)
 const wrong=previous.flatMap(s=>s.results.filter(r=>{const m=ratingOf(w,s,r);return !frozen(m)&&!courseAdvisory(s,r)?.exempt&&needsPractice(r,m)}).map(r=>({r,s})))
 const notes=w.notes.filter(relevant)
 const holds=previous.flatMap(s=>s.results.filter(r=>frozen(ratingOf(w,s,r))||courseAdvisory(s,r)).map(r=>({r,s})))
 const issues=w.issues.filter(relevant)
 const due=follow(w).filter(x=>relevant(x.sheet))
 const counts=[previous.length,wrong.length,due.length,notes.length,holds.length+issues.length]
 async function discard(){
  const ok=await write(b=>({...b,drafts:b.drafts.filter(d=>d.id!==confirm)}))
  if(ok){ask('');notice('已移除这份未交稿，历史答卷仍在。')}
 }
 return <section className="sw-work">
 <div className="sw-breadcrumb"><button onClick={()=>go(info?shelfPath(info.id):'courses')}><ArrowLeft/>{info?info.title:'找课'}</button>
 <button onClick={()=>go(info?'workbook':'history')}>{info?'所有课程':'互动短课答卷'}<ChevronRight/></button></div>
 <h1>答卷与错题</h1>
 {pending.map(d=><div className="sw-line" key={d.id}>
 <button onClick={()=>go('sitting/'+d.id)}><FilePenLine/><span><b>继续未交卷 · {d.name}</b><small>{shortDate(d.at)} · 第 {d.index+1} 题</small></span></button>
 <button className="link" onClick={()=>ask(d.id)}>移除草稿</button></div>)}
 <div className="sw-choices">{['已交卷','错题回看','复习安排','批注与收藏','待核实与勘误'].map((name,i)=><button key={name} aria-pressed={section===i} onClick={()=>choose(i)}>{name} {counts[i]}</button>)}</div>
 {!counts[section]&&<div className="sw-no-book"><p>当前范围还没有这类记录。</p><button className="outline" onClick={()=>go(info?'assess/'+info.id:'courses')}>选课与练习</button></div>}
 {section===0&&previous.map(s=>{
 const g=grading(w,s)
 return <div key={s.id} className="sw-line"><button onClick={()=>go('marked/'+s.id)}><FilePenLine/><span><b>{s.name}</b>
 <small>{stamp(s.at)} · {g.max?'客观 '+g.score+' / '+g.max:g.open?'开放作答':'暂不计分'}{s.results.some(r=>courseAdvisory(s,r))?' · 有题目修订':''}{g.open?' · 自评另列':''}</small></span><ChevronRight/></button></div>
 })}
 {(section===1||section===4)&&(section===1?wrong:holds).map(({s,r})=>
 <div className="sw-line" key={s.id+r.key}><button onClick={()=>go('marked/'+s.id)}><Flag/><span><b>{r.question}</b><small>{r.lesson} · {courseAdvisory(s,r)?.title||feedback(r,ratingOf(w,s,r))}</small></span></button>
 {section===1&&<button className="link" onClick={()=>go(practicePath(s.course,r.lesson))}>再练</button>}</div>)}
 {section===2&&due.map(f=><div key={f.sheet.id+f.r.key} className="sw-task"><div className="sw-line">
 <button onClick={()=>go(practicePath(f.sheet.course,f.r.lesson))}><Clock3/><span><b>{f.sheet.name}</b><small>{f.r.lesson} · {f.paused?'暂停中':f.due}{f.pending.length?' · 待巩固 '+f.pending.length+' 题':''}</small></span><ArrowRight/></button></div><Schedule row={f}/></div>)}
 {section===3&&notes.map(n=><div key={n.id} className="sw-line"><button onClick={()=>go(shelfPath(n.course,n.lesson))}>{n.star?<Star/>:<BookOpen/>}<span><b>{infoOf(n.course)?.title} · {n.lesson}</b><small>{n.body||'已收藏'} · {n.version}</small></span><ChevronRight/></button></div>)}
 {section===4&&issues.map(n=><div key={n.id} className="sw-line"><button onClick={()=>go(shelfPath(n.course,n.lesson))}><Flag/><span><b>{infoOf(n.course)?.title} · {n.lesson}</b><small>{n.note} · {n.version}</small></span></button>
 <button className="link" onClick={()=>write(b=>({...b,issues:putFirst(b.issues,{...n,...patch(n),closed:!n.closed})}))}>{n.closed?'本人已核对':'标为已核对'}</button>
 <button className="link" onClick={()=>selectWithdrawal(n.id)}>撤回反馈</button></div>)}
 {withdraw&&<Modal title="撤回这条反馈？" onClose={()=>selectWithdrawal('')}><p>从当前学习记录和后续导出移除，保留答卷和批注。已经导出或交给别人的副本无法收回。</p>
 <button className="danger primary" onClick={async()=>{if(await write(b=>({...b,issues:b.issues.filter(r=>r.id!==withdraw)}))){selectWithdrawal('');notice('反馈已撤回。')}}}>确认撤回反馈</button></Modal>}
 {section===4&&!!issues.length&&<button className="outline" onClick={()=>download(new Blob([JSON.stringify(issues.map(({course,lesson,note,version,key})=>({course,lesson,note,version,key})),null,2)],{type:'application/json'}),'拾问课程勘误.json')}><Download/>导出以上勘误说明</button>}
 {confirm&&<Modal title="移除本机未交稿？" onClose={()=>ask('')}><p>该次选择和文字将移除，已提交的答卷和笔记不受影响。</p><button className="danger primary" onClick={discard}>确认移除</button></Modal>}
 </section>
}
