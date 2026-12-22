import { test } from 'node:test'
import { strict as a } from 'node:assert'
import { randomUUID as id } from 'node:crypto'
import { once } from 'node:events'
import { createStudio } from '../studio/rpc.mjs'

const question = '校内旧书交换活动，哪种提示可以减少排队且照顾新同学？'
const needs = '计时、绘图，访谈,轮椅通行检查,计时'
const inputs = [
  ['传播学', '访谈', '询问门槛', '新生问路的次数', '不要将重复咨询计为新人'],
  ['艺术设计', '绘图', '等待感知', '指示图遮挡入口', '单张照片无法说明所有时间段'],
  ['统计学', '计时', '队列长度', '每三分钟记录一次排队人数', '中途离开会低估等待时间'],
  ['建筑学', '坡度测量', '入口净宽', '取通道最窄处的宽度', '轮椅能通过仍需实测'],
]
async function group(t, total = 4) {
  let now = Date.now()
  const app = createStudio({ now: () => now })
  app.listen(0, '127.0.0.1')
  await once(app, 'listening')
  t.after(() => app.close())
  const url = 'http://127.0.0.1:' + app.address().port + '/studio/v1'
  const accounts = [],
    password = id()
  const room = id()
  let board
  async function call(i, action, payload = {}, expected = 200) {
    const res = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(accounts[i] ? { authorization: 'Bearer ' + accounts[i].token } : {}),
      },
      body: JSON.stringify({
        room,
        rev: board?.rev,
        topic: board?.workshop?.topic,
        action,
        ...payload,
      }),
    })
    const result = await res.json()
    a.equal(res.status, expected, action + ' ' + res.status + ' ' + (result.error || ''))
    if (expected >= 400) a.deepEqual(Object.keys(result), ['error'])
    if (result.id === room && result.workshop) board = result
    return result
  }
  async function join(i, access = 'edit') {
    const v = await call(0, 'invite', { access })
    const invite = await call(i, 'request', { code: v.code, invite: v.invite, accept: true })
    a.ok(!invite.workshop && !invite.lines)
    await call(0, 'admit', { access, invite: v.invite, user: accounts[i].user })
  }
  for (let i = 0; i < total; i++) {
    accounts.push(
      await call(i, 'register', { login: 'team' + i, alias: '同名同学', password, device: '本机' }),
    )
    if (i === 0)
      await call(0, 'createRoom', {
        mode: 'room',
        days: 1,
        source: '学生观察表 2.0',
        title: '旧书周',
        body: '签到与排队分开计数。\n另设无障碍入口。',
      })
    else await join(i, i === 4 ? 'read' : 'edit')
  }
  const frame = { question, needs, accept: true }
  await call(0, 'frameProblem', frame)
  const forms = []
  for (let i = 0; i < Math.min(total, 4); i++) {
    const note = id()
    await call(i, 'post', {
      id: note,
      row: (i % 2) + 1,
      keep: true,
      kind: 'support',
      text: '校内授权观察 ' + i,
    })
    const [major, skills, concept, meaning, boundary] = inputs[i]
    const f = { note, major, skills, concept, meaning, boundary, accept: true }
    forms.push(f)
    await call(i, 'offerSkill', f)
  }
  function link(i, j) {
    const w = board.workshop
    const people = w.people.filter(
      (p) => p.user === accounts[i].user || p.user === accounts[j].user,
    )
    const [l, r] = people.map((p) => p.id)
    return {
      left: l,
      right: r,
      style: 'compare',
      accept: true,
      bridge: '先按到达时段对照',
      limit: '同一人多次排队需去重',
    }
  }
  return {
    get board() {
      return board
    },
    get w() {
      return board.workshop
    },
    accounts,
    forms,
    frame,
    call,
    join,
    link,
    password,
    expire() {
      now += 86400001
    },
  }
}

