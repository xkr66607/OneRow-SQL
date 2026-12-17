import test from 'node:test'
import assert from 'node:assert/strict'
import { checkTransfer, contrastCase, matchingBases } from '../learning/contrast.mjs'
import { provider } from '../providers.mjs'
const text = '去年 7 月 85 人，今年 6 月 85 人，今年 7 月 102 人。'
const question = '请设计一道练习，区分环比与同比。'
const sources = [
  { id: 'S1', text },
  { id: 'S2', text: '请提供不同基数' },
]
const task = { mode: 'transfer', question, sources }
const draft = {
  answer: '分别算一遍。',
  citations: ['S1'],
  next: '求今年7月的两个变化率。',
  reference: '两个结果均为20%。',
}
test('guard checks a real provider response shape and exposes the rule as the new source', async () => {
  let calls = 0
  const ask = provider({ STUDY_PROVIDER: 'ollama' }, async () => {
    calls++
    return new Response(JSON.stringify({ message: { content: JSON.stringify(draft) } }))
  })
  const result = await ask(task)
  assert.equal(calls, 1)
  assert.equal(result.provider, '网关规则换题')
  assert.deepEqual(result.citations, ['S1'])
  assert.notEqual(result.next, draft.next)
  assert.ok(!result.next.includes('%'))
  assert.match(result.answer, /规则生成/)
})
test('every rule variant uses different bases and correctly signed recomputed changes', () => {
  for (let i = 0; i < 132; i++) {
    const alt = contrastCase(text, question, i)
    const values = [...alt.next.matchAll(/月为 (\d+) /g)].map((m) => Number(m[1]))
    assert.equal(values.length, 3)
    const [year, month, now] = values
    assert.notEqual(month, year)
    const rates = [...alt.reference.matchAll(/= (-?\d+(?:\.\d+)?)%/g)].map((m) => Number(m[1]))
    assert.deepEqual(
      rates,
      [month, year].map((v) => Number((((now - v) * 100) / v).toFixed(2))),
    )
    assert.ok(rates[0] * rates[1] < 0)
    assert.notEqual(rates[0], rates[1])
    assert.equal(
      checkTransfer(task, { ...draft, next: alt.next, reference: alt.reference }).next,
      alt.next,
    )
  }
})
test('uncited data, unlike units, unmatched dates, zero and non-monthly notes are not repaired', () => {
  const incomplete = { ...draft, citations: ['S2'] }
  assert.equal(checkTransfer(task, incomplete), incomplete)
  assert.equal(checkTransfer({ ...task, mode: 'hint' }, draft), draft)
  assert.equal(checkTransfer({ ...task, question: '只考同比' }, draft), draft)
  for (const bad of [
    text.replace('人', '册'),
    text.replace('85', '0'),
    text.replace('6 月', '4 月'),
    text.replace('85', '-85'),
    text.replace('102', '0'),
    text.replace('102', '-102'),
    text.replace('去年', '今年'),
    text.replace('85 ', '销售额为85 '),
    '读书馆人数大致相等。',
  ]) {
    assert.equal(contrastCase(bad, question), null)
    assert.equal(matchingBases(bad, question), false)
  }
})
