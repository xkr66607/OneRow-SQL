import test from 'node:test'
import assert from 'node:assert/strict'
import { day, addDays, fresh, initial, recordSchema, stateSchema } from '../src/model.ts'
import { retire } from '../src/recall.ts'
import { masked, terms, lessonFor, sameTopic } from '../src/retrieval.ts'
import { updatePrivate, privateDue, practiceState, currentCue } from '../src/private-cues.ts'
import { emptyCheck, project, reconcile } from '../src/replica.ts'
import { pack, unpack, mergeArchive } from '../src/backup.ts'
import { readAndroid } from '../src/phone.ts'
import { catalog } from '../src/catalog.ts'
import { selectCourse, sealCourse, readCourse } from '../src/course-file.ts'
import { canSeedPad, createPad, recovery, openKey, writePad, decode, aad } from '../src/pad-sync.ts'

const text = '单一产品下，单位边际贡献＝单价－单位变动成本。'
const t = { segment: 0, ...terms(text)[0] }
const now = new Date(2026, 2, 1, 12).getTime()
const today = day(now)
const original = initial('单位边际贡献如何计算？', { text, local: true })
const shelf = (...entries) => ({ ...fresh(), entries })
const mark = (entry, typed = '单位边际贡献', at = now) =>
  updatePrivate(entry, t, { type: 'answer', typed }, at)
const saved = mark(original)
const cue = (e) => currentCue(e, t)

test('whole terms, offsets and course preferences distinguish equal lesson numbers', () => {
  for (const s of [
    text,
    '单位边际贡献等于单价减去单位变动成本。',
    '前置条件，单位边际贡献 = 单价 - 单位变动成本。',
  ]) {
    assert.deepEqual(
      terms(s)
        .slice(0, 3)
        .map((x) => s.slice(x.begin, x.end)),
      ['单位边际贡献', '单价', '单位变动成本'],
    )
  }
  const a = 'course:enterprise~6.2'
  assert.deepEqual(lessonFor(a), { course: 'enterprise', lesson: '6.2' })
  assert.equal(sameTopic(a, 'course:enterprise~9.1'), true)
  assert.equal(sameTopic(a, 'course:logic~6.2'), false)
  assert.equal(sameTopic(a, '6.2'), false)
  assert.equal(lessonFor('course:enterprise~/../9.1'), null)
})

test('private hint survives reload, answers and free text never enter the review state', () => {
  const helped = updatePrivate(original, t, { type: 'help' }, now)
  const back = recordSchema.parse(JSON.parse(JSON.stringify(helped)))
  assert.equal(cue(back).hint, true)
  assert.equal(privateDue([back], today)[0].id, original.id)
  assert.ok(!masked(text, practiceState(cue(back))).includes('单位边际贡献'))
  const used = mark(back)
  assert.deepEqual(cue(used).log, [{ at: now, help: true, right: true }])
  assert.equal(cue(used).due, today)
  const wrong = mark(used, '不要保存这行输入', now + 1)
  assert.equal(cue(wrong).log[0].right, false)
  assert.doesNotMatch(JSON.stringify(wrong), /不要保存这行输入/)
  assert.doesNotMatch(JSON.stringify(wrong.privateRecall), /单位边际贡献|typed|answer|text/)
  assert.equal(wrong.attempts.length, 0)
  assert.deepEqual(wrong.due, original.due)
  assert.equal(privateDue([wrong], today).length, 1)
  assert.equal(
    recordSchema.safeParse({
      ...wrong,
      privateRecall: { ...wrong.privateRecall, typed: 'unexpected' },
    }).success,
    false,
  )
})

test('private schedule advances on a later day, preserves custom dates and erases one cue', () => {
  assert.equal(cue(saved).due, addDays(today, 1))
  assert.equal(privateDue([saved], today).length, 0)
  const delayed = mark(saved, '单位边际贡献', now + 86400000)
  assert.equal(cue(delayed).due, addDays(today, 4))
  const custom = updatePrivate(delayed, t, { type: 'date', due: addDays(today, 9) })
  const again = mark(custom, '单位边际贡献', now + 86400001)
  assert.equal(cue(again).due, addDays(today, 9))
  const cancelled = updatePrivate(again, t, { type: 'date', due: '' })
  assert.deepEqual(privateDue([cancelled], addDays(today, 20)), [])
  const another = { segment: 0, ...terms(text)[1] }
  const two = updatePrivate(cancelled, another, { type: 'help' }, now)
  const one = updatePrivate(two, t, { type: 'remove' })
  assert.equal(one.privateRecall.cues.length, 1)
  assert.equal(one.privateRecall.cues[0].begin, another.begin)
  assert.equal(updatePrivate(one, another, { type: 'remove' }).privateRecall, undefined)
  let many = saved
  for (let i = 0; i < 45; i++) many = mark(many, '错误', now + i)
  assert.equal(cue(many).log.length, 40)
})

