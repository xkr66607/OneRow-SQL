import test from 'node:test'
import assert from 'node:assert/strict'
import demo from './inquiry-example.json' with { type: 'json' }
import { initial } from '../src/model.ts'
import { discussionOffer } from '../src/discussion.ts'
import { ideaLines, appendIdea } from '../src/idea.ts'
import { newIdea, newManuscript, uid, experiment, dossierSchema, section } from '../src/dossier.ts'
import { createProject, anchor, draft, projectsSchema, emptyProjects } from '../src/studio.ts'
import {
  link,
  citation,
  paperReview,
  preview,
  documentText,
  publishVersion,
  restoreVersion,
  diffDraft,
  chooseEdit,
  suggestions,
  withoutSource,
} from '../src/evidence.ts'
import { inspect, runProblem } from '../src/series.ts'
import { researchLinks, paperCredit } from '../src/paper-credit.ts'
import { toFile, importWorks, blankGrowth, portfolio } from '../src/trail.ts'
import { slides } from '../src/slides.ts'
import { recordReply, replyFor, resumeReply, defenseRoles } from '../src/defense.ts'
function example() {
  const entries = demo.sources.map((s) => ({
    ...initial(),
    id: uid(),
    prompt: s.title,
    text: s.body,
    local: false,
    version: 1,
    sourceRevision: 1,
  }))
  const p = createProject('research', demo.goal)
  p.rounds = demo.sources.map((s, i) => {
    const r = { ...draft(), ref: anchor(entries[i]), family: s.family }
    return {
      ...r,
      citation: { ...citation(r), sample: s.n, year: s.year, conditions: s.conditions },
    }
  })
  const d = newManuscript(demo.goal)
  d.draft.author = '林同学'
  const para = d.draft.paragraphs[0]
  para.links = p.rounds.map((r, i) => link(r, demo.sources[i].role))
  para.text = '早晚观察结果不一致。'
  para.reason = '预约与非预约区待分开判断'
  const run = {
    ...experiment(),
    unit: '分钟',
    name: '计时',
    condition: '北门',
    raw: demo.data,
    omitted: demo.omit,
    why: '重复记录和设备失灵',
  }
  d.runs.push(run)
  para.run = run.id
  p.dossier = d
  return { entries, p, d, para, run }
}
test('idea intake is editable, append-only, bounded and does not infer an author or decision', () => {
  const v = { ...newIdea('本人'), angle: '原方向', reason: '原判断' }
  const rows = ideaLines('我想做入口提示。会缩短等候。反例是临时封闭。比较两个入口。')
  assert.deepEqual(
    rows.map((x) => x.slot),
    ['候选方向', '差异假设', '可能的反例', '最小验证'],
  )
  rows[3].slot = '暂不采用'
  const result = appendIdea(v, rows)
  assert.deepEqual(result, {
    angle: '原方向 我想做入口提示。',
    difference: '会缩短等候。',
    counter: '反例是临时封闭。',
  })
  assert.equal(v.angle, '原方向')
  assert.equal(appendIdea(v, []), undefined)
  assert.equal(appendIdea(v, [rows[3]]), undefined)
  assert.equal(appendIdea(v, ideaLines('。'.repeat(9))), undefined)
  assert.equal(appendIdea({ ...v, angle: '字'.repeat(180) }, rows), undefined)
  assert.deepEqual(ideaLines('字'.repeat(421)), [])
})
test('only explicitly selected fields in the latest retained decision can be discussed', () => {
  const { entries, p, d, para } = example()
  const x = {
    ...newIdea('内部作者'),
    status: '选为课题',
    angle: '入口提示',
    difference: '内部假设',
    counter: '内部反例',
    measure: '两组\n比较',
    reason: '内部决定',
    links: para.links,
  }
  const lib = { entries, projects: { list: [p] } }
  const ref = { project: p.id, para: x.id, edition: 1, at: x.at, ideaFields: 9 }
  d.ideas = [x]
  const selected = discussionOffer(lib, ref)
  assert.equal(selected.body, '候选方向　入口提示 / 最小验证　两组 比较')
  assert.equal(selected.body.includes('内部'), false)
  for (const ideaFields of [0, 16, -1, 2.5, undefined])
    assert.equal(discussionOffer(lib, { ...ref, ideaFields }), undefined)
  assert.equal(discussionOffer(lib, { ...ref, at: x.at + 1 }), undefined)
  assert.equal(discussionOffer({ ...lib, entries: entries.slice(0, -1) }, ref, false), undefined)
  p.needsCheck = true
  assert.equal(discussionOffer(lib, ref), undefined)
  p.needsCheck = false
  for (const patch of [{ status: '待验证' }, { counter: '' }, { reason: '' }]) {
    d.ideas = [{ ...x, ...patch }]
    assert.equal(discussionOffer(lib, ref), undefined)
  }
  d.ideas = [x, { ...x, id: uid(), status: '暂时淘汰' }]
  assert.equal(discussionOffer(lib, ref, false), undefined)
  d.ideas[1].status = '选为课题'
  assert.equal(discussionOffer(lib, ref, false), undefined)
  d.ideas[1].origin = uid()
  assert.deepEqual(discussionOffer(lib, ref), selected)
})
test('pending defense replies remain separate and cannot quietly move to a changed prompt', () => {
  const { entries, p, d, para } = example()
  const [one, two] = defenseRoles
  const value = '只在本人练习输入的内容'
  d.practice = recordReply(d, para, one, { reply: value })
  d.practice = recordReply(d, para, one, { consulted: true })
  assert.equal(d.practice.length, 1)
  assert.equal(resumeReply(d)?.reply, value)
  assert.equal(replyFor(d, para, two), undefined)
  assert.equal(replyFor(d, { ...para, id: uid() }, one), undefined)
  assert.equal(replyFor(d, { ...para, heading: '新标题' }, one), undefined)
  assert.throws(() => recordReply(d, { ...para, heading: '新标题' }, one, {}, true))
  assert.throws(() => recordReply(d, para, two, { reply: ' ' }, true))
  d.practice = recordReply(d, para, one, { consulted: false }, true)
  assert.equal(d.practice.length, 1)
  assert.equal(d.practice[0].consulted, true)
  assert.equal(resumeReply(d), undefined)
  assert.equal(JSON.stringify(preview(p, entries, d)).includes(value), false)
  delete d.practice[0].consulted
  delete d.practice[0].pending
  assert.equal(dossierSchema.parse(d).practice[0].consulted, undefined)
})
test('only disclosed sample sizes, source dependence, opposing results, original language and rows excluded', () => {
  const { entries, p, d, para } = example()
  const result = paperReview(p, entries, d)
  assert.equal(result.byPart[0].evidence, 2)
  assert.equal(result.byPart[0].opposite, true)
  const txt = documentText(preview(p, entries, d))
  for (const word of ['样本 100', '样本 未披露', '有同源引用', '[3] 反例', 'n=4', '中位数 2.5'])
    assert.ok(txt.includes(word), word)
  for (const word of ['样本 0', 'S05', '图书馆通知', '本周观察了100名学生'])
    assert.equal(txt.includes(word), false)
  para.reason = ''
  assert.throws(() => preview(p, entries, d))
})
test('a portfolio records only a stated role and live paragraph version', () => {
  const { entries, p, d } = example()
  const independent = {
    ...section('独立段'),
    text: '私稿不随档案走',
    links: [link(p.rounds[0], '支持')],
  }
  d.draft.paragraphs.push(independent)
  assert.equal(researchLinks(p, entries).length, 0)
  p.dossier = publishVersion(d, '第一版')
  const refs = researchLinks(p, entries)
  assert.equal(refs.length, 2)
  assert.throws(() => paperCredit(refs[0], '任意采访原件', '同伴协作', '2026 秋季'))
  assert.throws(() => paperCredit(refs[1], '整理实测数据', '独立完成', '2026 秋季'))
  const records = refs.map((x) => paperCredit(x, '梳理引用关系', '同伴协作', '2026 秋季'))
  const file = toFile(records, refs)
  for (const secret of ['林同学', '私稿', '预约', '北门', entries[0].id, p.id, independent.id]) {
    assert.ok(!JSON.stringify(file).includes(secret), secret)
  }
  const g = importWorks(blankGrowth(), file)
  assert.equal(g.added, 2)
  assert.equal(importWorks(g.next, file).duplicates, 2)
  assert.throws(() => toFile(g.next.works, refs))
  const changed = structuredClone(p.dossier.draft)
  changed.paragraphs[0].text = '复核后仍未确认'
  p.dossier = publishVersion(p.dossier, '只改首段', changed)
  const updated = researchLinks(p, entries)
  assert.throws(() => toFile(records, updated))
  assert.equal(toFile([records[1]], updated).works.length, 1)
  const restricted = researchLinks(p, [...entries.slice(0, 2), { ...entries[2], local: true }])
  assert.equal(restricted.length, 1)
  assert.equal(toFile([records[1]], restricted).works.length, 1)
  assert.equal(researchLinks({ ...p, archived: true }, entries).length, 0)
})

