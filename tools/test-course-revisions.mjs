// Run with node --test tools/test-course-revisions.mjs. These checks cover selected
// counterexamples and grading keys. They cannot grade a student's written explanation.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'

function lessons(course) {
  const data = JSON.parse(readFileSync(new URL('../curriculum/' + course + '.json', import.meta.url), 'utf8'))
  return new Map(data.chapters.flatMap((ch) => ch.lessons.map((l) => [l.id, l])))
}
function choice(task, expected) {
  const match = task.options.map((value, i) => (expected.test(value) ? i : -1)).filter((i) => i !== -1)
  assert.deepEqual(match, [task.correct], task.question)
}
const structures = lessons('structures')

// Independent endpoint classifications by the alternating series and p-series tests.
// https://www.math.ucdavis.edu/~hunter/m125a/intro_analysis_ch6.pdf#page=5
test('高数 12.3 · 区分包含全部点和恰好等于收敛域，换成 n² 后另判两端', () => {
  const { training, transfer } = lessons('calculus').get('12.3')
  assert.match(training.question, /恰好.*xⁿ\/n 的收敛域/)
  const endpoints = training.options.map((interval) => {
    assert.equal(interval.slice(1, -1), '−1,1')
    return [interval.startsWith('['), interval.endsWith(']')]
  })
  // At −1 the alternating harmonic series converges. At +1 the harmonic series diverges.
  assert.equal(endpoints.filter(([left]) => left).length, 2)
  const exact = endpoints.flatMap(([left, right], i) => (left && !right ? [i] : []))
  assert.deepEqual(exact, [training.correct])
  assert.match(training.feedback[training.options.indexOf('[−1,1]')], /调和级数.*发散/)
  assert.match(transfer.question, /xⁿ\/n²/)
  choice(transfer, /^\[−1,1\]，两端均绝对收敛$/)
})

// https://algs4.cs.princeton.edu/23quicksort/index.php
// https://web.stanford.edu/class/archive/cs/cs265/cs265.1224/Lectures/Lecture2/l2.pdf#page=7
function partitions(xs) {
  if (xs.length < 2) return []
  const [pivot] = xs
  const groups = [[], [], []]
  for (const x of xs) groups[1 + Math.sign(x - pivot)].push(x)
  return [groups.map((g) => g.length), ...partitions(groups[0]), ...partitions(groups[2])]
}
test('数据结构 10.1 · 逐轮核对保序、重复、全等与换序四种输入', () => {
  const { training, transfer, steps } = structures.get('10.1')
  for (const premise of ['互异', '严格递增', '每轮取首项', '保持两侧内部的相对顺序', '均匀', '最坏']) {
    assert.ok(transfer.question.includes(premise), premise)
  }
  assert.match(transfer.explain, /期望.*Θ\(n log n\).*最坏.*Θ\(n²\)/)
  assert.deepEqual(partitions([1, 2, 3, 4]), [
    [0, 1, 3],
    [0, 1, 2],
    [0, 1, 1],
  ])
  assert.deepEqual(partitions([1, 1, 2, 3]), [
    [0, 2, 2],
    [0, 1, 1],
  ])
  assert.deepEqual(partitions([4, 4, 4, 4]), [[0, 4, 0]])
  choice(training, /一次线性分区后两侧都空/)
  for (const [i, input] of [
    [1, 1, 2, 3],
    [3, 2, 4],
  ].entries()) {
    assert.ok(steps[i].question.includes('[' + input.join(',') + ']'))
    assert.equal(steps[i].options[steps[i].correct], partitions(input)[0].join('、'))
  }
})

test('数据结构 2.1 · 断链反例、第二轮状态和三种边界输入', () => {
  const { steps } = structures.get('2.1')
  const chain = (xs) => Array.from(xs).reduceRight((next, id) => ({ id, next }), null)
  const labels = (node) => (node ? [node.id, ...labels(node.next)] : [])
  const broken = chain('ABC')
  broken.next = null
  assert.deepEqual(labels(broken), ['A'])
  choice(steps[0], /^仅 A$/)
  const results = ['', 'K', 'PQRS', 'ABCD'].map((xs) => {
    let prev = null,
      cur = chain(xs)
    while (cur) {
      const next = cur.next
      cur.next = prev
      prev = cur
      cur = next
      if (prev.id === 'B') {
        assert.deepEqual(labels(prev), ['B', 'A'])
        assert.deepEqual(labels(cur), ['C', 'D'])
      }
    }
    return labels(prev).join('→') || '空'
  })
  assert.equal(results.pop(), 'D→C→B→A')
  choice(steps[1], /^B\.next=A，prev=B，cur=C$/)
  assert.equal(steps[2].options[steps[2].correct], results.join('、'))
})

