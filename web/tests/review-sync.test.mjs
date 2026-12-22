import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import { fresh, initial, begin, withHelp, submit, dueOn, addDays, day } from '../src/model.ts'
import { combineAnswers, exportReview, restoreReview, sharedReview } from '../src/review-sync.ts'
import { emptyCheck, reconcile } from '../src/replica.ts'

const now = Date.UTC(2026, 11, 15, 2)
const card = () =>
  initial('截至 3 日，收到多少份？', {
    term: '116',
    text: '截至 3 日，共收到答卷 116 份。',
    kind: 'cloze',
    created: now,
    updated: now,
  })
const edit = (e, response, help, note, at = now + 8000) => {
  const d = { ...begin(e, false), response, opened: now + 20 }
  return { ...submit(e, help ? withHelp(d, 'hint') : d, at), note }
}
const library = (...entries) => ({ ...fresh(), entries })
const stamp = (s, rev = 1) => ({ rev, op: '', seen: s.seen })
const sync = async (first, left, right) => {
  const start = await reconcile(library(first), new Map(), emptyCheck())
  const a = await reconcile(library(left), start.merged, stamp(start))
  const b = await reconcile(library(right), a.merged, stamp(start))
  const c = b.conflicts[0]
  assert.ok(c?.duplicate)
  const result = await reconcile(library(right), a.merged, stamp(start), {
    [c.id]: { stamp: c.stamp, keep: 'both' },
  })
  return { c, result, a }
}

test('one shared baseline, two offline answers, both edits and distinct help, repeat sync twice', async () => {
  const e = card()
  const a = edit(e, '106', false, '估计数量')
  const b = edit(e, '117', true, '逐行数', now + 9000)
  const { c, result: r, a: published } = await sync(e, a, b)
  assert.equal(c.combine, true)
  assert.equal(r.next.entries.length, 1)
  const [out] = r.next.entries
  assert.equal(out.id, e.id)
  assert.deepEqual(out.attempts, [a.attempts[0], b.attempts[0]])
  assert.equal(out.attempts[1].initialAnswer.response, '117')
  assert.match(out.note, /估计数量/)
  assert.match(out.note, /逐行数/)
  const round = await reconcile(library(a), r.merged, stamp(published, 2))
  assert.deepEqual(round.next.entries, r.next.entries)
  for (const local of [r, round]) {
    const again = await reconcile(local.next, r.merged, stamp(local, 3))
    assert.equal(again.pushed, 0)
    assert.deepEqual(again.conflicts, [])
    assert.deepEqual(again.next.entries, [out])
    assert.equal(dueOn(again.next.entries, addDays(day(now), 1)).length, 1)
  }
})

test('independent typed answers share original attempt ids without trusting a remote grade', async () => {
  const e = card()
  const first = edit(e, '116', false, '原记录')
  const second = edit(first, '1160', true, '再数一次')
  // Make the UUID order the reverse of the recorded order, without changing the timestamp.
  second.attempts[0].id = 'ffffffff-ffff-4fff-8fff-ffffffffffff'
  second.attempts[1].id = '00000000-0000-4000-8000-000000000001'
  second.wrongFor = second.attempts[1].id
  assert.equal(second.attempts[0].at, second.attempts[1].at)
  const initial = await reconcile(library(second), new Map(), emptyCheck())
  const name = 'n/' + e.id
  const line = JSON.parse(initial.merged.get(name))
  assert.equal(line.review.records.length, 2)
  assert.equal('verdict' in line.review.records[0], false)
  const mobileOnly = new Map([[name, JSON.stringify({ ...line, browser: '' })]])
  const received = await reconcile(fresh(), mobileOnly, emptyCheck())
  const [out] = received.next.entries
  assert.deepEqual(
    out.attempts.map((x) => x.id),
    second.attempts.map((x) => x.id),
  )
  assert.deepEqual(
    out.attempts.map((x) => x.verdict),
    ['pass', 'retry'],
  )
  assert.equal(out.attempts[1].help, 'hint')
  assert.equal(out.wrongFor, second.attempts[1].id)
  const broken = structuredClone(line.review)
  broken.records[0].response = '114'
  assert.throws(() => restoreReview(second, broken))
  assert.equal(
    sharedReview.safeParse({ ...broken, records: [broken.records[0], broken.records[0]] }).success,
    false,
  )
  assert.equal(
    sharedReview.safeParse({ ...broken, records: [{ ...broken.records[0], verdict: 'pass' }] })
      .success,
    false,
  )
})

