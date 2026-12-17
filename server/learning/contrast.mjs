// Pure calculation shared by the gateway and the browser. This module never reads a file,
// calls a provider or awards credit. Only explicit, same-unit calendar months are supported.
function observations(text) {
  if (text.length > 50000) return
  const values = [
    ...text.matchAll(
      /(?<![\d.])(去年|上年|今年|本年)?\s*(1[0-2]|[1-9])\s*月\s*([一-龥]{0,14}?)\s*(?:为|[:：])?\s*(\d{1,9}(?:\.\d{1,4})?)\s*(万元|亿元|元|人次|人|件|册|份|次|台|个|株|本|千克|公斤|吨)/gu,
    ),
  ]
  if (values.length !== 3) return
  const prev = values.filter((v) => v[1] === '去年' || v[1] === '上年')
  if (prev.length !== 1) return
  const y = prev[0],
    month = Number(y[2])
  if (month <= 1 || values.some((v) => v[5] !== y[5] || v[3] !== y[3])) return
  const current = values.filter((v) => v !== y)
  const last = current.find((v) => Number(v[2]) === month - 1)
  const now = current.find((v) => Number(v[2]) === month)
  if (!last || !now || Number(last[4]) <= 0 || Number(y[4]) <= 0 || Number(now[4]) <= 0) return
  return { prior: Number(y[4]), last: Number(last[4]), now: Number(now[4]), month }
}
export function matchingBases(text, context = '') {
  if (!(text + context).includes('环比')) return false
  const v = observations(text)
  return !!v && v.prior === v.last
}
function percent(final, initial) {
  return Number((((final - initial) * 100) / initial).toFixed(2)) + '%'
}
const themes = [
  ['校园快递站的取件量', '件'],
  ['图书馆的借阅量', '册'],
  ['校园展览的参观人次', '人次'],
  ['志愿服务的报名人数', '人'],
]
// Each candidate has different denominators. Vary the two changes in opposite directions
// to make an accidental swap observable, even when the student's original values coincide.
export function contrastCase(text, context = '', round = 0) {
  const v = observations(text)
  if (!v || v.prior !== v.last || !(text + context).includes('环比')) return null
  const seed = Math.floor(v.now + v.last + v.month) + round
  let theme = seed % themes.length
  if ((text + context).includes(themes[theme][0].slice(0, 3))) theme = (theme + 1) % themes.length
  const [subject, unit] = themes[theme]
  const month = ((v.month + round + 3) % 11) + 2
  const scale = 11 + (seed % 29)
  const [x, y, z] = [
    [10, 15, 12],
    [15, 10, 12],
    [8, 12, 9],
    [12, 8, 9],
  ][seed % 4]
  const prior = x * scale,
    last = y * scale,
    now = z * scale
  const next =
    subject +
    '去年 ' +
    month +
    ' 月为 ' +
    prior +
    ' ' +
    unit +
    '，今年 ' +
    (month - 1) +
    ' 月为 ' +
    last +
    ' ' +
    unit +
    '，今年 ' +
    month +
    ' 月为 ' +
    now +
    ' ' +
    unit +
    '。今年 ' +
    month +
    ' 月的环比和同比增长率各是多少？请写出两个分母的依据。'
  const reference =
    '环比看上月，(' +
    now +
    ' − ' +
    last +
    ') ÷ ' +
    last +
    ' = ' +
    percent(now, last) +
    '。同比看去年同月，(' +
    now +
    ' − ' +
    prior +
    ') ÷ ' +
    prior +
    ' = ' +
    percent(now, prior) +
    '。负增长表示下降。'
  return { next, reference, focus: '区分相邻月份和上年同月，分别说明比较的时间与分母。' }
}
export function checkTransfer(task, reply) {
  if (task.mode !== 'transfer' || !reply.next || !reply.reference || !reply.citations.length)
    return reply
  if (!task.question.includes('同比') || !task.question.includes('环比')) return reply
  const source = task.sources
    .filter((v) => reply.citations.includes(v.id))
    .map((v) => v.text)
    .join('\n')
  const alternate = contrastCase(source, task.question)
  if (!alternate) return reply
  const next = observations(reply.next)
  if (next && next.last !== next.prior) return reply
  return {
    ...reply,
    provider: '网关规则换题',
    answer:
      '原材料中两个基期数值相同。模型草稿没有明确给出两组不同的基数。以下用规则生成新的练习数据，请核对后再关联。' +
      alternate.focus,
    next: alternate.next,
    reference: alternate.reference,
  }
}
