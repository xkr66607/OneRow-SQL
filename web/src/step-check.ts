import { day, addDays, type Entry, begin, withHelp } from './model.ts'
import { currentGuide, type Method, type Session } from './guide.ts'
import { concept, localHints, transferFor } from '../../server/learning/step.mjs'

export const examples = {
  loop: {
    unit: 'rpy3',
    contrast: '同一张清单，如果从中间的一行开始读，前面的项目不会自动计入。',
    next: '只改循环的起点，第一轮读到的元素和最后累计值分别受什么影响？',
    analogy:
      '像登记入库单，行号帮你找到这次的数量，账面余额记录上一轮的结果。类比只适用于每次逐项相加的程序。',
    criteria: ['下标,索引,行号,起点', '初值,旧值,原值,上一次', '累计,累加,逐项,更新'],
  },
  integral: {
    unit: 'rcal7',
    contrast: '若曲线始终在横轴下方，定积分为负，围出的几何面积仍为正。',
    next: '如果左右两段的几何面积不相等，哪一段用负号？为什么？',
    analogy: '把横轴上下两块想成账本的收入和支出。算净变化保留收支方向，算交易总量看每笔大小。',
    criteria: ['横轴,上方,下方,正负', '符号,负号,取负,抵消', '面积,大小,绝对值'],
  },
  travel: {
    unit: 'rphy1',
    contrast: '沿同一直线去图书馆又返回，位移为零，走过的路程却大于零。',
    next: '改变折返点但保持起点和终点，哪一个量跟着改变？',
    analogy: '看地图上的起终点能确定一维位移，看计步轨迹才能累计路程。',
    criteria: ['方向,左右,取负,正负', '起点,终点,位置', '路程,长度,相加'],
  },
  share: {
    unit: 'rsoc2',
    contrast: '一组有 20 人中的 10 人参加，另一组有 50 人中的 15 人参加。人数更多的那组占比更低。',
    next: '要复核两次占比，除了参与人数你还需要查什么？',
    analogy: '投票时要同时看票数和投票总数。两个百分数相减时，差额用百分点表示。',
    criteria: ['分母,总人数,基数', '人数,数量', '占比,参与率,比例,百分点'],
  },
} satisfies Record<string, Pick<Method, 'unit' | 'contrast' | 'next' | 'analogy' | 'criteria'>>

export const localProvider = '本机出题 · 未调用模型'
export function localPractice(e: Entry, s: Session, lines: { id: string; text: string }[]) {
  if (!currentGuide(e, s) || !s.question.trim() || e.attempts.at(-1)?.dispute) return
  const sources = s.checked ? lines.slice(s.segment, s.segment + 1) : lines.slice(0, 2)
  const topic = concept({ mode: 'diagnose', sources, question: s.question, attempt: s.tried })
  if (!topic) return
  return {
    topic,
    sources,
    guidance: localHints(topic, s.tried),
    source: sources.map((x) => x.id + ' ' + x.text).join('\n'),
  }
}

export function makePractice(e: Entry, s: Session, lines: { id: string; text: string }[]) {
  const practice = localPractice(e, s, lines)
  if (
    !practice ||
    !s.step ||
    !s.tried.trim() ||
    e.local ||
    e.chat.some((c) => c.probe?.guide === s.id) ||
    !e.guidance?.some((g) => g.id === s.id && g.at === s.at)
  )
    throw Error('这轮讨论还未保存，请先检查资料。')
  const { next, reference, calculation } = transferFor(practice.topic, practice.sources)
  const at = Math.max(Date.now(), (e.chat.at(-1)?.at ?? 0) + 1)
  const chat: Exchange = {
    question: s.question,
    at,
    answer: practice.guidance[1],
    provider: localProvider,
    version: e.version,
    source: practice.source,
    probe: { prompt: next, reference, calculation, revision: e.sourceRevision ?? 1, guide: s.id },
  }
  return { ...e, chat: [...e.chat, chat], draft: withHelp(e.draft ?? begin(e, false), 'hint') }
}

