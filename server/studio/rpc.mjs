import { createServer } from 'node:http'
import { randomBytes, timingSafeEqual } from 'node:crypto'
import {
  database,
  sessions,
  requireThat,
  allowed,
  fresh,
  limit,
  uuid,
  minute,
  sha,
} from './records.mjs'
import { library } from './library.mjs'
import { boards } from './boards.mjs'
import { createGateway } from '../app.mjs'

function validBox(box, max) {
  requireThat(
    typeof box === 'string' &&
      box.length >= 44 &&
      box.length <= max &&
      /^[a-zA-Z0-9_-]+$/.test(box),
  )
  return box
}
function pads(db, b, user, at) {
  const { one, run, all, event } = db
  const proof = one('SELECT proof FROM users WHERE id=?', user).proof
  if (b.action === 'pair') {
    fresh(!proof)
    requireThat(typeof b.capability === 'string' && /^[\w-]{43}$/.test(b.capability))
    run('INSERT INTO pad_devices VALUES(?,?)', user, sha(b.capability))
    run('UPDATE users SET proof=? WHERE id=?', validBox(b.proof, 512), user)
    event(user, at, 'paired')
    return { ok: true }
  }
  // A login without the recovery material may not download or replace even opaque revisions.
  const expected = one('SELECT digest FROM pad_devices WHERE user=?', user)?.digest
  allowed(
    proof &&
      expected &&
      typeof b.capability === 'string' &&
      timingSafeEqual(Buffer.from(sha(b.capability)), Buffer.from(expected)),
  )
  if (b.action.startsWith('library')) return library(db,b,user,at,validBox)
  if (b.action === 'pads')
    return {
      list: all(
        'SELECT id,rev,updated,box IS NULL AS removed FROM pads WHERE user=? ORDER BY updated DESC',
        user,
      ),
    }
  const key = uuid(b.id)
  const old = one('SELECT id,rev,op,updated,box FROM pads WHERE user=? AND id=?', user, key)
  if (b.action === 'download') {
    allowed(old && old.box)
    return old
  }
  requireThat(b.action === 'upload' || b.action === 'trash')
  const op = uuid(b.op)
  const next = b.action === 'upload' ? validBox(b.box, 180000) : null
  if (old && old.op === op) {
    fresh(old.box === next)
    return { rev: old.rev, updated: old.updated }
  }
  fresh((old?.rev || 0) === b.rev && (!old || old.box !== null))
  const rev = b.rev + 1
  if (old) {
    run(
      'UPDATE pads SET rev=?,op=?,updated=?,box=? WHERE user=? AND id=?',
      rev,
      op,
      at,
      next,
      user,
      key,
    )
  } else {
    requireThat(next)
    limit(one('SELECT count(*) AS n FROM pads WHERE user=?', user).n < 500)
    run('INSERT INTO pads VALUES(?,?,?,?,?,?)', user, key, rev, op, next, at)
  }
  if (next === null) event(user, at, 'padDeleted')
  return { rev, updated: at }
}

function throttle() {
  const recent = new Map()
  return (key, max, now) => {
    let state = recent.get(key)
    if (!state || state.until <= now) {
      if (recent.size > 4000) {
        for (const [k, v] of recent) if (v.until <= now) recent.delete(k)
        limit(recent.size < 4096)
      }
      state = { until: now + minute, count: 0 }
      recent.set(key, state)
    }
    limit(++state.count <= max)
  }
}

