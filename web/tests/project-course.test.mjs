import test from 'node:test'
import assert from 'node:assert/strict'
import {
  parseSheet,
  newTask,
  report,
  contrast,
  readMoney,
  money,
  predicates,
  pythonLesson,
  sampleSheet,
  secondSheet,
  hintExpression,
  oneChange,
} from '../src/project-course-table.ts'
import {
  createCourse,
  move,
  makeSheet,
  changeSheet,
  runTrial,
  sheetDraft,
  saveSheetDraft,
  usingHint,
  ledgerWork,
  schedule,
  light,
  photoComparison,
  photoWork,
  goalKind,
} from '../src/project-course.ts'

import { projectZip } from '../src/project-course-export.ts'
import { unzipSync, strFromU8 } from 'fflate'

const date = '2026-02-20'
const input =
  '\uFEFF入账日期\t实际支付\t项目\t流水号\t收支\r\n2026/2/2\t7.05\t材料\tA\t付\r\n\r\n2026/2/2\t7.05\t材料\tA\t付\r\n2026/2/7\t1.10\t材料\tB\t退款\r\n2026/2/9\t2.25\t差旅\tC\t付\r\n2026/2/30\t4\t材料\tD\t付\r\n2026/3/1\t88\t材料\tE\t付'
const rows = parseSheet(input),
  s = makeSheet(input)
const month = 'r["month"] == "2026-02"',
  material = "r['category'] == '材料'"
