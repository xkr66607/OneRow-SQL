import { test } from 'node:test'
import { strict as a } from 'node:assert'
import { randomUUID as uid } from 'node:crypto'
import { entryList, board, preview } from '../src/studio-client.ts'
import { nearbyDraft, questionCandidate, questionIssue, groupedCode } from '../src/nearby.ts'

test('仅上传题面并过滤派生或受限原件', () => {
  const q = {
    id: uid(),
    kind: 'note',
    prompt: '一周的总到货量能否代表每天的等待时间？',
    term: '单位不一致',
    text: '原始资料',
    note: '私人备忘',
  }
  a.ok(questionCandidate(q))
  for (const key of [
    'local',
    'archived',
    'verify',
    'media',
    'lecture',
    'permit',
    'privateRecall',
    'film',
    'ink',
    'transfer',
    'restoredFrom',
  ]) {
    a.ok(!questionCandidate({ ...q, [key]: true }))
  }
  a.ok(!questionCandidate({ ...q, upstream: [uid()] }))
  const room = uid()
  a.deepEqual(nearbyDraft(room, '运营管理', q.prompt), {
    room,
    body: q.prompt,
    label: '运营管理',
    accept: true,
  })
  a.equal(groupedCode('ABCDEFGH1234'), 'ABCD EFGH 1234')
})
test('常见泄题标记或多题阻止预览，不冒称自动查出所有答案', () => {
  for (const value of [
    '答案：甲',
    '【提示】系数',
    'SOLUTION: a',
    '第1题 甲\n第2题 乙',
    '问题1：甲\n问题2：乙',
  ])
    a.throws(() => nearbyDraft(uid(), '统计', value))
  a.ok(questionIssue('答案：甲', '求平均数'))
  a.equal(questionIssue('统计', '原式的答案是什么？'), '')
})
test('单题仅读，预览与核对码不能被扩大为整室邀请', () => {
  const scope = {
    invite: uid(),
    host: uid(),
    alias: '同名',
    title: '物理',
    mode: 'card',
    count: 1,
    access: 'read',
    expires: 1,
    nearby: true,
  }
  a.ok(preview.safeParse(scope).success)
  for (const v of [
    { mode: 'room' },
    { access: 'edit' },
    { count: 2 },
    { copy: uid(), pending: true },
  ])
    a.ok(!preview.safeParse({ ...scope, ...v }).success)
  const item = {
    id: uid(),
    rev: 2,
    source: '当面单题',
    title: '物理',
    mode: 'card',
    access: 'read',
    expires: 1,
    nearby: true,
    lines: ['一道题'],
    notes: [],
    tasks: [],
    members: [],
    invites: [],
  }
  a.ok(board.safeParse(item).success)
  a.ok(!board.safeParse({ ...item, lines: ['一', '二'] }).success)
  a.ok(!board.safeParse({ ...item, access: 'edit' }).success)
  const mark = {
    id: uid(),
    access: 'read',
    user: uid(),
    alias: '同名',
    title: '物理',
    expires: 1,
    mark: '163479',
  }
  a.ok(entryList.safeParse({ rooms: [], waiting: [mark] }).success)
  a.ok(!entryList.safeParse({ rooms: [], waiting: [{ ...mark, mark: '00' }] }).success)
})
