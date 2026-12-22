import test from 'node:test'
import assert from 'node:assert/strict'
import { displayOrder } from '../src/workbook.ts'

test('display order matches a second device for one sitting',()=>{
 const id='3a106fa8-7165-4672-8470-2e83be8e6c2e'
 const expected=['10','120','3201','32401','243501']
 for(let size=2;size<=6;size++){
  assert.equal(displayOrder(id,'t:12.3',size).join(''),expected[size-2])
  const orders=Array.from({length:250},(_,i)=>displayOrder(id,'e:1:'+i,size))
  assert.equal(new Set(orders.map(a=>a[0])).size,size)
  for(const order of orders)assert.deepEqual(order.slice().sort(),Array.from({length:size},(_,i)=>i))
 }
})
