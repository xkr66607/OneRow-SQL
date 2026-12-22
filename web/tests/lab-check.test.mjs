import assert from 'node:assert/strict'
import test from 'node:test'
import { beginExperiment, methods, runExperiment, experiment } from '../src/experiments.ts'
import {
  pendingLab,
  labMark,
  labTask,
  labNumber,
  submitLab,
  scheduleLab,
  dueLab,
} from '../src/lab-check.ts'
const today = '2028-02-28',
  tomorrow = '2028-02-29'
function setup(method, fields = methods[method].samples) {
  const w = runExperiment(
    { ...beginExperiment(method), input: { method, fields }, prediction: '看方向' },
    1,
  )
  return { ...w, history: [{ ...w.history[0], check: scheduleLab(w, 0, today) }] }
}
function answer(w, first, second, helped = false, opened = tomorrow) {
  w.history[0].check = { ...w.history[0].check, opened, first, second, helped, why: '分两段核算' }
  const copy = experiment.parse(JSON.parse(JSON.stringify(w)))
  w.history[0].check = submitLab(copy, 0, tomorrow)
  return labMark(w, 0)
}
test('four new conditions, no recording reused, typed fraction, saved and rechecked', () => {
  for (const [method, fields, a, b] of [
    ['motion', undefined, '−１', '9'],
    ['curve', ['x', '-1', '2', '0'], '8/2', '5'],
    ['matrix', undefined, '8', '6'],
    ['circuit', ['1', '1', '100', '1600', '0 1 0 1 0 1 0 1'], '79.577', '0.62268'],
  ]) {
    const w = setup(method, fields)
    assert.equal(pendingLab(w, today), -1)
    assert.equal(pendingLab(w, tomorrow), 0)
    assert.equal(dueLab(w.history[0].check), tomorrow)
    assert.equal(w.history[0].check.snapshot, undefined)
    const task = labTask(w.history[0])
    if (method === 'circuit') assert.equal(task.fields[4], '')
    assert.equal(answer(w, a, b).independent, true)
    assert.equal(pendingLab(w, tomorrow), -1)
    assert.equal(labMark(experiment.parse(JSON.parse(JSON.stringify(w))), 0).independent, true)
    assert.throws(() => submitLab(w, 0, tomorrow))
    w.history[0].check.snapshot = 'changed'
    assert.equal(labMark(w, 0), null)
  }
})
test('same-day exposure, help, wrong value and previously calculated equivalent are separate', () => {
  const wrong = answer(setup('motion'), '-1', '10')
  assert.deepEqual(wrong.matches, [true, false])
  assert.equal(wrong.independent, false)
  assert.equal(answer(setup('motion'), '-1', '9', true).independent, false)
  assert.equal(answer(setup('motion'), '-1', '9', false, today).independent, false)
  const seen = (w) =>
    runExperiment(
      { ...w, input: { method: 'motion', fields: ['04.00', '-5.0'] }, prediction: '重算' },
      2,
    )
  assert.equal(answer(seen(setup('motion')), '-1', '9').independent, false)
  const honest = setup('motion')
  answer(honest, '-1', '9')
  assert.equal(labMark(seen(honest), 0).independent, true)
})
test('invalid answers, missing self-report, changed formula, constant output', () => {
  const w = setup('motion')
  for (const s of ['', 'Infinity', '0x10', '1e999', 'NaN', '1/0', '1/', '1/2/3', '1,2', '+', '--2'])
    assert.equal(labNumber(s), null)
  assert.equal(labNumber('−１ / ２'), -0.5)
  w.history[0].check = {
    ...w.history[0].check,
    opened: tomorrow,
    first: '-1',
    second: '9',
    why: 'test',
  }
  assert.throws(() => submitLab(w, 0, tomorrow))
  w.history[0].check.helped = false
  assert.throws(() => submitLab(w, 0, today))
  w.history[0].summary = 'edited'
  assert.equal(labTask(w.history[0]), null)
  assert.throws(() => setup('curve', ['0', '-1', '1', '0']))
  assert.throws(() => setup('matrix', ['0 0 0 0', '1 0 0 1', '1', '3']))
})
