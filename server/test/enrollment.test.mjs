import { test } from 'node:test'
import { strict as assert } from 'node:assert'
import { randomBytes } from 'node:crypto'
import { once } from 'node:events'
import { mkdtempSync, mkdirSync, readFileSync, readdirSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { createStudio } from '../studio/rpc.mjs'
import {
  database,
  token,
  issueEnrollment,
  cancelEnrollment,
  unclaimed,
  minute,
} from '../studio/records.mjs'

const key = () => randomBytes(32)
test('single-use enrollment management exposes references only and expires on the boundary', () => {
  const db = database(':memory:', key())
  try {
    const now = Date.now()
    const first = issueEnrollment(db, now)
    const second = issueEnrollment(db, now + 1)
    assert.notEqual(first.ref, second.ref)
    assert.notEqual(first.code, second.code)
    assert.deepEqual(
      unclaimed(db, now).map((v) => ({ ...v })),
      [{ ref: first.ref, issued: now, expires: now + 30 * minute }],
    )
    assert.equal(unclaimed(db, first.expires)[0].ref, second.ref)
    assert.equal(unclaimed(db, second.expires).length, 0)
    assert.throws(() => cancelEnrollment(db, second.code))
    assert.equal(cancelEnrollment(db, second.ref), true)
    assert.equal(cancelEnrollment(db, second.ref), false)
    for (let i = 0; i < 64; i++) issueEnrollment(db, second.expires)
    assert.throws(
      () => issueEnrollment(db, second.expires),
      (e) => e.status === 429,
    )
  } finally {
    db.close()
  }
})

test('file service ignores old master code, rejects revoked, expired, reused, concurrent and cross-service requests', async (t) => {
  const scratch = fileURLToPath(new URL('../../work/studio-test/', import.meta.url))
  mkdirSync(scratch, { recursive: true })
  const dir = mkdtempSync(resolve(scratch, 'pass-'))
  const location = resolve(dir, 'test.sqlite')
  const secret = key(),
    master = token(),
    pw = token()
  let at = Date.now()
  const srv = createStudio({ location, key: secret, enroll: master, now: () => at })
  const db = database(location, secret)
  const other = database(':memory:', secret)
  t.after(async () => {
    db.close()
    other.close()
    if (srv.listening) {
      srv.close()
      await once(srv, 'close')
    }
  })
  const url = await new Promise((ok) =>
    srv.listen(0, '127.0.0.1', () => ok('http://127.0.0.1:' + srv.address().port + '/studio/v1')),
  )
  async function call(login, code, extra = {}) {
    const response = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        action: 'register',
        login,
        enroll: code,
        device: '测试',
        password: pw,
        alias: '受邀同学',
        ...extra,
      }),
    })
    const body = await response.json()
    assert(!JSON.stringify(body).includes(pw))
    assert(!JSON.stringify(body).includes(code))
    return response.status
  }
  const pass = issueEnrollment(db, at)
  const old = issueEnrollment(other, at)
  assert.equal(await call('test1', old.code), 403)
  assert.equal(await call('test1', master), 403)
  assert.equal(await call('test1', pass.code, { password: 'short' }), 400)
  const out = await Promise.all([
    call('test1', pass.code),
    call('test2', pass.code.toUpperCase().replaceAll('-', '')),
  ])
  assert.deepEqual(out.sort(), [200, 403])
  assert.equal(await call('test3', pass.code), 403)
  assert.equal(unclaimed(db, at).length, 0)
  const revoked = issueEnrollment(db, at)
  assert(cancelEnrollment(db, revoked.ref))
  assert.equal(await call('test4', revoked.code), 403)
  const expires = issueEnrollment(db, at)
  at = expires.expires
  assert.equal(await call('test4', expires.code), 403)
  const valid = issueEnrollment(db, at)
  const owner = db.one('SELECT handle FROM users').handle
  assert.equal(await call(owner, valid.code), 401)
  assert.equal(await call('test4', valid.code), 200)
  assert.equal(db.one('SELECT count(*) AS n FROM users').n, 2)
  for (const name of readdirSync(dir)) {
    const bytes = readFileSync(resolve(dir, name))
    for (const p of [pass, revoked, expires, valid])
      for (const s of [p.code, p.code.replaceAll('-', '')]) assert(!bytes.includes(Buffer.from(s)))
  }
})