test('a shared earlier answer is counted once, neither concurrent answer is lost', () => {
  const e = edit(card(), '116', false, '已有答卷', now + 100)
  const a = edit(e, '115', false, '甲')
  const b = edit(e, '117', true, '乙')
  const result = combineAnswers(JSON.stringify(a), JSON.stringify(b))
  assert.equal(result.attempts.length, 3)
  assert.equal(new Set(result.attempts.map((a) => a.id)).size, 3)
  const copy = structuredClone(b)
  copy.attempts[0].response = ' 116 '
  assert.equal(combineAnswers(JSON.stringify(a), JSON.stringify(copy)), undefined)
})

test('changed sources, private material, pending objections and separate plans do not collapse', async () => {
  const e = card()
  const a = edit(e, '101', false, '甲')
  const b = edit(e, '120', true, '乙')
  const different = { ...b, due: { ...b.due, manual: '2027-01-24' } }
  for (const x of [
    a,
    { ...b, id: crypto.randomUUID() },
    { ...b, course: '另一班' },
    { ...b, text: '另外 116 份' },
    { ...b, note: '很长的备注'.repeat(1800) },
    different,
  ]) {
    assert.equal(combineAnswers(JSON.stringify(a), JSON.stringify(x)), undefined)
  }
  for (const x of [
    { ...b, verify: true },
    { ...b, version: 2 },
    { ...b, local: true },
    { ...b, archived: true },
    { ...b, attempts: [{ ...b.attempts[0], dispute: '待复核' }] },
    { ...b, attempts: [{ ...b.attempts[0], artwork: crypto.randomUUID() }] },
    { ...b, draft: begin(e, false) },
  ]) {
    assert.equal(exportReview(x), undefined)
  }
  const { result, c } = await sync(e, a, different)
  assert.equal(c.combine, false)
  assert.equal(result.next.entries.length, 2)
})

test('choosing only this version removes the stale mobile answer and preserves normal round trips', async () => {
  const e = card()
  const first = await reconcile(library(e), new Map(), emptyCheck())
  const a = edit(e, '105', false, '不保留')
  const b = edit(e, '116', true, '确认版')
  const id = 'n/' + e.id
  const original = JSON.parse(
    (await reconcile(library(a), first.merged, stamp(first))).merged.get(id),
  )
  const remote = new Map([
    [
      id,
      JSON.stringify({
        ...original,
        browser: '',
        mobile: JSON.stringify({ id: e.id, attempts: [{ id: a.attempts[0].id }] }),
      }),
    ],
  ])
  const read = await reconcile(fresh(), remote, emptyCheck())
  const ordinary = await reconcile(
    library({ ...read.next.entries[0], note: '正常修改' }),
    remote,
    stamp(read),
  )
  assert.ok(JSON.parse(ordinary.merged.get(id)).mobile)
  const conflict = await reconcile(library(b), remote, stamp(first))
  const c = conflict.conflicts[0]
  const picked = await reconcile(library(b), remote, stamp(first), {
    [id]: { stamp: c.stamp, keep: 'here' },
  })
  const wire = JSON.parse(picked.merged.get(id))
  assert.equal(wire.mobile, '')
  assert.deepEqual(
    wire.review.records.map((x) => x.id),
    [b.attempts[0].id],
  )
  assert.deepEqual(
    (await reconcile(fresh(), picked.merged, emptyCheck())).next.entries[0].attempts,
    b.attempts,
  )
  const alt = await reconcile(library(b), remote, stamp(first), {
    [id]: { stamp: c.stamp, keep: 'there' },
  })
  assert.equal(alt.next.entries[0].attempts[0].id, a.attempts[0].id)
})

test('never turn a hint into an unaided success or overwrite a draft with a typed answer', () => {
  const e = card()
  const a = edit(e, '116', true, '提示过')
  const shared = exportReview(a)
  assert.ok(shared.records[0].initial)
  assert.equal(
    sharedReview.safeParse({ ...shared, records: [{ ...shared.records[0], help: 'none' }] })
      .success,
    false,
  )
  assert.equal(exportReview({ ...a, attempts: [{ ...a.attempts[0], help: 'none' }] }), undefined)
  const draft = { ...e, draft: begin(e, false) }
  assert.strictEqual(restoreReview(draft, shared), draft)
  const pending = { ...a, attempts: [{ ...a.attempts[0], dispute: '复查' }] }
  assert.strictEqual(restoreReview(pending, shared), pending)
  const swapped = {
    ...shared,
    records: [{ initial: shared.records[0].initial, ...shared.records[0] }],
  }
  assert.deepEqual(restoreReview(a, swapped), a)
})

test('same-millisecond offline branches still merge in a deterministic order', () => {
  const e = card()
  const first = JSON.stringify(edit(e, '116', false, '一'))
  const second = JSON.stringify(edit(e, '119', true, '二'))
  const ids = (a, b) => combineAnswers(a, b).attempts.map((t) => t.id)
  assert.deepEqual(ids(first, second), ids(second, first))
})
