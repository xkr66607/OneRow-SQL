import { test } from 'node:test'
import { strict as a } from 'node:assert'
import { fresh, initial } from '../src/model.ts'
import { anchor, createProject, draft } from '../src/studio.ts'
import { rehearsalStep, originalCondition } from '../src/rehearsal.ts'
import {
  practicePair,
  practiceFacts,
  practiceWork,
  editablePractice,
} from '../src/practice-record.ts'
import { participation, proofGap, publicText, publicRoles } from '../src/portfolio-tools.ts'
import {
  blankGrowth,
  sources,
  putWork,
  inspect,
  credited,
  toFile,
  importWorks,
} from '../src/trail.ts'
import example from './practice-profile.json' with { type: 'json' }

const original = '原速 · 同一句',
  piece = '慢练 0.75× · 片段 · 2 秒 · 停顿 · ' + original
const entries = [1, 2, 3, 4].map((i) => {
  const id = crypto.randomUUID()
  return initial('本人录音 337', {
    course: '实践训练',
    kind: 'audio',
    text: '私人字幕 642',
    sourceName: '个人录音',
    media: {
      kind: 'audio',
      id,
      name: '练习-' + id.slice(0, 8) + '.webm',
      page: 1,
      pages: 1,
      angle: 0,
      rects: [],
      at: 0,
      end: i === 3 ? 2000 : 6000,
    },
  })
})
const rounds = entries.map((x, i) => ({
  ...draft(),
  at: 10 + i,
  review: '仅本人反馈 257',
  condition: i === 2 ? piece : original,
  ref: anchor(x),
  noise: i === 1 ? [{ start: 0, end: 1000 }] : [],
}))
const plan = {
  a: rounds[0].id,
  b: rounds[1].id,
  duration: 2,
  fromA: 0,
  fromB: 0,
  target: '停顿',
  stage: 'whole',
}
const p = { ...createProject('skill', '受限视频 443', '精听跟读'), rounds, rehearsal: plan }
const make = (x = p, rows = entries) => {
  const base = fresh()
  return { ...base, entries: rows, projects: { ...base.projects, list: [x] } }
}
const proof = (d) => sources(d).find((x) => x.ref.kind === '项目' && x.ref.id === p.id)
const shelf = make()
const link = proof(shelf)
test('slow drill and noisy overlap are scoped to the selected comparison, choosing a slow round again recovers the whole condition', () => {
  const earlier = { ...p, rounds: rounds.slice(0, 3) }
  const preferred = { ...plan, a: rounds[1].id, b: rounds[2].id, duration: 1, stage: 'align' }
  const restored = { ...p, rehearsal: preferred }
  a.deepEqual(practicePair(restored), { first: 1, last: 2 })
  const marked = practiceFacts(restored, make(restored))
  a.ok(marked.noise && marked.slow && !marked.retake)
  const shifted = { ...restored, rehearsal: { ...preferred, fromA: 1000 } }
  const clear = practiceFacts(shifted, make(shifted))
  a.ok(clear.outside && !clear.noise && clear.local)
  a.equal(practiceFacts(earlier, make(earlier)).retake, false)
  a.equal(link.practice.retake, true)
  a.ok(!link.practice.noise && !link.practice.slow && !link.practice.local)
  a.equal(link.practice.parts, 1)
  a.equal(link.practice.noisyVersions, 1)
  const replay = { ...plan, a: rounds[2].id, b: rounds[3].id, slow: true }
  a.equal(rehearsalStep(p, replay, false).draft.condition, piece)
  a.equal(rehearsalStep(p, replay, true).draft.condition, original)
  a.equal(rehearsalStep(p, replay, true).rehearsal.slow, false)
  a.equal(originalCondition('片段 · 8 秒 · 语速 · ' + piece), original)
  a.equal(originalCondition('片段 7 · 自己填写的速度'), '片段 7 · 自己填写的速度')
  const pending = { ...p, rounds: rounds.slice(0, 2) }
  a.equal(practiceFacts(pending, make(pending)).retake, false)
})
test('manual participation must be chosen, no self-report counts as a passed competency or duplicate achievement', () => {
  const one = practiceWork(link, undefined, '独立完成')
  const step = { label: '对照', task: '复核', check: '独立完成', proof: one.id }
  const path = { goal: '表达训练', steps: [step] }
  const g = putWork(blankGrowth(), one)
  a.equal(participation(one, link), '自评记录')
  a.deepEqual(credited(path, g, [link]), [])
  a.ok(proofGap(path, { ...step, check: '核对' }, one, link))
  const helped = proof(
    make({ ...p, rounds: rounds.map((r, i) => (i === 3 ? { ...r, help: true } : r)) }),
  )
  a.throws(() => practiceWork(helped, undefined, '独立完成'))
  a.throws(() => practiceWork(link, undefined, ''))
  a.equal(inspect(one, [helped]).ok, false)
  a.throws(() => publicText([one], [helped], {}))
  a.equal(participation(practiceWork(helped, undefined, '有提示'), helped), '有辅助')
  const again = practiceWork(link, one, '借助 AI')
  a.equal(again.id, one.id)
  a.equal(putWork(g, again).works.length, 1)
  for (const old of [
    { ...one, revoked: true },
    { ...one, term: '私人学期' },
    { ...one, imported: true },
    { ...one, title: '另有手写说明' },
  ]) {
    a.equal(editablePractice(old), false)
    a.throws(() => practiceWork(link, old, '独立完成'))
  }
})
test('removed, stale, restricted, unrelated recordings and a repeated media key cannot revive proof', () => {
  const one = practiceWork(link, undefined, '独立完成')
  const last = entries[3]
  const change = (option) => make(p, [...entries.slice(0, -1), { ...last, ...option }])
  const repeat = make({
    ...p,
    rounds: [...rounds.slice(0, -1), { ...rounds[3], ref: rounds[0].ref }],
  })
  for (const d of [
    make({ ...p, updated: p.updated + 1 }),
    repeat,
    make(p, entries.slice(1)),
    change({ local: true }),
    change({ course: '课堂' }),
    change({ media: { ...last.media, id: entries[0].media.id } }),
    change({ sourceRevision: 2 }),
    change({ media: { ...last.media, name: '课堂外部录音.webm' } }),
    make({ ...p, archived: true }),
    make({ ...p, rounds: rounds.slice(0, 1) }),
    { ...shelf, blocked: [last.id] },
  ]) {
    const links = sources(d)
    a.equal(inspect(one, links).ok, false)
    a.throws(() => toFile([one], links))
    a.throws(() => publicText([one], links, {}))
  }
})
test('one shared Android and Web fixture; private profile round trip, checked public role, no source or free text', () => {
  const expected = example.works[0]
  const raw = practiceWork(link, undefined, '独立完成', expected.at)
  const item = { ...raw, id: expected.id, term: expected.term }
  a.deepEqual(toFile([item], [link]), example)
  const shared = publicText([item], [link], { [item.id]: '对照两次练习' })
  a.match(shared, /仅自评/)
  a.match(shared, /已按原速条件重录/)
  a.ok(publicRoles(link).includes('记录改进点'))
  a.throws(() => publicText([item], [link], { [item.id]: '泄露原句' }))
  for (const x of [
    '337',
    '642',
    '257',
    '443',
    '练习-',
    '原速 · 同一句',
    p.id,
    ...entries.flatMap((x) => [x.id, x.media.id]),
  ]) {
    a.ok(!JSON.stringify(example).includes(x))
    a.ok(!shared.includes(x))
  }
  const restored = importWorks(blankGrowth(), example).next
  a.equal(inspect(restored.works[0], []).ok, false)
  a.equal(importWorks(restored, example).next.works.length, 1)
})
