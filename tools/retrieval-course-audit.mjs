// Reproducible checks for the twelve self-authored courses listed below.
// These supplement schema validation. Numeric examples are recomputed independently.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const counts = {
  english: [1, 3, 3, 3, 3, 3, 3, 3, 1],
  chinese: [1, 1, 1, 1, 1, 2, 2, 2, 2, 1, 2, 1],
  writing: [3, 3, 3, 3, 3],
  retrieval: [3, 3, 2, 3, 3],
  ethics: [1, 3, 3, 3, 3, 3, 4],
  history: [1, 4, 3, 3, 3, 2, 5, 4, 5, 4, 3],
  marxism: [1, 3, 3, 3, 3, 3, 3, 3],
  theory: [1, 3, 3, 3, 2, 2, 3, 3, 3, 1],
  policy: [2, 2, 2, 2, 2, 2],
  logic: [4, 6, 6, 4, 4, 5, 5, 2, 4, 5],
  'mental-health': [3, 3, 3, 3, 3, 3, 3],
  enterprise: [3, 4, 3, 2, 3, 2, 4, 2, 2, 3],
}
const referenceISBN = {
  ethics: '9787040599022',
  history: '9787040599015',
  marxism: '9787040599008',
  theory: '9787040599039',
  'mental-health': '9787040483802',
  enterprise: '9787564781064',
}
const read = (rel) => readFileSync(new URL('../' + rel, import.meta.url), 'utf8')
const books = Object.fromEntries(
  Object.keys(counts).map((id) => [id, JSON.parse(read('curriculum/' + id + '.json'))]),
)
// Three listening/reading items give short per-option feedback before a fuller explanation.
// Check the keyed answer and both pieces of evidence independently for these three tasks.
const richer = new Map()
const enLessons = books.english.chapters.flatMap((ch) => ch.lessons)
for (const [id, answer, immediate, detailed] of [
  ['7.2', 'The photo was no longer on the page.', /本人观察.*照片消失/, /照片不再可见.*Jo 的说法/],
  ['7.3', 'Would you like me to meet you by the stage door?', /碰面.*保密/, /隐私.*门口会合/],
  ['8.1', 'Please arrive by six, as previously announced.', /不担任主持/, /only.*六点.*其他朗读者/],
]) {
  const t = enLessons.find((l) => l.id === id)?.training
  assert(t?.options, id + ' 英语辨析')
  assert.equal(t.options[t.correct], answer, id)
  assert.match(t.feedback[t.correct], immediate, id)
  assert.match(t.explain, detailed, id)
  richer.set(t, id)
}
const allQuestions = new Set()
const ranks = [0, 0, 0]
let uniqueLongest = 0
// Choose by length alone, uniformly breaking ties. Track all three ranks so
// shortening the right answer cannot merely move the cue to another position.
function lengthScores(p) {
  const lengths = p.options.map((o) => [...o.replace(/\s/gu, '')].length)
  const right = lengths[p.correct]
  const ties = lengths.filter((n) => n === right).length
  if (ties === 1 && right === Math.max(...lengths)) uniqueLongest++
  return lengths.sort((a, b) => a - b).map((n) => (n === right ? 1 / ties : 0))
}
const total = { units: 0, lessons: 0, forms: 0, examItems: 0, options: 0, open: 0, examples: 0 }
function breakdown(s) {
  const value = Number(s.match(/(\d+)\s*分$/u)?.[1])
  assert(Number.isInteger(value) && value > 0, s)
  if (s.startsWith('每行真值')) return 4 * value
  if (!s.includes('各')) return value
  const factor = s.startsWith('四') ? 4 : s.startsWith('三') ? 3 : 2
  return value * factor
}
for (const [id, c] of Object.entries(books)) {
  const notes = read('docs/beta5/' + id + '.md')
  const sections = id === 'english' ? read('docs/beta5/lessons/english.md') : notes
  if (id === 'english') assert(notes.includes('](lessons/english.md)'), '英语课须链接逐节对照')
  const expectedGroup = ['english', 'chinese', 'writing', 'retrieval', 'logic'].includes(id)
    ? '语言与学术'
    : ['mental-health', 'enterprise'].includes(id)
      ? '经管与素养'
      : '思政与社会'
  assert.equal(c.group, expectedGroup, id + ' 找课学科')
  assert.deepEqual(
    c.chapters.map((h) => h.lessons.length),
    counts[id],
    id + ' 目录',
  )
  const links = new Set(c.sources.map((s) => s.id))
  for (const s of c.sources) {
    assert.equal(new URL(s.url).protocol, 'https:')
    assert(notes.includes(s.url), id + ' 来源未入核对说明 ' + s.url)
    assert(s.checked && s.rights && s.proof, id + ' 缺来源范围')
  }
  assert.deepEqual(
    c.books.map((b) => b.isbn).filter(Boolean),
    [referenceISBN[id]].filter(Boolean),
    id + ' 书号',
  )
  const answers = [0, 0, 0]
  const byLength = [0, 0, 0]
  const seenLessons = new Set()
  function verify(p) {
    const key = p.question.normalize('NFKC').replace(/\s/g, '')
    assert(!allQuestions.has(key), '跨课重题 ' + key)
    allQuestions.add(key)
    assert(
      !/本例水耗|上例两项|交换题中|判断上段|上述虚构原型|本卷材料/.test(key),
      '组卷缺上下文 ' + key,
    )
    if (p.options) {
      total.options++
      if (!richer.has(p)) assert.equal(p.explain, p.feedback[p.correct], key)
      assert.equal(new Set(p.feedback).size, p.options.length, key)
      assert.equal(p.options.length, 3, key)
      lengthScores(p).forEach((weight, rank) => {
        byLength[rank] += weight
        ranks[rank] += weight
      })
      answers[p.correct]++
    } else {
      total.open++
      assert(Array.isArray(p.rubric) && p.rubric.length >= 2, key)
      if (p.points)
        assert.equal(
          p.rubric.reduce((n, s) => n + breakdown(s), 0),
          p.points,
          '题内分值 ' + key,
        )
    }
  }
  for (const ch of c.chapters) {
    total.units++
    for (const [i, l] of ch.lessons.entries()) {
      total.lessons++
      assert.equal(l.id, ch.id + '.' + (i + 1))
      assert(sections.includes(l.id + ' ' + l.title), id + ' 缺少知识节 ' + l.id)
      for (const s of l.sources ?? []) assert(links.has(s), id + ' 未知来源 ' + s)
      for (const prev of l.prereq)
        assert(seenLessons.has(prev), id + ' 先修顺序 ' + l.id + ' ' + prev)
      seenLessons.add(l.id)
      for (const p of [...(l.steps ?? []), l.training, l.transfer, ...(l.tasks ?? [])]) verify(p)
    }
    for (const p of [ch.challenge, ...(ch.tasks ?? [])]) verify(p)
  }
  assert.equal(c.exams.length, id === 'writing' ? 2 : 4)
  for (const e of c.exams) {
    total.forms++
    assert.equal(
      e.tasks.reduce((s, p) => s + p.points, 0),
      100,
      e.title,
    )
    for (const p of e.tasks) {
      total.examItems++
      assert(seenLessons.has(p.lesson))
      verify(p)
    }
  }
  assert(Math.max(...answers) - Math.min(...answers) <= 1, id + ' 正确项位置分布')
  const n = answers.reduce((sum, count) => sum + count, 0)
  if (n >= 15) assert(Math.max(...byLength) <= n / 2 + 1e-9, id + ' 检查选项长度是否提示答案')
}
const topics = (id) => books[id].chapters.flatMap((h) => h.lessons)
const topic = (id, section) => topics(id).find((l) => l.id === section)
const exam = (id, form, q) => books[id].exams[form - 1].tasks[q - 1]
const right = (t) => t.options[t.correct]
const train = (id, sec) => topic(id, sec).training
const expectParts = (actual, ...values) => {
  total.examples++
  for (const v of values) assert(actual.includes(String(v)), String(v) + ' 不在 ' + actual)
}
const percent = (n, d) => Number(((100 * n) / d).toFixed(2)) + '%'
const han = (text) => text.match(/\p{Script=Han}/gu).length
const words = (text) => text.match(/[A-Za-z]+(?:['-][A-Za-z]+)*/g).length
function within(count, low, high) {
  assert(count >= low && count <= high, [count, low, high].join(' / '))
}
const english = books.english
const englishTasks = [
  ...topics('english').flatMap((l) => [
    l.training,
    l.transfer,
    ...(l.tasks ?? []),
    ...(l.steps ?? []),
  ]),
  ...english.chapters.map((h) => h.challenge),
  ...english.exams.flatMap((e) => e.tasks),
]
assert.equal(englishTasks.filter((p) => p.listen).length, 19)
assert.equal(englishTasks.filter((p) => p.speak).length, 19)
// Shanghai Sanda's two teaching groups share Unit 7. Neither counts the introduction or revision.
for (const [units, lessons, tasks] of [
  [['1', '2', '3', '4', '5', '6', '7'], 21, 51],
  [['1', '2', '3', '4', '5', '7'], 18, 44],
]) {
  const taught = english.chapters.filter((ch) => units.includes(ch.id))
  const selected = taught.flatMap((ch) => ch.lessons)
  assert.equal(selected.length, lessons)
  const extra = selected.flatMap((l) => [...(l.steps ?? []), ...(l.tasks ?? [])])
  assert.equal(2 * selected.length + extra.length + taught.length, tasks)
  assert(selected.some((l) => l.id === '7.3' && l.transfer.speak))
}
for (const [i, [min, max]] of [
  [55, 75],
  [65, 85],
  [70, 95],
  [30, 45],
].entries()) {
  const e = english.exams[i]
  assert.equal(e.tasks.filter((p) => p.listen).length, 2)
  assert.equal(e.tasks.filter((p) => p.speak).length, 1)
  assert.deepEqual(
    e.tasks.map((t) => t.points),
    i < 2 ? [10, 10, 10, 15, 10, 10, 10, 25] : [10, 10, 10, 10, 5, 10, 10, 10, 25],
    e.title,
  )
  within(words(e.tasks.at(-1).explain), min, max)
}
for (const [i, e] of books.chinese.exams.entries()) {
  const sample = e.tasks.at(-1).explain
  within(han(sample), i < 2 ? 220 : 250, i < 2 ? 320 : 350)
  within(sample.length, i < 2 ? 220 : 250, i < 2 ? 320 : 350)
}
assert.equal(topics('chinese').length * 2, 34)
within(han(exam('writing', 1, 3).explain), 100, 160)
within(han(exam('writing', 2, 2).explain), 280, 450)
expectParts(exam('writing', 1, 2).explain, percent(28, 40), percent(20, 100))
expectParts(
  exam('writing', 2, 2).explain,
  percent(3, 12),
  percent(2, 20),
  (100 * 3) / 12 - (100 * 2) / 20 + ' 个百分点',
)
const A = [1, 3, 4, 7],
  B = [2, 3, 5, 7],
  C = [3, 6]
expectParts(
  exam('retrieval', 1, 2).explain,
  '剩 ' + A.filter((i) => B.includes(i) && !C.includes(i)).join('、'),
)
expectParts(exam('retrieval', 2, 2).explain, 8 + 4 + 3 + ' 条', '交集 3 条')
expectParts(exam('retrieval', 3, 2).explain, 42 - 9 + ' 条', 42 - 9 - 12 - 5 + ' 条')
expectParts(exam('retrieval', 3, 3).explain, 45 + 40 + ' 名')
expectParts(right(train('ethics', '6.1')), '主体', '授权依据', '适用对象')
expectParts(right(train('ethics', '6.3')), '效力层级', '权限', '适用范围')
expectParts(topic('history', '6.1').transfer.explain, 1931, 1937, 1945, '局部抗战', '全民族抗战')
expectParts(exam('history', 4, 1).explain, '9 月 2 日', '次日是纪念日')
const capital = (fixed, v, newValue) => [
  newValue - v,
  fixed + newValue,
  percent(newValue - v, v),
  percent(newValue - v, fixed + v),
]
expectParts(
  books.marxism.chapters.find((h) => h.id === '4').challenge.explain,
  ...capital(240, 80, 200),
)
expectParts(exam('marxism', 3, 4).explain, ...capital(180, 60, 150))
const transferred = 50 + 110,
  surplus = 360 - transferred - 80
expectParts(exam('marxism', 4, 4).explain, transferred, surplus, percent(surplus, 80))
expectParts(topic('theory', '8.2').example, 100 * 2, 150 * 1.6)
expectParts(exam('theory', 3, 5).explain, 80 * 5, 120 * 4, percent(120 * 4 - 80 * 5, 80 * 5))
expectParts(exam('policy', 3, 3).explain, percent(320, 8000), percent(160, 2000))
expectParts(exam('policy', 4, 4).explain, percent(120, 150), percent(90, 150), percent(90, 120))
const safety = 'mental-health'
expectParts(books[safety].scope, '虚构', '120')
expectParts(topic(safety, '1.3').concept, '立即', '120', '自身安全', '陪伴')
expectParts(topic(safety, '1.3').conditions, '12356', '不能替代')
expectParts(topic(safety, '7.3').concept, '自由', '改变决定')
for (const t of topics(safety)) {
  for (const p of [t.training, t.transfer])
    assert(!/请输入.*(姓名|日记)|你的病史|疼痛评分|诊断评分/.test(p.question))
}
const ent = 'enterprise'
const price = (w, first, second) => Number((first * w + second * (1 - w)).toFixed(2))
const breakeven = (fixed, p, v) => Math.ceil(fixed / (p - v))
expectParts(right(train(ent, '3.2')), 0.25 * 8 + ' 小时')
expectParts(right(train(ent, '3.3')), price(0.7, 4, 2))
expectParts(topic(ent, '3.3').transfer.explain, price(0.8, 5, 1), price(0.8, 3, 4))
expectParts(topic(ent, '5.2').transfer.explain, 800 - 300, 650 - (800 - 300))
expectParts(right(train(ent, '6.2')), breakeven(105, 10, 6) + ' 份')
expectParts(topic(ent, '6.2').example, breakeven(223, 12, 7) + ' 次', 223 - 44 * (12 - 7) + ' 元')
expectParts(topic(ent, '6.2').transfer.explain, '－1 元', 10 * (7 - 6) + ' 元')
expectParts(right(train(ent, '8.2')), percent(18, 60))
expectParts(topic(ent, '8.2').transfer.explain, percent(70, 100), percent(42, 70), percent(42, 100))
expectParts(
  topic(ent, '10.3').transfer.explain,
  percent(9 + 12, 10 + 20),
  percent(9, 10),
  percent(12, 20),
)
expectParts(exam(ent, 1, 3).explain, 480 - 120, 420 - (480 - 120))
expectParts(right(exam(ent, 2, 2)), 0.2 * 15 + ' 分钟')
expectParts(exam(ent, 2, 3).explain, price(0.5, 5, 2), price(0.8, 5, 2))
expectParts(
  exam(ent, 3, 3).explain,
  breakeven(245, 14, 8) + ' 次',
  '－' + (245 - 40 * (14 - 8)) + ' 元',
)
expectParts(exam(ent, 3, 5).explain, ((100 * 26) / 30).toFixed(1) + '%')
expectParts(exam(ent, 4, 3).explain, percent(27, 90), 27 + 33 + ' 人')
expectParts(
  exam(ent, 4, 4).explain,
  percent(16, 20),
  percent(6, 10),
  ((100 * 22) / 30).toFixed(1) + '%',
)
assert.equal(allQuestions.size, total.open + total.options)
console.log(Object.keys(books).length + ' 门课程核查通过', total)
console.log(
  '唯一最长且正确',
  uniqueLongest,
  '仅按长度从短到长选择的期望命中率（并列均分）',
  ranks.map((weight) => ((weight / total.options) * 100).toFixed(1) + '%').join(' / '),
)
console.log(
  '独立复算仅覆盖列出的教学案例和结论。安全用语检查不代表临床审核，开放论证仍需学科教师复核。',
)
