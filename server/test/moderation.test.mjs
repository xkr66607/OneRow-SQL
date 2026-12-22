import { test } from 'node:test'
import { strict as a } from 'node:assert'
import { randomBytes, randomUUID as uuid } from 'node:crypto'
import { once } from 'node:events'
import { database, day, minute } from '../studio/records.mjs'
import { boards } from '../studio/boards.mjs'
import { createStudio } from '../studio/rpc.mjs'
import { reviewDesk } from '../studio/moderation.mjs'
import { localOperator, moderate } from '../moderate.mjs'

const privateLine = '实验室校准时的未发布读数 396'
const line = '通知里写着“' + privateLine + '”，其余句不可作为证据。'
const topic = '风洞阻力与采样间隔'
const quote = '未公开的助研排班'
const noteText = '暂不展示' + quote + '，还需要当事人许可。'
const newNote = (text, row = 1, keep = true) => ({ id: uuid(), kind: 'support', row, keep, text })
const reportLine = { kind: 'line', row: 1, reason: 'leak', quote: privateLine }
const reportNote = (n) => ({ kind: 'note', row: n.row, id: n.id, reason: 'harassment', quote })
const denied = (fn, code = 403) => a.throws(fn, (e) => e.status === code)
const concealed = (value, ...words) => {
  for (const word of words) a.equal(JSON.stringify(value).includes(word), false)
}
function team(t, { single = false } = {}) {
  let time = Date.now()
  const now = () => time
  const db = database(':memory:', randomBytes(32))
  t.after(() => db.close())
  const users = Array.from({ length: 5 }, () => uuid())
  users.forEach((id, i) =>
    db.run(
      'INSERT INTO users VALUES(?,?,?,?,?,NULL)',
      id,
      'student' + i,
      'fixture',
      'fixture',
      db.seal('profile/' + id, { alias: '成员' + i }),
    ),
  )
  const api = boards(db, (user) => '成员' + users.indexOf(user))
  const room = uuid()
  const revision = () => db.one('SELECT rev FROM rooms WHERE id=?', room)?.rev
  function call(i, action, values = {}) {
    return db.atomic(() =>
      api.handle({ room, rev: revision(), action, ...values }, users[i], now()),
    )
  }
  function join(i, access = 'edit', owner = 0) {
    const v = call(owner, 'invite', { access })
    call(i, 'request', { invite: v.invite, code: v.code, accept: true })
    call(owner, 'admit', { user: users[i], invite: v.invite, access })
  }
  call(0, single ? 'createDiscussion' : 'createRoom', {
    mode: 'room',
    title: topic,
    source: '教室分组第2版',
    body: single ? line : line + '\n保留与本次无关的另一行。',
    days: 7,
    ...(single ? { discussionOnly: true } : {}),
  })
  join(1)
  join(2)
  join(3, 'read')
  const desk = (operator) => reviewDesk(db, operator, now)
  const view = (i) => call(i, 'room')
  return { db, users, room, call, join, view, revision, advance: (ms) => (time += ms), desk }
}

test('转交后以原作者判定，仅读者可举报；旧客户端只能读占位，原段和合并意见退出统计', (t) => {
  const { call, view, users, revision } = team(t)
  const n = newNote(noteText)
  call(1, 'post', n)
  call(0, 'merge', { id: n.id })
  call(2, 'post', newNote('第二段独立观察', 2, false))
  const offer = call(0, 'offerTransfer', { user: users[1] })
  call(1, 'acceptTransfer', { transfer: offer.offer.id })
  a.equal(view(0).safety.canReportLines, false)
  a.equal(view(1).safety.canReportLines, true)
  denied(() => call(0, 'report', reportLine))
  const rev = revision()
  const reporter = call(3, 'report', reportLine)
  const item = reporter.safety.cases[0]
  a.deepEqual(Object.keys(item).sort(), [
    'at',
    'canAppeal',
    'id',
    'kind',
    'reason',
    'role',
    'row',
    'status',
  ])
  a.equal(item.status, 'held')
  a.equal(item.role, 'reporter')
  a.deepEqual(reporter.safety.heldRows, [1])
  for (let i = 0; i < 4; i++) {
    const v = view(i)
    a.equal(v.lines[0], '…')
    a.equal(v.notes.length, 1)
    a.equal(v.notes[0].text, '第二段独立观察')
    concealed(v, line, privateLine, noteText)
    if (i === 1 || i === 2) {
      a.deepEqual(v.safety.cases, [])
      concealed(v, item.id, 'reporter', 'harassment', 'leak')
    }
  }
  a.equal(view(0).safety.cases[0].role, 'author')
  a.equal(call(1, 'myContribution').merged, 0)
  denied(() => call(1, 'myContribution', { rev }), 409)
  denied(() => call(1, 'post', newNote('尝试回复')))
  denied(() => call(1, 'merge', { id: n.id }))
  denied(() => call(2, 'post', newNote(line, 2)))
  denied(() => call(3, 'report', reportLine))
  denied(() => call(4, 'report', reportLine))
})

