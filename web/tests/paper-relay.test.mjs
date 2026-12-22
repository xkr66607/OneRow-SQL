import { test } from 'node:test'
import { strict as a } from 'node:assert'
import { fresh, initial } from '../src/model.ts'
import { emptyMeta, newVolume, sections, putVolume } from '../src/edition.ts'
import { reconcile, emptyCheck } from '../src/replica.ts'
import {
  addRelay,
  relayOpen,
  relayPage,
  reviewRelay,
  mayRevise,
  reviseRelay,
  findRelayLines,
  relayHitOpen,
  joinRelayNotes,
  otherRelayNote,
} from '../src/paper-relay.ts'

const form = {
  quote: ' 幂级数求出收敛半径后还要单独查两个端点。 ',
  course: ' 微积分  ',
  question: ' 边界怎么算？ ',
  page: '14',
}
const { lib: d, id } = addRelay(fresh(), form)
const e = d.entries[0]
const note = (item) => ({ ...d, entries: [item] })
test('paper relay short excerpt is an ordinary note, no implicit schedule, score, or attachment', async () => {
  a.equal(relayPage(e), 14)
  a.equal(e.text, form.quote.trim())
  a.equal(e.course, '微积分')
  a.ok(relayOpen(e))
  a.ok(!e.media && !e.ink && !e.lecture && !e.phone)
  a.ok(!e.attempts.length && !Object.values(e.due).some(Boolean))
  a.equal(addRelay(d, { ...form, quote: e.text }).id, id)
  a.equal(addRelay(d, form).lib, d)
  a.equal(reviewRelay({ ...form, quote: '  x²\n  + 1  ' }).quote, 'x² + 1')
  for (const option of [
    { page: '0' },
    { page: '-1' },
    { page: '1.5' },
    { page: '100000' },
    { quote: '  ' },
    { quote: '新原句' },
    { question: '问'.repeat(161) },
    { quote: '文'.repeat(281) },
    { course: '学'.repeat(37) },
  ])
    a.throws(() => addRelay(d, { ...form, ...option }))
  const sync = await reconcile(d, new Map(), emptyCheck())
  const r = JSON.parse(sync.merged.get('n/' + id))
  a.equal(r.sourceName, '纸面接力 · 第 14 页')
  a.equal(r.text, e.text)
  a.equal(r.prompt, e.prompt)
  const restored = (await reconcile(fresh(), sync.merged, emptyCheck())).next
  a.equal(addRelay(restored, form).id, id)
  const privateState = note({ ...e, local: true })
  const revoked = await reconcile(privateState, sync.merged, { seen: sync.seen, op: '', rev: 1 })
  a.equal(revoked.merged.get('n/' + id), '')
  a.equal(revoked.next.entries[0].local, true)
  a.throws(() => addRelay(revoked.next, form))
})
test('restricted entries never mediate a new relay, old revisions and linked sources cannot be overwritten', () => {
  for (const option of [
    { local: true },
    { archived: true },
    { verify: true },
    { media: { kind: 'photo' } },
    { upstream: ['owner'] },
    { draft: {} },
    { attempts: [{ dispute: '待核对' }] },
  ]) {
    const old = { ...e, ...option }
    a.equal(relayOpen(old), false)
    a.throws(() => addRelay(note(old), form))
    a.throws(() => reviseRelay(note(old), old, '另一处', '12'))
    a.deepEqual(findRelayLines(note(old), old, '幂级数'), [])
  }
  a.throws(() => addRelay({ ...d, blocked: [id] }, form))
  const prior = { ...e, note: '上一端批注' }
  const next = reviseRelay(note(prior), prior, '正确的原句', '15')
  a.equal(next.entries.length, 1)
  const updated = next.entries[0]
  a.equal(updated.id, id)
  a.equal(updated.version, e.version + 1)
  a.equal(relayPage(updated), 15)
  a.equal(updated.note, prior.note)
  a.throws(() => reviseRelay(next, e, '旧端覆写', '3'))
  a.equal(mayRevise(d, { ...e, attempts: [{}] }), false)
  const dependency = initial('依赖当前原句的草稿', { upstream: [id] })
  a.equal(mayRevise({ ...d, entries: [e, dependency] }, e), false)
  const again = addRelay(d, { ...form, page: '16' }).lib
  a.throws(() => reviseRelay(again, e, e.text, '16'))
})
test('search honors page offsets, locked books, deleted and revised editions, and unfinished chapter tests', () => {
  const edition = sections('第一句。\f另一句。\n' + e.text, {
    ...emptyMeta(),
    label: '第二版',
    offset: 12,
  })
  const b = newVolume('私人书名', '数学', edition)
  const use = (x) => ({ ...d, volumes: putVolume(d.volumes, x) })
  const locked = use(b)
  const permitted = use({ ...b, lock: false })
  const chapter = findRelayLines(locked, e, e.text)
  a.equal(chapter.length, 1)
  a.equal(chapter[0].kind, 'public')
  a.equal(chapter[0].id, 'rcal13')
  const blocked = {
    ...d,
    hand: { ...d.hand, papers: [{ finished: 0, rows: [{ id: 'rcal13-2' }] }] },
  }
  a.equal(relayHitOpen(blocked, e, chapter[0]), false)
  a.deepEqual(findRelayLines(blocked, e, e.text), [])
  a.deepEqual(findRelayLines(locked, e, '', true), [])
  const [byPage] = findRelayLines(permitted, e, '', true)
  a.equal(byPage.page, 14)
  a.equal(byPage.excerpt, '另一句。')
  const line = findRelayLines(permitted, e, '单独查两个端点').find((x) => x.kind === 'volume')
  a.equal(line.excerpt, e.text)
  a.ok(!line.stamp.includes(b.title) && !line.stamp.includes('端点'))
  a.equal(relayHitOpen(permitted, e, line), true)
  for (const cur of [
    d,
    locked,
    { ...permitted, entries: [] },
    { ...permitted, blocked: [id] },
    use({ ...b, lock: false, updated: b.updated + 1 }),
    { ...permitted, volumes: { ...permitted.volumes, removed: [b.id] } },
  ]) {
    a.equal(relayHitOpen(cur, e, line), false)
  }
})
test('manual comparison is only available on note-only changes; distinct lines are retained', () => {
  const a1 = { ...e, note: '共同段\n手机' }
  const b = { ...e, note: '共同段\n平板', updated: e.updated + 5 }
  const pair = (item) => ({
    id: 'n/' + id,
    here: JSON.stringify(a1),
    there: JSON.stringify(item),
    stamp: 'stamp',
    duplicate: true,
  })
  a.equal(otherRelayNote(a1, pair(b)), b.note)
  const merged = joinRelayNotes(a1.note, b.note)
  a.equal(merged, '共同段\n手机\n平板')
  a.equal(joinRelayNotes(merged, b.note), merged)
  for (const other of [
    { ...b, version: 2 },
    { ...b, text: '修正' },
    { ...b, local: true },
    { ...b, note: '' },
    { ...b, note: '文'.repeat(8001) },
  ])
    a.equal(otherRelayNote(a1, pair(other)), null)
  a.equal(otherRelayNote(a1, { ...pair(b), there: '' }), null)
  a.equal(otherRelayNote({ ...a1, note: '别的本机草稿' }, pair(b)), null)
})
