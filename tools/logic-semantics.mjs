// Run from repository root with node tools/logic-semantics.mjs.
// Semantic checks use finite cases sufficient for the specified exercises.
// The checks for natural-language fallacies only guard the reviewed labels.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const course = JSON.parse(
  readFileSync(new URL('../curriculum/logic.json', import.meta.url), 'utf8'),
)
const lessons = course.chapters.flatMap((c) => c.lessons)
assert.deepEqual(
  course.chapters.map((c) => c.lessons.length),
  [4, 6, 6, 4, 4, 5, 5, 2, 4, 5],
)
assert.deepEqual(
  lessons.filter((l) => l.elective).map((l) => l.id),
  ['7.5', '9.4'],
)

const picks = [
  ['二楼现在亮着灯。', '所有前提真，结论假', '亚里士多德', '灯亮且灯不亮'],
  [
    '不同表达可指同一对象',
    '不扩大，但可能不变',
    '作为整体的集合概念',
    '真包含于',
    '过窄',
    '没有穷尽',
  ],
  ['借出的书', '有作品没有署名', 'S 和 P 均周延', 'A 与 O', 'I 假、O 真', '没有 S 是非 P'],
  ['鸟', '不能，可令三个类全空', '第三格', 'AAA 第一格'],
  ['P∧¬Q', '(P∨Q)∧¬(P∧Q)', 'P 假 Q 真', '¬P∧Q'],
  ['Q 真假均可能', 'P 真 Q 真', '(P∧(P→Q))→Q', '合取引入', 'A→B'],
  [
    '∀x(S(x)→R(x))',
    '∃xP(x)',
    '∀xP(x)',
    '每位学生至少使用一本书',
    'a 依赖仍在用的特殊前提，不能视作任意',
  ],
  ['◇¬P', '¬◇P 与 □¬P 等值'],
  ['逐本核对架上登记的全部十二本书', '投影亮度、环境光和视距相近', '求异法', '60%'],
  [
    '为停课判断提供论据',
    '有第三种可能尚未排除',
    '一名社员会游泳',
    '用无关的人身评价代替论证',
    '歪曲主张，构成稻草人',
  ],
]
const examPicks = [
  ['互为补类', '只有新生', 'A 与 E', 'Q→P'],
  ['过窄', '该论证未满足可靠性的全部要求', '没有 B 是 A', '甲来乙不来'],
  ['有一门课没人通过', '真、假', '存在没有控制的替代解释', '结论被拿来支撑自身'],
  ['肯定后件，无效', '◇P∧◇¬P', '样本选择偏差导致轻率概括', '对甲主张范围的歪曲'],
]
function verifyPicks(tasks, expected, label) {
  assert.deepEqual(
    tasks.map((t) => t.options[t.correct]),
    expected,
    label,
  )
  for (const t of tasks) assert.equal(t.feedback[t.correct], t.explain, t.question)
}
course.chapters.forEach((c, i) =>
  verifyPicks(
    c.lessons.map((l) => l.training),
    picks[i],
    c.title,
  ),
)
course.exams.forEach((e, i) =>
  verifyPicks(
    e.tasks.filter((t) => t.options),
    examPicks[i],
    e.title,
  ),
)

const nums = (n) => Array.from({ length: n }, (_, i) => i)
const bools = [true, false]
const imp = (p, q) => !p || q
const rows = bools.flatMap((p) => bools.map((q) => [p, q]))
const table = (expr) => rows.map(([p, q]) => (expr(p, q) ? '真' : '假')).join('')
assert.equal(table(imp), '真假真真')
const examForms = [
  [table((p, q) => !imp(p, q)), table((p, q) => imp(!p, !q))],
  [table((p, q) => (p || q) && !p), table((p, q) => q)],
]
assert.deepEqual(examForms, [
  ['假真假假', '真真假真'],
  ['假假真假', '真假真假'],
])
for (const [i, cols] of examForms.entries()) {
  for (const col of cols) assert.ok(course.exams[i].tasks[5].explain.includes(col))
}
for (const [p, q] of rows) {
  assert.equal(imp(p, q), imp(!q, !p))
  assert.equal(!imp(p, q), p && !q)
  assert.equal(!(p || !q), !p && q)
  assert.equal(!(p && q), !p || !q)
  assert.equal(imp(p && q, p), true)
  assert.equal(imp(p && imp(p, q), q), true)
  assert.equal(imp(!q && imp(p, q), !p), true)
  assert.equal(imp((p || q) && !p, q), true)
  assert.equal(imp(p, p || q), true)
  for (const r of bools) {
    assert.equal(imp(imp(p, q) && imp(q, r), imp(p, r)), true)
    for (const s of bools) {
      assert.equal(imp(imp(p, q) && imp(r, s) && (p || r), q || s), true)
      assert.equal(imp(imp(p, q && r) && imp(r, s), imp(p, s)), true)
    }
  }
}
assert.equal(
  table((p, q) => imp(imp(p, q) && q, p)),
  '真真假真',
) // affirming the consequent
assert.equal(
  table((p, q) => imp(imp(p, q) && !p, !q)),
  '真真假真',
)
assert.equal(
  table((p, q) => imp(p || q, p)),
  '真真假真',
)
assert.equal(
  table((p, q) => imp(p || q, !p || !q)),
  '假真真真',
)

