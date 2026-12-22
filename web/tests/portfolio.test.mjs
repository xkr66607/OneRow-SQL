import assert from 'node:assert/strict'
import test from 'node:test'
import { fresh } from '../src/model.ts'
import {
  blankGrowth,
  putWork,
  credited,
  inspect,
  toFile,
  importWorks,
  joinGrowth,
  sources,
} from '../src/trail.ts'
import {
  courseProofs,
  matchesWithdrawal,
  matchesWork,
  participation,
  proofGap,
  publicText,
  rankWork,
  retireImported,
  withdrawalCode,
  canNotify,
} from '../src/portfolio-tools.ts'
import { emptyWorkbook, workbookSchema } from '../src/workbook.ts'
const row = {
  key: 't:a',
  pick: 0,
  answer: '私人答案',
  help: false,
  lesson: 'lesson',
  status: 'yes',
  question: '隐藏题干',
  points: 1,
  chosen: '答案样例',
  right: '内部说明',
  explain: '隐藏讲解',
  why: '内部判断',
  rubric: [],
}
const sheet = {
  id: crypto.randomUUID(),
  at: 310,
  course: 'calculus',
  version: 'v2',
  lesson: 'lesson',
  name: '私人答卷',
  form: 'quiz',
  started: 80,
  minutes: 2,
  spent: 60000,
  index: 0,
  results: [row],
}
const book = workbookSchema.parse({ ...emptyWorkbook(), sheets: [sheet] })
const [proof] = courseProofs(book)
const source = {
  id: '3e19b6a0-3d15-4257-9a75-a04fdb6c4316',
  title: '导师旁注',
  role: '同伴乙负责联络',
  help: '独立完成',
  skill: '处理数据',
  term: '秋季班',
  by: '原署名甲',
  review: '私有评语',
  imported: false,
  retained: false,
  revoked: false,
  at: 5000,
  updated: 123456,
  ref: proof.ref,
}
const step = { label: '整理笔记', task: '独立复现', check: '列出思路', proof: source.id }
const route = { goal: '岗位目标', steps: [step] }
const relink = (patch) =>
  courseProofs({ ...book, sheets: [{ ...sheet, results: [{ ...row, ...patch }] }] })[0]
const credits = (w, link = proof) => credited(route, putWork(blankGrowth(), w), [link])

test('course sheets can be found by course or personal role and distinct evidence categories survive reuse', () => {
  assert.equal(proof.ref.version, 'course/310/0/0/1/1/0/0/0/0/calculus/v2')
  assert.deepEqual(sources({ ...fresh(), workbook: book })[0], proof)
  assert.equal(proof.route, 'marked/' + sheet.id)
  assert.ok(matchesWork(source, proof, '高等数学'))
  assert.ok(matchesWork(source, proof, '负责联络'))
  assert.equal(rankWork({ ...step, label: source.skill }, source, proof), 0)
  assert.deepEqual(credits(source), [0])
  for (const [help, kind] of [
    ['独立完成', '独立记录'],
    ['借助 AI', '有辅助'],
    ['有提示', '有辅助'],
    ['同伴协作', '团队贡献'],
    ['仅观摩', '仅观摩'],
  ]) {
    const work = { ...source, help }
    assert.equal(participation(work, proof), kind)
    if (help !== '独立完成') assert.deepEqual(credits(work), [])
  }
  assert.equal(
    proofGap(
      route,
      { ...step, task: '提出相互独立的方案' },
      { ...source, help: '同伴协作' },
      proof,
    ),
    '',
  )
  const manual = { ...source, ref: null, retained: true }
  assert.equal(participation(manual), '自评记录')
  assert.deepEqual(credits(manual), [])
})

test('changed prompt help, wrong, mixed, open or skipped answers cannot certify independent practice', () => {
  const self = relink({ status: 'self', right: '' })
  assert.equal(participation(source, self), '自评记录')
  assert.deepEqual(credits({ ...source, ref: self.ref }, self), [])
  const assisted = relink({ help: true })
  assert.equal(inspect({ ...source, ref: assisted.ref }, [assisted]).ok, false)
  const mixed = courseProofs({
    ...book,
    sheets: [{ ...sheet, results: [row, { ...row, key: 't:b', status: 'skip' }] }],
  })[0]
  assert.match(proofGap(route, step, source, mixed), /留空/)
  assert.deepEqual(credits({ ...source, ref: mixed.ref }, mixed), [])
  const wrong = relink({ status: 'no' })
  assert.match(proofGap(route, step, source, wrong), /错题/)
  assert.deepEqual(credits({ ...source, ref: wrong.ref }, wrong), [])
  assert.equal(relink({ status: 'skip' }), undefined)
})