const task = { ...s.task, columns: { ...s.task.columns, amount: '实际支付' }, expression: month }
const c = createCourse('ledger', '会计学生每天一小时学 Python', date)
test('draft and attachment exports follow one sheet, stage and submission', () => {
  const scratch = { task: { ...task, expression: 'r[' }, prediction: '', note: '未写完' }
  const start = saveSheetDraft(changeSheet(c, s), scratch)
  const next = saveSheetDraft(move(start, 1), { task, prediction: '8.20', note: '月度草稿' })
  assert.equal(next.first.runs.length, 0)
  assert.equal(sheetDraft(next.first, 0).task.expression, 'r[')
  assert.equal(sheetDraft(next.first, 1).note, '月度草稿')
  const current = move(next, 0)
  const ran = runTrial(current, { ...task, expression: material }, '93.95').course
  assert.equal(sheetDraft(ran.first, 0), undefined)
  assert.equal(sheetDraft(ran.first, 1).note, '月度草稿')
  assert.throws(() => ledgerWork(saveSheetDraft(ran, scratch), '无效草稿', date), /重新运行/)
  const handed = ledgerWork(
    saveSheetDraft(ran, { ...scratch, task: ran.first.task }),
    '自写依据',
    date,
  )
  assert.equal(sheetDraft(handed.first, 0), undefined)
  const older = handed.work[0]
  const files = unzipSync(projectZip(older))
  assert.deepEqual(Object.keys(files), ['学习记录.txt', '交卷原表.txt'])
  assert.deepEqual(files['交卷原表.txt'], new TextEncoder().encode(input))
  assert.match(strFromU8(files['学习记录.txt']), /自写依据/)
  assert.ok(!strFromU8(files['学习记录.txt']).includes('月度草稿'))
  assert.equal(changeSheet(handed, makeSheet(sampleSheet)).first.drafts, undefined)
})
test('student CSV supports custom columns, embedded line breaks and escaped quotes', () => {
  const t = parseSheet(
    '日期,金额,类别\n2024/2/29,"1,234.45","交通,""出差""\n本地"\n2026/2/28,3.03,文具\n',
  )
  assert.deepEqual(
    t.rows.map((r) => r.line),
    [2, 4],
  )
  assert.equal(t.rows[0].data[2], '交通,"出差"\n本地')
  assert.equal(report(t, newTask(t)).total, 123748)
  for (const raw of ['x,y,z\n1,"2,3', 'x,x,y\n1,2,3', '', 'x,y,z\n1,"2"3,4'])
    assert.throws(() => parseSheet(raw))
  assert.throws(() => report(rows, s.task), /日期、金额和类别/)
})
test('trace locates the original missed row, preserves cents and replays two policies', () => {
  const r = report(rows, task)
  assert.equal(r.total, 820)
  assert.deepEqual(
    r.proof.filter((p) => p.selected).map((p) => p.source.line),
    [2, 5, 6],
  )
  assert.deepEqual(
    r.parts.map((p) => p.cents),
    [595, 225],
  )
  assert.equal(r.flagged, 4)
  assert.equal(r.proof[1].why, '空行')
  assert.equal(r.proof[5].why, '无效日期')
  assert.equal(report(rows, { ...task, expression: month + ' and ' + material }).total, 595)
  const before = report(rows, { ...task, reimburse: false })
  assert.equal(before.total, 1040)
  assert.match(contrast(before, r), /第 5 行/)
  assert.equal(report(rows, { ...task, merge: false }).total, 1525)
  assert.match(
    report(rows, { ...task, expression: month + ' and r["cents"] > 0' }).missing,
    /第 5 行漏算/,
  )
})
test('ambiguous duplicate, negative refund and invalid values are not coerced', () => {
  const g = parseSheet(
    '日期,金额,科目,编号,方向\n2026/2/2,44,油,A,支出\n2026/2/3,40,油,A,付\n2026/2/5,-2,油,B,退款\n2026/2/6,5,油,C,未知',
  )
  const r = report(g, newTask(g))
  assert.equal(r.total, -200)
  assert.equal(r.chosen, 1)
  assert.ok(r.proof.slice(0, 2).every((p) => p.why.includes('整组待核')))
  for (const v of ['1,0', '15.823', '1e3', 'NaN', '=1+2', '12345678901'])
    assert.equal(readMoney(v), null)
  assert.equal(money(-7), '-0.07')
})
test('whitelist accepts typed comparisons only and script is rebuilt from normalized literals', () => {
  for (const code of [
    'print(0)',
    'r["month"] == "2026-13"',
    'r["date"] == "2026-02-29"',
    'r["amount"] == 3',
    'r["cents"] == "10"',
    month + ' or ' + material,
    'r["cents"] > 02',
    'r["date"] == ""',
  ])
    assert.throws(() => predicates(code))
  const script = pythonLesson(report(rows, task), task)
  assert.match(script, /"line":5/)
  assert.ok(script.includes('if ' + month))
  assert.ok(!script.includes('实际支付'))
})
test('course reports assisted, first and repeated work separately, requires a different table', () => {
  let v = runTrial(usingHint(changeSheet(c, s)), { ...task, expression: material }, '93.95').course
  v = ledgerWork(v, '按材料费筛选，三月也算。', date)
  assert.match(v.work[0].help, /看过提示/)
  v = runTrial(move(v, 1), { ...task, merge: false }, '15.25').course
  v = runTrial(v, task, '8.2').course
  assert.equal(v.first.current, 2)
  assert.equal(report(rows, v.first.runs[1].task).total, 1525)
  v = ledgerWork(v, '退费要减去。', date)
  assert.match(v.work[0].help, /未看提示/)
  const clone = runTrial(changeSheet(move(v, 2), s), task, '8.2').course
  assert.throws(() => ledgerWork(clone, '同表', date), /列名/)
  const transfer = makeSheet(
    '用途,日期,金额\n材料,2026.2.1,4.05\n材料,2026.2.1,4.05\n差旅,2026.2.3,2.95',
  )
  v = runTrial(
    changeSheet(move(v, 2), transfer),
    { ...transfer.task, expression: month },
    '7',
  ).course
  v = ledgerWork(v, '去掉完全重复的第三行。', date)
  assert.match(v.work[0].evidence, /合计 7.00 元/)
  assert.match(v.work[0].help, /自带材料 · 未看提示/)
  assert.equal(v.work.length, 3)
  assert.equal(makeSheet(sampleSheet).sample, true)
  assert.equal(makeSheet(secondSheet).sample, true)
})
test('transfer depends on changed records, not a cosmetically different header or empty row', () => {
  const old = c
  const copy = makeSheet(input.replace('实际支付', '金额'))
  assert.throws(
    () =>
      ledgerWork(
        runTrial(
          changeSheet(move(changeSheet(old, s), 2), copy),
          { ...copy.task, expression: month },
          '8.2',
        ).course,
        '改标题',
        date,
      ),
    /明细/,
  )
  const clean = makeSheet('日期,金额,类别\n2026-02-05,1,材料\n\n2026-02-06,2,差旅')
  assert.throws(
    () =>
      ledgerWork(
        runTrial(
          changeSheet(move(changeSheet(old, s), 2), clean),
          { ...clean.task, expression: month },
          '3',
        ).course,
        '空行',
        date,
      ),
    /异常/,
  )
  assert.ok(makeSheet(sampleSheet.replace('日期', '入账日')).sample)
  const alt = makeSheet('"分类,说明";金额;日期;方向\n校刊;21;2026-02-07;付\n校刊;3;2026-02-07;退款')
  const t = {
    ...alt.task,
    columns: { ...alt.task.columns, category: '分类,说明' },
    expression: month,
  }
  assert.equal(report(parseSheet(alt.raw), t).total, 1800)
  assert.equal(hintExpression(parseSheet(alt.raw), t, 0), 'r["category"] == "校刊"')
  assert.throws(() => hintExpression(rows, s.task, 0), /选全/)
  assert.throws(() => hintExpression(rows, { ...task, target: '2026-12' }, 2), /没有有效记录/)
  assert.throws(
    () =>
      ledgerWork(
        runTrial(
          changeSheet(c, s),
          { ...task, columns: { ...task.columns, flow: '' }, expression: material },
          '96.15',
        ).course,
        '缺方向',
        date,
      ),
    /方向列/,
  )
  assert.throws(
    () =>
      ledgerWork(
        runTrial(changeSheet(c, s), { ...task, expression: material + ' and ' + month }, '5.95')
          .course,
        '漏月',
        date,
      ),
    /漏算/,
  )
})
test('the one-change lesson needs a pair of trials on this specific stage', () => {
  let v = runTrial(changeSheet(c, s), { ...task, expression: material }, '93.95').course
  v = runTrial(move(v, 1), task, '8.2').course
  assert.throws(() => ledgerWork(v, '只有上节可对照', date), /连续跑两次/)
  const alt = { ...task, expression: "r['month']=='2026-02'" }
  assert.equal(oneChange(task, alt), '')
  assert.equal(oneChange(task, { ...task, merge: false, reimburse: false }), '')
  assert.equal(oneChange(task, { ...task, target: '2026-04', merge: false }), '')
  assert.equal(oneChange(task, { ...task, reimburse: false }), '退款符号')
  v = runTrial(v, alt, '8.2').course
  assert.throws(() => ledgerWork(v, '只改引号', date), /连续跑两次/)
  v = runTrial(v, { ...task, reimburse: false }, '10.4').course
  v = ledgerWork(runTrial(v, task, '8.2').course, '退款按负值', date)
  assert.match(v.work[0].evidence, /只改了退款符号 · 差额 -2.20 元/)
  assert.match(v.work[0].evidence, /计入原表第 2、5、6 行/)
})
test('portrait markings use actual pixel samples and unverified conditions stay noncomparable', () => {
  const a = { jpeg: 'a', x: 50, y: 33, luma: Array(576).fill(40) }
  const b = {
    jpeg: 'b',
    x: 25,
    y: 33,
    luma: Array.from({ length: 576 }, (_, i) => (i % 24 < 12 ? 80 : 20)),
  }
  assert.throws(() => photoComparison(a, a, true))
  assert.throws(() => light({ ...a, x: -1 }))
  assert.match(photoComparison(a, b, false), /^不可比/)
  assert.match(photoComparison(a, b, true), /局部亮度 \+40/)
  assert.equal(light(b).whole, 50)
  const photo = createCourse('portrait', '每天四十分钟用手机学摄影', date)
  assert.equal(photo.plan.minutes, 40)
  assert.equal(goalKind('会计学生用手机学人像摄影'), 'portrait')
  assert.equal(goalKind('跨专业学习 Python'), 'ledger')
  const v = photoWork({ ...move(photo, 2), a, b }, '先环境再局部', date, true, '窗边', true)
  assert.equal(v.work[0].name, '窗边 · B → A')
  assert.match(v.work[0].evidence, /左起 25%/)
})
test('schedule changes are previews and skipped sessions can be restored', () => {
  const v = move(c, 1, true)
  assert.deepEqual(schedule(v, { ...v.plan, start: '2026-02-27' }), [
    '跳过',
    '2026-02-27',
    '2026-02-28',
  ])
  assert.equal(c.plan.start, date)
  assert.equal(c.plan.minutes, 60)
  assert.deepEqual(move(v, 0).skipped, [])
  assert.throws(() => schedule(v, { ...v.plan, minutes: 0 }))
})