test('四人自选材料与技能，配对和缺口按实际标签计算，未替任何成员认领', async (t) => {
  const g = await group(t, 5)
  const { call, accounts } = g
  a.equal(g.w.options.length, 6)
  a.deepEqual(g.w.needs, ['计时', '绘图', '访谈', '轮椅通行检查'])
  a.deepEqual(
    g.w.roles.map((r) => r.users),
    [[accounts[2].user], [accounts[1].user], [accounts[0].user], []],
  )
  a.match(g.w.options[0].reason, /同看第/)
  await call(0, 'openRoles', { accept: true }, 409)
  await call(1, 'linkFields', g.link(0, 2))
  await call(2, 'linkFields', { ...g.link(0, 2), style: 'check' })
  a.equal(g.w.paths.length, 2)
  await call(2, 'openRoles', { accept: true }, 403)
  await call(0, 'openRoles', { accept: true })
  a.equal(g.board.tasks.length, 4)
  a.ok(g.board.tasks.every((t) => !t.user))
  const timing = { id: g.w.roles[0].task }
  await call(2, 'claim', timing)
  await call(1, 'claim', timing, 409)
  await call(2, 'release', timing)
  await call(1, 'claim', timing)
  await call(1, 'finish', timing)
  a.equal(g.board.tasks[0].user, accounts[1].user)
  a.ok(g.board.tasks[0].done)
  const reader = await call(4, 'room')
  a.ok(!reader.workshop)
  for (const hidden of [question, inputs[1][0], inputs[1][2], '先按到达时段对照'])
    a.ok(!JSON.stringify(reader).includes(hidden))
  a.equal(reader.tasks[0].text, '跨科核对 · 计时')
  a.ok(!JSON.stringify(await call(4, 'rooms')).includes(inputs[1][0]))
})
test('只读、单段与题卡隔离，未经确认、冒用他人材料、越权及陈旧版本均不接受', async (t) => {
  const g = await group(t, 5)
  const { call, forms } = g
  const link = g.link(0, 1)
  await call(4, 'linkFields', link, 403)
  await call(0, 'offerSkill', forms[1], 403)
  await call(0, 'offerSkill', { ...forms[0], accept: false }, 403)
  await call(0, 'offerSkill', { ...forms[0], skills: '1、2、3、4、5、6、7、8、9' }, 400)
  await call(1, 'frameProblem', g.frame, 403)
  await call(0, 'withdrawSkill', { id: g.w.people[1].id }, 403)
  await call(0, 'linkFields', { ...link, limit: '  ' }, 400)
  await call(0, 'linkFields', { ...link, right: link.left }, 409)
  await call(0, 'linkFields', { ...link, topic: id() }, 409)
  await call(0, 'linkFields', { ...link, rev: g.board.rev - 1 }, 409)
  for (const kind of ['card', 'discussion']) {
    const special = await call(0, 'createRoom', {
      room: id(),
      mode: kind === 'card' ? 'card' : 'room',
      discussionOnly: kind === 'discussion',
      body: '仅题面',
      source: '测试',
      title: '限时',
      days: 1,
    })
    a.ok(!special.workshop)
    await call(0, 'frameProblem', { ...g.frame, rev: 1, room: special.id, topic: '' }, 403)
  }
  g.expire()
  await call(1, 'room', {}, 401)
  for (const i of [0, 1]) {
    g.accounts[i] = await call(i, 'login', {
      login: 'team' + i,
      password: g.password,
      device: '另一台设备',
    })
  }
  await call(1, 'room', {}, 403)
  await call(0, 'linkFields', link, 403)
})
test('换批注、改标签和撤权按引用失效，不影响另外两人的方向和独立任务', async (t) => {
  const g = await group(t)
  const { call, forms } = g
  const old = g.link(0, 1)
  await call(0, 'linkFields', old)
  await call(2, 'linkFields', g.link(2, 3))
  await call(0, 'openRoles', { accept: true })
  const otherPath = g.w.paths[1],
    tasks = g.board.tasks
  const replacement = id()
  await call(1, 'post', {
    id: replacement,
    row: 2,
    kind: 'limit',
    keep: false,
    text: '只查下午书市',
  })
  await call(1, 'offerSkill', {
    ...forms[1],
    note: replacement,
    skills: '插图，计时',
    meaning: '新定义',
  })
  a.deepEqual(g.w.paths, [otherPath])
  a.equal(g.w.roles[1].users.length, 0)
  a.equal(g.w.roles[0].users.length, 2)
  await call(0, 'linkFields', old, 409)
  await call(0, 'linkFields', g.link(0, 1))
  const current = g.w.people.find((p) => p.note === replacement)
  await call(1, 'withdrawSkill', { id: current.id })
  a.equal(g.w.options.length, 3)
  a.deepEqual(g.w.paths, [otherPath])
  a.ok(g.board.notes.some((n) => n.id === replacement))
  a.ok(!JSON.stringify(g.w).includes('新定义'))
  await call(0, 'retract', { id: forms[2].note })
  a.deepEqual(g.w.paths, [])
  a.equal(g.w.options.length, 1)
  a.deepEqual(g.board.tasks, tasks)
  a.deepEqual(g.w.roles[0].users, [])
})
test('重设问题需要重新授权，保留独立分工，接管后仅新发起人可以调整条件', async (t) => {
  const g = await group(t, 2)
  const { call, forms, frame } = g
  await call(0, 'linkFields', g.link(0, 1))
  await call(0, 'openRoles', { accept: true })
  const former = g.w.roles[0].task
  await call(0, 'claim', { id: former })
  await call(0, 'finish', { id: former })
  const { topic } = g.w
  const pending = await call(0, 'offerTransfer', { user: g.accounts[1].user })
  await call(1, 'acceptTransfer', { transfer: pending.offer.id })
  a.equal(g.w.paths.length, 1)
  await call(0, 'frameProblem', frame, 403)
  await call(1, 'frameProblem', { ...frame, question: '只看雨天入场', needs: '计时、路线图' })
  a.notEqual(g.w.topic, topic)
  a.deepEqual(g.w.people, [])
  a.deepEqual(g.w.paths, [])
  a.equal(g.w.roles[0].task, '')
  a.ok(g.board.tasks[0].done)
  a.equal(g.w.roles[1].task, '')
  await call(0, 'offerSkill', { ...forms[0], topic }, 409)
  await call(0, 'offerSkill', forms[0])
  await call(1, 'offerSkill', forms[1])
  await call(1, 'linkFields', g.link(0, 1))
  await call(1, 'openRoles', { accept: true })
  a.equal(g.board.tasks.length, 6)
  const current = g.board.tasks.find((task) => task.id === g.w.roles[0].task)
  a.notEqual(current.id, former)
  a.ok(!current.done && !current.user)
  a.equal(current.text, '跨科核对 · 第 2 轮 · 计时')
})
test('已署名合并批注可留在共同稿，退出、重新加入、移除和注销不会复用其授权', async (t) => {
  const g = await group(t)
  const { call, forms, accounts } = g
  await call(0, 'merge', { id: forms[1].note })
  await call(1, 'linkFields', g.link(0, 3))
  await call(3, 'linkFields', g.link(1, 2))
  await call(1, 'leave')
  await call(1, 'room', {}, 403)
  await call(0, 'room')
  a.equal(g.w.paths.length, 0)
  a.equal(g.w.people.length, 3)
  a.ok(g.board.notes.find((n) => n.id === forms[1].note).alumni)
  await g.join(1)
  await call(1, 'offerSkill', forms[1], 403)
  await call(0, 'kick', { user: accounts[2].user })
  await call(2, 'room', {}, 403)
  a.equal(g.w.people.length, 2)
  await call(3, 'erase', { password: g.password })
  await call(0, 'room')
  a.equal(g.w.people.length, 1)
  a.equal(g.w.options.length, 0)
  a.ok(!JSON.stringify(g.w).includes(inputs[3][0]))
})
