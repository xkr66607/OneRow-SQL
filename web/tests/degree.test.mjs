import test from 'node:test'
import { strict as assert } from 'node:assert'
import {
  startDegree,
  parseDegree,
  rank,
  alternative,
  common,
  degrees,
  keepDegree,
  noDegree,
  clearDegree,
  joinDegrees,
  slots,
  clash,
} from '../src/degree.ts'
import example from './degree-exercise.json' with { type: 'json' }
const study = { ...startDegree(), ...example }
test('transfers pending, repeats counted once and conflicting groups withheld', () => {
  const r = parseDegree(study)
  assert.deepEqual(r.errors, [])
  assert.deepEqual(
    r.rules.map((x) => x.got),
    [300, 0],
  )
  assert.deepEqual(
    r.rules.map((x) => x.missing),
    [250, 600],
  )
  assert.equal(r.credits.filter((x) => x.accepted).length, 1)
  assert.equal(r.credits.filter((x) => x.flags.some((s) => s.includes('冲突'))).length, 2)
  assert.equal(r.passed.has('EC'), false)
  assert.equal(r.credits.at(-1).accepted, false)
  const conflict = parseDegree({
    ...study,
    earned: study.earned + '\nＭ１,高数,3,必修,已确认,页5,A2',
  })
  assert.equal(conflict.passed.size, 0)
  assert.equal(conflict.rules[0].got, 0)
  assert.ok(r.passed.has('M2'))
  assert.equal(r.credits.at(-1).key, 'M1')
  assert.ok(parseDegree({ ...study, rules: '额外,1.5,页2\n额外,2,页5' }).errors.length)
})
test('fixed sections survive changed goals, odd/even weeks, overlap, prerequisites and campus are explicit', () => {
  const r = parseDegree(study)
  const x = rank(study, r)
  assert.equal(x[0].x.teacher, '甲')
  const anchor = x[0].x
  const d = { ...study, locked: [anchor.id], focus: '写作' }
  const rows = rank(d, r)
  assert.equal(rows[0].x.teacher, '甲')
  assert.match(rows.find((w) => w.x.teacher === '乙').why.join(','), /同课不同班/)
  assert.match(rows.find((w) => w.x.teacher === '丙').why.join(','), /时间冲突/)
  assert.equal(rows.find((w) => w.x.teacher === '丁').why.length, 0)
  assert.equal(rows.find((w) => w.x.teacher === '戊').why.length, 3)
  const next = alternative(d, r)
  assert.deepEqual(
    next.map((id) => r.offers.find((x) => x.id === id).teacher),
    ['甲', '丁'],
  )
  assert.equal(clash(slots('周一08:00-09:00'), slots('周一09:00-10:00')), false)
  assert.equal(slots('周六12:60-13:00').length, 0)
})
test('school scopes and backup recovery never silently join marks or courses', () => {
  const original = keepDegree(noDegree(), study)
  const another = {
    ...study,
    id: crypto.randomUUID(),
    school: '北林学院',
    cohort: '2027',
    earned: '',
    offers: study.offers.split('\n')[1].replace('抽样', '抽样+口述访谈'),
  }
  const next = keepDegree(original, another)
  assert.equal(next.list[1].earned, study.earned)
  assert.equal(parseDegree(next.list[0]).passed.size, 0)
  const links = common(parseDegree(study).offers[0], parseDegree(another).offers[0])
  assert.deepEqual(links, { shared: ['抽样'], left: ['编程实验'], right: ['口述访谈'] })
  const erased = clearDegree(next, study.id)
  const output = joinDegrees(erased, original)
  assert.equal(output.list.length, 1)
  degrees.parse(output)
})
