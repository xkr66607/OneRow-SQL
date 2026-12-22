import { test } from 'node:test'
import { strict as a } from 'node:assert'
import { randomUUID as uid } from 'node:crypto'
import { once } from 'node:events'
import { createStudio } from '../studio/rpc.mjs'

const body = '一列车每 6 分钟到站一次。随机进站的乘客最多等多久？'
async function trial(t) {
  let now = Date.now()
  const server = createStudio({ now: () => now })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  t.after(() => server.close())
  const url = 'http://127.0.0.1:' + server.address().port + '/studio/v1'
  const users = [],
    passwords = [uid(), uid(), uid()]
  async function call(i, action, fields = {}, status = 200) {
    const r = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(users[i] ? { authorization: 'Bearer ' + users[i].token } : {}),
      },
      body: JSON.stringify({ action, ...fields }),
    })
    const v = await r.json()
    a.equal(r.status, status, action + ' ' + r.status + ' ' + (v.error || ''))
    if (status >= 400) a.deepEqual(Object.keys(v), ['error'])
    a.match(r.headers.get('Cache-Control'), /no-store/)
    if (i !== 0 && action !== 'room') {
      a.ok(!JSON.stringify(v).includes(body))
      a.ok(!v.source && !v.lines)
    }
    return v
  }
  for (let i = 0; i < 3; i++)
    users.push(
      await call(i, 'register', {
        login: 'peer' + i,
        alias: '同学',
        device: '临时设备',
        password: passwords[i],
      }),
    )
  const room = uid()
  const draft = { room, label: '城市交通', body, accept: true }
  const original = await call(0, 'shareQuestion', draft)
  const invite = () => call(0, 'invite', { room, access: 'read' })
  const receive = (ticket, guest = 1) =>
    call(guest, 'request', { code: ticket.code, invite: ticket.invite, accept: true })
  const owner = () => call(0, 'room', { room })
  const mark = async (i = 1) => (await call(i, 'rooms')).waiting[0].mark
  const allow = async (ticket, check, expected = 200, changes = {}) =>
    call(
      0,
      'admit',
      {
        room,
        rev: (await owner()).rev,
        invite: ticket.invite,
        user: users[1].user,
        access: 'read',
        accept: true,
        mark: check,
        ...changes,
      },
      expected,
    )
  return {
    erase: (i) => call(i, 'erase', { password: passwords[i] }),
    users,
    call,
    room,
    draft,
    original,
    invite,
    receive,
    owner,
    mark,
    allow,
    advance: (ms) => (now += ms),
  }
}

