import {test} from 'node:test'
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
import {
  begin, emptyWorkbook, feedback, follow, grading, handIn, independentByReport, questions,
  storeDraft, uncertainEvidence, workbookSchema, ymd,
} from '../src/workbook.ts'
import {courseReadings, declareReading, evidenceNote, helpedBy} from '../src/course-aid.ts'
import {carryCourse} from '../src/carry.ts'

const c = JSON.parse(readFileSync(new URL('../../curriculum/calculus.json', import.meta.url)))
const items = questions(c)
const start = new Date(2026, 11, 23, 12).getTime()
const opened = start + 1000
const submitted = opened + 1000
const visit = {id:crypto.randomUUID(), at:opened, course:c.id, version:c.version, lesson:'1.1', section:'concept'}
const rows = visits => ({ ...emptyWorkbook(), visits })
function draft(form, ...keys) {
  const x = begin(c, keys.map(key=>items.get(key)), '练习', form)
  return {...x, at:start, started:start, items:x.items.map(a=>({...a, pick:items.get(a.key).task.correct}))}
}
const practice = draft('class:one','t:1.1')
const second = draft('class:two','v:1.1','t:1.2')
const base = storeDraft(storeDraft(rows([visit]), practice), second)
const roundTrip = w => workbookSchema.parse(JSON.parse(JSON.stringify(w)))
const acted = item => ({ ...practice, items:[item] })
const a = practice.items[0]

test('only matched lesson, course, edition and time can trigger a reading question',()=>{
  for (const change of [{course:'physics'}, {lesson:'1.2'}, {version:'old'}, {at:start-1}]) {
    const w = handIn(storeDraft(rows([{...visit,...change}]), practice), c, practice, submitted)
    assert.equal(w.sheets[0].results[0].support, undefined)
    assert.equal(follow(w)[0].due, ymd(submitted,3))
  }
  const next = roundTrip(handIn(base, c, second, submitted))
  const [related, control] = next.sheets[0].results
  assert.deepEqual(next.drafts, [practice])
  assert.equal(related.help, false)
  assert.ok(uncertainEvidence(related))
  assert.match(feedback(related), /查阅待确认/)
  assert.equal(control.support, undefined)
  assert.equal(follow(next).find(f=>f.r.key===related.key).due, ymd(submitted,1))
  assert.equal(follow(next).find(f=>f.r.key===control.key).due, ymd(submitted,3))
  assert.equal(grading(next,next.sheets[0]).score, related.points+control.points)
})

test('no inference from a visit alone, later declarations remain local to one item and one visit',()=>{
  for (const choice of ['','yes','no']) {
    const x = acted(declareReading(a, opened, choice))
    const w = roundTrip(handIn(storeDraft(base,x),c,x,submitted))
    const r = w.sheets[0].results[0]
    assert.equal(r.help, choice==='yes')
    assert.equal(uncertainEvidence(r), choice==='')
    assert.equal(independentByReport(r), choice==='no')
    assert.equal(grading(w,w.sheets[0]).score, r.points)
    assert.equal(follow(w)[0].due, ymd(submitted, choice==='no'?3:1))
    assert.deepEqual(w.drafts, [second])
    assert.match(evidenceNote(r),/读过本节/)
    const later = handIn({...base, visits:[{...visit,at:opened+1}]}, c, x, submitted)
    assert.ok(uncertainEvidence(later.sheets[0].results[0]))
  }
})

test('explicit hints, hearing the transcript and question links survive stale drafts and submissions',()=>{
  const aid = helpedBy(helpedBy(helpedBy(a,'hint'),'lesson'),'transcript')
  assert.equal(declareReading(aid,opened,'no'), aid)
  const stale = acted(declareReading(a, opened, 'no'))
  const saved = roundTrip(storeDraft(storeDraft(base,acted(aid)), stale))
  const w = roundTrip(handIn(saved,c,stale,submitted))
  const r = w.sheets[0].results[0]
  assert.equal(r.help,true)
  assert.deepEqual(r.support.sources,['hint','lesson','transcript'])
  assert.equal(independentByReport(r),false)
  assert.deepEqual(w.drafts,[second])
  const prior = handIn(storeDraft(base,acted({...a,help:true})), c, practice, submitted)
  assert.equal(prior.sheets[0].results[0].help,true)
  assert.match(evidenceNote(prior.sheets[0].results[0]), /早期记录/)
})

test('a report made available while two drafts overlap is tied to the same item only',()=>{
  const x = draft('exam', 't:1.1','v:1.1', 't:1.2')
  const already = handIn(storeDraft(storeDraft(emptyWorkbook(),x),practice),c,practice,submitted)
  const result = handIn(already,c,x,submitted+1).sheets[0].results
  assert.deepEqual(result.map(r=>r.help),[true,false,false])
  assert.match(evidenceNote(result[0]),/同题已出解析/)
  assert.match(feedback(result[0]),/原题重做/)
  const assisted = acted(helpedBy({...a,help:true},'repeat'))
  const legacy = handIn(storeDraft(emptyWorkbook(), assisted), c, assisted, submitted)
  assert.match(feedback(legacy.sheets[0].results[0]),/借助帮助/)
  assert.equal(follow(legacy)[0].reason,'上次借助了帮助')
  const retry = acted(helpedBy(a,'repeat'))
  const again = handIn(storeDraft(emptyWorkbook(), retry), c, retry, submitted)
  assert.equal(follow(again)[0].reason,'已出过本题解析，换题再试')
})

test('account carry keeps its previous position but uses the later same-edition read as context',()=>{
  const account = rows([{...visit, id:crypto.randomUUID(), section:'trap', at:start-1}])
  const out = roundTrip(carryCourse(account, base, c.id))
  assert.equal(out.visits.length,1)
  assert.equal(out.visits[0].section,'trap')
  assert.equal(out.visits[0].at,start-1)
  assert.equal(courseReadings(out,practice).get('1.1'),opened)
  assert.deepEqual(out.drafts,base.drafts)
  const [r1,r2] = handIn(out,c,second,submitted).sheets[0].results
  assert.ok(uncertainEvidence(r1))
  assert.equal(r2.support,undefined)
})
