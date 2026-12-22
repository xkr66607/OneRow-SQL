import test from 'node:test'
import assert from 'node:assert/strict'
import {
  beginExperiment,
  calculate,
  difference,
  experiment,
  inferInput,
  methods,
  polynomial,
  replay,
  runExperiment,
} from '../src/experiments.ts'
import { sheetFor } from '../src/traces.ts'
import { fresh } from '../src/model.ts'
import { project } from '../src/replica.ts'

const curve = (expr, a = '-2', b = '2', t = '1') =>
  calculate({ method: 'curve', fields: [expr, a, b, t] })
test('integral keeps orientation, geometric area splits at every sign change, tangent is local', () => {
  assert.equal(curve('x² − 1').summary, '定积分 1.333333 · 几何面积 4 · 斜率 2')
  assert.equal(curve('x² − 1', '2', '-2', '0').summary, '定积分 -1.333333 · 几何面积 4 · 斜率 0')
  assert.equal(curve('f(x)=x^3-x').summary, '定积分 0 · 几何面积 5 · 斜率 2')
  assert.equal(curve('−9', '1', '-2').summary, '定积分 27 · 几何面积 27 · 斜率 0')
  assert.equal(curve('x^4-2x²+1', '1', '1').summary, '定积分 0 · 几何面积 0 · 斜率 0')
  assert.deepEqual(polynomial('y=−0.5x^6 + 2*x + x − 1'), [-1, 3, 0, 0, 0, 0, -0.5])
})
test('malformed or ambiguous expressions require manual checking, never evaluate code', () => {
  for (const s of [
    'x**2',
    'sin(x)',
    '3++x',
    'x/2',
    '1 2x',
    '2*x^7',
    'x^2+',
    'Math.random()',
    '3)(',
    'x.2',
    'x^20',
    '1/0',
    '0xFF',
    'x+-1',
    'x^(-1)',
  ])
    assert.throws(() => polynomial(s), s)
  assert.deepEqual(inferInput('设 y= x²−1 在 [−2, 2] 上积分。').fields, ['x^2-1', '-2', '2', ''])
  assert.equal(inferInput('y=x/(1−x)，分母不能为零。'), null)
  assert.equal(inferInput('若 y=x^2+sin(x) 在 [0,1] 上有界。'), null)
  assert.deepEqual(inferInput('小车向左走 3.5 米，然后向右移动 7 米。').fields, ['-3.5', '7'])
  assert.throws(() => curve('x', '35'))
})
test('composition order depends on the input vector, zero or a singular map needs qualification', () => {
  const matrix = (a, b, x, y) => calculate({ method: 'matrix', fields: [a, b, x, y] })
  assert.equal(matrix('1 1 0 1', '2,0,0,1', '1', '2').summary, 'BAp (6, 2) · ABp (4, 2)')
  assert.match(matrix('1 1 0 1', '2,0,0,1', '1', '0').caution, /不能据此/)
  assert.match(matrix('1 2 2 4', '0 1 1 0', '-2', '1').steps[2], /退化/)
  assert.throws(() => matrix('1,1,,2', '0 1 1 0', '0', '0'))
})
test('voltage column separate from the model, known amplitude, Nyquist bin and alias boundary', () => {
  const rc = (v, rate = '1600', r = '1') =>
    calculate({ method: 'circuit', fields: [r, '1', '100', rate, v] })
  const model = rc('')
  const test = rc('0 1 0 -1 0 1 0 -1')
  assert.equal(model.summary, test.summary)
  assert.notEqual(model.summary, rc('', '1600', '2').summary)
  assert.match(test.steps[3], /400 Hz，幅值约 1 V/)
  assert.equal(test.spectrum.length, 2)
  assert.equal(rc('1 -1 1 -1 1 -1 1 -1').spectrum[1].dots.at(-1)[1], 1)
  assert.match(rc('2 2 2 2 2 2 2 2').steps.at(-1), /没有明显/)
  for (const v of ['0,0,1', '0,0,1,,,2,2,1,2', 'V,1,2,3,4,5,6,7,8']) assert.throws(() => rc(v))
  assert.throws(() => rc('', '200'))
})
test('change a single condition, preserve reproduction status, no remembered inputs in unrelated rounds', () => {
  const w = beginExperiment('motion')
  w.input.fields = ['4', '-6']
  assert.throws(() => runExperiment(w))
  const a = runExperiment({ ...w, prediction: '向左' }, 100)
  assert.equal(a.prediction, '')
  assert.throws(() => runExperiment({ ...a, prediction: '又来一次' }))
  const b = runExperiment(
    { ...a, input: { method: 'motion', fields: ['4', '6'] }, prediction: '向右' },
    101,
  )
  assert.equal(replay(b.history[0]).summary, '位移 -2 m · 路程 10 m')
  assert.equal(replay(b.history[1]).summary, '位移 10 m · 路程 10 m')
  assert.match(difference(a.input, b.input), /只改了 第二段/)
  assert.equal(replay({ ...a.history[0], summary: '旧版' }), null)
  assert.deepEqual(experiment.parse(b), b)
  assert.equal(methods.motion.fields.length, 2)
})
test('question-linked experiments stay out of sync', () => {
  const row = sheetFor(
    beginExperiment('curve', { id: 'abc', version: 1, revision: 2, guide: 's', segment: 0 }),
  )
  const d = fresh()
  d.benches.list = [row]
  const key = 'b/benches/' + row.id
  const out = project(d)
  assert.ok(!out.rows.has(key))
  assert.ok(out.privateIds.has(key))
})

test('independent rational polynomials, composed matrices, complex impedance and distance', async () => {
  const {readFileSync} = await import('node:fs')
  const cases=JSON.parse(readFileSync(new URL('../../core/src/test/resources/experiment-reference.json',import.meta.url),'utf8'))
  assert.equal(cases.length,180)
  for(const [name,fields,expected] of cases) {
    const output=calculate({method:name.toLowerCase(),fields})
    const values=output.summary.match(/-?\d+(?:\.\d+)?(?:e[+-]?\d+)?/gi).map(Number)
    assert.equal(values.length,expected.length)
    expected.forEach((v,i)=>assert.ok(Math.abs(values[i]-v)<=Math.max(1e-9,Math.abs(v)*1e-6),JSON.stringify([name,fields,expected,values])))
  }
})
