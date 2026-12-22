import assert from 'node:assert/strict'
import test from 'node:test'
import { fresh, initial } from '../src/model.ts'
import { emptyTerm, putTask, removeTask, termSchema } from '../src/term.ts'
import { mergeArchive, pack, unpack } from '../src/backup.ts'
import { emptyCheck, project, reconcile } from '../src/replica.ts'
import {
  applyChoice,
  changedPhrases,
  editError,
  editionOn,
  linesOf,
  recordRule,
  ruleSources,
  ruleState,
  scopeTag,
  sourceKey,
} from '../src/effective.ts'

const now = Date.parse('2027-04-16T12:00:00')
const today = '2027-04-16'
const old = initial('旧校规', { text: '原要求。名单须交纸质版。' })
const latest = initial('新版校规', { text: '新要求。名单须交电子版。' })
const task = (title, date, extra = {}) => ({
  id: crypto.randomUUID(),
  title,
  date,
  kind: '交付',
  course: '甲校春季三班',
  time: '14:00',
  place: '',
  person: '',
  prereq: '',
  series: '',
  basis: [{ type: '文字', from: '', version: '', body: '本地安排 ' + title, at: 12 }],
  history: [],
  minutes: 30,
  parts: [],
  done: 0,
  closed: false,
  alert: true,
  quiet: 0,
  updated: 10,
  ...extra,
})
const anchor = task('第二稿', '2027-05-01')
const before = task('第一稿', '2027-04-30')
const after = task('第三稿', '2027-05-10')
const unrelated = task('另一个班', '2027-05-02', { course: '甲校春季四班' })
const reading = task('阅读指南', '2027-05-02', { kind: '阅读' })
const term = termSchema.parse({
  ...emptyTerm(),
  tasks: [before, anchor, after, unrelated, reading],
})
const entries = [old, latest]
const docs = ruleSources(entries, term.tasks)
function pin(id, published, since, line = 1) {
  const { source, kind, version } = docs.find((s) => s.source === id)
  return { source, kind, version, line, published, since }
}
const rule = {
  id: crypto.randomUUID(),
  before: pin(old.id, '2027-01-01', '2027-01-03'),
  after: pin(latest.id, today, anchor.date),
  through: after.date,
  anchor: anchor.id,
  scopeTag: scopeTag(anchor),
  targets: [before.id, anchor.id],
  whole: false,
  enabled: true,
  paused: false,
  verified: now,
  updated: now,
  decisions: [],
}
const state = (r = rule, t = term, sources = docs, at = now) => ruleState(r, t, sources, today, at)

test('scope and effective date are checked on each read, including inclusive boundaries and exact deadline', () => {
  assert.deepEqual(
    state().pending.map((j) => j.t),
    [anchor],
  )
  assert.equal(editionOn(rule, before.date), 'old')
  assert.equal(editionOn(rule, anchor.date), 'new')
  assert.equal(editionOn(rule, after.date), 'new')
  assert.equal(editionOn(rule, '2027-05-11'), null)
  assert.equal(editionOn(rule, '2026-12-31'), null)
  const whole = { ...rule, whole: true, targets: [] }
  const expanded = {
    ...term,
    tasks: [
      ...term.tasks,
      task('已交', '2027-05-04', { done: 1 }),
      task('已取消', '2027-05-04', { closed: true }),
      task('不提示', '2027-05-03', { alert: false }),
      task('临时静默', '2027-05-03', { quiet: now + 100 }),
      task('截止后', '2027-05-11'),
    ],
  }
  assert.deepEqual(
    state(whole, expanded).pending.map((j) => j.t),
    [anchor, after],
  )
  for (const t of [
    { ...term, alarms: false },
    { ...term, hush: today },
  ])
    assert.equal(state(rule, t).pending.length, 0)
  assert.equal(state(rule, term, docs, Date.parse(anchor.date + 'T14:00:00')).pending.length, 0)
  assert.equal(state({ ...rule, after: { ...rule.after, since: '2027-05-03' } }).pending.length, 0)
  assert.match(editError({ ...rule, targets: [unrelated.id] }, term, docs, today), /同课程/)
  assert.throws(() => recordRule(term, undefined, { ...rule, through: before.date }))
  assert.throws(() =>
    recordRule(term, undefined, { ...rule, after: { ...rule.after, since: '2027-02-29' } }),
  )
})

test('choices are bound to the reviewed task; moving it reopens the decision without rewriting notices', () => {
  const kept = applyChoice(state(), anchor, 'old', now)
  assert.equal(state(kept).affected[0].live.action, 'old')
  assert.equal(state(kept).pending.length, 0)
  const undo = applyChoice(state(kept), anchor, 'undo', now)
  const adopted = applyChoice(state(undo), anchor, 'new', now)
  assert.equal(state(adopted).affected[0].live.action, 'new')
  const moved = { ...anchor, updated: 55, date: '2027-05-04' }
  assert.equal(state(adopted, putTask(term, moved)).pending.length, 1)
  assert.equal(state(adopted, putTask(term, { ...moved, date: before.date })).pending.length, 0)
  assert.equal(state(rule, removeTask(term, anchor.id)).pending.length, 0)
  const deferred = applyChoice(state(), anchor, 'later', now)
  assert.equal(state(deferred, term, docs, now + 1000).pending.length, 0)
  assert.equal(state(deferred, term, docs, now + 86400000).pending.length, 1)
  const saved = recordRule(term, undefined, adopted)
  assert.match(editError({ ...rule, id: crypto.randomUUID() }, saved, docs, today), /已登记/)
  assert.equal(
    editError({ ...rule, id: crypto.randomUUID(), targets: [after.id] }, saved, docs, today),
    '',
  )
  assert.deepEqual(saved.tasks, term.tasks)
  assert.throws(() => recordRule(saved, rule, null))
  assert.deepEqual(recordRule(saved, saved.effective[0], null).tasks, term.tasks)
  assert.throws(() => applyChoice(state(), anchor, 'later', Date.parse(anchor.date + 'T13:59:30')))
  for (const r of [
    { ...rule, enabled: false },
    { ...rule, paused: true },
  ]) {
    assert.equal(state(r).pending.length, 0)
    assert.throws(() => applyChoice(state(r), anchor, 'new', now))
  }
})

