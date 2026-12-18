# 拾问 · Shiwen

**从一节课开始，留下自己为什么会、哪里还没弄懂的证据。**

[打开网页版](https://xkr66607.github.io/OneRow-SQL/)　·　[安装 Android 测试版](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.3/Shiwen-1.0.0-beta.3.apk)　·　[看 78 秒操作实录](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.3/Shiwen-Demo-1.0.0-beta.3.mp4)　·　[发布文件与校验值](https://github.com/xkr66607/OneRow-SQL/releases/tag/shiwen-v1.0.0-beta.3)

拾问是一款面向大学生的学习应用。空手打开就可以做一节短课，也能把讲义、课堂录音和自己的作品带进来。普通练习、用过提示的作答和隔日换题分别保留。生成式问答可以按次连接自己的模型网关。

<p align="center">
  <img src="docs/beta3/android.png" width="28%" alt="Android 首页，可直接开始线性代数">
  <img src="docs/beta3/prediction.png" width="28%" alt="Android 上比较两组方程">
  <img src="docs/beta3/retake.png" width="28%" alt="移动网页中，隔日换题同时核对选项和判断依据">
</p>

## 用三分钟试一次

1. 打开[方程组何时无解](https://xkr66607.github.io/OneRow-SQL/#/learn/lin1)。先选「一定无解」，保持 `a = 1`，依次试 `b = 3` 和 `b = 2`。用两条直线的变化解释为什么第二种情况是反例。
2. 点「看分步讲义 → 自己做一道 → 开始独立练习」。点一次提示再交卷。即使答对，也会留下「提示后答对」。换一天从首页「隔日复测」进入，先别看旧解析。不同题目、正确选项、正确依据和当天未用帮助都满足时，才记一次「隔日独立答对」。
3. 打开[学习项目](https://xkr66607.github.io/OneRow-SQL/#/projects)。试「帮我记住」，在门口答错一次，换卡片，再只练门口。最后离开房间，判断路由器依据目的网络选择下一跳属于哪一层。位置和应用分别计数。

[线代目录](https://xkr66607.github.io/OneRow-SQL/#/course/linear)有 7 节。高数、大学物理、形势与政策、操作系统各 2 节。共 15 节、30 个例子、117 道题，含 30 道带依据选择的迁移题。全部是自编短课，待学科教师复核。可以按老师通知选[练习范围](https://xkr66607.github.io/OneRow-SQL/#/exam/linear)，范围由本人确认。

| 还想做什么 | 从哪里开始 | 留下什么 |
| --- | --- | --- |
| 练琴、演讲、实验操作 | 学习项目 → 对比两次尝试 | 两次条件、作品或观察、自评和改动。出现噪声或速度不同，先回到可比条件 |
| 论文和史料阅读 | 打开个人疑问 → 用这份资料继续 → 选择原句 → 对照原句 | 原句版本、上游出处、反例、假设与验证记录。补学后可回到原句，导出前审阅研究提纲 |
| 在电脑上接着答题 | 课程详情 → 换设备接着学 → 带走本课 | 用自设口令加密单门课。另一端选同一课 → 从文件接续 → 预览后合并，已有记录保留 |

![桌面网页的课程优先布局](docs/beta3/web.png)

同一版本还提供「任务优先」。可在网页首页底部或安卓首页切换，适合先处理个人问题和作业的同学。

## 用自己的一页讲义试一次

1. **留下疑问。** 在网页点「拍照提问」，在安卓点「用我的资料提问」，选择图片或 PDF，翻到目标页，拖出选区或选择「不用拖动，框选一行」微调四边，点「识别选区」并核对文字。可以用这张[自编讲义](docs/beta2/leaf.png)，也可以直接手输。保存前选是否保留原件。
2. **课后找回。** 关掉后在同一浏览器或同一台手机重新打开。从「继续上次」或资料库回到原来那一行。网页支持按 `Ctrl + K` 搜索。课程、来源与保存时间用来区分同名材料。
3. **试一次，隔天再试。** 写下答案与理由。需要时看一步提示。答完回到疑问，点「准备一道换题」，自己编写或核对模型草稿后再关联。确认明天的安排。到期后从「今日复习」直接答新题，交卷再对比原答。开放题保留学生自评。
4. **检查依据。** 两端都能在模型回答旁核对引用的原句。点「这条回答存疑」留下备注，网页从「复习计划 → 待核实」、安卓从「复习 → 问答待核实」重开。结束核实之前暂停采用这条建议，原有复习安排保留。

也可以用[环比辨析](https://xkr66607.github.io/OneRow-SQL/#/examples/ratio)比较基数，用[史料研读](https://xkr66607.github.io/OneRow-SQL/#/examples/history)核对两篇报道的出处，用[勘误实验](https://xkr66607.github.io/OneRow-SQL/#/examples/fix)查看一次更正对三个人的不同影响。示例和个人足迹分开。

## 先选使用方式

| | 网页 | Android |
| --- | --- | --- |
| 启动 | 打开[公开网页](https://xkr66607.github.io/OneRow-SQL/)，推荐近期 Chrome 或 Edge。第一次加载需要联网 | [安装 APK](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.3/Shiwen-1.0.0-beta.3.apk)，Android 8.0 及以上，支持 arm64-v8a、armeabi-v7a 和 x86_64 |
| 没有网络 | 第一次在线打开「设置与隐私 → 准备离线包」，等待完成。缓存可被系统清理 | 安装后可离线圈选、识字、录课、片段转写、练习与复习 |
| 输入与检索 | 拖放、粘贴截图、手写、图片、PDF、文本、录音标记回听、日历、搜索 | 另有系统分享、普通话片段转写、手写或附图作答、多源对读 |
| 数据 | 当前浏览器的 IndexedDB。可用密码导出 `.shiwen` 加密备份并在另一浏览器预览合并 | 应用私有空间的加密 SQLite。可导出非保密个人文字 JSON |
| 单课接续 | 与安卓双向交换 `.swc`，默认不带自写文字 | 进度、答卷和未交单题。整张模拟卷、学习项目和私人附件不随文件走 |
| 安卓个人文字 | 「设置与隐私 → 从安卓接着学」选择 JSON，预览后勾选疑问。重复导入跳过，有冲突则把新副本存档 | 「我的 → 隐私与导出 → 选择保存位置」。这是明文，请只通过可信设备转移 |

**不需要注册或配置模型。** 本机提供识别、检索和规则提示。想要基于选定原句的生成式答疑或换题草稿，需要[连接自己的 Ollama 或 DeepSeek 网关](docs/model-service.md)。公开站点没有内置付费密钥或公共推理服务。每次先预览将要发送的问题与原句。请先取得录音、课件和他人信息的使用许可。

**从 Beta 2.1 升级。** 安卓直接覆盖安装，保留本机资料。网页先保存手头内容，关闭本站所有标签页后联网重开，在「设置与隐私」底部确认版本。已缓存且内容一致的离线文件可继续用，缺少时点「准备离线包」。请勿通过清除站点数据来更新。

## 给队友的源码入口

仓库沿用 `OneRow-SQL` 地址。`main` 包含拾问 Android、网页、网关、模型资源、字体、测试和构建工具。`gh-pages` 只存网页发布文件。以前克隆过旧版 SQL 项目的同学请保留旧目录，另找空目录克隆。已经有拾问 Beta 1 源码的同学可在工作区干净时用 `git pull --ff-only origin main` 更新。

```powershell
git clone https://github.com/xkr66607/OneRow-SQL.git Shiwen
cd Shiwen
node tools/check.mjs
```

### 在电脑上开发网页

使用 Node.js 22.14+ 的 22 LTS 或 Node.js 24 LTS，下面命令都在仓库根目录执行。首次下载前端依赖需要网络。准备脚本会验证并复用仓库里的字库、中文和英文 OCR 模型，不需要装 Android Studio。

```powershell
npm --prefix web ci --ignore-scripts
npm --prefix web run dev
```

打开 [本地开发页](http://127.0.0.1:5173/)。验证正式构建时执行下列命令并打开 [本地预览](http://127.0.0.1:4173/)。不同地址的资料分开保存。

```powershell
npm --prefix web test
npm --prefix server test
npm --prefix web run build
npm --prefix web run preview
```

只想本机使用的同学也可以直接用 [Web 静态包](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.3/Shiwen-Web-1.0.0-beta.3.zip)。解压后在含 `index.html` 的目录运行 `python -m http.server 8080 --bind 127.0.0.1`，访问 [本机网页](http://127.0.0.1:8080/)。不要双击 HTML。详见 [Web 使用、验证与发布](docs/web.md)。

### Android 开发

安装 JDK 21、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。将 `JAVA_HOME`、`ANDROID_HOME` 指向本机实际目录，把 platform-tools 加入 PATH。也可用 Android Studio 打开仓库根目录，选择 Gradle JDK 21，配置 SDK 后运行 app 模块。

```powershell
.\gradlew.bat :core:test :app:assembleDebug
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

macOS / Linux 用 `./gradlew` 替换 `.\gradlew.bat`。第一次构建需要下载 Gradle 8.13、Android 插件、Kotlin 和依赖。确保 Google Maven、Maven Central、Gradle 和 JitPack 可访问。中文 Windows 路径已在本项目中构建验证。若自有环境遇到编码问题，先确认使用 JDK 21，并保留项目自带的 gradle.properties。

调试包 ID 为 `cn.shiwen.study.debug`，发布包 ID 为 `cn.shiwen.study`，两者可以共存且资料分开。开发者可直接用调试包。[构建和签名命令](docs/validation.md)沿用 Beta 1 的工具，当前版本的结果见 [Beta 3 验证](docs/beta3/validation.md)。

### 可选的大模型网关

```powershell
npm --prefix server run setup
```

在新建的 `server/.env` 中设置本机 Ollama 的模型名，或者选择 DeepSeek 并**仅在服务器**填供应商密钥。使用本地开发网页时设置 `STUDY_WEB_ORIGIN=http://127.0.0.1:5173`，再运行 `npm --prefix server start`。在网页「设置与隐私 → 模型服务」或手机「我的 → 模型服务」中填写网关地址和单独的 `STUDY_TOKEN`。手机 USB 调试还需 `adb reverse tcp:8787 tcp:8787`。详见[连接和故障排查](docs/model-service.md)。

## 代码和验证

| 路径 | 做什么 |
| --- | --- |
| [web](web) | React、TypeScript、Vite、IndexedDB、识别与 PDF 工作线程、离线缓存和浏览器测试 |
| [app](app) | Android 界面、资料采集、录音、加密存储、网关客户端和设备测试 |
| [core](core) | Kotlin 学习规则、检索、修订、片段计算和单元测试 |
| [server](server) | Node 网关、DeepSeek / Ollama 适配、浏览器来源校验，含网页共用的[比较练习计算](server/learning/contrast.mjs) |
| [courses](courses) · [activities](activities) | 两端共用的课程、依据题、资料来源、版本与空间记忆示例 |
| [tools](tools) | 语音与模型联调、签名、字体处理、离线资源检查 |
| [docs](docs) | [两轮评审如何落地](docs/beta3/review.md) · [数据库和安全设计](docs/beta3/data.md) · [复测步骤及结果](docs/beta3/validation.md) · [架构](docs/architecture.md) · [演示手册](docs/walkthrough.md) · [路线图](docs/roadmap.md) · [试用计划](docs/pilot.md) |

协作时从最新 `main` 新建功能分支，规则改动请补对应测试。切勿提交同学的学习记录、课程录音、内部课件、服务口令、签名私钥或 `.env`。

## 当前边界

- 当前为 1.0.0 Beta 3，面向个人试用。**没有云端账号、跨设备自动同步或 iOS 原生包。** 课程文件支持双向接续。Android 个人文字转入网页是单向操作，不会带入照片、PDF 原件、录音、草稿和聊天。网页备份目前不能导回安卓。重要原件请另外保留。
- 网页普通记录未单独加密。同一站点其他脚本或使用同一浏览器配置的人可能有权读取。不要在公共电脑或公开演示站保存敏感材料。卸载、清空站点数据、无痕窗口关闭或设备密钥失效都有丢失风险，先检查备份。详细边界见[技术说明](docs/architecture.md)。
- 插图、课件、试题和录屏使用自编或项目授权素材。录屏用浏览器时钟模拟次日，录音测试用模拟音源。OCR、规则与 AI 都可能出错，真实课堂效果仍待学生试用。目前开放题、技能与研究材料以本人记录和复核为主。账号同步、网课播放器、多人协作和教师端发布仍在规划。
- 原创代码采用 [MIT](LICENSE)。模型、字体与第三方组件遵循各自许可，见[第三方声明](THIRD_PARTY_NOTICES.md)和[插画记录](docs/illustration.md)。
