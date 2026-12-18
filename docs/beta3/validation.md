# Beta 3 复测记录

2026-12-18 · [版本入口](../../README.md) · [操作实录](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.3/Shiwen-Demo-1.0.0-beta.3.mp4) · [评审取舍和首屏对照](review.md) · [数据约束](data.md)

## 执行环境和结果

使用自编课件、模拟课堂音源、合成作答与本机模型。没有上传私人作业或课堂原声。日期变化通过测试时钟或指定日期重放，不能作为学生真实隔日留存证据。

| 检查 | 本次实际结果 |
| --- | --- |
| 课程输入 | [检查器](../../tools/check-courses.mjs)核对 5 门、15 节、30 个例子、117 道题、30 个判断依据和 3 套记忆示例。线代每节 6 基础、3 综合、2 迁移。其他每节 5 题。版本为 2026.12.1。规则检查覆盖结构和部分答案条件，未获学科教师或出版社审定 |
| Kotlin | [核心测试](../../core/src/test/kotlin/cn/shiwen/core) 47/47，无跳过。覆盖课程资格、同日求助、旧题失效、复习延后、计时、撤销、来源追踪等 |
| Android | Android 15，API 35，x86_64 模拟器。常规运行 30 项中 29 通过、1 项模型环境条件跳过。模型用例随后单独接通 Ollama 运行成功。Android Lint 为 0 错误、12 提醒，主要涉及目标版本、依赖更新与存储空间估算 |
| 网页与网关 | Node 24.15.0。网页单元测试 43/43，网关 16/16。网页 TypeScript、Vite 和离线构建成功。构建工具对 lucide-react 的客户端模块标记给出提示，浏览器脚本未发现对应运行错误 |
| 浏览器 | Windows，Python Playwright 1.66.0，Chrome 159.0.8154.107 和 Edge 131.0.2903.70。下列 9 个浏览器脚本在两套浏览器中分别通过。每套含 125 次课程相关页面宽度检查和 80 次其他页面宽度检查，另有 6 种首页视口。窗口宽度检查不等于手指手感或读屏实测 |
| 个人资料 | 合成讲义圈选、精调、识字，确认选区外数字 915 未进入结果。多页 PDF、遮挡和实际录音控件。撤销最近误标可保留录音，网页快照仍需点保存 |
| 跨端与恢复 | 网页生成加密单课文件，安卓实际解密接续未交题，经 Compose 提交后回传网页。历史帮助记录保留，重复导入不新增。模拟器另用系统文件选择器保存、选回、解密和合并。网页整库恢复、删除再导入、同编号分叉、并发改动另测 |
| 网页覆盖升级 | 用已经发布的 [Beta 2.1 网页压缩包](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.2.1/Shiwen-Web-1.0.0-beta.2.1.zip)建旧站点，下载离线包并保存个人材料，切换版本后离线重开，原件仍可读。另模拟损坏缓存，按需补缺失资源 |
| 模型 | 网页与安卓均联调本机 `qwen2.5-coder:14b`。网页单问只发 1 个问题和 1 句，未选标志、课程名及口令均未进入回答或回执正文。安卓采用真实模型解释，换题草稿没有区分两个原始基数，由网关规则生成可复算版本并标出来源。DeepSeek 适配只测了模拟请求，没有调用付费接口 |

## 新同学怎么复现

先按[根目录说明](../../README.md)准备 Node、JDK 21 与 Android SDK。默认在仓库根目录使用 PowerShell。第一次需要联网安装依赖。测试脚本建议使用 Python 3.11 或更新版本。以下为 Windows 命令，已有虚拟环境可跳过创建步骤。

