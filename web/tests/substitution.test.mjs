import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import {
  blankInk,
  handPaper,
  identify,
  ink,
  inspectStep,
  markStep,
  pairKey,
  transcribe,
} from '../src/ink.ts'
import { inspectBounds } from '../src/substitution.ts'

const first = 'u=2x+1，x:0→2',
  current = 'u:0→2'
test('an explicit endpoint mismatch gets one next step, no replacement or complete grade', () => {
  const clue = inspectBounds(first, current)
  assert.equal(clue.title, '换元后沿用了原上下限')
  assert.equal(clue.mismatch, true)
  assert.equal(clue.canRevert, true)
  assert.match(clue.detail, /原下限 x = 0/)
  assert.ok(!clue.detail.includes('u = 1') && !clue.detail.includes('5'))
  assert.equal(inspectBounds(first, 'u:1→5').title, '换元上下限相符')
  assert.match(inspectBounds(first, 'u:1→2').detail, /原上限 x = 2/)
  assert.equal(inspectBounds(first, 'u:5→1').title, '先核对两端的顺序')
  assert.equal(inspectBounds(first, 'x:0→2').mismatch, false)
  assert.equal(inspectBounds(first, 't:0→2').paired, true)
  assert.equal(inspectBounds(first, 't:0→2').mismatch, false)
})

test('only a stated switch back permits original x endpoints, a question does not silence a warning', () => {
  for (const q of ['我打算换回原变量再代入', '先换回 x。']) {
    assert.equal(inspectBounds(first, current, q).title, '换回原变量再代入')
    assert.equal(inspectBounds(first, q).mismatch, false)
  }
  for (const q of [
    '我打算换回原变量再代入？',
    '我不换回原变量再代入',
    '为什么不换回x',
    '请判断对错',
  ])
    assert.equal(inspectBounds(first, current, q).mismatch, true)
  assert.equal(inspectBounds(first, '换回x，x:0→2').title, '换回原变量再代入')
  assert.equal(inspectBounds(first, '换回x，x:0→3').mismatch, true)
  assert.equal(inspectBounds(first, current, '', true).canRevert, true)
})

test('signed scale, explicit order, squares, integer limits and non-invertibility', () => {
  for (const [a, b] of [
    ['t=-3*x+4，x从-1到2', 't:7→-2'],
    ['u=−x，x:2→-1', 'u:-2→1'],
    ['t＝3×x²＋1，x：-2→0', 't:13->1'],
    ['u=x^2-1, x:0->3', 'u: -1 → 8'],
    ['u=x，x:1→2', 'u:1→2'],
    ['u=999x²+999，x:0→999', 'u:999→997003998'],
  ])
    assert.equal(inspectBounds(a, b).title, '换元上下限相符', a)
  assert.equal(inspectBounds('u=x²，x:-2→2', 'u:4→4').title, '先核对单调区间')
  for (const a of [
    'u=0x，x:1→2',
    'u=2x+1，x:0→1200',
    'u=x/2，x:1→2',
    'u=x^3，x:1→2',
    'u=1 2x，x:1→2',
    'u=console.log(x),x:1→2',
    'u=2x，x:1.5→2',
  ]) {
    assert.ok(!inspectBounds(a, current)?.mismatch)
    assert.notEqual(inspectBounds(a, current)?.title, '换元上下限相符')
  }
  assert.equal(inspectBounds('x+1', 'x+2'), undefined)
  assert.equal(inspectBounds(first, '3x=4'), undefined)
})

function pad() {
  const step = (p, y, text) =>
    markStep(identify(p, { x: 22, y, w: 820, h: 120 }), { text, checked: true, tag: '推导' })
  return step(step(blankInk(), 35, first), 245, current)
}
const check = (p) => inspectStep(p, p.steps[1])
test('only a confirmed adjacent pair on this page is checked and original work survives correction', () => {
  const book = pad()
  assert.equal(check(book), undefined)
  const live = { ...book, mode: '边写边查' }
  assert.equal(check(live).mismatch, true)
  assert.equal(check({ ...live, paused: true }), undefined)
  const [a, b] = book.steps
  for (const bad of [
    { ...a, checked: false },
    { ...a, locked: true },
    { ...a, page: 1 },
    { ...a, tag: '分录' },
    { ...a, box: { ...a.box, h: 225 } },
  ]) {
    const res = check({ ...live, steps: [bad, b] })
    assert.ok(!res?.mismatch && !res?.paired)
  }
  const exam = { ...book, mode: '独立训练' }
  assert.equal(check(exam), undefined)
  const before = handPaper(exam)
  assert.equal(check(before).mismatch, true)
  const after = markStep(transcribe(handPaper(before), 'u:1→5'), { checked: true })
  const re = ink.parse(handPaper(after))
  assert.deepEqual(
    re.steps[1].submissions.map((s) => s.text),
    [current, 'u:1→5'],
  )
  assert.equal(re.steps[0].text, first)
  assert.equal(check(re).title, '换元上下限相符')
  const decline = markStep(live, { ignored: pairKey(live, b) })
  assert.equal(check(decline).title, '换回原变量再代入')
  const changed = markStep(transcribe({ ...decline, selected: a.id }, 'u=-x+1,x:0→2'), {
    checked: true,
  })
  assert.equal(check(changed).mismatch, true)
})
