import { test } from 'node:test'
import assert from 'node:assert/strict'
import { fresh, initial } from '../src/model.ts'
import { createProject, anchor, lookup } from '../src/studio.ts'
import { descendants, parentIds, retainPrivateCopies, usableSources } from '../src/lineage.ts'
import { project, emptyCheck, reconcile } from '../src/replica.ts'
import { sources } from '../src/trail.ts'

const entry = (name, extra = {}) => initial(name, { text: name + '的正文。', ...extra })
const owner = entry('采访原件')
const middle = entry('访谈摘要', { restoredFrom: owner.id })
const child = entry('复习笔记', { upstream: [middle.id] })
const own = entry('无关的个人材料')
const library = (...entries) => ({ ...fresh(), entries })
const pin = anchor(child)
const card = (e) => 'n/' + e.id

test('restored copies and inherited references must all be open before export', () => {
  const previous = [child, own, middle, owner]
  assert.equal(lookup(previous, pin), child)
  assert.equal(project(library(...previous)).rows.size, 4)
  assert.deepEqual(descendants(previous, owner.id), new Set([middle.id, child.id]))
  for (const state of [{ local: true }, { archived: true }, { verify: true }, undefined]) {
    const entries = [child, own, middle, ...(state ? [{ ...owner, ...state }] : [])]
    const lib = library(...entries)
    const p = createProject('research')
    p.preview = [pin]
    lib.projects.list = [p]
    assert.equal(lookup(entries, pin), undefined)
    const links = sources(lib)
    assert.deepEqual(
      links.map((x) => x.ref.id),
      [own.id],
    )
    const { rows, privateIds } = project(lib)
    assert.ok(rows.has(card(own)))
    for (const key of [card(middle), card(child), 'b/projects/' + p.id])
      assert.ok(privateIds.has(key))
    assert.doesNotMatch([...rows.values()].join(''), /访谈摘要|复习笔记/)
    const limited = retainPrivateCopies(entries)
    assert.equal(limited[0].local, true)
    assert.equal(limited[2].local, true)
    const restored = [...limited.slice(0, 3), owner]
    assert.equal(lookup(restored, pin), undefined)
    assert.equal(usableSources(restored).has(child.id), false)
  }
})

test('cycles are closed, phone self identifiers are ordinary source identities', () => {
  const circle = [child, middle, { ...owner, upstream: [child.id] }, own]
  assert.deepEqual(usableSources(circle), new Set([own.id]))
  assert.equal(project(library(...circle)).rows.size, 1)
  const phone = { ...owner, phone: { id: owner.id } }
  assert.equal(parentIds(phone).size, 0)
  assert.equal(lookup([phone], anchor(phone)), phone)
  const loop = Array.from({ length: 10000 }, (_, i) => ({
    id: String(i),
    upstream: [String((i + 1) % 10000)],
  }))
  assert.equal(usableSources(loop).size, 0)
  assert.equal(descendants(loop, '0').size, 9999)
})

test('an Android relationship on a shared text card follows the original without losing other manually entered cards', async () => {
  const base = await reconcile(
    library(own, owner, entry('富文复制', { id: child.id })),
    new Map(),
    emptyCheck(),
  )
  const remote = new Map(base.merged)
  const key = card(child)
  const data = JSON.parse(remote.get(key))
  data.browser = ''
  data.mobile = JSON.stringify({ links: [{ ownerId: owner.id }] })
  remote.set(key, JSON.stringify(data))
  const synced = await reconcile(fresh(), remote, emptyCheck())
  const imported = synced.next.entries.find((x) => x.id === child.id)
  assert.deepEqual(imported.upstream, [owner.id])
  assert.equal(project(synced.next).rows.size, 3)
  const locked = library(imported, { ...owner, local: true }, own)
  const next = await reconcile(locked, remote, { seen: synced.seen, rev: 1, op: '' })
  assert.equal(next.merged.get(key), '')
  assert.ok(next.merged.get(card(own)))
  remote.delete(card(owner))
  const missing = await reconcile(fresh(), remote, emptyCheck())
  assert.equal(missing.next.entries.find((x) => x.id === child.id).local, true)
  assert.deepEqual([...project(missing.next).rows.keys()], [card(own)])
})
