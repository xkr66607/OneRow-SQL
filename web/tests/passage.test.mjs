import { test } from 'node:test'
import assert from 'node:assert/strict'
import { initial, day, addDays } from '../src/model.ts'
import { anchor, createProject, projectsSchema, saveProject, emptyProjects } from '../src/studio.ts'
import {
  ordered,
  terms,
  beginRetrieval,
  answerOf,
  masked,
  checkWord,
  retryWord,
  needPractice,
  onOpen,
  pinpoint,
  selectedWord,
} from '../src/retrieval.ts'
import {
  addEvidence,
  previewNew,
  inspect,
  excerpt,
  displayPins,
  confirmOrigin,
  comparisonOf,
  amendComparison,
  includeInReport,
} from '../src/passage-compare.ts'
import { addTexts, sourceGroups, originMap } from '../src/reading.ts'
import {
  pauseEstimate,
  rehearsalFor,
  rehearsalStep,
  flagNoise,
  hasNoise,
} from '../src/rehearsal.ts'
const alpha = '说明。根据《校园年报》，2023年对240名本科生开展问卷，参与人数增长20%。另有访谈。'
const beta = '摘要。据《校园年报》，2024年参与率下降。尚不清楚分母。'
function fixture() {
  const blank = createProject('research')
  const { pins, added } = addTexts(
    blank,
    [alpha, beta].map((text) => ({ name: '', id: '', text })),
    [],
  )
  return { p: { ...blank, sources: pins, preview: previewNew(blank, pins, added) }, entries: added }
}
test('one pin without project fields, then add a second source at its matching sentence', () => {
  const { p, entries } = fixture()
  const pins = displayPins(p)
  assert.deepEqual(
    pins.map((t) => t.segment),
    [1, 1],
  )
  let q = addEvidence(createProject('research'), entries, [pins[0]])
  assert.equal(q.goal, '')
  assert.equal(q.focus, q.rounds[0].id)
  assert.deepEqual(previewNew(q, p.sources, entries), pins)
  q = addEvidence(q, entries, pins)
  assert.equal(q.focus, q.rounds[1].id)
  assert.equal(q.rounds.length, 2)
  assert.equal(addEvidence(q, entries, pins).rounds.length, 2)
  assert.equal(
    sourceGroups(q, entries).every((g) => g.uncertain),
    true,
  )
  const saved = projectsSchema.parse(JSON.parse(JSON.stringify(saveProject(emptyProjects(), q))))
    .list[0]
  const excerptB = excerpt(entries, saved.rounds[1].ref)
  assert.equal(excerptB.before, '摘要。')
  assert.equal(excerptB.after, '尚不清楚分母。')
  assert.equal(saved.focus, q.focus)
  assert.doesNotMatch(JSON.stringify(saved), /参与人数|参与率|240名本科生/)
})
test('denominator and comparable conditions, no inferred independence or forced conclusion', () => {
  const info = inspect(alpha, beta)
  assert.match(info.finding, /分母/)
  assert.equal(info.source, '校园年报')
  assert.equal(info.left.object, '本科生')
  assert.equal(info.left.method, '问卷')
  assert.match(info.left.sample, /240/)
  assert.equal(info.left.period, '2023年')
  assert.match(inspect('本科生参与率上升。', '研究生参与率下降。').finding, /对象不同/)
  assert.match(inspect('图书馆夜间开放。', '气温明天会上升。').finding, /暂未发现可比结论/)
  assert.equal(inspect('没有署名。', '没有署名。').source, '')
})
test('source decisions reversible, notes and report cite only their own evidence editions', () => {
  const { p, entries } = fixture()
  let q = confirmOrigin(p, entries, 'same')
  assert.equal(sourceGroups(q, entries).length, 1)
  q = confirmOrigin(q, entries, 'different')
  assert.equal(sourceGroups(q, entries).filter((x) => x.uncertain).length, 2)
  q = confirmOrigin(q, entries, 'unknown')
  const note = '需要核对参与范围'
  q = amendComparison(q, entries, { note, thought: note })
  q = includeInReport(q, entries)
  assert.equal(comparisonOf(q).source, 'unknown')
  assert.equal(q.dossier.draft.paragraphs[0].text, note)
  assert.deepEqual(
    q.dossier.draft.paragraphs[0].links.map((x) => x.row),
    q.rounds.map((x) => x.id),
  )
  assert.ok(q.dossier.draft.paragraphs[0].links.every((x) => x.side === '背景'))
  // A random UUID or timestamp can contain the digits 240. Check the actual
  // sample value and original phrases, allowing 240 only within a larger ID.
  assert.doesNotMatch(
    JSON.stringify(q.dossier),
    /校园年报|(?<![0-9a-f])240(?![0-9a-f])|参与率下降/i,
  )
  assert.throws(() => includeInReport(q, entries), /已加入/)
  assert.ok(projectsSchema.safeParse(saveProject(emptyProjects(), q)).success)
})
test('shared upstream is reversible across three reports and cannot bridge a revoked reference', () => {
  const entries = ['北部', '东部', '南部'].map((name) =>
    initial(name, { text: '据《活动简报》，' + name + '参与率下降。' }),
  )
  const pins = entries.map((x) => anchor(x))
  const ab = [pins[0], pins[1]],
    bc = [pins[1], pins[2]],
    ac = [pins[0], pins[2]]
  let p = confirmOrigin(createProject('research'), entries, 'same', ab)
  p = amendComparison(p, entries, { thought: '分母待查' }, ab)
  p = confirmOrigin(p, entries, 'same', bc)
  assert.equal(sourceGroups(p, entries).length, 1)
  assert.equal(comparisonOf(p, ab).thought, '分母待查')
  assert.equal(comparisonOf(p, ac), undefined)
  const stale = [entries[0], { ...entries[1], local: true }, entries[2]]
  assert.equal(sourceGroups(p, stale).length, 3)
  assert.ok(sourceGroups(p, stale).every((x) => x.uncertain))
  const first = p.rounds.map((r) => r.edition)
  p = confirmOrigin(p, entries, 'same', [...ab].reverse())
  assert.deepEqual(
    p.rounds.map((r) => r.edition),
    first,
  )
  const disputed = confirmOrigin(p, entries, 'different', ac)
  assert.equal(originMap(disputed, entries).conflicts.size, 3)
  assert.ok(sourceGroups(disputed, entries).every((x) => x.uncertain))
  const resolved = confirmOrigin(disputed, entries, 'unknown', bc)
  assert.equal(originMap(resolved, entries).conflicts.size, 0)
  assert.equal(sourceGroups(resolved, entries).length, 2)
  assert.equal(resolved.rounds.at(-1).family, '')
  assert.equal(comparisonOf(resolved, ab).thought, '分母待查')
  assert.ok(projectsSchema.safeParse(saveProject(emptyProjects(), resolved)).success)
})
test('compare time bases before inferring contradictions and preserve negative phrasing', () => {
  const line = inspect('参与率同比下降。', '参与率环比未下降。')
  assert.match(line.finding, /基期不同/)
  assert.equal(line.right.trend, '未下降')
  assert.equal(line.left.basis, '同比')
  assert.equal(inspect('今年雨量增加。', '家电销量下降。').weight, 0)
})
test('same topic with one changed condition, other fields and ambiguous access stay separate', () => {
  const a = '据《东区通报》，2026年本科生预约人数同比上升。'
  const b = '据《东区通报》，2026年本科生预约率同比下降。'
  const same = b.replace('预约率', '预约人数')
  assert.match(inspect(a, b).finding, /分母/)
  assert.match(inspect(a, same).finding, /方向词/)
  assert.match(inspect(a, same.replace('同比', '环比')).finding, /基期不同/)
  assert.match(inspect(a, same.replace('本科生', '研究生')).finding, /对象不同/)
  assert.equal(inspect(a, same.replace('东区', '西区')).source, '')
  assert.equal(inspect('气温同比上升。', '原材料价格同比下降。').weight, 0)
  assert.equal(inspect('Version 2025 study', 'N = 40').left.sample, '')
  assert.equal(inspect('Version 2025 study', 'N = 40').right.sample, 'N = 40')
  const limited = '凭借阅证可进入图书馆。'
  const broad = '图书馆向全体读者开放。'
  for (const [first, second] of [
    [limited, broad],
    [broad, limited],
    ['持预约码未能进场。', '剧场面向公众开放。'],
  ]) {
    const note = inspect(first, second)
    assert.match(note.finding, /准入条件/)
    assert.doesNotMatch(note.finding, /能进入/)
    assert.ok(note.weight > 0)
  }
  for (const [first, second] of [
    [limited, broad.replace('图书馆', '体育馆')],
    ['员工工牌丢失。', '数据已开放。'],
    [limited, '本次资料向公众开放。'],
  ]) {
    const note = inspect(first, second)
    assert.match(note.finding, /暂未发现可比结论/)
    assert.equal(note.weight, 0)
  }
})
test('restricted or updated entry stops display, adding, report and reattachment', () => {
  const { p, entries } = fixture()
  for (const state of [
    { archived: true },
    { local: true },
    { verify: true },
    { version: 2 },
    { sourceRevision: 2 },
  ]) {
    const next = [entries[0], { ...entries[1], ...state }]
    assert.equal(excerpt(next, p.preview[1]), undefined)
    assert.throws(() => includeInReport(p, next))
    assert.throws(() => addEvidence(p, next, p.preview))
  }
  assert.equal(excerpt(entries, { ...p.preview[0], detached: true }), undefined)
})
test('active recall contains no borrowed text, preserves one-step help and only delays independent success', () => {
  const e = initial('离散时序', { text: '机会成本是选择一种方案时放弃的最佳替代收益。' })
  const p = beginRetrieval(anchor(e), '', [terms(e.text)[0]])
  const now = new Date('2026-04-03T16:05:00').getTime()
  const answer = answerOf(e.text, p.retrieval)
  assert.equal(answer, '机会成本')
  assert.ok(!masked(e.text, p.retrieval).includes(answer))
  let r = checkWord(e.text, { ...p.retrieval, hint: true, typed: answer }, now)
  assert.equal(r.log[0].help, true)
  assert.deepEqual(needPractice(r), [0])
  assert.equal(r.cues[0].due, day(now))
  assert.equal(checkWord(e.text, r, now), r)
  r = checkWord(e.text, { ...retryWord(r), mode: 'card', typed: answer }, now)
  assert.equal(r.cues[0].due, addDays(day(now), 1))
  assert.equal(r.log[0].help, false)
  assert.deepEqual(needPractice(r), [])
  r = checkWord(e.text, { ...retryWord(r), typed: answer }, now + 86400000)
  assert.equal(r.cues[0].due, addDays(day(now), 4))
  assert.ok(!JSON.stringify(r).includes(answer))
  assert.ok(projectsSchema.safeParse(saveProject(emptyProjects(), { ...p, retrieval: r })).success)
})
test('route works only on listed items, switches to cards without losing the missed place', () => {
  const text = '步骤依次是取样、测量、复核。'
  const words = ordered(text)
  assert.deepEqual(
    words.map((x) => text.slice(x.begin, x.end)),
    ['取样', '测量', '复核'],
  )
  assert.deepEqual(ordered('一段没有顺序的普通话。'), [])
  const p = beginRetrieval(anchor(initial('材料', { text })), '', words, 'route')
  let r = checkWord(text, { ...p.retrieval, typed: '错' })
  r = checkWord(text, { ...retryWord(r, 1), typed: '测量', mode: 'card' })
  assert.deepEqual(needPractice(r), [0])
  assert.equal(r.log[1].mode, 'route')
})
test('a highlighted occurrence survives repeated text, blank paragraphs, cross-line ranges and emoji', () => {
  const source = '第一句又出现。\n\n  第一句又出现。\n  第三句又出现。'
  const begin = source.indexOf('又出现', source.indexOf('\n'))
  const end = begin + 3
  assert.deepEqual(pinpoint(source, { source, begin, end }), {
    segment: 1,
    word: { begin: 3, end: 6 },
    spansLines: false,
  })
  const all = pinpoint(source, { source, begin, end: source.length })
  assert.equal(all.segment, 1)
  assert.equal(all.spansLines, true)
  assert.equal(all.word, undefined)
  assert.equal(pinpoint('已换文字', { source, begin, end }), undefined)
  assert.equal(pinpoint(source, { source, begin, end: source.length + 1 }), undefined)
  assert.equal(selectedWord('小🧭在地图上', 1, 2), undefined)
  assert.deepEqual(selectedWord('小🧭在地图上', 1, 3), { begin: 1, end: 3 })
  assert.equal(selectedWord('  。', 0, 3), undefined)
})
test('ordinary enumerations never suggest a route and explicit sequences retain exact offsets', () => {
  for (const text of [
    '苹果、梨子、香蕉。',
    '第一个、第三个、第二个。',
    '步骤的好处、成本、局限。',
  ]) {
    assert.deepEqual(ordered(text), [])
  }
  for (const text of [
    '流程：预习，提问，复盘。',
    '预习→提问→复盘。',
    '第一步预习、第二步提问、第三步复盘。',
  ]) {
    assert.deepEqual(
      ordered(text).map((w) => text.slice(w.begin, w.end)),
      ['预习', '提问', '复盘'],
    )
  }
})
test('new day hides the last result on any route, prioritizes overdue cues and preserves unfinished attempts', () => {
  const text = '流程：预习，提问，复盘。'
  const start = new Date('2026-05-03T15:00:00').getTime()
  const today = day(start),
    tomorrow = addDays(today, 1)
  const p = beginRetrieval(anchor(initial('材料', { text })), '', ordered(text), 'route')
  let r = checkWord(text, { ...p.retrieval, typed: '预习' }, start)
  r = checkWord(text, { ...retryWord(r, 1), typed: '提问', hint: true }, start)
  r = checkWord(text, { ...retryWord(r, 2), typed: '复盘' }, start)
  assert.equal(onOpen(r, false, today), r)
  assert.equal(onOpen(r, true, today).active, 1)
  const next = onOpen(r, false, tomorrow)
  assert.equal(next.revealed, false)
  assert.equal(next.active, 1)
  assert.equal(next.hint, false)
  assert.equal(next.log.length, 3)
  const drafted = { ...next, hint: true, typed: '一半' }
  assert.equal(onOpen(drafted, true, tomorrow), drafted)
  const paused = { ...r, cues: r.cues.map((w) => ({ ...w, due: '' })) }
  assert.equal(onOpen(paused, false, tomorrow), paused)
})
test('local pause estimate omits edge silence and abstains on a weak recording', () => {
  const pcm = new Float32Array(16000 * 2)
  assert.equal(pauseEstimate(pcm, 16000), null)
  pcm.fill(0.4, 2400, 8000)
  pcm.fill(0.2, 17000, 24000)
  assert.equal(pauseEstimate(pcm, 16000), 1)
  const p = createProject('skill', '改善一次停顿')
  const a = { ...p.draft, condition: '完整演讲' },
    b = createProject('skill').draft
  const task = { ...p, rounds: [a, b] }
  const r = rehearsalFor(task, a, b, 200, 3200)
  assert.equal(r.fromB, 3200)
  assert.match(rehearsalStep(task, r).draft.condition, /8 秒/)
  assert.equal(rehearsalStep(task, r, true).draft.condition, '完整演讲')
  const band = { start: 200, end: 1200 }
  const noisy = flagNoise(a, band)
  assert.equal(hasNoise(noisy, { start: 1199, end: 2200 }), true)
  assert.equal(hasNoise(noisy, { start: 1200, end: 2200 }), false)
  assert.equal(flagNoise(noisy, band).noise.length, 1)
  assert.equal(hasNoise(flagNoise(noisy, band, true), band), false)
  assert.throws(() => flagNoise(a, { start: 1, end: 1 }))
  const slow = { ...r, slow: true }
  assert.match(rehearsalStep(task, slow).draft.condition, /慢练 0.75×/)
  assert.equal(rehearsalStep(task, slow, true).rehearsal.slow, false)
})
