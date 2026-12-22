import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import { randomBytes, randomUUID as uid } from 'node:crypto'
import { once } from 'node:events'
import { mkdtempSync, readFileSync, readdirSync, mkdirSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { createStudio } from '../studio/rpc.mjs'
import { token, database, issueEnrollment } from '../studio/records.mjs'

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
    clock: () => at,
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
  const office = database(location, key)
  const passcode = issueEnrollment(office, first.clock())
  office.close()
  const u = await first.call('register', {login:'weather', alias:'同学weather', device:'电脑', password:pass, enroll:passcode.code})
  const r = await first.create(u)
  const v = await first.call('invite', { room: r.id, access: 'read' }, u)
  await first.close()
  for (const f of readdirSync(dir)) {
    const raw = readFileSync(resolve(dir, f))
    for (const s of [u.alias, secretLine, pass, u.token, v.code, passcode.code, passcode.code.replaceAll('-', '')])
      assert.equal(raw.includes(Buffer.from(s)), false)
  }
  assert.throws(() => createStudio({ location, enroll, key: randomBytes(32) }), /does not match/)
  const second = await local(t, { location, key })
  assert.equal((await second.call('room', { room: r.id }, u)).lines[0], secretLine)
  await second.close()
  // Only synthetic data. Test databases and their encrypted contents stay under ignored work/.
  assert.equal(dirname(dir), scratch)
})

test('whole library: interrupted chunks, repeat commit, account isolation, revocation and explicit purge', async (t) => {
  const { call, access, advance } = await local(t)
  const a = await access('paper1'),
    phone = await access('paper1', 'login', '平板'),
    b = await access('paper2')
  const capability = token(),
    another = token()
  const proof = () => token() + token()
  await call('pair', { capability, proof: proof() }, a)
  await call('pair', { capability: another, proof: proof() }, b)
  const sync = (action, data = {}, s = a, status = 200) =>
    call('library' + action, { capability, ...data }, s, status)
  const empty = { rev: 0, op: '', parts: 0, updated: 0, floor: 0 }
  assert.deepEqual(await sync('Head'), empty)
  await sync('Head', {}, b, 403)
  await sync('Head', { capability: another }, a, 403)
  const root = { rev: 0, op: uid(), parts: 2 }
  const first = { ...root, index: 0, box: proof() },
    last = { ...root, index: 1, box: proof() }
  await sync('Write', { ...first, index: -1 }, a, 400)
  await sync('Write', { ...first, index: 2 }, a, 400)
  await sync('Write', { ...first, parts: 193 }, a, 400)
  await sync('Write', { ...first, box: secretLine }, a, 400)
  await sync('Write', first)
  await sync('Write', first)
  await sync('Write', { ...first, box: proof() }, a, 409)
  await sync('Commit', root, a, 409)
  await sync('Read', { ...first, rev: 1 }, phone, 409)
  assert.deepEqual(await sync('Head', {}, phone), empty)
  await sync('Write', last)
  const competing = { ...first, op: uid(), parts: 1 }
  await sync('Write', competing, phone)
  const head = await sync('Commit', root)
  assert.equal(head.rev, 1)
  assert.deepEqual(await sync('Commit', root), head)
  await sync('Commit', competing, phone, 409)
  assert.deepEqual(await sync('Head', {}, phone), head)
  assert.deepEqual(await sync('Head', { capability: another }, b), empty)
  await sync('Read', { ...head, index: 0, capability: another }, b, 409)
  const stale = { ...first, rev: 1, op: uid(), parts: 1 }
  await sync('Write', stale, phone)
  advance(3601000)
  await sync('Commit', stale, phone, 409)
  assert.equal((await sync('Read', { ...head, index: 1 }, phone)).box, last.box)
  await call('revoke', { device: phone.device }, a)
  await sync('Read', { ...head, index: 0 }, phone, 401)
  await sync('Write', stale, phone, 401)
  const erase = { op: uid(), rev: head.rev }
  const cleared = await sync('Erase', erase)
  assert.deepEqual(await sync('Erase', erase), cleared)
  assert.equal(cleared.floor, 2)
  assert.equal(cleared.parts, 0)
  await sync('Read', { ...head, index: 0 }, a, 409)
  await sync('Write', stale, a, 409)
  const recreated = { ...first, rev: 2, op: uid(), parts: 1 }
  await sync('Write', recreated)
  assert.equal((await sync('Commit', recreated)).floor, 2)
})
test('whole library: a chunk count cannot be changed midway or committed with holes', async (t) => {
  const { call, access } = await local(t)
  const a = await access('mixing')
  const capability = token()
  await call('pair', { capability, proof: token() + token() }, a)
  const x = { rev: 0, op: uid(), parts: 2, capability }
  await call('libraryWrite', { ...x, index: 0, box: token() + token() }, a)
  await call('libraryWrite', { ...x, index: 2, parts: 3, box: token() + token() }, a)
  await call('libraryCommit', x, a, 409)
  assert.equal((await call('libraryHead', { capability }, a)).rev, 0)
})

