import {useState} from 'react'
import {ChevronRight,ArrowRight,Check,Plus} from 'lucide-react'
import type {Syllabus} from './syllabus-types.ts'
import {useWorkbook} from './workbook-ui.tsx'
import {joined,shelfPath} from './syllabus-search.ts'
import {Modal} from './ui.tsx'
import {classPlan,classNameOf,classLabel,syllabusRows} from './class-outline.ts'
import {putFirst,type Selection} from './workbook.ts'
function copyFor(c:Syllabus,latest?:Selection):Selection{
 return {id:crypto.randomUUID(),course:c.id,active:latest?.active??true,chapters:[],at:0,
 cohort:'',source:'',notice:'',school:latest?.school||'',major:latest?.major||'',alias:latest?.alias||'',
 edition:latest?.edition||'',term:'',outline:'',outlineVersion:c.version}
}

import { ClassEvidence } from './exam-notice.tsx'
export function ClassRange({c,only,filter}:{c:Syllabus;only:boolean;filter:(x:boolean)=>void}){
 const {w,write,notice,go}=useWorkbook()
 const record=joined(w,c.id)
 const saved=classPlan(c,record)
 const [draft,set]=useState<Selection>()
 const [busy,saveState]=useState(false)
 const [problem,warn]=useState('')
 const [preview,showPreview]=useState(false)
 const list=w.joins.filter(s=>s.course===c.id).sort((a,b)=>b.at-a.at)
 const plan=classPlan(c,draft)
 const titles=new Map(c.chapters.flatMap(ch=>ch.lessons.map(l=>[l.id,l.title] as const)))
 const reads=new Set(w.visits.filter(v=>v.course===c.id&&v.version===c.version).map(v=>v.lesson))
 function edit(row:Selection){set(row);warn('');showPreview(false)}
 async function save(row:Selection){
  if(busy)return
  saveState(true)
  try{
   const ok=await write(prev=>{
    const before=prev.joins.find(r=>r.id===row.id)
    if((before?.at??0)!==row.at)throw Error('这份范围在别处改过，请重开核对。')
    const latest=joined(prev,c.id)
    const next={...row,at:Math.max(Date.now(),(latest?.at??0)+1),active:latest?.active??true,outlineVersion:c.version}
    return {...prev,joins:putFirst(prev.joins,next)}
   })
   if(ok){set(undefined);filter(false);notice('已切换本班范围，历史答卷不变。')}
  }finally{saveState(false)}
 }
 const rows=syllabusRows(draft?.notice??'')
 const shown=saved.meetings.filter(x=>x.sections.length)
 return <section className="sw-range">
 <button className="sw-settings-line" onClick={()=>edit(record??copyFor(c))}><span><b>{record?classNameOf(record):'我的班级范围'}</b><small>{classLabel(saved)}</small></span><ChevronRight/></button>
 {record?.active && <ClassEvidence key={record.id+'@'+record.at} row={record}/>}
 {record&&saved.active&&<div className="sw-local-range">
  {saved.ready&&<label className="sw-inline-field"><input type="checkbox" checked={only} onChange={e=>filter(e.target.checked)}/>只看本班 · 已读 {[...saved.sections].filter(id=>reads.has(id)).length} / {saved.sections.size} 节</label>}
  {record.edition&&<p>班级用书 · {record.edition}</p>}
  {saved.missing.length>0&&<p>未匹配 · {saved.missing.slice(0,6).join('、')}{saved.missing.length>6?' 等':''}</p>}
  {shown.length>0&&saved.ready&&<details className="sw-more"><summary>按课次打开 · {shown.length} 次</summary>
    {shown.map((m,i)=><div key={i}><b>{m.name}</b>{m.sections.map(id=><button className="link sw-meet" key={id} onClick={()=>go(shelfPath(c.id,id))}>{id} {titles.get(id)}<ArrowRight size={15}/></button>)}</div>)}</details>}
  {record.source&&<small>{record.source}</small>}
 </div>}
 {draft&&<Modal title="我的班级范围" onClose={()=>set(undefined)}>
 <div className="sw-class-editor">
 <div className="sw-choices" role="group" aria-label="已存的教学班">
 {list.map(r=><button key={r.id} aria-pressed={draft.id===r.id} onClick={()=>edit(r)}>{r.id===record?.id&&<Check size={16}/>} {classNameOf(r)}</button>)}
 {list.length>0&&<button onClick={()=>edit(copyFor(c,record))}><Plus size={15}/>另存新学期</button>}
 </div>
 <p>通用目录有 {titles.size} 节。按本班通知选择整章，或在下方填具体课次。两种范围合并，重复的节只算一次。</p>
 <div className="sw-class-pair">
 <label>学期<input maxLength={120} placeholder="2026 秋" value={draft.term||''} onChange={e=>set({...draft,term:e.target.value})}/></label>
 <label>教学班<input maxLength={400} placeholder="信息 2 班" value={draft.cohort} onChange={e=>set({...draft,cohort:e.target.value})}/></label>
 </div>
 <label>本校课程名<input maxLength={180} placeholder={c.title+' · 填好后可直接搜索'} value={draft.alias||''} onChange={e=>set({...draft,alias:e.target.value})}/></label>
 <details className="sw-more"><summary>学校、专业与教材</summary>
 <label>学校<input maxLength={160} value={draft.school||''} onChange={e=>set({...draft,school:e.target.value})}/></label>
 <label>专业方向<input maxLength={160} value={draft.major||''} onChange={e=>set({...draft,major:e.target.value})}/></label>
 <label>本班用书与版次<input list="sw-editions" maxLength={400} value={draft.edition||''} onChange={e=>set({...draft,edition:e.target.value})}/></label>
 <datalist id="sw-editions">{c.books.map(b=><option key={b.id} value={b.title+' · '+b.edition}/>)}</datalist>
 <small>讲义沿用当前课程版本。若班级用书不同，请先按标题核对节号。</small>
 </details>
 <label>班级通知或教学大纲<textarea rows={2} maxLength={12000} placeholder="粘贴原文，也可留空" value={draft.notice} onChange={e=>set({...draft,notice:e.target.value})}/></label>
 {draft.notice&&<button className="link" type="button" onClick={()=>{showPreview(true);warn(rows?'':'未找到带“第几讲”“第几周”或“范围”的明确分行，可在下方手选。')}}>从通知找课次</button>}
 {preview&&rows&&<div className="sw-preview"><p>{rows}</p><button className="outline" onClick={()=>{
  const next=[...new Set([draft.outline,rows].filter(Boolean).flatMap(s=>s!.split('\n')))].join('\n')
  if(next.length>12000){warn('课次太长，请分批整理后再试。');return}
  set({...draft,outline:next});showPreview(false);warn('')
 }}>采用以上课次</button></div>}
 {problem&&<p role="alert">{problem}</p>}
 <label>按课次对照<textarea rows={3} maxLength={12000} value={draft.outline||''} placeholder={'第 2 讲：1.8、5.2\n第 3 讲：第 6 章、校内补充题'} onChange={e=>set({...draft,outline:e.target.value})}/></label>
 <small>每行一次。填节号、完整节名或“第 3 章”，可用 1.1–1.3 表示连续范围。未匹配项保留，不会猜考点。</small>
 <details className="sw-more" open={!draft.outline?.trim()||undefined}><summary>按整章选择 · {draft.chapters.length} 章</summary>
 <fieldset className="sw-scope"><legend>通用目录</legend>
 {c.chapters.map(ch=><label key={ch.id}><input type="checkbox" checked={draft.chapters.includes(ch.id)} onChange={e=>set({...draft,chapters:e.target.checked?[...draft.chapters,ch.id]:draft.chapters.filter(x=>x!==ch.id)})}/>{ch.id}　{ch.title}</label>)}</fieldset></details>
 <label>依据与日期<input value={draft.source} maxLength={400} placeholder="任课老师 12 月 8 日通知" onChange={e=>set({...draft,source:e.target.value})}/></label>
 {plan.stale&&<p role="alert">讲义已更新，请核对新目录再保存。</p>}
 {plan.missing.length>0&&<p>以下条目不参与组卷 · {plan.missing.slice(0,10).join('、')}{plan.missing.length>10?' 等':''}</p>}
 <details className="sw-more"><summary>预览本班范围 · {plan.sections.size} 节</summary>
 {[...plan.sections].map(id=><p key={id}>{id}　{titles.get(id)}</p>)}</details>
 <small>仅用于学习。保存后这份范围会成为当前教学班。启用学习库同步时，班级信息会随学习记录加密同步。</small>
 <div className="sw-class-save"><span aria-live="polite">匹配 {plan.sections.size} 节 · 待核 {plan.missing.length} 项</span><button className="primary" disabled={busy} onClick={()=>save(draft)}>{busy?'保存中…':'保存本班范围'}</button></div>
 </div>
 </Modal>}
 </section>
}
