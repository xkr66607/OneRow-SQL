import { fresh, limit, requireThat, uuid } from './records.mjs'

// Only sealed pieces of a single complete revision are readable. A failed or
// competing upload leaves the last committed library in place. Called inside
// the same SQLite transaction as device authentication and proof verification.
const maxParts = 192
const maxBox = 180000
function part(b) {
  requireThat(Number.isSafeInteger(b.parts) && b.parts >= 1 && b.parts <= maxParts)
  requireThat(Number.isSafeInteger(b.index) && b.index >= 0 && b.index < b.parts)
}
export function library(db, b, user, at, validBox) {
  const { one, run, event } = db
  const head = one('SELECT rev,op,parts,updated,floor FROM libraries WHERE user=?', user) ??
    { rev: 0, op: '', parts: 0, updated: 0, floor: 0 }
  if (b.action === 'libraryHead') return head
  const op = uuid(b.op)
  requireThat(Number.isSafeInteger(b.rev) && b.rev >= 0 && b.rev <= 2147483646)
  const piece = () => one(
    'SELECT rev,parts,box FROM library_chunks WHERE user=? AND op=? AND position=?',
    user, op, b.index)
  if (b.action === 'libraryRead') {
    part(b)
    fresh(op === head.op && b.rev === head.rev && b.parts === head.parts)
    const row = piece()
    fresh(row && row.rev === head.rev && row.parts === b.parts)
    return { box: row.box }
  }
  if (b.action === 'libraryWrite') {
    part(b)
    const box = validBox(b.box,maxBox)
    fresh(b.rev === head.rev && head.op !== op)
    const old = piece()
    if (old) {
      fresh(old.rev === b.rev+1 && old.box === box && old.parts === b.parts)
      return { ok:true }
    }
    const pending = one(
      'SELECT count(*) AS n FROM library_chunks WHERE user=? AND op<>?', user, head.op)
    limit(pending.n < maxParts * 2)
    run('INSERT INTO library_chunks VALUES(?,?,?,?,?,?,?)', user,op,b.index,b.rev+1,b.parts,box,at)
    return { ok:true }
  }
  requireThat(b.action === 'libraryCommit' || b.action === 'libraryErase')
  const purge = b.action === 'libraryErase'
  const n = purge ? 0 : b.parts
  requireThat(purge || (Number.isSafeInteger(n) && n >= 1 && n <= maxParts))
  if (op === head.op) {
    fresh(head.rev === b.rev + 1 && head.parts === n)
    return head
  }
  fresh(b.rev === head.rev)
  const rev = b.rev + 1
  if (!purge) {
    // Unique positions and per-part bounds imply no holes when counts match.
    const parts = one(
      'SELECT count(*) AS n,min(parts) AS low,max(parts) AS high,min(rev) AS first,max(rev) AS last FROM library_chunks WHERE user=? AND op=?',
      user, op)
    fresh(parts.n===n && parts.low===n && parts.high===n && parts.first===rev && parts.last===rev)
  }
  const floor = purge ? rev : head.floor
  run('INSERT OR REPLACE INTO libraries VALUES(?,?,?,?,?,?)', user, rev, op, n, at, floor)
  // Invalidate other uploads based on the old revision. Retain no earlier
  // generations of withdrawn or deleted content in the live tables.
  if (purge) {
    run('DELETE FROM library_chunks WHERE user=?', user)
    event(user,at,'libraryErased')
  } else {
    run('DELETE FROM library_chunks WHERE user=? AND op<>?', user, op)
    if (head.parts === 0) event(user,at,'libraryStarted')
  }
  return { rev,op,parts:n,updated:at,floor }
}
