import {sameClassForm} from './class-outline.ts'
import {helpedBy} from './course-aid.ts'
import {useCallback} from 'react'
import {useApp} from './ui.tsx'
import {type Workbook, begin, storeDraft, type Item} from './workbook.ts'
import type {Syllabus} from './syllabus-types.ts'
export function useWorkbook(){
 const {save,lib,go,notice,today}=useApp()
 const write=useCallback((f:(w:Workbook)=>Workbook)=>save(d=>{
  const workbook=f(d.workbook)
  return workbook===d.workbook?d:{...d,workbook}
 }),[save])
 const w=lib.workbook
 async function launch(c:Syllabus,items:Item[],name:string,form:string,minutes=0,help=false){
  if(!items.length){notice('请先选择题目。');return}
  const x=begin(c,items,name,form,minutes,help)
  let id=x.id
  const ok=await write(prev=>{
    const pending=prev.drafts.find(d=>sameClassForm(d.form,x.form)&&d.version===x.version&&d.course===x.course&&d.items.length===items.length&&d.items.every((v,i)=>v.key===items[i].key))
    if(pending){
      id=pending.id
      return help?storeDraft(prev,{...pending,items:pending.items.map(a=>helpedBy(a,'repeat'))}):prev
    }
    return storeDraft(prev,x)
  })
  if(ok)go('sitting/'+id)
 }
 return {w,write,launch,go,notice,today}
}
