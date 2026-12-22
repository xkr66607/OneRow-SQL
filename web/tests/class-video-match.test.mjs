import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { videoMatches } from '../src/class-video-match.ts'

const catalog = JSON.parse(
  readFileSync(new URL('../../curriculum/directory.json', import.meta.url)),
)
const ids = (course, source) =>
  videoMatches(catalog, course, source).map((x) => x.course + '/' + x.lesson)

test('only confirmed wording can bridge a camera mark to a course', () => {
  assert.deepEqual(ids('高数 · 换元', ''), [])
  assert.deepEqual(ids('高数 · 换元', '先令 t = x²。'), [])
  assert.deepEqual(ids('高数 · 换元', '先令 t = x²，再由微分换元。'), [
    'calculus/4.2',
    'calculus/5.3',
  ])
  assert.deepEqual(ids('高数', '这一步使用换元。'), ['calculus/4.2', 'calculus/5.3'])
  assert.equal(ids('高数', '定积分用换元。')[0], 'calculus/5.3')
  assert.deepEqual(ids('高等数学（上）', '求不定积分。'), ['calculus/4.1'])
})
test('full lesson names and declared course aliases scope the match', () => {
  assert.equal(ids('线代', '矩阵的秩与线性方程组')[0], 'linear-algebra/3.2')
  assert.deepEqual(ids('操作系统', '进程通信与线程'), ['os/3.4'])
  assert.deepEqual(ids('概率论', '条件概率。'), ['probability/1.5'])
  assert.deepEqual(ids('工程制图', '三视图的方向'), ['drawing/3.1'])
  assert.deepEqual(ids('经济学原理', '需要比较机会成本。'), ['economics/1.3'])
  assert.deepEqual(ids('数据结构', '把这条链表的指针反转。'), ['structures/2.1'])
  assert.deepEqual(ids('课堂录像', '应用逆矩阵'), ['linear-algebra/2.3'])
  assert.deepEqual(ids('线代', '求不定积分'), [])
})
test('decline ambiguous, negated, unsupported or disputed terms', () => {
  for (const words of [
    '不考换元，今天不涉及定积分。',
    '不要换元',
    '换元有误',
    '这一步显然。',
    '思考方法与问题',
  ]) {
    assert.deepEqual(ids('高数', words), [], words)
  }
  assert.deepEqual(ids('课堂录像', '换元'), [])
  assert.deepEqual(videoMatches([], '高数', '换元'), [])
})
test('only offer at most two title hits for the same cue and never return any student notes', () => {
  const picks = videoMatches(catalog, '课堂录像', '条件概率。标记来自私有资料，号码 ABC12。')
  assert.equal(picks.length, 2)
  assert.equal(picks[0].course, 'probability')
  assert.ok(picks.every((x) => x.term === '条件概率'))
  assert.equal(JSON.stringify(picks).includes('ABC12'), false)
})