export type Exchange = Entry['chat'][number]
export type Calculation = NonNullable<NonNullable<Exchange['probe']>['calculation']>
export function labels(x: Calculation) {
  switch (x.kind) {
    case 'loop':
      return ['第二轮读取的下标', '第二轮结束时的累计值']
    case 'motion':
      return ['位移（米）', '路程（米）']
    case 'area':
      return ['定积分', '几何总面积']
    case 'share':
      return ['人数变化（人）', '参与率变化（百分点）']
  }
}
export function numbers(x: Calculation) {
  if (x.kind === 'loop') {
    const counts = [9, 4, 7, 3, 8, 5]
    return [x.a + 1, x.b + counts[x.a] + counts[x.a + 1]]
  }
  return x.kind === 'share' ? [x.b - x.a, x.b / 2 - x.a] : [x.a - x.b, x.a + x.b]
}
export function numeric(s: string) {
  const v = s.normalize('NFKC').replace(/−/g, '-').trim()
  return /^[+-]?(?:\d{1,6}(?:\.\d{1,6})?|\.\d{1,6})$/.test(v) ? Number(v) : null
}
export function outcome(x: Calculation, values: string[]) {
  const used = values.map(numeric)
  return labels(x).map(
    (label, i) => label + ' · ' + (used[i] === numbers(x)[i] ? '数值相符' : '再核对'),
  )
}

type Action =
  | { type: 'open' | 'later' | 'cancel' }
  | { type: 'answer'; text: string; usedHelp: boolean; values?: [string, string] }

export function usable(e: Entry, chat: Exchange) {
  return (
    !!chat.probe &&
    !e.local &&
    !e.verify &&
    !e.archived &&
    !chat.pending &&
    !e.attempts.at(-1)?.dispute &&
    !!chat.source &&
    chat.version === e.version &&
    chat.probe.revision === (e.sourceRevision ?? 1)
  )
}

// A self-check tied to one reply never replaces a student's own test or changes a mark.
export function stepAction(e: Entry, chat: Exchange, action: Action, now = Date.now()): Entry {
  const before = e.chat.filter((c) => c.at === chat.at)
  const p = chat.probe
  if (
    !p ||
    before.length !== 1 ||
    JSON.stringify(before[0]) !== JSON.stringify(chat) ||
    !usable(e, chat) ||
    p.submitted != null
  )
    throw Error('这次问答已经变化，请重新核对原文。')
  const changed = { ...p }
  if (action.type === 'answer') {
    if (p.opened == null || !action.text.trim() || action.text.length > 1200)
      throw Error('请打开题目，写下你的判断。')
    if (typeof action.usedHelp !== 'boolean') throw Error('请注明是否看过帮助。')
    if (p.calculation) {
      if (
        !action.values ||
        action.values.length !== 2 ||
        action.values.some((v) => v.length > 20 || numeric(v) == null)
      )
        throw Error('请分开填写两个数字，保留正负号。')
      changed.values = action.values
    }
    changed.response = action.text.trim()
    changed.usedHelp = action.usedHelp
    changed.submitted = now
    changed.due = ''
  } else if (action.type === 'open') {
    changed.opened ??= now
    changed.due = day(changed.opened)
  } else if (action.type === 'cancel') {
    if (p.opened != null) throw Error('已经打开的题请回到原疑问继续。')
    changed.due = ''
  } else {
    if (p.opened != null) throw Error('这道题已看过，不能作为未见题留到明天。')
    changed.due = addDays(day(now), 1)
  }
  return { ...e, chat: e.chat.map((c) => (c.at === chat.at ? { ...c, probe: changed } : c)) }
}

export function nextStep(items: Entry[], today: string) {
  for (const e of items) {
    const c = e.chat.find(
      (c) => c.probe?.submitted == null && !!c.probe?.due && c.probe.due <= today && usable(e, c),
    )
    if (c) return { e, c }
  }
}
