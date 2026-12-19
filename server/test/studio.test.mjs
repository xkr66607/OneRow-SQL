import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import { randomBytes, randomUUID as uid } from 'node:crypto'
import { once } from 'node:events'
import { mkdtempSync, readFileSync, readdirSync, mkdirSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { createStudio } from '../studio/rpc.mjs'
import { token } from '../studio/records.mjs'

const origin = 'https://learn.example'
const pass = token()
const enroll = token()
const secretLine = '负载提高后水温没有继续增加，请复核传感器。'
async function local(t, opts = {}) {
  let at = Date.now()
  const app = createStudio({ now: () => at, webOrigin: origin, enroll, ...opts })
  app.listen(0, '127.0.0.1')
  await once(app, 'listening')
  const url = 'http://127.0.0.1:' + app.address().port + '/studio/v1'
  async function close() {
    if (app.listening) {
      app.close()
      await once(app, 'close')
    }
  }
  t.after(close)
  async function call(action, data = {}, s = null, status = 200, headers = {}) {
    const r = await fetch(url, {
      method: 'POST',
      body: JSON.stringify({ action, ...data }),
      headers: {
        origin,
        'Content-Type': 'application/json',
        ...(s ? { authorization: 'Bearer ' + s.token } : {}),
        ...headers,
      },
    })
    const body = await r.json()
    assert.equal(r.status, status, action + ' status ' + r.status + ' ' + (body.error || ''))
    assert.match(r.headers.get('Cache-Control'), /no-store/)
    if (status >= 400) assert.deepEqual(Object.keys(body), ['error'])
    return body
  }
  const access = (login, action = 'register', device = '电脑', password = pass, status = 200) =>
    call(action, { login, password, alias: '同学' + login, device, enroll }, null, status)
  const create = (s, mode = 'room') =>
    call(
      'createRoom',
      {
        room: uid(),
        title: '环境课共读',
        source: '本周观察 v1',
        body: secretLine + '\n请找出混淆因素',
        mode,
        days: 1,
      },
      s,
    )
  const apply = async (room, owner, guest, access = 'edit') => {
    const v = await call('invite', { room: room.id, access }, owner)
    const meta = await call('peek', { code: v.code }, guest)
    assert.equal(meta.count, room.mode === 'card' ? 1 : 2)
    assert.ok(!JSON.stringify(meta).includes(secretLine))
    assert.ok(!meta.lines && !meta.source && !meta.room)
    const result = await call('request', { invite: meta.invite, code: v.code, accept: true }, guest)
    assert.deepEqual(result, meta)
    await call('room', { room: room.id }, guest, 403)
    return v
  }
  const admit = (r, v, s, g) =>
    call('admit', { room: r.id, user: g.user, invite: v.invite, access: v.access }, s)
  return {
    call,
    access,
    create,
    apply,
    admit,
    close,
    url,
    advance(ms) {
      at += ms
    },
  }
}

test('independent device sessions, login throttling, no free registration and no foreign origins', async (t) => {
  const { url, access, call, advance } = await local(t)
  const init = { login: 'alice', alias: 'A', password: pass, device: '桌面' }
  await call('register', { ...init, enroll: token() }, null, 403)
  await call('register', { ...init, enroll }, null, 403, { origin: 'https://other.example' })
  const bad = await fetch(url, {
    method: 'OPTIONS',
    headers: { Origin: origin, 'Access-Control-Request-Method': 'GET' },
  })
  assert.equal(bad.status, 403)
  const good = await fetch(url, {
    method: 'OPTIONS',
    headers: { Origin: origin, 'Access-Control-Request-Method': 'POST' },
  })
  assert.equal(good.status, 204)
  assert.equal(good.headers.get('Access-Control-Allow-Origin'), origin)
  const a = await access('alice')
  const b = await access('bobc')
  const phone = await access('alice', 'login', '手机')
  assert.equal(phone.user, a.user)
  assert.notEqual(phone.token, a.token)
  assert.equal(phone.devices.length, 2)
  assert.equal((await call('self', {}, a)).token, undefined)
  await call('revoke', { device: b.device }, a, 403)
  await call('revoke', { device: a.device }, phone)
  await call('rooms', {}, a, 401)
  await call('self', {}, b)
  for (let i = 0; i < 6; i++) await access('alice', 'login', '手机', token(), 401)
  await access('alice', 'login', '手机', pass, 429)
  advance(6 * 60000)
  await access('alice', 'login')
  advance(12 * 3600 * 1000)
  await call('self', {}, phone, 401)
})

test('a code never transfers the text, both people can cancel, time limits and revocation apply to the old room', async (t) => {
  const { call, access, create, apply, admit, advance } = await local(t)
  const a = await access('moon')
  const b = await access('bamboo')
  const c = await access('pine')
  const r = await create(a, 'card')
  const room = r.id
  await call('invite', { room, access: 'edit' }, a, 400)
  const v1 = await apply(r, a, b, 'read')
  await call('peek', { code: v1.code }, c, 403)
  await call('cancel', { invite: v1.invite }, b)
  await call('peek', { code: v1.code }, b, 403)
  const v2 = await apply(r, a, b, 'read')
  await call('cancel', { invite: v2.invite }, a)
  await call('room', { room }, b, 403)
  const v3 = await apply(r, a, b, 'read')
  advance(601000)
  await call('peek', { code: v3.code }, b, 403)
  const v4 = await apply(r, a, b, 'read')
  await call('admit', { room, user: c.user, access: 'read', invite: v4.invite }, a, 403)
  await admit(r, v4, a, b)
  await call('peek', { code: v4.code }, b, 403)
  const view = await call('room', { room }, b)
  assert.ok(view.lines[0].includes(secretLine))
  assert.deepEqual(view.invites, [])
  await call('post', { room }, b, 403)
  await call('kick', { room, user: b.user }, a)
  await call('room', { room }, b, 403)
  assert.deepEqual((await call('rooms', {}, b)).rooms, [])
  const v5 = await apply(r, a, b, 'read')
  await admit(r, v5, a, b)
  advance(300000)
  await call('room', { room }, b, 403)
  await call('room', { room }, a, 403)
})

test('group read, disagreement, retained author consent, task races, exit and account deletion', async (t) => {
  const { call, access, create, apply, admit } = await local(t)
  const a = await access('ocean'),
    b = await access('river'),
    other = await access('canal')
  const r = await create(a),
    room = r.id
  const guest = await apply(r, a, b)
  await admit(r, guest, a, b)
  const view = await call('room', { room }, b)
  assert.equal(view.lines[0], secretLine)
  const n = {
    room,
    id: uid(),
    row: 1,
    rev: 1,
    kind: 'limit',
    text: '温度探头可能饱和',
    keep: false,
  }
  let w = await call('post', n, b)
  assert.equal(w.notes[0].alias, b.alias)
  assert.equal((await call('post', n, b)).rev, 2)
  await call('post', { ...n, id: uid() }, a, 409)
  await call('merge', { room, id: n.id, rev: 2 }, a, 403)
  const n2 = {
    ...n,
    rev: 2,
    id: uid(),
    text: '补一次标定',
    kind: 'support',
    parent: n.id,
    keep: true,
  }
  w = await call('post', n2, b)
  await call('merge', { room, id: n2.id, rev: w.rev }, b, 403)
  w = await call('merge', { room, id: n2.id, rev: w.rev }, a)
  assert.equal(w.notes[1].merged, true)
  const job = { id: uid(), room, rev: w.rev, text: '整理误差图' }
  await call('task', job, b, 403)
  w = await call('task', job, a)
  const claim = { room, id: job.id, rev: w.rev }
  w = await call('claim', claim, b)
  await call('claim', claim, a, 409)
  await call('finish', { ...claim, rev: w.rev }, other, 403)
  await call('finish', { ...claim, rev: w.rev }, a, 403)
  w = await call('finish', { ...claim, rev: w.rev }, b)
  assert.equal(w.tasks[0].alias, b.alias)
  assert.equal(w.tasks[0].done, true)
  await call('leave', { room }, b)
  await call('post', { ...n2, id: uid(), rev: w.rev }, b, 403)
  await call('room', { room }, b, 403)
  await call('ask', { room }, b, 403)
  assert.equal((await call('rooms', {}, b)).rooms.length, 0)
  w = await call('room', { room }, a)
  assert.equal(w.notes.length, 1)
  assert.equal(w.notes[0].parent, '')
  assert.equal(w.notes[0].alias, b.alias)
  assert.equal(w.notes[0].alumni, true)
  await call('erase', { password: token() }, b, 401)
  await call('erase', { password: pass }, b)
  await call('self', {}, b, 401)
  w = await call('room', { room }, a)
  assert.equal(w.notes[0].alias, '已注销成员')
  assert.equal(w.tasks[0].user, '')
  await call('close', { room, rev: w.rev }, a)
  await call('room', { room }, a, 403)
})

test('only encrypted pads, optimistic concurrency and replay protection, permanent delete marker', async (t) => {
  const { call, access } = await local(t)
  const a = await access('garden'),
    b = await access('stream')
  const a2 = await access('garden', 'login', '手机')
  const proof = token() + token(),
    capability = token(),
    other = token()
  const pad = { capability, id: uid(), rev: 0, op: uid(), box: token() + token() }
  await call('upload', pad, a, 403)
  await call('pair', { proof, capability }, a)
  await call('pair', { proof: token() + token() }, a2, 409)
  await call('pair', { proof: token() + token(), capability: other }, b)
  await call('upload', { ...pad, box: '笔记' }, a, 400)
  const first = await call('upload', pad, a)
  assert.equal(first.rev, 1)
  assert.deepEqual(await call('upload', pad, a), first)
  await call('download', { id: pad.id }, a2, 403)
  await call('pads', {}, a2, 403)
  await call('upload', { ...pad, rev: 1, op: uid(), capability: other }, a2, 403)
  await call('trash', { id: pad.id, op: uid(), rev: 1 }, a2, 403)
  const same = await call('download', { id: pad.id, capability }, a2)
  assert.equal(same.box, pad.box)
  await call('download', { id: pad.id, capability: other }, b, 403)
  const update = { ...pad, rev: 1, op: uid(), box: token() + token() }
  await call('upload', update, a2)
  await call('upload', { ...update, op: uid() }, a, 409)
  const del = { capability, id: pad.id, rev: 2, op: uid() }
  await call('trash', del, a)
  await call('trash', del, a)
  await call('download', { id: pad.id, capability }, a2, 403)
  await call('upload', { ...update, rev: 3, op: uid() }, a2, 409)
  assert.equal((await call('pads', { capability }, a2)).list[0].removed, 1)
  assert.equal((await call('pads', { capability: other }, b)).list.length, 0)
})

test('cold start keeps the membership but does not leave reading text, nicknames or raw tokens in SQLite', async (t) => {
  const scratch = resolve(dirname(fileURLToPath(import.meta.url)), '../../work/studio-test')
  mkdirSync(scratch, { recursive: true })
  const dir = mkdtempSync(resolve(scratch, 'round-'))
  const location = resolve(dir, 'test.sqlite')
  const key = randomBytes(32)
  const first = await local(t, { location, key })
  const u = await first.access('weather')
  const r = await first.create(u)
  const v = await first.call('invite', { room: r.id, access: 'read' }, u)
  await first.close()
  for (const f of readdirSync(dir)) {
    const raw = readFileSync(resolve(dir, f))
    for (const s of [u.alias, secretLine, pass, u.token, v.code])
      assert.equal(raw.includes(Buffer.from(s)), false)
  }
  assert.throws(() => createStudio({ location, enroll, key: randomBytes(32) }), /does not match/)
  const second = await local(t, { location, key })
  assert.equal((await second.call('room', { room: r.id }, u)).lines[0], secretLine)
  await second.close()
  // Only synthetic data. Test databases and their encrypted contents stay under ignored work/.
  assert.equal(dirname(dir), scratch)
})
