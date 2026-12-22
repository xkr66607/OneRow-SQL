import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import {
  demoProgram,
  parseLoop,
  predictions,
  compareLoops,
  programSheet,
  diagnosis,
  checkPrediction,
} from '../src/loop-program.ts'
import { fresh } from '../src/model.ts'
import { sheetFor, trace } from '../src/traces.ts'
import { project } from '../src/replica.ts'

const program = (iter, op = '+=') =>
  [
    'rain = [1, -2, 4, 3]',
    'n = -1',
    'for i in ' + iter + ':',
    '    n ' + op + ' ' + (iter === 'rain' ? 'i' : 'rain[i]'),
    'print(n)',
  ].join('\n')

test('recognize own names, first incorrect prediction, and the exclusive range end', () => {
  const x = parseLoop(demoProgram)
  assert.deepEqual(
    x.frames.map((r) => [r.index, r.before, r.after]),
    [
      [1, 20, 24],
      [2, 24, 31],
    ],
  )
  assert.match(diagnosis(x, predictions('24， 30', 2)), /第 2 轮开始不同/)
  assert.match(diagnosis(x, [31]), /最终值与预测相符/)
  const y = parseLoop(demoProgram.replace('(1, 3)', '(1, 4)'))
  assert.match(compareLoops(x, y), /改变了终点。最终值 31 → 34。从第 3 轮起不同/)
  assert.throws(() => predictions('31 33 34', 2))
})

test('negative indexing, descending range, length, empty range and assignment are distinct', () => {
  const x = parseLoop(program('range(-1, -5, -1)'))
  assert.deepEqual(
    x.frames.map((r) => r.after),
    [2, 6, 4, 5],
  )
  assert.equal(x.frames[0].variable, -1)
  assert.equal(x.frames[0].index, 3)
  assert.equal(parseLoop(program('range(len(rain))')).output, 5)
  assert.equal(parseLoop(program('range(7,4)')).output, -1)
  assert.equal(parseLoop(program('rain', '-=')).output, -7)
  assert.equal(parseLoop(program('rain', '=')).output, 3)
  assert.throws(() => parseLoop(program('range(2,9)')), /第 3 轮.*i = 4/)
})

test('never interpret unsupported calls, expressions, ambiguous names or excessive workloads', () => {
  for (const code of [
    'range(0,2,0)',
    'range(900000)',
    'range(0,001)',
    'range(-8,1)',
    'range(count)',
    'range(0,2,3,4)',
    'range(len(n))',
    'range(1+1)',
    'set(rain)',
  ])
    assert.throws(() => parseLoop(program(code)))
  for (const code of [
    demoProgram.replace('daily', 'range'),
    demoProgram.replace('20', '0.5'),
    demoProgram.replace('pos', 'current'),
    demoProgram.replace('pos', 'λ'),
    demoProgram.replace('+=', '+=' + ' 7 +'),
    demoProgram.replace('    ', ''),
    demoProgram.replace('print(current)', 'print(daily)'),
    'import statistics\n' + demoProgram,
    demoProgram + '\nprint(2)',
    demoProgram + ' '.repeat(4096),
    demoProgram.replace('20', '1_0'),
  ])
    assert.throws(() => parseLoop(code))
})

test('history only accepts a valid source and prediction, never sent to automatic sync', () => {
  const run = { source: demoProgram, prediction: '31', at: 1, atTurn: 2, reflection: '独立草稿' }
  for (const extra of [
    { source: 'something()' },
    { atTurn: 3 },
    { prediction: '' },
    { prediction: '1 2 3' },
  ])
    assert.equal(programSheet.safeParse({ history: [{ ...run, ...extra }] }).success, false)
  const lib = fresh()
  const personal = sheetFor({ ...trace(), program: programSheet.parse({ history: [run] }) })
  const other = sheetFor(trace())
  lib.benches.list.push(personal, other)
  const { rows, privateIds } = project(lib)
  assert.ok(privateIds.has('b/benches/' + personal.id))
  assert.ok(rows.has('b/benches/' + other.id))
  assert.doesNotMatch(JSON.stringify([...rows.values()]), /daily|独立草稿/)
})

test('offer only single edits matching every supplied result, account for negative or unreachable bounds', () => {
  const tryIt = (s, ...guess) => checkPrediction(parseLoop(s), guess)
  const a = demoProgram
  assert.match(tryIt(a, 34), /终点从 3 改成 4/)
  assert.match(tryIt(a, 4, 7), /改成 =。/)
  assert.equal(tryIt(a, 24, 7), '')
  assert.equal(tryIt(a, 24, 31), '')
  assert.equal(tryIt(a, 29), '')
  assert.match(tryIt(a.replace('1, 3', '-1, -3, -1'), 36), /终点从 -3 改成 -4/)
  assert.equal(tryIt(a.replace('1, 3', '1, 6'), 56), '')
  assert.equal(tryIt(a.replace('1, 3', '1, 4, 2'), 35), '')
  assert.match(tryIt(a.replace('20', '8').replace('1, 3', '1, 2'), 4), /多种改法/)
})