test('releasing, replacing, archiving or losing the original revokes private cues', () => {
  assert.ok(retire(saved, { ...saved, note: '保留我的批注' }).privateRecall)
  assert.equal(retire(undefined, saved).privateRecall, undefined)
  for (const patch of [
    { local: false },
    { verify: true },
    { archived: true },
    { text: '已修订' },
    { version: 2 },
    { sourceRevision: 2 },
    { id: crypto.randomUUID() },
  ]) {
    const e = retire(saved, { ...saved, ...patch })
    assert.equal(e.privateRecall, undefined)
    assert.equal(privateDue([e], addDays(today, 10)).length, 0)
  }
  assert.throws(() => mark({ ...saved, local: false }))
  assert.throws(() => updatePrivate(saved, { ...t, segment: 199 }, { type: 'help' }))
})

test('private cues stay out of encrypted archive, course backup and Android text import', async () => {
  const key = 'synthetic-private-review'
  const lib = stateSchema.parse(shelf(saved))
  const arc = await unpack(await pack(lib, key), key)
  assert.equal(arc.library.entries[0].privateRecall, undefined)
  assert.equal(arc.library.entries[0].local, true)
  assert.equal(mergeArchive(lib, arc).added, 0)
  assert.equal(
    mergeArchive(fresh(), { ...arc, library: lib }).next.entries[0].privateRecall,
    undefined,
  )
  const c = catalog[0]
  const row = selectCourse({ ...lib.study, privateRecall: saved.privateRecall }, c, true)
  const restored = await readCourse(c, await sealCourse(row, key), key)
  assert.doesNotMatch(JSON.stringify(restored), /privateRecall|单位边际贡献/)
  await assert.rejects(() => sealCourse({ ...row, privateRecall: saved.privateRecall }, key))
  const base = {
    id: crypto.randomUUID(),
    kind: 'NOTE',
    course: '测试',
    question: '练习题',
    source: '未含私有记录。',
    answer: '',
    hint: '',
    created: now,
    touched: now,
    version: 1,
    sample: false,
    hidden: false,
    protected: false,
    status: 'LOCAL',
    blockedBy: [],
    chat: [],
    draft: null,
    memo: '',
    note: '',
    reviewSource: false,
    anchor: { image: '', document: '', recording: '', page: 1, pageCount: 1, markMs: 0 },
    attempts: [],
    plans: [],
    revisions: [],
  }
  const mobile = await readAndroid(
    new Blob([
      JSON.stringify({
        format: 'shiwen-text-v1',
        entries: [base, { ...base, id: crypto.randomUUID(), privateRecall: saved.privateRecall }],
      }),
    ]),
  )
  assert.equal(mobile.entries.length, 1)
  assert.equal(mobile.skipped, 1)
})

test('private cues cannot travel through sync, browser, mobile or envelope extensions', async () => {
  const lib = shelf(saved)
  assert.equal(project(lib).rows.size, 0)
  assert.equal((await reconcile(lib, new Map(), emptyCheck())).merged.size, 0)
  const stale = { ...saved, local: false }
  const key = 'n/' + stale.id
  const wire = (await reconcile(shelf(stale), new Map(), emptyCheck())).merged
  assert.doesNotMatch(wire.get(key), /privateRecall/)
  const clean = JSON.parse(wire.get(key))
  for (const patch of [
    { privateRecall: saved.privateRecall },
    { browser: JSON.stringify(stale) },
    { mobile: JSON.stringify({ privateRecall: saved.privateRecall }) },
  ])
    await assert.rejects(() =>
      reconcile(fresh(), new Map([[key, JSON.stringify({ ...clean, ...patch })]]), emptyCheck()),
    )
  assert.equal(
    (await reconcile(fresh(), wire, emptyCheck())).next.entries[0].privateRecall,
    undefined,
  )
})

test('draft handoff sends only the allowlisted fields, even for extra local metadata', async (ctx) => {
  assert.equal(canSeedPad(saved), false)
  assert.equal(canSeedPad({ ...saved, local: false }), false)
  assert.equal(canSeedPad({ ...saved, local: false, privateRecall: undefined }), true)
  const key = await openKey(recovery())
  const s = { url: 'http://127.0.0.1:1', user: crypto.randomUUID() }
  const clean = { ...createPad('浏览器'), title: '普通摘录', body: '无私有字段' }
  let sent
  ctx.mock.method(globalThis, 'fetch', async (_, init) => {
    sent = JSON.parse(init.body)
    return new Response(JSON.stringify({ rev: 1, updated: now }))
  })
  await writePad(
    { s, key, capability: 'test' },
    { item: { ...clean, privateRecall: saved.privateRecall }, base: 0, op: crypto.randomUUID() },
  )
  assert.deepEqual(JSON.parse(await decode(key, aad(s.user, clean.id, 1), sent.box)), clean)
})
