import test from 'node:test'
import assert from 'node:assert/strict'
import { openCards, sealCards, changed } from '../src/locker.ts'
const p = 'unit ' + crypto.randomUUID()
const id = crypto.randomUUID()
test('private cards are encrypted together and reopen only with the correct account-independent passphrase', async () => {
  const a = await openCards(p)
  const cards = changed(a.cards, {
    id,
    cue: '个人计划',
    body: '下一次请带上录音同意书。',
    updated: 1,
  })
  const box = await sealCards(a, cards)
  assert.ok(!new TextDecoder().decode(box.data).includes('同意书'))
  assert.deepEqual((await openCards(p, box)).cards, cards)
  await assert.rejects(openCards(p + 'wrong', box))
  await assert.rejects(openCards('short'))
  const edit = changed(cards, { ...cards.list[0], cue: '日记' })
  assert.equal(edit.list.length, 1)
  assert.equal(edit.list[0].cue, '日记')
  assert.notDeepEqual((await sealCards(a, cards)).iv, box.iv)
})
test('lost tag or changed revision fails without modifying the original', async () => {
  const a = await openCards(p)
  const box = await sealCards(a, a.cards)
  await assert.rejects(openCards(p, { ...box, revision: crypto.randomUUID() }))
  await assert.rejects(openCards(p, { ...box, data: box.data.slice(0, -1) }))
  assert.deepEqual((await openCards(p, box)).cards, a.cards)
})