test('lost, changed, private or disputed cards and hidden ancestors cannot provide an inherited quote', () => {
  for (const e of [
    { ...latest, archived: true },
    { ...latest, verify: true },
    { ...latest, local: true },
    { ...latest, version: 2 },
    { ...latest, sourceRevision: 3 },
    { ...latest, text: '新要求。名单改交纸质版。' },
    { ...latest, attempts: [{ dispute: '复核中' }] },
    null,
  ]) {
    const pending = state(rule, term, ruleSources([old, e].filter(Boolean), term.tasks))
    assert.equal(pending.after, undefined)
    assert.equal(pending.before.text, '名单须交纸质版。')
    assert.equal(pending.pending.length, 0)
    assert.throws(() => applyChoice(pending, anchor, 'new', now))
  }
  const parent = initial('上游资料')
  const child = { ...latest, upstream: [parent.id] }
  for (const hidden of [[], [{ ...parent, local: true }], [{ ...parent, upstream: [child.id] }]]) {
    assert.equal(
      state(rule, term, ruleSources([old, child, ...hidden], term.tasks)).after,
      undefined,
    )
  }
})

test('only standalone typed notices are selectable; duplicate or silently edited references fail closed', () => {
  const byNotice = { ...rule, after: pin(anchor.id, today, anchor.date, 0) }
  assert.equal(state(byNotice).after.text, '本地安排 第二稿')
  const basis = anchor.basis[0]
  const altered = ruleSources(entries, [{ ...anchor, basis: [{ ...basis, body: '改规则' }] }])
  assert.equal(state(byNotice, term, altered).after, undefined)
  const filtered = ruleSources(
    [],
    [
      {
        ...anchor,
        basis: [
          basis,
          basis,
          {
            ...basis,
            type: '其他',
            version: 'manual-school-receipt-v1',
            body: '本人摘记学校平台状态 · 已接收',
          },
          { ...basis, from: old.id, body: '旧引用' },
          { ...basis, type: '录音', body: '未经确认的音频' },
        ],
      },
    ],
  )
  assert.equal(filtered.length, 0)
  assert.notEqual(sourceKey(byNotice.after), sourceKey(rule.after))
  assert.deepEqual(changedPhrases('名单须交纸质版。', '名单须交电子版。'), {
    prefix: '名单须交',
    old: '纸质',
    fresh: '电子',
    suffix: '版。',
  })
  assert.equal(changedPhrases('第😀版', '第😃版').old, '😀')
  assert.equal(changedPhrases('交稿', '提前交稿').old, '')
  assert.deepEqual(
    linesOf('😀'.repeat(321)).map((s) => Array.from(s).length),
    [320, 1],
  )
})

test('sync changes re-evaluate the exact scope and do not upload, replace or enable local subscriptions', async () => {
  const saved = recordRule(term, undefined, { ...rule, whole: true, targets: [] })
  const original = { ...fresh(), entries, term: saved }
  assert.deepEqual(project(original).rows, project({ ...original, term }).rows)
  const baseline = await reconcile(original, new Map(), emptyCheck())
  const remote = new Map(baseline.merged)
  remote.set('t/tasks/' + anchor.id, JSON.stringify({ ...anchor, course: unrelated.course }))
  const back = await reconcile(original, remote, { seen: baseline.seen, op: '', rev: 1 })
  assert.equal(back.next.term.effective.length, 1)
  const revised = state(back.next.term.effective[0], back.next.term)
  assert.match(revised.error, /范围已变/)
  assert.equal(revised.pending.length, 0)
  const removed = new Map(baseline.merged)
  removed.set('n/' + latest.id, '')
  const lost = await reconcile(original, removed, { seen: baseline.seen, op: '', rev: 1 })
  const visible = ruleSources(lost.next.entries, lost.next.term.tasks)
  assert.equal(state(rule, lost.next.term, visible).after, undefined)
})

test('older profiles remain readable; selected metadata contains no source text and restoring a backup cannot undo opt-out', async () => {
  assert.deepEqual(termSchema.parse(emptyTerm()), emptyTerm())
  const saved = recordRule(term, undefined, rule)
  const password = crypto.randomUUID()
  const archived = await unpack(
    await pack({ ...fresh(), entries, term: saved }, password),
    password,
  )
  const metadata = JSON.stringify(archived.library.term.effective)
  for (const needle of [
    anchor.course,
    anchor.title,
    old.prompt,
    latest.prompt,
    old.text,
    latest.text,
    '名单须交',
    '本地安排',
  ])
    assert.ok(!metadata.includes(needle))
  assert.throws(() => recordRule(term, undefined, { ...rule, quote: '不能额外保存文字' }))
  const stopped = recordRule(saved, saved.effective[0], { ...rule, enabled: false })
  const result = mergeArchive({ ...fresh(), entries, term: stopped }, archived).next
  assert.equal(result.term.effective[0].enabled, false)
  assert.equal(mergeArchive(fresh(), archived).next.term.effective, undefined)
})