test('a discussion exposes one paragraph only, even to editors and on stale retries', async (t) => {
  const { call, access, admit, create } = await local(t)
  const a = await access('essay'),
    b = await access('critic'),
    d = await access('reader')
  const room = uid()
  const input = {
    room,
    mode: 'room',
    discussionOnly: true,
    days: 1,
    title: '私密文件名',
    source: '未授权采访',
    body: secretLine,
  }
  for (const extra of [
    { body: '上文\n' + secretLine },
    { body: secretLine + '\r未授权' },
    { body: secretLine + '\u2029第二段' },
    { mode: 'card' },
    { discussionOnly: 'true' },
  ])
    await call('createRoom', { ...input, ...extra }, a, 400)
  assert.equal(a.discussionAvailable, true)
  assert.equal((await call('self', {}, b)).discussionAvailable, true)
  await call('createDiscussion', { ...input, discussionOnly: false }, a, 400)
  const r = await call('createDiscussion', input, a)
  assert.equal(r.discussionOnly, true)
  assert.equal(r.title, '单段评议')
  assert.match(r.source, /^[a-f0-9]{16}$/)
  assert.deepEqual(r.lines, [secretLine])
  assert.deepEqual(await call('createRoom', input, a), r)
  await call('createRoom', { ...input, discussionOnly: false }, a, 409)
  await call('createRoom', { ...input, body: '别的内容' }, a, 409)
  const normal = await create(a)
  await call('createRoom', { ...input, room: normal.id }, a, 409)
  for (const [guest, role] of [
    [b, 'edit'],
    [d, 'read'],
  ]) {
    const v = await call('invite', { room, access: role }, a)
    const meta = await call('peek', { code: v.code }, guest)
    assert.equal(meta.discussionOnly, true)
    assert.equal(meta.count, 1)
    assert.ok(!meta.source && !meta.lines && !JSON.stringify(meta).includes(secretLine))
    await call('request', { code: v.code, invite: v.invite, accept: true }, guest)
    await call('room', { room }, guest, 403)
    await admit(r, v, a, guest)
    const list = (await call('rooms', {}, guest)).rooms
    assert.equal(list.length, 1)
    assert.equal(list[0].discussionOnly, true)
    const view = await call('room', { room }, guest)
    assert.equal(view.discussionOnly, true)
    assert.deepEqual(view.lines, [secretLine])
    assert.doesNotMatch(JSON.stringify(view), /私密文件名|未授权采访/)
    await call('room', { room: normal.id }, guest, 403)
  }
  const n = {
    room,
    id: uid(),
    row: 1,
    rev: 1,
    kind: 'question',
    text: '对照组有几人？',
    keep: false,
  }
  await call('post', n, d, 403)
  await call('post', { ...n, keep: true }, b, 403)
  await call('post', { ...n, row: 2 }, b, 400)
  const updated = await call('post', n, b)
  assert.equal(updated.notes[0].text, n.text)
  for (const action of ['merge', 'task', 'claim', 'release', 'finish', 'reopen']) {
    for (const actor of [a, b])
      await call(action, { ...n, rev: 2, discussionOnly: false }, actor, 403)
  }
  await call('invite', { room, access: 'edit' }, b, 403)
  await call('offerTransfer', { room, user: b.user, rev: 2 }, a, 403)
  const response = await call(
    'post',
    { ...n, rev: 2, id: uid(), parent: n.id, text: '正在核对' },
    a,
  )
  const final = await call('kick', { room, user: b.user }, a)
  assert.equal(final.rev, response.rev + 1)
  assert.deepEqual(final.tasks, [])
  assert.equal(final.notes.length, 1)
  assert.equal(final.notes[0].parent, '')
  await call('room', { room }, b, 403)
  await call('close', { room, rev: final.rev }, a)
  await call('room', { room }, d, 403)
})

