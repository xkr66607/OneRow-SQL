// First compare the answer text, then check quantitative cases independently.
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
const d=JSON.parse(readFileSync(new URL('../curriculum/management.json',import.meta.url)))
assert.deepEqual(d.chapters.map(c=>c.lessons.length),[5,5,5,6,3,4,3,2,3,3,3])
const problems=d.chapters.flatMap(c=>c.lessons.map(x=>x.training)).concat(d.exams.flatMap(x=>x.tasks.filter(t=>t.options)))
const answers=[
 /同一规则.*组长示范/,/^12$/,/统一方向/,/独立抽检.*自报/,/^45 人$/,
 /共同任务.*岗位安排/,/^1 件$/,/^控制$/,/谈判者/,/连锁影响/,
 /空闲投影仪/,/提出错误会失去机会/,/^A，高 10 分$/,/室内 50/,/乙，最坏为 7/,
 /^6 天$/,/^18$/,/^25$/,/^10\/20$/,/集中差异化/,/前向一体化/,
 /交付负责人.*接收回执/,/工作丰富化/,/先申请越限/,
 /^8$/,/评分者间信度/,/现场能按标准独立完成交接/,/光环效应/,
 /建模者.*访谈者再核对/,/维护参与/,/筛选并核对差异/,
 /短会.*确认的文字标准/,/什么时间.*哪个版本.*谁/,
 /调整交接/,/独立完成.*具体反馈/,/工具性/,
 /无人监督.*解释理由/,/专家权力/,/协调必要授权/,
 /现场控制/,/高 1 个百分点/,/多花 30/,
 /指挥权边界/,/14 日内同故障返修/,/任务环境变化/,/指路任务的效度/,
 /独立核对证据/,/努力转化为绩效/,/细分用户的差异化/,/合法职位权力/
]
assert.equal(answers.length,problems.length)
for(const [i,t] of problems.entries()){
 const matches=t.options.filter(v=>answers[i].test(v))
 assert.deepEqual(matches,[t.options[t.correct]],t.question)
}
let count=0
function check(x,y){assert(Math.abs(y-x)<1e-8,[x,y].join(' vs '));count++}
function risk(rows,p,weighted,evpi){
 let expected=rows.map(([x,y])=>p*x+(1-p)*y)
 expected.forEach((v,i)=>check(v,weighted[i]))
 check(Math.max(...rows.map(x=>x[0]))*p+Math.max(...rows.map(x=>x[1]))*(1-p)-Math.max(...expected),evpi)
}
function regret(rows,keys){
 let best=rows[0].map((_,j)=>Math.max(...rows.map(x=>x[j])))
 rows.forEach((row,i)=>check(Math.max(...row.map((e,j)=>best[j]-e)),keys[i]))
}
check(90*(60-52)/60,12)
check((98-1)-(100-5),2)
check(Math.min(45,60,55),45)
check(52-Math.min(50,70,45),7)
check(150/25,6)
check(6/150,.04)
check(90*.8+60*.2-70*.8-90*.2,10)
risk([[100,-40],[50,50]],.7,[58,50],27)
risk([[100,-40],[50,50]],.6,[44,50],30)
check((100+40)*9/14-40,50)
regret([[1,6,12],[4,7,8]],[3,4])
regret([[12,2],[8,7],[6,10]],[8,4,6])
risk([[8,12],[-4,24],[6,16]],.6,[9.6,7.2,10],4.4)
regret([[8,12],[-4,24],[6,16]],[12,12,8])
check(2+Math.max(4+1,3)+2,9)
check(85-67,18)
for(const [p,v,f,q]of [[45,20,650,26],[48,18,725,25],[70,25,1200,27],[35,15,480,24]]){
 check(Array.from({length:100},(_,i)=>(p-v)*i-f).findIndex(b=>b>=0),q)
}
check(300+16*40,540+10*40)
check((30-10)*50-540,460)
check(900+600-500-800,200)
check(26*(70-25)-1200,-30)
check(24/6,4)
check(360+150-500,10)
check(Math.ceil(6*4/3),8)
const possible=[]
for(let lost=0;lost<=22;lost++){
 const both=22-lost, newPass=17-both, neither=25-22-newPass
 if(newPass>=0&&neither>=0)possible.push(lost)
}
assert.deepEqual(possible,[5,6,7,8])
check(2.5*5,12.5)
check(70/80,.875)
check(16/20,.8)
check(68+100-72,96)
check(.8*.25*6,1.2)
check(.8*.75*6,3.6)
check(100*(66/150-60/100),-16)
check(10+15+15+15+5,60)
check((20*4+80*12)/100,10.4)
check(2400-500-15*120,100)
check(810-300-60*8,30)
check(9+.1*15-10-.02*15,.2)
check(2025-400-250*6,125)
check((250-15)/250,.94)
risk([[18,4],[27,-3]],.4,[9.6,9],3.6)
check(1+Math.max(4+2,3+2)+1,8)
check(260+220-400,80)
regret([[7,9],[4,14],[8,6]],[5,4,8])
check(Math.ceil(480/22-20),2)
const schedules=[]
for(let a=0;a<=5;a++)for(let b=0;b<=5-a;b++)for(let c=0;c<=5-a-b;c++)
 if(a>=2&&a+b>=3&&b+c>=3&&c>=2)schedules.push([a,b,c])
assert.deepEqual(schedules,[[2,1,2]])
check(30/50,.6)
check(39/60,.65)
check(39/30,1.3)
check(60*.4+95*.6,81)
check(90*.4+65*.6,75)
check(.6*.75*8-.6*.5*8,1.2)
check(2700-(800+4*450),100)
check((450-18)/450,.96)
console.log('管理学原理',answers.length,'个客观题答案，',count,'个数值断言，另核对通过人数区间与所有可行最小排班。')