test('manual exclusion, hold, course revision, and reinstatement invalidate the original proof', () => {
  const mark = {
    id: crypto.randomUUID(),
    at: 900,
    course: sheet.course,
    version: sheet.version,
    lesson: sheet.lesson,
    sheet: sheet.id,
    key: row.key,
    rating: 'hold',
    reason: '内部勘误',
  }
  const held = { ...book, ratings: [mark] }
  assert.deepEqual(courseProofs(held), [])
  assert.deepEqual(courseProofs({ ...held, ratings: [{ ...mark, rating: 'exclude' }] }), [])
  for (const next of [
    held,
    { ...held, ratings: [mark, { ...mark, id: crypto.randomUUID(), at: 1000, rating: '' }] },
    { ...book, sheets: [{ ...sheet, version: 'v3' }] },
    emptyWorkbook(),
  ]) {
    const links = courseProofs(next)
    assert.equal(inspect(source, links).ok, false)
    assert.throws(() => toFile([source], links))
    assert.throws(() => publicText([source], links, {}))
  }
  assert.ok(canNotify(source, false))
  assert.ok(!canNotify(source, true))
})

test('fixed public labels never interpolate free text, omitted evidence or private fields', () => {
  const text = publicText([source], [proof], { [source.id]: '整理错题' })
  assert.match(text, /整理错题/)
  assert.match(text, /未用提示答对 1 \/ 1/)
  for (const secret of [
    source.id,
    source.title,
    source.role,
    source.skill,
    source.term,
    source.by,
    source.review,
    sheet.name,
    sheet.id,
    row.question,
    row.answer,
    row.chosen,
    row.right,
    proof.ref.version,
  ])
    assert.ok(!text.includes(secret), secret)
  assert.throws(() => publicText([source], [proof], { [source.id]: '任意手填内容' }))
  assert.throws(() => publicText([{ ...source, revoked: true }], [proof], {}))
  assert.throws(() => publicText([{ ...source, imported: true }], [proof], {}))
  assert.throws(() => publicText([{ ...source, help: '指定个人身份' }], [proof], {}))
  assert.equal(toFile([source], [proof]).works[0].role, source.role)
})

test('offline match is version- and entry-specific and owner confirmation is mandatory', async () => {
  const code = await withdrawalCode({ ...source, revoked: true })
  assert.equal(code, 'SW1-2n9c-00330f6931df925b35ac')
  const file = toFile([source], [proof])
  const other = { ...source, id: crypto.randomUUID() }
  const existing = putWork(blankGrowth(), other)
  const before = importWorks(existing, file).next
  const copy = before.works[0]
  assert.equal(await matchesWithdrawal(copy, code), true)
  for (const wrong of [
    source,
    { ...copy, by: '代签' },
    { ...copy, id: other.id },
    { ...copy, at: 5123 },
    { ...copy, updated: source.updated + 1 },
    { ...copy, retained: true },
    { ...copy, ref: proof.ref },
  ])
    assert.equal(await matchesWithdrawal(wrong, code), false)
  assert.equal(await retireImported(copy, code, false), undefined)
  assert.equal(await retireImported(copy, code + '0', true), undefined)
  const retire = await retireImported(copy, code, true)
  assert.throws(() => retire(putWork(before, source)))
  const after = retire(before)
  assert.deepEqual(after.works, existing.works)
  assert.deepEqual(after.removed, [source.id])
  assert.equal(importWorks(after, file).added, 0)
  const caps = { ...file, works: [{ ...file.works[0], id: source.id.toUpperCase() }] }
  assert.equal(importWorks(after, caps).added, 0)
  assert.equal(importWorks(before, caps).duplicates, 1)
  assert.deepEqual(joinGrowth(after, before), after)
  assert.equal(importWorks(putWork(existing, { ...source, revoked: true }), file).added, 0)
})
