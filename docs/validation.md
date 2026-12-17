# 1.0.0-beta.1 验证记录

验证日期 2026-12-17。环境为 Windows、JDK 21、Gradle 8.13、Android SDK 35、Build Tools 35.0.0、Node.js 24.15.0。界面测试使用独立的 Android 15 / API 35 x86_64 模拟器，未连接真实课堂或个人资料。以下是项目开发阶段记录，不代表第三方测评或真实学习效果。

## 已执行

| 项目 | 结果和证据 |
| --- | --- |
| 学习规则 | 31 项 JUnit 通过。覆盖数值碰撞、月份歧义、跳过、帮助、异议、跨日、可选换题、自评、同句重复、修订范围、多个原件停用、计划去重与片段边界 |
| Android 设备测试 | 同一轮发现 20 项，19 项成功，1 项需要本地模型的测试按条件跳过。该项在随后单独启动真实网关及 Ollama 时通过。合计 20 个独立用例均完成 |
| 网关 | Node 11 项测试通过。含鉴权、请求白名单、泄露答案的提示、虚假引用、上游超时、限流和 DeepSeek 模拟响应 |
| 实际生成式模型 | Android → 端口转发 → Node → Ollama / qwen2.5-coder:14b。真实完成一次原句解释和一次换题请求，返回引用并关联到个人题目。超市练习使用 200、220、240，复算环比 9.09%，同比 20% |
| 设备端识别 | 飞行模式下，圈选合成双行图的第一行，识别出「图书馆」及 460，未带出另一行的 882。普通话合成音频识别出「今天」和「图书馆」，静音不生成正文 |
| 文件和权限 | 三页测试 PDF 可回到第二页，图片和分段音频可解密重读。多区遮挡、手写答卷续写、原件删除、拒绝麦克风后的文字制卡均已操作。录课测试使用隔离模拟器的静音输入，非真人录音 |
| 中断和更新 | 飞行模式强制停止应用，重启后从首页继续，甲 1、乙 1、乙 2 选句仍在。同一测试签名覆盖安装后，原有个人卡、复习日和未完答卷仍可读取 |
| 构建 | Debug、AndroidTest、Release、lintDebug 和 lintVitalRelease 成功。调试静态检查无错误，保留 12 条关于依赖与插件更新、目标系统版本和可用存储估算的提示 |
| 安装包 | APK 已通过 zipalign、apksigner v2 与 v3 签名校验并安装启动。三种 ABI 均含原生库，包内三份模型摘要与源码一致，五份许可文本存在。曾抽查 320 dp 宽且字体 1.3 倍的首页和勘误页 |

### 回归中处理过的问题

- 大字选区的 OCR 存在误识别。比较两个识别尺度后，合成选区验证通过。实际拍摄仍需校对。
- 底部提示曾盖住复习操作，改为预留独立高度。多区域操作在有限宽度时自动换行。
- 通过关联原句得到的挖空卡曾在详情页露出原词。当前默认折叠，已增加界面测试。中断后展开原句继续作答，会保留查看过讲解的标记。

## 可复现命令

在仓库根目录打开 PowerShell。Node 脚本使用内置模块。

```powershell
node tools/check.mjs
node --test --test-reporter=spec server/test/gateway.test.mjs
.\gradlew.bat :core:test :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease
```

JUnit 报告在 `core/build/reports/tests/test/index.html`，Lint 在 `app/build/reports/lint-results-debug.html`。Gradle 和 SDK 下载需要网络，实际离线使用发生在安装完成后。

### 在模拟器跑界面测试

请用独立、空白的测试模拟器。用例会在调试包创建和清理临时资料。不要在日常学习设备上执行全套测试。替换下方设备序列号，测试范围只包括 debug 包。

```powershell
$device = 'emulator-5582'
adb -s $device install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s $device install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $device shell am instrument -w -r cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner
```

默认不运行合成普通话、录音和模型三项带条件的用例。如果要复现全部，先以无真实麦克风输入的方式启动模拟器，例如使用模拟器的 `-no-audio` 选项。Windows 需要 .NET System.Speech 和中文语音。准备好已安装的本地 Ollama 模型再执行最后一行。没有对应环境时保留跳过状态。

```powershell
.\tools\test-speech.ps1 -Device $device -PrepareOnly
adb -s $device shell am instrument -w -r -e voiceFixture true -e silentMic true cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner
node tools/test-local.mjs $device qwen2.5-coder:14b --pair
```

最后一条命令会临时监听 127.0.0.1:18787，随机生成测试口令并撤销本次端口转发。输入为自编示例。生成内容会随模型变化。Android 输出中状态码 0 表示单项成功，-4 是条件跳过，读报告时须单列。

### 签名和校验

`:app:assembleRelease` 输出未签名包。团队日常开发用 debug 即可。如需发行自己的独立版本，Windows 可用以下脚本。首次生成自己的密钥后要安全保管。与本项目公开 APK 签名不同的包无法直接覆盖安装，切勿为此卸载存有个人资料的应用。

```powershell
.\tools\package-release.ps1 -NewSigningKey
```

首次运行会在忽略目录 `work/signing` 生成 PKCS#12 私钥和当前 Windows 用户的 DPAPI 口令封装。后续在同一用户环境用 `.\tools\package-release.ps1 -OutputName Shiwen-mybuild-2` 复用密钥，拒绝覆盖旧文件。换机前应单独做好可恢复的安全密钥备份。DPAPI 文件本身不保证跨账户或重装后可用。

本次发布的 APK 大小为 81,902,917 字节，文件 SHA-256 为 `22da3f4ebec253fad440c8d9ba9fa24dc187bc4b30438c738f0a82c13bed0a7a`。

公开测试包的签名证书 SHA-256 为 `2324f313690f849b7ed1b92e9dfff65455928dc85cd5129e29f23a857be691b1`。文件 SHA-256 与签名证书摘要用途不同。将发布页的 APK 和 .sha256 放进同一目录后可核对。

```powershell
$file = 'Shiwen-1.0.0-beta.1.apk'
$expected = ((Get-Content -LiteralPath "$file.sha256" -Raw) -split '\s+')[0]
(Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -eq $expected
```

## 尚未验证

未使用真实付费 DeepSeek API 密钥，未部署公网 HTTPS 服务，未开展多人账号、教学平台或学校数据对接。没有实体 ARM 设备、各厂商锁屏策略、噪声教室、长课耗电、无障碍全流程或低内存设备的统计数据。跨日逻辑用固定时间的自动测试完成，尚无两周人群数据。后续验证参见 [试用设计](pilot.md) 和 [交付范围](roadmap.md)。