export function createStudio({
  location = ':memory:',
  key = location === ':memory:' ? randomBytes(32) : null,
  webOrigin = '',
  now = Date.now,
  maxAccounts = 200,
  enroll = '',
  host = '',
  model = null,
  web = null,
} = {}) {
  if (webOrigin) {
    const u = new URL(webOrigin)
    requireThat(
      u.origin === webOrigin &&
        !u.hostname.includes('*') &&
        (u.protocol === 'https:' ||
          (u.protocol === 'http:' && ['127.0.0.1', 'localhost'].includes(u.hostname))),
    )
  }
  if (host) requireThat(/^[a-zA-Z0-9_.:-]+$/.test(host))
  if (model) {
    for (const limit of [model.daily,model.limit])requireThat(Number.isSafeInteger(limit)&&limit>=1&&limit<=10000)
    requireThat(typeof model.ask==='function' && model.info && typeof model.info.model==='string')
  }
  const check = throttle()
  const db = database(location, key)
  // Fixed registration secrets exist only for isolated in-memory test fixtures.
  const accounts = sessions(db, now, maxAccounts, location === ':memory:' ? enroll : null)
  const rooms = boards(db, accounts.name)
  function authorize(header,charge) {
    const secret = /^Bearer ([\w-]{43})$/.exec(header||'')?.[1]
    try {
      return db.atomic(()=>{
        const at=now()
        const user=accounts.auth(secret,at).user
        const date=Math.floor((at+8*3600000)/86400000)
        const row=db.one('SELECT used FROM allowances WHERE user=? AND date=?',user,date)
        const used=row?.used||0
        if(charge && used<model.daily)db.run(
          'INSERT INTO allowances VALUES(?,?,?) ON CONFLICT(user) DO UPDATE SET date=excluded.date,used=excluded.used',
          user,date,used+1)
        return Math.max(0,model.daily-used)
      })
    }catch{return -1}
  }
  const gateway=model?createGateway({
    account:{authorize}, metadata:model.info,ask:model.ask,limit:model.limit,webOrigin,clock:now,
  }):null
  db.prune(now())
  async function process(b, secret, addr) {
    const at = now()
    requireThat(
      typeof b === 'object' && b !== null && !Array.isArray(b) && typeof b.action === 'string',
    )
    if (['register', 'login', 'erase', 'resetCode','recover'].includes(b.action)) {
      check('account/' + addr, 25, at)
      const result = await accounts.account(b, secret, b.action === 'erase' ? rooms.erase : null)
      return ['register','login'].includes(b.action)?{...result,aiAvailable:!!model,discussionAvailable:true}:result
    }
    return db.atomic(() => {
      db.prune(at)
      const s = accounts.auth(secret, at)
      const user = s.user
      const chunk = b.action === 'libraryRead' || b.action === 'libraryWrite'
      check((chunk?'chunk/':'read/') + user, chunk?800:250, at)
      if (!chunk && !['libraryHead','self', 'rooms', 'room', 'pads', 'download'].includes(b.action))
        check('write/' + user, 75, at)
      if (['peek', 'request', 'invite'].includes(b.action)) check('invites/' + user, 24, at)
      if (b.action === 'self') return {...accounts.describe(s),aiAvailable:!!model,discussionAvailable:true}
      if (b.action === 'logout' || b.action === 'revoke') {
        const device = b.action === 'logout' ? s.id : uuid(b.device)
        allowed(db.run('DELETE FROM devices WHERE user=? AND id=?', user, device).changes === 1)
        db.event(user, at, device === s.id ? 'signedOut' : 'revoked')
        return { ok: true }
      }
      if (b.action.startsWith('library') || ['pads', 'download', 'upload', 'trash', 'pair'].includes(b.action))
        return pads(db, b, user, at)
      return rooms.handle(b, user, at)
    })
  }
  const server = createServer(
    { requestTimeout: 15000, headersTimeout: 10000, maxHeaderSize: 8192 },
    async (req, res) => {
      if (!host || req.headers.host === host) {
        if (gateway && ['/v1/status','/v1/help'].includes(req.url)){
          try { check('model/'+req.socket.remoteAddress,200,now()) }
          catch { res.writeHead(429,{'Cache-Control':'no-store'}); res.end(); return }
          gateway.emit('request',req,res)
          return
        }
        if (web && web(req,res)) return
      }
      res.setHeader('Cache-Control', 'private, no-store')
      res.setHeader('X-Content-Type-Options', 'nosniff')
      res.setHeader('Content-Type', 'application/json; charset=utf-8')
      res.setHeader('Referrer-Policy', 'no-referrer')
      res.setHeader('Content-Security-Policy', "default-src 'none'")
      res.setHeader('Vary', 'Origin')
      function send(status, body) {
        res.writeHead(status)
        res.end(body ? JSON.stringify(body) : '')
      }
      try {
        const addr = req.socket.remoteAddress
        check('http/' + addr, 1500, now())
        requireThat(req.url === '/studio/v1', 404, 'missing')
        if (host) allowed(req.headers.host === host)
        const origin = req.headers.origin
        if (origin !== undefined) {
          allowed(webOrigin && origin === webOrigin)
          res.setHeader('Access-Control-Allow-Origin', webOrigin)
          if (req.method === 'OPTIONS') {
            allowed(req.headers['access-control-request-method'] === 'POST')
            res.setHeader('Access-Control-Allow-Methods', 'POST')
            res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization')
            return send(204)
          }
        }
        requireThat(req.method === 'POST', 405, 'method')
        requireThat(
          /^application\/json(?:;\s*charset=utf-8)?$/i.test(req.headers['content-type'] || ''),
          415,
          'json',
        )
        const cap = 198000
        requireThat(!(Number(req.headers['content-length']) > cap), 413, 'large')
        const chunks = []
        let total = 0
        for await (const chunk of req) {
          total += chunk.length
          requireThat(total <= cap, 413, 'large')
          chunks.push(chunk)
        }
        let b
        try {
          b = JSON.parse(new TextDecoder('utf8', { fatal: true }).decode(Buffer.concat(chunks)))
        } catch {
          requireThat(false)
        }
        const secret = /^Bearer ([\w-]{43})$/.exec(req.headers.authorization || '')?.[1]
        const answer = await process(b, secret, addr)
        send(200, answer)
      } catch (e) {
        const status = e?.kind && Number.isInteger(e.status) ? e.status : 500
        if (status === 429) res.setHeader('Retry-After', '300')
        // No credentials, invitation codes, statements, database paths or provider details in responses/logs.
        if (!res.headersSent) send(status, { error: status === 500 ? 'unavailable' : e.kind })
        else res.destroy()
      }
    },
  )
  const sweep = setInterval(() => db.prune(now()), minute)
  sweep.unref()
  server.on('close', () => {
    clearInterval(sweep)
    db.close()
  })
  return server
}
