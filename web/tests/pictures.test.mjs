import test from 'node:test'
import assert from 'node:assert/strict'
import { colors, measure, linkCourse, acceptsPicture } from '../src/picture-finder.ts'
import { initial, fresh } from '../src/model.ts'
import { searchAll, grant, retire, wide } from '../src/recall.ts'

test('swatches, transparency and a blue frame on white', () => {
  const data = new Uint8ClampedArray(4096)
  for (const [i, [, color]] of colors.entries()) {
    const hex = parseInt(color.slice(1), 16)
    for (let j = 0; j < 1024; j++) data.set([hex >> 16, (hex >> 8) & 255, hex & 255, 255], j * 4)
    assert.deepEqual(measure(data)[i], { area: 100, border: 100, ground: true, score: 600 })
  }
  data.fill(0)
  assert.equal(measure(data)[10].area, 100)
  for (let j = 0; j < 1024; j++)
    if (j % 32 < 3 || j % 32 > 28 || j < 96 || j >= 928) data.set([51, 85, 255, 255], j * 4)
  const edge = measure(data)[0]
  assert.equal(edge.border, 100)
  assert.equal(edge.ground, false)
})

test('secondary course is a search route only and modifying it retires the old grant', () => {
  const e = initial('财报', { course: '会计', text: '年度报表。', media: { kind: 'image' } })
  const x = linkCourse(grant(e, '原文', [0]), ' 审计 ')
  const f = { ...wide, course: '审计' }
  assert.equal(retire(e, x).permit, undefined)
  assert.ok(acceptsPicture(x, f.course, 0, x.created + 1))
  for (const patch of [
    { local: true },
    { archived: true },
    { draft: {} },
    { verify: true },
    { kind: 'cover' },
  ])
    assert.ok(!acceptsPicture({ ...x, ...patch }, f.course, 0, x.created + 1))
  const s = { ...fresh(), entries: [x] }
  assert.equal(searchAll(s, '年度', true, f).length, 0)
  assert.equal(searchAll(s, '年度', false, f).length, 1)
  assert.equal(searchAll(s, '审计').length, 1)
  assert.throws(() => linkCourse(x, '审 计'))
  assert.deepEqual(linkCourse(x, '审计', true).courseLinks, undefined)
})
