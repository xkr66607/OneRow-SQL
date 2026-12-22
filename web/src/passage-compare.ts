import { location, sentences, type Entry } from './model.ts'
import { draft, lookup, type Pin, type Project, type Round, type Comparison } from './studio.ts'
import { newManuscript, section } from './dossier.ts'
import { emptyClip, focusOf, sameLine, sourceTag, originMap } from './reading.ts'

type Origin = 'same' | 'different' | 'unknown'
type Claim = {
  measure: string
  basis: string
  object: string
  sample: string
  period: string
  method: string
  source: string
  trend: string
}
const first = (s: string, pattern: RegExp) => s.match(pattern)?.[0] ?? ''
export function claim(text: string): Claim {
  const s = text.normalize('NFKC')
  return {
    measure: first(
      s,
      /(?:报名|参与|参加|出勤|就业|合格|通过|录取|入学|参赛|到场|参会|注册|报告|预约|借阅|访问|入馆|进馆|应聘|提交)(?:总人数|人数|人次|比例|率)|总人数|人均|占比|百分比|发生率|覆盖率|完成率|平均值|中位数|总量|营业额|营业收入|利润|销售量|销量|销售额|降水量|雨量|产量|租金|房租|价格|气温|客流量/,
    ),
    basis: first(s, /同比|环比|较上年同期|比去年同期|与去年同期相比|较上月|较上期|比上期/),
    object: first(
      s,
      /(?:本科生|研究生|硕士生|博士生|大学生|中学生|小学生|新生|师生|学生|教师|志愿者|受访者|居民|患者|青少年|儿童|成年人|老年人|企业|学校|家庭|全市|全校|全国)/,
    ),
    sample: first(
      s,
      /(?:样本量|样本数|(?<![A-Za-z])n(?![A-Za-z]))\s*(?:为|共|=|:)?\s*\d+(?:\.\d+)?\s*(?:万|千)?(?:人|例|名|份|户|所|家)?|(?:调查|访谈|采访|回收|抽取|招募|选取|纳入|跟踪)(?:了|共|到)?\s*\d+(?:\.\d+)?\s*(?:万|千)?(?:名|例|人|份|所|户|家)|\d+\s*(?:名|份)(?=学生|本科生|研究生|受访者|问卷|样本)/i,
    ),
    period: first(
      s,
      /(?:19|20)\d{2}年?(?:第?[一二三四1-4]季度|\d{1,2}月(?:\d{1,2}日)?|上半年|下半年)?|(?:本|上|下)(?:月|周|学期|季度)|今年|去年/,
    ),
    method: first(
      s,
      /随机对照|抽样调查|问卷调查|问卷|走访|访谈|采访|调查|实测|实验|观测|观察|统计|普查|登记|模拟|测量|模型估计/,
    ),
    source:
      s.match(/《([^《》\n]{2,60})》/)?.[1] ??
      s.match(
        /(?:根据|据|援引|转引自?|引自|来自|引用)([^，。,、\n]{0,24}?(?:报告|公报|通报|周报|月报|年报|公告|简报|年鉴|数据|通知))/,
      )?.[1] ??
      '',
    trend: first(
      s,
      /未见变化|不变|持平|(?:并未|没有|未|不)?(?:上升|增加|增长|提高|上涨|下降|减少|下滑|降低|下跌)/,
    ),
  }
}
function population(s: string) {
  return s.replace(/总人数|人数|人次|比例|率/g, '').replace(/^参加$/, '参与')
}
const rate = (s: string) => /占比|比例|百分比|率/.test(s)
const count = (s: string) => /人数|人次/.test(s)
const place =
  /图书馆|博物馆|美术馆|体育馆|阅报室|阅览室|档案馆|展厅|科技馆|校园|实验室|会场|园区|校门|剧场|报告厅/u
const condition =
  /(?:凭|持|出示)[^，。！？、；]{0,10}(?:卡|证|票|码|牌|函)|受邀|经授权|仅限|预约后|登记后/u
const admission = /进馆|进场|入馆|入场|入园|入内|进入|进去|通行|参观|进校|入校/u
const reach =
  /公众|全体|全城|全校|市民|所有人|所有读者|所有访客|社会大众|任何人|人人|不限人群|所有学生/u
