import { test } from 'node:test'
import { strict as a } from 'node:assert'
import { randomUUID as uid } from 'node:crypto'
import { board } from '../src/studio-client.ts'

function example() {
  const people = ['清点', '测量', '上色', '拟合'].map((concept, i) => ({
    id: uid(),
    note: uid(),
    user: uid(),
    major: '学科 ' + i,
    concept,
    skills: [i === 2 ? 'ＣＡＤ' : concept],
    meaning: '记录 ' + i,
    boundary: '仅本周',
  }))
  const [m, n] = people
  const pair = { left: m.id, right: n.id }
  const task = uid()
  return {
    source: '观察记录',
    title: '色彩与模型',
    mode: 'room',
    access: 'owner',
    id: uid(),
    rev: 5,
    expires: Date.now() + 30000,
    lines: ['当日情况'],
    members: people.map(({ user }, i) => ({ user, alias: '同名', access: i ? 'edit' : 'owner' })),
    notes: people.map(({ note, user, concept }, i) => ({
      id: note,
      user,
      alias: '同名',
      row: 1,
      kind: 'support',
      text: concept,
      parent: '',
      keep: false,
      merged: false,
      alumni: false,
      at: i + 1,
    })),
    invites: [],
    tasks: [{ id: task, user: '', alias: '', text: '跨科核对 · 第 2 轮 · cad', done: false }],
    workshop: {
      topic: uid(),
      question: '什么条件下能验证？',
      needs: ['cad'],
      people,
      options: [{ ...pair, reason: '同段' }],
      paths: [
        {
          ...pair,
          user: people[3].user,
          id: uid(),
          style: 'check',
          bridge: '分组复查',
          limit: '同样本不合并',
        },
      ],
      roles: [{ skill: 'cad', task, users: [people[2].user] }],
    },
  }
}
const valid = (value) => board.safeParse(value).success
test('网页兼容旧房间，读取四人共同问题并识别自选全角标签', () => {
  const b = example()
  a.ok(valid(b))
  delete b.workshop
  a.ok(valid(b))
})
test('网页拒绝失去任一侧来源、权限或方向作者的房间快照', () => {
  const b = example()
  a.ok(!valid({ ...b, access: 'read' }))
  a.ok(!valid({ ...b, mode: 'card' }))
  a.ok(!valid({ ...b, notes: b.notes.slice(1) }))
  a.ok(!valid({ ...b, members: b.members.slice(0, 3) }))
  b.notes[1].alumni = true
  a.ok(!valid(b))
  b.notes[1].alumni = false
  b.workshop.paths[0].left = uid()
  a.ok(!valid(b))
})
test('网页拒绝从专业推断技能、错绑同名同学或原任务', () => {
  const b = example()
  b.workshop.people[0].major = 'cad'
  b.workshop.roles[0].users = [b.workshop.people[0].user]
  a.ok(!valid(b))
  b.workshop.roles[0].users = [b.workshop.people[2].user]
  b.tasks[0].text = '交接记录'
  a.ok(!valid(b))
})