// The rounding rule is given by the exercise, not a universal accounting policy.
// https://kjs.mof.gov.cn/zt/kjzzss/kuaijizhunzeshishi/200806/t20080618_46216.htm
test('基础会计 2.6 · 合计相同但比例不同，切换计费依据并处理一分尾差', () => {
  const { steps, transfer } = lessons('accounting').get('2.6')
  function shares(cents, a, b) {
    const first = Math.round((cents * a) / (a + b))
    return [first, cents - first]
  }
  choice(steps[0], /^500 千克$/)
  const money = (amounts, digits) => amounts.map((n) => (n / 100).toFixed(digits) + ' 元').join('、')
  assert.equal(steps[1].options[steps[1].correct], money(shares(25000, 200, 300), 0))
  assert.match(steps[1].feedback[steps[1].options.indexOf('125 元、125 元')], /合计.*正确.*重量/)
  assert.equal(steps[2].options[steps[2].correct], money(shares(10000, 1, 2), 2))
  assert.match(transfer.question, /同重.*按所占空间计费/)
  const [a, b] = shares(36000, 2, 7)
  assert.ok(transfer.explain.includes('甲增计采购成本 ' + a / 100 + ' 元，乙增计 ' + b / 100 + ' 元'))
})

// https://depthome.brooklyn.cuny.edu/physics/lab/phy2/Ohmslaw.pdf#page=3
test('大学物理实验 7.2 · 逐支路复算电流，换表后预测方向，保留负值异常', () => {
  const { steps, transfer } = lessons('physics-lab').get('7.2')
  const branch = 3 / 10 // V / kΩ gives mA
  const device = 0.8 - branch
  const changed = device + 3 / 20
  assert.equal(steps[0].options[steps[0].correct], branch.toFixed(2) + ' mA')
  assert.equal(
    steps[1].options[steps[1].correct],
    device.toFixed(2) + ' mA、' + (3 / device).toFixed(1) + ' kΩ',
  )
  assert.equal(
    steps[2].options[steps[2].correct],
    (changed < 0.8 ? '下降到 ' : '升至 ') + changed.toFixed(2) + ' mA',
  )
  assert.equal((0.2 - branch).toFixed(2), '-0.10')
  assert.match(transfer.explain, /−0.10 mA.*保留 0.20 mA.*重测另记/)
})

test('大学语文 · 九节随堂题另给材料，10.1 区分同诗跟练、举证、辨读和创作', () => {
  const chinese = lessons('chinese')
  const shown = Array.from(chinese.values())
    .map((l) => [l.concept, l.conditions, l.example, l.trap].join('\n'))
    .join('\n')
  const passage = (t) => t.question.match(/“([^”]+)”/u)?.[1]
  const excerpts = new Set()
  for (const id of ['1.1', '2.1', '3.1', '4.1', '7.1', '7.2', '8.1', '10.1', '12.1']) {
    const excerpt = passage(chinese.get(id).training)
    assert.ok(excerpt && !shown.includes(excerpt) && !excerpts.has(excerpt), id)
    excerpts.add(excerpt)
  }
  const { example, steps, training, transfer } = chinese.get('10.1')
  assert.ok(example.includes(passage(steps[0])))
  choice(steps[0], /故乡.*吧/)
  const evidence = passage(steps[1])
  assert.ok(evidence && !shown.includes(evidence) && !excerpts.has(evidence))
  assert.ok(steps[1].rubric.some((r) => r.includes('摘出原文')))
  choice(training, /^② .*大概/)
  assert.match(transfer.question, /写三行诗/)
  assert.ok(transfer.rubric.length >= 2)
})
