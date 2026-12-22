import test from 'node:test'
import assert from 'node:assert/strict'
import { fresh, initial } from '../src/model.ts'
import { identify, blankInk, rowFrame, markStep, changePage } from '../src/ink.ts'
import { returnPoint, selectReturnPoint } from '../src/ink-return.ts'
import { beginExperiment } from '../src/experiments.ts'
import { sheetFor } from '../src/traces.ts'
import { project } from '../src/replica.ts'
import { pack, unpack } from '../src/backup.ts'
import { sources } from '../src/trail.ts'
import {
  newFilm,
  shifted,
  attachVoice,
  correctCaption,
  parseCues,
  subText,
  outdated,
} from '../src/film.ts'
import { reviewCaptions } from '../src/caption-review.ts'
import { findFilmHits, jumpToHit } from '../src/film-search.ts'

function sample() {
  const ink = markStep(identify(blankInk(), rowFrame(0)), { checked: true, text: 'y=x' })
  const page = initial('板书', { local: true, ink: changePage(ink, 1) })
  const child = initial('我只问一步', {
    local: true,
    text: 'y=x',
    inkReturn: { owner: page.id, version: page.version, revision: 1, step: ink.selected, edit: 1 },
  })
  return { page, child, ink }
}

test('one-line pointer selects the correct page and refuses revoked, stale or deleted sources', () => {
  const { page, child, ink } = sample()
  const lib = { ...fresh(), entries: [page, child] }
  const selected = selectReturnPoint(lib, child.id, page.id)
  assert.equal(selected.entries[0].ink.page, 0)
  assert.equal(selected.entries[0].ink.selected, ink.selected)
  assert.deepEqual(lib.entries[0], page)
  assert.equal(returnPoint([child], child.id), undefined)
  for (const change of [
    { archived: true },
    { sourceRevision: 2 },
    { version: page.version + 1 },
    { ink: { ...ink, paused: true } },
    { ink: markStep(ink, { checked: false }) },
    { ink: markStep(ink, { version: 2 }) },
    { ink: markStep(ink, { text: 'y=2*x' }) },
  ]) {
    const items = [{ ...page, ...change }, child]
    assert.equal(returnPoint(items, child.id), undefined)
    assert.throws(() => selectReturnPoint({ ...lib, entries: items }, child.id, page.id))
  }
  assert.equal(returnPoint([page, { ...child, local: false }], child.id), undefined)
})

test('local experiment and pointer are absent from sync, backup and portfolio', async () => {
  const { page, child } = sample()
  const ref = {
    id: child.id,
    version: child.version,
    revision: 1,
    guide: crypto.randomUUID(),
    segment: 0,
    localOnly: true,
  }
  const lab = sheetFor(beginExperiment('curve', ref))
  lab.work.prediction = '个人预测，不可带出'
  const lib = fresh()
  lib.entries = [page, child]
  lib.benches.list = [lab]
  const { rows, privateIds } = project(lib)
  for (const key of ['n/' + page.id, 'n/' + child.id, 'b/benches/' + lab.id]) {
    assert.ok(!rows.has(key))
    assert.ok(privateIds.has(key))
  }
  assert.ok(!sources(lib).some((l) => l.ref.id === lab.id))
  const restored = await unpack(
    await pack(lib, 'synthetic local-only round trip'),
    'synthetic local-only round trip',
  )
  assert.equal(restored.library.benches.list.length, 0)
  assert.equal(restored.library.entries.find((e) => e.id === child.id).inkReturn, undefined)
})

test('catalogue hits use shifted subtitle timing, original note timing and never search answers', () => {
  const film = newFilm('合成短片', 400, '0'.repeat(64), 13000, true)
  film.cues = [
    { text: '人名', translation: 'Qu Li', start: 0, end: 2000, corrected: true, source: 'file' },
  ]
  film.notes = [
    {
      note: 'Qu Li 的展示',
      question: '怎样说明？',
      answer: '不应出现在检索结果',
      start: 4000,
      end: 5600,
    },
  ]
  film.shift = 500
  let hits = findFilmHits(film, 'qu li')
  assert.deepEqual(
    hits.map((x) => x.start),
    [500, 4000],
  )
  assert.equal(jumpToHit(film, hits[1]).pos, 4000)
  assert.deepEqual(findFilmHits(film, '检索结果'), [])
  film.shift = -2500
  hits = findFilmHits(film, 'Qu Li')
  assert.equal(hits.length, 1)
  assert.equal(hits[0].kind, '片段笔记')
})

test('replacing captions preserves exact bilingual links, flags changes and refuses ambiguous matches', () => {
  const film = newFilm('合成短片', 400, '0'.repeat(64), 13000, true)
  const line = { start: 800, end: 3000, text: '变化', corrected: false, source: 'file' }
  film.cues = [correctCaption(line, '图书馆扩建', 'Our library has expanded.')]
  const project = crypto.randomUUID()
  film.cues = attachVoice(film, shifted(film)[0], project)
  const one = parseCues(subText(film), film.duration).rows[0]
  const exact = reviewCaptions(film, [one])
  assert.equal(exact.kept, 1)
  assert.equal(exact.cues[0].shadow.project, project)
  assert.equal(exact.cues[0].translation, 'Our library has expanded.')
  const changed = reviewCaptions(film, [{ ...one, text: '改过字' }])
  assert.equal(changed.pending, 1)
  assert.equal(changed.cues[0].corrected, false)
  assert.equal(outdated(changed.cues[0]), true)
  const moved = reviewCaptions(film, [{ ...one, start: 900, end: 3100 }])
  assert.equal(moved.pending, 1)
  assert.ok(moved.cues[0].corrected)
  const duplicate = reviewCaptions(film, [one, { ...one }])
  assert.equal(duplicate.detached, 1)
  assert.ok(duplicate.cues.every((c) => !c.shadow))
  const bad = reviewCaptions(film, [
    { ...one, start: 9000, end: 10000, text: '不同的句子', shadow: film.cues[0].shadow },
  ])
  assert.equal(bad.cues[0].shadow, undefined)
})
