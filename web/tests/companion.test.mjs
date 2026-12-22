import test from 'node:test'
import assert from 'node:assert/strict'
import { initial, fresh } from '../src/model.ts'
import {
  emptyMemory,
  saveReminder,
  pruneMemory,
  reminders,
  withStyle,
  suggestedStyle,
} from '../src/companion.ts'
const source = initial('电势差', { text: '参考点很重要', course: '物理' })
const target = initial('重力势能', { course: '物理' })
const note = '用生活类比，不透露项目代号橙树'
const m = saveReminder({ ...emptyMemory(), enabled: true }, source, note, 'analogy')
const base = { ...fresh(), entries: [source, target] }

test('only share the public style, keep the reminder on device', () => {
  assert.equal(suggestedStyle(note), 'analogy')
  const other = { ...target, course: '高等数学' }
  assert.equal(reminders(m, base, target).length, 1)
  assert.equal(reminders(m, base, other).length, 0)
  assert.equal(reminders(m, base, { ...other, courseLinks: ['物理'] }).length, 1)
  assert.equal(reminders({ ...m, enabled: false }, base, target).length, 0)
  assert.equal(reminders(m, base, { ...target, local: true }).length, 0)
  assert.doesNotMatch(JSON.stringify(base), /橙树/)
  const prompt = withStyle(target.prompt, m.rows[0])
  assert.match(prompt, /类比/)
  assert.doesNotMatch(prompt, /橙树|电势差/)
  assert.equal(withStyle(target.prompt), target.prompt)
  assert.throws(() => saveReminder(emptyMemory(), source, note, 'steps'))
  assert.throws(() => saveReminder(m, { ...source, local: true }, note, 'steps'))
})
test('correction and invalidation follow the selected original', () => {
  const changed = saveReminder(
    m,
    source,
    '改成比较两个条件',
    'contrast',
    true,
    m.rows[0].saved - 10,
  )
  assert.equal(changed.rows.length, 1)
  assert.ok(changed.rows[0].saved > m.rows[0].saved)
  assert.equal(reminders(changed, base, { ...target, course: '数学' }).length, 1)
  assert.doesNotMatch(JSON.stringify(changed), /橙树/)
  for (const edit of [
    { local: true },
    { verify: true },
    { text: '改正' },
    { course: '法语' },
    { note: '改了' },
    { courseLinks: ['数学'] },
    { prompt: '换题' },
    { upstream: ['missing'] },
    { version: 2 },
    { sourceRevision: 3 },
    { archived: true },
  ]) {
    const after = { ...base, entries: [{ ...source, ...edit }, target] }
    assert.deepEqual(pruneMemory(changed, base, after).rows, [])
  }
  assert.deepEqual(pruneMemory(m, base, { ...base, entries: [target] }).rows, [])
  assert.equal(
    pruneMemory(m, base, { ...base, entries: [target, { ...source, favorite: true }] }),
    m,
  )
})
