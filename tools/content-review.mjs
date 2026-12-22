// node tools/content-review.mjs works with just the five course files.
// After installing web dependencies, append --workbook to exercise Web grading.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
const web = process.argv.includes('--workbook') ? await import('../web/src/workbook.ts') : null

// Look up the five kinds of source records in this sample independently of the Web code.
function source(course, key) {
  const [type, number, index] = key.split(':')
  if (type === 'e') return course.exams[number]?.tasks[index]
  if (type === 'c') return course.chapters.find((ch) => ch.id === number)?.challenge
  const lesson = course.chapters.flatMap((ch) => ch.lessons).find((l) => l.id === number)
  if (type === 'l') return lesson?.tasks[index]
  if (type === 'v') return lesson?.transfer
  if (type === 't') return lesson?.training
  assert.fail('未知题号 ' + key)
}

const samples = {
  economics: {
    't:4.4': /2 的 1\.2 次方/,
    't:6.1': /品牌持续支付溢价/,
    't:6.4': /必要且不可替代/,
    'c:3': /截距/,
    'c:4': /固定设备/,
    'c:11': /参与率/,
    'e:0:2': /分数/,
    'e:0:3': /五种排班的总净值/,
    'e:1:3': /可行摊位的成本/,
    'e:1:4': /成交价不同/,
    'e:2:2': /收费前后/,
    'e:3:5': /替代解释/,
  },
  management: {
    't:7.1': /访谈者再核对/,
    'e:0:1': /14 日内同故障返修/,
    'e:0:4': /累计金额和超额/,
    'e:1:1': /指路任务的效度/,
  },
  chinese: { 't:8.2': /我据送别/, 't:11.1': /指尖还搭在门环/ },
  writing: {
    't:4.1': /交叉引用并刷新/,
    't:4.3': /在线首发/,
    't:5.3': /仍缺直接依据/,
    'v:4.3': /查不到 DOI/,
    'e:0:2': /验证办法/,
    'e:0:3': /预约者.*判断限制/,
  },
  english: { 'v:1.1': /逐位/, 'v:2.2': /耐心/, 'l:3.1:0': /一句英文/, 'v:4.2': /不确定/ },
}

const banks = {}
let objective = 0,
  open = 0
for (const [id, entries] of Object.entries(samples)) {
  const course = JSON.parse(readFileSync(new URL('../curriculum/' + id + '.json', import.meta.url)))
  const bank = web?.questions(course)
  banks[id] = {}
  const block = Object.keys(entries).map((key) => {
    const t = source(course, key)
    assert(t, id + '/' + key)
    banks[id][key] = t
    if (bank) assert.deepEqual(bank.get(key)?.task, t, id + '/' + key)
    if (t.options) {
      objective++
      assert.deepEqual(
        t.options.filter((v) => entries[key].test(v)),
        [t.options[t.correct]],
        key,
      )
      const lengths = t.options.map((x) => [...x.replace(/\s/g, '')].length)
      assert(Math.max(...lengths) <= 1.5 * Math.min(...lengths), id + '/' + key)
    } else {
      open++
      assert.match(t.question, entries[key])
    }
    return bank?.get(key)
  })

  if (!web) continue
  const { begin, displayOrder, emptyWorkbook, grading, handIn, storeDraft, workbookSchema } = web
  // Select each source option in turn, after finding its current button. Blank and
  // free-form responses must remain separate even when they include the sample answer.
  for (const pick of [-1, 0, 1, 2]) {
    const x = begin(course, block, '改题复核', 'practice')
    x.items.forEach((row, i) => {
      const t = block[i].task
      if (pick < 0) return
      if (!t.options) {
        row.answer = [t.explain, '请换一种条件再试。', '还差一步'][pick]
        return
      }
      const order = displayOrder(x.id, row.key, t.options.length)
      row.pick = order[order.indexOf(pick)]
      row.pickedText = t.options[row.pick]
    })
    const saved = workbookSchema.parse(storeDraft(emptyWorkbook(), x))
    if (pick === 0) {
      const revised = { ...course, version: course.version + '-review' }
      assert.throws(() => handIn(saved, revised, saved.drafts[0]), /课程有新版本/)
      assert.equal(saved.drafts.length, 1)
    }
    const w = handIn(saved, course, saved.drafts[0])
    const sheet = w.sheets[0]
    sheet.results.forEach((r, i) => {
      const t = block[i].task
      assert.equal(
        r.status,
        pick < 0 ? 'skip' : !t.options ? 'self' : t.correct === pick ? 'yes' : 'no',
      )
      assert.equal(r.why, t.feedback?.[pick] ?? '')
      assert.deepEqual(r.rubric, t.rubric ?? [])
    })
    const score = block.reduce(
      (n, { task: t }) => n + (t.correct === pick ? (t.points ?? 1) : 0),
      0,
    )
    assert.equal(grading(w, sheet).score, score)
  }
}

