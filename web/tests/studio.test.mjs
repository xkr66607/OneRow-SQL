import { test } from 'node:test'
import { strict as a } from 'node:assert'
import { randomUUID as id } from 'node:crypto'
import { once } from 'node:events'
import { createStudio } from '../../server/studio/rpc.mjs'
import { request, signed, serviceAddress, conclusions, StudioError } from '../src/studio-client.ts'
import {
  recovery,
  decode,
  openKey,
  seal,
  unlock,
  headers,
  writePad,
  readPad,
  trashPad,
  createPad,
} from '../src/pad-sync.ts'
import v from './studio-vector.json' with { type: 'json' }
test('origin must be explicitly trusted, credentials and paths outside root blocked', () => {
  for (const s of [
    'http://public.example',
    'file:///',
    'https://x.test/path',
    'https://a@b',
    'https://foo#x',
    'https://bar:0/x',
  ])
    a.throws(() => serviceAddress(s))
  a.equal(serviceAddress('https://campus.test/'), 'https://campus.test')
  a.equal(serviceAddress('http://127.0.0.1:8789'), 'http://127.0.0.1:8789')
})
test('AES-GCM public fixture, fresh nonces, authenticated user, version and id', async () => {
  const key = await openKey(v.key)
  a.equal(await decode(key, v.label, v.sealed), v.plain)
  const one = await seal(key, v.label, v.plain)
  a.notEqual(one, await seal(key, v.label, v.plain))
  await a.rejects(() => decode(key, v.label + 'user', one))
  await a.rejects(() =>
    decode(key, v.label, one.slice(0, 5) + (one[5] === 'a' ? 'b' : 'a') + one.slice(6)),
  )
  const other = await openKey(recovery())
  await a.rejects(() => decode(other, v.label, one))
})
test('server keeps opaque revisions, new device must have recovery, conflicts and tombstones survive reconnect', async (t) => {
  const app = createStudio()
  app.listen(0, '127.0.0.1')
  await once(app, 'listening')
  t.after(() => app.close())
  const url = 'http://127.0.0.1:' + app.address().port
  const login = { login: 'reader', password: recovery(), alias: '松', device: '桌面' }
  async function enter(action, device) {
    const { token, user, proof } = await request(
      { url, token: '' },
      action,
      { ...login, device },
      signed,
    )
    return { s: { url, token, user }, proof }
  }
  const first = await enter('register', '电脑')
  const phrase = recovery(),
    lock = await unlock(first.s, phrase, first.proof)
  const item = {
    ...createPad('电脑'),
    title: '低速风量',
    source: '原记录',
    body: '涡轮不再转动的原因',
  }
  const logs = []
  app.on('request', (req) => req.on('data', (chunk) => logs.push(chunk.toString())))
  a.equal(await writePad(lock, { item, base: 0, op: id() }), 1)
  const phone = await enter('login', '手机')
  await a.rejects(() => unlock(phone.s, recovery(), phone.proof), /恢复码/)
  const mobile = await unlock(phone.s, phrase, phone.proof)
  const files = await headers(mobile)
  a.equal(files.length, 1)
  a.deepEqual((await readPad(mobile, item.id)).item, item)
  const next = { ...item, body: '补充电流记录', cursor: '先复核传感器' }
  a.equal(await writePad(mobile, { item: next, base: 1, op: id() }), 2)
  const conflict = (e) => e instanceof StudioError && e.code === 409
  await a.rejects(() => writePad(lock, { item, base: 1, op: id() }), conflict)
  a.deepEqual((await readPad(lock, item.id)).item, next)
  await trashPad(lock, item.id, 2)
  a.equal((await headers(mobile))[0].removed, 1)
  await a.rejects(() => writePad(mobile, { item, base: 2, op: id() }), conflict)
  for (const value of [item.title, item.source, item.body, next.body, next.cursor, phrase])
    a.ok(!logs.join('').includes(value))
})
test('joint report labels minority opinions, gaps and exact duplicates only', () => {
  const a1 = { user: id(), alias: '小一', row: 1, kind: 'support', text: '有样本', merged: true }
  const a2 = { ...a1, user: id(), alias: '小二' }
  const notes = [
    a1,
    a2,
    { ...a1, kind: 'limit', text: '没有对照组' },
    { ...a1, row: 2, merged: false },
  ]
  const r = conclusions({ notes, tasks: [{ done: false }], lines: ['观察', '补录'] })
  a.equal(r.rows[0].authors.length, 2)
  a.equal(r.rows[1].authors.length, 1)
  a.deepEqual(r.missing, [2])
  a.deepEqual(r.contrast, [1])
  a.equal(r.unfinished.length, 1)
})
