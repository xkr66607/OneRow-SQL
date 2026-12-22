import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import { fresh,initial } from '../src/model.ts'
import { emptyCheck,reconcile,project,parcel } from '../src/replica.ts'
const next=(r,n=1)=>({seen:r.seen,op:'',rev:n})
const open=async d=>reconcile(d,new Map(),emptyCheck())
const note=(text='分母要用去年同期')=>initial('同比参考谁？',{course:'统计',note:text})
const shelf=(...entries)=>({...fresh(),entries})
test('privacy exclusions, withdrawn references and model consent stay on the source device',async()=>{
 const own={...note('私人答案'),local:true}
 const permitted={...note(),permit:{id:crypto.randomUUID(),field:'原文',version:1,revision:1,at:4,segments:[0]}}
 const s=shelf(own,permitted,{...note('衍生摘录'),restoredFrom:own.id},{...note('课件图示'),media:{kind:'image'}})
 s.term.draft='待发通知'
 s.nickname='本机昵称'
 s.quick='没保存的笔记'
 s.receipts=[{dest:'私有地址'}]
 const r=await open(s)
 const all=JSON.stringify(Object.fromEntries(r.merged))
 assert.doesNotMatch(all,/私人答案|课件图示|待发通知|本机昵称|没保存的笔记|衍生摘录|私有地址|permit/)
 assert.match(all,/分母要用去年同期/)
 assert.equal(r.merged.size,1)
 assert.equal(r.next.entries[1].permit.id,permitted.permit.id)
 const back=await reconcile(fresh(),r.merged,emptyCheck())
 assert.equal(back.next.entries.length,1)
 assert.equal(back.next.entries[0].permit,undefined)
 assert.equal(project(back.next).rows.size,1)
 const p=await reconcile(shelf({...permitted,local:true}),r.merged,next(r))
 assert.equal(p.merged.get('n/'+permitted.id),'')
 assert.equal(p.next.entries.length,1)
 assert.equal(p.next.entries[0].local,true)
})
test('restored descendants cannot leave a private lineage even in reverse order or via an older project',async()=>{
 const first=note('原始卡'),second={...note('摘录'),restoredFrom:first.id},third={...note('浓缩'),restoredFrom:second.id}
 const d=shelf(third,second,first)
 const both=await open(d)
 assert.equal(both.merged.size,3)
 first.local=true
 const id=crypto.randomUUID()
 d.projects.list.push({id,draft:{ref:null},rounds:[],excerpt:{left:{id:third.id}}})
 const p=project(d)
 assert.equal(p.rows.size,0)
 assert.ok(p.privateIds.has('b/projects/'+id))
 const removed=await reconcile(d,both.merged,next(both))
 assert.deepEqual([...removed.merged.values()],['','',''])
 assert.equal(removed.next.entries.length,3)
 const parent=crypto.randomUUID()
 const missing=shelf({...note('复本'),restoredFrom:parent})
 missing.blocked=[parent]
 assert.equal(project(missing).rows.size,0)
})
test('parallel edits on different cards merge. Conflicting revisions wait for an explicit choice and support keep both',async()=>{
 const a=note('一'),b=note('二')
 const one=await open(shelf(a,b))
 const two=await reconcile(fresh(),one.merged,emptyCheck())
 const left=await reconcile(shelf({...a,note:'一号设备修改'},b),one.merged,next(one))
 const right=await reconcile(shelf(a,{...b,note:'二号设备修改'}),left.merged,next(two))
 assert.equal(right.conflicts.length,0)
 assert.deepEqual(right.next.entries.map(x=>x.note).sort(),['一号设备修改','二号设备修改'])
 const newer=shelf({...a,note:'另一端离线输入'},b)
 const conflict=await reconcile(newer,right.merged,next(two))
 assert.equal(conflict.conflicts.length,1)
 assert.equal(conflict.next.entries.find(x=>x.id===a.id).note,'另一端离线输入')
 const [clash]=conflict.conflicts
 const keep={[clash.id]:{keep:'both',stamp:clash.stamp}}
 const revised=await reconcile(shelf({...a,note:'仍在输入'},b),right.merged,next(two),keep)
 assert.equal(revised.conflicts.length,1)
 const both=await reconcile(newer,right.merged,next(two),keep)
 assert.equal(both.conflicts.length,0)
 assert.equal(both.next.entries.length,3)
 assert.equal(new Set(both.next.entries.map(x=>x.id)).size,3)
 const again=await reconcile(both.next,both.merged,next(both))
 assert.equal(again.pushed+again.pulled,0)
})
test('remote tombstones do not silently revive removed notes or discard an offline edit',async()=>{
 const e=note(),a=await open(shelf(e))
 const removed=await reconcile(fresh(),a.merged,next(a))
 const clean=await reconcile(shelf(e),removed.merged,next(a))
 assert.equal(clean.next.entries.length,0)
 for(const base of [emptyCheck(),next(a)]) {
  const kept=await reconcile(shelf({...e,note:'后来又写'}),removed.merged,base)
  assert.equal(kept.conflicts.length,1)
  assert.equal(kept.pushed,0)
 }
})
test('Android centric rows survive a web round trip, disconnected workbook drafts cannot overwrite a submitted result',async()=>{
 const n=note(),p=await open(shelf(n)),id='n/'+n.id
 const original=JSON.parse(p.merged.get(id))
 const mobile={...original,browser:'',mobile:'native-extension',note:'安卓记下的内容'}
 const remote=new Map([[id,JSON.stringify(mobile)],['a/growth','native-growth']])
 const first=await reconcile(fresh(),remote,emptyCheck())
 assert.equal(first.next.entries[0].note,'安卓记下的内容')
 const changed=await reconcile(shelf({...first.next.entries[0],note:'网页归纳'}),remote,next(first))
 assert.equal(JSON.parse(changed.merged.get(id)).mobile,'native-extension')
 assert.equal(changed.merged.get('a/growth'),'native-growth')
 const d=fresh()
 const exam={id:crypto.randomUUID(),course:'calculus',at:1,lesson:'12.3',version:'1',name:'试做',form:'测验',started:1,minutes:1,spent:50,index:0}
 const item={key:'s:12.3:0',pick:0,answer:'代入1',help:false}
 d.workbook.drafts=[{...exam,items:[item]}]
 const base=await open(d)
 const done=fresh()
 done.workbook.sheets=[{...exam,results:[{...item,lesson:'12.3',question:'端点？',chosen:'1',why:'',explain:'调和级数发散',right:'分别代入',points:1,rubric:[],status:'no'}]}]
 const sent=await reconcile(done,base.merged,next(base))
 const pulled=await reconcile(d,sent.merged,next(base))
 assert.equal(pulled.next.workbook.drafts.length,0)
 assert.equal(pulled.next.workbook.sheets[0].results[0].answer,'代入1')
 d.workbook.drafts[0].items[0].answer='改变了答案'
 const pending=await reconcile(d,sent.merged,next(base))
 assert.equal(pending.conflicts.length,1)
 assert.equal(pending.pushed,0)
 assert.equal(pending.next.workbook.drafts[0].items[0].answer,'改变了答案')
})
test('invalid or mismatched payload is rejected before touching the library',async()=>{
 const saved=note(),d=shelf(saved)
 assert.throws(()=>parcel.parse({v:1,rows:{'/secret':'payload'}}))
 const a=await open(shelf(note()))
 await assert.rejects(reconcile(d,new Map([['n/'+crypto.randomUUID(),[...a.merged.values()][0]]]),emptyCheck()))
 assert.deepEqual(d.entries,[saved])
})
