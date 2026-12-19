import test from 'node:test'
import assert from 'node:assert/strict'
import {
  trace,
  chart,
  frames,
  step,
  freshChart,
  predict,
  firstMiss,
  assess,
  compareSheet,
  valuesOf,
  readList,
  benches,
  sheetFor,
  combineBenches,
  percent,
} from '../src/traces.ts'
import { addTexts, collectPair, sourceGroups, emptyClip, cited, focusOf } from '../src/reading.ts'
import { createProject, anchor } from '../src/studio.ts'
import { fresh, stateSchema, initial, begin, submit, previewCorrection } from '../src/model.ts'

test('loop ties a line to this iteration, first miss survives rewind, worksheet locates an earlier error', () => {
  let w = trace('[3，5，2，7]')
  assert.deepEqual(frames(w.raw)[1], { i: 2, prev: 3, km: 5, total: 8 })
  w = predict({ ...w, guess: '3' })
  w = predict({ ...w, guess: '5' })
  assert.equal(firstMiss(w).i, 2)
  w = predict({ ...step(w, 0), guess: '6' })
  assert.equal(firstMiss(w).i, 2)
  assert.equal(w.log.at(-1).seen, true)
  assert.deepEqual(compareSheet({ ...w, worksheet: '3 8 11 18' }), {
    valid: true,
    at: 3,
    expected: 10,
    submitted: 11,
  })
  assert.equal(compareSheet({ ...w, worksheet: '3 8 10' }).valid, false)
  assert.equal(frames('0.1 0.2 -0.4').at(-1).total, -0.1)
  for (const x of [
    '',
    '[]',
    ' ,1',
    '2,,4',
    'a',
    '2e0',
    '0.0005',
    'NaN',
    '1;alert(1)',
    Array(31).fill(1).join(' '),
  ])
    assert.deepEqual(readList(x), [])
})
test('same answer only prompts without evidence, ambiguous and contradictory reasoning stay distinct', () => {
  const w = { ...chart(), raw: '10%' }
  assert.equal(assess(w).feedback, 'probe')
  assert.equal(assess({ ...w, chosen: 'month' }).feedback, 'clear')
  assert.equal(assess({ ...w, chosen: 'year' }).feedback, 'reason')
  assert.equal(assess({ ...w, why: '今年二月作基数，而不是去年同期' }).feedback, 'clear')
  assert.equal(assess({ ...w, asking: true, follow: '还是不懂' }).feedback, 'unknown')
  assert.equal(assess({ ...w, raw: '0.10' }).feedback, 'wrong')
  assert.equal(assess({ ...w, chosen: 'month', why: '用去年同期' }).feedback, 'reason')
  assert.equal(percent('−0.2％'), -0.2)
})
test('change one variable, fixed month, declines, zero, unseen independent tasks in both directions', () => {
  const test = (data, target, raw) =>
    assess({ ...chart(data, target === 'year'), chosen: target, raw }).feedback
  assert.equal(test(['100', '120', '132'], 'month', '10'), 'clear')
  assert.equal(test(['100', '120', '132'], 'year', '32%'), 'clear')
  assert.equal(test(['5', '0', '9'], 'month', '无定义'), 'clear')
  assert.equal(test(['5', '0', '9'], 'month', '0'), 'wrong')
  assert.equal(test(['5', '3', '2'], 'month', '-33.33%'), 'clear')
  assert.equal(valuesOf(chart(['-3', '2', '10'])), null)
  for (const n of [0, 0.29, 0.52, 0.93]) {
    const x = freshChart(() => n)
    const [a, b, t] = valuesOf(x)
    assert.notEqual(a, b)
    const denom = x.target === 'year' ? a : b
    const result = assess({
      ...x,
      chosen: x.target,
      raw: String(Math.round((100 * (t - denom)) / denom)),
    })
    assert.equal(result.feedback, 'clear')
    assert.ok(result.transfer && !result.hint)
  }
})
test('old archive defaults, restore does not resurrect deleted or overwrite edited experiments', () => {
  const a = sheetFor(trace('7,11')),
    b = sheetFor(chart()),
    c = sheetFor(trace('4,9'))
  const before = fresh()
  delete before.benches
  assert.equal(stateSchema.parse(before).benches.list.length, 0)
  const combined = combineBenches(
    { list: [a], removed: [b.id] },
    { list: [{ ...a, title: 'stale' }, b, c], removed: [] },
  )
  const [original, copy, extra] = benches.parse(combined).list
  assert.deepEqual([original, extra], [a, c])
  assert.equal(copy.title, 'stale')
  assert.equal(copy.recovered, a.id)
  assert.deepEqual(
    combineBenches(combined, { list: [{ ...a, title: 'stale' }], removed: [] }),
    combined,
  )
  assert.equal(benches.safeParse({ list: [a, a], removed: [] }).success, false)
})
test('two new articles, two quotes one upstream, independent witness, stale source is suspended', () => {
  let p = createProject('research', '谁能使用实验室？')
  const { added, pins } = addTexts(
    p,
    [
      { id: '', name: '甲', text: '周报称可以使用。' },
      { id: '', name: '乙', text: '摘自周报。技术员见到学生到场。' },
    ],
    [],
  )
  p = {
    ...p,
    sources: pins,
    excerpt: { ...emptyClip(), left: pins[0], right: pins[1], family: '周报' },
  }
  p = { ...p, ...collectPair(p, added) }
  assert.equal(p.rounds.length, 2)
  assert.equal(sourceGroups(p, added).length, 1)
  assert.equal(cited(added, pins[0]), '周报称可以使用。')
  assert.throws(() =>
    collectPair({ ...p, excerpt: { ...emptyClip(), left: pins[0], family: '再次' } }, added),
  )
  p.excerpt = { left: anchor(added[1], 1), right: null, family: '小方', kind: '单独采访' }
  p = { ...p, ...collectPair(p, added) }
  assert.equal(sourceGroups(p, added).length, 2)
  assert.equal(cited(added, focusOf(p).ref), '技术员见到学生到场。')
  const locked = added.map((e) => ({ ...e, local: true }))
  assert.ok(sourceGroups(p, locked).every((g) => g.uncertain))
  assert.equal(cited(locked, focusOf(p).ref), undefined)
  assert.throws(() =>
    collectPair({ ...p, excerpt: { ...emptyClip(), left: pins[1], family: '答案' } }, locked),
  )
  assert.throws(() => addTexts(p, [{ id: locked[0].id }], locked))
  assert.throws(() => addTexts(p, [{ id: '', text: added[0].text, name: '重复' }], added))
})
test('correction traces a scheduled mistake back to its owner across a later retry and preserves other causes', () => {
  const r = initial('叶片数', { kind: 'cloze', text: '样方为29片', term: '29', favorite: true })
  const answer = (e, s) => submit(e, { ...begin(e, false), response: s })
  const x = answer(r, '31')
  const y = answer(x, '29')
  y.due.manual = y.due.wrong
  y.due.star = y.due.wrong
  const fix = previewCorrection(y, '31', '复核相册')
  assert.equal(fix.wrongFor, undefined)
  assert.equal(fix.due.wrong, '')
  assert.ok(fix.due.manual && fix.due.star && fix.favorite && fix.verify)
  assert.deepEqual(
    fix.revisions[0].affected.map((x) => [x.from, x.to]),
    [
      ['retry', 'pass'],
      ['pass', 'retry'],
    ],
  )
  assert.equal(fix.revisions[0].previous.wrong, x.due.wrong)
  assert.equal(fix.attempts[0].response, '31')
  const other = previewCorrection(answer(x, '40'), '31', '有另一处错误')
  assert.ok(other.due.wrong)
  const disputed = { ...x, attempts: x.attempts.map((a) => ({ ...a, dispute: '待核对' })) }
  assert.ok(previewCorrection(disputed, '31', '待核对').due.wrong)
})

test('signed half ties, large rates and accumulators with small individual inputs', () => {
  const neg = chart(['6', '32', '31'])
  assert.equal(assess({ ...neg, raw: '-3.13', chosen: 'month' }).feedback, 'clear')
  const big = chart(['1', '0.001', '1000000'])
  assert.equal(assess({ ...big, raw: '99999999900', chosen: 'month' }).feedback, 'clear')
  assert.equal(compareSheet({ ...trace('1000000,1000000'), worksheet: '1000000,2000000' }).at, 0)
})
