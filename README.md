# 拾问 · Shiwen

**把课堂上没听懂的一句话，带到下一次独立作答。**

上课时拍一页、框住一行，或者在允许录音的课堂点一下标记。课后回到对应原句或录音，先自己试，再决定要不要提示。隔天换个条件检验理由。老师更正资料时，查看具体哪张卡、哪段引用和哪条复习计划受到影响。

[下载 Android 测试版](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.1/Shiwen-1.0.0-beta.1.apk) · [42 秒操作录屏](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.1/Shiwen-demo.mp4) · [版本说明与校验文件](https://github.com/xkr66607/OneRow-SQL/releases/tag/shiwen-v1.0.0-beta.1) · [演示手册](docs/walkthrough.md) · [接 DeepSeek 或 Ollama](docs/model-service.md) · [验证记录](docs/validation.md)

<p align="center">
  <img src="docs/screens/home.png" width="30%" alt="今日学习和课堂入口">
  <img src="docs/screens/probe.png" width="30%" alt="数字正确时可跳过的比较依据追问">
  <img src="docs/screens/history.png" width="30%" alt="分开选择报道中的转述和采访原句">
</p>

## 先在手机上试

1. 在安卓手机上下载上方 APK，允许本次安装。需要 Android 8.0 或更高版本，支持 arm64-v8a、armeabi-v7a 和 x86_64。iPhone 暂无安装包。
2. 首次打开可断网，不用注册。点击首页「试做一题」，只填 `10%`，再试一次写上「今年 2 月作分母」。观察为何只有第一次需要追问。打开「动手改一个条件」，把去年同月改成 100。
3. 选「两篇报道，几份证据？」。分别找出家书转述和独立采访，写下结论与不确定的部分。再进「答案改了，我还要复习吗？」比较三位同学的不同处理。
4. 试自己的材料。点中间的「＋」添加一个问题，可导入图片、PDF、纯文本或 Markdown，也可从其他应用分享文字、图片或 PDF 到拾问。选「做卡片」可以挖空、遮挡或自编问答。课堂录音需提前获得许可，可拒绝麦克风后继续使用文字和手写。
5. 第二天进「复习」。若已准备换题，先只看新题面。答完在「我的 → 学习足迹」回看帮助程度、未核实的判断和隔日换题。教学示例不混入个人统计。

<p align="center">
  <img src="docs/screens/cite.png" width="30%" alt="从个人材料第一句提取挖空卡">
  <img src="docs/screens/lab.png" width="30%" alt="改变一个基期，观察环比和同比">
  <img src="docs/screens/correction.png" width="30%" alt="一份勘误对个人答卷和收藏计划的影响">
</p>

截图与无声录屏取自 API 35 模拟器上的 Android 应用，内容为自编教学材料。完整预期、两份史料例答和勘误反向验证见 [队友演示与验收手册](docs/walkthrough.md)。

## 哪些能力在本机，哪些需要模型

| 场景 | 默认在本机完成 | 可选择的模型帮助 |
| --- | --- | --- |
| 课堂和阅读 | 圈选、中文与英文印刷体 OCR、普通话片段转写、录音回听、选段合并、PDF 页定位 | 只处理自己选中的已确认文字 |
| 理解和练习 | 原句检索、分步引导、挖空与遮挡、手写答卷、附作品自评、草稿续答 | 一步提示、依据原句的解释、新情境草稿、制卡草稿 |
| 对读和更正 | 按句标来源、同源归组、修改前预览、保留旧答、分开处理收藏和误判 | 模型无权改成绩、报告、计划或伙伴记忆 |
| 持续学习 | 个人记录、次日安排、固定当前任务、学习足迹和用户写下的偏好 | 每次使用跨课记忆都需本人确认 |

端侧使用随包提供的 Tesseract 和 Vosk 模型。本机问答用原文检索和明确的学习规则。生成式问答默认关闭。需要时连接自建的 Node.js 网关，手机端按次确认发送。未配置服务时不会模拟云端回答。

## 队友获取完整源码

仓库沿用原来的 GitHub 地址 `OneRow-SQL`。当前主分支是拾问的独立代码历史。**以前克隆过旧项目的同学请另选空目录重新克隆**，保留旧目录，避免把两套历史合并。源码、模型、字体、插画、Gradle Wrapper、网关和测试均随普通 Git 克隆提供，无子模块和 Git LFS。正式签名私钥、个人数据与真实服务凭据不会进入仓库。

```powershell
git clone https://github.com/xkr66607/OneRow-SQL.git Shiwen
cd Shiwen
```

### Android 开发

安装 JDK 21、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。将 `JAVA_HOME`、`ANDROID_HOME` 指向本机实际目录，把 platform-tools 加入 PATH。也可用 Android Studio 打开仓库根目录，选择 Gradle JDK 21，配置 SDK 后运行 app 模块。

```powershell
.\gradlew.bat :core:test :app:assembleDebug
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

macOS / Linux 用 `./gradlew` 替换 `.\gradlew.bat`。第一次构建需要下载 Gradle 8.13、Android 插件、Kotlin 和依赖。确保 Google Maven、Maven Central、Gradle 和 JitPack 可访问。中文 Windows 路径已在本项目中构建验证。若自有环境遇到编码问题，先确认使用 JDK 21，并保留项目自带的 gradle.properties。

调试包 ID 为 `cn.shiwen.study.debug`，发布包 ID 为 `cn.shiwen.study`，两者可以共存且资料分开。开发者可直接用调试包。发布流程与签名验证见 [构建和测试](docs/validation.md)。

### 可选的大模型网关

推荐先用安装包离线体验。需要模型时，电脑使用 Node.js 22.14+，在仓库根目录执行以下命令。

```powershell
cd server
npm run setup
```

编辑新建的 `server/.env`。保留随机 `STUDY_TOKEN`。选择本机 Ollama 时配置已安装的模型名。选择 DeepSeek 时填写 `STUDY_PROVIDER=deepseek`、`DEEPSEEK_MODEL=deepseek-flash` 和服务器的 `DEEPSEEK_API_KEY`。然后在该目录执行 `npm start`。另开终端连接测试手机。

```powershell
adb reverse tcp:8787 tcp:8787
```

手机「我的 → 模型服务」填写 `http://127.0.0.1:8787` 和 **STUDY_TOKEN**。不要在手机填模型供应商密钥。进入含原文的疑问，点「问一问 → 模型问答 → 预览发送范围」。USB 调试以外使用可信 HTTPS 地址。完整示例、联网范围和排错见 [模型服务手册](docs/model-service.md)。

## 目录和协作

| 路径 | 内容 |
| --- | --- |
| [app](app) | Android UI、资料采集、录音、加密存储、网关客户端和设备测试 |
| [core](core) | 不依赖 Android 的学习规则、检索、修订、片段计算和单元测试 |
| [server](server) | Node.js 网关，DeepSeek / Ollama 适配和测试 |
| [tools](tools) | 语音与模型联调、签名、字体处理及校验工具 |
| [docs](docs) | [架构](docs/architecture.md)、[验收案例](docs/walkthrough.md)、[范围和后续计划](docs/roadmap.md)、[两周试用](docs/pilot.md) |

从最新 main 新建功能分支，改动规则时补对应测试。不要提交课堂录音、同学姓名、微信交接原件、学校内部材料、`.env` 或私钥。新成员建议先读 [技术结构与数据边界](docs/architecture.md)。

## 使用边界

这是面向大学生的 Android **第一阶段公开测试版**。支持个人本地学习和自建问答服务。跨校授权、账号和多端同步、网课播放器、完整科研协作、正式教师发布和商店上线仍在后续计划。勘误实验采用虚构三人记录，个人材料可以手动执行真实更正。

资料默认留在设备上。清除应用、卸载或设备密钥丢失可能导致记录永久丢失。个人文字导出是明文 JSON，不包含保密材料、原始媒体、对话、访问口令或草稿，当前不能还原为整机备份。请自行保留重要原件。识别和模型回答都可能有误，请核对原文。真实课堂效果尚待试用验证。

原创代码按 [MIT](LICENSE) 开放。模型和字体采用各自许可，详见 [第三方资源](THIRD_PARTY_NOTICES.md) 和 [插画说明](docs/illustration.md)。
