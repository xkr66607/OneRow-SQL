import { test } from 'node:test'
import assert from 'node:assert/strict'
import scenarios from '../../tools/study-scenarios.json' with { type: 'json' }
import { begin, fresh, initial, stateSchema } from '../src/model.ts'
import {
  connect,
  currentTask,
  draftFor,
  editPage,
  eligible,
  evidence,
  neighbors,
  newPage,
  newPiece,
  plan,
  reconcileDesk,
  switchGoal,
  writePiece,
} from '../src/learning-desk.ts'
import { pack, unpack } from '../src/backup.ts'
import { project } from '../src/replica.ts'

const today = '2026-12-25'
const at = 1100
const build = (...entries) => ({ ...fresh(), entries })
const link = (a, b, kind = 'prior') => ({ from: a.id, to: b.id, kind, at })

test('双端共用的学习任务样例给出相同动作、时间和暂停决定', () => {
  for (const x of scenarios) {
    const e = initial(x.name, {
      text: x.state === 'text' ? '这是新的材料。' : '',
    })
    let p = { ...newPage(e), goal: x.goal, budget: x.budget }
    const keys = x.state.split(':')
    const once = (method, patch = {}) => {
      p = writePiece(
        p,
        {
          ...newPiece(p, method, at),
          first: '记录',
          second: keys.includes('second') ? '比较' : '',
          help: keys.includes('help'),
          ...patch,
        },
        keys.includes('gap'),
      )
    }
    switch (keys[0]) {
      case 'incorrect':
        e.attempts = [{ ...begin(e), at, version: 1, verdict: 'retry' }]
        break
      case 'twice':
        once('explain')
        once('vary')
        break
      case 'other':
        once('rebuild', { help: true })
        p.segment = 1
        break
      case 'otherTrack':
        p.goal = 'study'
        once('compare', { second: '重练' })
        p.goal = x.goal
        break
      case 'inquire':
      case 'explain':
      case 'compare':
        once(keys[0])
        break
      case 'old':
        p.version++
        break
      case 'skip':
        p.skip = today
        break
      case 'past':
        p.skip = '2026-12-24'
        break
      case 'pause':
        p.paused = true
        break
      case 'manual':
        p.chosen = 'vary'
        break
    }
    const advice = plan(e, p, keys.includes('linked'), today)
    assert.deepEqual([advice?.action.id ?? '', advice?.minutes ?? 0], [x.want, x.minutes], x.name)
    if (advice) assert.ok(advice.reason && advice.label && advice.minutes <= p.budget, x.name)
  }
})

test('旧版库按需创建任务，原句、目标和学法草稿互不覆盖', () => {
  const e = initial('核对原句', { text: '甲。乙。' })
  let d = stateSchema.parse(build(e))
  assert.equal(d.desk, undefined)
  assert.equal(currentTask(d).entry.id, e.id)
  const write = (method, first) => {
    d = editPage(d, e, (p) => writePiece(p, { ...newPiece(p, method), first }))
  }
  write('explain', '我自己的解释')
  write('vary', '改变一个条件')
  d = editPage(d, e, (p) => switchGoal(p, 'skill'))
  write('compare', '手动重练')
  d = editPage(d, e, (p) => switchGoal(p, 'study'))
  assert.equal(currentTask(d).page.chosen, 'vary')
  d = editPage(d, e, (p) => ({ ...p, segment: 1 }))
  assert.equal(draftFor(currentTask(d).page, 'vary'), undefined)
  write('vary', '乙处的条件')
  const p = currentTask(stateSchema.parse(JSON.parse(JSON.stringify(d)))).page
  assert.equal(p.drafts.length, 4)
  assert.equal(draftFor(p, 'vary').first, '乙处的条件')
  assert.equal(draftFor({ ...p, segment: 0 }, 'vary').first, '改变一个条件')
  assert.equal(draftFor({ ...p, segment: 0 }, 'explain').first, '我自己的解释')
  assert.throws(() => writePiece(p, newPiece({ ...p, segment: 0 }, 'vary')))
  assert.throws(() => writePiece(p, newPiece(p, 'vary'), false))
})

test('自述和借助帮助只形成练习记录，原始作答不变', () => {
  const e = initial('先写预测')
  const p = newPage(e)
  const x = { ...newPiece(p, 'vary'), first: '我的预测' }
  assert.equal(evidence(e, p), '暂无表现记录')
  const one = writePiece(writePiece(p, x), x, false)
  assert.equal(evidence(e, one), '自述记录，待验证')
  assert.equal(one.drafts.length, 0)
  assert.equal(evidence(e, writePiece(p, { ...x, help: true }, false)), '有帮助的练习记录')
  assert.equal(evidence(e, writePiece(p, x, true)), '自己标记了疑问')
  assert.equal(e.attempts.length, 0)
  assert.equal(e.draft, null)
})

