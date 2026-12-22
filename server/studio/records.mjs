import { DatabaseSync } from 'node:sqlite'
import {
  createHash,
  createCipheriv,
  createDecipheriv,
  randomBytes,
  randomUUID,
  scrypt,
  timingSafeEqual,
} from 'node:crypto'
import { promisify } from 'node:util'

export function requireThat(ok, status = 400, kind = 'invalid') {
  if (ok) return
  throw Object.assign(new Error(kind), { status, kind })
}
export const allowed = (ok) => requireThat(ok, 403, 'denied')
export const fresh = (ok) => requireThat(ok, 409, 'changed')
export const limit = (ok) => requireThat(ok, 429, 'limited')
export const sha = (x) => createHash('sha256').update(x).digest('base64url')
export const token = () => randomBytes(32).toString('base64url')
export const id = () => randomUUID()
export function uuid(s) {
  requireThat(
    typeof s === 'string' &&
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(s),
  )
  return s
}
export function option(s, options) {
  requireThat(options.includes(s))
  return s
}
export function text(s, max, multi = false) {
  requireThat(
    typeof s === 'string' &&
      s.trim() &&
      s.length <= max &&
      s.isWellFormed() &&
      !/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F\u202a-\u202e\u2066-\u2069]/u.test(s) &&
      (multi || !/[\r\n\t]/.test(s)),
  )
  return s.trim()
}
export const minute = 60_000
export const hour = minute * 60
export const day = hour * 24
export function database(location, key) {
  requireThat(Buffer.isBuffer(key) && key.length === 32)
  const db = new DatabaseSync(location, {
    enableForeignKeyConstraints: true,
    allowExtension: false,
  })
  db.exec(`
    PRAGMA secure_delete = ON;
    PRAGMA journal_mode = WAL;
    PRAGMA busy_timeout = 3000;
    CREATE TABLE IF NOT EXISTS enrollment_passes (
      ref TEXT PRIMARY KEY, digest TEXT NOT NULL UNIQUE, issued INTEGER NOT NULL, expires INTEGER NOT NULL
    ) STRICT;
    CREATE TABLE IF NOT EXISTS users (
      id TEXT PRIMARY KEY, handle TEXT NOT NULL UNIQUE, salt TEXT NOT NULL, verifier TEXT NOT NULL, profile BLOB NOT NULL, proof TEXT
    ) STRICT;
    CREATE TABLE IF NOT EXISTS devices (
      id TEXT PRIMARY KEY, user TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, fingerprint TEXT NOT NULL UNIQUE,
      details BLOB NOT NULL, created INTEGER NOT NULL, seen INTEGER NOT NULL
    ) STRICT;
    CREATE INDEX IF NOT EXISTS user_devices ON devices(user);
    CREATE TABLE IF NOT EXISTS rooms (
      id TEXT PRIMARY KEY, owner TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      rev INTEGER NOT NULL, expires INTEGER NOT NULL, payload BLOB NOT NULL
    ) STRICT;
    CREATE TABLE IF NOT EXISTS grants (
      room TEXT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
      user TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, access TEXT NOT NULL, PRIMARY KEY(room,user)
    ) STRICT;
    CREATE INDEX IF NOT EXISTS participant ON grants(user);
    CREATE TABLE IF NOT EXISTS room_origins (
      room TEXT PRIMARY KEY REFERENCES rooms(id) ON DELETE CASCADE,
      author TEXT REFERENCES users(id) ON DELETE SET NULL
    ) STRICT;
    INSERT OR IGNORE INTO room_origins(room,author) SELECT id,owner FROM rooms WHERE rev=1;
    CREATE TABLE IF NOT EXISTS room_blocks (
      room TEXT NOT NULL, viewer TEXT NOT NULL, target TEXT NOT NULL,
      PRIMARY KEY(room,viewer,target),
      FOREIGN KEY(room,viewer) REFERENCES grants(room,user) ON DELETE CASCADE,
      FOREIGN KEY(room,target) REFERENCES grants(room,user) ON DELETE CASCADE
    ) STRICT;
    CREATE TABLE IF NOT EXISTS room_mutes (
      room TEXT NOT NULL, target TEXT NOT NULL, PRIMARY KEY(room,target),
      FOREIGN KEY(room,target) REFERENCES grants(room,user) ON DELETE CASCADE
    ) STRICT;
    CREATE TABLE IF NOT EXISTS room_cases (
      id TEXT PRIMARY KEY, room TEXT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
      opened INTEGER NOT NULL, info BLOB NOT NULL, evidence BLOB
    ) STRICT;
    CREATE INDEX IF NOT EXISTS room_case_items ON room_cases(room,opened);
    CREATE TABLE IF NOT EXISTS case_access (
      id TEXT PRIMARY KEY, item TEXT NOT NULL REFERENCES room_cases(id) ON DELETE CASCADE,
      at INTEGER NOT NULL, detail BLOB NOT NULL
    ) STRICT;
    CREATE INDEX IF NOT EXISTS case_history ON case_access(item,at);
    CREATE TABLE IF NOT EXISTS invites (
      id TEXT PRIMARY KEY, room TEXT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
      key_hash TEXT NOT NULL UNIQUE, access TEXT NOT NULL,
      guest TEXT REFERENCES users(id) ON DELETE CASCADE, expires INTEGER NOT NULL
    ) STRICT;
    CREATE TABLE IF NOT EXISTS pad_devices (
       user TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE, digest TEXT NOT NULL
    ) STRICT;
    CREATE TABLE IF NOT EXISTS pads (
      user TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, id TEXT NOT NULL,
      rev INTEGER NOT NULL, op TEXT NOT NULL, box TEXT, updated INTEGER NOT NULL,
      PRIMARY KEY(user,id)
    ) STRICT;
    CREATE TABLE IF NOT EXISTS libraries (
      user TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
      rev INTEGER NOT NULL, op TEXT NOT NULL, parts INTEGER NOT NULL,
      updated INTEGER NOT NULL, floor INTEGER NOT NULL
    ) STRICT;
    CREATE TABLE IF NOT EXISTS library_chunks (
      user TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, op TEXT NOT NULL,
      position INTEGER NOT NULL, rev INTEGER NOT NULL, parts INTEGER NOT NULL,
      box TEXT NOT NULL, updated INTEGER NOT NULL, PRIMARY KEY(user,op,position)
    ) STRICT;
    CREATE INDEX IF NOT EXISTS pending_chunks ON library_chunks(updated);
    CREATE TABLE IF NOT EXISTS account_resets (
      user TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE, digest TEXT NOT NULL UNIQUE, created INTEGER NOT NULL
    ) STRICT;
    CREATE TABLE IF NOT EXISTS allowances (
      user TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE, date INTEGER NOT NULL, used INTEGER NOT NULL
    ) STRICT;
    CREATE TABLE IF NOT EXISTS events (
      id INTEGER PRIMARY KEY, user TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      at INTEGER NOT NULL, kind TEXT NOT NULL
    ) STRICT;
    CREATE INDEX IF NOT EXISTS history ON events(user,id);
    CREATE TABLE IF NOT EXISTS metadata (key TEXT PRIMARY KEY, value BLOB NOT NULL) STRICT;
  `)
  const stmts = new Map()
  function statement(sql) {
    if (!stmts.has(sql)) stmts.set(sql, db.prepare(sql))
    return stmts.get(sql)
  }
  const stmt =
    (call) =>
    (sql, ...args) =>
      statement(sql)[call](...args)
  const one = stmt('get'),
    all = stmt('all'),
    run = stmt('run')
  function atomic(fn) {
    db.exec('BEGIN IMMEDIATE')
    try {
      const out = fn()
      if (out instanceof Promise) throw Error('async transaction')
      db.exec('COMMIT')
      return out
    } catch (e) {
      db.exec('ROLLBACK')
      throw e
    }
  }
  function seal(label, record) {
    const iv = randomBytes(12)
    const c = createCipheriv('aes-256-gcm', key, iv)
    c.setAAD(Buffer.from('studio.v1:' + label))
    return Buffer.concat([iv, c.update(JSON.stringify(record), 'utf8'), c.final(), c.getAuthTag()])
  }
  function open(label, bytes) {
    const b = Buffer.from(bytes)
    const c = createDecipheriv('aes-256-gcm', key, b.subarray(0, 12))
    c.setAAD(Buffer.from('studio.v1:' + label))
    c.setAuthTag(b.subarray(-16))
    return JSON.parse(Buffer.concat([c.update(b.subarray(12, -16)), c.final()]).toString())
  }
  run('INSERT OR IGNORE INTO metadata VALUES(?,?)', 'version', seal('version', 1))
  try {
    requireThat(
      open('version', one('SELECT value FROM metadata WHERE key=?', 'version').value) === 1,
    )
  } catch {
    db.close()
    throw Error('Workspace key does not match this database')
  }
  function event(user, at, kind) {
    run('INSERT INTO events(user,at,kind) VALUES(?,?,?)', user, at, kind)
    run(
      'DELETE FROM events WHERE user=? AND id <= (SELECT id FROM events WHERE user=? ORDER BY id DESC LIMIT 1 OFFSET 99)',
      user,
      user,
    )
  }
  function prune(now) {
    run('DELETE FROM devices WHERE seen<=? OR created<=?', now - 12 * hour, now - 7 * day)
    run('DELETE FROM rooms WHERE expires<=?', now)
    run('DELETE FROM invites WHERE expires<=?', now)
    run('DELETE FROM enrollment_passes WHERE expires<=?', now)
    run(`DELETE FROM library_chunks WHERE updated<=? AND NOT EXISTS (
          SELECT 1 FROM libraries l WHERE l.user=library_chunks.user AND l.op=library_chunks.op)`,now-hour)
  }
  return { one, all, run, atomic, seal, open, event, prune, close: () => db.close() }
}

