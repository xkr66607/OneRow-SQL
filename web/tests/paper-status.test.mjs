import test from 'node:test'
import { lookupPaper } from '../src/paper-status-io.ts'
import assert from 'node:assert/strict'
import {
  paperFacts,
  crossrefUrl,
  doiName,
  changeLabel,
  receivedPaper,
  blankTrack,
  statusDay,
  duePaper,
  differing,
  choosePaper,
  statusRisks,
  signal,
  failedPaper,
  activeTrack,
  trackKey,
} from '../src/paper-status.ts'

const doi = '10.5555/focus.2',
  notice = '10.5555/update.2'
const base = blankTrack(doi, 'row', 'revision')
const today = Date.parse('2027-03-05T00:00:00Z')
const flag = {
  DOI: notice,
  type: 'retraction',
  source: 'retraction-watch',
  updated: { 'date-parts': [[2025, 1, 3]] },
}
const content = (delta = {}) =>
  JSON.stringify({
    status: 'ok',
    'message-type': 'work',
    message: {
      DOI: doi,
      indexed: { 'date-time': '2025-01-05T00:00:00Z' },
      title: ['公开文献'],
      author: [{ family: 'NEVER_KEEP_AUTHOR' }],
      abstract: 'NEVER_KEEP_BODY',
      ...delta,
    },
  })
const facts = (delta) => paperFacts(content(delta), doi)
test('限定一条 DOI，拒绝其他网址、路径跳转、参数和非标准后缀', () => {
  assert.equal(
    doiName('  https://doi.org/10.1016/S0140-6736(97)11096-0 '),
    '10.1016/s0140-6736(97)11096-0',
  )
  assert.equal(crossrefUrl('DOI: 10.5555/FOCUS.2'), 'https://api.crossref.org/works/' + doi)
  for (const bad of [
    '10.5555/../foo',
    '10.5555/x/./a',
    '10.5555/a//b',
    '10.5555/data%2Fbody',
    '10.5555/text#link',
    'https://doi.org.invalid/10.5555/X',
    '10.5555/text?private=yes',
    '10.5555/文献',
    '10.5555/abc\nde',
    doi + ' ' + notice,
  ]) {
    assert.equal(doiName(bad), '')
    assert.throws(() => crossrefUrl(bad))
  }
})
test('反向关系不会把撤稿通知本身标为被撤稿，空关系也不是无变化', () => {
  const rx = facts({ 'updated-by': [flag, flag] })
  assert.equal(rx.changes.length, 1)
  assert.equal(rx.changes[0].date, '2025-01-03')
  assert.ok(signal(rx))
  const tx = facts({ 'update-to': [flag] })
  assert.ok(!signal(tx))
  assert.match(changeLabel(tx), /本篇是更新通知/)
  assert.match(changeLabel(facts()), /状态仍未知/)
  assert.ok(!JSON.stringify(rx).includes('NEVER_KEEP'))
})
test('错标识、错误类型、无效日期、超量与非作品响应均不覆盖旧版', () => {
  for (const patch of [
    { DOI: notice },
    { 'updated-by': null },
    { 'updated-by': [{}] },
    { 'updated-by': new Array(33).fill(flag) },
    { 'update-to': [{ ...flag, updated: { 'date-parts': [[2021, 2, 29]] } }] },
    { indexed: { 'date-time': '2023-02-31T02:11:00Z' } },
  ]) {
    assert.throws(() => facts(patch))
  }
  for (const text of [
    '{}',
    '[]',
    '1',
    content().replace('"work"', '"work-list"'),
    ' '.repeat(1048577),
  ])
    assert.throws(() => paperFacts(text, doi))
})
test('同一状态重复核验只刷新尝试与成功时间，人工基准不会被网络改写', () => {
  const f = facts({ 'updated-by': [flag] })
  const first = receivedPaper(base, f, 'api', today)
  const accepted = choosePaper(first, today, today + 1)
  const again = receivedPaper(accepted, f, 'api', today + statusDay)
  assert.equal(again.success, today + statusDay)
  assert.equal(again.copies.length, 1)
  assert.equal(again.chosen, today)
  assert.throws(() => choosePaper(first, 55, today))
})
test('迟到、同时间冲突及回退不消除已有风险', () => {
  const a = receivedPaper(base, facts({ 'updated-by': [flag] }), 'api', today)
  const b = receivedPaper(choosePaper(a, today, today + 2), facts(), 'api', today + 4)
  assert.equal(differing(a.copies[0], b.copies[0]).gone.length, 1)
  assert.match(statusRisks(b, today + 5).join(' '), /同一索引时间/)
  const c = receivedPaper(
    b,
    facts({ indexed: { 'date-time': '2024-10-08T00:00:00Z' } }),
    'file',
    today + 6,
  )
  assert.equal(c.success, b.success)
  assert.equal(c.copies[0].older, true)
  const rollback = choosePaper(c, b.copies[0].received, today + 7)
  assert.equal(rollback.copies.length, 3)
  assert.match(statusRisks(rollback, today + 7).join(' '), /历史含撤稿/)
  assert.equal(rollback.chosen, today + 4)
})
test('本人明确订阅且到期才可前台复核。失败保留快照，退订或依据变动后失效', () => {
  const a = receivedPaper(base, facts(), 'api', today)
  assert.equal(duePaper(a, today + statusDay), false)
  const sub = { ...a, daily: true }
  assert.equal(duePaper(sub, today + statusDay - 1), false)
  assert.equal(duePaper(sub, today + statusDay), true)
  const err = failedPaper(sub, '断网', today + statusDay)
  assert.equal(err.success, today)
  assert.deepEqual(err.copies, a.copies)
  assert.match(statusRisks(err, today + 2 * statusDay).join(' '), /可能过期/)
  assert.ok(activeTrack(a, [base]))
  assert.ok(!activeTrack(a, [{ ...base, edition: 'updated' }]))
  assert.notEqual(trackKey(a), trackKey({ ...a, row: 'other' }))
})
test('只关联同一 DOI 的记录，来源交叉冲突时提示人工核对', () => {
  const both = facts({ 'updated-by': [flag], 'update-to': [flag] })
  const v = receivedPaper(base, both, 'file', today)
  assert.match(statusRisks(v, today).join(' '), /两个方向/)
  assert.throws(() => receivedPaper(base, { ...both, doi: notice }, 'api', today))
})

