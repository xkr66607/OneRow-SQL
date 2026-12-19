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
write('README.txt', '\ufeff' + read('docs/beta42/pilot.md').replace(/^#+ /gm, ''))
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
console.log(out)