// Only a local administrator may issue or revoke passes. No remote issuance endpoint.
export function issueEnrollment(db, now = Date.now()) {
  return db.atomic(() => {
    db.run('DELETE FROM enrollment_passes WHERE expires<=?', now)
    limit(db.one('SELECT count(*) AS n FROM enrollment_passes').n < 64)
    const ref = randomBytes(6).toString('hex')
    const value = randomBytes(16).toString('hex')
    const expires = now + 30 * minute
    db.run('INSERT INTO enrollment_passes VALUES(?,?,?,?)', ref, sha('enroll.v1/' + value), now, expires)
    return { ref, code: value.match(/.{4}/g).join('-'), expires }
  })
}
export function unclaimed(db, now = Date.now()) {
  return db.all('SELECT ref,issued,expires FROM enrollment_passes WHERE issued<=? AND expires>? ORDER BY issued', now, now)
}
export function cancelEnrollment(db, ref) {
  requireThat(typeof ref === 'string' && /^[0-9a-f]{12}$/.test(ref))
  return db.run('DELETE FROM enrollment_passes WHERE ref=?', ref).changes === 1
}

const derive = promisify(scrypt)
export function sessions(db, now, maxAccounts, joinKey) {
  const { one, run, all, seal, open, event, atomic } = db
  const deny = (ok) => requireThat(ok, 401, 'login')
  const fake = randomBytes(16).toString('base64url')
  const failures = new Map()
  let busy = 0
  function auth(secret, at) {
    deny(typeof secret === 'string' && /^[\w-]{43}$/.test(secret))
    const s = one('SELECT * FROM devices WHERE fingerprint=?', sha(secret))
    deny(s && s.seen > at - 12 * hour && s.created > at - 7 * day)
    if (at - s.seen > minute) run('UPDATE devices SET seen=? WHERE id=?', at, s.id)
    return s
  }
  function name(user) {
    const v = one('SELECT profile FROM users WHERE id=?', user)
    return v ? open('profile/' + user, v.profile).alias : '已退出'
  }
  function describe(s) {
    const profile = one('SELECT handle,proof FROM users WHERE id=?', s.user)
    return {
      user: s.user,
      device: s.id,
      alias: name(s.user),
      login: profile.handle,
      proof: profile.proof || '',
      devices: all(
        'SELECT id,details,created,seen FROM devices WHERE user=? ORDER BY seen DESC',
        s.user,
      ).map(({ id, details, created, seen }) => ({
        id,
        created,
        seen,
        label: open('device/' + id, details).label,
      })),
      events: all('SELECT at,kind FROM events WHERE user=? ORDER BY id DESC LIMIT 40', s.user),
    }
  }
  async function account(b, secret, erase) {
    const freshAccount = b.action === 'register'
    const issue = b.action === 'resetCode'
    const reset = b.action === 'recover'
    const prior = erase || issue ? auth(secret, now()) : null
    const handle = prior
      ? one('SELECT handle FROM users WHERE id=?', prior.user).handle
      : text(b.login, 36).toLowerCase()
    const label = prior || reset ? '' : text(b.device, 40)
    let passDigest
    if (freshAccount && joinKey === null) {
      const code = text(b.enroll, 100).replace(/[- ]/g, '').toLowerCase()
      allowed(/^[0-9a-f]{32}$/.test(code))
      passDigest = sha('enroll.v1/' + code)
      const at = now()
      allowed(one('SELECT ref FROM enrollment_passes WHERE digest=? AND issued<=? AND expires>?', passDigest, at, at))
    } else if (freshAccount && joinKey) {
      const given = sha(text(b.enroll, 100))
      allowed(timingSafeEqual(Buffer.from(given), Buffer.from(sha(joinKey))))
    }
    const alias = freshAccount ? text(b.alias, 28) : ''
    requireThat(/^[a-z0-9][a-z0-9._-]{3,35}$/.test(handle))
    requireThat(
      typeof b.password === 'string' &&
        b.password.trim().length >= 12 &&
        b.password.length <= 128 &&
        b.password.isWellFormed(),
    )
    const entry = one('SELECT id,salt,verifier FROM users WHERE handle=?', handle)
    if (reset) requireThat(typeof b.recovery==='string' && /^[\w-]{43}$/.test(b.recovery))
    const salt = (freshAccount || reset) ? randomBytes(16).toString('base64url') : entry?.salt || fake
    const key = sha(handle)
    for (const [k, v] of failures) if (v.until <= now()) failures.delete(k)
    limit((failures.get(key)?.count || 0) < 6 && failures.size < 3000 && busy < 2)
    const fail = failures.get(key) || { count: 0, until: now() + 5 * minute }
    fail.count++
    failures.set(key, fail)
    busy++
    let hash
    try {
      hash = await derive(b.password, salt, 32, {
        N: 2 ** 17,
        r: 8,
        p: 1,
        maxmem: 192 * 1024 * 1024,
      })
    } finally {
      busy--
    }
    return atomic(() => {
      const at = now()
      db.prune(at)
      const user = entry?.id || id()
      if (reset) {
        const record = one('SELECT digest FROM account_resets WHERE user=?',user)
        const matches = timingSafeEqual(Buffer.from(sha(b.recovery)),Buffer.from(record?.digest || sha(fake)))
        deny(matches && entry && record)
        deny(run('DELETE FROM account_resets WHERE user=? AND digest=?',user,record.digest).changes===1)
        deny(run('UPDATE users SET salt=?,verifier=? WHERE id=? AND verifier=?',salt,hash.toString('base64url'),user,entry.verifier).changes===1)
        run('DELETE FROM devices WHERE user=?',user)
        event(user,at,'passwordChanged')
        failures.delete(key)
        return {ok:true}
      }
      if (freshAccount) {
        deny(!entry && !one('SELECT id FROM users WHERE handle=?', handle))
        limit(one('SELECT count(*) AS n FROM users').n < maxAccounts)
        // The password derivation above yields. Recheck expiry and consume within the account transaction.
        if (passDigest) {
          allowed(run('DELETE FROM enrollment_passes WHERE digest=? AND issued<=? AND expires>?', passDigest, at, at).changes === 1)
        }
        run(
          'INSERT INTO users VALUES(?,?,?,?,?,NULL)',
          user,
          handle,
          salt,
          hash.toString('base64url'),
          seal('profile/' + user, { alias }),
        )
      } else {
        const match = timingSafeEqual(hash, Buffer.from(entry?.verifier || sha(fake), 'base64url'))
        deny(
          entry &&
            match &&
            one('SELECT id FROM users WHERE id=? AND verifier=?', user, entry.verifier),
        )
      }
      failures.delete(key)
      if (issue) {
        deny(auth(secret,at).user===user)
        const recovery=token()
        run('INSERT INTO account_resets VALUES(?,?,?) ON CONFLICT(user) DO UPDATE SET digest=excluded.digest,created=excluded.created',user,sha(recovery),at)
        event(user,at,'resetIssued')
        return {recovery}
      }
      if (erase) {
        deny(auth(secret, at).user === user)
        erase(user, at)
        run('DELETE FROM users WHERE id=?', user)
        return { ok: true }
      }
      // Keep a way back in even when the device list is full.
      const excess = all(
        'SELECT id FROM devices WHERE user=? ORDER BY seen DESC,id LIMIT -1 OFFSET 11',
        user,
      )
      for (const row of excess) run('DELETE FROM devices WHERE id=?', row.id)
      const tokenValue = token()
      const device = id()
      run(
        'INSERT INTO devices VALUES(?,?,?,?,?,?)',
        device,
        user,
        sha(tokenValue),
        seal('device/' + device, { label }),
        at,
        at,
      )
      event(user, at, freshAccount ? 'registered' : 'signedIn')
      return { ...describe({ id: device, user }), token: tokenValue }
    })
  }
  return { auth, account, describe, name }
}
