import {useState,useEffect} from 'react'
import {Play,EyeOff,Eye} from 'lucide-react'
import {clock} from './model.ts'
import {useApp} from './ui.tsx'
import {listClassVideos} from './class-video-store.ts'
import {Thumbnail} from './class-video-review.tsx'
import {videoDuration,type ClassVideo} from './class-video-core.ts'
export function useLatestVideo(){
 const [video,set]=useState<ClassVideo>()
 useEffect(()=>{
  let live=true
  void listClassVideos().then(rows=>{
    if(live)set(rows.filter(v=>v.marks.length>0&&videoDuration(v)>0).sort((a,b)=>b.created-a.created)[0])
  }).catch(()=>{})
  return ()=>{live=false}
 },[])
 return video
}
function visible(){try{return localStorage.getItem('shiwen-hide-frames')!=='1'}catch{return false}}
export function RecentVideo({video:v}:{video:ClassVideo}){
 const {go}=useApp()
 const [show,display]=useState(visible)
 const marks=v.marks.slice().sort((a,b)=>Number(b.topic==='疑问')-Number(a.topic==='疑问')).slice(0,2)
 return <div className="sw-return-video">
  <div className="sw-line"><small>{show?v.title:'仅本机录像'} · {clock(videoDuration(v))}</small>
  <button className="link" onClick={()=>{display(!show);try{localStorage.setItem('shiwen-hide-frames',show?'1':'0')}catch{}}}>{show?<EyeOff size={15}/>:<Eye size={15}/>}{show?'隐藏画面':'显示画面'}</button></div>
  <h2>这节课标了 {v.marks.length} 处</h2>
  {marks.map(m=><button key={m.id} className="sw-at-mark" onClick={()=>go('record/mark-'+m.id)}>
   {show&&<Thumbnail video={v.id} point={m.id}/>}
   <span><strong>{clock((v.parts.find(p=>p.id===m.part)?.offset||0)+m.at)}　{m.topic}</strong>
    <small>{show&&(m.note||m.board||m.caption).trim()?(m.note||m.board||m.caption).slice(0,40):'从标记前几秒回放'}</small></span>
   <Play size={20}/>
  </button>)}
 </div>
}
