import test from 'node:test'
import assert from 'node:assert/strict'
import { initial, begin } from '../src/model.ts'
import { nearDocuments } from '../src/nearby-materials.ts'
const a = initial('秋季讲义', {
  course: '地理',
  text: '样地边界不随探测器的角度变化。湿度为 53%。按原比例放大。',
})
const b = initial('春季讲义', {
  course: '地理',
  text: '样地边界不随探测器的角度变化。湿度为 55%。按原比例放大。两张图需分别校验。',
})
test('identify changed sentences and preserve literal numbers', () => {
  const r = nearDocuments([b, a, { ...a, id: 'duplicated' }])
  assert.equal(r.pairs.length, 1)
  assert.match(r.pairs[0].both.original, /样地边界/)
  assert.deepEqual(
    r.pairs[0].pair.flatMap((x) => x.only.map((v) => v.original)).sort(),
    ['湿度为 53%。', '湿度为 55%。', '两张图需分别校验。'].sort(),
  )
  assert.equal(nearDocuments([a, b], '春季').count, 1)
  assert.equal(nearDocuments([a, b], '地理').count, 2)
})
test('filter restricted sources before indexing and bound comparison work', () => {
  for (const d of [
    { local: true },
    { archived: true },
    { verify: true },
    { upstream: ['missing'] },
    { draft: begin(a, false) },
  ]) {
    assert.equal(nearDocuments([{ ...a, ...d }, b]).count, 1)
  }
  assert.deepEqual(nearDocuments([b, { ...a, text: '将美术馆开放时间延长至下午五点。' }]).pairs, [])
  const docs = Array.from({ length: 60 }, (_, i) => ({
    ...a,
    text: a.text.repeat(120) + i,
    id: 'doc-' + i,
  }))
  assert.deepEqual(nearDocuments(docs).pairs, [])
})
