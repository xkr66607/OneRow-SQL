// Pure, shared by the web client and the gateway. No accounts, keys or network calls.
// Randomness varies the numbers in an exercise and is never used for authentication.
function drawNumber(lo, hi) {
  if (hi == null) return Math.floor(Math.random() * lo)
  return lo + Math.floor(Math.random() * (hi - lo))
}

import { missingAmount } from './evidence.mjs'

// Recognise a single indexed accumulation, never run or infer the value of user code.
const cLoop =
  /\bfor\s*\(\s*(?:int\s+)?([a-zA-Z_]\w{0,31})\s*=\s*(\d{1,3})\s*;\s*\1\s*<\s*(\d{1,3})\s*;\s*(?:\+\+\s*\1|\1\s*\+\+)\s*\)\s*\{?\s*[a-zA-Z_]\w{0,31}\s*\+=\s*[a-zA-Z_]\w{0,31}\s*\[\s*\1\s*\]\s*;/
const pythonLoop =
  /\bfor\s+([a-zA-Z_]\w{0,31})\s+in\s+range\s*\(\s*(?:(\d{1,3})\s*,\s*)?(\d{1,3})\s*\)\s*:\s*[a-zA-Z_]\w{0,31}\s*\+=\s*[a-zA-Z_]\w{0,31}\s*\[\s*\1\s*\](?!\s*[-+*/%.\[])/
function indexedLoop(evidence, prompt) {
  if (
    !/程序|循环|跟踪|数组|下标|索引|越界|旧值|赋值|覆盖|替换|累加|清空|重置|只保留|清零|for\s*[( ]|\+=|range\s*\(/i.test(
      prompt,
    )
  )
    return false
  const match = cLoop.exec(evidence) || pythonLoop.exec(evidence)
  return !!match && Number(match[2] || 0) < Number(match[3])
}
export function loopFocus(task) {
  if (
    task.mode !== 'diagnose' ||
    !indexedLoop(
      task.sources
        .map((s) => s.text)
        .join(' ')
        .normalize('NFKC'),
      task.question + ' ' + task.attempt,
    )
  )
    return ''
  if (/覆盖|替换|赋值|重置|只剩|只保留|清空|清零|丢掉|丢了|舍弃|初始值|旧值/.test(task.attempt))
    return 'update'
  if (/下标|索引|越界|第[一1](?:个|项|次|周|天|件)|[1一]\s*开始/.test(task.attempt)) return 'index'
  return ''
}
const hints = {
  loop: [
    '把下标和累计值分两列',
    '先只走第一轮。循环变量指向哪个元素，更新前累计量是多少？',
    '每一轮写下下标、读到的元素、更新前和更新后的值，再移动下标。',
    '这里的 += 表示用原有数值加上读到的元素，再保存新值。初值也参与计算。下标从循环指定的起点走到上界之前，仍要核对每次访问是否在数组范围内。',
  ],
  integral: [
    '先分清两种面积',
    '先找横轴的位置。给下方的那一块记数时，几何面积和定积分分别该用什么符号？',
    '沿横轴从左到右，每块先写两个量，一列保留符号，一列只看大小。',
    '求定积分时下方取负，上方取正。求几何总面积时两块都按大小相加。',
  ],
  travel: [
    '区分位移和路程',
    '先画一条数轴。你记下的是终点相对起点的位置，还是每一段走了多远？',
    '先标出起点和正方向。终点在哪一侧？若还不知道，单凭步数能判断吗？',
    '沿一维直线，位移是终点坐标减起点坐标。路程要把每段走过的长度相加。',
  ],
  share: [
    '先核对分母',
    '你比较的是人数还是占比？两次可以参加的总人数相同吗？',
    '把每次的参与人数和总人数写成分数。缺少分母时先说明还缺什么。',
    '人数变化看人数之差，占比变化看两个百分数相差多少个百分点。分母变大时，人数增加而占比下降也可能成立。',
  ],
}

// Only respond to words actually written by the learner. Do not assign a misconception.
const firstSteps = [
  [
    'loop',
    /覆盖|替换|赋值|重置|只剩|只保留|清空|清零|丢掉|丢了|舍弃|初始值|旧值/,
    '把第一次更新前的值换成另一个数。读到的元素不变，这次更新的结果会跟着变吗？',
  ],
  [
    'loop',
    /下标|索引|越界|第[一1](?:个|项|次|周|天|件)|[1一]\s*开始/,
    '先别按第几项来猜下标。第一次进入循环体时，方括号里的变量取值由哪一步决定？',
  ],
  [
    'integral',
    /绝对值|绝对号|取正|去掉负号|变成正|变为正|变成了正|负变正|abs\s*\(|[|｜][^|｜\n]{1,40}[|｜]/iu,
    '你是在积分前还是积分后取绝对值？先看横轴下方的部分，这两种做法保留的符号一样吗？',
  ],
  [
    'integral',
    /奇函数|对称|抵消|相消|正负相抵/iu,
    '先看两块能否抵消。把下方那块绕横轴翻到上面，几何大小和带符号的值分别会怎么变？',
  ],
  [
    'integral',
    /相加|加起来|加在一起|求和|直接加|加法|加到一起|合计/iu,
    '把图沿横轴分成两块。你相加时，给下方的那一块留了哪个符号？',
  ],
  [
    'travel',
    /来回|返回|折返|往返|反向|转向|掉头|调头|回到|原路|返程/iu,
    '在往返的例子里，把去的方向设成正方向，回来那段在算位移和算路程时各用什么符号？',
  ],
  [
    'share',
    /总数|基数|分母|总人数|总量|两组人数|全班人数/iu,
    '先核对统计范围。分别写出两次计算的分母，再看它们统计的是同一类人吗？',
  ],
]
export function localHints(topic, attempt) {
  const steps = [...hints[topic]]
  const match = firstSteps.find(([family, pattern]) => family === topic && pattern.test(attempt))
  if (match) steps[1] = match[2]
  return steps
}

// Authorise a hand-written concept only when the selected evidence AND the student's
// question support it. A model cannot specify the family, numbers, key or assessment.
export function concept(task) {
  if (task.mode !== 'diagnose') return null
  const evidence = task.sources
    .map((x) => x.text)
    .join(' ')
    .normalize('NFKC')
  const prompt = task.question + ' ' + task.attempt
  if (missingAmount(task)) return null
  if (indexedLoop(evidence, prompt)) return 'loop'
  if (
    /位移|速度积分|路程|运动方向/.test(evidence) &&
    /位移|来回|折返|路程|速度|变向/.test(prompt) &&
    /积分|方向|变向|折返|往返/.test(evidence)
  )
    return 'travel'
  if (
    /(?<!不)定积分|有向面积|[∫]/.test(evidence) &&
    /面积|横轴|正负|带方向|上下方/.test(evidence) &&
    /面积|定积分|三角形|横轴|正负/.test(prompt)
  )
    return 'integral'
  if (
    /(?:参与|参加|出勤|到课|报名|到场|合格|通过|入选)(?:人数|者|了)|\d+\s*人/.test(evidence) &&
    /(?:参与|参加|到课|出勤|到场|合格|通过|入选)率|占比|百分比/.test(evidence) &&
    /人数|总数|分母|比例|率|占比|矛盾|冲突|增长/.test(prompt)
  )
    return 'share'
  return null
}
const concepts = {
  loop: '请学生跟踪第一次循环实际读取的位置或更新前的值。从他们的尝试里挑其中一个。只用中文文字，不写代码、运算符、数字或下标值。不要泛问有什么依据、哪行代码。',
  integral:
    '只追问学生如何处理横轴两侧区域的符号差异。提及绝对值时问取绝对值的时机，提及相加时问相加前如何标记。不要告诉学生具体符号、正负规则或两块能否抵消，即使原句给出了答案。',
  travel:
    '用学生明确给出的动作提问。若没有明确往返，不得假定有去程、回程、掉头或终点在原处，只问所选正方向与终点相对起点的位置。禁止在问句中说方向相反、相同或告诉学生某段取何符号。',
  share: '只追问如何找到并对齐两次的分母、总人数或统计范围。别提示变化趋势，不猜数据，不问月份。',
}
export function hintSpec(task) {
  const type = concept(task)
  if (!type) return ''
  return [
    '本题由程序另行生成换题及参考。next 和 reference 必须是空字符串。',
    '学生尝试可能有误，不能当作事实。answer 只写一个中文问句，以问号结尾。提取 attempt 的一个具体动作，追问需要核对的条件。不要先给陈述句、计算式、数值、结论或定义，不回答原题。不要虚构条件，不要讲明关键步骤再问。直接问做法，使用“你会怎样……”“请先比较……”，避免责备。引用编号只放 citations 里。',
    '教学注意点（不作原文引用）' + concepts[type],
    loopFocus(task) === 'update'
      ? '只问换掉原有的值会怎样，不要索引提示。'
      : loopFocus(task) === 'index'
        ? '只问第一次访问的下标怎么从循环初值确定，不要追问总和。'
        : '',
  ].join('')
}
export function transferFor(topic, sources) {
  // Do not require calculus to resolve a question about a one-dimensional path.
  const hasIntegral = sources.some(({ text }) =>
    /速度积分|(?<!不)定积分|∫|对速度.{0,5}积分/u.test(text),
  )
  return computedQuestion(topic, drawNumber, hasIntegral)
}

export function computedQuestion(type, draw = drawNumber, hasIntegral = true) {
  if (type === 'loop') {
    const a = draw(1, 5),
      b = draw(2, 37)
    const tray = [9, 4, 7, 3, 8, 5]
    const first = b + tray[a]
    return {
      calculation: { kind: 'loop', a, b },
      next:
        '六个托盘的件数为 [9, 4, 7, 3, 8, 5]，下标从 0 开始。已有 ' +
        b +
        ' 件，从下标 ' +
        a +
        ' 开始逐盘往后累加，每轮读一盘。第二轮读取的下标是多少？这轮结束时共有几件？',
      reference:
        '第一轮读下标 ' +
        a +
        '，共有 ' +
        b +
        ' + ' +
        tray[a] +
        ' = ' +
        first +
        ' 件。第二轮读下标 ' +
        (a + 1) +
        '，共有 ' +
        first +
        ' + ' +
        tray[a + 1] +
        ' = ' +
        (first + tray[a + 1]) +
        ' 件。',
    }
  }
  if (type === 'share') {
    // In one branch the denominator grows faster. In the other the share rises too.
    const a = 8 * draw(3, 10)
    const b = 2 * a + (draw(2) ? -1 : 1) * 2 * draw(2, 10)
    const diff = b / 2 - a
    return {
      calculation: { kind: 'share', a, b },
      next:
        '上学期有 100 名符合条件的同学，其中 ' +
        a +
        ' 人参加了讲座。本学期符合条件的有 200 人，参加的有 ' +
        b +
        ' 人。人数和参与率分别比上学期变化多少？增加记正，减少记负。',
      reference:
        '人数变化为 ' +
        b +
        ' − ' +
        a +
        ' = ' +
        (b - a) +
        ' 人。两次参与率是 ' +
        a +
        '/100 = ' +
        a +
        '% 和 ' +
        b +
        '/200 = ' +
        b / 2 +
        '%，相差 ' +
        diff +
        ' 个百分点。两个学期的分母不同。',
    }
  }
  if (type !== 'travel' && type !== 'integral') throw Error('Unknown learning objective')
  const a = draw(2, 10)
  let b = draw(1, 10)
  if (a === b) b += 1
  // Move between a graph and a path. The two measures diverge even without full cancellation.
  if (type === 'integral' || !hasIntegral)
    return {
      calculation: { kind: 'motion', a, b },
      next:
        '机器人沿直线先向右行进 ' +
        a +
        ' 米，再向左行进 ' +
        b +
        ' 米。向右为正。相对起点的位移和走过的总路程分别是多少米？',
      reference:
        '向左的一段取负。位移 = ' +
        a +
        ' − ' +
        b +
        ' = ' +
        (a - b) +
        ' 米。路程按每一段的长度累计，为 ' +
        a +
        ' + ' +
        b +
        ' = ' +
        (a + b) +
        ' 米。',
    }
  return {
    calculation: { kind: 'area', a, b },
    next:
      '在同一区间内，曲线与横轴围成的图形分为两块。横轴上方的几何面积为 ' +
      a +
      '，下方的几何面积为 ' +
      b +
      '。从左向右积分，定积分与几何总面积分别是多少？',
    reference:
      '横轴下方计入定积分时带负号。定积分为 ' +
      a +
      ' − ' +
      b +
      ' = ' +
      (a - b) +
      '。几何面积都非负，合计 ' +
      a +
      ' + ' +
      b +
      ' = ' +
      (a + b) +
      '。',
  }
}
