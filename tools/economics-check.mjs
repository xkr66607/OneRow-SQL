// Re-evaluate decisions from the original inputs rather than from option letters.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
const course=JSON.parse(readFileSync(new URL('../curriculum/economics.json',import.meta.url)))
assert.deepEqual(course.chapters.map(c=>c.lessons.length),[4,4,4,5,4,6,2,4,5,3,4,4])
const lessons=Object.fromEntries(course.chapters.flatMap(c=>c.lessons.map(l=>[l.id,l])))
const keys=[
  '全国总产出连续三个季度的变化','边际收益与边际成本',Math.max(600,800),'开放夜间预约后平均等待分钟数下降',
  '纸书需求线左移','供给左移',12>=9?'原有均衡仍可实现':'短缺',(30-20)/25/((6-4)/5),
  18-2,10/5*3,'不变','买 5 单位 X',
  '短期',`${18-14} 与 ${18/3}`,'边际产量','2 的 1.2 次方','加劳动减资本',
  0,(112-90)/(7-5),'20 到 30 件','利润多 '+(21-18),
  '消费者为特定品牌持续支付溢价',`${12*8} 与 ${12*8-12*7}`,5<6?'暂停生产':'开工','新进入者持续无法取得必要且不可替代的设施',`${50-3*5} 与 ${50-6*5}`,'原分组定价难以维持',
  (50-30)*20/2,70*4,
  24+15-10,(11-10)/10*100+'%',80+16+4+9-14,600+8-18,
  String(360-375).replace('-','−'),(290-260)/(340-300),String(-8/(1-.75)).replace('-','−'),'减少 '+(.6*10/(1-.6)),Math.round(12/(1-.8*.75+.1)),
  100*20/1000+'%',40*(1-.75),2.5+3+'%',
  16/(184+16)*100+'%',(130-125)/125*100+'%','价格升、产出降',100*1.06*1.02,
  '不变',.3*10+.7*2+'%',Math.min(85,82,84),3*(65-65)
]
const examKeys=['直接卖，比维修后出售多得 20 元',1,'在可比班级中随机分配宣传邀请并统计到访比例','游客对其他店、线上购买和放弃消费的反应','需求增加','为二手设备提供了本期检修并收取服务费','规模报酬递减',1.05/1.05-1]
const check=(t,value)=>assert.equal(t.options[t.correct],String(value),t.question)
const list=Object.values(lessons)
assert.equal(list.length,keys.length)
list.forEach((l,i)=>check(l.training,keys[i]))
check(lessons['2.3'].steps[0],'两边都是 '+(100-2*30))
const graded=course.exams.flatMap(e=>e.tasks).filter(t=>t.options)
graded.forEach((t,i)=>check(t,examKeys[i]))
assert.equal(graded.length,examKeys.length)
let verified=0
function close(result,expected,eps=.00001){
  assert(Math.abs(result-expected)<eps,`${result} should be ${expected}`)
  verified++
}
const peak=(limit,profit)=>Array.from({length:limit+1},(_,i)=>[i,profit(i)]).sort((x,y)=>y[1]-x[1])[0]
const best=(limit,f,qty,val)=>{const [n,r]=peak(limit,f);close(n,qty);close(r,val)}
const pct=(p,q)=>100*(p/q-1)
close(24*8*.5-82,14)
close(Math.ceil(38/3),13)
close(90-2*32-(32-12),6)
close(22*95-18*105,200)
close((10/100)/(4/20),.5)
best(1,x=>7*x+([0,5,9][Math.floor((6-4*x)/3)]),0,9)
best(12,x=>x*((36-3*x)/6),6,18)
best(12,x=>Math.min(x,(36-3*x)/6),4,4)
close((144/9+9)*2,50)
best(144,x=>x? -2*(144/x+x):-Infinity,12,-48)
for(const [p,sum] of [[8,62],[12,78]])best(2,i=>-6*[3,5,8][i]-p*[6,4,3][i],1,-sum)
close(800-120-Math.max(640,500),40)
for (const [q,m,c] of [[15,0,110],[50,1,230],[150,2,500]])best(2,i=>-[20+6*q,80+3*q,200+2*q][i],m,-c)
best(3,q=>22*q-[30,40,55,82][q],2,-11)
best(90,q=>7*q-Math.min(100+4*q,220+2*q),90,230)
best(100,q=>(100-q-20)*q,40,1600)
best(30,q=>(30-q-6)*q,12,144)
best(20,q=>(20-q-6)*q,7,49)
function market(d,k,s,h,tax,q,p,net,rev,loss){
  const roots=Array.from({length:101},(_,x)=>x).filter(x=>Math.abs(d-k*x-(s+h*x)-tax)<1e-6)
  assert.deepEqual(roots,[q])
  const max=(d-s)/(k+h), welfare=n=>(d-s)*n-(k+h)*n*n/2
  close(d-k*q,p);close(s+h*q,net);close(q*(p-net),rev);close(welfare(max)-welfare(q),loss)
}
market(40,1,4,2,6,10,30,24,60,6)
market(48,2,12,1,9,9,30,21,81,13.5)
market(64,1,16,1,12,18,46,34,216,36)
close(500-10-40-30-20-25-15+30-35,355)
close(38/238*100,15.97,.005)
close(48+6+8+18+3-8,75)
// Solve planned expenditure by iterating the expenditure schedule from zero.
function eq(ae,estimate){let y=0;for(let n=0;n<500;n++)y=ae(y);close(y,estimate)}
eq(y=>18+.7*y+42,200)
eq(y=>30+.75*(y-.2*y)+45+25,250)
eq(y=>20+.75*y+30+20+25-5-.2*y,200)
for(const [g,t,y]of [[35,20,260],[50,20,290],[35,5,284]])eq(x=>50+.8*(x-t-.25*x)+40+g+30-9-.1*x,y)
close(pct(970,940),3.19,.005)
close(100*(1.05/1.03-1),1.94,.005)
close(108/1.06-100,1.89,.005)
close(108/1.09-100,-.92,.005)
close(5/95*100,5.26,.005)
close(pct(4200/108,4000/100),-2.78,.005)
close(30/480*100,6.25)
close(pct(1060/102,1000/100),3.92,.005)
close(pct(107/51,100/50),4.9,.005)
close(2*(107-102)-2*(102-104),14)
close(150-(210-80),20)
best(4,k=>5*[0,8,20,29,33][k]-42*k,3,19)
best(45,q=>16*q-72-4*q-q*q,6,-36)
close((100-40+75-65)-(100-90+75-65),50)
close(420+90+110+15-35+78-98-340-130-50,60)
for (const [x,g,out] of [[15,40,260],[25,45,290]])eq(y=>60+.6*(y-20)+35+g+x-8-.1*y,out)
close(15-.35*25-.65*5,3)
for(const [cap,q,profit] of [[84,18,588],[36,24,516]])best(42,n=>n*(Math.min(cap,84-2*n)-12)-60,q,profit)
close(920-70-60-90-35+50-45,670)
close(pct(126/121,120/110),-4.55,.005)
console.log('经济学原理 58 个单选正确项对照，'+verified+' 个数值断言，四卷覆盖。')
