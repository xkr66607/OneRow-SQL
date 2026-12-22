import { configuration } from '../../server/configuration.mjs'
import { provider, modelConfig } from '../../server/providers.mjs'

// Optional live check permits exactly the two synthetic quotations below, and one upstream call.
export function courseProbe(mode) {
  if(!mode)return null
  const live=mode==='one-deepseek'
  if(!live && mode!=='fixture')throw Error('Unknown test selection')
  const env=live?configuration().env:{STUDY_PROVIDER:'deepseek',DEEPSEEK_API_KEY:'sk-'+ 'z'.repeat(32),DEEPSEEK_MODEL:'deepseek-flash'}
  const info=modelConfig(env)
  if(info.provider!=='DeepSeek')throw Error('Use a configured DeepSeek gateway')
  let sent=false
  const ask=provider(env,async (url,options)=>{
    const data=JSON.parse(JSON.parse(options.body).messages[1].content)
    const expected=[
       {id:'S1',text:'y=x 在 [−1,1] 的定积分为 0。'},
       {id:'S2',text:'分开负半轴和正半轴，两块直角三角形面积各为 1/2，总面积 1。'},
    ]
    if(sent||Object.keys(data).sort().join(',')!=='attempt,question,sources'||
      data.question!=='为什么这个定积分是零，面积却不为零？'||
      data.attempt!=='我把两个三角形的面积直接相加，得到 1。'||
      data.sources.length!==2||
      !data.sources.every((s,i)=>s.id===expected[i].id&&s.text===expected[i].text&&Object.keys(s).length===2))
        throw Error('Unexpected test material')
    sent=true
    if(live)return fetch(url,{...options,redirect:'error'})
    return Response.json({choices:[{finish_reason:'stop',message:{content:JSON.stringify({
      answer:'你把两个三角形相加时，考虑横轴下方那一块的符号了吗？',citations:['S1','S2'],next:'',reference:''
    })}}]})
  })
  return {ask,info,daily:1,limit:1}
}
