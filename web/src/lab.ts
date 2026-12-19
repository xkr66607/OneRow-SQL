export function growth(current: number, base: number) {
  if (base === 0) return '无定义'
  // Inputs are counts to three decimal places. Round a signed ratio once,
  // including negative half ties, exactly like the phone's HALF_UP.
  const a = Math.round(current * 1000),
    b = Math.round(base * 1000)
  if (b === 0 || Math.abs(a) > 1e9 || Math.abs(b) > 1e9)
    return Number(((current / base - 1) * 100).toFixed(2)) + '%'
  const v = (a - b) * 10_000
  return (
    (Math.sign(v / b) * Math.floor((2 * Math.abs(v) + Math.abs(b)) / (2 * Math.abs(b)))) / 100 + '%'
  )
}
export function numeric(raw: string) {
  const value = raw.trim().replace(/％/g, '%')
  if (!/^[+-]?(?:\d+(?:\.\d*)?|\.\d+)%?$/.test(value)) return NaN
  const amount = Number(value.replace('%', ''))
  return !value.endsWith('%') && Math.abs(amount) < 1 ? amount * 100 : amount
}
export const trials = [
  {
    title: '今年 3 月的销量环比增长了多少？',
    unit: '件',
    months: ['去年 3 月', '今年 2 月', '今年 3 月'],
    values: [120, 120, 132],
    expected: 10,
    hint: '把今年 3 月和它之前紧接的那个月排在一起。',
  },
  {
    title: '今年 5 月的图书借阅量环比增长了多少？',
    unit: '册',
    months: ['去年 5 月', '今年 4 月', '今年 5 月'],
    values: [500, 400, 460],
    expected: 15,
    hint: '只比较相邻的两个月。',
  },
]
export function ratioFeedback(stage: number, raw: string, why: string, follow = false) {
  const trial = trials[stage]
  if (!Number.isFinite(numeric(raw)) || Math.abs(numeric(raw) - trial.expected) > 0.0001)
    return 'wrong'
  const s = why.trim().replace(/\s+/g, '').replace(/二月/g, '2月').replace(/四月/g, '4月')
  const prior = stage
    ? /(?:今年|本年)?4月|上个?月|前一?个月|相邻(?:的)?两?个月|400/
    : /(?:今年|本年)?2月|上个?月|前一?个月|相邻(?:的)?两?个月/
  const previous = /(?:去年|上年|同期|同月|同比)/
  const affirmative = s.replace(
    /(?:不是|而非|不用|不选|不看|而不是)(?:去年|上年|同期|同月|同比)[^，。；,]*/g,
    '',
  )
  if (follow && /(?:32[%％]|会变|要变)/.test(s.replace(/不会变/g, ''))) return 'reason'
  if (
    (previous.test(affirmative) && !prior.test(affirmative)) ||
    /(?:不用|不是|不看)(?:今年)?(2月|4月|上月|上个月)/.test(s)
  )
    return 'reason'
  if (!previous.test(affirmative) && prior.test(affirmative)) return 'clear'
  return 'probe'
}
export const evidence = [
  ['甲1', '甲报转述林氏家书：“厂里的阅览室三月初开门了。”'],
  ['甲2', '甲报评论：“不久，全城居民或许都能走进阅览室。”'],
  ['乙1', '乙报据同一封林氏家书报道阅览室已经开门。'],
  ['乙2', '乙报记者另访守门人。他回忆，3 月 4 日有 12 名持工牌的工友入内读书。'],
]
export const sides = [
  [
    '有限开放',
    '两篇转述只能算一封家书。守门人的独立采访补充了具体日期和入馆人数，支持至少曾接待读者。仍缺少对外准入规则。',
  ],
  [
    '暂缓认定',
    '我暂不认定已向全城开放。家书只是同一来源，采访也可能只说了一次内部试开，评论属于预测。还需公开公告和连续的入馆记录。',
  ],
]