```powershell
node tools/check.mjs
npm --prefix web ci --ignore-scripts
npm --prefix web test
npm --prefix server test
npm --prefix web run build
.\gradlew.bat :core:test :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

### 两种浏览器

一个终端运行 `npm --prefix web run preview`。另一个终端设置测试环境。Chrome 或 Edge 使用本机已安装版本。每次测试使用隔离的页面上下文，不操作个人浏览器资料。

```powershell
python -m venv work/web-qa
$python = ".\work\web-qa\Scripts\python.exe"
& $python -m pip install playwright
& $python web/tests/academy.py --channel chrome
& $python web/tests/workshop.py --channel chrome
& $python web/tests/exchange.py --channel chrome
& $python web/tests/consent.py --channel chrome
& $python web/tests/browser.py --channel chrome
& $python web/tests/devices.py --channel chrome
& $python web/tests/bridge.py --channel chrome
& $python web/tests/upgrade.py --channel chrome
& $python web/tests/layout_report.py --channel chrome
```

换 Edge 时将 `chrome` 改成 `msedge`。最后两个脚本可以加 `--prior outputs/Shiwen-Web-1.0.0-beta.2.1.zip`，传入自己核对过的历史包，才能复现本轮旧版对照。未传历史包时，升级脚本模拟两个缓存版本，首页脚本只检查当前两种布局。

| 入口 | 重点观察 |
| --- | --- |
| [academy.py](../../web/tests/academy.py) | 三种直线关系、提示后退出重开、连点提交、隔日迁移与存疑处理、范围、限时交卷、仅错题、无依据的考试范围不乱猜 |
| [workshop.py](../../web/tests/workshop.py) | 房间切卡片后错位仍在、四次演奏、选定一对、同源标记、假设推翻、S2 返回与受限来源、导出提纲、项目删除 |
| [exchange.py](../../web/tests/exchange.py) | 写入和导入单门课、密码不一致、损坏、重复、含笔记选项、离线合并。独立运行时只测网页，设置下节环境变量才实际经过安卓 |
| [consent.py](../../web/tests/consent.py) | 拦截模拟网关，预览取消和另一页撤权没有 POST，重选确认后恰好发一次，回执不含未选原文，可单独清除 |
| [browser.py](../../web/tests/browser.py) | 精调、越界取消、选区 OCR、PDF、个人换题和整库备份 |
| [devices.py](../../web/tests/devices.py) | 拒绝麦克风、模拟输入、撤销标记、录课时长列表滚动后控制按钮仍可用，恢复与检索 |
| [bridge.py](../../web/tests/bridge.py) | 安卓个人文字导入、重复副本、并发编辑 |
| [upgrade.py](../../web/tests/upgrade.py) | 缓存迁移、摘要校验、按需重抓 |
| [layout_report.py](../../web/tests/layout_report.py) | 全新资料库，控制窗口宽高，检测首屏遮挡与实际点击路径 |

### Android 与双向接续

仅对专用的干净 Android 模拟器运行，使用模拟音源、关闭主机麦克风输入。替换下面的模拟器编号。调试版与发布版包名和数据隔离。不要在同一台模拟器并发运行多个 instrumentation 进程。启动前确认模拟器上没有需要保留的调试项目、个人录音或真实学习记录。

```powershell
$avd = "emulator-5584"
adb -s $avd install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s $avd install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $avd shell am instrument -w -r -e voiceFixture true -e silentMic true cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner
$env:SHIWEN_TEST_EMULATOR = $avd
& $python web/tests/exchange.py --channel chrome
Remove-Item Env:SHIWEN_TEST_EMULATOR
```

查看输出中的实际用例状态。普通的 `OK (30 tests)` 也可能包含跳过项。本次有 29 次状态 0 和 1 次假设不成立，后者指向 `DeviceChecks#modelConnection`。跨端脚本还须看到 `web file loaded by Android`。没有这行，不能将网页自测计为双向连通。

### 可选的真实模型

启动自己信任的 Ollama 服务，先确认目标模型已经安装。两条命令分别创建临时本地网关，不需要把个人 API 密钥交给测试脚本。安卓与浏览器脚本分开运行。

```powershell
node tools/test-local.mjs $avd qwen2.5-coder:14b --pair
& $python web/tests/local_model.py --model qwen2.5-coder:14b --channel chrome
```

### 下一次必须在真实环境做的事

- 普通安卓手机与 iPhone Safari，系统字体、读屏、触觉、旋转、锁屏、低电量与系统回收。桌面浏览器模拟触摸无法判断真机体验。
- 学生自主试用，隔天和两周后回访。记录求助、放弃、独立复测的分母，不把脚本日期推进当作真实随访。见[试用方案](../pilot.md)。
- 邀请学科教师复核教材版次、题意、依据与错误反馈。题库扩展前先复查现有薄弱题，不把通用章节当作校方范围。
- 多租户、付费网关、云端存储、团队协作、学校数据接入都需要单独的权限、成本和数据保留验证。本次未进行第三方安全测评。
