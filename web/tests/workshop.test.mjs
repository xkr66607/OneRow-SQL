import { test } from 'node:test'
import assert from 'node:assert/strict'
import { initial, fresh, stateSchema } from '../src/model.ts'
import { pack, unpack, mergeArchive } from '../src/backup.ts'
import { topics, problem } from '../src/catalog.ts'
import {
  emptyStudy,
  practice,
  attach,
  revise,
  finish,
  independent,
  reasoned,
  recalls,
  reminder,
  eraseBatch,
  combine,
  consult,
} from '../src/study.ts'
import {
  emptyProjects,
  projectsSchema,
  createProject,
  saveProject,
  eraseProject,
  mergeProjects,
  relatedRounds,
  remember,
  missing,
  cardOrder,
  addRound,
  changeCue,
  compare,
  anchor,
  lookup,
  relation,
  report,
} from '../src/studio.ts'

const today = '2026-12-18',
  nextDay = '2026-12-19',
  after = '2026-12-20'
function attempt(s, topic, day, basis = 'yes') {
  const x = practice(s, topic, day !== today, day),
    q = problem(x.ids[0])
  const patch = { answers: [q.answer] }
  if (q.basis)
    patch.basis = basis === 'yes' ? q.basis.answer : basis === 'no' ? (q.basis.answer + 1) % 3 : -1
  const a = revise(attach(s, x), x, patch)
  return finish(a, x.id, day)
}
test('all 30 transfer questions check a separate reason. Correct guesses, stale or missing reasons are not delayed success', () => {
  for (const t of topics) {
    const a = attempt(emptyStudy(), t, today)
    const fail = attempt(a, t, nextDay, 'no')
    const skip = attempt(a, t, nextDay, 'skip')
    const pass = attempt(a, t, nextDay)
    assert.ok(independent(pass, t.id))
    assert.equal(independent(fail, t.id), undefined)
    assert.equal(independent(skip, t.id), undefined)
    const b = attempt(fail, t, after)
    assert.ok(independent(b, t.id))
    assert.notEqual(b.records[0].question, fail.records[0].question)
    const r = b.records[0]
    assert.ok(reasoned(r))
    assert.equal(reasoned({ ...r, proof: { ...r.proof, key: '替换', selected: '替换' } }), false)
    assert.equal(b.records[0].proof.prompt, problem(r.question).basis.prompt)
  }
})
test('consulting in another view suppresses independent credit without opening the next hint', () => {
  const t = topics[0]
  const a = attempt(emptyStudy(), t, today)
  const seen = consult(a, [t.id], nextDay)
  const x = practice(seen, t, true, nextDay)
  assert.ok(x.consulted && x.help[0] && !x.hinted)
  const retest = attempt(seen, t, nextDay)
  assert.ok(retest.records[0].consulted && !retest.records[0].hinted)
  assert.equal(independent(retest, t.id), undefined)
  const later = reminder(a, t.id, after)
  assert.equal(recalls(later, nextDay).length, 0)
  assert.equal(recalls(later, after).length, 1)
  assert.equal(recalls(reminder(later, t.id, null), after).length, 0)
  assert.equal(recalls(reminder(later, t.id), nextDay).length, 1)
})
test('removing a disputed answer also removes the last reason and blocks resurrection or double counts', () => {
  const t = topics[0],
    a = attempt(emptyStudy(), t, today)
  const r = a.records[0]
  const disputed = {
    ...a,
    flags: [{ reason: '私下核实', question: r.question, edition: r.edition, at: r.at }],
  }
  const deleted = eraseBatch(disputed, r.batch)
  const b = combine(deleted, disputed)
  assert.equal(b.records.length, 0)
  assert.equal(b.flags.length, 0)
  const changed = { ...a, records: [{ ...r, id: crypto.randomUUID() }] }
  assert.deepEqual(combine(a, changed).records, a.records)
})
test('context change preserves old trials while blocking a stale mnemonic application', () => {
  const base = createProject('memory')
  const wrong = remember({ ...base, phase: 'clue' }, 1)
  assert.deepEqual(missing(wrong), [0])
  assert.strictEqual(remember(wrong, 0), wrong)
  const cards = { ...wrong, style: 'cards', locked: false, phase: 'blind' }
  assert.deepEqual(cardOrder(cards), cardOrder(structuredClone(cards)))
  assert.deepEqual([...cardOrder(cards)].sort(), [0, 1, 2])
  const right = remember(cards, 0)
  assert.deepEqual(missing(right), [])
  const next = {
    ...right,
    ...changeCue(right, 0, 'name', '另一个名称'),
    locked: false,
    phase: 'setup',
  }
  assert.equal(next.version, 2)
  assert.equal(next.log.length, 2)
  assert.ok(next.needsCheck)
  const quiz = { ...next, phase: 'apply', reason: '理由' }
  assert.strictEqual(remember(quiz, 1), quiz)
  assert.ok(remember({ ...quiz, needsCheck: false }, quiz.answer).log[0].right)
  assert.equal(changeCue(base, 0, 'object', '一束光').needsCheck, false)
})
test('malformed projects cannot promote stale results or repeat round ids', () => {
  const p = createProject('memory')
  const trial = remember({ ...p, phase: 'clue' }, 1)
  for (const bad of [
    { ...p, locked: true },
    { ...trial, log: [{ ...trial.log[0], right: true }] },
    { ...p, rounds: [p.draft, p.draft] },
    { ...p, pair: [crypto.randomUUID()] },
  ]) {
    assert.throws(() => projectsSchema.parse(saveProject(emptyProjects(), bad)))
  }
  const active = saveProject(emptyProjects(), trial)
  assert.deepEqual(projectsSchema.parse(active), active)
  assert.throws(() => projectsSchema.parse({ ...active, list: [trial, trial] }))
  const gone = eraseProject(active, trial.id)
  assert.equal(mergeProjects(gone, active).list.length, 0)
  assert.throws(() => saveProject(gone, trial))
})
test('contrast remains attached to the chosen pair after insertions and reports missing attempts', () => {
  let p = createProject('skill', '只练第六小节')
  for (const text of ['a', 'b', 'c', 'd']) {
    p = addRound(p, { ...p.draft, condition: '80 拍', body: text, review: '自评' })
  }
  const [a, b, c, d] = p.rounds
  assert.equal(compare(a, b).changes.length, 1)
  assert.match(compare(a, { ...c, uncertain: true }).message, /无法判断/)
  assert.match(compare(a, { ...d, condition: '60 拍' }).message, /条件不同/)
  assert.match(compare(a, { ...d, help: true }).message, /帮助/)
  const q = { ...createProject('research'), parent: p.id, pair: [a.id, c.id] }
  assert.deepEqual(relatedRounds(q, p), [a, c])
  assert.deepEqual(relatedRounds(q, { ...p, rounds: [b, c, d] }), [undefined, c])
  const list = saveProject(saveProject(emptyProjects(), p), q)
  const after = eraseProject(list, p.id).list[0]
  assert.equal(after.parent, '')
  assert.deepEqual(after.pair, [])
})
test('pinned excerpts require the precise version, generation and access status. Reports omit bodies and upstream identifiers', () => {
  const e = initial('历史研究', { text: '同一份信。原件内容。' })
  const pin = anchor(e, 1)
  assert.equal(lookup([e], pin), e)
  for (const v of [
    { local: true },
    { verify: true },
    { archived: true },
    { sourceRevision: 2 },
    { version: 2 },
  ])
    assert.equal(lookup([{ ...e, ...v }], pin), undefined)
  let p = createProject('research', '两个结论', '', pin)
  p = addRound(p, { ...p.draft, family: '馆藏 A', review: '原件批注', extent: '仅摘要' })
  p = addRound(p, { ...p.draft, body: '私下摘记', family: '馆藏 Ａ' })
  assert.match(relation(...p.rounds), /同源/)
  const out = report({
    ...p,
    alternative: '其他原因',
    checks: [{ at: 10, action: '查证', outcome: '推翻原判断', state: '假设被推翻' }],
  })
  assert.match(out, /仅摘要/)
  assert.match(out, /推翻原判断/)
  assert.doesNotMatch(out, /私下摘记|原件批注|馆藏|原件内容/)
  assert.ok(!out.includes(e.id))
})
test('encrypted archive roundtrip preserves project drafts and recall proof, repeated merge and deletion are safe', async () => {
  const x = fresh()
  const p = createProject('research', '待核对')
  p.draft.body = '合成摘要'
  x.projects = saveProject(x.projects, p)
  x.study = attempt(attempt(emptyStudy(), topics[0], today), topics[0], nextDay)
  const key = 'fixture-only-2026'
  const file = await pack(x, key)
  const archived = await unpack(file, key)
  const imported = mergeArchive(fresh(), archived).next
  assert.ok(independent(imported.study, 'lin1'))
  assert.equal(imported.projects.list[0].draft.body, '合成摘要')
  assert.deepEqual(
    stateSchema.parse(mergeArchive(imported, archived).next),
    stateSchema.parse(imported),
  )
  imported.projects = eraseProject(imported.projects, p.id)
  assert.equal(mergeArchive(imported, archived).next.projects.list.length, 0)
})

