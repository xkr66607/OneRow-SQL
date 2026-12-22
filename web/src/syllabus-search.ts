import type {CourseInfo} from './syllabus-types.ts'
import { recent, type Workbook } from './workbook.ts'

export function sizeOf(info:CourseInfo){return info.chapters.reduce((n,c)=>n+c.lessons.length,0)}
export function readCount(w:Workbook,c:CourseInfo){
 const current=new Set(w.visits.filter(v=>v.version===c.version&&v.course===c.id).map(v=>v.lesson))
 return c.chapters.flatMap(ch=>ch.lessons).filter(l=>current.has(l.id)).length
}
export function joined(w:Workbook,id:string){
 return recent(w.joins.filter(x=>x.course===id))
}
export function shelfPath(c:string,lesson=''){return 'semester/'+c+(lesson?'~'+lesson:'')}
export function practicePath(c:string,lesson:string){return 'trial/'+c+'~'+lesson}
type Match={label:string;detail:string;path:string;group:string}
export const norm=(s:string)=>s.normalize('NFKC').toLowerCase().replace(/[\s！?？：，。]/gu,'')
export function findLessons(catalog:CourseInfo[],w:Workbook,search:string){
 const q=norm(search)
 if(!q)return []
 const hits:Match[]=[]
 const exams=/(期中|期末|考前|模拟卷|模拟题|试卷|卷子|考不考|考核|练习|测验|考试)/g
 const looking=q.match(exams)?.[0]
 const query=q.replace(exams,'').replace(/(在第几章|在哪|怎么学|复习|要不要|要学|会不会|范围|有吗|必考|考吗)/g,'')
 for(const c of catalog){
  const name=[c.title,...c.aliases,...w.joins.filter(x=>x.course===c.id).map(x=>x.alias||'')].map(norm).filter(Boolean).sort((a,b)=>b.length-a.length)
  const prefix=name.find(n=>query.startsWith(n))
  const token=prefix?query.slice(prefix.length):query
  const inName=name.some(n=>n.includes(query))
  const matches=(s:string)=>norm(s).includes(token)
  const edition=!!token&&c.editions.some(e=>matches([e.title,e.authors,e.publisher,e.edition,e.isbn].join(' ')))
  if((prefix&&!token||inName||edition)&&!looking)hits.push({group:'课程',label:c.title,detail:c.chapters.length+' 章 · '+sizeOf(c)+' 节 · 目录与版本',path:shelfPath(c.id)})
  if(looking && (!token||inName||edition))hits.push({group:'考核',label:c.title+' · '+looking,detail:c.exams.map(e=>e.title).join(' / '),path:'assess/'+c.id})
  if(token){
   for(const ch of c.chapters){
    const all=matches(ch.title)
    const position=(l:string)=>l===token||('第'+l+'节')===token
    const picks=ch.lessons.filter(l=>position(l.id)||matches(l.title)||matches(l.electivePart||''))
    if(all&&!picks.length)hits.push({group:'章节',label:ch.title,detail:c.title+' · '+ch.lessons.length+' 节',path:shelfPath(c.id)+'~@'+ch.id})
    for(const l of picks)hits.push({group:'章节',label:l.title,detail:c.title+' · '+l.id+' '+(l.elective?'选学':l.electivePart?'选读 · '+l.electivePart:''),path:shelfPath(c.id,l.id)})
   }
  }
 }
 for(const m of w.notes)if(norm(m.body).includes(q))hits.push({group:'我的批注',label:m.body.slice(0,70),detail:m.lesson+' · '+m.version,path:shelfPath(m.course,m.lesson)})
 for(const s of w.sheets)if(norm(s.name).includes(q)||s.results.some(r=>norm(r.question).includes(q)))hits.push({group:'我的答卷',label:s.name,detail:new Date(s.at).toLocaleDateString()+' · '+s.results.length+' 题',path:'marked/'+s.id})
 return hits
}
