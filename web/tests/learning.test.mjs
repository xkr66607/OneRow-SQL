import test from 'node:test'
import assert from 'node:assert/strict'
import {
  fresh,
  initial,
  reviewAnswer,
  needsReview,
  flaggedReply,
  begin,
  submit,
  withHelp,
  reflect,
  hint,
  previewCorrection,
  blank,
  day,
  addDays,
  due,
  dueOn,
  tasks,
  resume,
  stateSchema,
  sentences,
} from '../src/model.ts'
import { ratioFeedback, growth } from '../src/lab.ts'
import { pack, unpack, mergeArchive } from '../src/backup.ts'
import { matchingBases } from '../src/comparison.ts'
import { validateServer } from '../src/service.ts'
const today = '2026-12-17',
  next = addDays(today, 1)
const attempt = (e, value, aid = 'none', date = today, variation = false) =>
  submit(
    e,
    { ...withHelp(begin(e, variation), aid), response: value, why: 'reason' },
    new Date(date + 'T13:30:00').getTime(),
  )
function example() {
  const text = '实验组原有120只样本。'
  const entry = initial(blank(text, '120'), { kind: 'cloze', text, term: '120', favorite: true })
  return { ...entry, due: { ...entry.due, manual: next, star: addDays(next, 1) } }
}
test('calendar follows local day and year boundary', () => {
  assert.equal(addDays('2026-12-31', 1), '2027-01-01')
  assert.equal(addDays('2024-02-28', 1), '2024-02-29')
  assert.equal(day(new Date(2026, 11, 17, 0, 0)), today)
})
test('desktop and Android keep the previous item separate from deadlines', () => {
  const e = example(),
    a = initial('What did I miss?'),
    other = initial('A different question')
  const model = { ...fresh(), entries: [e, a, other], resume: a.id }
  assert.equal(resume(model).id, a.id)
  assert.deepEqual(
    dueOn(model.entries, next).map((x) => x.id),
    [e.id],
  )
  assert.equal(resume({ ...model, pinned: other.id }).id, other.id)
  assert.equal(resume({ ...model, entries: [{ ...e, draft: begin(e) }, a] }).id, e.id)
})
test('hint then reveal never becomes independent on resume', () => {
  const e = example()
  assert.equal(withHelp(withHelp(begin(e), 'read'), 'hint').help, 'read')
  assert.ok(hint(e).includes('字符'))
  assert.equal(hint(e).includes('120'), false)
  const submission = attempt(e, '120', 'hint')
  assert.equal(submission.due.aid, next)
  assert.equal(submission.attempts[0].verdict, 'pass')
  assert.equal(submission.attempts[0].help, 'hint')
})
test('blind second question has no answer and keeps independent self-assessment', () => {
  const e = attempt(example(), '120', 'read')
  const pair = {
    ...e,
    transfer: {
      prompt: 'Another situation?',
      focus: 'Different condition',
      key: 'not visible',
      source: 'me',
    },
  }
  const draft = begin(pair)
  assert.equal(draft.variation, true)
  assert.equal(draft.help, 'none')
  assert.equal(JSON.stringify(draft).includes('not visible'), false)
  const finished = attempt(pair, 'my explanation', 'none', next, true)
  assert.equal(finished.attempts[1].verdict, 'open')
  assert.equal(reflect(finished, 'pass').attempts[1].verdict, 'open')
  assert.equal(finished.attempts[0].help, 'read')
  assert.equal(finished.due.aid, '')
  assert.equal(finished.due.star, addDays(next, 1))
})
test('one error, three other reasons, one reminder; authors original survives correction', () => {
  const e = attempt(example(), '132', 'hint')
  assert.equal(tasks(e).length, 4)
  assert.equal(dueOn([e], next).length, 1)
  const fix = previewCorrection(e, '132', '教师更正')
  assert.equal(e.attempts[0].verdict, 'retry')
  assert.equal(fix.attempts[0].verdict, 'pass')
  assert.equal(fix.revisions[0].original, e.text)
  assert.equal(fix.due.wrong, '')
  for (const k of ['manual', 'star', 'aid']) assert.equal(fix.due[k], e.due[k])
  assert.ok(fix.favorite)
  assert.equal(fix.prompt.includes('132'), false)
})
test('later independent success is not erased, invalid reference pauses an obsolete result', () => {
  const e = attempt(example(), '120')
  const nextCase = attempt(
    { ...e, transfer: { prompt: 'another', focus: 'matter', key: 'Reference', source: 'me' } },
    'yes',
    'none',
    next,
    true,
  )
  const fixed = previewCorrection(nextCase, '132', 'correction')
  assert.ok(fixed.verify)
  assert.equal(due(fixed), '')
  assert.equal(fixed.transfer, null)
  assert.deepEqual(fixed.attempts[1], nextCase.attempts[1])
  assert.equal(fixed.attempts[1].help, 'none')
})
test('no mass replacement or accidentally hidden pending work', () => {
  const e = example()
  assert.throws(() => previewCorrection({ ...e, text: e.text + e.text }, '132', 'notice'))
  assert.throws(() => previewCorrection({ ...e, draft: begin(e) }, '132', 'notice'))
  assert.throws(() => previewCorrection(e, '132', ''))
  assert.equal(due({ ...e, archived: true }), '')
  const r = attempt(e, 'wrong')
  r.attempts[0].dispute = 'needs check'
  assert.equal(due(r), '')
})
test('answer collision distinguishes value, reason, unknown, changed case', () => {
  assert.equal(ratioFeedback(0, '10%', ''), 'probe')
  assert.equal(ratioFeedback(0, '0.1', '今年2月作分母'), 'clear')
  assert.equal(ratioFeedback(0, '10％', '去年3月120件'), 'reason')
  assert.equal(ratioFeedback(0, '10%', '12 ÷ 120'), 'probe')
  assert.equal(ratioFeedback(0, '32%', '上月'), 'wrong')
  assert.equal(ratioFeedback(0, '10%', '会变成32%', true), 'reason')
  assert.equal(ratioFeedback(1, '15%', '400为分母'), 'clear')
  assert.equal(growth(132, 100), '32%')
  assert.equal(growth(132, 120), '10%')
  assert.equal(growth(132, 0), '无定义')
})
test('transfer guard warns for equal monthly bases but not unlike units or unstructured notes', () => {
  const value =
    '去年 3 月销售额为 120 万元；今年 2 月销售额为 120 万元；今年 3 月销售额为 132 万元。请计算环比和同比。'
  assert.equal(matchingBases(value), true)
  assert.equal(matchingBases(value.replace('120', '100')), false)
  assert.equal(matchingBases(value.replace('万元', '元')), false)
  assert.equal(matchingBases(value.replace('环比', '季节')), false)
  assert.equal(matchingBases('两个数据都是120。', '环比'), false)
})
test('segments retain independent identifiers for repeated text', () => {
  assert.deepEqual(
    sentences('甲组120人。甲组120人。').map((x) => x.id),
    ['S1', 'S2'],
  )
  assert.equal(sentences('w'.repeat(680)).length, 3)
})
test('no provider key, insecure remote or URL path in client configuration', () => {
  const token = 'a'.repeat(40)
  assert.equal(validateServer({ url: 'http://127.0.0.1:8787', token }).token, token)
  for (const url of [
    'http://remote.invalid',
    'https://name:pass@site.test',
    'https://host.invalid/other',
    'file:///root',
    'https://site.test/?password',
  ]) {
    assert.throws(() => validateServer({ url, token }))
  }
  assert.throws(() => validateServer({ url: 'https://gateway.test', token: 'sk-' + token }))
})
test('backup round-trip including actual attachment, wrong password and modified tag rejected', async () => {
  const doc = example()
  doc.media = {
    id: crypto.randomUUID(),
    name: 'handout.pdf',
    page: 2,
    pages: 3,
    kind: 'pdf',
    at: 0,
    end: 0,
    angle: 0,
    rects: [{ x: 0.1, y: 0.2, w: 0.3, h: 0.05 }],
  }
  const original = { ...fresh(), entries: [doc] }
  const blob = new Blob(['%PDF synthetic fixture'], { type: 'application/pdf' })
  const saved = await pack(original, 'strong-demo-password', async (id) => {
    assert.equal(id, doc.media.id)
    return blob
  })
  await assert.rejects(unpack(saved, 'wrong-password'))
  const bytes = new Uint8Array(await saved.arrayBuffer())
  bytes[bytes.length - 1] ^= 4
  await assert.rejects(unpack(new Blob([bytes]), 'strong-demo-password'))
  const result = await unpack(saved, 'strong-demo-password')
  assert.deepEqual(result.library, stateSchema.parse(original))
  assert.equal(await result.blobs.get(doc.media.id).text(), await blob.text())
  assert.equal(mergeArchive(original, result).added, 0)
  const next = mergeArchive({ ...original, entries: [{ ...doc, note: 'edited' }] }, result)
  assert.equal(next.conflicts, 1)
  assert.equal(next.next.entries.length, 2)
  assert.equal(next.next.entries[0].note, 'edited')
  assert.equal(next.next.entries[1].archived, true)
  assert.equal(mergeArchive(next.next, result).added, 0)
  assert.equal(dueOn(next.next.entries, '2031-01-01').length, 1)
  assert.notEqual(next.next.entries[0].media.id, next.next.entries[1].media.id)
})

test('an AI objection is attached to one quote and leaves assessments and dates untouched', () => {
  const e = initial('为什么', {
    chat: [1, 2].map((at) => ({
      at,
      question: '问题',
      answer: '解释待核对',
      provider: 'offline test',
      source: 'S1 原句',
    })),
  })
  e.due.manual = '2031-06-01'
  const marked = reviewAnswer(e, 2, true, '缺少因果证据')
  assert.equal(needsReview(marked), true)
  assert.equal(flaggedReply(marked), true)
  assert.equal(marked.chat[0].pending, undefined)
  assert.equal(marked.chat[1].comment, '缺少因果证据')
  assert.equal(marked.chat[1].source, 'S1 原句')
  assert.equal(due(marked), due(e))
  assert.deepEqual(marked.attempts, e.attempts)
  const locked = { ...marked, local: true }
  assert.equal(needsReview(locked), false)
  assert.throws(() => reviewAnswer(locked, 2, false, ''), /受限/)
  assert.equal(needsReview({ ...marked, archived: true }), false)
  assert.equal(needsReview(reviewAnswer(marked, 2, false, '已复核原文')), false)
})