test('单段评议按连续原样摘录校验，拒绝伪造、额外正文、超长、空白、旧版、跨房和冒名复核', (t) => {
  const { call, users, view, revision } = team(t, { single: true })
  for (const bad of [
    { row: 0 },
    { quote: ' ' },
    { quote: '😐'.repeat(81) },
    { quote: '\ud800' },
    { kind: 'title' },
    { reason: 'other' },
    { id: uuid() },
    { body: line },
    { reporter: users[0] },
  ])
    denied(() => call(1, 'report', { ...reportLine, ...bad }), 400)
  denied(() => call(1, 'report', { ...reportLine, quote: '校准时的未发布读数  396' }))
  denied(() => call(1, 'report', { ...reportLine, rev: revision() - 1 }), 409)
  denied(() => call(1, 'report', { ...reportLine, room: uuid() }))
  const result = call(1, 'report', reportLine)
  a.deepEqual(result.lines, ['…'])
  a.equal(result.safety.canReportLines, false)
  const caseId = result.safety.cases[0].id
  denied(() => call(2, 'appeal', { caseId }))
  denied(() => call(1, 'appeal', { caseId }))
  denied(() => call(1, 'myContribution'))
  denied(() => call(1, 'post', newNote('不能继续评议', 1, false)))
  const after = call(0, 'kick', { user: users[1] })
  concealed(after, 'reporter', privateLine)
  denied(() => view(1))
  denied(() => call(1, 'appeal', { caseId }))
})

test('被举报批注、回复、关联能力与分工建议隐藏，撤回原批注不会放回其旧回复', (t) => {
  const { call, view } = team(t)
  const n = newNote(noteText)
  const m = newNote('测量气流方向', 2)
  call(1, 'post', n)
  call(2, 'post', m)
  const child = { ...newNote('回复中重复' + quote), parent: n.id }
  call(2, 'post', child)
  const base = call(0, 'frameProblem', {
    topic: '',
    accept: true,
    question: '如何安排多批取样？',
    needs: '排程、测量',
  })
  const topic = base.workshop.topic
  function offer(i, n, skill) {
    return call(i, 'offerSkill', {
      topic,
      accept: true,
      note: n.id,
      major: '材料' + i,
      skills: skill,
      concept: '速度变化',
      meaning: '我负责' + skill,
      boundary: '限当前风速',
    })
  }
  const left = offer(1, n, '排程').workshop.people[0].id
  const right = offer(2, m, '测量').workshop.people[1].id
  const link = {
    topic,
    left,
    right,
    accept: true,
    style: 'compare',
    bridge: '先按班次观察',
    limit: '不含节假日',
  }
  call(0, 'linkFields', link)
  denied(() => call(1, 'report', reportNote(n)))
  denied(() => call(2, 'report', { ...reportNote(n), row: 2 }))
  call(3, 'report', reportNote(n))
  const masked = view(0)
  concealed(masked, noteText, child.text, '负责排程', '先按班次观察')
  a.equal(masked.notes.length, 1)
  a.equal(masked.workshop.people.length, 1)
  a.deepEqual(masked.workshop.options, [])
  denied(() => call(0, 'merge', { id: n.id }))
  denied(() => offer(1, n, '排程'))
  denied(() => call(0, 'linkFields', link))
  denied(() => call(0, 'openRoles', { topic, accept: true }))
  denied(() => call(2, 'post', { ...newNote('直接回复'), parent: n.id }))
  call(1, 'retract', { id: n.id })
  concealed(view(0), child.text)
  denied(() => call(1, 'post', n))
})

test('已有跨段转贴、重复批注和任务一并隐藏，其他任务不受影响，恢复后仍保留原版本', (t) => {
  const { call, view, desk } = team(t)
  const reported = newNote(noteText)
  call(1, 'post', reported)
  const text = '独立记录里引述了' + quote + '。'
  call(2, 'post', newNote(text, 2))
  const hidden = uuid()
  call(0, 'task', { id: hidden, text: '交付物包括' + quote })
  call(0, 'task', { id: uuid(), text: '核对探头型号' })
  const result = call(3, 'report', reportNote(reported))
  const caseId = result.safety.cases[0].id
  concealed(view(0), quote)
  a.equal(view(0).tasks.length, 1)
  denied(() => call(1, 'claim', { id: hidden }))
  denied(() => call(0, 'post', newNote(quote, 2)))
  const reviewer = desk('审核乙')
  reviewer.inspect(caseId)
  reviewer.decide(caseId, 'restored')
  a.equal(view(0).tasks.length, 2)
  a.equal(view(0).notes[1].text, text)
})

