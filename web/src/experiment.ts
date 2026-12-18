// Every interaction works without a network. Units are shown next to the values.
export type Axis = [
  label: string,
  min: number,
  max: number,
  start: number,
  step?: number,
  options?: string[],
]
export const controls: Record<string, Axis[]> = {
  lin1: [
    ['系数 a', 0, 3, 2],
    ['常数 b', 1, 4, 3],
  ],
  lin2: [['横向倍数 k', 1, 3, 2]],
  lin3: [['第二列纵坐标 k', -1, 2, 1, 0.5]],
  lin4: [
    ['u 的系数', -2, 2, 1],
    ['v 的系数', -2, 2, 2],
  ],
  lin5: [
    ['主元数 r', 1, 3, 2],
    ['增广末行', 0, 1, 0, 1, ['0 = 0', '0 = 1']],
  ],
  lin6: [
    ['横向倍数 k', -2, 3, 2],
    ['向量的横坐标 x', -1, 1, 1],
  ],
  lin7: [
    ['交叉项系数的一半 k', -2, 2, 0.5, 0.5],
    ['测试方向', 0, 1, 0, 1, ['(1, −1)', '(1, 1)']],
  ],
  cal1: [['间距 h', -1, 1, 0.8, 0.05]],
  cal2: [['接近量 h', -1, 1, -0.6, 0.05]],
  phy1: [
    ['坡度 tan θ', 0, 1, 0.3, 0.05],
    ['静摩擦系数 μₛ', 0.1, 0.8, 0.4, 0.05],
  ],
  phy2: [['转化为内能 / J', 0, 50, 10, 5]],
  soc1: [['比较口径', 0, 1, 0, 1, ['百分点', '相对增幅']]],
  soc2: [['证据能支持哪句', 0, 2, 0, 1, ['人数增加', '全因迁移', '人均收入上升']]],
  os1: [['执行到第几步', 0, 5, 2]],
  os2: [
    ['执行到第几步', 0, 6, 4],
    ['调度方式', 0, 1, 0, 1, ['交错执行', '整段加锁']],
  ],
}
export function normalize(id: string, values: number[]) {
  return (controls[id] || []).map(([, min, max, start, step = 1], i) => {
    let v = values[i]
    if (!Number.isFinite(v) || v < min - 1e-8 || v > max + 1e-8) v = start
    return +(Math.round((v - min) / step) * step + min).toFixed(3)
  })
}
const fmt = (x: number) => Number(x.toFixed(2))
export function counter(step: number, locked: boolean) {
  const ops = locked ? [0, 0, 0, 1, 1, 1] : [0, 1, 0, 1, 0, 1]
  const sequence = [0, 0],
    local = [-1, -1]
  let shared = 0,
    detail = '初始状态'
  for (const who of ops.slice(0, step)) {
    const n = sequence[who]++
    detail = (who ? 'B' : 'A') + [' 读取了 ', ' 局部加一得到 ', ' 写回 '][n]
    if (!n) local[who] = shared
    else if (n === 1) local[who]++
    else shared = local[who]
    detail += local[who]
  }
  return { shared, detail, local }
}
export function observe(id: string, values: number[]) {
  const [a, b] = normalize(id, values)
  switch (id) {
    case 'lin1': {
      const y = (b - 2) / (a - 1)
      return {
        headline: a === 1 ? (b === 2 ? '重合 · 无穷多解' : '平行 · 无解') : '相交 · 唯一解',
        text:
          '消去 x 后得到 ' +
          (a - 1) +
          'y = ' +
          (b - 2) +
          '。' +
          (a === 1
            ? b === 2
              ? '两条约束完全一样。'
              : '左边为零，右边不为零。'
            : '交点为 (' + fmt(2 - y) + ', ' + fmt(y) + ')。'),
      }
    }
    case 'lin2':
      return {
        headline: 'ABv = (' + 2 * a + ', 1)　 BAv = (2, ' + a + ')',
        text:
          'v = (1, 2)。A 把横坐标乘以 ' +
          a +
          '，B 交换两坐标。' +
          (a === 1 ? '现在 A 是单位矩阵。' : '先换后伸与先伸后换的结果不同。'),
      }
    case 'lin3':
      return {
        headline: 'det = ' + fmt(2 * a - 1) + '　面积 = ' + Math.abs(2 * a - 1),
        text:
          '列向量 (2,1)、(1,' +
          a +
          ')。' +
          (2 * a === 1
            ? '两向量共线，矩阵不可逆。'
            : (a > 0.5 ? '逆时针' : '顺时针') + '，面积取行列式绝对值。'),
      }
    case 'lin4':
      return {
        headline: '合向量 = (' + (a + b) + ', ' + b + ')',
        text:
          'u = (1,0)，v = (1,1)。' +
          (a === 2 && b === 1
            ? '正好得到 (3,1)。两个方向独立，表示唯一。'
            : '试着配出 (3,1)。先看谁能改变纵坐标。'),
      }
    case 'lin5':
      return {
        headline: b ? '无解' : a === 3 ? '唯一解' : '无穷多解',
        text:
          '未知数 3 个，两种秩分别为 ' +
          a +
          ' 和 ' +
          (a + b) +
          '。' +
          (b ? '末行给出矛盾，不能套用自由变量判据。' : '相容，自由变量有 ' + (3 - a) + ' 个。'),
      }
    case 'lin6':
      return {
        headline: 'v = (' + b + ', 1)　 Av = (' + a * b + ', 1)',
        text:
          'A = diag(' +
          a +
          ', 1)。' +
          (b === 0 || a === 1
            ? 'Av = v，因此 v 是特征向量，λ = 1。'
            : '纵坐标没变，横坐标变了，无法用一个倍数表示。'),
      }
    case 'lin7':
      return {
        headline:
          'q = ' +
          fmt(2 + (b ? 2 : -2) * a) +
          '　' +
          (Math.abs(a) < 1 ? '正定' : Math.abs(a) === 1 ? '半正定' : '不定'),
        text:
          'q = x² + 2kxy + y²。第一顺序主子式为 1，第二个为 ' +
          fmt(1 - a * a) +
          '。单个正值不足以证明正定。',
      }
    case 'cal1':
      return {
        headline: a ? '割线斜率 = ' + fmt(2 + a) : '切线斜率 = 2',
        text: a
          ? '固定 P(1,1)，到 Q 的平均变化率为 2 + h。分别从两边靠近。'
          : '两点重合，原差商无定义。2 是两侧极限共同给出的切线斜率。',
      }
    case 'cal2':
      return {
        headline: a ? '差商 = ' + Math.sign(a) : '原点不可导',
        text: a
          ? '|h| / h 在' + (a < 0 ? '左边恒为 −1。' : '右边恒为 1。') + '跨过零点再比较。'
          : '虽然图像连续，两边的斜率却不同。',
      }
    case 'phy1':
      return {
        headline: a > b ? '开始下滑' : a === b ? '临界静止' : '保持静止',
        text:
          '倾角约 ' +
          fmt((Math.atan(a) * 180) / Math.PI) +
          '°。所需摩擦力与支持力之比为 ' +
          a +
          '，最大静摩擦力与支持力之比为 ' +
          b +
          '。',
      }
    case 'phy2':
      return {
        headline: '末动能 ' + (50 - a) + ' J · 速度约 ' + fmt(Math.sqrt(100 - 2 * a)) + ' m/s',
        text: '1 kg 物块下降 5 m，g = 10 m/s²。减少的 50 J 势能分给动能和内能，忽略其他能量转移。',
      }
    case 'soc1':
      return {
        headline: a ? '相对增长约 1.33%' : '上升 0.89 个百分点',
        text:
          (a ? '(67.89 − 67.00) ÷ 67.00 ≈ 1.33%。' : '67.89% − 67.00% = 0.89 个百分点。') +
          '比较 2024 和 2025 年末全国常住人口城镇化率。',
      }
    case 'soc2':
      return {
        headline: a ? '证据不足' : '材料直接支持',
        text: [
          '两个年末相比，全国城镇常住人口增加 1,030 万人。',
          '还需迁移、自然增减和统计区域调整等信息。',
          '人口总数无法单独推出收入变化，需要相同口径的收入资料。',
        ][a],
      }
    case 'os1':
      return {
        headline: [
          '两个入口各自运行',
          'A 调入 f(2)',
          'B 调入 f(9)',
          'A 在 f 中调用 g',
          'B 从 f 返回',
          'A 从 g 回到 f',
        ][a],
        text: [
          '同一个进程，共用 f 的代码。',
          'A 保存参数和返回位置。',
          'B 的局部值 9 不会覆盖 A 的 2。',
          'A 的下一层要回到自己的 f。',
          'B 弹出自己的栈帧，A 的 g 仍在。',
          'A 恢复的是自己的参数 2。隔离调用进度不等于内存绝对隔离。',
        ][a],
      }
    case 'os2': {
      const { shared, detail } = counter(a, !!b)
      return {
        headline: detail + ' · 共享值 ' + shared,
        text:
          a === 6
            ? b
              ? '整段互斥，两次修改都生效。'
              : '两个线程都读到旧值 0，后一次写回覆盖了前一次。'
            : '每次加一包含读、改、写三步。先预测共享结果，再推进一步。',
      }
    }
    default:
      return { headline: '', text: '' }
  }
}
