# Beta 4 与 4.1 验证记录

日期为 2026-12-19。验证人是开发侧，均使用虚构、自编或合成的测试材料。浏览器数据目录和测试账号独立。没有访问学号、真实访谈或班级资料。[可用范围](coverage.md) · [内部评分和模型误差](review.md) · [数据与权限](data.md) · [安装包和视频](https://github.com/xkr66607/OneRow-SQL/releases/tag/shiwen-v1.0.0-beta.4.1)

## 4.1 补测

网页规则 111 项、Kotlin 规则 101 项、服务端 21 项通过。下方 Beta 4 表格保留首次发布时的数字和环境，避免把两轮执行重复计数。公开站与安装包的实测结果另见[补丁发布记录](https://github.com/xkr66607/OneRow-SQL/releases/tag/shiwen-v1.0.0-beta.4.1)。

- [两端都改过笔记](notes.md)。旧版单次追加能防止末尾再次重复，双向传回时仍会把本机的那一份再加一次。新旧端文件互通按导入方向实测了 Beta 4 → 4.1。新版读入后可以按节核对并撤销选择。双向往返与重复导入采用两个新版端验证。新增[双窗口连续实录](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.1/Shiwen-Notes-1.0.0-beta.4.1.mp4)长 47.72 秒，1664 × 936、H.264、25 fps。两个独立站点的移动网页均用 Chrome，脚本传递同一份本机文件，没有登录或蓝牙传输。编码后完整解码通过。
- [按课离线学习](../../web/tests/offline_study.py)。在公开 Beta 4 网页用 Chrome 与 Edge 先打开「分层、合并与辛普森悖论」，选五章期中卷，保留自制短片和 SRT。断网关页重开后在讲义批注、循环回听 7.2 至 10.2 秒、留下插题错答，做五题并在第三题关页再开。四题数值正确。入口流量那题填 3.875，回看解析应把 50 人次除以 10 分钟。由题回到原批注。先取消移除再确认，IndexedDB 媒体副本数从 1 保持 1，再降为 0。再开页面仍有五条作答、章节批注、时间点、五句字幕和插题错答。全过程未观察到上传请求。
- [安卓交互测试](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt)。中途一轮 53 项测试有 3 项未通过按钮可见性断言，涉及个人路线、循环预测和日程拆步。这三项在当时安装的相同 APK 单独重跑均通过，首次失败未能稳定复现。改为等到重排已落盘且对话框消失，核对调整历史仅增加一次。两处输入框和下一步操作一起滚入视野。加入软键盘可见性检查，禁止测试在填完后替用户额外滚动寻找这两个按钮。三项带 `imeFixture` 单独复测通过。仍需不同厂商输入法和真人真机测试。
- 合并三段短笔记的试验发现，固定四行高的网页输入框会把最后一段放到内部滚动区域。增加随内容增长的高度，长笔记仍在输入框内滚动。复测额外比较 `scrollHeight` 和 `clientHeight`，防止文字仍在但不可见。

<p align="center"><img src="offline-notes.png" width="260" alt="移除视频副本后，短片字幕、笔记、时间和此前插题作答仍能查看"></p>

## Beta 4 环境与结果

| 项目 | 环境 | 本次实际结果 |
| --- | --- | --- |
| 构建 | Windows、Node 24.15.0、JDK 21.0.12、Gradle 8.13、API 35 | 网页 TypeScript 与生产打包通过，离线资源 69 个基础文件、217 个可选文件。Android Lint 0 错误、8 条警告，含依赖版本、存储空间提示及保留写盘结果的 SharedPreferences 调用 |
| 规则与服务 | Web Node 测试、Kotlin JVM 测试与 Node 服务端测试 | 分别 109、99、21 项通过。测试数量不能合并推断需求完成率 |
| 浏览器 | Python 3.13.3，Playwright 1.66.0，Chrome 159.0.8154.107 和 Edge 131.0.2903.70 | 两端各 28 组主要流程，含从 Beta 3 更新、课堂、精听、独立自测、共读撤权、加密稿并发、保密夹、研究写作和小屏回跳。浏览器移动视口使用模拟触控 |
| Android | x86_64、API 35、关闭主机麦克风、飞行模式 | 52 项设备测试中 50 项通过，真实网关和跨端共读两项条件跳过（状态码 -4）。带本地服务分别补跑通过。独立空模拟器另测首次离线安装，答错、遮住原词重写、保留错误、重启后只出一道到期题，交卷才显示上次错误。用模拟器时区切换日期 |
| 双端接续 | 专用模拟器、临时共读账号、独立浏览器 | 浏览器发布 v1，Android 离线修改，浏览器写 v2，安卓处理冲突发布 v3，网页读回。另测 Web → Android → Web 的单课文件，重复合并新增 0 条。口令错误和修改后的文件被拒 |
| 真实本地模型 | Ollama，qwen2.5-coder:14b | 网页确认后发送所选一句，复核存疑回答没有再发请求。原句翻译为「增加样本量不能消除选择偏差。」安卓取 S2、S3 解释基期，生成 200、250、300 三值的变式，环比 20%、同比 50%。较早一次生成缺少不同基期，走了明确标记的规则回退。未调用 DeepSeek 付费服务 |
| 录屏 | 1664 × 936 画面中嵌 390 × 844 网页，25 fps，H.264 | 首课 36.60 秒、个人讲义 59.88 秒、研究引用 48.60 秒，三段各自连续，编码后完整解码复查。均为无声脚本实录。前两段使用浏览器时钟模拟次日，非真人跨日试用 |

### 复测中暴露的问题

1. 原文返回先见空表单。调到选中的证据和输入焦点后，多条引用重载仍能继续输入。[原始与现版位置](review.md)。
2. 打开「仅书签」后登记学校入口，刚存的记录会被旧筛选隐藏。成功登记后切到校内列表，网页与安卓复验。
3. 第三方说明改变曾导致网页升级后误报阅读包未准备好。说明改随基础文件更新。使用 Beta 3 原包，正常场景复用 212 个可选资源，用户选择完整包后仅补 5 个。把旧 OCR worker 缓存换成错误内容时只复用 211 个，补 6 个。个人疑问保留。
4. 视频在一次安卓批量测试中未满足字幕条数与「图书馆」联合断言，初次错误根因未确定。保留断言并增加测试用时间段诊断。另一次关闭插题后「存为疑问」移出可视区，已清除旧输入焦点、换行排列并回到当前标记。连续四轮单项通过。机器转写曾把「第一章」「例题」识别成「第一张」「立体」，需要校对。
5. 无换题的个人挖空卡误标「换题复测」。改为原题复测，并在两端增加遮挡订正。测试 mW 与 MW、词中空格，确认当场订正不创建独立记录，重答前看不到错误和参考，交卷后可对照。旧版历史成绩不批量重判。
6. 保密夹的 92 秒空闲由模拟时钟触发。Chrome 使用实际标签切换，当前无头 Edge 用派发的 blur 事件复核。无头脚本不能检验真实输入法、屏幕录像或浏览器后台冻结的全部行为。

## 如何复现

先按 [README](../../README.md) 安装构建依赖。以下命令在仓库根目录运行。除明确说明的外部资源，单元检查不需要外网。

```powershell
node tools/check.mjs
npm --prefix web ci --ignore-scripts
npm --prefix web test
npm --prefix server test
npm --prefix web run build
.\gradlew.bat :core:test :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

首次下载 Gradle、npm 与浏览器依赖需要联网。网页服务在单独终端运行 `npm --prefix web run preview`，确认端口为 4173。在另一终端创建测试环境。系统已安装 Chrome 与 Edge。视频、音频测试需要 FFmpeg 和带中文语音的 Windows。下列素材脚本生成 `work/clip-fixture`，已有同版素材可跳过生成。Windows PowerShell 5.1 下请注意无 BOM 中文脚本的编码，建议使用 PowerShell 7。

```powershell
python -m venv work/web-qa
$python = ".\work\web-qa\Scripts\python.exe"
& $python -m pip install playwright==1.66.0 pillow
.\tools\test-video.ps1
$flows = "applied resources workshop academy browser devices bridge guided consent films voice agenda pathway degree studio pad_sync sync_delay volumes research ink classroom tools recall locker counts sources rewrite offline_study compare_notes".Split(" ")
foreach ($browser in "chrome","msedge") {
    foreach ($flow in $flows) {
        & $python -X utf8 "web/tests/$flow.py" --channel $browser
        if ($LASTEXITCODE) { throw "$browser $flow failed" }
    }
    & $python -X utf8 web/tests/upgrade.py --channel $browser --prior outputs/Shiwen-Web-1.0.0-beta.4.zip
    if ($LASTEXITCODE) { throw "$browser upgrade failed" }
}
```

从[上版发布](https://github.com/xkr66607/OneRow-SQL/releases/tag/shiwen-v1.0.0-beta.4)取得受信任的上版网页包放在命令所示路径，或省略 `--prior` 仅模拟升级。不要用来源不明的 ZIP 启动网页。测试中的权限拒绝、403 和错误口令属于预期分支，以断言结果为准。

旧版文件兼容测试可选。把上版静态包解到独立目录，只绑定本机回环地址另起预览。在执行 `compare_notes.py` 前把环境变量 `SHIWEN_PRIOR_PREVIEW` 设成该地址，例如 `http://127.0.0.1:4184/`。它会先用旧版网页生成一份课程文件，确认新版能解密并取消预览。测试后清除该环境变量。

安卓仅用**专用空模拟器**，禁止对本人有学习资料的设备运行。启动时关闭麦克风输入，确认序列号。手动生成的自动化测试账号为合成数据。请串行执行同一模拟器的设备脚本，以免相互中断。模拟器上先开启「使用实体键盘时显示屏幕键盘」，再使用 `imeFixture` 强制检查软键盘。

```powershell
$avd = "emulator-5584"
adb -s $avd install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s $avd install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
.\tools\test-speech.ps1 -Device $avd -PrepareOnly
.\tools\test-film-device.ps1 -Serial $avd
adb -s $avd shell am instrument -w -r -e voiceFixture true -e clipFixture true -e silentMic true -e imeFixture true cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner
$env:SHIWEN_TEST_EMULATOR = $avd
& $python -X utf8 web/tests/exchange.py --channel msedge
& $python -X utf8 web/tests/compare_notes.py --channel chrome
& $python -X utf8 web/tests/paired_studio.py --channel chrome
& $python -X utf8 web/tests/paired_studio.py --channel msedge
Remove-Item Env:SHIWEN_TEST_EMULATOR
```

另用一台名为 `ShiwenFresh4` 的可丢弃 API 35 模拟器，首次启动完成后打开飞行模式并关闭 Wi-Fi、移动数据，确认无默认网络。使用 [首次离线测试](../../tools/test-cold-study.py)，会检查专用 AVD、已有应用和网络状态。只对尚未安装的包执行安装，保留合成数据。临时切换模拟器时区以跨越当地日期，结束再还原，不更改电脑时钟。序列号按实际替换。

```powershell
python -X utf8 tools/test-cold-study.py --serial emulator-5586 --apk outputs/Shiwen-1.0.0-beta.4.1.apk
```

真实模型验证可选。下列三个脚本要求已经在自己的可信电脑安装并启动 Ollama，已下载指定模型，使用合成问答，无需第三方 API Key。

```powershell
& $python -X utf8 web/tests/local_model.py --channel chrome
& $python -X utf8 web/tests/translation.py --channel chrome
node tools/test-local.mjs emulator-5584 qwen2.5-coder:14b --pair
```

## P01–P10 的产品风险

| 编号 | 内部结果 | 后续放行条件 |
| --- | --- | --- |
| P01 首访与回访 | 直接开课、找工具、延续上次任务、默认个人模式 | 学生盲测五秒理解和长期留存未执行 |
| P02 AI 权限 | 提示与模型预览分开，校验引用，无法越过用户确认去发布 | 未覆盖全部提示注入与供应商留存 |
| P03 个性化 | 目标、本人证据、帮助、开放题自评分别记录 | 老师和学生的未见题有效性未验证 |
| P04 离线冲突 | 断网读写、单课重复导入、接力稿冲突和升级补缺 | 全库并发、系统强杀后所有草稿的可恢复性未测 |
| P05 性能与访问 | 12006 句长文、4500 行字幕、320–1280 宽度、大字与键盘局部检查 | 真机耗电、长时连续用、低存储极限和读屏未测 |
| P06 权益与费用 | 无公用模型密钥。个人网关自行负责服务费用 | 付费产品额度、退款与扣费争议流程未做 |
| P07 运营 | 有本地反馈、更正与来源记录 | 后台、客服响应和告警未部署 |
| P08 上线与版权 | 自编资料、入口及组件许可分开。引用与署名需确认 | 隐私条款、内容授权与正式商店审查未完成 |
| P09 参照产品 | [同一题的具体取舍](review.md) | 其他产品完整同题试用不足 |
| P10 效果 | 形成[学生试用方案](../pilot.md) | 尚无真实招募、对照与长期学习收益数据 |

## N01–N08 联网与断网

| 编号 | 实际边界 |
| --- | --- |
| N01 | 安装后的安卓可直接用本机材料。网页首次无网络没有站点文件，无法从零加载。Web 预览开发模式不能验证生产离线包 |
| N02 | 网页先联网准备阅读或完整语音包，个人文件另存。视频不预取。普通话模型是可选下载，未准备时仍可手工记笔记或导入字幕 |
| N03 | 原词核对、错因、再写一次与后续复测在本机执行。主观题需本人核对，不联网假报评分 |
| N04 | 获取与理解可使用本地资料、OCR、字幕和方法匹配。外链、网关翻译及生成式答疑需相应服务 |
| N05 | 练习、实践、研究与成果可本地处理。共读需在线，私人接力稿重连后核对，学校任务不自动变成已提交 |
| N06 | [扩展功能表](coverage.md)所列本机实验不依赖在线服务。F07 的课程文件可离线，F08 的房间码、外部来源更新与跨端稿件发布需要网络 |
| N07 | 临时断开服务、撤权、延迟响应、重复导入、离线后重连均有测试。真实移动网络多次切换、断电、大附件传输和服务异常计费未执行 |
| N08 | 断网首装，功率单位 `mW` 与 `MW` 分开判定，重写不顶替独立作答。第一次断网使用、旧缓存损坏、重复合并、撤销与设备冲突分开检查。网页已贯穿选章五题、短视频和删除副本。单课文件可保留两台设备对同题的两次作答并核对两份章节笔记。未完成长视频和缺解析题的联合验证、小组授权离线到期、同时改个人卡片的自动同步 |

## V01–V02 还需要实地验证的剧本

| 交接书剧本 | 已跑通的部分 | 尚未执行或受阻 |
| --- | --- | --- |
| V01 课堂到练习 | 合成录音、暂停、板书、标疑、片段转写、回听。另跑新材料制卡与换题 | 三页课件、真实学生追问和现场变式全过程 |
| V01 跨校与换版 | 两份培养方案、教材换版拆句后回滚、日期变更 | 两校官方课程、考试和成绩隔离 |
| V01 外语、实践 | 合成视频转写、校对、清单、双作品同片段对照和记录 | 双语配音、噪声不可评判定与真实技能提升 |
| V01 计划 | 只改报告期限，保留展示与冲突判断 | 学校系统回执需对接 |
| V02 研究冲突 | 三篇材料、同一来源对、撤回、历史与导出保护 | 真实论文撤稿更新与教师复核 |
| V02 协作 | 两个测试账号、授权、合并、退出、拒绝旧链接、断网隐藏 | 外校身份、仅批注的细粒度角色与各端缓存清退 |
| V02 保密与接力 | 两套容器、错误口令、撤机与接力稿冲突 | 丢机后实际恢复演练、备份保留政策 |
| V02 毕业退出 | 自建服务注销流程和独立文件导出 | 班级移交、校方解绑与跨服务擦除回执未做 |

结论为部分可用。专用设备与本机服务的测试结果不代表已通过真实学校环境验收。