test('最小证据独立密封。初审必须刚查过，作者只可申诉一次，终审换人，结束后清除摘录', (t) => {
  const { call, view, db, desk, advance, revision } = team(t)
  const n = newNote(noteText)
  call(1, 'post', n)
  const result = call(2, 'report', reportNote(n))
  const caseId = result.safety.cases[0].id
  const first = desk('审核甲'),
    second = desk('复核乙')
  const raw = db.one('SELECT info,evidence FROM room_cases WHERE id=?', caseId)
  for (const field of [raw.info, raw.evidence])
    a.equal(Buffer.from(field).includes(Buffer.from(quote)), false)
  concealed(first.queue(), quote, '成员', 'reporter', noteText)
  denied(() => first.decide(caseId, 'restricted'))
  const e = first.inspect(caseId)
  a.equal(e.quote, quote)
  concealed(e, '成员', 'reporter', noteText, '其他')
  denied(() => second.decide(caseId, 'restricted'))
  advance(11 * minute)
  denied(() => first.decide(caseId, 'restricted'))
  first.inspect(caseId)
  const rev = revision()
  first.decide(caseId, 'restricted')
  a.ok(revision() > rev)
  const status = (i) => view(i).safety.cases[0]
  a.equal(status(1).status, 'upheld')
  a.equal(status(1).canAppeal, true)
  a.equal(status(2).canAppeal, false)
  denied(() => call(2, 'appeal', { caseId }))
  denied(() => call(0, 'appeal', { caseId }))
  denied(() => call(1, 'appeal', { caseId, rev }), 409)
  call(1, 'appeal', { caseId })
  a.equal(status(2).status, 'appeal')
  denied(() => call(1, 'appeal', { caseId }))
  denied(() => first.inspect(caseId))
  denied(() => second.decide(caseId, 'restored'))
  second.inspect(caseId)
  second.decide(caseId, 'restored')
  a.equal(status(1).status, 'closed')
  a.equal(status(2).outcome, 'restored')
  a.equal(view(3).notes[0].text, noteText)
  denied(() => call(2, 'appeal', { caseId }))
  denied(() => second.inspect(caseId))
  a.equal(db.one('SELECT evidence FROM room_cases WHERE id=?', caseId).evidence, null)
  const history = second.access(caseId)
  a.deepEqual(
    history.map((v) => v.action),
    ['inspect', 'inspect', 'restricted', 'inspect', 'restored', 'audit'],
  )
  concealed(history, quote, noteText, '成员')
  call(0, 'close')
  for (const table of ['room_cases', 'case_access', 'room_origins'])
    a.equal(db.one('SELECT COUNT(*) AS n FROM ' + table).n, 0)
})

test('举报人不服初审可申请复核，当前材料再次隐藏。无申诉时须过申诉期方可清除证据', (t) => {
  const { call, desk, view, advance, db } = team(t)
  const first = desk('甲'),
    second = desk('乙')
  const caseId = call(2, 'report', reportLine).safety.cases[0].id
  first.inspect(caseId)
  first.decide(caseId, 'restored')
  a.equal(view(1).lines[0], line)
  a.equal(view(2).safety.cases[0].status, 'dismissed')
  denied(() => call(2, 'report', reportLine), 409)
  denied(() => call(0, 'appeal', { caseId }))
  const retry = call(2, 'appeal', { caseId })
  a.equal(retry.lines[0], '…')
  second.inspect(caseId)
  second.decide(caseId, 'restricted')
  a.equal(view(2).safety.cases[0].outcome, 'restricted')
  a.equal(view(0).lines[0], '…')
  const n = newNote(noteText, 2)
  call(1, 'post', n)
  const later = call(3, 'report', reportNote(n)).safety.cases[0].id
  first.inspect(later)
  first.decide(later, 'restricted')
  denied(() => first.clear(later))
  advance(2 * day)
  a.equal(view(1).safety.cases[0].canAppeal, false)
  denied(() => call(1, 'appeal', { caseId: later }))
  first.clear(later)
  a.equal(db.one('SELECT evidence FROM room_cases WHERE id=?', later).evidence, null)
  concealed(view(0), noteText)
  advance(6 * day)
  a.deepEqual(first.queue(), [])
  denied(() => first.access(caseId))
})

