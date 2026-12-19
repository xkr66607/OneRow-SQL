import test from 'node:test'
import assert from 'node:assert/strict'
import { resources, chapterFile, baseFilter } from '../src/sources.ts'
import { blankIndex, markLink, saveLink, safeAddress, unlistLink } from '../src/source-index.ts'
import { initial, fresh } from '../src/model.ts'
import { pack, unpack } from '../src/backup.ts'

const d = blankIndex()
const r = {
  id: crypto.randomUUID(),
  book: 'prob',
  title: '本学期回归操作',
  scope: '示范学院 2026 秋',
  price: '校内许可',
  language: '中文',
  url: 'https://uni.example.edu/course',
  stamp: '2026-12-19',
}
test('local catalogue enumerates actual access scope, minutes and exercise availability', () => {
  const options = { ...baseFilter, zh: true, save: true, ten: true, practice: true }
  const list = resources(d, [], '回归入门', options)
  assert.ok(list.some((x) => x.title === '回归入门与残差'))
  assert.ok(list.every((x) => x.unit && !x.url && x.minutes <= 10))
  assert.ok(chapterFile(list.find((x) => x.unit?.id === 'rprob6').unit).includes('预测值为 11'))
  const all = resources(d, [], '')
  assert.equal(new Set(all.map((x) => x.id)).size, 102)
  assert.equal(all.filter((x) => x.url).length, 26)
  assert.equal(all.filter((x) => x.unit).length, 76)
})
test('school links are by permission and stay out of backup and default personal discovery', async () => {
  const m = saveLink(d, r)
  for (const url of [
    'javascript:foo',
    'https://hidden@example.com',
    'http://example.org',
    'https://127.0.0.1/foo',
    'https://campus.test/?token=test',
    'https://evil.test#abc',
    'file:///C:/stuff',
  ])
    assert.equal(safeAddress(url), false)
  assert.throws(() => saveLink(m, r))
  assert.throws(() => saveLink(d, { ...r, url: 'https://user:pass@example.com/' }))
  const flagged = markLink(m, r.id, '仅有摘要')
  assert.equal(flagged.flags.length, 1)
  const person = initial('回归作业')
  const entries = [person, { ...person, id: crypto.randomUUID(), local: true }]
  assert.equal(resources(m, entries, '回归入门', { ...baseFilter, type: '个人' }).length, 1)
  assert.equal(resources(m, entries, '回归入门', { ...baseFilter, type: '校内' })[0].scope, r.scope)
  const saved = await unpack(
    await pack({ ...fresh(), sourceIndex: flagged }, 'my local synthetic case'),
    'my local synthetic case',
  )
  assert.equal(saved.library.sourceIndex, undefined)
  assert.deepEqual(unlistLink(flagged, r.id), d)
})
