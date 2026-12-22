import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import { randomUUID as id } from 'node:crypto'
import { once } from 'node:events'
import { createStudio } from '../studio/rpc.mjs'

async function team(t) {
  let now = Date.now()
  const app = createStudio({ now: () => now })
  app.listen(0, '127.0.0.1')
  await once(app, 'listening')
  t.after(() => app.close())
  const url = 'http://127.0.0.1:' + app.address().port + '/studio/v1'
  const users = []
  let room = id(),
    rev
  async function call(i, action, fields = {}, status = 200) {
    const r = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(users[i] ? { authorization: 'Bearer ' + users[i].token } : {}),
      },
      body: JSON.stringify({ room, rev, action, ...fields }),
    })
    assert.equal(r.status, status, action)
    const result = await r.json()
    if (status >= 400) assert.deepEqual(Object.keys(result), ['error'])
    if (result.id === room && result.members) rev = result.rev
    return result
  }
  async function open(fields = {}) {
    room = id()
    return call(0, 'createRoom', {
      mode: 'room',
      days: 1,
      source: '第九版手写日志',
      title: '谷仓屋面通风试验',
      body: '保留窗帘背面的传感器编号。\n高峰期间仅开一个风口。',
      ...fields,
    })
  }
  async function join(i, owner = 0, access = 'edit') {
    const invitation = await call(owner, 'invite', { access })
    await call(i, 'request', { code: invitation.code, invite: invitation.invite, accept: true })
    await call(owner, 'admit', { user: users[i].user, invite: invitation.invite, access })
  }
  const passwords = [id(), id(), id()]
  for (let i = 0; i < 3; i++)
    users.push(
      await call(i, 'register', {
        login: 'handover' + i,
        alias: '同名同学',
        device: '平板',
        password: passwords[i],
      }),
    )
  await open()
  await join(1)
  const relogin = async (i) => {
    users[i] = await call(99, 'login', {
      login: 'handover' + i,
      password: passwords[i],
      device: '电脑',
    })
  }
  return { open, call, join, users, relogin, advance: (ms) => (now += ms) }
}

const expected = (rev, extra = {}) => ({
  rev,
  support: 0,
  limit: 0,
  question: 0,
  connection: 0,
  merged: 0,
  assigned: 0,
  finished: 0,
  ...extra,
})
const note = (kind, text, keep = true) => ({ id: id(), row: 1, text, kind, keep })

test('two members with the same name export only current personal counts, even across a transfer', async (t) => {
  const { call, users } = await team(t)
  const mine = note('limit', '断电时段不能当作零值')
  await call(0, 'post', mine)
  await call(1, 'post', { ...note('question', '谁去确认蓄电池记录？', false), parent: mine.id })
  await call(0, 'merge', { id: mine.id })
  const task = id()
  await call(0, 'task', { id: task, text: '李工的私人笔记只写在任务中' })
  await call(1, 'claim', { id: task })
  const room = await call(1, 'finish', { id: task })
  const before = await call(0, 'myContribution')
  assert.deepEqual(before, expected(room.rev, { limit: 1, merged: 1 }))
  assert.deepEqual(
    await call(1, 'myContribution'),
    expected(room.rev, { question: 1, assigned: 1, finished: 1 }),
  )
  await call(0, 'myContribution', { user: users[1].user }, 400)
  await call(1, 'myContribution', { text: '不传自述' }, 400)
  const original = await call(0, 'invite', { access: 'edit' })
  await call(2, 'request', { invite: original.invite, code: original.code, accept: true })
  const offer = await call(0, 'offerTransfer', { user: users[1].user })
  const after = await call(1, 'acceptTransfer', { transfer: offer.offer.id })
  await call(0, 'myContribution', { rev: before.rev }, 409)
  await call(0, 'invite', { access: 'edit' }, 403)
  await call(2, 'peek', { code: original.code }, 403)
  await call(2, 'myContribution', {}, 403)
  assert.equal((await call(2, 'rooms')).waiting.length, 0)
  assert.deepEqual(await call(0, 'myContribution'), expected(after.rev, { limit: 1, merged: 1 }))
  assert.deepEqual(
    await call(1, 'myContribution'),
    expected(after.rev, { question: 1, assigned: 1, finished: 1 }),
  )
})

test('kick and rejoin preserve group credit without reactivating old tasks or an old preview', async (t) => {
  const { call, users, join } = await team(t)
  const mine = note('support', '汇总传感器离线时长')
  await call(1, 'post', mine)
  await call(0, 'merge', { id: mine.id })
  await call(1, 'post', note('connection', '非保留讨论', false))
  const task = id()
  await call(0, 'task', { id: task, text: '使用两套计时器' })
  await call(1, 'claim', { id: task })
  await call(1, 'finish', { id: task })
  const preview = await call(1, 'myContribution')
  const kicked = await call(0, 'kick', { user: users[1].user })
  assert.equal(kicked.notes.length, 1)
  assert.equal(kicked.notes[0].alumni, true)
  assert.equal(kicked.tasks[0].done, true)
  await call(1, 'room', {}, 403)
  await call(1, 'myContribution', { rev: preview.rev }, 403)
  assert.deepEqual((await call(1, 'rooms')).rooms, [])
  await join(1, 0, 'read')
  await call(1, 'myContribution', {}, 403)
  await call(1, 'leave')
  await join(1)
  const current = await call(1, 'room')
  await call(1, 'myContribution', { rev: preview.rev }, 409)
  assert.deepEqual(await call(1, 'myContribution'), expected(current.rev))
  const reopened = await call(0, 'reopen', { id: task })
  assert.equal(reopened.tasks[0].user, '')
  const claimed = await call(1, 'claim', { id: task })
  assert.deepEqual(await call(1, 'myContribution'), expected(claimed.rev, { assigned: 1 }))
})

test('the export is never a download permission for a review, a one-way card, an expired room or a signed-out session', async (t) => {
  const { call, open, join, advance, relogin } = await team(t)
  await open({ discussionOnly: true, body: '仅单段' })
  await join(1)
  await call(1, 'post', note('limit', '只能在原段评议', false))
  for (const i of [0, 1]) await call(i, 'myContribution', {}, 403)
  await open({ mode: 'card', body: '只给条件，不带答案' })
  await call(0, 'myContribution', {}, 403)
  await open()
  await join(1)
  await call(1, 'logout')
  await call(1, 'myContribution', {}, 401)
  advance(86400001)
  await relogin(0)
  await call(0, 'myContribution', {}, 403)
})