test('same-number edits in independent backups cannot rebind evidence, even after restore again', () => {
  const a = initial('讲义', { text: '两个版本。旧版本论据。' })
  const b = { ...a, text: '两个版本。其他作者的论据。' }
  const p = createProject('research', '保留笔记', '', anchor(a, 1))
  p.draft.body = '独立批注'
  const d = { ...fresh(), entries: [a], projects: saveProject(emptyProjects(), p) }
  const archive = { library: d, blobs: new Map() }
  const clean = mergeArchive(fresh(), archive)
  assert.equal(clean.detached, 0)
  assert.equal(lookup(clean.next.entries, clean.next.projects.list[0].origin)?.text, a.text)
  const result = mergeArchive({ ...fresh(), entries: [b] }, archive)
  assert.equal(result.detached, 2)
  assert.equal(result.conflicts, 1)
  const draft = result.next.projects.list[0].draft
  assert.equal(draft.body, '独立批注')
  assert.equal(lookup(result.next.entries, draft.ref), undefined)
  const again = mergeArchive(fresh(), { library: stateSchema.parse(result.next), blobs: new Map() })
  assert.equal(lookup([a], again.next.projects.list[0].origin), undefined)
  assert.equal(mergeArchive(result.next, archive).added, 0)
  const missing = mergeArchive(
    { ...fresh(), entries: [a] },
    { library: { ...d, entries: [] }, blobs: new Map() },
  )
  assert.equal(lookup(missing.next.entries, missing.next.projects.list[0].origin), undefined)
})
test('restoring inquiry keeps only the original pair of trials, and an older backup cannot undo project removal', () => {
  const x = createProject('skill', '节奏')
  const y = addRound(x, { ...x.draft, body: '第一版', condition: '慢速', review: '抢拍' })
  const p = addRound(y, { ...y.draft, body: '第二版', condition: '减速', review: '好转' })
  const q = { ...createProject('research', '变化'), parent: p.id, pair: p.rounds.map((r) => r.id) }
  const saved = { ...fresh(), projects: saveProject(saveProject(emptyProjects(), p), q) }
  const local = {
    ...fresh(),
    projects: saveProject(emptyProjects(), {
      ...p,
      rounds: p.rounds.map((r) => ({ ...r, body: '另一个版本' })),
    }),
  }
  const out = mergeArchive(local, { library: saved, blobs: new Map() })
  assert.equal(out.detached, 1)
  assert.equal(out.next.projects.list.find((v) => v.id === q.id).parent, '')
  const deleted = { ...saved, projects: eraseProject(saved.projects, q.id) }
  const clean = mergeArchive(fresh(), { library: deleted, blobs: new Map() })
  const retry = mergeArchive(clean.next, { library: saved, blobs: new Map() })
  assert.deepEqual(retry.next.projects.removed, [q.id])
  assert.equal(retry.next.projects.list.length, 1)
})
