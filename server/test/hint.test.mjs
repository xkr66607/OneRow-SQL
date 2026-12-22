import assert from 'node:assert/strict'
import { test } from 'node:test'
import { parseResult, provider } from '../providers.mjs'
import { cases, followup } from '../learning/cases.mjs'

const check = (answer,mode='diagnose',other={})=>parseResult(JSON.stringify({answer,citations:['S1'], ...other}),{...cases[0],mode},'test')
test('an answer phrased as a leading question is not a first hint', () => {
  for(const question of [
    '你把两个三角形的面积直接相加时，是否核对了横轴以下那部分在定积分中应取负号，而不是按几何面积正号相加？',
    '你知道下方那块面积应取 **负** 号吗？',
    '返程要记为负，知道为什么吗？',
    '曲线下方的贡献是负的，对吗？',
    '你有没有发现这两块恰好抵消？',
    '你判断正确选项是Ｃ了吗？',
    '你沿同一条路跑了一个来回，去程和回程的方向相反，那么回程时速度的方向与去程相比是怎样的？',
    '结 果 为 0，对吗？',
  ]) for (const mode of ['diagnose','hint']) assert.throws(()=>check(question,mode),{code:'hint_too_direct'},question)
  for(const question of [
    '你是如何确定横轴下方那一块的符号的？',
    '积分前后取绝对值，保留的符号一样吗？',
    '横轴下方该如何处理正负号？',
    '相加前你分别给两块标了什么符号？',
  ])assert.ok(check(question).next)
})
test('ask for a reason without interrogating or assuming failure',()=>{
  assert.throws(()=>check('你凭什么认为积分总是零？'),{code:'hint_inconsistent'})
  assert.ok(check('你根据哪一句决定了积分的符号？').next)
})
test('picking a sign for displacement does not imply someone turned around',()=>{
 const corridor=followup.find(x=>x.id==='corridor')
 const parse=answer=>parseResult(JSON.stringify({answer,citations:['S1','S2']}),corridor,'test')
 assert.throws(()=>parse('你会怎样给去程和回程分别标记方向？'),{code:'hint_inconsistent'})
 const next = parse('你会怎样标出终点相对于起点的方向？')
 assert.equal(next.calculation.kind,'motion')
 assert.doesNotMatch(next.next,/积分|横轴/)
})
test('a generated card or exercise needs a separate source-bound answer key',()=>{
 for (const mode of ['transfer','card']) {
   const parse=(data)=>check('换一种情况比较。',mode,data)
   assert.throws(()=>parse({next:'用什么单位？'}),{code:'incomplete_check'})
   assert.throws(()=>parse({next:'根据 S3 的两种方法比较，结果一样吗？',reference:'不一样。'}),{code:'unverified_sources'})
   assert.throws(()=>parse({next:'选甲。为什么选甲？',reference:'选甲。'}),{code:'incomplete_check'})
   assert.ok(parse({next:'两个方向该如何处理？',reference:'先约定正方向。'}).reference)
 }
})
test('both generation backends ask for a cue, without teaching the model the sign as a hint',async()=>{
 let rules
 const mock=async (_url,init)=>{
  rules=JSON.parse(init.body).messages[0].content
  const message={content:JSON.stringify({answer:'直接相加前，你怎样看待两块的符号？',citations:['S1']})}
  return Response.json({choices:[{finish_reason:'stop',message}],message})
 }
 for(const STUDY_PROVIDER of ['ollama','deepseek']){
  const ask=provider({STUDY_PROVIDER,DEEPSEEK_API_KEY:'dummy-in-tests-only'},mock)
  await ask(cases[0])
  assert.match(rules,/相加前/)
  assert.doesNotMatch(rules,/下方按负号/)
 }
})
