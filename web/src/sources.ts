import type { ResourceIndex } from './source-index.ts'
import { subjects, type Unit } from './hand.ts'
import { type Entry, day } from './model.ts'
import { discover } from './recall.ts'

export type Resource = {
  id: string
  title: string
  scope: string
  source: '自编' | '外部' | '校内' | '个人'
  book: string
  language: string
  price: string
  access: string
  stamp: string
  url?: string
  terms: string
  minutes?: number
  unit?: Unit
  entry?: string
}
const plain = (s: string) => s.normalize('NFKC').toLowerCase().replace(/\s+/g, '')
const all: Resource[] = subjects.flatMap((b) => {
  const book = b.id,
    terms = b.keywords
  return [
    ...b.chapters.map((u) => ({
      id: u.id,
      unit: u,
      source: '自编' as const,
      book,
      title: u.topic,
      scope: b.name,
      terms: terms + ' ' + u.idea + ' ' + u.rule + ' ' + u.example + ' ' + u.trap,
      language: '中文',
      price: '免费',
      access: '本机全文 · 可存为 TXT · 附 3 道题',
      stamp: '2026-12-19',
      minutes: Math.max(2, Math.ceil((u.idea + u.rule + u.example + u.trap).length / 180) + 1),
    })),
    ...b.ref.map((r) => ({
      id: r.id,
      source: '外部' as const,
      book,
      title: r.title,
      scope: b.name,
      terms,
      language: r.lang,
      price: r.price,
      access: r.type + ' · ' + r.check,
      stamp: r.date,
      url: r.url,
    })),
  ]
})
export const facets = ['全部', '自编', '外部', '校内', '个人'] as const
export const baseFilter = {
  type: '全部',
  zh: false,
  practice: false,
  save: false,
  ten: false,
  pin: false,
}
export function searchIntent(raw: string, f = baseFilter) {
  const ten =
    /(?<![0-9一二三四五六七八九十百])(?:(?:十|10)分钟(?:以)?内|不超过(?:十|10)分钟)(?:的)?/g
  const save = /(?:可以|可|能够|能)下载(?:的)?/g
  const chinese = /中文(?!系|学|名|件|专业)(?:的)?/g
  const text = plain(raw)
  const quick = !!text.match(ten),
    downloadable = !!text.match(save)
  const language =
    !!text.match(chinese) && (quick || downloadable || /中文(?:的)?(?:材料|资料|讲义|$)/.test(text))
  const labels = [language && '中文', downloadable && '可下载', quick && '十分钟内']
    .filter(Boolean)
    .join(' · ')
  let topic = text
  if (labels) {
    topic = topic.replace(ten, '').replace(save, '')
    if (language) topic = topic.replace(chinese, '')
    topic = topic
      .replace(/^(?:请)?(?:帮我)?(?:找一下|找找|找|搜一下|搜索|搜|查一下|查找)/, '')
      .replace(/[、,。:，]/g, '')
      .replace(/(?:的)?(?:材料|资料|讲义|资源)$/, '')
  }
  return {
    labels,
    topic,
    effective: { ...f, zh: f.zh || language, save: f.save || downloadable, ten: f.ten || quick },
  }
}
export function resources(
  d: ResourceIndex,
  entries: Entry[],
  query: string,
  filter = baseFilter,
  held: ReadonlySet<string> = new Set(),
) {
  const { topic, effective: f } = searchIntent(query, filter)
  const words = topic.replace(/入门|资料|讲义|基础/g, '') || topic
  const result: Resource[] = all.slice()
  d.links.forEach((r) =>
    result.push({ ...r, terms: r.scope, access: '只存入口 · 本人登记', source: '校内' }),
  )
  if (query.trim() || f.type === '个人')
    entries.filter(discover).forEach((e) =>
      result.push({
        id: 'my-' + e.id,
        source: '个人',
        entry: e.id,
        title: e.prompt,
        scope: e.course,
        terms: e.sourceName + ' ' + e.text + ' ' + e.note,
        language: '未标',
        price: '本人资料',
        access: '本机记录',
        stamp: day(e.created),
        book: '',
      }),
    )
  return result
    .filter(
      (r) =>
        (f.type === '全部' || r.source === f.type) &&
        (!f.zh || r.language === '中文') &&
        (!(f.practice || f.save) || r.unit) &&
        (!f.save || !held.has(r.id)) &&
        (!f.ten || (r.minutes && r.minutes <= 10)) &&
        (!f.pin || d.pins.includes(r.id)) &&
        (!words || [r.title, r.scope, r.terms].some((s) => plain(s).includes(words))),
    )
    .sort(
      (a, b) =>
        Number(d.pins.includes(b.id)) - Number(d.pins.includes(a.id)) ||
        Number(!!b.unit) - Number(!!a.unit),
    )
}
export function chapterFile(u: Unit) {
  return [
    '拾问 · 自编复习资料',
    u.topic,
    u.idea,
    '方法与条件　' + u.rule,
    '推演　' + u.example,
    '常见误区　' + u.trap,
    '练习',
    ...u.questions.map((q, i) => i + 1 + '. ' + q.prompt),
    '核对与解析',
    ...u.questions.map((q, i) => i + 1 + '. ' + q.answer + '　' + q.why),
  ].join('\n\n')
}
