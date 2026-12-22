// Recompute amounts independently, including sign changes and paired ledger totals.
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {inspect} from './check-curriculum.mjs'
const c=JSON.parse(readFileSync(new URL('../curriculum/accounting.json',import.meta.url)))
const index=inspect(c,'accounting')
const lessons=c.chapters.flatMap(x=>x.lessons)
assert.deepEqual(c.chapters.map(x=>x.lessons.length),[8,11,8])
assert.deepEqual(lessons.map(x=>x.training.correct),[...[1,2,0,1,2,1,0,1],...[0,1,1,2,1,1,0,2,1,2,1],...[1,0,2,1,2,0,1,0]])
assert.equal(lessons[10].steps[0].correct,1)
const parts=(x)=>typeof x==='string'?x:x.explain
let n=0
function requireNumbers(x,...values){
 const found=(parts(x).replace(/(?<=[0-9)])−/gu,' ').replace(/−/gu,'-').match(/-?\d+(?:\.\d+)?/g)||[]).map(Number)
 for(const v of values) {
    assert(found.includes(v),[v,parts(x)].join(' - '))
    n++
 }
}
const lesson=(i)=>lessons[i-1]
const example=(i,...xs)=>requireNumbers(lesson(i).example,...xs)
const transfer=(i,...xs)=>requireNumbers(lesson(i).transfer,...xs)
example(1,100+20-36)
example(2,320*2,960-2*320)
example(3,900/3,900-900/3)
transfer(3,6000*3/6)
example(4,100*(1000-550-50)/1000)
example(5,40*30+80,30+80/40)
example(6,500-300)
transfer(6,9000-4000+1500-300-200+3500)
example(7,90)
assert.equal(3000+90*20,4800)
const first=c.chapters[0].challenge
requireNumbers(first,4000+900-180,900*2/3-180,4000+900*2/3-180)
example(9,600-200,400+150,600-200+400+150)
example(11,900+300,900-300)
example(12,6000/2)
transfer(12,40*6,40*(10-6))
example(13,20000*0.06/12)
transfer(13,8000*0.03/4)
example(14,1200+250*0.4,2100+250*0.6,1200+2100+250)
transfer(14,360/9,360*2/9,360*7/9)
example(15,300-200+2100+1500*20/50)
transfer(15,2000+1600+3600*2/3,(2000+1600+3600*2/3)/60)
example(16,90*12,55*12,(90-55)*12)
transfer(16,800-500,800-460)
example(17,8000-4800-3300+40)
transfer(17,12500-6000-2800-500-600)
example(18,400+1600-300-150,1600-300)
transfer(18,700+900-100-250,900-250)
example(19,48000-15800)
const unit=(3600+1200)/60
const gross=(130-unit)*45
const net=10000-3600-1200+45*130+15*unit
assert.equal(net,10000+gross)
requireNumbers(c.chapters[1].challenge,unit,gross,net)
example(20,100-96)
example(21,630-360)
example(22,8200+600-200)
transfer(22,130-4,124)
example(24,12000+8000-300+20000-5000)
transfer(24,5000+4600+7400-4700-11000)
example(25,100*(40+180)/(900+100))
transfer(25,4000-2800,6000-4500)
example(26,1400+500-2600)
transfer(26,1000+3000+2500-1600,20000+3000+4000-1600)
example(27,300+700)
const cf=10000-4000-1200
assert.equal(cf+3500+4000-200,10000+3500-200-1200)
requireNumbers(c.chapters[2].challenge,cf,3500-200-1200,cf+3500+4000-200)
const positions=[[1,0],[2,0],[1],[2]]
const [a,b,d,e]=c.exams.map((x,i)=>{
 assert.equal(x.tasks.reduce((s,t)=>s+t.points,0),100)
 assert.deepEqual(x.tasks.filter(t=>t.options).map(t=>t.correct),positions[i])
 return x.tasks
})
requireNumbers(a[2],18000-5500-(15000-6000)-1000+200)
requireNumbers(a[3],(9910-9010)/2,(9910+9010)/2)
requireNumbers(a[4],2700+90,2700-1000-700)
requireNumbers(b[2],2100-300-600+200)
requireNumbers(b[3],24000*4/1000*2)
requireNumbers(b[4],1800-600)
requireNumbers(d[0],(1600+5100+2300+4800/4-1400)/80,400/80)
requireNumbers(d[1],2500-(4800-3200),4800-2500)
assert.equal(12860+700-40,13460+180-120)
requireNumbers(d[2],12860+700-40)
requireNumbers(d[4],12000-3000,3000-2500)
requireNumbers(e[1],210-120,730+210-120)
requireNumbers(e[2],4000-1800)
requireNumbers(e[3],(50000-29000-8500)-(30000-16000-6000),Math.round(10000*((30000-16000)/30000-7000/20000))/100)
requireNumbers(e[4],2700+3600-1000-2000-500,12000+2600-500)
console.log('27 sessions, 4 independent 100-point exams,',index.objective,'keys,',n,'numerical cross-checks. Open arguments still require judgement.')
