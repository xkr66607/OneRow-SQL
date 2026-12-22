import test from 'node:test'
import { strict as assert } from 'node:assert'
import { once } from 'node:events'
import { createStudio } from '../studio/rpc.mjs'
import { token } from '../studio/records.mjs'
async function local(t,opts={}){
  const enroll=token()
  let at=Date.UTC(2026,1,1,15,55)
  const app=createStudio({now:()=>at,enroll,webOrigin:"https://study.example",...opts})
  app.listen(0,'127.0.0.1')
  await once(app,'listening')
  t.after(()=>new Promise(done=>app.close(done)))
  async function call(path,body,s=null,status=200,origin='https://study.example'){
    const response=await fetch('http://127.0.0.1:'+app.address().port+path,{
      method:'POST',headers:{'Content-Type':'application/json',origin,...(s?{Authorization:'Bearer '+s.token}:{})},
      body:JSON.stringify(body)
    })
    const data=await response.json()
    assert.equal(response.status,status,(body.action||path)+' '+response.status+' '+(data.error||''))
    assert.match(response.headers.get('cache-control'),/no-store/)
    assert(!JSON.stringify(data).includes(enroll))
    return data
  }
  const password=token()
  const rpc=(action,body={},s=null,status=200)=>call('/studio/v1',{...body,action},s,status)
  const access=(login,action='register',pw=password,status=200)=>rpc(action,{login,device:'模拟器',password:pw,enroll,alias:'同学'},null,status)
  return {password,call,rpc,access,advance:n=>{at+=n}}
}
test('single-use login recovery requires password to issue, invalidates all sessions and preserves the separate encryption proof',async t=>{
  const {access,password,rpc}=await local(t)
  const account=await access('studyone')
  const laptop=await access('studyone','login')
  const proof=token()+token()
  await rpc('pair',{proof,capability:token()},account)
  await rpc('resetCode',{password:token()},account,401)
  const r1=await rpc('resetCode',{password},account)
  const r2=await rpc('resetCode',{password},account)
  assert.notEqual(r1.recovery,r2.recovery)
  const next=token()
  await rpc('recover',{login:'studyone',password:next,...r1},null,401)
  await rpc('recover',{login:'studyone',password:next,...r2})
  await rpc('self',{},account,401)
  await rpc('self',{},laptop,401)
  await rpc('recover',{login:'studyone',password:token(),...r2},null,401)
  await access('studyone','login',password,401)
  const user=await access('studyone','login',next)
  assert.equal(user.proof,proof)
  assert.equal(user.devices.length,1)
  assert.equal(user.user,account.user)
})
const info={provider:'DeepSeek',model:'test-double'}
const task={question:'速度是怎样变化的？',mode:'hint',sources:[{id:'S1',text:'速度从 5 降到 3。'}],target:'DeepSeek / test-double'}
test('shared AI is disabled by default and never accepts an ordinary service request without authorization',async t=>{
 const {access,call}=await local(t)
 const a=await access('learner')
 await call('/v1/status',{},a,404)
 await call('/v1/help',task,a,404)
})
test('model scope binds a live account, declared provider, daily budget and deployment budget',async t=>{
 let requests=0
 const {access,call,rpc,advance}=await local(t,{model:{info,daily:1,limit:3,ask:async data=>{
    assert.deepEqual(Object.keys(data).sort(),['mode','question','sources'])
    requests++
    return {answer:'两端各是哪一个时刻的读数？'}
 }}})
 const a=await access('alice')
 const phone=await access('alice','login')
 const b=await access('beta')
 await call('/v1/status',{},null,401)
 await call('/v1/status',{},a,403,'https://elsewhere.example')
 assert.equal((await call('/v1/status',{},a)).remaining,1)
 await call('/v1/help',{...task,target:undefined},a,409)
 await call('/v1/help',{...task,fullBook:'不要向外发送'},a,400)
 assert.equal(requests,0)
 await call('/v1/help',task,phone)
 await call('/v1/help',task,a,429)
 assert.equal((await call('/v1/status',{},a)).remaining,0)
 await call('/v1/help',task,b)
 await rpc('revoke',{device:phone.device},a)
 await call('/v1/status',{},phone,401)
 advance(6*60000)
 assert.equal((await call('/v1/status',{},a)).remaining,1)
 await call('/v1/help',task,a)
 await call('/v1/help',task,b,429)
 assert.equal(requests,3)
})
test('a revoked device cannot read a response that finishes later',async t=>{
 const waiting=Promise.withResolvers()
 const entered=Promise.withResolvers()
 const {access,call,rpc}=await local(t,{model:{info,daily:3,limit:10,ask:async()=>{
   entered.resolve()
   await waiting.promise
   return {answer:'不能交付这个答复'}
 }}})
 const a=await access('learner')
 const phone=await access('learner','login')
 const request=call('/v1/help',task,phone,401)
 await entered.promise
 await rpc('revoke',{device:phone.device},a)
 waiting.resolve()
 assert.equal((await request).error,'unauthorized')
})