// Each of the eight Boolean regions for S, P, M is either empty or inhabited.
// Enumerating 255 nonempty patterns covers even arbitrarily large populations
// for these monadic categorical statements (no counting and no identity).
const aeio = {
  A: (s, p) => !(s & ~p),
  E: (s, p) => !(s & p),
  I: (s, p) => !!(s & p),
  O: (s, p) => !!(s & ~p),
}
const { A, E, I, O } = aeio
const valid = new Set()
let patterns = 0
for (const a of 'AEIO')
  for (const b of 'AEIO')
    for (const c of 'AEIO') {
      for (let k = 1; k <= 4; k++) valid.add(a + b + c + k)
    }
for (let world = 1; world <= 255; world++) {
  const s = world & 0xaa,
    p = world & 0xcc,
    m = world & 0xf0
  patterns++
  assert.equal(A(s, p), !O(s, p))
  assert.equal(E(s, p), !I(s, p))
  assert.equal(A(s, p), E(s, world & ~p))
  assert.equal(A(s, p), A(world & ~p, world & ~s))
  assert.equal(E(s, p), E(p, s))
  assert.equal(I(s, p), I(p, s))
  assert.equal(A(s, p) && E(s, p), !s)
  assert.equal(I(s, p) || O(s, p), !!s)
  assert.equal(imp(s && A(s, p), I(p, s)), true)
  assert.equal(imp(s && E(s, p), O(s, p)), true)
  assert.equal(imp(I(s, m) && A(s, p), I(p, m)), true)
  const major = [
    [m, p],
    [p, m],
    [m, p],
    [p, m],
  ]
  const minor = [
    [s, m],
    [s, m],
    [m, s],
    [m, s],
  ]
  for (const code of valid) {
    const [a, b, c, k] = code
    if (aeio[a](...major[k - 1]) && aeio[b](...minor[k - 1]) && !aeio[c](s, p)) valid.delete(code)
  }
}
const expected = [
  'AAA1',
  'EAE1',
  'AII1',
  'EIO1',
  'EAE2',
  'AEE2',
  'EIO2',
  'AOO2',
  'IAI3',
  'AII3',
  'OAO3',
  'EIO3',
  'AEE4',
  'IAI4',
  'EIO4',
]
assert.deepEqual([...valid].sort(), expected.sort())
assert.equal(O(3, 1) && !O(1, 3), true)
assert.equal(A(1, 3) && A(2, 3) && !A(2, 1), true)
assert.equal(A(0, 0) && !I(0, 0), true)
assert.equal(A(1, 3) && I(3, 2) && !I(1, 2), true)

// Quantifiers, witness scope and premise preservation in small models.
let relations = 0
for (const xCount of [1, 2, 3])
  for (const yCount of [1, 2, 3]) {
    const X = nums(xCount),
      Y = nums(yCount)
    for (const mask of nums(2 ** (xCount * yCount))) {
      relations++
      const rel = (x, y) => !!(mask & (1 << (x * yCount + y)))
      const allSome = X.every((x) => Y.some((y) => rel(x, y)))
      const someAll = Y.some((y) => X.every((x) => rel(x, y)))
      const eachCourse = Y.every((y) => X.some((x) => rel(x, y)))
      assert.equal(someAll, !Y.every((y) => X.some((x) => !rel(x, y))))
      assert.equal(allSome, !X.some((x) => Y.every((y) => !rel(x, y))))
      assert.ok(imp(someAll, allSome))
      if (xCount === 2 && yCount === 2 && mask === 9)
        assert.deepEqual([allSome, someAll, eachCourse], [true, false, true])
    }
  }
const set = nums(3)
let modal = 0
for (const mask of nums(8))
  for (const valuation of nums(8)) {
    modal++
    const successors = set.filter((x) => mask & (1 << x))
    const p = (x) => !!(valuation & (1 << x))
    const box = successors.every(p),
      diamond = successors.some(p)
    assert.equal(
      !box,
      successors.some((x) => !p(x)),
    )
    assert.equal(
      !diamond,
      successors.every((x) => !p(x)),
    )
    assert.equal(imp(box, diamond), !!mask)
    if (mask & 1) assert.ok(imp(box, p(0)))
    if (mask === 2 && valuation === 2) assert.equal(imp(box, p(0)), false)
  }
assert.equal(32 / 40, 0.8)
assert.equal(32 / 80, 0.4)
assert.equal(32 * 100, 40 * 80)
assert.equal(18 / 30, 0.6)
assert.equal(15 / 50, 0.3)
assert.equal(15 / 20, 0.75)
console.log(
  '逻辑学导论核查通过。45 节，16 道卷内客观题，' +
    patterns +
    ' 种类项分布，' +
    valid.size +
    ' 个无额外存在预设的有效式，' +
    relations +
    ' 个有限关系模型，' +
    modal +
    ' 种模态后继与赋值组合。',
)
console.log('有限模型用于验证给定反例与命题范围。自然语言论证、历史材料和主观题仍需人工审校。')
