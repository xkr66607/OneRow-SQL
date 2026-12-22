import test from 'node:test'
import assert from 'node:assert/strict'
import index from '../../resources/degree-directory.json' with { type: 'json' }
import { degreeDirectory, lookupDirectory, chosenName } from '../src/degree-directory.ts'

const data = degreeDirectory.parse(index)
const schools = (q) => lookupDirectory(data, 'school', q)
const majors = (q, level = '') => lookupDirectory(data, 'major', q, level)
const codes = (arr) => arr.map((r) => r.code)
test('独立来源和层次合计与公开目录一致', () => {
  assert.deepEqual(
    data.groups.map((g) => [g.id, g.rows.length]),
    [
      ['schoolsGeneral', 2952],
      ['schoolsAdult', 244],
      ['bachelor', 883],
      ['grad', 184],
      ['vocational', 1150],
    ],
  )
  assert.equal(schools('').length, 3196)
  assert.equal(majors('').length, 2217)
  assert.equal(majors('', '职业本科').length, 339)
  assert.equal(majors('', '高职专科').length, 811)
  assert.equal(majors('', '研究生 · 一级学科').length, 117)
  assert.equal(majors('', '研究生 · 专业学位（仅硕士）').length, 31)
  assert.equal(majors('', '研究生 · 专业学位（硕博）').length, 36)
  assert.equal(lookupDirectory(data, 'school', '', '普通高校 · 本科').length, 1412)
  assert.equal(lookupDirectory(data, 'school', '', '普通高校 · 专科').length, 1540)
})
test('全称、全角标识码和简称有不同依据，候选不自动合并', () => {
  const hits = schools('北大')
  assert.ok(hits.length > 1)
  assert.ok(hits.slice(0, 6).some((item) => item.name === '北京大学'))
  assert.match(hits.find((x) => x.name === '北京大学').reason, /可能的简称/)
  assert.equal(chosenName(schools('４１１１０１０００１')[0]), '北京大学')
  assert.equal(schools('北京大学')[0].score, 0)
  assert.equal(schools('浮岚合成学院').length, 0)
  assert.equal(majors('4111010001').length, 0)
  assert.equal(majors('软工').find((x) => x.code === '080902').name, '软件工程')
})
test('同名专业按代码和层次分别保留，旧专业代码只提供候选', () => {
  assert.deepEqual(codes(majors('临床医学').filter((r) => r.name === '临床医学')), [
    '1002',
    '100201K',
    '1051',
    '520101K',
  ])
  assert.deepEqual(codes(majors('大数据与会计')), ['330302', '530302'])
  assert.equal(chosenName(majors('软件工程', '普通本科')[0]), '软件工程（080902 · 普通本科）')
  assert.equal(majors('软件工程', '研究生 · 一级学科')[0].code, '0835')
  const former = majors('０８３２０１tk')
  assert.equal(former[0].code, '140001TK')
  assert.equal(former[0].reason, '原专业代码相同')
})
test('原类别保留同码更名和多对多，不覆盖同名的现行学位', () => {
  const legacy = majors('0651').filter((x) => x.relation)
  assert.deepEqual(codes(legacy), ['0651', '1451'])
  assert.equal(legacy[0].relation, '原 0651 文物与博物馆 → 0651 博物馆')
  assert.equal(legacy[1].relation, '原 0651 文物与博物馆 → 1451 文物')
  assert.deepEqual(codes(majors('音乐与舞蹈学').filter((x) => x.relation)).sort(), [
    '1301',
    '1352',
    '1353',
  ])
  assert.equal(majors('图书情报与档案管理')[0].name, '信息资源管理')
  const related = majors('工商管理')
  assert.equal(related.find((x) => x.code === '1251').relation, '')
  assert.equal(
    related.find((x) => x.code === '1202').relation,
    '原 1202 工商管理 → 1202 工商管理学',
  )
  assert.equal(
    majors('0651', '普通本科').some((x) => x.relation),
    false,
  )
})
test('错误或不可信离线索引没有外链入口', () => {
  for (const alter of [
    (g) => g.rows.push(g.rows[0]),
    (g) => (g.link = 'https://www.moe.gov.cn.invalid/schools'),
    (g) => (g.rows[0][0] = '999'),
    (g) => (g.rows[0][1] = ''),
  ]) {
    const copy = structuredClone(index)
    alter(copy.groups[0])
    assert.equal(degreeDirectory.safeParse(copy).success, false)
  }
})
