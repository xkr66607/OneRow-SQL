import { test } from 'node:test'
import { strict as a } from 'node:assert'
import {
  sections,
  emptyMeta,
  addEdition,
  newVolume,
  suggest,
  mark,
  blankMark,
  mapTo,
  goTo,
  descend,
  atLine,
  original,
  associated,
  word,
  suggestTerms,
  checkEdition,
  uniqueExamples,
  locator,
  exportMargins,
  blankVolumes,
  joinVolumes,
  putVolume,
  removeVolume,
  glossary,
  volumes,
} from '../src/edition.ts'
import fixture from './volume-exercise.json' with { type: 'json' }
const parse = (text, label) => sections(text, { ...emptyMeta(), label, offset: -1 })
const one = parse(fixture.before, '初稿')
const two = parse(fixture.after, '修订')
const first = newVolume('模型训练', '数学', one)
const spot = { v: 0, i: 2 }
const checked = {
  ...blankMark(spot),
  note: '为什么这一步必须缩短？',
  translation: '先描述迭代方向。',
  terms: ['gradient'],
}
const b = addEdition(mark(goTo(first, spot), checked), two)
test('precise sentence and nested prerequisite trail survive reload', () => {
  for (const card of glossary) for (const dep of card.prior) a.ok(word(dep))
  a.equal(glossary.length, new Set(glossary.map((c) => c.id)).size)
  a.equal(suggestTerms(atLine(b).t)[0].id, 'gradient')
  const top = ['gradient', 'slope', 'function'].reduce(descend, b)
  const saved = volumes.parse(putVolume(blankVolumes(), top)).list[0]
  a.deepEqual(saved.trail, top.trail)
  a.equal(atLine(saved).t, fixture.target)
  a.ok(locator(saved).includes('文件页 2 / 书页 1'))
  a.equal(original(saved).note, checked.note)
  a.throws(() => descend(top, 'function'))
})
test('chapter split is a proposal, never substitutes another edition, reversible one-to-two link', () => {
  a.equal(associated(b, { v: 1, i: 1 }).length, 0)
  const result = suggest(b, spot, 1)
  const picks = [1, 3]
  a.ok(picks.every((i) => result.some((x) => x.i === i)))
  const linked = mapTo(b, checked.id, 1, picks)
  for (const i of picks) a.equal(associated(linked, { v: 1, i })[0].id, checked.id)
  a.deepEqual(original(mapTo(linked, checked.id, 1, [])).to, [])
  a.equal(original(linked, { v: 1, i: 1 }), undefined)
  a.throws(() => mapTo(linked, checked.id, 1, [1, 2, 3]))
  a.throws(() => mapTo(linked, checked.id, 0, [0]))
  a.equal(original(linked).translation, checked.translation)
  a.throws(() => addEdition(b, two))
})
test('a missing minus, inequality, exponent or case is not an exact quote', () => {
  for (const text of ['f(x) = +2x²', 'f(x) ≠ -2x²', 'f(x) = -2x2', 'F(x) = -2x²']) {
    const b = addEdition(newVolume('符号', '', parse('f(x) = -2x²', '甲')), parse(text, '乙'))
    a.ok(!suggest(b, b.now, 1).some((x) => x.reason === '同句'))
  }
  const group = checkEdition(two)
  a.deepEqual(group.gaps, [2])
  a.equal(group.repeats.length, 1)
  a.equal(group.marks.length, 1)
  a.equal(uniqueExamples(two, one).length, 1)
})
test('normal export excludes raw lines, locked book refuses, deleted local book not reintroduced by backup', () => {
  a.throws(() => exportMargins(b, false))
  const publicBook = { ...b, lock: false }
  a.ok(!exportMargins(publicBook, false).includes(fixture.target))
  a.ok(exportMargins(publicBook, true).includes(fixture.target))
  const db = putVolume(blankVolumes(), publicBook)
  a.equal(joinVolumes(blankVolumes(), db).list[0].lock, true)
  a.equal(joinVolumes(removeVolume(db, b.id), db).list.length, 0)
})
test('more than 10000 sentences and a surrogate pair at the forced split stay bounded', () => {
  const body =
    '甲'.repeat(319) +
    '🎞 末句。\n' +
    Array.from({ length: 12000 }, (_, i) => '观测 ' + i + ' 适合本章。').join('\n')
  const parsed = parse(body, '甲')
  a.equal(parsed.lines.length, 12002)
  a.ok(parsed.lines.every((s) => s.t.length <= 320 && s.t.isWellFormed()))
  a.throws(() => parse('a'.repeat(800001), '乙'))
})
