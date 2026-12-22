// Offline model checks only. Never access measuring hardware or equipment.
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
const c = JSON.parse(readFileSync(new URL('../curriculum/electronics.json', import.meta.url),'utf8'))
const near = (a,b) => assert(Math.abs(a-b)<1e-8, a+' != '+b)
const checked = new Set()
function paper(test,n,...answers){
  const t = c.exams[test-1].tasks[n-1]
  for (const result of answers) assert(t.explain.replaceAll("−", "-").includes(String(result)), '卷'+test+' 第'+n+'题缺复算值 '+result)
  checked.add(test+'-'+n)
}
function chapter(n,...answers) {
  for (const result of answers)
    assert(c.chapters[n-1].challenge.explain.replaceAll("−", "-").includes(String(result)), '第'+n+'章缺复算值 '+result)
}
function series(V,R,L,C) {
  const z2=R*R+(L-C)**2
  const i=V/Math.sqrt(z2), p=V*V*R/z2, q=V*V*(L-C)/z2
  near(p*p+q*q,(V*i)**2)
  return {i,p,q}
}
function motor(poles,f,rpm,gap,mech) {
  const ns=120*f/poles
  const slip=(ns-rpm)/ns
  const copper=gap*slip
  const shaft=gap-copper-mech
  const torque=shaft*30/(Math.PI*rpm)
  return {ns,slip,copper,shaft,torque}
}
function trace(rows,next,initial=0){
  let current=initial
  return rows.map(row => current=next(current,...row))
}
function bits(x,n){return x.toString(2).padStart(n,'0')}
const hold=(q,E,B,S)=> E && !S && (B || q) ? 1 : 0
// Independent checks of representative chapter problems
const v=9*6/(6+1.5)
chapter(1,v,v*v/6)
const lag=series(10,30,60,20)
chapter(2,lag.i,lag.p,lag.q)
chapter(3,24/4,12*16,(3/3.3*100).toFixed(2))
const m=motor(4,50,1440,600,36)
chapter(4,m.ns,m.slip,m.copper,m.shaft,m.torque.toFixed(2))
chapter(5,trace([[1,1,0],[1,0,0],[1,1,1],[0,0,0],[1,0,0]],hold).join('、'))
chapter(6,9/(1+1))
chapter(7,9-3,1000*Math.min(9-6,6-0.3)/40)
const shifted=u=>1-3*(u-1)
near(shifted(8/3),-4)
chapter(8,shifted(-0.2).toFixed(1),shifted(1.5))
const votes=Array.from({length:8}, (_,i) => +(bits(i,3).split('1').length-1>=2))
chapter(9,votes.join('、'))
const mod3=trace([[0],[1],[0],[1],[1]],(q,e)=>q===3?0:(q+e)%3,3)
chapter(10,mod3.map(x=>bits(x,2)).join('、'))

// Midterm A: conservation, complex power, induction and state traces
const kcl=(10/2+1)/(1/2+1/3)
near((kcl-10)/2+kcl/3-1,0)
paper(1,1,kcl.toFixed(1),((kcl-10)/2).toFixed(1),(kcl/3).toFixed(1))
const lead=series(6,12,5,14)
assert(lead.q < 0 && series(6,12,10,7).q > 0)
paper(1,2,lead.i,lead.p,lead.q)
const volts=turns=>4.44*50*turns*0.00025
paper(1,3,volts(400).toFixed(1),volts(100).toFixed(2),8*16)
const machine=motor(6,60,1140,900,55)
paper(1,4,machine.ns,machine.slip,machine.copper,machine.shaft,machine.torque.toFixed(2))
const acts=[[1,1,0],[1,0,0],[1,0,1],[0,1,0],[1,0,0]]
const correct=trace(acts,hold)
const wrong=trace(acts,(q,E,B,S)=> (E&&!S&&B)||q ? 1:0)
assert.equal(correct.findIndex((x,i)=>x!==wrong[i]),2)
paper(1,5,correct.join('、'))

// Midterm B
const r=(7-5)/(3-1)
const open=7+r
paper(2,1,open+' V',r+' kΩ',open/r+' mA')
const star=series(20,6,8,0)
const delta=series(20*Math.sqrt(3),6,8,0)
near(delta.p/star.p,3)
paper(2,2,Math.round(star.p*3),Math.round(delta.p*3))
const flux=250*0.4/5e5
paper(2,3,flux*3e5,flux*2e5,(250*0.4/7e5*1e3).toFixed(3))
const restores=(x,y)=>x>0 && y<0
assert(!restores(-.1,.2) && restores(.3,-.1))
paper(2,4,'甲会放大扰动','乙有恢复趋势')
const miss=trace([[1,0],[1,1],[1,0],[1,0],[0,0],[1,0]],(n,c,f)=> c&&!f ? n+1:0)
paper(2,5,miss.join('、'),miss.map(n=>+(n>=2)).join('、'))

// Final A
const zenerCurrent=r=> (10-4)/2-4/r
near(zenerCurrent(1.6),.5)
near(4*zenerCurrent(8/3),6)
paper(3,1,'1.6','8/3',zenerCurrent(4)*4+' mW')
const ib=(2.9-.7)/(10+100)
const vc=9-2*ib*99
paper(3,2,ib.toFixed(2),vc.toFixed(2),(vc-100*ib).toFixed(2))
const amp=x=>-30*(.4/10+x/15)
near(amp(-1.6),2)
near(amp(.4),-2)
paper(3,3,'-1.6','0.4')
const all=Array.from({length:8},(_,i)=>bits(i,3).split('').map(Number))
const out=all.map(([a,b,c])=>+(2*a+b+c>=3))
assert.deepEqual(out,all.map(([a,b,c])=>a&(b|c)))
paper(3,4,out.join('、'))
let removed=[]
const seq=trace([[],[],[],[]],q=>{
  removed.push(q&1)
  return (q>>1) | (((q^(q>>1))&1)<<3)
},3)
paper(3,5,seq.map(x=>bits(x,4)).join('→'),removed.join('、'))

// Final B
paper(4,1,(6-80*.020*1.5).toFixed(1),((6-.3)/1.5).toFixed(1))
const buffer=r=>120*27/30*.95/(1+r)
paper(4,2,120/4,buffer(.2).toFixed(1),buffer(3).toFixed(2))
paper(4,3,.4/.16,(1+.4)/.16)
const fanout=Math.min(Math.floor(.48/.06),Math.floor(8/1.2))
paper(4,4,'取 '+fanout,((fanout+1)*1.2).toFixed(1))
const next=q=> q===3?0: (q===0?2:q===2?1:0)
const recover=trace([[],[],[],[],[],[]],next,3)
for(let old=0;old<4;old++){
  const a=old>>1,b=old&1
  assert.equal(next(old),((!a&&!b)<<1) | (a&&!b))
}
paper(4,5,recover.map(x=>bits(x,2)).join('、'),90/3+' Hz','1/3')
assert.equal(checked.size,20)
console.log('电工电子 10 个章任务与四卷 20 题的关键数值、逻辑和方向通过纸面模型复算。')
