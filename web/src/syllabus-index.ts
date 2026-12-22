import index from '../../curriculum/directory.json'
import type {CourseInfo,Syllabus} from './syllabus-types.ts'
const files=import.meta.glob(['../../curriculum/*.json','!../../curriculum/directory.json'],{query:'?url&no-inline',import:'default',eager:true})
export const groups=['数学与数据','自然科学与工程','计算与信息','语言与学术','思政与社会','经管与素养']
const priority=['calculus','linear-algebra','probability','discrete','statistics','physics','physics-lab','chemistry','drawing','electronics','computing','programming','structures','os','ai-intro','english','chinese','writing','retrieval','logic','ethics','history','marxism','theory','policy','economics','management','accounting','mental-health','enterprise']
export const directory=(index as CourseInfo[]).slice().sort((a,b)=>priority.indexOf(a.id)-priority.indexOf(b.id))
export const infoOf=(id:string)=>directory.find(x=>x.id===id)
const cached=new Map<string,Syllabus>()
export async function getSyllabus(id:string){
 const info=infoOf(id)
 if(!info)throw Error('未找到这个版本，已保留你的历史作答。')
 const prior=cached.get(id)
 if(prior)return prior
 const url=files['../../curriculum/'+id+'.json']
 if(typeof url!=='string')throw Error('未找到课程文件，请检查当前安装包。')
 const response=await fetch(url,{credentials:'omit'})
 if(!response.ok)throw Error('暂时读不到课程正文。连接网络后重试，本机进度保留。')
 const raw=await response.arrayBuffer()
 const sha=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',raw)),x=>x.toString(16).padStart(2,'0')).join('')
 if(sha!==info.sha256)throw Error('正文与目录的版本不同。请更新离线包后重试。')
 const data:Syllabus=JSON.parse(new TextDecoder().decode(raw))
 if(data.id!==info.id||data.version!==info.version)throw Error('课程版本不符，请刷新重试。')
 for(const s of data.sources)s.access=info.access?.[s.id]
 if(cached.size>=4)cached.delete(cached.keys().next().value!)
 cached.set(id,data)
 return data
}
