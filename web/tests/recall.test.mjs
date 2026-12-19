import test from 'node:test'
import assert from 'node:assert/strict'
import { fresh, initial, stateSchema } from '../src/model.ts'
import {
  grant,
  authorised,
  retire,
  range,
  wide,
  digest,
  searchAll,
  differences,
  sameText,
  combine,
  discover,
} from '../src/recall.ts'
import { newVolume, sections, emptyMeta } from '../src/edition.ts'
import { newFilm } from '../src/film.ts'
import { pack, unpack, mergeArchive } from '../src/backup.ts'

const created = new Date(2026, 11, 13, 22).getTime()
const note = initial('访谈笔记', {
  text: '未获授权的正文。',
  sourceName: '私有文件名.txt',
  created,
  course: '调研',
  note: '访谈对象姓名不导出。试点样本量为32人。后续需复核。',
})
const a = grant(note, '笔记', [1])
const b = grant({ ...note, id: crypto.randomUUID(), note: '试点样本量为37人。' }, '笔记', [0])
const lib = stateSchema.parse({ ...fresh(), entries: [a, b, note].slice(0, 2) })
test('answers use one snapshot field and a bounded date, numeric differences preserve both readings', () => {
  const week = range('我上周怎么记的样本量？', '', '', new Date(2026, 11, 15))
  const records = searchAll(lib, week.term, true, { ...wide, ...week })
  assert.equal(records.length, 2)
  assert.equal(differences(records).length, 1)
  assert.equal(searchAll(lib, '样本量', true, { ...wide, course: '另一门' }).length, 0)
  assert.equal(searchAll(lib, '样本量', true, { ...wide, until: created }).length, 0)
  assert.equal(searchAll(lib, '姓名', true).length, 0)
  assert.equal(searchAll(lib, '正文', true).length, 0)
  const body = digest(lib, records)
  assert.match(body, /笔记 S2/)
  assert.doesNotMatch(body, /姓名|私有文件名|复核|正文/)
  assert.match(body, /32人/)
  assert.match(body, /37人/)
})
test('duplicate grouping does not flatten an exponent, case, or word boundary', () => {
  const twin = initial('复印件', { text: note.text })
  assert.equal(sameText([note, twin, { ...twin, local: true }])[0].length, 2)
  assert.equal(combine(searchAll({ ...fresh(), entries: [note, twin] }, '正文'))[0].length, 2)
  const different = [
    'Rule x² is not x',
    'Rule x2 is not x',
    'rule x2 is not x',
    'rule x2 is notx',
  ].map((text) => initial(text, { text }))
  assert.equal(sameText(different).length, 0)
})
test('new grant, withdrawal, revision or restricted source defeats old preview', () => {
  const hit = searchAll(lib, '样本量', true).find((x) => x.id === a.id)
  for (const patch of [
    { local: true },
    { archived: true },
    { verify: true },
    { note: '改动' },
    { text: '' },
    { course: '其他' },
    { sourceRevision: 2 },
    { version: 2 },
    { prompt: '改名' },
  ]) {
    const next = retire(a, { ...a, ...patch })
    assert.ok(!authorised(next))
    assert.throws(() => digest({ ...lib, entries: [next] }, [hit]))
  }
  for (const e of [{ ...a, permit: undefined }, grant(a, '笔记', [1])])
    assert.throws(() => digest({ ...lib, entries: [e] }, [hit]))
  assert.ok(!discover({ ...a, draft: {} }))
  assert.throws(() => grant({ ...a, local: true }, '笔记', [0]))
  assert.throws(() => grant(a, '笔记', [99]))
})
test('backup strips permission and cannot recreate a grant on merge', async () => {
  const copy = await unpack(
    await pack(lib, 'picture-over-the-river-71'),
    'picture-over-the-river-71',
  )
  assert.ok(copy.library.entries.every((e) => !e.permit))
  const next = mergeArchive(fresh(), { ...copy, library: lib }).next
  assert.equal(next.entries.length, 2)
  assert.ok(next.entries.every((e) => !e.permit))
})
test('unlocked editions are separately located, captions are opt-in, mirror has no attachments', () => {
  const book = newVolume(
    '草稿',
    '组织学',
    sections('第一节 观察\n验证样本量。', { ...emptyMeta(), label: '春' }),
  )
  const m = {
    ...newFilm('我的课', 10000, '1'.repeat(64), 5000, false),
    shift: 250,
    cues: [{ text: '样本量不足', start: 100, end: 4500, source: 'file', corrected: false }],
  }
  const local = stateSchema.parse({
    ...fresh(),
    volumes: { list: [book], removed: [] },
    films: { list: [m], removed: [] },
  })
  assert.deepEqual(searchAll(local, '样本量'), [])
  local.volumes.list[0].lock = false
  const hits = searchAll(local, '样本量', false, { ...wide, movies: true })
  assert.equal(hits.length, 2)
  assert.equal(hits.find((x) => x.kind === '视频').time, 350)
  assert.equal(hits.find((x) => x.kind === '长文').index, 1)
  assert.deepEqual(searchAll(local, '样本量', true, { ...wide, movies: true }), [])
})
