import {readFileSync} from 'node:fs'
import test from 'node:test'
import assert from 'node:assert/strict'
import {parseDrawing,projections,renderStacks,traceRay,validDrawing,viewCells,views} from '../src/drawing-model.ts'

const course=JSON.parse(readFileSync(new URL('../../curriculum/drawing.json',import.meta.url),'utf8'))
const exercises=course.chapters.flatMap(c=>c.lessons).flatMap(l=>l.tasks??[]).filter(q=>q.question.includes('柱高从后到前'))
const items=exercises.map(({question,options,correct})=>({d:parseDrawing(question),options,correct}))

test('projection choices and every silhouette cell agree with independent orthographic ray casting',()=>{
  assert.equal(items.length,9)
  assert.equal(new Set(items.map(i=>i.d.code)).size,9)
  for(const {d,options,correct} of items){
    assert(validDrawing(d,options,correct))
    const voxels=d.matrix.flatMap((row,y)=>row.flatMap((h,x)=>Array.from({length:h},(_,z)=>({x,y,z}))))
    for(const v of views){
      const face=viewCells(v,d.projection[v])
      for(const [r,row] of face.entries()) for(const [c,x] of row.entries()){
        const hit=voxels.some(p=> v==='俯视'?p.x===c&&p.y===r:v==='左视'?p.y===c&&p.z===2-r:p.x===c&&p.z===2-r)
        assert.equal(x,+hit,d.name+' '+v+' '+c+' '+r)
      }
      const entry={...d,view:v}, target=d.projection[v].replaceAll('/','')
      for(let k=0;k<target.length;k++){
        const ray=traceRay(entry,k)
        assert.equal(ray.value,Number(target[k]))
        assert.equal(ray.range,target.length)
        const count=d.matrix.flatMap((row,y)=>row.filter((_,x)=>ray.match(x,y))).length
        assert.equal(count,v==='俯视'?1:v==='左视'?4:3)
      }
    }
  }
})
test('rotating does not change basis or grading, all exposed faces remain inside the drawing',()=>{
  for(const {d} of items) {
    const solid=d.matrix.flat().filter(Boolean).length
    for(const high of [false,true]){
      const poses=new Set()
      for(let i=0;i<8;i++){
        const model=renderStacks(d,i,high,0)
        assert.equal(model.faces.filter(p=>p.tone==='top').length,solid)
        assert.equal(model.ground.length,12)
        assert.equal(model.ground.filter(p=>p.selected).length,d.view==='俯视'?1:d.view==='主视'?3:4)
        poses.add(JSON.stringify(model.ground))
        for(const f of [...model.faces,...model.ground]){
          assert.equal(f.poly.length,4)
          for(const [x,y] of f.poly) assert(x>=0&&x<=320&&y>=0&&y<=240)
        }
        for (const {position:[x,y]} of model.anchors) assert(x>=11&&x<=309&&y>=11&&y<=229)
      }
      assert.equal(poses.size,8)
      assert.deepEqual(projections(d.matrix),d.projection)
    }
  }
})
test('matching front and left outlines do not uniquely determine top occupancy',()=>{
 const [a,b]=[items[3].d, items[8].d].map(d=>d.projection)
 assert.equal(a.主视,b.主视)
 assert.equal(a.左视,b.左视)
 assert.notEqual(a.俯视,b.俯视)
})
test('incomplete model data and stale answer keys cannot claim correct',()=>{
 const {d,options,correct}=items[0]
 assert.equal(parseDrawing('概念题，未附模型。'),undefined)
 assert.equal(parseDrawing(exercises[0].question.replace('2210','4210')),undefined)
 assert(!validDrawing(d,options,(correct+1)%4))
 assert(!validDrawing(d,[...options,options[0]],correct))
 assert(!validDrawing(d,undefined,undefined))
 assert(!validDrawing(d,options.map((x,i)=>i===0?'1':x),correct))
})