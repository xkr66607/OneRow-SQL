// A reproducible, offline structural check. This does not certify content, URL availability or pedagogy.
import { lstatSync, readFileSync, readdirSync, realpathSync, writeFileSync, existsSync } from 'node:fs'
import { resolve, dirname, basename } from 'node:path'
import { fileURLToPath } from 'node:url'
import { createHash } from 'node:crypto'
import assert from 'node:assert/strict'
const root = realpathSync(fileURLToPath(new URL('../', import.meta.url)))
const dir = resolve(root, 'curriculum')
const index = resolve(dir, 'directory.json')
const log = JSON.parse(readFileSync(resolve(dir,'review/access.json'),'utf8'))
assert(/^\d{4}-\d\d-\d\d$/.test(log.date),'核验日期')
function sourceLabel(source) {
 const kind=log.links[source.url]
 const label=Object.hasOwn(log.labels,kind)?log.labels[kind]:undefined
 return label?log.date+' · '+label:'链接待核实'
}
const idPattern = /^[a-z0-9][a-z0-9.-]{0,60}$/
const text = (s, max=6000) => typeof s === 'string' && s.trim().length > 0 && s.length <= max && !/[\u0000-\u0008\u000b\u000c\u000e-\u001f\uFFFD]/.test(s)
const list = (items, min=1, max=500) => Array.isArray(items) && items.length >= min && items.length <= max
const words = s => s.normalize('NFKC').replace(/[\s，,。？?]/gu,'').toLowerCase()
function fields(obj, names, where) {
 for (const field of names.split(' ')) assert(text(obj?.[field]), where + ' 缺内容 ' + field)
}
function ids(arr, where) {
 assert(list(arr),where+' 为空')
 const set = new Set()
 for (const {id} of arr) {
   assert(typeof id === 'string' && idPattern.test(id) && !set.has(id),where + ' 编号非法或重复 ' + id)
   set.add(id)
 }
 return set
}
function isbn(value) {
 if(typeof value !== 'string')return false
 const s=value.replace(/[-\s]/g,'')
 return /^97[89]\d{10}$/.test(s) && [...s].reduce((t,n,i)=>t+Number(n)*(i%2?3:1),0)%10===0
}
export function inspect(course, label) {
 const {id,title,group,scope,aliases,version,sources,books,chapters,exams}=course
 assert(typeof id==='string' && id===label && idPattern.test(id),'文件名和课程 id 不一致')
 fields(course,'title scope version group',id)
 assert(list(aliases,0,70) && aliases.every(s=>text(s,150)), id+' aliases')
 for (const key of ['objectives','prerequisite'])if(course[key]!=null)assert(text(course[key]),key)
 if (course.hours!=null)assert(Number.isSafeInteger(course.hours)&&course.hours>=1,id+' 学时')
 const links=ids(sources,id+' 来源'), editions=ids(books,id+' 版本')
 assert(sources.length>=2,id+' 需要交叉核对来源')
 for (const s of sources) {
   fields(s,'title url proof rights',id+'/'+s.id)
   const u=new URL(s.url)
   assert(u.protocol==='https:' && !u.username && !u.password,id+' 来源网址')
   if(s.checked)assert(/^\d{4}-\d\d-\d\d$/.test(s.checked),s.id+' 核验日期')
 }
 for (const b of books) {
   fields(b,'title authors publisher edition source',id+'/'+b.id)
   assert(links.has(b.source),b.id+' 出处未登记')
   assert(b.isbn==='' || isbn(b.isbn),b.id+' ISBN-13 '+b.isbn)
 }
 ids(chapters,id+' 章')
 const lessons=chapters.flatMap(c=>c.lessons)
 const topics=ids(lessons,id+' 节')
 const prompts=new Map(), contents=new Set()
 let objective=0, open=0, training=0, examItems=0, elective=0
 function task(t,where,exam=false) {
   fields(t,'question explain',id+'/'+where)
   if(t.lesson!=null || exam)assert(topics.has(t.lesson),where+' 的 lesson 不在目录 '+t.lesson)
   if(t.points!=null || exam)assert(Number.isInteger(t.points)&&t.points>=1&&t.points<=1000,where+' 缺分值')
   if(t.hint!=null)assert(text(t.hint)&&words(t.hint)!==words(t.explain),where+' 提示')
   if(t.listen!=null)assert(text(t.listen),where+' 听力')
   if(t.speak!=null)assert(typeof t.speak==='boolean',where+' 口述')
   const key=words((t.listen||'')+' '+t.question)
   assert(!prompts.has(key),id+' 题干重复 '+where+' 与 '+prompts.get(key)+' '+t.question.slice(0,36))
   prompts.set(key,where)
   if(t.options!=null) {
     assert(list(t.options,2,6) && t.options.every(s=>text(s)) && new Set(t.options.map(s=>s.normalize('NFKC').trim())).size===t.options.length,where+' 选项')
     assert(Number.isInteger(t.correct)&&t.correct>=0&&t.correct<t.options.length,where+' 答案越界')
     assert(list(t.feedback,t.options.length,t.options.length)&&t.feedback.every(x=>text(x)),where+' 缺分选项反馈')
     objective++
   } else {
     assert(t.correct==null && list(t.rubric) && t.rubric.every(x=>text(x)),where+' 开放题缺评分点')
     open++
   }
   if(exam)examItems++
   else training++
 }
 const tree=chapters.map(c=>{
   fields(c,'title summary',id+' 章 '+c.id)
   assert(editions.has(c.book),id+' 章 '+c.id+' 缺版本')
   assert(list(c.lessons),id+' 章 '+c.id+' 节数')
   const parts=c.lessons.map(l=>{
     if(l.sources!=null)assert(list(l.sources,0,90)&&l.sources.every(x=>links.has(x)),id+' '+l.id+' 引用了未登记来源')
     fields(l,'title question concept conditions example trap',id+' '+l.id)
     assert(typeof l.elective==='boolean' && list(l.prereq,0,100) && l.prereq.every(x=>text(x)),l.id+' 选学或先修')
     if(l.elective)elective++
     if(l.electivePart!==undefined)assert(text(l.electivePart),l.id+' 节内选读范围')
     const key=words(l.concept+l.example)
     assert(!contents.has(key),id+' 讲义重复 '+l.id)
     contents.add(key)
     for(const [i,s] of (l.steps??[]).entries())task(s,l.id+' 步骤 '+i)
     task(l.training,l.id+' 训练')
     task(l.transfer,l.id+' 迁移')
     for(const [i,s] of (l.tasks??[]).entries())task(s,l.id+' 拓展 '+i)
     return {id:l.id,title:l.title,elective:l.elective,electivePart:l.electivePart}
   })
   task(c.challenge,'章 '+c.id+' 综合')
   for(const [i,s] of (c.tasks??[]).entries())task(s,'章 '+c.id+' 拓展 '+i)
   return {id:c.id,title:c.title,book:c.book,lessons:parts}
 })
 assert(list(exams,2,30) && new Set(exams.map(e=>e.title)).size===exams.length,id+' 考核')
 exams.forEach((e,i)=>{
   fields(e,'title scope review',id+' 考核 '+i)
   assert(list(e.tasks,1,100),e.title+' 题目')
   if(e.minutes!=null)assert(Number.isInteger(e.minutes)&&e.minutes>=1&&e.minutes<=1440,e.title+' 时长')
   e.tasks.forEach((q,j)=>task(q,e.title+' 第'+(j+1)+'题',true))
 })
 if(id==='calculus'){
   const upper=chapters.slice(0,7).flatMap(c=>c.lessons)
   assert.equal(chapters.length,12)
   assert.equal(upper.length,46)
   assert.equal(lessons.length,82)
   assert(lessons.some(l=>l.title.includes('曲面积分')))
   assert(lessons.find(l=>l.id==='12.3')?.steps?.length>=2)
   for(const key of ['1.8','5.2','12.3'])assert(topics.has(key),key+' 缺节')
 }
 return {id,title,aliases,group,scope,version,access:Object.fromEntries(sources.map(s=>[s.id,sourceLabel(s)])),editions:books.map(({title,authors,publisher,edition,isbn})=>({title,authors,publisher,edition,isbn})),chapters:tree,
 exams:exams.map(e=>({title:e.title,count:e.tasks.length})),elective,training,examItems,objective,open}
}
function main() {
 assert.equal(realpathSync(dir),dir)
 const args=process.argv.slice(2)
 const write=args[0]==='--index'
 const explicit=!write&&args.length>0
 if(write)assert.equal(args.length,1)
 const names=explicit?args:readdirSync(dir).filter(n=>n.endsWith('.json')&&n!=='directory.json').map(n=>basename(n,'.json')).sort()
 assert(names.length,'没有课程')
 if(!explicit){
   const art=JSON.parse(readFileSync(resolve(root,'resources/subject-marks.json'),'utf8'))
   assert.deepEqual(Object.keys(art).sort(),names,'书脊图形与课程目录不对应')
   assert.equal(new Set(names.map(n=>art[n].path)).size,names.length,'有重复的课程图形')
   for(const n of names){
     const m=art[n]
     assert(m.sign.length>=1&&m.sign.length<=3&&/^#[0-9a-f]{6}$/i.test(m.ink),n+' 课程标志')
     assert(/^M[-0-9 MLCQZ]+$/.test(m.path)&&m.path.length<=680,n+' 课程线图')
   }
 }
 const entries=names.map(n=>{
   assert(idPattern.test(n)&&n!=='directory')
   const p=resolve(dir,n+'.json')
   assert.equal(realpathSync(p),p)
   const raw=readFileSync(p)
   const info=inspect(JSON.parse(raw.toString('utf8')),n)
   if(explicit)console.log(info.title,info.chapters.length+' 章',info.chapters.flatMap(c=>c.lessons).length+' 节',info.training+' 练习',info.exams.length+' 份考核',info.examItems+' 卷内题')
   return {...info,bytes:raw.length,sha256:createHash('sha256').update(raw).digest('hex')}
 })
 const report=JSON.stringify(entries)+'\n'
 if(write) {
   assert.equal(dirname(index),dir)
   if(existsSync(index))assert(lstatSync(index).isFile() && realpathSync(index)===index)
   writeFileSync(index,report,{encoding:'utf8'})
 }
 if(!explicit)assert.equal(readFileSync(index,'utf8')===report,true,'课程目录与正文不同步，请核对后运行 node tools/check-curriculum.mjs --index')
 console.log(names.length,'门课程结构核对通过，仅校验结构与索引，学科正确性另核。')
}
if (resolve(process.argv[1]??'')===fileURLToPath(import.meta.url))main()
