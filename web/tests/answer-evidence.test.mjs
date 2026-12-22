import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import {
  initial,
  begin,
  withHelp,
  fresh,
  submit,
  recordSchema,
  newId,
  reflect,
} from '../src/model.ts'
import {
  hasAnswerPhoto,
  removePicture,
  trackReason,
  mistakeHint,
  photoKey,
} from '../src/answer-evidence.ts'
import { pack, unpack } from '../src/backup.ts'
import { emptyCheck, reconcile, project } from '../src/replica.ts'
import { idsOf } from '../src/storage.ts'

const card = () =>
  initial('二期借出［　］册', { text: '一期100册，二期120册', term: '120', kind: 'cloze' })
const state = (...entries) => ({ ...fresh(), entries })
const check = (r) => ({ ...emptyCheck(), seen: r.seen })
const pause = (card) => ({
  ...card,
  draft: { ...begin(card), artwork: newId(), response: '本机图稿' },
  updated: card.updated + 1,
})
const wire = async (e) => reconcile(state(e), new Map(), emptyCheck())

test('first submitted words and reasons survive stronger hints, resume, correction, and a new condition', () => {
  const e = card()
  const first = {
    ...begin(e),
    response: '111',
    why: '按记忆抄写',
    dictated: true,
    artwork: newId(),
  }
  const hint = withHelp(first, 'hint')
  const read = withHelp({ ...hint, response: '102', why: '位数不确定' }, 'read')
  assert.equal(read.initialAnswer.response, '111')
  assert.equal(read.initialAnswer.why, '按记忆抄写')
  assert.equal(read.initialAnswer.pictured, true)
  assert.equal(read.initialAnswer.dictated, true)
  const saved = recordSchema.parse({ ...e, draft: read })
  const a = submit(saved, { ...first, response: '102', why: '位数看错', help: 'none' })
  const x = a.attempts[0]
  assert.equal(x.help, 'read')
  assert.equal(x.initialAnswer.response, '111')
  assert.equal(x.verdict, 'retry')
  assert.match(mistakeHint(x), /第 2/)
  assert.ok(a.due.aid && a.due.wrong)
  const r = trackReason(a, x.id, '审题', '核对位数')
  const marked = reflect(r, 'pass')
  assert.equal(marked.attempts[0].verdict, 'retry')
  assert.equal(marked.attempts[0].takeaway, '核对位数')
  assert.throws(() => submit({ ...marked, attempts: [{ ...x, dispute: '答案呢' }] }, first))
  const other = {
    ...marked,
    transfer: { prompt: '改为四天，日均几册？', key: '30册', focus: '四天', source: 'me' },
  }
  const transfer = submit(
    other,
    { ...begin(other), response: '30册', dictated: true },
    x.at + 86400000,
  )
  assert.equal(transfer.attempts[1].reference, '30册')
  assert.equal(transfer.attempts[1].verdict, 'open')
  assert.equal(transfer.attempts[1].help, 'none')
  assert.equal(transfer.attempts[0].help, 'read')
  assert.throws(() =>
    submit(
      { ...other, transfer: { ...other.transfer, prompt: '改为六天' } },
      { ...begin(other), response: '30册' },
    ),
  )
  assert.equal(transfer.attempts[0].reference, '120')
})

test('only open personal questions accept a picture without text, no raw media or identifiers in encrypted backup', async () => {
  const e = initial('写出自己的推导')
  const drawing = { ...begin(e), artwork: newId() }
  const x = submit(e, drawing)
  assert.equal(x.attempts[0].verdict, 'open')
  assert.throws(() => submit(card(), { ...begin(card()), artwork: drawing.artwork }))
  assert.equal(idsOf([x]).size, 0)
  assert.notEqual(photoKey(drawing.artwork), drawing.artwork)
  assert.ok(hasAnswerPhoto(x))
  const copy = await unpack(
    await pack(state(x), 'answer-check', async () => assert.fail('answer attachment was fetched')),
    'answer-check',
  )
  assert.equal(JSON.stringify(copy.library).includes(drawing.artwork), false)
  assert.equal(copy.library.entries[0].attempts[0].detached, true)
  assert.equal(copy.blobs.size, 0)
})

