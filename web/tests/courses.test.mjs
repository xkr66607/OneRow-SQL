import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  catalog,
  topics,
  nearby,
  topicBy,
  topicOf,
  problem,
  scopeQuestion,
  drillFrom,
  countOf,
  searchLessons,
} from '../src/catalog.ts'
import { controls, counter, normalize, observe } from '../src/experiment.ts'
import {
  consult,
  emptyStudy,
  studySchema,
  join,
  combine,
  touch,
  practice,
  openSession,
  firstTry,
  paper,
  wrong,
  attach,
  revise,
  finish,
  independent,
  recalls,
  eraseBatch,
  reliable,
  compatible,
  expired,
} from '../src/study.ts'
import { fresh, initial, day, hint, stateSchema } from '../src/model.ts'
import { mergeArchive, pack, unpack } from '../src/backup.ts'
import { authorise, settle } from '../src/privacy.ts'
import { previewPhone, importPhone } from '../src/phone.ts'

const lesson = topics[0],
  linear = catalog[0]
const base = '2026-12-18',
  tomorrow = '2026-12-19'
const ids = linear.lessons.map((l) => l.id)
const study = emptyStudy()
function attempt(s = study, id = lesson.id, when = base, good = true, help = false, blind = false) {
  const x = practice(s, topicBy(id), blind)
  const q = problem(x.ids[0])
  x.answers[0] = good ? q.answer : (q.answer + 1) % 3
  if (blind) x.basis = q.basis.answer
  x.help[0] = help
  return finish(attach(s, x), x.id, when)
}
test('Beta 2.1 libraries start with no fabricated course or receipt', () => {
  const { study: s, blocked, receipts, ...old } = fresh()
  assert.deepEqual(stateSchema.parse(old), fresh())
  assert.equal(old.entries.length, 0)
})
test('search finds the expected subject, keeps the class scope unknown and does not use short ambiguity as a fact', () => {
  const prompt = '线程为什么还要独立的栈？'
  assert.equal(nearby(prompt).t.id, 'os1')
  assert.equal(nearby('方程组什么时候无解？').t.id, 'lin1')
  assert.equal(nearby('线代期中考不考特征值？').t.id, 'lin6')
  assert.equal(nearby('物理'), undefined)
  assert.ok(scopeQuestion('线代期中会考特征值吗？'))
  assert.match(hint(initial('期中考不考特征值？')), /无法确认/)
  assert.match(hint(initial(prompt)), /共享虚拟地址空间/)
  assert.equal(searchLessons('线性代数').length, 7)
  assert.ok(drillFrom(topicBy('os1')).prompt.includes(topicBy('os1').questions[2].prompt))
  assert.ok(searchLessons('学员甲的私密片段').length === 0)
})
test('15 experiments have bounded states and observable end points', () => {
  assert.equal(
    catalog.map(countOf).reduce((a, b) => a + b),
    117,
  )
  assert.equal(topics.length, 15)
  for (const t of topics) {
    const axes = controls[t.id]
    assert.ok(axes)
    for (const values of [[], axes.map((x) => x[1]), axes.map((x) => x[2]), [NaN, Infinity]]) {
      const result = observe(t.id, values)
      assert.ok(result.headline && result.text)
      assert.doesNotMatch(JSON.stringify(result), /NaN|undefined|Infinity/)
    }
    assert.deepEqual(normalize(t.id, [NaN, NaN]), normalize(t.id, []))
  }
  assert.match(observe('lin1', [1, 2]).headline, /无穷多/)
  assert.match(observe('lin1', [1, 3]).headline, /无解/)
  assert.match(observe('lin1', [2, 3]).text, /1, 1/)
  assert.match(observe('cal1', [0]).text, /无定义/)
  assert.equal(counter(6, false).shared, 1)
  assert.equal(counter(6, true).shared, 2)
  assert.match(observe('os1', [4]).text, /A 的 g 仍在/)
  assert.match(observe('phy1', [0.4, 0.4]).headline, /临界/)
})
test('reading, same-day changes, repeated questions and hints do not establish independent delayed success', () => {
  const start = touch(study, lesson, { step: 2, note: '没有作答' })
  assert.equal(recalls(start, tomorrow).length, 0)
  const a = attempt(start)
  const b = attempt(a, lesson.id, base, true, false, true)
  assert.equal(independent(b, lesson.id), undefined)
  assert.equal(recalls(b, base).length, 0)
  assert.equal(recalls(b, tomorrow)[0], lesson)
  const read = consult(a, ['lin1'], tomorrow)
  assert.equal(practice(read, lesson, true, tomorrow).help[0], true)
  const blind = practice(a, lesson, true, tomorrow)
  assert.equal(blind.help[0], false)
  const seen = consult(attach(a, blind), ['lin1'], tomorrow)
  assert.equal(seen.session.help[0], true)
  assert.throws(() => revise(seen, blind, { help: [false] }))
  const helped = attempt(a, lesson.id, tomorrow, true, true, true)
  assert.equal(independent(helped, lesson.id), undefined)
  const miss = attempt(a, lesson.id, tomorrow, false, false, true)
  assert.equal(independent(miss, lesson.id), undefined)
  const yes = attempt(a, lesson.id, tomorrow, true, false, true)
  assert.ok(independent(yes, lesson.id))
  assert.equal(recalls(yes, '2026-12-20').length, 0)
  const replay = { ...yes, records: [yes.records[0], { ...yes.records[0], day: base }] }
  assert.equal(independent(replay, lesson.id), undefined)
  const retired = join(a, 'linear', false)
  assert.equal(recalls(retired, tomorrow).length, 0)
  assert.equal(recalls(join(retired, 'linear', true), tomorrow).length, 1)
  assert.ok(retired.records.length === 1 && retired.journals[0].note)
})
test('independent A/B papers in every course, round robin coverage and transfer reservation', () => {
  for (const c of catalog) {
    const include = c.lessons.map((l) => l.id)
    for (const form of ['middle', 'final']) {
      const a = paper(study, c, form, include, 'A', 99),
        b = paper(study, c, form, include, 'B', 99)
      assert.ok(a.length && b.length)
      assert.ok(a.every((i) => !b.includes(i)))
      const pool = [...a, ...b]
      assert.ok(pool.every((id) => problem(id).type !== 'transfer'))
      assert.equal(new Set(pool).size, countOf(c) - 2 * c.lessons.length)
      assert.deepEqual(
        a.slice(0, include.length).map((i) => topicOf(i).id),
        include,
      )
    }
  }
  const selected = paper(study, linear, 'chapter', ['lin2', 'lin4'], 'B', 12)
  assert.ok(selected.length === 12 && selected.every((i) => /^lin[24]-/.test(i)))
  assert.equal(paper(study, linear, 'final', [], 'A', 10).length, 0)
})
test('old selection is retained across reload, time boundary locks edits, duplicate submissions are rejected', () => {
  const x = openSession(paper(study, linear, 'middle', ids, 'A', 3), 'exam', '计时卷', 1, 1000)
  const a = attach(study, x)
  const b = revise(a, x, { index: 1, answers: [1, -1, 0], reasons: ['依据', '', ''] }, 60999)
  const restored = studySchema.parse(JSON.parse(JSON.stringify(b)))
  assert.equal(restored.session.index, 1)
  assert.ok(expired(x, 61000))
  assert.throws(() => revise(restored, x, { answers: [1, 1, 1] }, 61000))
  assert.throws(() => attach(restored, x))
  const done = finish(restored, x.id, base, 61000)
  assert.equal(done.records.length, 3)
  assert.equal(done.records[0].reason, '依据')
  assert.equal(done.records[1].chosen, -1)
  assert.equal(done.records[1].selected, '')
  assert.ok(!wrong(done).some((r) => r.chosen < 0))
  assert.throws(() => finish(done, x.id, base))
  assert.equal(combine(done, b).session, null)
  assert.throws(() => openSession(['lin1-1', 'lin1-1'], 'exam', '重复题'))
  assert.ok(!compatible({ ...x, edition: 'old' }))
  assert.throws(() => finish({ ...restored, session: { ...x, edition: 'old' } }, x.id, base))
  assert.ok(day() !== '')
})
test('a batch with both right and wrong answers is not represented as fully correct', () => {
  const x = openSession(['lin1-1', 'lin1-2'], 'exam', '复核')
  x.answers = [problem(x.ids[0]).answer, (problem(x.ids[1]).answer + 1) % 3]
  const a = finish(attach(study, x), x.id, base)
  assert.equal(firstTry(a, 'lin1').question, x.ids[1])
  assert.equal(wrong(a).length, 1)
  const b = { ...a, flags: [{ question: x.ids[1], edition: x.edition, at: 0, reason: '核实' }] }
  assert.equal(wrong(b).length, 0)
  assert.equal(b.records.length, 2)
  assert.ok(!paper(b, linear, 'chapter', ids, 'B', 100).includes(x.ids[1]))
  assert.equal(wrong({ ...b, flags: [] }).length, 1)
  assert.ok(!reliable(a, { ...a.records[0], key: '伪造' }))
  assert.ok(!reliable(a, { ...a.records[0], topic: 'os1' }))
})
test('course rollback protects current notebook, opt-out, erased batches and local session', () => {
  const a = join(attempt(touch(study, lesson, { note: 'old' })), linear.id, true)
  const b = join(
    eraseBatch(touch(a, lesson, { note: 'local' }), a.records[0].batch),
    linear.id,
    false,
  )
  const merged = combine(b, a)
  assert.equal(merged.records.length, 0)
  assert.equal(merged.joined.length, 0)
  assert.equal(merged.journals[0].note, 'local')
  assert.equal(combine(a, a).records.length, 1)
  const x = practice(a, lesson),
    started = attach(a, x)
  assert.ok(!combine(eraseBatch(started, x.id), started).session)
})
test('older exports cannot silently restore deleted or local-only content', () => {
  const e = initial('不外发'),
    d = { ...fresh(), entries: [e] },
    archive = { library: d, blobs: new Map() }
  const blocked = { ...fresh(), blocked: [e.id] }
  assert.equal(mergeArchive(blocked, archive).skipped, 1)
  const newer = { ...d, entries: [{ ...e, local: true }] }
  assert.equal(mergeArchive(newer, archive).added, 0)
  const copy = { ...e, id: crypto.randomUUID(), restoredFrom: e.id }
  assert.equal(mergeArchive(newer, { ...archive, library: { ...d, entries: [copy] } }).added, 0)
  const phone = { ...e, phone: { id: e.id, fingerprint: 'a'.repeat(64), history: '' } }
  assert.equal(previewPhone(blocked, [phone])[0].state, 'blocked')
  assert.equal(importPhone(blocked, [phone]).entries.length, 0)
})
test('send receipt is version-bound and stays out of the encrypted archive', async () => {
  const e = initial('问题', { text: '原句一。另一句。' })
  const d = { ...fresh(), entries: [e] }
  const r = {
    id: crypto.randomUUID(),
    entry: e.id,
    at: 1,
    version: e.version,
    dest: 'https://example.invalid',
    refs: ['S1'],
    mode: 'hint',
    state: 'started',
  }
  const a = authorise(d, e, r)
  assert.throws(() => authorise({ ...d, entries: [{ ...e, local: true }] }, e, r))
  assert.throws(() => authorise({ ...d, entries: [{ ...e, version: e.version + 1 }] }, e, r))
  assert.throws(() => authorise(d, e, { ...r, refs: ['S999'] }))
  assert.throws(() => authorise(fresh(), e, r))
  const b = settle(a, r.id, 'cancelled')
  assert.equal(settle(b, r.id, 'ok').receipts[0].state, 'cancelled')
  assert.ok(!JSON.stringify(b.receipts).includes('原句'))
  const backup = await pack(b, 'test-only-password')
  const restored = await unpack(backup, 'test-only-password')
  assert.deepEqual(restored.library, d)
})
