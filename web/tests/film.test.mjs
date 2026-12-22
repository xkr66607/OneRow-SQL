import test from 'node:test'
import assert from 'node:assert/strict'
import {
  newFilm,correctCaption,outdated,attachVoice,
  chapters,
  parseCues,
  chooseChapters,
  shifted,
  subText,
  fromTime,
  capAt,
  time,
  overlaps,
  putFilm,
  dropFilm,
  restoreFilms,
  emptyFilms,
  filmSchema,
  withoutLocalFiles,
  takeQuiz,
} from '../src/film.ts'
import { groupWords, mediaKey } from '../src/local-track.ts'

const mock = () => newFilm('三刻钟', 400, '0'.repeat(64), 2700000, true)
const sample =
  '00:00:00.000 --> 00:00:03.000\n第一章\n\n00:08:00.000 --> 00:08:03.000\n例题一\n\n00:15:00.000 --> 00:15:01.000\n请看坐标轴\n\n00:16:00.000 --> 00:16:03.000\n定义二\n\n00:30:00.000 --> 00:30:03.000\n例题二\n\n00:37:00.000 --> 00:37:03.000\n小结'
test('a checked bilingual line links a take, every time or text change requires rechecking',()=>{
  const f=mock()
  f.cues=parseCues(sample,f.duration).rows
  const project=crypto.randomUUID()
  assert.throws(()=>attachVoice(f,shifted(f)[0],project))
  f.cues[0]=correctCaption(f.cues[0],'图书馆有变','The library changed.')
  f.cues=attachVoice(f,shifted(f)[0],project)
  assert.match(subText(f),/图书馆有变\nThe library changed\./)
  assert.equal(outdated(shifted(f)[0]),false)
  const c=shifted(f)[0]
  assert.equal(outdated(correctCaption(c,'改字',c.translation)),true)
  f.shift=500
  assert.equal(outdated(shifted(f)[0]),true)
  assert.throws(()=>attachVoice(f,c,project))
  f.cues=attachVoice(f,shifted(f)[0],project)
  assert.equal(outdated(shifted(f)[0]),false)
  assert.equal(f.cues[0].shadow.start,500)
  assert.equal(filmSchema.parse(putFilm(emptyFilms(),f)).list[0].cues[0].shadow.project,project)
})

test('45-minute course, a 10-minute cap takes only an 8-minute complete example', () => {
  const f = mock()
  assert.equal(chapters(f).length, 9)
  f.cues = parseCues(sample, f.duration).rows
  const all = chapters(f)
  const set = chooseChapters(all, '例题', 600000)
  assert.deepEqual(
    set.selected.map((s) => [s.name, s.start, s.end]),
    [['例题一', 480000, 960000]],
  )
  assert.equal(set.used, 480000)
  assert.equal(set.omitted.length, 4)
  assert.equal(chooseChapters(all, '例题', 15 * 60000).used, 900000)
})
test('malformed times and missing cues never become a fabricated transcript', () => {
  assert.equal(fromTime('01:20,2'), 80200)
  assert.equal(fromTime('01:62,12'), null)
  assert.equal(time(3783999, true), '01:03:03.999')
  const f = mock()
  assert.throws(() => parseCues('WEBVTT\n\n00:05 --> 00:03\n倒序', f.duration))
  const { rows, skipped } = parseCues(
    'WEBVTT\n\n00:00.500 --> 00:01.500\n<b>甲乙</b>\n\n00:01.500 --> 00:04.000\n有 2 < 3\n\n99:76 --> 99:76\n错误',
    f.duration,
  )
  assert.equal(skipped, 1)
  f.cues = rows
  assert.equal(capAt(rows, 1499), 0)
  assert.equal(capAt(rows, 1500), 1)
  f.shift = -1000
  const aligned = shifted(f)
  assert.equal(aligned[0].start, 0)
  assert.equal(aligned[1].text, '有 2 < 3')
  assert.equal(overlaps(...aligned), false)
  assert.equal(parseCues(subText(f), f.duration).rows[1].start, 500)
})
test('word timestamps are offset once, long pauses split sentences', () => {
  const vals = groupWords(
    [
      { word: '图书', start: 0.1, end: 0.8 },
      { word: '馆', start: 0.85, end: 1.13 },
      { word: '学习', start: 2.1, end: 2.9 },
    ],
    { start: 8000, end: 10750 },
  )
  assert.deepEqual(
    vals.map((x) => [x.text, x.start, x.end]),
    [
      ['图书馆', 8100, 9130],
      ['学习', 10100, 10750],
    ],
  )
  assert.ok(vals.every((c) => c.source === 'asr' && !c.corrected))
})
test('source identity includes middle bytes, repeated recovery retains text without copying videos', async () => {
  const head = new Uint8Array(3 * 1024 * 1024)
  const first = await mediaKey(new Blob([head]))
  head[1_673_000] = 1
  const second = await mediaKey(new Blob([head]))
  assert.notEqual(first, second)
  const f = { ...mock(), digest: first }
  const a = putFilm(emptyFilms(), f)
  assert.throws(() => putFilm(a, f))
  const b = filmSchema.parse(restoreFilms(emptyFilms(), a))
  assert.equal(b.list[0].cached, false)
  assert.equal(restoreFilms(a, withoutLocalFiles(a)).list.length, 1)
  assert.equal(restoreFilms(dropFilm(a, f.id), a).list.length, 0)
  const amended = putFilm(a, { ...f, title: '副本', updated: f.updated + 1 }, f.updated)
  const again = restoreFilms(a, amended)
  assert.equal(again.list.length, 2)
  assert.equal(restoreFilms(again, amended).list.length, 2)
})
test('wrong answer is preserved even after a second exact reply', () => {
  const n = { question: '原词', answer: '51', tries: [] }
  assert.deepEqual(
    takeQuiz(takeQuiz(n, '55'), '５１').tries.map((a) => a.right),
    [false, true],
  )
})