test('固定站点且不携带凭证，拒绝重定向、非 JSON、过长及流式超限响应', async (t) => {
  const encode = (s) => new TextEncoder().encode(s)
  let body = encode(content())
  let redirect = false
  let length
  let type = 'application/json'
  let url = crossrefUrl(doi)
  let status = 200
  t.mock.method(globalThis, 'fetch', async (request, config) => {
    assert.equal(request, crossrefUrl(doi))
    assert.equal(config.redirect, 'error')
    assert.equal(config.credentials, 'omit')
    assert.equal(config.referrerPolicy, 'no-referrer')
    assert.equal(config.cache, 'no-store')
    assert.equal(config.body, undefined)
    assert.deepEqual(config.headers, { Accept: 'application/json' })
    const headers = new Headers({ 'content-type': type })
    if (length) headers.set('content-length', String(length))
    return {
      url,
      status,
      headers,
      redirected: redirect,
      body: new ReadableStream({
        start(c) {
          c.enqueue(body)
          c.close()
        },
      }),
    }
  })
  const read = () => lookupPaper(doi, new AbortController().signal)
  assert.equal((await read()).doi, doi)
  redirect = true
  await assert.rejects(read())
  redirect = false
  url = 'https://example.org/works/' + doi
  await assert.rejects(read())
  url = crossrefUrl(doi)
  type = 'text/html'
  await assert.rejects(read())
  type = 'application/json;charset=UTF-8'
  status = 404
  await assert.rejects(read(), /未找到/)
  status = 429
  await assert.rejects(read(), /限流/)
  status = 200
  length = 1048577
  await assert.rejects(read(), /1 MiB/)
  length = undefined
  body = new Uint8Array(1048577)
  await assert.rejects(read(), /1 MiB/)
})

test('出站请求取消与截止时间均中断读取，不自动补发', async (t) => {
  let calls = 0
  let deadline
  t.mock.method(globalThis, 'setTimeout', (fn, ms) => {
    assert.equal(ms, 12000)
    deadline = fn
    return 0
  })
  t.mock.method(
    globalThis,
    'fetch',
    async (_, options) =>
      new Promise((_, reject) => {
        calls++
        options.signal.addEventListener('abort', () => reject(new Error('stopped')), { once: true })
      }),
  )
  const stopped = new AbortController()
  stopped.abort()
  await assert.rejects(lookupPaper(doi, stopped.signal))
  assert.equal(calls, 0)
  const own = new AbortController()
  const pending = lookupPaper(doi, own.signal)
  own.abort()
  await assert.rejects(pending, /stopped/)
  const slow = lookupPaper(doi, new AbortController().signal)
  deadline()
  await assert.rejects(slow, /stopped/)
  assert.equal(calls, 2)
})
