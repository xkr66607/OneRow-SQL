import {
  allowed,
  day,
  fresh,
  id,
  limit,
  minute,
  option,
  requireThat,
  sha,
  text,
  uuid,
} from './records.mjs'
import { forgetMaterial, forgetMember } from './disciplines.mjs'

export const safetyActions = new Set(['report', 'appeal', 'blockMember', 'muteMember'])
const reasons = ['harassment', 'impersonation', 'leak', 'copyright', 'cheating', 'harm']
const appealTime = 2 * day
const infoLabel = (room, item) => 'review/info/' + room + '/' + item
const evidenceLabel = (room, item) => 'review/quote/' + room + '/' + item
const identity = (room, user) => (user ? sha('review/member/' + room + '/' + user) : '')
const fingerprint = (room, value) =>
  sha('review/body/' + room + '/' + value.normalize('NFKC').replace(/\s+/gu, ' ').trim())
const isHeld = (c) => c.status === 'held' || c.status === 'appeal' || c.outcome === 'restricted'
const roleOf = (c, member) =>
  member === c.reporter ? 'reporter' : member === c.author ? 'author' : null
const appealAllowed = (c, role, at) =>
  at < c.decided + appealTime &&
  ((c.status === 'dismissed' && role === 'reporter') ||
    (c.status === 'upheld' && role === 'author'))
const casesIn = (db, room) =>
  db
    .all('SELECT id,info FROM room_cases WHERE room=? ORDER BY opened DESC,id', room)
    .map((v) => db.open(infoLabel(room, v.id), v.info))
function updateCase(db, room, c) {
  fresh(
    db.run(
      'UPDATE room_cases SET info=? WHERE id=? AND room=?',
      db.seal(infoLabel(room, c.id), c),
      c.id,
      room,
    ).changes === 1,
  )
}

function privateStatus(c, role, at) {
  return {
    id: c.id,
    role,
    kind: c.kind,
    row: c.row,
    reason: c.reason,
    status: c.status,
    at: c.at,
    canAppeal: appealAllowed(c, role, at),
    ...(c.outcome ? { outcome: c.outcome } : {}),
  }
}
function acceptFields(b, extras) {
  const names = new Set(['action', 'room', 'rev', ...extras])
  requireThat(Object.keys(b).every((k) => names.has(k)))
}
// Before review, hide already published copies of a substantial selection even if
// surrounded by other words. Store field fingerprints, not additional text.
function copiedFields(c, room, quote) {
  const clean = (s) => s.normalize('NFKC').replace(/\s+/gu, ' ').trim()
  const needle = clean(quote)
  if (needle.length < 6) return []
  const fields = [
    quote,
    c.title,
    c.source,
    ...c.lines,
    ...c.notes.map((v) => v.text),
    ...c.tasks.map((v) => v.text),
  ]
  const w = c.workshop
  if (w)
    fields.push(
      w.question,
      ...w.needs,
      ...w.people.flatMap((v) => [v.major, ...v.skills, v.concept, v.meaning, v.boundary]),
      ...w.paths.flatMap((v) => [v.bridge, v.limit]),
    )
  return [
    ...new Set(fields.filter((s) => clean(s).includes(needle)).map((s) => fingerprint(room, s))),
  ]
}

function descendants(notes, roots) {
  const hidden = new Set(roots)
  // Parent notes precede replies. Keep their IDs in a case even if an author retracts.
  for (const n of notes) if (n.parent && hidden.has(n.parent)) hidden.add(n.id)
  return hidden
}