test('受限、上游撤回、存档、待复核和独立作答时不展示内容，帮助记录可以返回', () => {
  const a = initial('一手材料'),
    b = initial('摘录', { upstream: [a.id] }),
    c = initial('其他课')
  const d = connect(build(a, b, c), link(c, b))
  for (const flag of [{ local: true }, { archived: true }, { verify: true }]) {
    const hidden = { ...d, entries: [{ ...a, ...flag }, b, c] }
    assert.deepEqual(
      eligible(hidden).map((x) => x.id),
      [c.id],
    )
    assert.equal(currentTask(hidden, b.id), undefined)
    assert.equal(neighbors(hidden, c.id).length, 0)
  }
  assert.equal(currentTask({ ...d, blocked: [a.id] }, b.id), undefined)
  assert.equal(currentTask(build({ ...c, draft: begin(c) })), undefined)
  assert.equal(currentTask(build({ ...c, draft: { ...begin(c), help: 'hint' } })).entry.id, c.id)
  assert.equal(currentTask(build({ ...c, attempts: [{ dispute: '需核对' }] })), undefined)
  assert.equal(currentTask(d, 'missing'), undefined)
})

test('关系有方向，先修不能自指或成环，删除关系不删除资料', () => {
  const [a, b, c] = ['线代', '矩阵', '复数'].map((x) => initial(x))
  let d = connect(connect(build(a, b, c), link(a, b)), link(b, c))
  assert.throws(() => connect(d, link(c, a)), /循环先修/)
  assert.throws(() => connect(d, link(b, b)))
  d = connect(d, link(a, b))
  assert.equal(d.desk.edges.length, 2)
  assert.deepEqual(
    neighbors(d, b.id)
      .map((r) => r.outgoing)
      .sort(),
    [false, true],
  )
  d = connect(d, link(c, a, 'contrast'))
  assert.equal(neighbors(d, c.id).length, 2)
  d = connect(d, link(a, b), true)
  assert.equal(d.entries.length, 3)
  assert.equal(neighbors(d, b.id).length, 1)
  assert.equal(connect(d, link(a, b)).desk.edges.length, 3)
})

test('原件改版、重新授权和删除时，不冒用旧依据', () => {
  const a = initial('甲'),
    b = initial('乙')
  const d = connect(
    editPage(build(a, b), a, (p) => writePiece(p, { ...newPiece(p, 'explain'), first: '旧稿' })),
    link(a, b),
  )
  for (const latest of [
    { ...a, version: 2 },
    { ...a, sourceRevision: 2 },
  ]) {
    let now = reconcileDesk({ ...d, entries: [latest, b] })
    assert.equal(now.desk.edges.length, 0)
    assert.throws(() => editPage(now, a, (x) => x))
    assert.throws(() => editPage(now, latest, (x) => x))
    assert.throws(() => connect(now, link(a, b)))
    now = editPage(now, latest, (x) => x, at, true)
    const p = currentTask(now, a.id).page
    assert.equal(p.drafts[0].first, '旧稿')
    assert.equal(draftFor(p, 'explain'), undefined)
    assert.equal(p.chosen, null)
  }
  const gone = reconcileDesk({ ...d, entries: [b] })
  assert.equal(
    gone.desk.pages.some((x) => x.id === a.id),
    false,
  )
  assert.equal(gone.desk.edges.length, 0)
})

test('账号同步只投递原记录，学法草稿、自述与星图不出库', () => {
  const a = initial('甲')
  const b = initial('乙')
  const base = build(a, b)
  const written = editPage(base, a, (p) =>
    writePiece(p, { ...newPiece(p, 'explain'), first: '练习自述' }, false),
  )
  const saved = editPage(written, b, (p) =>
    writePiece(p, { ...newPiece(p, 'prior'), first: '只在本机的草稿' }),
  )
  const withRelations = connect(saved, link(a, b))
  const expected = project(stateSchema.parse(base))
  assert.equal(expected.rows.size, 2)
  assert.deepEqual(project(stateSchema.parse(withRelations)), expected)
})

test('草稿和关系不进入旧版可携带资料备份', async () => {
  const a = initial('甲'),
    b = initial('乙')
  const d = connect(
    editPage(build(a, b), a, (p) =>
      writePiece(p, { ...newPiece(p, 'explain'), first: '只在本机的练习' }),
    ),
    link(a, b),
  )
  const pass = 'stage-one-fixture-only'
  const archive = await unpack(await pack(stateSchema.parse(d), pass), pass)
  assert.equal(archive.library.entries.length, 2)
  assert.equal(archive.library.desk, undefined)
  assert.equal(JSON.stringify(archive.library).includes('只在本机的练习'), false)
})
