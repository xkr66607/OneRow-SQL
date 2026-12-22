import assert from 'node:assert/strict'
import test from 'node:test'
import { checkWord, terms, recallRepeats } from '../src/retrieval.ts'

test('separate first recall on a later date from same-day corrections on each cue', () => {
  const at = (date, index = 0, help = false) => ({
    at: new Date(2026, 4, 7 + date, 12).getTime(),
    index,
    right: true,
    help,
  })
  const log = [at(3), at(3), at(2, 1), at(1, 0, true), at(0), at(0, 0, true)]
  assert.equal(recallRepeats({ log }), '未用提示写对的记录中，同日重答 2 次，跨日首答 1 次。')
  assert.equal(recallRepeats({ log: [at(0), at(1)] }), '')
})
import { calculate } from '../src/experiments.ts'
import { labNumber } from '../src/lab-check.ts'

function match(expected, typed) {
  const r = {
    cues: [{ begin: 2, end: expected.length + 2, due: '' }],
    log: [],
    active: 0,
    typed,
    hint: false,
    mode: 'cloze',
    revealed: false,
  }
  return checkWord('填 ' + expected + '。', r).log[0].right
}
test('recall keeps notation, accepts keyboard equivalents and still accepts ordinary words', () => {
  for (const [source, typed] of [
    ['x²', 'x^2'],
    ['x₂', 'x_2'],
    ['v⁻¹', 'v^(-1)'],
    ['n−1', 'n-1'],
    ['H₂O', 'H_2O'],
    ['VALUE', 'ｖａｌｕｅ'],
    ['x²³', 'x^(23)'],
    ['X^4', 'Ｘ＾４'],
  ]) {
    assert.equal(match(source, typed), true, source)
    assert.equal(match(typed, source), true, typed)
  }
  for (const [source, typed] of [
    ['x²', 'x2'],
    ['x²', 'x₂'],
    ['x₂', 'x2'],
    ['23', '2³'],
    ['H₂O', 'H2O'],
    ['X²', 'x^2'],
    ['x²3', 'x²³'],
    ['H₂O', 'h_2o'],
    ['tⁿ', 'tn'],
  ]) {
    assert.equal(match(source, typed), false, source)
  }
})
test('the first recall suggestion keeps a complete exponent from the selected sentence', () => {
  const source = '① 考察 Σₙ₌₁^∞(−1)^(n−1)/√n。'
  const options = terms(source).map((t) => source.slice(t.begin, t.end))
  assert.deepEqual(options.slice(0, 3), ['n−1', '(−1)^(n−1)', '√n'])
  for (const bit of ['Σₙ', '1', '考察', 'n']) assert.ok(!options.includes(bit))
})
test('typed scalar inputs refuse decorated digits before converting width or sign', () => {
  const curve = (x, b) => calculate({ method: 'curve', fields: [x, '０', b, '１'] })
  for (const s of ['2²', '2₂', '2①', '²', '₁', '⑪', '1/2³', '³/₂']) {
    assert.equal(labNumber(s), null, s)
    assert.throws(() => curve('x', s))
  }
  assert.equal(labNumber('−１ ／ ２'), -0.5)
  assert.equal(curve('x²', '３').summary, curve('x^2', '3').summary)
  assert.throws(() => curve('x₂', '3'))
})
