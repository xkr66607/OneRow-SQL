import type {Selection} from './workbook.ts'
import type {CourseInfo} from './syllabus-types.ts'

export type Outline = Pick<CourseInfo, 'id'|'version'|'chapters'>
export type Meeting = {name:string; sections:string[]; missing:string[]}
type Chosen=Partial<Pick<Selection,'chapters'|'outline'|'outlineVersion'>>

// Only identifiers and unambiguous titles in an explicitly selected syllabus count.
// A range or token that cannot be resolved stays visible. Never infer exam scope.
export function classPlan(c:Outline,choice?:Chosen){
 const all=c.chapters.flatMap(ch=>ch.lessons)
 const ids=new Set(all.map(l=>l.id))
 const headings=new Map(c.chapters.map(ch=>[ch.id,ch.lessons.map(l=>l.id)]))
 const chapters=choice?.chapters??[]
 const meetings:Meeting[]=[]
 const names=new Map<string,string[]>()
 for(const l of all)names.set(l.title,[...(names.get(l.title)??[]),l.id])
 function match(token:string):string[]{
   if(ids.has(token))return [token]
   const chapter=token.match(/^第\s*([a-z0-9.-]+)\s*章$/u)
   if(chapter)return headings.get(chapter[1])||[]
   const part=token.match(/^第?\s*([a-z0-9.-]+)\s*节$/u)
   if(part&&ids.has(part[1]))return [part[1]]
   const between=token.match(/^(\d+(?:\.\d+)+)\s*[-~—–至到]\s*(\d+(?:\.\d+)+)$/u)
   if(between){
     const left=all.findIndex(l=>l.id===between[1]),right=all.findIndex(l=>l.id===between[2])
     if(left>=0&&right>=left)return all.slice(left,right+1).map(l=>l.id)
     return []
   }
   const hits=names.get(token)
   return hits?.length===1?hits:[]
 }
 const seen=new Set<string>()
 const missing=new Set<string>()
 for(const id of chapters)if(headings.has(id)){
   for(const s of headings.get(id)!)seen.add(s)
 }else missing.add('第'+id+'章')
 const entries=(choice?.outline||'').normalize('NFKC').split(/\r?\n/gu).map(x=>x.trim()).filter(Boolean)
 for(const [i,line]of entries.entries()){
   const colon=line.indexOf(':')
   const name=(colon>=0?line.slice(0,colon).trim():'')||'课次 '+(i+1)
   const refs=line.slice(colon+1).split(/[,、;]+/gu).map(s=>s.trim()).filter(Boolean)
   const sections=new Set<string>(),unknown=new Set<string>()
   if(!refs.length)unknown.add(name+' 未填范围')
   for(const r of refs){
     const row=match(r)
     if(!row.length)unknown.add(r)
     else for(const s of row)sections.add(s)
   }
   for(const s of sections)seen.add(s)
   for(const t of unknown)missing.add(t)
   meetings.push({name,sections:[...sections],missing:[...unknown]})
 }
 const stale=!!choice?.outlineVersion&&choice.outlineVersion!==c.version
 const picked=c.chapters.filter(ch=>ch.lessons.some(l=>seen.has(l.id))).map(ch=>ch.id)
 return {meetings,sections:seen,missing:[...missing],total:seen.size+missing.size,chapters:picked,stale,
   active:!!(entries.length||chapters.length),ready:!stale&&seen.size>0}
}
export function sameClassForm(a:string,b:string){
 return a===b||(!a.startsWith('class:')&&!b.startsWith('class:'))
}
export function classNameOf(s:Selection){
 return [s.alias,s.term,s.cohort].filter(Boolean).join(' · ')||s.school||'我的班级范围'
}
export function classLabel(plan:ReturnType<typeof classPlan>){
 if(!plan.active)return '未指定 · 不推断本班考点'
 if(plan.stale)return '课程已更新，请重新核对本班范围'
 return '本班已匹配 '+plan.sections.size+' 节'+(plan.missing.length?' · 待核 '+plan.missing.length+' 项':'')+' · 与通用目录分开'
}
export function syllabusRows(text:string){
 return text.normalize('NFKC').split(/\r?\n/gu).map(s=>s.trim()).filter(line=>
   /^(?:第\s*[零一二三四五六七八九十百\d]+\s*[讲周课]|课次\s*\d+|范围|章节|专题[\d一二三四五六七八九十]+)\s*:/u.test(line)
 ).join('\n')
}