const rubric = (id, key) => banks[id][key].rubric.join('/')
assert.match(rubric('english', 'v:1.1'), /spots available.*one four/)
assert.match(rubric('english', 'v:2.2'), /no matter who.*patience/)
assert.match(rubric('english', 'v:4.2'), /Had I not set.*could have missed/)
assert.match(rubric('writing', 'v:4.3'), /卷期.*无法核实/)
const caption = banks.english['l:3.1:0']
assert.match(caption.listen, /Thirty.*half/)
assert.match(caption.explain, /^Fifteen of the thirty[^.]+\.[^.!?]*$/)

// Recompute total net savings at every integer crew size. Raising only the wage must shift the optimum.
const crew = banks.economics['e:0:3']
const numbers = (s) => s.match(/\d+/g).map(Number)
const [start, end, ...values] = numbers(crew.question)
const [benefit, wage] = values.splice(-2)
assert.equal(start, 0)
assert.equal(values.length, end + 1)
const net = (rate) => values.map((n, i) => n * benefit - i * rate)
const best = (rate) => net(rate).indexOf(Math.max(...net(rate)))
const series = net(wage).join('、').replaceAll('-', '−')
assert(crew.explain.includes(series) && crew.rubric.some((r) => r.includes(series)))
assert.deepEqual([best(wage), best(wage + 4)], [3, 2])

// Enumerate all voluntary one-to-one matches, including not trading.
const market = banks.economics['e:1:4']
const data = numbers(market.question)
const bids = data.slice(0, 3),
  costs = data.slice(3, 6)
const fixed = [
  [data[6], data[7]],
  [data[8], data[9]],
]
assert.equal(data.length, 10)
const gain = (pairs) => pairs.reduce((sum, [bid, cost]) => sum + bid - cost, 0)
function maximum(buyers, sellers, pairs = []) {
  if (!buyers.length) return gain(pairs)
  const [b, ...rest] = buyers
  const candidates = sellers.flatMap((s, i) =>
    s > b
      ? []
      : [
          maximum(
            rest,
            sellers.filter((_, j) => j !== i),
            [...pairs, [b, s]],
          ),
        ],
  )
  return Math.max(maximum(rest, sellers, pairs), ...candidates)
}
const common = (pairs) => {
  const low = Math.max(...pairs.map((x) => x[1]))
  const high = Math.min(...pairs.map((x) => x[0]))
  return low <= high ? [low, high] : null
}
const efficient = maximum(bids, costs)
assert.deepEqual([efficient, gain(fixed), efficient - gain(fixed)], [70, 20, 50])
assert(fixed.every(([bid, cost]) => bid >= cost))
assert.deepEqual(
  common([
    [bids[0], costs[0]],
    [bids[1], costs[1]],
  ]),
  [65, 75],
)
assert.equal(common(fixed), null)
assert.deepEqual(common([[fixed[0][0], 75], fixed[1]]), [75, 75])
assert.match(market.explain, /65 至 75.*总剩余 20.*损失 50.*不低于 90.*不高于 75/)
assert.deepEqual([objective, open], [11, 17])
console.log('5 门 28 题通过。11 道选择、17 道自评。工资与配对价格已换条件复算。')
if (web) console.log('Web 交卷通过。逐项选择、空答、自评和跨版草稿保护已核对。')
