import { randomBytes } from 'node:crypto'
import { roomSafety, safetyActions } from './moderation.mjs'
import { singleQuestion, claimCheck, waitingCheck, releaseQuestion, priorQuestion } from './nearby.mjs'
import { disciplineActions, editWorkshop, forgetMember, forgetMaterial, workshopView } from './disciplines.mjs'
import {
  requireThat,
  allowed,
  fresh,
  limit,
  sha,
  id,
  uuid,
  text,
  option,
  minute,
  day,
} from './records.mjs'

// Room notes are intentionally outside the personal notebook and the AI gateway.
// The original is a fixed, numbered snapshot. Later edits at home never propagate.
export function boards(db, name) {
  const { one, run, all, seal, open, event } = db
  const roomRow = (room, user) =>
    one(
      'SELECT r.*,g.access FROM rooms r JOIN grants g ON r.id=g.room WHERE r.id=? AND g.user=?',
      uuid(room),
      user,
    )
  function state(r) {
    return open('room/' + r.id + '/' + r.rev, r.payload)
  }
  function update(r, content) {
    const rev = r.rev + 1
    const data = seal('room/' + r.id + '/' + rev, content)
    limit(data.length < 320000)
    fresh(
      run('UPDATE rooms SET payload=?,rev=? WHERE id=? AND rev=?', data, rev, r.id, r.rev)
        .changes === 1,
    )
    r.rev = rev
    r.payload = data
  }
  function roomList(user) {
    return {
      rooms: all(
        'SELECT r.*,g.access FROM rooms r JOIN grants g ON g.room=r.id WHERE g.user=? ORDER BY r.expires',
        user,
      ).map((r) => {
        const c = state(r)
        if (c.mode === 'room') roomSafety(db, r, c, user).restrict(c)
        return {
          id: r.id,
          rev: r.rev,
          title: c.title,
          mode: c.mode,
          ...(c.nearby ? { nearby: true } : {}),
          ...(c.discussionOnly ? { discussionOnly: true } : {}),
          expires: r.expires,
          access: r.access,
        }
      }),
      waiting: all('SELECT id,expires,access,room FROM invites WHERE guest=?', user).map(
        ({ room, ...v }) => {
          const r = one('SELECT * FROM rooms WHERE id=?', room)
          return waitingCheck(state(r), v, user, r.owner, name)
        },
      ),
    }
  }
  const who = (user) => ({ user, alias: name(user) })
  function view(r, user, at) {
    const c = state(r)
    // Only the pending applicant gets the in-person number. A receipt is not a room field.
    delete c.check
    delete c.receipt
    if (c.offer && (c.offer.expires <= at || (r.owner !== user && c.offer.user !== user)))
      delete c.offer
    const members = all('SELECT user,access FROM grants WHERE room=?', r.id).map((m) => ({
      ...who(m.user),
      access: m.access,
    }))
    const invites =
      r.access === 'owner'
        ? all('SELECT id,guest,access,expires FROM invites WHERE room=?', r.id).map((v) => ({
            id: v.id,
            access: v.access,
            expires: v.expires,
            user: v.guest || '',
            alias: v.guest ? name(v.guest) : '',
          }))
        : []
    if (c.mode === 'room') roomSafety(db, r, c, user, at).restrict(c)
    const workshop = workshopView(c, members, r.access)
    delete c.workshop
    return {
      ...c, ...(workshop ? { workshop } : {}),
      id: r.id, rev: r.rev, expires: r.expires, access: r.access, members, invites,
    }
  }
  function quit(r, user, at, erasing = false) {
    const c = state(r)
    if (c.offer?.user === user) delete c.offer
    forgetMember(c, user)
    if (c.receipt?.user === user) delete c.receipt
    if (c.nearby) delete c.check
    // Do not turn an author's private draft into a group contribution on exit.
    c.notes = c.notes.filter((n) => n.user !== user || n.merged)
    const left = new Set(c.notes.map((n) => n.id))
    c.notes = c.notes.map((n) => {
      if (n.parent && !left.has(n.parent)) n.parent = ''
      if (n.user === user) {
        n.alumni = true
        if (erasing) {
          n.user = ''
          n.alias = '已注销成员'
        }
      }
      return n
    })
    for (const t of c.tasks)
      if (t.user === user) {
        if (!t.done) {
          t.user = ''
          t.alias = ''
        } else {
          // A new admission must not reactivate a past assignment.
          t.alumni = true
          if (erasing) {
            t.user = ''
            t.alias = '已注销成员'
          }
        }
      }
    update(r, c)
    run('DELETE FROM grants WHERE room=? AND user=?', r.id, user)
    run('DELETE FROM invites WHERE room=?', r.id)
    if (!erasing) event(user, at, 'accessEnded')
    event(r.owner, at, 'memberLeft')
  }
  function erase(user, at) {
    // Erasure also replaces attribution in former rooms. Body text the author
    // explicitly released for group use remains with the short-lived room.
    const rows = all('SELECT * FROM rooms WHERE owner<>?', user)
    for (const r of rows) {
      const member = one('SELECT 1 FROM grants WHERE room=? AND user=?', r.id, user)
      if (!member && !JSON.stringify(state(r)).includes(user)) continue
      quit(r, user, at, true)
    }
  }
  function handle(b, user, at) {
    const read = (r) => view(r, user, at)
    const a = b.action
    if (a === 'rooms') return roomList(user)
    if (a === 'createRoom' || a === 'createDiscussion' || a === 'shareQuestion') {
      const nearby = a === 'shareQuestion' ? singleQuestion(b) : null
      if (a === 'createDiscussion') requireThat(b.discussionOnly === true)
      requireThat(b.discussionOnly === undefined || typeof b.discussionOnly === 'boolean')
      const discussionOnly = b.discussionOnly === true
      const key = uuid(b.room)
      const old = roomRow(key, user)
      if (old) {
        allowed(old.owner === user)
        const prior = state(old)
        fresh(Boolean(prior.discussionOnly) === discussionOnly && Boolean(prior.nearby) === Boolean(nearby))
        if (nearby) fresh(prior.title === nearby.title && prior.lines[0] === nearby.question)
        if (discussionOnly) fresh(b.mode === 'room' && text(b.body, 12000) === prior.lines[0])
        return read(old)
      }
      fresh(!one('SELECT id FROM rooms WHERE id=?', key))
      limit(one('SELECT COUNT(*) AS n FROM grants WHERE user=?', user).n < 24)
      const mode = nearby ? 'card' : option(b.mode, ['room', 'card'])
      // A discussion has no link, source title or document id from the original.
      // Block paragraph separators even when supplied by a legacy client.
      if (discussionOnly) {
        requireThat(mode === 'room' && !/[\u0085\u2028\u2029]/u.test(text(b.body, 12000)))
      }
      const content = {
        mode,
        ...(discussionOnly ? { discussionOnly: true } : {}),
        ...(nearby ? { nearby: true } : {}),
        title: nearby ? nearby.title : discussionOnly ? '单段评议' : text(b.title, 72),
        source: nearby ? '当面单题' : discussionOnly ? randomBytes(8).toString('hex') : text(b.source, 100),
        lines:
          mode === 'card'
            ? [nearby ? nearby.question : text(b.body, 1800, true)]
            : text(b.body, 12000, true)
                .split(/\r?\n/)
                .map((x) => x.trim())
                .filter(Boolean),
        notes: [],
        tasks: [],
      }
      requireThat(content.lines.length >= 1 && content.lines.length <= 160)
      const ttl = mode === 'card' ? 15 * minute : option(b.days, [1, 7, 30]) * day
      run(
        'INSERT INTO rooms VALUES(?,?,?,?,?)',
        key,
        user,
        1,
        at + ttl,
        seal('room/' + key + '/1', content),
      )
      run('INSERT INTO grants VALUES(?,?,?)', key, user, 'owner')
      if (mode === 'room') run('INSERT INTO room_origins VALUES(?,?)', key, user)
      event(user, at, 'created')
      return read(roomRow(key, user))
    }
    if (a === 'peek' || a === 'request' || a === 'declineQuestion') {
      const code = text(b.code, 40).toUpperCase().replace(/[ -]/g, '')
      const hash = sha(code)
      const v = one('SELECT * FROM invites WHERE key_hash=?', hash)
      if (!v && a === 'peek') {
        // Nothing new is delivered. Only the same account, while it still holds the grant,
        // may reopen the original item from its consumed code.
        const rooms = all(
          "SELECT r.* FROM rooms r JOIN grants g ON r.id=g.room WHERE g.user=? AND g.access='read' AND r.expires>?",
          user,
          at,
        )
        for (const row of rooms) {
          const copy = priorQuestion(state(row), row, user, hash, name)
          if (copy) return copy
        }
      }
      allowed(v && (!v.guest || v.guest === user) && !roomRow(v.room, user))
      const r = one('SELECT * FROM rooms WHERE id=?', v.room)
      allowed(r && r.expires > at && v.expires > at)
      const c = state(r)
      if (c.mode === 'room') roomSafety(db, r, c, user, at).restrict(c)
      if (a === 'declineQuestion') {
        allowed(c.nearby && !v.guest && b.invite === v.id && b.decline === true)
        run('DELETE FROM invites WHERE id=?', v.id)
        event(r.owner, at, 'cancelled')
        return { ok: true }
      }
      if (a === 'request') {
        allowed(b.accept === true && v.id === b.invite)
        if (c.nearby) fresh(!v.guest)
        limit(one('SELECT count(*) AS n FROM invites WHERE guest=?', user).n < 15)
        if (c.nearby) {
          claimCheck(c, v.id, user)
          update(r, c)
        }
        run('UPDATE invites SET guest=? WHERE id=?', user, v.id)
        event(r.owner, at, 'requested')
      }
      // A random code and even a pending request are not a grant.
      return {
        invite: v.id,
        host: r.owner,
        alias: name(r.owner),
        title: c.title,
        mode: c.mode,
        ...(c.nearby ? { nearby: true, pending: !!v.guest } : {}),
        ...(c.discussionOnly ? { discussionOnly: true } : {}),
        count: c.lines.length,
        access: v.access,
        expires: v.expires,
      }
    }
    if (a === 'cancel') {
      const v = one('SELECT * FROM invites WHERE id=?', uuid(b.invite))
      allowed(v && (user === v.guest || roomRow(v.room, user)?.access === 'owner'))
      if (v.guest) {
        const r = one('SELECT * FROM rooms WHERE id=?', v.room)
        const c = state(r)
        if (c.nearby && c.check?.id === v.id) {
          delete c.check
          update(r, c)
        }
      }
      run('DELETE FROM invites WHERE id=?', v.id)
      event(user, at, 'cancelled')
      return { ok: true }
    }
    const r = roomRow(b.room, user)
    allowed(r && r.expires > at)
    if (a === 'room') return read(r)
    const c = state(r)
    const member = r.access !== 'owner'
    const writer = r.access === 'edit' || !member
    if (a === 'leave') {
      allowed(member)
      quit(r, user, at)
      return { ok: true }
    }
    if (a === 'close') {
      allowed(!member)
      fresh(b.rev === r.rev)
      run('DELETE FROM rooms WHERE id=?', r.id)
      event(user, at, 'closed')
      return { ok: true }
    }
    if (a === 'kick') {
      allowed(!member && b.user !== user && roomRow(r.id, uuid(b.user)))
      quit(r, b.user, at)
      return read(r)
    }
    if (a === 'invite') {
      allowed(!member)
      if (c.nearby) fresh(!c.receipt && !one('SELECT 1 FROM invites WHERE room=?', r.id))
      limit(one('SELECT COUNT(*) AS n FROM invites WHERE room=?', r.id).n < 10)
      const code = randomBytes(12).toString('hex').toUpperCase()
      const access = option(b.access, c.mode === 'card' ? ['read'] : ['read', 'edit'])
      const expires = Math.min(at + 10 * minute, r.expires)
      const invite = id()
      run('INSERT INTO invites VALUES(?,?,?,?,NULL,?)', invite, r.id, sha(code), access, expires)
      event(user, at, 'invited')
      return { invite, code, access, expires }
    }
    if (a === 'admit') {
      allowed(!member)
      const v = one('SELECT * FROM invites WHERE id=? AND room=?', uuid(b.invite), r.id)
      allowed(v && v.guest && v.guest === b.user && v.access === b.access && v.expires > at)
      fresh(!roomRow(r.id, v.guest))
      if (c.nearby) {
        fresh(b.rev === r.rev)
        releaseQuestion(c, v, b)
        update(r, c)
      }
      limit(
        one('SELECT count(*) AS n FROM grants WHERE room=?', r.id).n < 12 &&
          one('SELECT count(*) AS n FROM grants WHERE user=?', v.guest).n < 24,
      )
      run('INSERT INTO grants VALUES(?,?,?)', r.id, v.guest, v.access)
      run('DELETE FROM invites WHERE room=? AND guest=?', r.id, v.guest)
      if (c.mode === 'card') run('DELETE FROM invites WHERE room=?', r.id)
      event(user, at, 'admitted')
      event(v.guest, at, 'joined')
      return read(r)
    }
    allowed(c.mode === 'room')
    const safety = roomSafety(db, r, c, user, at)
    if (safetyActions.has(a)) {
      safety.apply(b)
      update(r, c)
      return read(r)
    }
    allowed(writer)
    safety.check(b)
    if (c.discussionOnly) {
      allowed(a === 'retract' || (a === 'post' && b.keep === false))
    }
    // No one is made responsible for a project without accepting the specific,
    // current offer. Personal libraries and one-way shares never change owners.
    if (['offerTransfer', 'cancelTransfer', 'acceptTransfer'].includes(a)) {
      const offer = c.offer
      if (a === 'offerTransfer') {
        allowed(!member && r.owner === user && roomRow(r.id, uuid(b.user))?.access === 'edit')
        fresh(b.rev === r.rev && (!offer || offer.expires <= at))
        c.offer = { id: id(), user: b.user, expires: Math.min(at + day, r.expires) }
        event(user, at, 'transferSent')
        event(b.user, at, 'transferAsked')
      } else {
        allowed(offer && (offer.user === user || !member))
        fresh(b.rev === r.rev && b.transfer === offer.id && offer.expires > at)
        delete c.offer
        if (a === 'acceptTransfer') {
          allowed(member && r.access === 'edit' && offer.user === user)
          // The surrounding transaction changes both grants, the owner FK and
          // the sealed revision together. Pending invitations belong to neither.
          fresh(
            run('UPDATE rooms SET owner=? WHERE id=? AND owner=?', user, r.id, r.owner).changes ===
              1,
          )
          fresh(
            run(
              "UPDATE grants SET access='edit' WHERE room=? AND user=? AND access='owner'",
              r.id,
              r.owner,
            ).changes === 1,
          )
          fresh(
            run(
              "UPDATE grants SET access='owner' WHERE room=? AND user=? AND access='edit'",
              r.id,
              user,
            ).changes === 1,
          )
          run('DELETE FROM invites WHERE room=?', r.id)
          event(r.owner, at, 'transferDone')
          event(user, at, 'transferReceived')
        } else {
          event(r.owner, at, 'transferCancelled')
          event(offer.user, at, 'transferCancelled')
        }
      }
      update(r, c)
      return read(roomRow(r.id, user))
    }
    if (a === 'post' || a === 'task') {
      const key = uuid(b.id)
      const previous = [...c.notes, ...c.tasks].find((n) => n.id === key)
      if (previous) {
        fresh(
          typeof b.text === 'string' &&
            b.text.trim() === previous.text &&
            ((a === 'post' &&
              previous.user === user &&
              previous.row === b.row &&
              previous.kind === b.kind) ||
              (a === 'task' && !member && 'done' in previous)),
        )
        return read(r)
      }
    }
    fresh(b.rev === r.rev)
    if (a === 'myContribution') {
      // No target account, file contents, free text or original assignment labels.
      // Recheck the grant and revision both at preview and when saving.
      requireThat(Object.keys(b).every((key) => ['action', 'room', 'rev'].includes(key)))
      const mine = (v) => !v.alumni && v.user === user
      const notes = safety.visible.filter(mine)
      const tasks = safety.tasks.filter(mine)
      const count = (kind) => notes.filter((n) => n.kind === kind).length
      return {
        rev: r.rev,
        support: count('support'),
        limit: count('limit'),
        question: count('question'),
        connection: count('connection'),
        merged: notes.filter((n) => n.merged).length,
        assigned: tasks.length,
        finished: tasks.filter((t) => t.done).length,
      }
    }
    if (disciplineActions.has(a)) {
      editWorkshop(c, b, user, !member)
      update(r, c)
      return read(r)
    }
    switch (a) {
      case 'post': {
        limit(c.notes.length < 160)
        requireThat(
          Number.isInteger(b.row) &&
            b.row >= 1 &&
            b.row <= c.lines.length &&
            typeof b.keep === 'boolean',
        )
        if (b.parent) requireThat(c.notes.some((n) => n.id === b.parent && n.row === b.row))
        c.notes.push({
          id: b.id,
          row: b.row,
          kind: option(b.kind, ['support', 'limit', 'question', 'connection']),
          text: text(b.text, 1000, true),
          parent: b.parent || '',
          ...who(user),
          keep: b.keep,
          merged: false,
          alumni: false,
          at,
        })
        break
      }
      case 'retract': {
        const n = c.notes.find((v) => v.id === uuid(b.id))
        allowed(n && (n.user === user || !member) && !n.merged)
        forgetMaterial(c, n.id)
        c.notes = c.notes.filter((v) => v !== n)
        for (const child of c.notes) if (child.parent === n.id) child.parent = ''
        break
      }
      case 'merge': {
        const n = c.notes.find((v) => v.id === uuid(b.id))
        allowed(!member && n && n.keep && !n.merged)
        n.merged = true
        event(n.user, at, 'merged')
        break
      }
      case 'task':
        allowed(!member)
        limit(c.tasks.length < 64)
        c.tasks.push({ id: b.id, text: text(b.text, 180, true), alias: '', user: '', done: false })
        break
      case 'claim':
      case 'release':
      case 'finish':
      case 'reopen': {
        const t = c.tasks.find((v) => v.id === uuid(b.id))
        allowed(t)
        if (a === 'claim') {
          fresh(!t.user && !t.done)
          Object.assign(t, who(user))
        } else if (a === 'release') {
          allowed((t.user === user || !member) && !t.done)
          t.user = ''
          t.alias = ''
        } else if (a === 'finish') {
          allowed(t.user === user && !t.done)
          t.done = true
        } else {
          allowed(!member && t.done)
          t.done = false
          if (t.alumni || !t.user || !roomRow(r.id, t.user)) {
            delete t.alumni
            t.user = ''
            t.alias = ''
          }
        }
        break
      }
      default:
        requireThat(false)
    }
    update(r, c)
    return read(r)
  }
  return { handle, erase }
}