test('屏蔽只影响本人视图，禁止双向定向回复。禁言须房主，保留撤回、求助与退出', (t) => {
  const { call, users, view, join } = team(t)
  const n = newNote(noteText)
  const mine = newNote('另一种判断')
  call(1, 'post', n)
  call(2, 'post', mine)
  const control = { user: users[1], enabled: true }
  denied(() => call(1, 'blockMember', control))
  denied(() => call(2, 'muteMember', control))
  denied(() => call(0, 'muteMember', { user: users[3], enabled: true }))
  denied(() => call(0, 'muteMember', { ...control, enabled: 'true' }), 400)
  const blocked = call(2, 'blockMember', control)
  a.deepEqual(blocked.safety.blocked, [users[1]])
  concealed(blocked, noteText)
  a.equal(view(0).notes.length, 2)
  a.deepEqual(view(0).safety.blocked, [])
  denied(() => call(2, 'post', { ...newNote('问A'), parent: n.id }))
  denied(() => call(1, 'post', { ...newNote('问B'), parent: mine.id }))
  a.equal(call(2, 'blockMember', { ...control, enabled: false }).notes.length, 2)
  const muted = call(0, 'muteMember', control)
  a.deepEqual(muted.safety.muted, [users[1]])
  a.deepEqual(view(1).safety.muted, [users[1]])
  a.deepEqual(view(2).safety.muted, [])
  denied(() => call(1, 'post', newNote('新发言')))
  denied(() => call(0, 'offerTransfer', { user: users[1] }))
  call(1, 'retract', { id: n.id })
  call(1, 'report', reportLine)
  call(0, 'muteMember', { ...control, enabled: false })
  call(1, 'post', newNote('解禁后另发', 2))
  call(2, 'blockMember', control)
  call(0, 'muteMember', control)
  call(1, 'leave')
  a.deepEqual(view(0).safety.muted, [])
  a.deepEqual(view(2).safety.blocked, [])
  join(1)
  a.deepEqual(view(1).safety.muted, [])
})

test('本机控制台拒绝未获准的用户名，查看、内审和清除分开；普通终端输出不包含摘录', async (t) => {
  const { call, desk } = team(t)
  const id = call(2, 'report', reportLine).safety.cases[0].id
  a.throws(() => localOperator('甲', ['乙']))
  const operator = localOperator('甲', ['甲', '乙'])
  const feed = ['VIEW', 'RESTORE', 'CONFIRM']
  const general = [],
    sensitive = []
  let privateMode = false
  const terminal = {
    line: (s) => (privateMode ? sensitive : general).push(s),
    shield: (v) => (privateMode = v),
    ask: async () => feed.shift(),
  }
  const review = desk(operator)
  await moderate(review, ['list'], terminal)
  await moderate(review, ['review', id], terminal)
  await moderate(review, ['history', id], terminal)
  a.equal(privateMode, false)
  a.ok(sensitive.includes(JSON.stringify(privateLine)))
  concealed(sensitive, '其余句不可作为证据')
  concealed(general, privateLine, '成员', 'reporter')
  a.ok(general.some((s) => s.includes('dismissed')))
})

test('普通 HTTP 成员可举报，无论参与身份均无法从网络调用后台决定或取得证据', async (t) => {
  const api = createStudio()
  api.listen(0, '127.0.0.1')
  await once(api, 'listening')
  t.after(() => api.close())
  const endpoint = 'http://127.0.0.1:' + api.address().port + '/studio/v1'
  const room = uuid()
  const users = []
  async function rpc(i, action, extra = {}, status = 200) {
    const r = await fetch(endpoint, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(users[i] ? { authorization: 'Bearer ' + users[i].token } : {}),
      },
      body: JSON.stringify({ action, room, ...extra }),
    })
    const j = await r.json()
    a.equal(r.status, status, action)
    if (status !== 200) a.deepEqual(Object.keys(j), ['error'])
    return j
  }
  for (let i = 0; i < 2; i++)
    users.push(
      await rpc(i, 'register', {
        login: 'moderation' + i,
        alias: '同名',
        password: uuid(),
        device: '临时',
      }),
    )
  await rpc(0, 'createRoom', { mode: 'room', title: topic, body: line, days: 1, source: '草稿' })
  const pass = await rpc(0, 'invite', { access: 'edit' })
  await rpc(1, 'request', { invite: pass.invite, accept: true, code: pass.code })
  const roomView = await rpc(0, 'admit', {
    user: users[1].user,
    invite: pass.invite,
    access: 'edit',
  })
  const v = await rpc(1, 'report', { ...reportLine, rev: roomView.rev })
  const caseId = v.safety.cases[0].id
  for (let i = 0; i < 2; i++) {
    concealed(await rpc(i, 'room'), line, privateLine)
    for (const act of ['inspect', 'decide', 'access', 'clear'])
      await rpc(i, act, { caseId, outcome: 'restored', rev: v.rev }, 400)
  }
  await rpc(0, 'report', { ...reportLine, rev: v.rev }, 403)
  await rpc(1, 'logout')
  await rpc(1, 'appeal', { caseId, rev: v.rev }, 401)
})
