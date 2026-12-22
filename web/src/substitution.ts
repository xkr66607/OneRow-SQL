// Only a checked definition and the next checked limit row are compared. No
// expression is executed, and matching endpoints never grade the full integral.
export type BoundReport = {
  title: string
  detail: string
  limits: true
  paired: boolean
  mismatch: boolean
  canRevert: boolean
}
function report(
  title: string,
  detail: string,
  paired = false,
  mismatch = false,
  canRevert = false,
): BoundReport {
  return { title, detail, limits: true, paired, mismatch, canRevert }
}
function normalize(s: string) {
  if (s.length > 420 || /[\r\n]/.test(s) || /[0-9０-９]\s+[0-9０-９]/.test(s)) return ''
  return s
    .replace(/²/g, '^2')
    .replace(/[０-９]/g, (s) => String.fromCharCode(s.charCodeAt(0) - 65248))
    .replace(/[ \t\u3000]/g, '')
    .replace(/[−－]/g, '-')
    .replace(/＋/g, '+')
    .replace(/[×＊]/g, '*')
    .replace(/＝/g, '=')
    .replace(/[，;；]/g, ',')
    .replace(/[:：]|从/g, ':')
    .replace(/->|到/g, '→')
}
function definition(s: string) {
  const row =
    /^([ut])=([+-]?)(?:(\d{1,3})\*?)?x(\^2)?([+-]\d{1,3})?,x:([+-]?\d{1,3})→([+-]?\d{1,3})$/.exec(s)
  if (!row) return
  const a = (row[2] === '-' ? -1 : 1) * Number(row[3] || 1)
  if (!a) return
  return {
    target: row[1],
    a,
    b: Number(row[5] || 0),
    square: !!row[4],
    low: Number(row[6]),
    high: Number(row[7]),
  }
}
// Do not turn a question or a negation into a declaration of intent.
const back = /^(?:我)?(?:打算|会|准备|要)?(?:先)?换回(?:原变量x?|x)(?:再代入)?[。.]?$/
const format =
  '把换元式和原积分的两个界写在同一行，例如 u=2x+1，x:0→2。下一行写新变量与两个界，用 → 表示代入顺序。'

export function inspectBounds(previous: string | undefined, now: string, ask = '', ignore = false) {
  const here = normalize(now)
  const origin = normalize(previous || '')
  const params = definition(here)
  if (params)
    return report(
      '已读到换元式',
      '核对 ' +
        params.target +
        ' 和 x 的关系。下一行请写 ' +
        params.target +
        ' 的下限与上限。若先换回 x，再按 x 的原界代入。',
    )
  if (/^[ut]=.+,x/.test(here))
    return report('换元式还不能核对', format + ' 只支持非零整数倍的 x 或 x² 再加减常数。')
  const def = definition(origin)
  const next = /^(换回(?:原变量)?x,)?([a-zA-Z]):([+-]?\d{1,10})→([+-]?\d{1,10})$/.exec(here)
  const plan = back.test(here)
  if (!def) {
    if (next || plan || /^[utx](?:[:：]|从)/.test(here))
      return report('先核对换元式', '需要同页紧邻、已经确认且位置分开的上一行。' + format)
    return
  }
  if (!plan && !next && !/^(?:换回|[utx]:)/.test(here)) return
  const { target, a, b, low, high, square } = def
  const boundary = '只核对代入顺序和端点，不核对微分、被积式或整个积分。'
  const stated = back.test(normalize(ask))
  if (plan || stated || ignore)
    return report(
      '换回原变量再代入',
      '可以暂留 x 的原界。先把原函数里的 ' +
        target +
        ' 全部换回 x，再按原顺序代入。仍用 ' +
        target +
        ' 求值时要换界。这一步留待你核对。',
      true,
      false,
      !plan && !stated,
    )
  if (!next || [+next[3], +next[4]].some((n) => Math.abs(n) > 1e9))
    return report(
      '这行的界还不能核对',
      '请用两个整数写出变量和代入顺序，例如 ' + target + ':2→7。' + boundary,
      true,
    )
  const [, reverted, choice, start, end] = next
  const left = Number(start),
    right = Number(end)
  if (choice === 'x') {
    if (!reverted)
      return report(
        '先确认用哪个变量代入',
        '如果准备换回 x，请明确写出“换回x，x:下限→上限”。若保留 ' +
          target +
          '，请改写这一行的变量和界。',
        true,
      )
    return left === low && right === high
      ? report('换回原变量再代入', '两端与原来的 x 相符。请另查原函数是否已完全换回 x。', true)
      : report('换回后再查原界', '请对照第一行里 x 的两个端点以及先后顺序。' + boundary, true, true)
  }
  if (choice !== target || reverted)
    return report(
      '两行变量不同',
      '上一步定义的是 ' + target + '。请确认这两行使用同一换元关系，再核对端点。',
      true,
    )
  if (square && low * high < 0)
    return report(
      '先核对单调区间',
      '原区间跨过 0，平方在两侧的变化方向不同。先看当前做法是否需要分段或使用反函数。这里先不判定。',
      true,
    )
  const value = (x: number) => a * (square ? x * x : x) + b
  const l = value(low),
    r = value(high)
  if (l === left && r === right)
    return report(
      '换元上下限相符',
      'x = ' +
        low +
        ' 对应 ' +
        target +
        ' = ' +
        left +
        '，x = ' +
        high +
        ' 对应 ' +
        target +
        ' = ' +
        right +
        '。' +
        boundary,
      true,
    )
  const wrong = l !== left ? '下限 x = ' + low : '上限 x = ' + high
  const unchanged = low === left && high === right
  const reversed = l === right && r === left
  return report(
    unchanged ? '换元后沿用了原上下限' : reversed ? '先核对两端的顺序' : '换元端点需要复查',
    '先把原' +
      wrong +
      ' 代入上面的换元式。' +
      (reversed
        ? '保留代入顺序。如果另取负号交换了上下限，请自行复核符号。'
        : '如果用 ' + target + ' 求值，请写出对应的新界。') +
      boundary,
    true,
    true,
    true,
  )
}
