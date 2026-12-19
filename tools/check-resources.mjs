// All checks below use the published corpus, with no outbound requests.
// Print the chapter annex with "node tools/check-resources.mjs --catalog".
import { strict as assert } from 'node:assert'
import { readFileSync } from 'node:fs'
const read = (f) => readFileSync(new URL('../' + f, import.meta.url), 'utf8').replace(/\r\n/g, '\n')
const data = (f) => JSON.parse(read('resources/' + f + '.json'))
const books = data('handbook'),
  methods = data('guidance'),
  terms = data('guide-helper').topics
const tools = data('tools')
const refs = books.flatMap((b) => b.ref)
const units = books.flatMap((b) => b.chapters),
  questions = units.flatMap((u) => u.questions)
const unique = (arr, field = 'id') => {
  const values = arr.map((r) => r[field])
  assert(values.every((v) => typeof v === 'string' && v.trim().length > 0))
  assert.equal(new Set(values).size, values.length, 'Duplicate ' + field)
}
unique(books)
unique([...units, ...refs])
unique(questions)
unique(questions, 'prompt')
unique(methods, 'unit')
unique(tools, 'route')
for (const m of methods) {
  assert(units.some((u) => u.id === m.unit))
  assert.equal(m.examples.length, 18)
  assert(terms[m.unit]?.every((s) => s.length >= 2))
  assert.equal(new Set(terms[m.unit]).size, terms[m.unit].length)
}
for (const r of refs) {
  const u = new URL(r.url)
  assert.equal(u.protocol, 'https:')
  assert(!u.username && !u.password && r.title && r.lang && r.check && r.type && r.price)
  assert.match(r.date, /^\d{4}-\d\d-\d\d$/)
}
const guide = [
  '# 复习资料逐章核对',
  '',
  '[跨库检索](https://xkr66607.github.io/OneRow-SQL/#/sources) · [内容源文件](../../resources/handbook.json) · [复测](validation.md)',
  '',
  '每章为一张自编复习讲义，含要点、方法与条件、推演、常见误区及三道有参考思路与解析的题。标题可直接进入对应原文。讲义与专题练习共用题目。没有打包其他学校的课件、真题或课程视频。',
  '',
  '表中卷别按选中全部章节模拟。期中每章取第一题。期末每章取第二题，每第三章和选区末章另取第三题。缩小选区时按所选顺序重排。两套卷复用章节练习，不累计为新题。可解析的数值对照参考值，其余需要本人核对。考试范围由本人根据本班通知选择。',
  '',
  '外部目录显示查验日期与访问条件，打开后可能要求登录、付费或重新定位。它们没有离线全文。2026-12-19 本机对 Purdue 的证书校验未通过，对美国国会图书馆条目的请求受限。其余页面当时可连接，未核验会员权限、课程全部章节或长期可用性。',
  '',
]
for (const b of books) {
  assert(b.chapters.length && b.ref.length)
  guide.push(
    '## ' + b.name,
    '',
    b.range,
    '',
    '| 复习章与原文 | 专项题 | 期中题号 | 期末题号 |',
    '| --- | ---: | --- | --- |',
  )
  b.chapters.forEach((u, i) => {
    assert.equal(u.id, 'r' + b.id + (i + 1))
    for (const k of ['topic', 'idea', 'rule', 'example', 'trap'])
      assert(u[k].trim(), u.id + ' ' + k)
    assert.equal(u.questions.length, 3)
    u.questions.forEach((q, j) => {
      assert.equal(q.id, u.id + '-' + (j + 1))
      assert(q.answer.trim() && q.why.trim(), q.id)
    })
    guide.push(
      '| [' +
        (i + 1) +
        '　' +
        u.topic +
        '](https://xkr66607.github.io/OneRow-SQL/#/reader/' +
        u.id +
        ') | 3 | 1 | ' +
        (i % 3 === 2 || i === b.chapters.length - 1 ? '2、3' : '2') +
        ' |',
    )
  })
  guide.push('')
  for (const r of b.ref)
    guide.push(
      '- [' +
        r.title +
        '](' +
        r.url +
        ')　' +
        [r.type, r.lang, r.check, r.price, r.date].join(' · '),
    )
  guide.push('')
}
const doc = guide.join('\n')
if (process.argv.includes('--catalog')) process.stdout.write(doc)
else {
  assert.equal(
    read('docs/beta4/chapters.md'),
    doc,
    'Refresh the chapter annex after corpus changes',
  )
  console.log(
    'Validated ' +
      [
        books.length + ' subjects',
        units.length + ' units',
        questions.length + ' exercises',
        refs.length + ' external entries',
        methods.length + ' teaching methods',
        tools.length + ' tool routes',
      ].join(', ') +
      '.',
  )
}
