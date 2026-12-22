// Create a fresh, offline review pack. Contains no participant records or account data.
import { readFileSync, writeFileSync, mkdirSync, realpathSync, lstatSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { createHash } from 'node:crypto'
import { strict as assert } from 'node:assert'

const repo = realpathSync(fileURLToPath(new URL('../', import.meta.url)))
const read = (name) => readFileSync(join(repo, name), 'utf8')
const version = JSON.parse(read('web/package.json')).version
assert.match(version, /^[a-z0-9.-]+$/)
const parent = join(repo, 'outputs')
mkdirSync(parent, { recursive: true })
assert.ok(!lstatSync(parent).isSymbolicLink() && realpathSync(parent) === parent)
const out = join(
  parent,
  'Shiwen-Pilot-' + version + '-' + new Date().toISOString().replace(/[:.]/g, '-'),
)
mkdirSync(out)
const write = (name, text) => writeFileSync(join(out, name), text, { encoding: 'utf8', flag: 'wx' })
const data = read('courses/linear.json')
const { lessons } = JSON.parse(data)
assert.equal(lessons.length, 7)
assert.equal(lessons.flatMap((l) => l.questions).length, 77)
assert.equal(lessons.flatMap((l) => l.questions).filter((q) => q.basis).length, 14)
const revision = createHash('sha256').update(JSON.stringify(lessons)).digest('hex')
const json = JSON.stringify({ revision, lessons }).replaceAll('<', '\\u003c')
write(
  'linear-review.html',
  read('tools/teacher-review.html')
    .replace('__VERSION__', version)
    .replace('__DATA__', () => json),
)
const headings = (file) => read(file).replace(/^#+ /gm, '').replaceAll('**', '')
write('README.txt', '\ufeff' + headings('docs/beta5/field-kit.md') + '\n' + headings('docs/beta42/pilot.md'))
write('practice-board.html', read('tools/practice-board.html'))
write('october.csv', `编号,类别,交易日期,费用,方向
B5,印刷,2026-10-02,16.20,付
T4,交通,2026-10-15,7.36,付
B6,印刷,2026-10-18,2.53,退
T4,交通,2026-10-15,7.36,付
B7,印刷,2026-09-30,64.00,付`)
write('november.csv', `amount;date;category;ticket
14.10;2026-11-03;海报;P21
10.07;2026-11-09;交通;T08
-4.61;2026-11-10;海报;P22
2.00;2026-11-31;打印;C16
8.00;2026-11-15;设备;R31
10.07;2026-11-09;交通;T08
5.00;2026-11-16;设备;R31`)
write('lab.vtt', `WEBVTT

00:00:02.000 --> 00:00:06.000
The lab opens at night.

00:00:07.000 --> 00:00:11.000
Bring your blue notebook.
`)
write('loop.txt', `fees = [8, 2, 9, 5, 1, 7]
total = 34
for pos in range(1, 4):
    total -= fees[pos]
print(total)
`)
write('library.txt', `甲　夜读观察表，第 2 页
周二 20 时，我们在图书馆二楼清点了 100 个可用座位，其中 60 个有人。这个时点的座位使用率是 60%。

乙　读书社简报，第 1 页
根据夜读观察表第 2 页，周二 20 时图书馆二楼的座位使用率为 60%。我们准备据此讨论是否需要更多插座。

丙　一次自拟采访，第 1 页
我周三 20 时到图书馆二楼找插座，连续看了 12 个靠窗座位，只有两个既空着又能充电。其他区域我没有查看。
`)
write('answer-key.txt', `请先独立做一遍。以下依据只适用于这批自写材料。

高数　先看收敛区间内部和外部，再将两个端点分别代回原级数。只知道半径不能判定端点。

板书　从 0 到 2，第一版在 0.5 处过零，定积分 2，几何面积 2.5。第二版在 1.5 处过零，定积分 −2，几何面积仍为 2.5。只改积分终点至 4，第一版 12 和 12.5，第二版 4 和 8.5。

月报　交通只算一次 7.36。十月只取正数会得到 23.56，算入退款后 21.03。十一月按金额正负号，第 2、3、4 行合计 19.56。11 月没有 31 日。两条 R31 金额不同需先核实，T08 重复只算一次。可另将第一笔 14.10 改成 12.10，预期降到 17.56。

循环　依次为 32、23、18。终点为 5 会再减去下标 4 的元素 1，得到 17。

跟读　第一句是 nine，意为九点。时间轴从点击开始计，先核对手机开始拍摄的偏移。

资料　甲和乙只有一次清点。丙是独立经历，日期、位置和能否充电的条件均不同。不能把 12 个座位同原来的 100 个合并计算。撤回丙后，单靠前两条不能推算充电座位短缺程度。
`)
const participants = Array.from({ length: 6 }, (_, i) => 'P0' + (i + 1))
function csv(name, headers, rows) {
  const labels = headers.split(' ')
  function cell(s) {
    return '"' + s.replaceAll('"', '""') + '"'
  }
  const data = [
    labels,
    ...rows.map((row) => {
      assert.ok(row.length <= labels.length)
      return [...row, ...Array(labels.length - row.length).fill('')]
    }),
  ]
  write(name, '\ufeff' + data.map((row) => row.map(cell).join(',')).join('\r\n') + '\r\n')
}
csv(
  '01-first-use.csv',
  '匿名编号 计划节点 实际日期 版本 设备 同意参与 五秒后自述去标识 是否提到原文 是否提到卡点 是否提到独立再做 首次点击 入口秒数 是否独立保存 保存秒数 手填项数 回退次数 帮助或未完成原因',
  participants.map((id) => [id, 'D0']),
)
csv(
  '02-paired.csv',
  '匿名编号 计划节点 建议顺序 建议工具 建议材料 实际日期 实际顺序 实际工具 实际材料 版本 任务类别 同意发模型 入口秒数 定位是否成功 定位秒数 手填项数 回退次数 尝试已写 帮助方式 提示有用性 核对原文成功 是否提前看题 中断及原因',
  participants.flatMap((id, i) =>
    [0, 1].map((k) => [
      id,
      'D1',
      String(k + 1),
      (i + k) % 2 ? '拾问' : '惯用工具',
      (Math.floor(i / 2) + k) % 2 ? 'B' : 'A',
    ]),
  ),
)
csv(
  '03-return.csv',
  '匿名编号 计划节点 任务 关联材料 实际日期 版本 预约或自愿 到场 未到场原因 题号 首见时间 交卷时间 真实跨日 与先前练习是否不同 提前见题 本人报告帮助 观察到帮助 独立提交 数值检查 人工答案核对 人工理由核对 复核分歧 勘误定位正确 无关记录未改 缺测原因',
  participants.flatMap((id) =>
    [
      ['D2', '未见情境', 'A'],
      ['D2', '未见情境', 'B'],
      ['D5', '复核勘误', ''],
      ['D14', '新情境', 'A'],
      ['D14', '新情境', 'B'],
    ].map((plan) => [id, ...plan]),
  ),
)
csv(
  '04-phone.csv',
  '任务 期望 真机型号 系统 版本 网络 权限 开始时间 结束时间 手填项 回退次数 是否通过 首个阻碍 证据编号 修订后复测',
  [
    ['首次使用', '五秒自述与点击位置独立记录'],
    ['拒绝相机与录音权限', '可改用文字，不会自动启用另一种采集'],
    ['课堂音频标记', '标记时间可回跳，检查实际听感和延迟'],
    ['非首章照片或讲义', '本人圈选并复核原句，重开仍能定位'],
    ['打开键盘与放大字体', '可看见输入内容及按钮，记录遮挡和误触'],
    ['断网后转后台再返回', '已保存的尝试可恢复，模型不会补发'],
    ['人工取消模型请求', '取消预览不发送，已发请求另记送达情况'],
    ['重新启动本机网关', '过期连接不再发送，凭新码重新绑定'],
    ['次日独立换题', '题面未先出现，理由与帮助分开记录'],
    ['覆盖升级前后', '备份后用原签名升级，核对原问题与附件'],
  ],
)
csv(
  '05-contributions.csv',
  '建议职责 实际负责人内部代号 真实任务 起止日期 可核对的交付物 版本或记录号 复核方式 复核结果 尚缺证据',
  ['同意与观察', '内容与教师沟通', '设备与断网', '版本与数据核对'].map((s) => [s]),
)
csv(
  '06-recheck.csv',
  '场景 日期 应用版本 设备 权限与网络 首次结果 改变的条件 新结果 是否恢复 首个问题 复查状态',
  ['跨班换课', '板书暂停', '月报换表', '两版跟读', '原件撤回', '个人档案', '改变循环终点'].map((name) => [name]),
)
console.log(out)