test('two paused rounds keep the previous wire and same checkpoint, no false withdrawal', async () => {
  const source = card(),
    a = await wire(source),
    hand = pause(source),
    key = 'n/' + source.id
  const privateRecord = project(state(hand))
  assert.ok(privateRecord.pausedAnswers.has(key))
  assert.ok(!privateRecord.rows.has(key))
  assert.ok(!privateRecord.privateIds.has(key))
  let last = a
  for (let i = 0; i < 2; i++) {
    last = await reconcile(state(hand), a.merged, check(last))
    assert.equal(last.paused, 1)
    assert.deepEqual(last.merged, a.merged)
    assert.deepEqual(last.seen, a.seen)
    assert.equal(last.pulled + last.pushed, 0)
    assert.ok(last.next.entries[0].draft.artwork)
  }
  assert.equal((await wire(hand)).merged.size, 0)
  const submitted = submit(hand, hand.draft)
  assert.equal((await wire(submitted)).merged.size, 0)
  const clear = { ...submitted, attempts: submitted.attempts.map(removePicture) }
  const sent = await reconcile(state(clear), a.merged, check(last))
  assert.equal(sent.pushed, 1)
  assert.equal(sent.merged.get(key).includes(hand.draft.artwork), false)
  assert.ok(sent.merged.get(key).includes('本机图稿'))
  assert.equal((await reconcile(state(clear), sent.merged, check(sent))).pushed, 0)
})

test('after pausing, local deletion and explicit privacy revoke the published text; parent withdrawal wins over a drawing', async () => {
  const source = card(),
    a = await wire(source),
    hand = pause(source),
    key = 'n/' + source.id
  const blocked = await reconcile(state(hand), a.merged, check(a))
  for (const next of [
    state(),
    state({ ...hand, local: true }),
    { ...state(hand), blocked: [source.id] },
  ]) {
    const gone = await reconcile(next, a.merged, check(blocked))
    assert.equal(gone.merged.get(key), '')
    assert.equal(gone.pushed, 1)
    const again = await reconcile(next, gone.merged, check(gone))
    assert.equal(again.pulled + again.pushed, 0)
  }
  const parent = card(),
    child = { ...source, upstream: [parent.id] }
  const original = await reconcile(state(parent, child), new Map(), emptyCheck())
  const locked = await reconcile(
    state({ ...parent, local: true }, pause(child)),
    original.merged,
    check(original),
  )
  assert.equal(locked.merged.get(key), '')
})

test('remote edits and remote deletion are detected against the original baseline after local photo removal', async () => {
  const source = card(),
    a = await wire(source),
    hand = pause(source),
    key = 'n/' + source.id
  for (const remote of [state(), state({ ...source, note: '另一端的新记录' })]) {
    const b = await reconcile(remote, a.merged, check(a))
    const locked = await reconcile(state(hand), b.merged, check(a))
    assert.deepEqual(locked.merged, b.merged)
    assert.deepEqual(locked.seen, a.seen)
    assert.equal(locked.next.entries[0].draft.artwork, hand.draft.artwork)
    const removed = state({ ...hand, draft: removePicture(hand.draft) })
    const resumed = await reconcile(removed, b.merged, check(locked))
    assert.equal(resumed.conflicts.length, 1)
    assert.equal(resumed.conflicts[0].id, key)
    assert.equal(resumed.conflicts[0].here.includes(hand.draft.artwork), false)
    const chose = await reconcile(removed, b.merged, check(locked), {
      [key]: { stamp: resumed.conflicts[0].stamp, keep: 'there' },
    })
    assert.equal(chose.next.entries.length, remote.entries.length)
    assert.equal(chose.next.entries[0]?.note, remote.entries[0]?.note)
  }
})

test('reject forged photo references on incoming browser drafts and Android attempts', async () => {
  const x = card(),
    a = await wire(x),
    key = 'n/' + x.id
  for (const side of ['browser', 'mobile']) {
    const wire = JSON.parse(a.merged.get(key))
    wire[side] = JSON.stringify(
      side === 'browser'
        ? pause(x)
        : { attempts: [{ submitted: { artwork: 'drawing-untrusted' } }] },
    )
    await assert.rejects(reconcile(state(), new Map([[key, JSON.stringify(wire)]]), emptyCheck()))
  }
})