test('moving a project needs a live editor, explicit acceptance and a fresh revision', async (t) => {
  const { call, access, create, apply, admit, advance } = await local(t)
  const a = await access('cedar'),
    b = await access('spruce'),
    d = await access('birch')
  const r = await create(a),
    room = r.id
  await admit(r, await apply(r, a, b), a, b)
  await admit(r, await apply(r, a, d, 'read'), a, d)
  const job = { room, id: uid(), text: '复核引用', rev: r.rev }
  const task = await call('task', job, a)
  const offer = { room, user: b.user, rev: task.rev }
  await call('offerTransfer', offer, b, 403)
  await call('offerTransfer', { ...offer, user: d.user }, a, 403)
  const request = await call('offerTransfer', offer, a)
  assert.equal(request.access, 'owner')
  assert.equal((await call('room', { room }, d)).offer, undefined)
  assert.deepEqual((await call('room', { room }, b)).offer, request.offer)
  const confirm = { room, transfer: request.offer.id, rev: request.rev }
  await call('acceptTransfer', confirm, a, 403)
  await call('acceptTransfer', confirm, d, 403)
  await call('acceptTransfer', { ...confirm, transfer: uid() }, b, 409)
  const reset = await call('cancelTransfer', confirm, b)
  assert.ok(!reset.offer)
  await call('acceptTransfer', confirm, b, 403)
  const current = await call('offerTransfer', { ...offer, rev: reset.rev }, a)
  await call('acceptTransfer', { ...confirm, rev: current.rev }, b, 409)
  const outside = await access('poplar')
  const oldCode = await call('invite', { room, access: 'edit' }, a)
  await call('peek', { code: oldCode.code }, outside)
  const updated = await call('claim', { room, id: job.id, rev: current.rev }, b)
  const next = { room, transfer: current.offer.id, rev: current.rev }
  await call('acceptTransfer', next, b, 409)
  const result = await call('acceptTransfer', { ...next, rev: updated.rev }, b)
  assert.equal(result.access, 'owner')
  assert.equal(result.members.filter((m) => m.access === 'owner').length, 1)
  assert.equal(result.members.find((m) => m.user === a.user).access, 'edit')
  assert.ok(!result.offer && !result.invites.length)
  assert.deepEqual(result.tasks, updated.tasks)
  assert.deepEqual(result.lines, r.lines)
  await call('close', { room, rev: result.rev }, a, 403)
  await call('invite', { room, access: 'read' }, a, 403)
  assert.equal((await call('room', { room }, a)).access, 'edit')
  await call('peek', { code: oldCode.code }, outside, 403)
  await call('leave', { room }, d)
  const state = await call('room', { room }, b)
  await call('offerTransfer', { room, user: a.user, rev: state.rev }, b)
  await call('erase', { password: pass }, a)
  const saved = await call('room', { room }, b)
  assert.equal(saved.members.length, 1)
  assert.equal(saved.access, 'owner')
  assert.equal(saved.tasks[0].user, b.user)
  assert.ok(!saved.offer)
  const second = await call(
    'createRoom',
    {
      room: uid(),
      mode: 'room',
      title: '测绘',
      source: '草稿',
      body: secretLine + '\n复核',
      days: 7,
    },
    b,
  )
  await admit(second, await apply(second, b, d), b, d)
  const p = await call('offerTransfer', { room: second.id, user: d.user, rev: second.rev }, b)
  advance(86400001)
  const old = { room: second.id, transfer: p.offer.id, rev: p.rev }
  await call('acceptTransfer', old, d, 401)
  const newGuest = await access('birch', 'login')
  const newOwner = await access('spruce', 'login')
  await call('acceptTransfer', old, newGuest, 409)
  assert.ok(!(await call('room', { room: second.id }, newOwner)).offer)
  const q = await call('offerTransfer', { room: second.id, user: d.user, rev: p.rev }, newOwner)
  const cancelled = await call(
    'cancelTransfer',
    { room: second.id, transfer: q.offer.id, rev: q.rev },
    newOwner,
  )
  assert.ok(!cancelled.offer)
})