test('只有一题和课程简称进入服务，未知字段、显式答案、多题及不同重试均拒绝', async (t) => {
  const { call, draft, original, room } = await trial(t)
  a.deepEqual(original.lines, [body])
  a.ok(original.nearby && !original.workshop)
  a.equal(original.mode, 'card')
  a.equal((await call(0, 'shareQuestion', draft)).id, room)
  await call(0, 'shareQuestion', { ...draft, body: '换一道？' }, 409)
  for (const extra of [
    { answer: '不可发送' },
    { hint: '不可发送' },
    { source: '原始文件' },
    { notes: [] },
    { label: body },
    { body: '第1题 甲。\n第2题 乙。' },
    { body: body + '\n答案：六分钟' },
    { body: '【解析】已知结论' },
    { label: '提示：先想想' },
    { body: 'solution: secret' },
  ])
    await call(0, 'shareQuestion', { ...draft, room: uid(), ...extra }, 400)
  await call(0, 'shareQuestion', { ...draft, accept: false }, 403)
  await call(0, 'invite', { room, access: 'edit' }, 400)
  a.equal((await call(0, 'rooms')).rooms.length, 1)
})
test('看错同名账号、拒收、双方取消和旧码都不会传题', async (t) => {
  const { call, users, room, invite, receive, owner, mark, allow } = await trial(t)
  let v = await invite()
  await call(0, 'invite', { room, access: 'read' }, 409)
  const scope = await call(1, 'peek', { code: v.code.toLowerCase().match(/.{4}/g).join('-') })
  a.deepEqual(
    Object.keys(scope).sort(),
    [
      'invite',
      'host',
      'alias',
      'title',
      'mode',
      'nearby',
      'pending',
      'count',
      'access',
      'expires',
    ].sort(),
  )
  a.equal(scope.host, users[0].user)
  a.equal(scope.count, 1)
  await call(1, 'declineQuestion', { invite: v.invite, code: v.code, decline: true })
  await call(2, 'peek', { code: v.code }, 403)
  v = await invite()
  await call(1, 'request', { invite: v.invite, code: v.code, accept: false }, 403)
  await receive(v)
  const target = (await owner()).invites[0]
  a.equal(target.user, users[1].user)
  const waiting = (await call(1, 'rooms')).waiting[0]
  a.equal(waiting.user, users[0].user)
  a.match(waiting.mark, /^\d{6}$/)
  a.ok(!(await owner()).check && !target.mark)
  a.equal((await call(1, 'peek', { code: v.code })).pending, true)
  await call(1, 'request', { invite: v.invite, code: v.code, accept: true }, 409)
  await call(1, 'declineQuestion', { invite: v.invite, code: v.code, decline: true }, 403)
  await call(2, 'peek', { code: v.code }, 403)
  await allow(v, await mark(), 403, { user: users[2].user })
  await allow(v, '000000', 422)
  await allow(v, await mark(), 409, { rev: 1 })
  await allow(v, await mark(), 403, { accept: false })
  await call(1, 'room', { room }, 403)
  await call(1, 'cancel', { invite: v.invite })
  await allow(v, waiting.mark, 403)
  v = await invite()
  await receive(v)
  await call(0, 'cancel', { invite: v.invite })
  a.deepEqual((await call(1, 'rooms')).waiting, [])
  await call(1, 'room', { room }, 403)
})
test('核对后仅开放原题，重复收取只返回原授权，撤回后旧路径不可用', async (t) => {
  const { call, room, invite, owner, receive, mark, allow } = await trial(t)
  const v = await invite()
  await receive(v)
  const pin = await mark()
  const fresh = await allow(v, pin)
  a.ok(!fresh.check && !fresh.receipt)
  const item = await call(1, 'room', { room })
  a.deepEqual(item.lines, [body])
  a.equal(item.access, 'read')
  a.ok(!item.check && !item.receipt && !item.invites.length)
  const again = await call(1, 'peek', { code: v.code })
  a.equal(again.copy, room)
  await call(2, 'peek', { code: v.code }, 403)
  await call(2, 'room', { room }, 403)
  await call(0, 'invite', { room, access: 'read' }, 409)
  await call(1, 'post', { room }, 403)
  a.equal((await call(1, 'rooms')).rooms.length, 1)
  await call(0, 'close', { room, rev: (await owner()).rev })
  await call(1, 'peek', { code: v.code }, 403)
  await call(1, 'room', { room }, 403)
  a.deepEqual((await call(1, 'rooms')).rooms, [])
})
test('邀请时间与单题访问时间独立，旧确认不能跨邀请复用', async (t) => {
  const { call, room, invite, receive, owner, mark, allow, advance } = await trial(t)
  const first = await invite()
  await receive(first)
  const pin = await mark()
  advance(600001)
  a.deepEqual((await call(1, 'rooms')).waiting, [])
  await allow(first, pin, 403)
  await call(1, 'room', { room }, 403)
  const next = await invite()
  a.equal(next.expires, (await owner()).expires)
  await receive(next)
  await allow(first, await mark(), 403)
  await allow(next, await mark())
  await call(1, 'room', { room })
  advance(300000)
  await call(1, 'room', { room }, 403)
  await call(1, 'peek', { code: next.code }, 403)
  await call(0, 'room', { room }, 403)
})
test('主动退出或移出立即撤销。旧邀请码、旧确认均不能让另一人接收', async (t) => {
  const { call, room, invite, receive, mark, allow, users } = await trial(t)
  for (const method of ['leave', 'kick']) {
    const v = await invite()
    await receive(v)
    const pin = await mark()
    await allow(v, pin)
    await call(method === 'kick' ? 0 : 1, method, { room, user: users[1].user })
    await call(1, 'room', { room }, 403)
    await call(1, 'peek', { code: v.code }, 403)
    await allow(v, pin, 403)
  }
})

test('仅邀请码不构成登录。待接收账号注销和已授权发件人注销均清理授权', async (t) => {
  const { call, room, draft, invite, receive, owner, users, allow, mark, erase } = await trial(t)
  const v = await invite()
  await call(3, 'shareQuestion', { ...draft, room: uid() }, 401)
  await call(3, 'peek', { code: v.code }, 401)
  await call(3, 'request', { code: v.code, invite: v.invite, accept: true }, 401)
  await call(3, 'declineQuestion', { code: v.code, invite: v.invite, decline: true }, 401)
  await allow(v, '123456', 403)
  await receive(v, 2)
  await call(1, 'cancel', { invite: v.invite }, 403)
  await call(
    2,
    'admit',
    {
      room,
      invite: v.invite,
      user: users[2].user,
      access: 'read',
      accept: true,
      mark: await mark(2),
    },
    403,
  )
  await erase(2)
  a.deepEqual((await owner()).invites, [])
  await call(2, 'peek', { code: v.code }, 401)
  const next = await invite()
  await receive(next)
  await allow(next, await mark())
  await call(1, 'room', { room })
  await erase(0)
  await call(1, 'room', { room }, 403)
  await call(1, 'peek', { code: next.code }, 403)
  a.deepEqual((await call(1, 'rooms')).rooms, [])
})

test('持码申请后退出当前设备，失效会话既不能查看核对码也不能读取题面', async (t) => {
  const { call, invite, receive, room } = await trial(t)
  const v = await invite()
  await receive(v)
  await call(1, 'logout')
  await call(1, 'rooms', {}, 401)
  await call(1, 'room', { room }, 401)
  await call(1, 'peek', { code: v.code }, 401)
  await call(0, 'cancel', { invite: v.invite })
})