test('withdrawing an ancestor retires the invite, derived source label and all its downstream outputs', () => {
  const { entries, p, d, para } = example()
  const owner = initial('原始访谈题名', { text: '撤回的原话。' })
  entries[2] = { ...entries[2], prompt: '访谈副本题名', upstream: [owner.id] }
  entries.push(owner)
  para.speak = '仅属首段的备注'
  const only = { ...section('无关段落'), text: '独立作品', links: [link(p.rounds[0], '支持')] }
  d.draft.paragraphs.push(only)
  const approved = publishVersion(d, '确认两段')
  p.dossier = approved
  const lib = { entries, projects: { list: [p] } }
  const ref = { project: p.id, para: para.id, edition: 1, at: approved.versions[0].at }
  assert.ok(discussionOffer(lib, ref))
  const work = researchLinks(p, entries).map((x) =>
    paperCredit(x, '梳理引用关系', '独立完成', '2026 秋季'),
  )
  assert.equal(work.length, 2)
  owner.local = true
  assert.equal(discussionOffer(lib, ref, false), undefined)
  assert.throws(() => preview(p, entries, approved))
  const proof = preview(p, entries, approved, [only.id])
  const refs = researchLinks(p, entries)
  assert.throws(() => toFile(work, refs))
  const file = toFile([work[1]], refs)
  const body = [
    documentText(proof),
    slides(proof),
    portfolio(file),
    portfolio(file, true),
    JSON.stringify(file),
  ].join('')
  assert.match(body, /独立作品/)
  for (const secret of [
    '原始访谈题名',
    '访谈副本题名',
    '撤回的原话',
    '仅属首段的备注',
    owner.id,
    entries[2].id,
    para.text,
  ])
    assert.equal(body.includes(secret), false)
})
test('stress test removes upstream as a group without touching sources, counters or ratings', () => {
  const { entries, p, d, para } = example()
  para.run = ''
  const before = JSON.stringify(p)
  assert.equal(withoutSource(p, d, entries, p.rounds[1].id)[0].status, '没有其他支持依据')
  assert.equal(withoutSource(p, d, entries, p.rounds[2].id)[0].lost, true)
  assert.equal(before, JSON.stringify(p))
})
test('invalidating any reference stops old revisions and downstream statistics, not independent paragraphs', () => {
  const { entries, p, d, para, run } = example()
  run.links = [para.links.pop()]
  d.draft.paragraphs.push({ ...section('计划'), text: '再去一次' })
  const dated = publishVersion(d, '首稿')
  for (const field of [
    { sourceRevision: 2 },
    { version: 3 },
    { archived: true },
    { verify: true },
    { local: true },
  ]) {
    const list = [...entries.slice(0, 2), { ...entries[2], ...field }]
    const result = paperReview(p, list, dated)
    assert.deepEqual(
      result.blocked.map((s) => s.number),
      [1],
    )
    assert.throws(() => preview(p, list, restoreVersion(dated, 0)))
  }
  p.rounds[2].edition = uid()
  assert.equal(paperReview(p, entries, d).allow, false)
  p.rounds[2].ref.detached = true
  assert.equal(paperReview(p, entries, d).allow, false)
})
test('raw observations stay immutable, zero kept, no implicit de-duplication, no NaN or formula evaluation', () => {
  const raw = demo.data,
    s = inspect(raw, demo.omit)
  assert.deepEqual(
    [s.before.n, s.before.median, s.after.n, s.after.median, s.after.mean],
    [6, 3, 4, 2.5, 2.25],
  )
  assert.deepEqual([s.missing, s.invalid, s.duplicates, s.suspects], [1, 1, 1, 1])
  assert.equal(s.rows.at(-1).value, 0)
  assert.equal(s.rows.map((r) => r.raw).join('\n'), raw)
  assert.deepEqual(inspect('a,NaN\nb,未披露\nc,=1+2').before, { n: 0, mean: null, median: null })
  assert.equal(inspect('a,0.5\r\nb\t-0.5').after.mean, 0)
  assert.throws(() => inspect('a,1\n'.repeat(1002)))
  const { run } = example()
  assert.match(runProblem({ ...run, why: '' }), /排除/)
  assert.match(runProblem({ ...run, omitted: [], raw: 'a,' }), /失败/)
})
test('one declined and one accepted edit, draft retained on restore, retired evidence cannot be read through version history', () => {
  const { d, p, entries } = example()
  let [a] = d.draft.paragraphs
  a.text = '证明了早晚不同。'
  let b = { ...section('解释'), text: '这份的的报告要复核。' }
  d.draft.paragraphs.push(b)
  const v = publishVersion(d, '第一版')
  const edit = {
    ...v,
    draft: {
      ...v.draft,
      paragraphs: [chooseEdit(a, '证明了', false), chooseEdit(b, '的的', true)],
    },
  }
  assert.equal(suggestions(edit.draft.paragraphs[0]).length, 0)
  assert.deepEqual(
    diffDraft(v.draft, edit.draft).map((x) => x.label),
    ['解释 · 正文'],
  )
  const txt = documentText(preview(p, entries, edit))
  assert.match(txt, /证明了早晚不同/)
  assert.match(txt, /这份的报告/)
  const restored = restoreVersion(edit, 0)
  assert.deepEqual(
    restored.versions.map((x) => x.reason),
    ['第一版', '恢复前的草稿', '恢复第 1 版'],
  )
  assert.equal(restored.draft.paragraphs[1].text, b.text)
  assert.deepEqual(dossierSchema.parse(restored), restored)
  projectsSchema.parse({ ...emptyProjects(), list: [{ ...p, dossier: restored }] })
})
test('title and speech cannot inject scripts, remote images, or markup into local slides', () => {
  const { p, d, entries, para } = example()
  d.draft.title = '</title><script>alert(1)</script>'
  para.speak = '<img src="https://example.org/">'
  const page = slides(preview(p, entries, d))
  assert.doesNotMatch(page, /<script|<img/i)
  assert.match(page, /&lt;img/)
  assert.match(page, /default-src/)
  assert.ok(!page.includes('S04'))
})
