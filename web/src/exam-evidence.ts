import { classPlan, type Outline } from './class-outline.ts'
import type { Selection } from './workbook.ts'
import { addDays, day } from './model.ts'

const scope =
  /(?:考试范围|考试内容|考核范围|考查范围|期末范围|期中范围|期末考|期中考|必考|考查)\s*[:：]\s*([^\n。；;!?！？]+)/gu
const label = /考试|期末|期中|考查|必考|测验|补考|免考|开卷|闭卷|考核范围/u
const boundary =
  /暂定|可能|拟定|猜|待定|更正|改为|除了?|以外|延期|推迟|不考|不含|取消|补考|另行|[?？]/u
const dateToken = /(?<!\d)(20\d\d)[年./-](\d{1,2})[月./-](\d{1,2})(?:日|号)?(?!\d)/gu
function absolute(raw: string) {
  const values: string[] = []
  for (const [, y, m, d] of raw.matchAll(dateToken)) {
    const normalized = [y, m.padStart(2, '0'), d.padStart(2, '0')].join('-')
    if (day(new Date(normalized + 'T12:00:00')) === normalized) values.push(normalized)
    else values.push('')
  }
  return values
}
function outlined(raw: string) {
  return [...raw.matchAll(scope)].map((m) => m[1].trim())
}

// No network, generation or schedule changes. Only quote the selected class.
// A date on the notice header is not evidence for the date of the exam.
export function examNotice(info: Outline, row: Selection, today: string, note = '') {
  const lines = row.notice.split(/\r?\n/u)
  const evidence = lines
    .map((raw, i) => ({ line: i + 1, raw: raw.trim() }))
    .filter((e) => label.test(e.raw))
  const normalized = evidence.map((e) => e.raw.normalize('NFKC'))
  const quoted = normalized.flatMap(outlined)
  const anchors = normalized.filter(
    (s) =>
      !/发布|发出|更新|截止|报名/u.test(s) &&
      /(?:考试时间|测验时间|考试日期|考试安排|开考时间)\s*:?\s*20\d\d|20\d{2}[年./-]\d{1,2}[月./-]\d{1,2}[日号]?\s*(?:举行考试|开考|进行考试)/u.test(
        s,
      ),
  )
  const dates = [...new Set(anchors.flatMap(absolute))]
  const next = addDays(today, 8 - (new Date(today + 'T12:00:00').getDay() || 7))
  const end = addDays(next, 6)
  const exceptions = boundary.test(row.notice)
  const current = !row.outlineVersion || row.outlineVersion === info.version
  const isolated = info.id === row.course && row.active
  const hasSource = !!row.source.trim()
  const dated = dates.length === 1 && !!dates[0]
  const approved = isolated && current && hasSource && !exceptions && quoted.length === 1
  const inside = dated && dates[0] >= next && dates[0] <= end
  const mapped = classPlan(info, { outline: approved ? quoted[0] : '' })
  const memo = classPlan(info, { outline: note.trim() })
  const extra =
    approved && mapped.ready && !mapped.missing.length
      ? [...memo.sections].filter((id) => !mapped.sections.has(id))
      : []
  const reasons = [
    ...(!current ? ['课程版本已变，请先核对原通知与新目录。'] : []),
    ...(!hasSource ? ['缺少通知出处，请核对发件人和日期。'] : []),
    ...(!quoted.length ? ['没有明确的考查范围，不能从教学大纲推断。'] : []),
    ...(quoted.length > 1 || exceptions ? ['有多份范围、例外或不确定说法，请对照原句确认。'] : []),
    ...(!dated ? ['没有唯一的完整考试日期，无法确认是否在下周。'] : []),
  ]
  if (!isolated)
    return {
      evidence: [],
      headline: '请先选择有效的教学班。',
      reasons: [],
      sections: [],
      missing: [],
      extra: [],
      unmatched: [],
      window: '',
      date: '',
    }
  const resolved = approved && mapped.ready && mapped.missing.length === 0 && dated
  return {
    evidence,
    window: next + ' 至 ' + end,
    date: dated ? dates[0] : '',
    headline: resolved
      ? inside
        ? '本班通知列在下周'
        : '通知日期不在下周'
      : '目前无法确认下周考什么',
    sections: approved ? [...mapped.sections] : [],
    missing: mapped.missing,
    reasons,
    extra,
    unmatched: memo.missing,
  }
}
