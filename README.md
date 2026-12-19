# 拾问 · Shiwen

**课堂上没听懂的一句话，今天找一步提示，明天换道题自己做。**

[打开网页版](https://xkr66607.github.io/OneRow-SQL/)　·　[安装 Android Beta 4.2](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.2/Shiwen-1.0.0-beta.4.2.apk)　·　[下载静态网页包](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.2/Shiwen-Web-1.0.0-beta.4.2.zip)　·　[下载试用与教师复核包](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.2/Shiwen-Pilot-1.0.0-beta.4.2.zip)　·　[校验值与发布说明](https://github.com/xkr66607/OneRow-SQL/releases/tag/shiwen-v1.0.0-beta.4.2)

[看 44 秒示例](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.2/Shiwen-Step-1.0.0-beta.4.2.mp4)　用同一次真实本机 Qwen 请求和 8 张网页操作截图，演示学生把位移与路程都填 4 米时会发生什么。日期由脚本推进，错答是故意设置的。

**第一次用，先试这一题。** 打开「今日 → 用例题试试 → 从这一步开始」。为什么图上两个三角形加起来面积是 1，定积分却是 0？

1. 写下“我把两个三角形直接相加”，点「只给一步提示」。试着解释横轴下方那一块该用什么符号。换成“我先取绝对值再积分”，看看追问有何不同。
2. 点「换个情境试试」。想明天检验自己就选「留到明天」，先别打开新题。想立即体验就选「现在试一道」。看过题后再回来会显示已打开。
3. 换成机器人往返的问题，写位移、路程和理由，标明有没有借助帮助。交卷后分别核对两个数值。**程序不替你评判理由，也不会据此认定学会了。**

<p align="center">
  <img src="docs/beta42/start.png" width="30%" alt="今日首页从一句没听懂的话开始">
  <img src="docs/beta42/guide.png" width="30%" alt="结合相加的尝试，追问下方区域的符号">
  <img src="docs/beta42/check.png" width="30%" alt="换到直线往返，先答位移和路程再看参考">
</p>

这条路径免登录，第一次打开网页需要联网，准备离线包后可断网重试。本机规则只对三类问题出可复算的换题，涉及定积分与面积、位移与路程、人数与占比。拍自己的笔记也能用。先校对文字，在个人疑问里圈选依据，再写下已尝试的做法。

**需要模型时**　公开站不提供共享额度。Windows 用户先下载源码，安装 Node.js 24，双击 [启动拾问.cmd](启动拾问.cmd)。仅在自己电脑的 `server/.env` 填 `DEEPSEEK_API_KEY`，再次启动后在本机网页选「让 AI 看这一步」，输入终端里的 8 位码，核对原句和尝试后再确认发送。调用 DeepSeek 可能计费。[接入步骤、安卓连接和本地 Ollama](docs/model-service.md)

**准备试用**　[先读试用设计](docs/beta42/pilot.md) · [核对测试范围和未完成项](docs/beta42/validation.md)。试用包内的记录表为空白，教师复核页可离线填写和导出。请勿把学生的原始记录、身份或内部材料上传到此仓库。

<details>
<summary>展开更多学习场景、跨设备接续与早期演示</summary>

## 带着自己的记录换设备

**Beta 4.1** 增加了[逐节核对笔记](docs/beta4/notes.md)。手机和电脑在同一节各写一段，换设备前可以先看两份原文、勾选要补的段落。重复导入会保留两次独立作答，同一节到期后只出现一个复测入口。[看断网交换实录](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.1/Shiwen-Notes-1.0.0-beta.4.1.mp4)

## 早期版本的三段实录

[从空白开始学线代](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4/Shiwen-Course-1.0.0-beta.4.mp4) · [新讲义提问、找原句、换题自测](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4/Shiwen-Tutor-1.0.0-beta.4.mp4) · [两篇报道对读、补学后继续写](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4/Shiwen-Research-1.0.0-beta.4.mp4)

以上三段录自 Beta 4，均为脚本实际操作 390 × 844 的移动网页，初次加载后断网。讲义、报道均为演示写作，前两段切换浏览器时钟模拟隔日。第二段使用本机方法匹配，开放题由本人核对。真实模型测试单列在[验证记录](docs/beta4/validation.md)。

## 可以直接试什么

在[全部工具](https://xkr66607.github.io/OneRow-SQL/#/tools)输入任务名或用 Ctrl+K 查找，常用的三个工具可以固定在今日页。Android 从「工具」进入相同任务。

| 要解决的问题 | 打开后怎么操作 | 应看见的结果 |
| --- | --- | --- |
| 期末没带教材，想练回归 | [跨库找资料](https://xkr66607.github.io/OneRow-SQL/#/sources)搜「回归入门」，选带练习、可下载，点「读本章」 | 可查看残差例题、下载讲义。已开卷时暂缓下载本章解析，交卷后核对 |
| 为什么循环第二轮算错了 | [我的实验](https://xkr66607.github.io/OneRow-SQL/#/labs)选循环，输入 `3 5 2 4`，先预测，再拆开取值和累加 | 第 2 轮能退回 `km = 5, total = 3`，再走一步得到 8。仅解释固定求和循环 |
| 两份报道能算两条独立证据吗 | [学习项目](https://xkr66607.github.io/OneRow-SQL/#/projects) → 对照原句，放入两份新材料，在原文上各点一句，另标一次采访 | 同一周报被转述两遍时保留两句、共用一个出处。补学回来继续写原问题，可进入研究与写作 |
| 各时段都高，合计却低 | [我的实验](https://xkr66607.github.io/OneRow-SQL/#/labs) → 双时段观察，记录两个地点的时长和人次 | 用统一时间占比重算，核对时长对结论的影响。失误的一次保留，补测后再比较 |
| 老师改了一处讲义 | [我的勘误](https://xkr66607.github.io/OneRow-SQL/#/changes)或在个人疑问中校正原文 | 查看受影响的作答、待复习内容和待确认判断。旧答卷保留，不要求重建全部笔记 |
| 想回听自己卡住的十秒 | [网课与作品](https://xkr66607.github.io/OneRow-SQL/#/films)选本人有权使用的文件，导入字幕或本机转写，校对后标疑插题 | 回放到片段末尾暂停作答，可把片段存成疑问，或同时回看两次练习 |

[复习库](https://xkr66607.github.io/OneRow-SQL/#/resources)有 12 个学科、76 章自编讲义、228 道练习和 26 个外部入口。期中期末练习按选章抽题，题数只统计一次。另有 5 科 15 节互动短课。学科与学期覆盖仍有限，课程与试题还需教师核对。[逐章查看内容与许可范围](docs/beta4/chapters.md) · [对照交接书和队友反馈](docs/beta4/coverage.md) · [已知限制](docs/roadmap.md)

## 短课和延伸练习

1. 打开[方程组何时无解](https://xkr66607.github.io/OneRow-SQL/#/learn/lin1)。先选「一定无解」，保持 `a = 1`，依次试 `b = 3` 和 `b = 2`。用两条直线的变化解释为什么第二种情况是反例。
2. 点「看分步讲义 → 自己做一道 → 开始独立练习」。点一次提示再交卷。即使答对，也会留下「提示后答对」。换一天从首页「隔日复测」进入，先别看旧解析。不同题目、正确选项、正确依据和当天未用帮助都满足时，才记一次「隔日独立答对」。
3. 打开[学习项目](https://xkr66607.github.io/OneRow-SQL/#/projects)。试「帮我记住」，在门口答错一次，换卡片，再只练门口。最后离开房间，判断路由器依据目的网络选择下一跳属于哪一层。位置和应用分别计数。

[线代目录](https://xkr66607.github.io/OneRow-SQL/#/course/linear)有 7 节。高数、大学物理、形势与政策、操作系统各 2 节。共 15 节、30 个例子、117 道题，含 30 道带依据选择的迁移题。全部是自编短课，待学科教师复核。可以按老师通知选[练习范围](https://xkr66607.github.io/OneRow-SQL/#/exam/linear)，范围由本人确认。

| 还想做什么 | 从哪里开始 | 留下什么 |
| --- | --- | --- |
| 练琴、演讲、实验操作 | 学习项目 → 对比两次尝试 | 两次条件、作品或观察、自评和改动。出现噪声或速度不同，先回到可比条件 |
| 论文和史料阅读 | 打开个人疑问 → 用这份资料继续 → 选择原句 → 对照原句 | 原句版本、上游出处、反例、假设与验证记录。补学后可回到原句，导出前审阅研究提纲 |
| 在电脑上接着答题 | 课程详情 → 换设备接着学 → 带走本课 | 用自设口令加密单门课。另一端选同一课 → 从文件接续 → 预览后合并，重复答卷跳过，笔记差异可逐节选择 |

同一版本还提供「任务优先」。可在网页首页底部或安卓首页切换，适合先处理个人问题和作业的同学。

## 用自己的一页讲义试一次

1. **留下疑问。** 在网页点「拍照提问」，在安卓点「用我的资料提问」，选择图片或 PDF，翻到目标页，拖出选区或选择「不用拖动，框选一行」微调四边，点「识别选区」并核对文字。可以用这张[自编讲义](docs/beta2/leaf.png)，也可以直接手输。保存前选是否保留原件。
2. **课后找回。** 关掉后在同一浏览器或同一台手机重新打开。从「继续上次」或资料库回到原来那一行。网页支持按 `Ctrl + K` 搜索。课程、来源与保存时间用来区分同名材料。
3. **试一次，隔天再试。** 写下答案与理由。需要时看一步提示。答完回到疑问，点「准备一道换题」，自己编写或核对模型草稿后再关联。确认明天的安排。到期后从「今日复习」直接答新题，交卷再对比原答。开放题保留学生自评。
4. **检查依据。** 两端都能在模型回答旁核对引用的原句。点「这条回答存疑」留下备注，网页从「复习计划 → 待核实」、安卓从「复习 → 问答待核实」重开。结束核实之前暂停采用这条建议，原有复习安排保留。

也可以用[环比辨析](https://xkr66607.github.io/OneRow-SQL/#/examples/ratio)比较基数，用[史料研读](https://xkr66607.github.io/OneRow-SQL/#/examples/history)核对两篇报道的出处，用[勘误实验](https://xkr66607.github.io/OneRow-SQL/#/examples/fix)查看一次更正对三个人的不同影响。示例和个人足迹分开。

</details>

## 先选使用方式

| | 网页 | Android |
| --- | --- | --- |
| 启动 | 打开[公开网页](https://xkr66607.github.io/OneRow-SQL/)，推荐近期 Chrome 或 Edge。第一次加载需要联网 | [安装 APK](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.2/Shiwen-1.0.0-beta.4.2.apk)，Android 8.0 及以上，支持 arm64-v8a、armeabi-v7a 和 x86_64 |
| 没有网络 | 第一次在线打开「设置与隐私 → 准备离线包」，等待完成。缓存可被系统清理 | 安装后可离线圈选、识字、录课、片段转写、练习与复习 |
| 输入与检索 | 拖放、粘贴截图、手写、图片、PDF、文本、录音标记回听、普通话片段转写、日历、搜索 | 另有系统分享、手写或附图作答、多源对读 |
| 数据 | 当前浏览器的 IndexedDB。可用密码导出 `.shiwen` 加密备份并在另一浏览器预览合并 | 应用私有空间的加密 SQLite。可导出非保密个人文字 JSON |
| 单课接续 | 与安卓双向交换 `.swc`，默认不带自写文字 | 进度、答卷和未交单题。整张模拟卷、学习项目和私人附件不随文件走 |
| 安卓个人文字 | 「设置与隐私 → 从安卓接着学」选择 JSON，预览后勾选疑问。重复导入跳过，有冲突则把新副本存档 | 「我的 → 隐私与导出 → 选择保存位置」。这是明文，请只通过可信设备转移 |

**不需要注册或配置模型。** 在保存的疑问中打开「问 AI → 本机分步辅导」或安卓的「分步辅导」，先写自己的尝试。方法来自示例和术语匹配，线索较少时可以自己选方向。想要基于选定原句的生成式答疑或换题草稿，需要[连接自己的 Ollama 或 DeepSeek 网关](docs/model-service.md)。公开站点没有内置付费密钥或公共推理服务。每次先预览将要发送的问题与原句。请先取得录音、课件和他人信息的使用许可。

**从 Beta 3、4 或 4.1 升级。** 建议先备份。安卓直接覆盖安装，保留本机资料。网页先保存手头内容，关闭本站所有标签页后联网重开，在「设置与隐私」底部确认版本。已缓存且内容一致的离线文件可继续用，缺少时点「准备离线包」。请勿通过清除站点数据来更新。

## 给队友的源码入口

仓库沿用 `OneRow-SQL` 地址。`main` 包含拾问 Android、网页、网关、可选共读服务、模型资源、字体、测试和构建工具。`gh-pages` 只存网页发布文件。以前克隆过旧版 SQL 项目的同学请保留旧目录，另找空目录克隆。已经有拾问 Beta 1 源码的同学可在工作区干净时用 `git pull --ff-only origin main` 更新。

```powershell
git clone https://github.com/xkr66607/OneRow-SQL.git Shiwen
cd Shiwen
node tools/check.mjs
```

### 在电脑上开发网页

使用 Node.js 24 LTS（网页与模型网关也支持 22.14+），下面命令都在仓库根目录执行。首次下载前端依赖需要网络。准备脚本会验证并复用仓库里的字库、中文和英文 OCR 模型，不需要装 Android Studio。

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

只想本机使用的同学也可以直接用 [Web 静态包](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.2/Shiwen-Web-1.0.0-beta.4.2.zip)。解压后在含 `index.html` 的目录运行 `python -m http.server 8080 --bind 127.0.0.1`，访问 [本机网页](http://127.0.0.1:8080/)。不要双击 HTML。详见 [Web 使用、验证与发布](docs/web.md)。

### Android 开发

安装 JDK 21、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。将 `JAVA_HOME`、`ANDROID_HOME` 指向本机实际目录，把 platform-tools 加入 PATH。也可用 Android Studio 打开仓库根目录，选择 Gradle JDK 21，配置 SDK 后运行 app 模块。

```powershell
.\gradlew.bat :core:test :app:assembleDebug
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

macOS / Linux 用 `./gradlew` 替换 `.\gradlew.bat`。第一次构建需要下载 Gradle 8.13、Android 插件、Kotlin 和依赖。确保 Google Maven、Maven Central、Gradle 和 JitPack 可访问。中文 Windows 路径已在本项目中构建验证。若自有环境遇到编码问题，先确认使用 JDK 21，并保留项目自带的 gradle.properties。

调试包 ID 为 `cn.shiwen.study.debug`，发布包 ID 为 `cn.shiwen.study`，两者可以共存且资料分开。开发者可直接用调试包。[构建和签名命令](docs/validation.md)沿用 Beta 1 的工具，当前版本的结果见 [Beta 4.1 验证](docs/beta4/validation.md)。

### 可选的大模型网关

在源码根目录按顺序运行。已有 `server/.env` 时初始化会保留它，切换供应商需检查 `STUDY_PROVIDER`。

```powershell
npm --prefix server run setup:deepseek
# 在 server/.env 填写 DEEPSEEK_API_KEY 并保存
npm --prefix server run check
npm --prefix server run local
```

在终端显示的地址打开网页，默认为 [http://127.0.0.1:8787/](http://127.0.0.1:8787/)。检查配置和连接均不会向模型发送资料。默认演示上限为本次启动合计 20 次上游请求，重启清零。按回车刷新配对码。密钥只写在网关，网页与手机只用连接码或独立网关口令。不同地址的网页资料独立。单独运行 `npm --prefix server start` 的高级配置和评测命令见[模型说明](docs/model-service.md)。

### 两个人一起试

公开站提供共读界面。团队自建服务时，用 Node.js 24 在本地预览网页，另开终端执行 `npm --prefix server run studio`。再开一个终端执行 `npm --prefix server run enroll`，只在可信设备上查看注册口令。从 [4173 预览站](http://127.0.0.1:4173/#/studio)用两个独立浏览器配置创建测试账号。推荐先用两句自编文字。由发起人选择并确认，第二人申请，发起人批准。

共读正文对服务端可见。私人接力稿另用恢复码加密，可以处理版本冲突。**全库不会自动跟着账号走。** [接入、迁移、备份与撤销说明](docs/beta4/studio.md)

## 代码和验证

| 路径 | 做什么 |
| --- | --- |
| [web](web) | React、TypeScript、Vite、IndexedDB、识别与 PDF 工作线程、离线缓存和浏览器测试 |
| [app](app) | Android 界面、资料采集、录音、加密存储、网关客户端和设备测试 |
| [core](core) | Kotlin 学习规则、检索、修订、片段计算和单元测试 |
| [server](server) | [共读和接力](server/studio)、Node 网关、DeepSeek / Ollama 适配、浏览器来源校验，含网页共用的[换题](server/learning/step.mjs)和[比较练习计算](server/learning/contrast.mjs) |
| [resources](resources) | 讲义、练习、路线、术语、辅导示例和工具索引 |
| [courses](courses) · [activities](activities) | 两端共用的课程、依据题、资料来源、版本与空间记忆示例 |
| [tools](tools) | 语音与模型联调、签名、字体处理、离线资源检查 |
| [docs](docs) | [改版评估](docs/beta4/review.md) · [交接书对照](docs/beta4/coverage.md) · [数据和安全](docs/beta4/data.md) · [当前复测](docs/beta42/validation.md) · [早期复测](docs/beta4/validation.md) · [架构](docs/architecture.md) · [演示手册](docs/walkthrough.md) · [路线图](docs/roadmap.md) · [试用计划](docs/pilot.md) |

协作时从最新 `main` 新建功能分支，规则改动请补对应测试。切勿提交同学的学习记录、课程录音、内部课件、服务口令、签名私钥或 `.env`。

## 当前边界

- 当前为 1.0.0 Beta 4.2，供个人与小组试用。尚未部署公共账号、托管模型和整库同步，尚无 iOS 原生包。课程文件支持双向接续。Android 个人文字转入网页是单向操作，不会带入照片、PDF 原件、录音、草稿和聊天。网页备份目前不能导回安卓。重要原件请另外保留。
- 网页普通记录未单独加密。两端的「本机保密夹」另设口令，仅收独立文字卡，不参加检索、问答、备份与同步，忘记口令不能恢复。同一站点其他脚本或使用同一浏览器配置的人可能有权读取。不要在公共电脑或公开演示站保存敏感材料。卸载、清空站点数据、无痕窗口关闭或设备密钥失效都有丢失风险，先检查备份。详细边界见[技术说明](docs/architecture.md)。
- 插图、课件、试题和录屏使用自编或项目授权素材。录屏用浏览器时钟模拟次日，录音测试用模拟音源。OCR、规则与 AI 都可能出错，真实课堂效果仍待学生试用。目前开放题、技能与研究材料以本人记录和复核为主。多校教务对接、教师发布、真机长时与无障碍验收仍未完成。
- 原创代码采用 [MIT](LICENSE)。模型、字体与第三方组件遵循各自许可，见[第三方声明](THIRD_PARTY_NOTICES.md)和[插画记录](docs/illustration.md)。