// Metadata is sealed separately from the evidence. Normal room views and permissions
// never open a quote, including for the room owner and either party to the report.
export function roomSafety(db, r, c, user, at = 0) {
  const room = r.id,
    owner = r.access === 'owner',
    member = identity(room, user)
  const origin = db.one('SELECT author FROM room_origins WHERE room=?', room)
  const roster = db.all('SELECT user,access FROM grants WHERE room=?', room)
  const blocks = db.all(
    'SELECT viewer,target FROM room_blocks WHERE room=? AND (viewer=? OR target=?)',
    room,
    user,
    user,
  )
  const blocked = blocks.filter((v) => v.viewer === user).map((v) => v.target)
  const silenced = db.all('SELECT target FROM room_mutes WHERE room=?', room).map((v) => v.target)
  const muted = owner ? silenced : silenced.filter((v) => v === user)
  const cannotContact = (other) =>
    other !== user && blocks.some((v) => v.viewer === other || v.target === other)
  const cases = casesIn(db, room)
  const held = cases.filter(isHeld)
  const heldRows = new Set(held.filter((v) => v.kind === 'line').map((v) => v.row))
  const digest = new Set(held.flatMap((v) => [v.body, ...(v.copies || [])]))
  const withheld = (value) =>
    digest.size > 0 && typeof value === 'string' && digest.has(fingerprint(room, value))
  c.lines.forEach((s, i) => {
    if (withheld(s)) heldRows.add(i + 1)
  })
  const removed = descendants(c.notes, [
    ...held.flatMap((v) => v.affected),
    ...c.notes
      .filter((n) => heldRows.has(n.row) || blocked.includes(n.user) || withheld(n.text))
      .map((n) => n.id),
  ])
  const visible = c.notes.filter((n) => !removed.has(n.id))
  const tasks = c.tasks.filter((t) => !withheld(t.text))
  const lines = c.lines.map((s, i) => (heldRows.has(i + 1) ? '…' : s))
  const canReportLines = !!origin && origin.author !== user && heldRows.size < c.lines.length
  const safety = {
    blocked,
    muted,
    heldRows: [...heldRows].sort((a, b) => a - b),
    canReportLines,
    cases: cases.flatMap((v) => {
      const role = roleOf(v, member)
      return role ? [privateStatus(v, role, at)] : []
    }),
  }
  function restrict(c) {
    c.notes = visible
    c.tasks = tasks
    c.lines = lines
    if (withheld(c.title)) c.title = '…'
    if (withheld(c.source)) c.source = '…'
    c.safety = safety
    for (const k of removed) forgetMaterial(c, k)
    for (const k of blocked) forgetMember(c, k)
    const w = c.workshop
    if (w) {
      if (withheld(w.question) || w.needs.some(withheld)) delete c.workshop
      else {
        for (const p of [...w.people])
          if ([p.major, ...p.skills, p.concept, p.meaning, p.boundary].some(withheld))
            forgetMaterial(c, p.note)
        w.paths = w.paths.filter((p) => !withheld(p.bridge) && !withheld(p.limit))
      }
    }
  }
  function fileReport(b) {
    acceptFields(b, ['kind', 'row', 'id', 'reason', 'quote'])
    const kind = option(b.kind, ['line', 'note'])
    const row = b.row
    const reason = option(b.reason, reasons)
    requireThat(Number.isInteger(row) && row >= 1 && row <= c.lines.length)
    // text validates the raw length and Unicode. Do not normalize a student's selection.
    text(b.quote, 160, true)
    const quote = b.quote
    let material = '',
      author = '',
      note = ''
    if (kind === 'line') {
      requireThat(b.id === undefined || b.id === '')
      allowed(canReportLines && !heldRows.has(row))
      author = origin.author
      material = c.lines[row - 1]
    } else {
      note = uuid(b.id)
      const n = visible.find((n) => n.id === note)
      allowed(n && n.row === row && n.user !== user)
      author = n.user
      material = n.text
    }
    allowed(material.includes(quote))
    fresh(
      !cases.some((v) => v.kind === kind && (kind === 'line' ? v.row === row : v.note === note)),
    )
    limit(
      cases.length < 320 &&
        cases.filter((v) => v.reporter === member && ['held', 'appeal'].includes(v.status)).length <
          8,
    )
    const item = id()
    const entry = {
      id: item,
      kind,
      row,
      note,
      reason,
      status: 'held',
      at,
      author: identity(room, author),
      reporter: member,
      body: fingerprint(room, material),
      copies: copiedFields(c, room, quote),
      affected: note ? [...descendants(c.notes, [note])] : [],
    }
    db.run(
      'INSERT INTO room_cases VALUES(?,?,?,?,?)',
      item,
      room,
      at,
      db.seal(infoLabel(room, item), entry),
      db.seal(evidenceLabel(room, item), { quote }),
    )
  }
  function apply(b) {
    fresh(b.rev === r.rev)
    if (b.action === 'report') return fileReport(b)
    if (b.action === 'appeal') {
      acceptFields(b, ['caseId'])
      const key = uuid(b.caseId)
      const v = cases.find((x) => x.id === key)
      allowed(v && appealAllowed(v, roleOf(v, member), at))
      v.status = 'appeal'
      v.appealed = at
      delete v.outcome
      updateCase(db, room, v)
      return
    }
    acceptFields(b, ['user', 'enabled'])
    requireThat(typeof b.enabled === 'boolean')
    const target = uuid(b.user)
    const who = roster.find((m) => m.user === target)
    allowed(who && target !== user)
    if (b.action === 'blockMember') {
      if (b.enabled) db.run('INSERT OR IGNORE INTO room_blocks VALUES(?,?,?)', room, user, target)
      else
        db.run('DELETE FROM room_blocks WHERE room=? AND viewer=? AND target=?', room, user, target)
    } else {
      allowed(owner && who.access === 'edit')
      if (b.enabled) db.run('INSERT OR IGNORE INTO room_mutes VALUES(?,?)', room, target)
      else db.run('DELETE FROM room_mutes WHERE room=? AND target=?', room, target)
    }
    if (
      b.enabled &&
      c.offer &&
      ((c.offer.user === target && owner) || (c.offer.user === user && target === r.owner))
    )
      delete c.offer
  }

  function check(b) {
    if (!cases.length && !blocks.length && !silenced.length) return
    const action = b.action
    if (['post', 'offerSkill', 'linkFields'].includes(action)) allowed(!silenced.includes(user))
    if (action === 'offerTransfer') allowed(!silenced.includes(b.user) && !cannotContact(b.user))
    if (action === 'acceptTransfer') allowed(!silenced.includes(user) && !cannotContact(r.owner))
    if (action === 'post') {
      allowed(!heldRows.has(b.row))
      if (b.parent) {
        const parent = visible.find((n) => n.id === b.parent)
        allowed(parent && !cannotContact(parent.user))
      }
      allowed(
        !removed.has(b.id) &&
          !cases.some((x) => x.note === b.id && !c.notes.some((n) => n.id === b.id)),
      )
    }
    if (action === 'merge') allowed(visible.some((n) => n.id === b.id))
    if (action === 'offerSkill') allowed(visible.some((n) => n.id === b.note))
    if (['claim', 'release', 'reopen', 'finish'].includes(action))
      allowed(tasks.some((t) => t.id === b.id))
    if (['task', 'post', 'frameProblem', 'offerSkill', 'linkFields'].includes(action))
      allowed(
        !Object.entries(b).some(
          ([k, v]) => !['action', 'room', 'id', 'topic', 'user'].includes(k) && withheld(v),
        ),
      )
    if (['linkFields', 'openRoles', 'offerSkill'].includes(action)) {
      const scoped = { ...c, workshop: structuredClone(c.workshop) }
      restrict(scoped)
      const w = scoped.workshop
      if (!w) return fresh(false)
      if (action === 'openRoles') allowed(w.paths.length > 0)
      if (action === 'linkFields')
        for (const key of [b.left, b.right]) {
          const offer = w.people.find((p) => p.id === key)
          allowed(offer && !cannotContact(offer.user))
        }
    }
  }
  return { apply, check, restrict, visible, tasks }
}

