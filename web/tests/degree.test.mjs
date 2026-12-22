import test from 'node:test'
import { strict as assert } from 'node:assert'
import {
  startDegree,
  carryGrades,
  sourcePage,
  pdfVersion,
  retainedProofs,
  joinedProofs,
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
import field from './degree-places.json' with { type: 'json' }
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

const terrain = { ...startDegree(), ...field }
test('page reference belongs to one document version, row and study plan only', async () => {
  assert.equal(sourcePage('成绩单 第 ２ 页'), 2)
  assert.equal(sourcePage('页9'), 9)
  assert.equal(sourcePage('本人记录'), 1)
  const version = await pdfVersion(new TextEncoder().encode('%PDF-2.0 first').buffer)
  assert.notEqual(version, await pdfVersion(new TextEncoder().encode('%PDF-2.0 revised').buffer))
  await assert.rejects(() => pdfVersion(new TextEncoder().encode('wrong format').buffer))
  const proof = { sheet: 'earned', row: 2, page: 2, version }
  const d = { ...terrain, pdf: joinedProofs(terrain, 'earned', 2, proof) }
  assert.equal(degrees.safeParse({ removed: [], list: [d] }).success, true)
  assert.equal(
    degrees.safeParse({ removed: [], list: [{ ...d, pdf: [proof, proof] }] }).success,
    false,
  )
  assert.deepEqual(retainedProofs(d, { ...d, focus: '兴趣' }), [proof])
  assert.deepEqual(
    retainedProofs(d, { ...d, earned: d.earned.replace('地形基础', '替换原文') }),
    [],
  )
  assert.deepEqual(retainedProofs(d, { ...d, cohort: '2028' }), [])
  assert.deepEqual(retainedProofs(d, { ...d, id: crypto.randomUUID() }), [])
  assert.deepEqual(joinedProofs(d, 'earned', 2), [])
  assert.throws(() => joinedProofs(d, 'offers', 2, proof))
})
test('dated exceptions, makeups, fullwidth and malformed weeks', () => {
  const meeting = slots('周一08:00-09:40单［1-16；停3/7］+周日10:00-11:00[3]')
  assert.deepEqual(
    meeting.map((s) => s.weeks),
    [[1, 5, 9, 11, 13, 15], [3]],
  )
  assert.equal(clash(meeting, slots('周一09:10-11:40[3]')), false)
  assert.equal(clash(meeting, slots('周一09:10-11:40[5]')), true)
  assert.equal(clash(meeting, slots('周日10:10-10:30[3]')), true)
  assert.equal(clash(meeting, slots('周日10:10-10:30双[1-8]')), false)
  for (const s of [
    '[7-2]',
    '[0]',
    '[54]',
    '单[2]',
    '[1-4;停9]',
    '[1;停1]',
    '[2-]',
    '[3]+错误时间',
  ]) {
    assert.equal(slots('周五10:00-11:00' + s).length, 0, s)
  }
})
test('a transfer never brings old recognition into a new major', () => {
  const pending = { ...terrain, earned: carryGrades(terrain) }
  assert.equal(parseDegree(terrain).rules[0].got, 300)
  const r = parseDegree(pending)
  assert.deepEqual(r.errors, [])
  assert.equal(r.rules[0].row, 2)
  assert.equal(r.rules[0].got, 0)
  assert.deepEqual(
    r.credits.map((x) => [x.row, x.key, x.form]),
    [
      [2, 'P0', '转专业'],
      [3, 'P0', '转专业'],
    ],
  )
  assert.match(
    rank(pending, r)
      .find((x) => x.x.code === 'RS')
      .why.join(),
    /先修待确认 G0/,
  )
  assert.equal(terrain.earned, field.earned)
  const accepted = {
    ...pending,
    earned: pending.earned.replace('转专业,成绩单第2页', '已确认,院系认定书4页,G0'),
  }
  assert.equal(parseDegree(accepted).rules[0].got, 300)
  assert.equal(rank(accepted).find((x) => x.x.code === 'RS').why.length, 0)
  assert.ok(
    !carryGrades({ ...terrain, earned: terrain.earned.replaceAll(',', '\t') }).includes('G0'),
  )
})
test('confirmed enrollment reserves a seat and future credit only, without adding a proposed lock', () => {
  const r = parseDegree(terrain)
  assert.deepEqual(r.errors, [])
  assert.equal(r.offers.length, 7)
  const [enrolled, same, freed] = r.offers
  assert.notEqual(enrolled.id, same.id)
  assert.equal(enrolled.enrolled, true)
  assert.equal(r.passed.has('J01'), false)
  const fixed = { ...terrain, locked: [freed.id] }
  const rs = rank(fixed, r)
  assert.equal(rs[0].x.id, enrolled.id)
  assert.equal(rs[0].lock, false)
  assert.match(rs.find((v) => v.x.id === same.id).why.join(), /同课不同班 · 吕 甲班 A210/)
  assert.match(rs.find((v) => v.x.code === 'Z1').why.join(), /时间冲突 · 地理测绘 吕 甲班 A210/)
  assert.deepEqual(alternative(fixed), [freed.id])
  assert.deepEqual(alternative({ ...fixed, locked: [enrolled.id, freed.id] }), [freed.id])
  assert.deepEqual(alternative({ ...fixed, earned: carryGrades(terrain) }), [
    freed.id,
    r.offers.at(-1).id,
  ])
  assert.deepEqual(alternative({ ...fixed, focus: '栅格' }), [freed.id, r.offers[5].id])
  const unverified = { ...fixed, offers: fixed.offers.replace('录取表第2页', '-') }
  const row = rank(unverified).find((y) => y.x.id === enrolled.id)
  assert.equal(row.x.enrolled, false)
  assert.match(row.why.join(), /缺少开课依据/)
  assert.equal(
    parseDegree({ ...fixed, offers: fixed.offers.replace('乙班 B201', '甲班 A210') }).errors.length,
    1,
  )
})
test('outdated edits and duplicate locks do not overwrite another copy', () => {
  const first = keepDegree(noDegree(), terrain)
  const prev = first.list[0]
  const next = keepDegree(first, { ...prev, focus: '机考' })
  assert.throws(() => keepDegree(next, prev), /别处更改/)
  assert.equal(
    degrees.safeParse({ ...first, list: [{ ...prev, locked: ['x', 'x'] }] }).success,
    false,
  )
})
