import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { randomBytes } from 'node:crypto'
import { computedQuestion, concept } from '../learning/step.mjs'
import { paired } from '../learning/cases.mjs'
import { missingAmount } from '../learning/evidence.mjs'
import { parseResult, provider } from '../providers.mjs'

test('ambiguous amounts are checked on selected evidence, not the attempt', () => {
  const rows = JSON.parse(
    readFileSync(new URL('../learning/amount-fixtures.json', import.meta.url), 'utf8'),
  )
  assert.ok(rows.length >= 19)
  for (const [question, text, gap] of rows) {
    const sources = [{ id: 'S1', text }]
    for (const mode of ['diagnose', 'explain', 'hint', 'transfer', 'translate', 'card']) {
      assert.equal(
        missingAmount({ mode, question, sources, attempt: '我猜是 300 元' }),
        !['translate', 'card'].includes(mode) && gap,
        question,
      )
    }
  }
})
test('loop prompts are transferable, exclude unpriced material and recompute every allowed case', () => {
  for (const task of paired) {
    assert.equal(concept(task), task.id.endsWith('price') ? null : 'loop')
  }
  const raw = paired[3]
  const vague = {
    answer: '你判断第一箱对应下标 1 的依据是什么？',
    citations: ['S1', 'S2'],
    next: '',
    reference: '',
  }
  assert.throws(() => parseResult(JSON.stringify(vague), raw, 'test'), {
    code: 'hint_inconsistent',
  })
  for (let a = 1; a <= 4; a++)
    for (let b = 2; b <= 36; b++) {
      const args = [a, b],
        q = computedQuestion('loop', () => args.shift())
      const input = q.next
        .match(/\[([^\]]+)\]/)[1]
        .split(',')
        .map(Number)
      assert.deepEqual(q.calculation, { kind: 'loop', a, b })
      let n = b
      for (let i = a; i < a + 2; i++) n += input[i]
      assert.ok(q.reference.includes('第二轮读下标 ' + (a + 1)))
      assert.ok(q.reference.endsWith('= ' + n + ' 件。'))
    }
})
test('the direct provider adapter refuses both empty amounts without billing or using the guessed price', async () => {
  let count = 0
  const ask = provider(
    { STUDY_PROVIDER: 'deepseek', DEEPSEEK_API_KEY: randomBytes(24).toString('hex') },
    async () => {
      count++
    },
  )
  for (const row of paired.filter((v) => v.id.endsWith('price'))) {
    await assert.rejects(ask(row), { status: 422, code: 'missing_amount' })
  }
  assert.equal(count, 0)
})
test('a generic echo cannot pass as a trace of an array access or an update', () => {
  const previous = {
    answer: '你提到“前面几周已被覆盖”，这个判断依据的是哪一行代码？',
    citations: ['S2'],
    next: '换成三袋豆子，如何整理？',
    reference: '逐次累加，保留起始量。',
  }
  for (const row of paired.filter((v) => !v.id.endsWith('price'))) {
    assert.throws(() => parseResult(JSON.stringify(previous), row, 'synthetic'), {
      code: 'hint_inconsistent',
    })
    const answer = /(?:replace|carry)$/.test(row.id)
      ? '这一次更新里，左侧原有的值会参与运算吗？'
      : '第一次循环实际访问的是哪个元素？'
    assert.equal(
      parseResult(JSON.stringify({ ...previous, answer }), row, 'synthetic').answer,
      answer,
    )
  }
})

test('real mixed-focus wording is rejected, then replaced with a separately attributed local hint', async () => {
  const example = paired.find((row) => row.id === 'shift-carry')
  const wrong = {
    answer:
      '你提到“只保留最新一天的数量”，那如果把循环里原有的值换成上一轮留下的值，你会怎样核对第一轮实际读取的是哪一天的数据？',
    citations: ['S2'],
    next: '',
    reference: '',
  }
  assert.throws(() => parseResult(JSON.stringify(wrong), example, 'test'), {
    code: 'hint_inconsistent',
  })
  const client = (body) =>
    provider(
      { STUDY_PROVIDER: 'deepseek', DEEPSEEK_API_KEY: randomBytes(24).toString('hex') },
      async () =>
        Response.json({
          choices: [{ finish_reason: 'stop', message: { content: JSON.stringify(body) } }],
        }),
    )
  const answer = await client(wrong)(example)
  assert.equal(answer.provider, '网关规则辅导 · 模型提示未采用')
  assert.deepEqual(answer.citations, ['S2'])
  assert.doesNotMatch(answer.answer, /哪一天|最新/)
  assert.match(answer.answer, /更新前/)
  assert.equal(answer.calculation.kind, 'loop')
  await assert.rejects(client({ ...wrong, citations: ['S5'] })(example), {
    code: 'unverified_sources',
  })
  await assert.rejects(
    client({ ...wrong, answer: '上一次的旧值会怎样参与更新？', citations: ['S1'] })(example),
    { code: 'unverified_sources' },
  )
  const good = await client({
    ...wrong,
    answer:
      '你提到数组第一次一定从下标零读取，那么在这个循环里，你会怎样根据循环初值确定第一次实际访问的下标？',
  })(paired.find((row) => row.id === 'shift-position'))
  assert.match(good.provider, /DeepSeek/)
  assert.equal(good.calculation.kind, 'loop')
})