const waitingForReview = (v) => v.status === 'held' || v.status === 'appeal'
const actorOK = (name) =>
  typeof name === 'string' &&
  name.trim() === name &&
  name.length > 0 &&
  name.length <= 96 &&
  !/[\p{C}\p{Zl}\p{Zp}]/u.test(name)
export function reviewDesk(db, operator, now = Date.now) {
  // Internal API for the trusted local console only. No Studio session can reach this.
  requireThat(actorOK(operator))
  function details(key) {
    const r = db.one(
      'SELECT room_cases.id,room,opened,info,expires FROM room_cases JOIN rooms ON rooms.id=room_cases.room WHERE room_cases.id=? AND rooms.expires>?',
      uuid(key),
      now(),
    )
    allowed(r)
    return { room: r.room, expires: r.expires, value: db.open(infoLabel(r.room, r.id), r.info) }
  }
  function outline(c, expires) {
    const { id, kind, row, reason, status, at, outcome } = c
    return { id, kind, row, reason, status, at, expires, ...(outcome ? { outcome } : {}) }
  }
  function history(item) {
    return db
      .all('SELECT id,detail FROM case_access WHERE item=? ORDER BY at,rowid', item)
      .map((x) => db.open('review/log/' + item + '/' + x.id, x.detail))
  }
  function audit(c, action) {
    const record = id(),
      at = now()
    db.run(
      'INSERT INTO case_access VALUES(?,?,?,?)',
      record,
      c.id,
      at,
      db.seal('review/log/' + c.id + '/' + record, { at, operator, action, status: c.status }),
    )
  }
  function bump(room) {
    const r = db.one('SELECT rev,payload FROM rooms WHERE id=? AND expires>?', room, now())
    allowed(r)
    const label = 'room/' + room + '/'
    const next = db.seal(label + (r.rev + 1), db.open(label + r.rev, r.payload))
    fresh(
      db.run('UPDATE rooms SET rev=?,payload=? WHERE id=? AND rev=?', r.rev + 1, next, room, r.rev)
        .changes === 1,
    )
  }
  function queue() {
    return db
      .all(
        'SELECT room_cases.id,room,info,expires FROM room_cases JOIN rooms ON rooms.id=room_cases.room WHERE rooms.expires>? AND room_cases.evidence IS NOT NULL ORDER BY opened',
        now(),
      )
      .map((x) => outline(db.open(infoLabel(x.room, x.id), x.info), x.expires))
  }
  function inspect(key) {
    return db.atomic(() => {
      const { room, expires, value: c } = details(key)
      allowed(waitingForReview(c) && c.firstReviewer !== operator)
      const row = db.one('SELECT evidence FROM room_cases WHERE id=?', c.id)
      allowed(row?.evidence)
      const { quote } = db.open(evidenceLabel(room, c.id), row.evidence)
      audit(c, 'inspect')
      return { ...outline(c, expires), quote }
    })
  }
  function decide(key, outcome) {
    return db.atomic(() => {
      const { room, expires, value: c } = details(key)
      option(outcome, ['restored', 'restricted'])
      allowed(waitingForReview(c) && c.firstReviewer !== operator)
      const stamp = now()
      allowed(
        history(c.id).some(
          (e) =>
            e.operator === operator &&
            e.status === c.status &&
            e.action === 'inspect' &&
            e.at <= stamp &&
            e.at > stamp - 10 * minute,
        ),
      )
      const final = c.status === 'appeal'
      c.outcome = outcome
      c.status = final ? 'closed' : outcome === 'restored' ? 'dismissed' : 'upheld'
      c.decided = stamp
      if (!final) c.firstReviewer = operator
      if (final) db.run('UPDATE room_cases SET evidence=NULL WHERE id=?', c.id)
      updateCase(db, room, c)
      audit(c, outcome)
      bump(room)
      return outline(c, expires)
    })
  }
  function clear(key) {
    return db.atomic(() => {
      const { room, value: c } = details(key)
      allowed(['dismissed', 'upheld'].includes(c.status) && now() >= c.decided + appealTime)
      c.status = 'closed'
      updateCase(db, room, c)
      db.run('UPDATE room_cases SET evidence=NULL WHERE id=?', c.id)
      audit(c, 'clear')
      bump(room)
    })
  }
  function access(key) {
    return db.atomic(() => {
      const { value: c } = details(key)
      audit(c, 'audit')
      return history(c.id)
    })
  }
  return { queue, inspect, decide, clear, access }
}
