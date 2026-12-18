// Run with Node 22+. The expected choices were checked during Beta 3 editing.
// They catch accidental changes to the bank. This is not external academic review.
import { strict as assert } from 'node:assert'
import { readFileSync } from 'node:fs'
const read = (n) => JSON.parse(readFileSync(new URL('../' + n, import.meta.url), 'utf8'))
const answers = {
  lin1: ['01212112121', '02'],
  lin2: ['10012021010', '10'],
  lin3: ['12210200200', '12'],
  lin4: ['21201000211', '10'],
  lin5: ['01002120211', '21'],
  lin6: ['00212101220', '02'],
  lin7: ['10101210200', '12'],
  cal1: ['10102', '12'],
  cal2: ['22100', '01'],
  phy1: ['00102', '20'],
  phy2: ['21220', '21'],
  soc1: ['12110', '01'],
  soc2: ['20011', '20'],
  os1: ['10101', '10'],
  os2: ['01112', '21'],
}
const nonempty = (...values) =>
  values.forEach((s) => assert(typeof s === 'string' && s.trim(), JSON.stringify(values[0])))
function check(q) {
  nonempty(q.prompt, q.why, ...q.options)
  assert.equal(q.options.length, 3)
  assert.equal(new Set(q.options).size, 3)
  assert(Number.isInteger(q.answer) && !!q.options[q.answer], q.prompt)
}
const paths = read('activities/paths.json')
for (const [name, p] of Object.entries(paths)) {
  assert.equal(p.cards.length, 3)
  assert.equal(new Set(p.cards.map((row) => row[0])).size, 3)
  for (const row of p.cards) {
    assert.equal(row.length, 3)
    nonempty(...row)
  }
  nonempty(p.scenario, p.title, p.why)
  assert(p.cards[p.target], name)
}
const topics = new Set(),
  ids = new Set(),
  prompts = new Set()
let proofs = 0,
  examples = 0
for (const id of ['linear', 'calculus', 'physics', 'policy', 'systems']) {
  const file = read('courses/' + id + '.json')
  assert.equal(file.id, id)
  nonempty(file.name, file.pre, file.intro, file.level, file.scope, file.edition)
  assert.match(file.checked, /^20\d\d-\d\d-\d\d$/)
  assert(file.sources.length >= 2)
  for (const s of file.sources) {
    nonempty(s.title)
    assert.equal(new URL(s.url).protocol, 'https:')
  }
  assert.equal(file.lessons.length, id === 'linear' ? 7 : 2)
  for (const t of file.lessons) {
    assert(!topics.has(t.id))
    topics.add(t.id)
    assert(t.minutes > 0 && t.steps.length >= 3 && t.examples.length >= 2 && t.aliases.length >= 1)
    nonempty(t.title, t.objective, t.guide, t.trap, ...t.steps, ...t.examples, ...t.aliases)
    examples += t.examples.length
    assert.deepEqual(
      ['basic', 'mixed', 'transfer'].map((k) => t.questions.filter((x) => x.type === k).length),
      id === 'linear' ? [6, 3, 2] : [2, 1, 2],
    )
    for (const [n, q] of t.questions.entries()) {
      check(q)
      assert.equal(q.id, t.id + '-' + (n + 1))
      nonempty(q.hint)
      assert(!ids.has(q.id) && !prompts.has(q.prompt), q.id)
      ids.add(q.id)
      prompts.add(q.prompt)
      assert.equal(q.type === 'transfer', !!q.basis)
      if (q.basis) {
        check(q.basis)
        assert(!prompts.has(q.basis.prompt))
        prompts.add(q.basis.prompt)
        proofs++
      }
    }
    assert.deepEqual(
      [
        t.questions.map((x) => x.answer).join(''),
        t.questions
          .filter((x) => x.basis)
          .map((x) => x.basis.answer)
          .join(''),
      ],
      answers[t.id],
      t.id + ' key has changed',
    )
  }
}
assert.equal(topics.size, 15)
assert.equal(ids.size, 117)
assert.equal(proofs, 30)
assert.equal(examples, 30)
console.log(
  'Course check passed: 5 subjects, ' +
    topics.size +
    ' lessons, ' +
    examples +
    ' examples, ' +
    ids.size +
    ' questions, ' +
    proofs +
    ' reasoning checks and ' +
    Object.keys(paths).length +
    ' memory sets.',
)
