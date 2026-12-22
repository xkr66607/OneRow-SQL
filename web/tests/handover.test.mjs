import { strict as assert } from 'node:assert'
import { test } from 'node:test'
import {
  contribution,
  contributionText,
  countNotes,
  summaryProblem,
} from '../src/my-contribution.ts'

const current = {
  rev: 12,
  support: 2,
  limit: 1,
  question: 0,
  connection: 1,
  merged: 2,
  assigned: 3,
  finished: 1,
}
const room = {
  title: '码头收货区的交接',
  source: '现场图纸甲',
  lines: ['叉车绕行南侧通道。', '走廊临时禁止堆货。'],
  members: [{ alias: '小柯' }],
  invites: [{ alias: '临时成员' }],
  notes: [{ alias: '林湾', text: '不要把暂缓当作取消' }],
  tasks: [{ alias: '', text: '核实对讲机电量' }],
  workshop: {
    question: '如何降低装车时的等候成本',
    people: [{ meaning: '将车上人员分成两批', boundary: '需保留过夜存储位置' }],
    paths: [{ bridge: '对比封箱班次与发货时点', limit: '统计只限正常天气' }],
    options: [{ reason: '需要把夜班司机列入观察' }],
  },
}
test('只接受当前房间可核对的数字，不接收正文、身份、异常范围或无效合计', () => {
  assert.equal(countNotes(contribution.parse(current)), 4)
  for (const invalid of [
    { assigned: 65 },
    { finished: 4 },
    { question: -1 },
    { support: 159 },
    { limit: 1.2 },
    { merged: 5 },
    { rev: 0 },
    { rev: '12' },
    { title: room.title },
    { user: 'guest' },
    { lines: room.lines },
    { summary: '不得返回' },
  ])
    assert.equal(contribution.safeParse({ ...current, ...invalid }).success, false)
})
test('默认文件与可见统计逐字一致，正文只在自述被明确选定时出现', () => {
  const summary = '我梳理了交接双方的时间安排。'
  const body = contributionText(current)
  assert.equal(
    body,
    [
      '小组共读 · 我的贡献',
      '本次入组记录 · 房间版本 12',
      '批注 4 条，已并入共同稿 2 条',
      '支持 2 · 局限 1 · 待核 0 · 跨科联系 1',
      '认领任务 3 项，已完成 1 项',
      '个人留存，不代表小组认证。',
    ].join('\n'),
  )
  assert.equal(contributionText(current, '  '), body)
  assert.equal(summaryProblem(summary, room), '')
  assert.ok(contributionText(current, summary).includes('本人自述（未经核实）　' + summary))
})
test('本地提醒覆盖原段、批注、任务、跨科说明、成员称呼和常见联系方式', () => {
  for (const text of [
    '',
    '我'.repeat(161),
    '联系 小 柯',
    '临时成员',
    '与林湾沟通',
    '搬运时叉车绕 行南侧通道',
    '暂缓，当作取消',
    '核实对讲机电量',
    '装车时的等候成本',
    '车上人员分成两批',
    '过夜存储位置',
    '封箱班次与发货',
    '统计只限正常天气',
    '夜班司机列入观察',
    'test＠example.org',
    '联络 １２３－４５６',
    'x\u202Ey',
    'https://example.org',
  ])
    assert.ok(summaryProblem(text, room), text)
})
