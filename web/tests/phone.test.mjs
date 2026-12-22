import test from 'node:test'
import assert from 'node:assert/strict'
import { readAndroid, importPhone, previewPhone } from '../src/phone.ts'
import { fresh, stateSchema, due } from '../src/model.ts'
import { pack, unpack } from '../src/backup.ts'

const raw = (rows) => new Blob([JSON.stringify({ format: 'shiwen-text-v1', entries: rows })])
const trial = {
  id: crypto.randomUUID(),
  kind: 'NOTE',
  course: '植物实验',
  question: '为什么有差异？',
  source: '两组其他条件相同。',
  answer: '',
  hint: '找变量。',
  created: 1780000000000,
  touched: 1780001000000,
  version: 2,
  sample: false,
  hidden: false,
  protected: false,
  status: 'LOCAL',
  blockedBy: [],
  chat: [],
  draft: null,
  memo: '',
  note: '查原始数据',
  reviewSource: false,
  anchor: { image: '', document: '', recording: '', page: 2, pageCount: 3, markMs: 0 },
  attempts: [
    {
      at: 1780001000000,
      variant: 0,
      prompt: '对比实验组',
      objection: '',
      submitted: { help: 'HINT', response: '看开闭程度', reasoning: '控制光照强度', artwork: '' },
    },
  ],
  plans: [
    { origin: 'PERSONAL', due: 21030, done: null },
    { origin: 'STAR', due: 21031, done: null },
    { origin: 'ERROR', due: 20000, done: null },
  ],
  revisions: [{ previous: 1, keyBefore: '旧值', keyAfter: '新值', explanation: '复核图例' }],
}

test('derived Android text keeps owner ids but adds no private quotes to the dependency map', async () => {
  const other = crypto.randomUUID()
  const { entries } = await readAndroid(
    raw([{ ...trial, links: [{ ownerId: other, quote: '仅供原件阅读' }], upstream: [other] }]),
  )
  assert.deepEqual(entries[0].upstream, [other])
  assert.equal(entries[0].local, true)
  assert.doesNotMatch(JSON.stringify(entries), /仅供原件阅读/)
})

test('phone text becomes a private web question, with history outside the web score', async () => {
  const { entries, skipped } = await readAndroid(raw([trial]))
  assert.equal(skipped, 0)
  const lib = stateSchema.parse(importPhone(fresh(), entries))
  const e = lib.entries[0]
  assert.equal(e.local, true)
  assert.ok(e.sourceName.includes('第 2 页'))
  assert.equal(e.media, null)
  assert.equal(e.text, trial.source)
  assert.equal(e.note, trial.note)
  assert.match(e.phone.history, /控制光照强度/)
  assert.match(e.phone.history, /用过提示/)
  assert.match(e.phone.history, /复核图例/)
  assert.equal(e.attempts.length, 0)
  assert.equal(due(e), '')
  const opted = importPhone(fresh(), entries, true).entries[0]
  assert.equal(due(opted), new Date(21030 * 86400000).toISOString().slice(0, 10))
  assert.equal(opted.due.wrong, '')
  assert.ok(opted.due.star)
  const restored = await unpack(await pack(lib, 'sample-only-1138'), 'sample-only-1138')
  assert.deepEqual(restored.library, lib)
})

test('phone re-import is idempotent after edits and conflicts become archived copies', async () => {
  const first = (await readAndroid(raw([trial]))).entries
  const lib = importPhone(fresh(), first, true)
  lib.entries[0].note = '网页独立填写的笔记'
  assert.equal(importPhone(lib, first), lib)
  const changed = (await readAndroid(raw([{ ...trial, note: '安卓又加了一条' }]))).entries
  assert.equal(previewPhone(lib, changed)[0].state, 'conflict')
  const next = stateSchema.parse(importPhone(lib, changed, true))
  assert.equal(next.entries.length, 2)
  assert.equal(next.entries[1].note, '网页独立填写的笔记')
  assert.equal(next.entries[0].note, '安卓又加了一条')
  assert.equal(next.entries[0].archived, true)
  assert.equal(next.entries[0].due.manual, '')
  assert.equal(importPhone(next, changed), next)
})

test('phone import drops blocked, private, invalid, demo and oversize content before preview', async () => {
  const ignored = [
    { protected: true },
    { blockedBy: ['a'] },
    { status: 'REVOKED' },
    { sample: true },
    { kind: 'HISTORY' },
    { source: 'a'.repeat(50001) },
    { memo: 'personal' },
    { chat: ['msg'] },
    { draft: {} },
    { kind: 'CLOZE', answer: 'absent' },
  ]
  const result = await readAndroid(
    raw([trial, ...ignored.map((change) => ({ ...trial, ...change }))]),
  )
  assert.equal(result.skipped, ignored.length)
  assert.equal(result.entries.length, 1)
  await assert.rejects(readAndroid(raw([trial, trial])), /重复/)
  await assert.rejects(readAndroid(new Blob(['{"entries":[]}'])), /识别/)
  await assert.rejects(readAndroid({ size: 13 * 1024 * 1024 }), /12 MB/)
})

test('missing cover images are not treated as answerable and objections prevent schedules', async () => {
  const { entries } = await readAndroid(
    raw([
      { ...trial, kind: 'COVER' },
      { ...trial, id: crypto.randomUUID(), reviewSource: true },
    ]),
  )
  const lib = importPhone(fresh(), entries, true)
  assert.equal(lib.entries[0].archived, true)
  assert.equal(lib.entries[1].verify, true)
  assert.ok(lib.entries.every((e) => !due(e)))
})