function compareAdmission(specific: string, general: string) {
  if (!condition.test(specific) || !admission.test(specific) || !reach.test(general)) return false
  const left = first(specific, place),
    right = first(general, place)
  if (left && right && left !== right) return false
  return admission.test(general) || (!!right && general.includes('开放'))
}
export function inspect(a: string, b: string) {
  const left = claim(a),
    right = claim(b)
  const m = left.measure,
    n = right.measure
  const source =
    left.source && sourceTag(left.source) === sourceTag(right.source) ? left.source : ''
  const common = !!m && !!n && population(m) === population(n)
  const paired = common && ((count(m) && rate(n)) || (count(n) && rate(m)))
  const match = !!m && m === n
  const base = (s: string) => (/同比|同期/.test(s) ? 'annual' : s ? 'prior' : '')
  const basis = left.basis && right.basis && base(left.basis) !== base(right.basis)
  const change = (['object', 'sample', 'period', 'method'] as const)
    .filter((k) => left[k] && right[k] && left[k] !== right[k])
    .map((k) => ({ object: '对象', sample: '样本', period: '时间', method: '方法' })[k])
  const access = compareAdmission(a, b) || compareAdmission(b, a)
  let finding = '暂未发现可比结论。请检查两句是否在回答同一个问题。'
  if (paired)
    finding =
      '人数或人次是数量，比例要看分母。两者可以反向变化，暂不能判断冲突。先核对统计范围和重复计数。'
  else if (basis && common) finding = '同比和环比的基期不同。先确认与上年同期还是上一期比较。'
  else if (match && change.length)
    finding = '两句都提到「' + m + '」，但' + change.join('、') + '不同。先统一条件，再判断结论。'
  else if (match && left.trend && right.trend)
    finding = '两句都提到「' + m + '」。先核实样本、基期与方法是否一致，方向词不能单独说明冲突。'
  else if (m && n && common && m !== n)
    finding = '统计口径可能不同。请确认「' + m + '」与「' + n + '」能否直接比较。'
  else if (access)
    finding =
      '一处提到准入条件，另一处涉及开放范围。先核对是否同一场所、受众和生效时间，再判断能否推广。'
  return {
    left,
    right,
    source,
    finding,
    weight:
      (paired ? 12 : match ? 8 : common ? 4 : access ? 3 : 0) +
      (source ? 3 : 0) +
      ((common || source) && left.trend && right.trend ? 1 : 0),
  }
}
export function excerpt(entries: Entry[], pin: Pin) {
  const e = lookup(entries, pin)
  if (!e) return
  const lines = sentences(e.text),
    index = pin.segment
  const text = lines[index]?.text
  if (!text) return
  return {
    pin,
    text,
    e,
    at: [e.sourceName || e.prompt, location(e), 'v' + pin.version, 'S' + (pin.segment + 1)]
      .filter((v, i, a) => a.indexOf(v) === i)
      .join(' · '),
    before: lines[index - 1]?.text,
    after: lines[index + 1]?.text,
  }
}
// Preview is just a pair of positions. It never becomes evidence until the student accepts it.
export function singleHighlight(p: Project) {
  const c = p.excerpt
  return c?.left && !c.right && !c.family.trim() && c.kind === '待核对' ? c.left : null
}
export function previewNew(p: Project, pins: Pin[], entries: Entry[]): Pin[] {
  const newer = pins.slice(p.sources?.length ?? 0)
  const visible = displayPins(p)
  const focus =
    visible.length === 1 && (!p.excerpt?.left || singleHighlight(p))
      ? visible[0]
      : (focusOf(p)?.ref ?? p.preview?.at(-1))
  const fixed =
    newer.length === 1 && focus && focus.id !== newer[0].id && lookup(entries, focus) ? focus : null
  const pair = (fixed ? [fixed, ...newer] : newer).slice(-2)
  if (!pair.length) return []
  const candidates = pair.map((pin) => {
    const rows = sentences(lookup(entries, pin)?.text ?? '')
    if (fixed === pin) return [{ ...rows[pin.segment], pin }]
    return rows.slice(0, 20).map((l, i) => ({ ...l, pin: { ...pin, segment: i } }))
  })
  if (candidates.length !== 2 || candidates.some((l) => !l.length)) return pair
  let best = pair,
    weight = 0
  for (const left of candidates[0])
    for (const right of candidates[1]) {
      if (!left.text || !right.text) continue
      const score = inspect(left.text, right.text).weight
      if (score > weight) {
        best = [left.pin, right.pin]
        weight = score
      }
    }
  return best
}
export function displayPins(p: Project) {
  if (p.excerpt?.left) return [p.excerpt.left, ...(p.excerpt.right ? [p.excerpt.right] : [])]
  if (p.preview?.length) return p.preview
  const active = focusOf(p)
  if (!active?.ref) return []
  const current = active.ref
  const other = [...p.rounds].reverse().find((x) => x.ref && x.ref.id !== current.id)
  if (!other?.ref) return [current]
  return p.rounds.indexOf(other) < p.rounds.indexOf(active)
    ? [other.ref, current]
    : [current, other.ref]
}
export function recordFor(p: Project, pins: Pin[]) {
  return pins.map((pin) => p.rounds.find((row) => sameLine(row.ref, pin)))
}
export function comparisonOf(p: Project, pins = displayPins(p)) {
  const ids = recordFor(p, pins).map((r) => r?.id)
  return p.comparisons?.find(
    (c) => c.ids.length === ids.length && c.ids.every((x) => ids.includes(x)),
  )
}
export function addEvidence(p: Project, entries: Entry[], pins: Pin[], now = Date.now()): Project {
  if (p.kind !== 'research' || p.archived) throw Error('请从可编辑的对照项目开始。')
  if (!pins.length || pins.length > 2 || pins.some((x) => !excerpt(entries, x)))
    throw Error('引用已变化。请重新选择可用原文。')
  if (pins[0].id === pins[1]?.id) throw Error('请选两份不同材料。')
  const rounds = [...p.rounds]
  const documents = [...(p.sources ?? [])]
  const rows = pins.map((ref, i) => {
    const found = rounds.find((r) => sameLine(r.ref, ref))
    if (found) return found
    if (!documents.some((t) => sameLine({ ...t, segment: ref.segment }, ref)))
      documents.push({ ...ref, segment: 0 })
    const row = { ...draft(), at: now + i, ref }
    rounds.push(row)
    return row
  })
  if (rounds.length > 150 || documents.length > 12) throw Error('这份对读已满，请新建一份。')
  return {
    ...p,
    sources: documents,
    focus: rows.at(-1)!.id,
    rounds,
    preview: pins,
    excerpt: emptyClip(),
  }
}
export function amendComparison(
  p: Project,
  entries: Entry[],
  patch: Partial<Comparison>,
  pins = displayPins(p),
) {
  const current = addEvidence(p, entries, pins)
  const record = comparisonOf(current, pins)
  const ids = recordFor(current, pins).map((r) => r!.id)
  const updated: Comparison = { source: 'unknown', note: '', thought: '', ...record, ...patch, ids }
  const comparisons = [updated, ...(current.comparisons ?? []).filter((x) => x !== record)]
  if (comparisons.length > 150) throw Error('已保存 150 组对照，请另建项目。')
  return { ...current, comparisons }
}
export function confirmOrigin(
  p: Project,
  entries: Entry[],
  decision: Origin,
  pins = displayPins(p),
) {
  const next = amendComparison(p, entries, { source: decision }, pins)
  if (next.comparisons[0].ids.length !== 2) throw Error('请先选两份不同的原文。')
  const { names } = originMap(next, entries)
  const rounds = next.rounds.map((r): Round => {
    const family = names.get(r.id)
    return family == null || r.family === family
      ? r
      : { ...r, family, edition: crypto.randomUUID() }
  })
  return { ...next, rounds }
}
export function includeInReport(p: Project, entries: Entry[]) {
  const pins = displayPins(p)
  const current = comparisonOf(p, pins)
  const note = current?.thought.trim() || current?.note.trim() || ''
  const updated = amendComparison(p, entries, {}, pins)
  const doc = p.dossier ?? newManuscript(p.goal || '原文对照')
  const parts = doc.draft.paragraphs
  const rows = recordFor(updated, pins).map((r) => r!)
  if (rows.some((r) => r.citation?.scope === '仅题录'))
    throw Error('题录不可当作原文。请先核对引用。')
  const links = rows.map((r) => ({ row: r.id, edition: r.edition ?? r.id, side: '背景' as const }))
  if (parts.some((x) => x.id === current?.reported))
    throw Error('已加入报告。请在研究与写作中修改这段。')
  const part = { ...section('原文对照'), text: note, links }
  const blank =
    parts.length === 1 &&
    parts[0].heading === '发现' &&
    !parts[0].text &&
    !parts[0].links.length &&
    !parts[0].speak &&
    !parts[0].run &&
    !parts[0].reason
  if (parts.length >= 36) throw Error('报告已满，请先整理段落。')
  const next = amendComparison(updated, entries, { reported: part.id }, pins)
  return {
    ...next,
    dossier: { ...doc, draft: { ...doc.draft, paragraphs: blank ? [part] : [...parts, part] } },
  }
}
