import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { examNotice } from '../src/exam-evidence.ts'
import { classPlan, syllabusRows } from '../src/class-outline.ts'
import { findLessons, joined } from '../src/syllabus-search.ts'
import { emptyWorkbook, workbookSchema } from '../src/workbook.ts'
const index = JSON.parse(
  readFileSync(new URL('../../curriculum/directory.json', import.meta.url), 'utf8'),
)
const c = index.find((x) => x.id === 'calculus')
const latest = {
  at: 44,
  course: c.id,
  active: true,
  id: crypto.randomUUID(),
  cohort: '卓越三班',
  term: '秋',
  alias: '数学甲',
  school: '西校',
  major: '管理',
  chapters: [],
  source: '校内通知',
  notice: '',
  outlineVersion: c.version,
}
test('read the teaching plan conservatively, keep omissions and avoid counting combined classes twice', () => {
  const announcement =
    '发布于 2026.09.12\n第 1 周：1.8、5.2、补充讲义\n请勿把 5.7 当作考试范围\n第九讲：５．２，12.3\n时间：12:30'
  const outline = syllabusRows(announcement)
  assert.equal(outline.split('\n').length, 2)
  const plan = classPlan(c, { ...latest, outline })
  assert.deepEqual([...plan.sections], ['1.8', '5.2', '12.3'])
  assert.deepEqual(plan.chapters, ['1', '5', '12'])
  assert.deepEqual(plan.missing, ['补充讲义'])
  assert.equal(plan.total, 4)
  assert.equal(plan.meetings[1].sections[0], '5.2')
  assert.equal(plan.ready, true)
  assert.equal(c.chapters.flatMap((ch) => ch.lessons).length, 82)
})
test('single current class, quote or abstain, calendar and personal notes stay separate', () => {
  const n = {
    ...latest,
    source: '教务处 12 月 18 日',
    notice: '考试时间：2026年12月30日\n考试范围：1.8、5.2。',
  }
  const see = (row, today = '2026-12-22') => examNotice(c, row, today, '1.8、5.2、12.3')
  const ok = see(n)
  assert.equal(ok.headline, '本班通知列在下周')
  assert.equal(ok.window, '2026-12-28 至 2027-01-03')
  assert.equal(ok.evidence[1].line, 2)
  assert.deepEqual(ok.extra, ['12.3'])
  assert.deepEqual(ok.sections, ['1.8', '5.2'])
  assert.equal(see(n, '2026-12-27').headline, ok.headline)
  assert.equal(see(n, '2026-12-28').headline, '通知日期不在下周')
  for (const v of [
    { source: '' },
    { notice: '2026年12月30日发布。期末考试范围：5.2。' },
    { notice: '考试时间：2026-02-30\n考试范围：1.8。' },
    { notice: n.notice + '\n改为线上' },
    { notice: n.notice + '\n考试范围：12.3' },
    { notice: n.notice + '另有 5.2 不考' },
    { outlineVersion: 'old' },
    { notice: '第3讲：1.8、5.2。' },
    { notice: n.notice + '\n考试时间：2026-12-31' },
  ])
    assert.match(see({ ...n, ...v }).headline, /无法确认/)
  for (const v of [{ active: false }, { course: 'physics' }])
    assert.equal(see({ ...n, ...v }).evidence.length, 0)
  assert.equal(see({ ...n, notice: n.notice + '\n考试范围：5.3' }).extra.length, 0)
})
test('whole chapters, exact titles, ranges and reversed ranges stay distinct', () => {
  const plan = classPlan(c, {
    ...latest,
    chapters: ['1'],
    outline: '预习：第 1 章、1.8、5.1–5.3、5.3-5.1、幂级数',
  })
  assert.equal(plan.sections.size, 14)
  assert.equal(plan.sections.has('12.3'), true)
  assert.deepEqual(plan.missing, ['5.3-5.1'])
  const dup = classPlan(
    {
      ...c,
      chapters: [
        {
          id: '1',
          lessons: [
            { id: '1.1', title: '导论' },
            { id: '1.2', title: '导论' },
          ],
        },
      ],
    },
    { outline: '导论' },
  )
  assert.equal(dup.ready, false)
  assert.deepEqual(dup.missing, ['导论'])
})
test('a changed version, missing class or unconfirmed time never implies full class coverage', () => {
  for (const draft of [
    { ...latest, outline: '9.9.9' },
    { ...latest, outline: '5.2', outlineVersion: 'older' },
    { ...latest, chapters: ['x'] },
    { ...latest, outline: '12:30' },
  ]) {
    const p = classPlan(c, draft)
    assert.equal(p.ready, false)
    assert.equal(p.active, true)
  }
  assert.equal(classPlan(c, { chapters: ['1'] }).ready, true)
  assert.equal(classPlan(c).active, false)
})
test('two teaching groups share the catalogue, not their exam scopes, including after serialization', () => {
  const w = workbookSchema.parse({
    ...emptyWorkbook(),
    joins: [
      {
        ...latest,
        at: 20,
        id: crypto.randomUUID(),
        alias: '数学乙',
        term: '春',
        outline: '第一讲：1.8',
      },
      { ...latest, outline: '本周：12.3' },
    ],
  })
  assert.equal(w.joins[0].term, '春')
  assert.equal(w.joins[1].major, '管理')
  assert.deepEqual([...classPlan(c, joined(w, c.id)).sections], ['12.3'])
  assert.deepEqual([...classPlan(c, w.joins[0]).sections], ['1.8'])
  const a = findLessons(index, w, '数学甲幂级数')
  assert(a.some((x) => x.path === 'semester/calculus~12.3'))
  assert(findLessons(index, w, '数学乙').some((x) => x.path === 'semester/calculus'))
})
