import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  blankInk,
  retain,
  eraseLast,
  point,
  addPath,
  visible,
  rowFrame,
  changePage,
  overlaps,
  markStep,
  transcribe,
  identify,
  ink,
  inspectStep,
  writeFact,
  stepNotes,
  sequence,
} from '../src/ink.ts'
import { fresh, initial, stateSchema } from '../src/model.ts'
import { pack, unpack } from '../src/backup.ts'
function step(a, n, value) {
  a = identify(a, rowFrame(n))
  return markStep(transcribe(a, value), { tag: '推导', checked: true })
}
test('only post-consent paths replay, undo excludes erased, revocation purges, paused cannot change paper', () => {
  let a = addPath(blankInk(), '墨色', [point(3, 14)])
  a = retain(a, true)
  a = addPath(a, '朱红', [point(300, 9), point(400, 8)])
  assert.equal(visible(a, 1).length, 1)
  a = eraseLast(a)
  assert.deepEqual(
    [visible(a, 0).length, visible(a, 1).length, visible(a, 2).length, visible(a).length],
    [0, 1, 0, 1],
  )
  assert.equal(a.strokes.length, 2)
  const clear = retain(a, false)
  assert.equal(clear.strokes.length, 1)
  assert.equal(visible(clear, 1).length, 0)
  assert.throws(() => addPath({ ...a, paused: true }, '墨色', [24]))
  assert.throws(() => identify(a, { x: 3, y: 3, w: 0, h: 0 }))
  assert.throws(() => ink.parse({ ...a, history: false }))
})
test('a corrected expression affects its neighbor immediately, uncertainty never shows a numeric result, self-test waits for submission', () => {
  let a = step(step(blankInk(), 0, '(x+1)^2'), 1, 'x^2+1')
  const [f, t] = a.steps
  assert.equal(inspectStep(a, t), undefined)
  a = { ...a, mode: '独立训练' }
  assert.equal(inspectStep(a, t), undefined)
  assert.match(inspectStep({ ...a, handed: true }, t).detail, /x = 1/)
  a = markStep({ ...a, mode: '边写边查', selected: f.id }, { locked: true })
  assert.equal(inspectStep(a, t).title, '先核对上一步')
  a = markStep(transcribe(a, 'x^2+1'), { locked: false, checked: true })
  assert.equal(a.steps[0].prior[0].text, '(x+1)^2')
  assert.equal(inspectStep(a, t).title, '本次试算未见差异')
  a = addPath(a, '墨色', [point(200, 110)])
  assert.equal(inspectStep(a, t).title, '先核对上一步')
  assert.equal(overlaps(a, { x: 150, y: 100, w: 200, h: 230 }).length, 2)
  assert.equal(sequence(a).length, 2)
})
test('different pages keep independent marks, observation and hypothesis separate by topic in encrypted backup', async () => {
  let a = step(blankInk(), 0, 'x+1')
  a = markStep(identify(changePage(a, 1), rowFrame(1)), {
    tag: '现场观察',
    object: '桥梁',
    lens: '结构受力',
  })
  a = writeFact(writeFact(a, 'fact', '三座桥墩'), 'guess', '或为连续梁')
  a = markStep(a, { lens: '建筑史' })
  assert.equal(stepNotes(a.steps[1]).note.fact, '')
  a = writeFact(a, 'fact', '旧铭牌')
  const v = { ...fresh(), entries: [initial('观察', { ink: a, local: true })] }
  const saved = stateSchema.parse(v)
  const key = 'example-private-' + crypto.randomUUID()
  const archive = await unpack(await pack(saved, key), key)
  const b = archive.library.entries[0].ink
  assert.equal(stepNotes(b.steps[1]).note.fact, '旧铭牌')
  assert.equal(stepNotes({ ...b.steps[1], lens: '结构受力' }).note.guess, '或为连续梁')
  assert.equal(changePage(b, 0).selected, b.steps[0].id)
})
