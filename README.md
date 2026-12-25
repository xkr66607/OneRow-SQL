# 拾问 · Shiwen

拾问面向从本科到博士、跨专业学习的大学生。你可以从课程、课堂记录或自己的一份资料开始，学知识、练技能、做研究。切换学法时，手上的问题、选中的原句和草稿还能找回来。

## 当前分支 · 第一阶段，学习任务贯通

**第一阶段审查版，等待阶段确认。** 进入「学习、星图、学习眼、实验室、我的」五个入口。首次使用可以直接找课、导入材料或新建任务。回访时首页给出一个建议及理由和预计用时。当前建议来自本机规则。AI 私人教师需另接网关，未配置也可以学习。

<p>
  <img src="docs/phase1/screens/continue.png" width="31%" alt="回到上次第 2 句，建议先补一个前提">
  <img src="docs/phase1/screens/task.png" width="31%" alt="安卓端在原任务中按当前目标练习">
  <img src="docs/phase1/screens/stars.png" width="31%" alt="在星图中查看先修关系和原始依据">
</p>

1. 在本分支的项目根目录运行 `npm --prefix web ci --ignore-scripts` 和 `npm --prefix web run dev`，打开终端给出的地址。安卓按下方[从源码运行](#从源码运行)构建。
2. 点「新建任务」，填「这两则报道能相互印证吗？」。材料填「甲报援引校方通报。乙报转载甲报。」。选「做研究」，记下各自的出处。
3. 切到「练技能」或切换学法，再回「做研究」，检查之前的文字。另建一条相关任务后，可到星图添加关系。电子信息、英语表达和文史研究的完整操作见[阶段说明](docs/phase1/workspace.md)。

**先用练习材料。** 学法草稿、练习自述和关系只留在本机当前学习库，不随账号同步或普通备份迁移。两端共用推荐规则。完整八种学法、六级掌握判断、连续纸笔追踪、开放建模与跨设备续做尚待后续工作。

[实测与复现](docs/phase1/verification.md) · [前端复核](docs/phase1/frontend.md) · [122 项验收登记](docs/phase1/acceptance-register.csv)

<details>
<summary>已发布的历史版本 Beta 5.1、旧界面和使用示例（不含本阶段重构）</summary>

[打开网页版](https://xkr66607.github.io/Shiwen-AI/)　·　[安装 Android Beta 5.1](https://github.com/xkr66607/Shiwen-AI/releases/download/shiwen-v1.0.0-beta.5.1/Shiwen-1.0.0-beta.5.1.apk)　·　[下载 Beta 5 试用材料](https://github.com/xkr66607/Shiwen-AI/releases/download/shiwen-v1.0.0-beta.5/Shiwen-Pilot-1.0.0-beta.5.zip)　·　[看 Beta 5 的六段录屏](https://github.com/xkr66607/Shiwen-AI/releases/download/shiwen-v1.0.0-beta.5/Shiwen-Walkthrough-1.0.0-beta.5.zip)　·　[静态网页包](https://github.com/xkr66607/Shiwen-AI/releases/download/shiwen-v1.0.0-beta.5.1/Shiwen-Web-1.0.0-beta.5.1.zip)　·　[发布说明与校验值](https://github.com/xkr66607/Shiwen-AI/releases/tag/shiwen-v1.0.0-beta.5.1)

**Beta 5.1**　[修订对照与复验步骤](docs/beta5/review-6.md)　·　[下载分批验收结果 JSON](https://github.com/xkr66607/Shiwen-AI/releases/download/shiwen-v1.0.0-beta.5.1/Shiwen-1.0.0-beta.5.1-checks.json)

高数旧题有歧义时暂停扣分，重答另存一份。打开讲义不再自动给同节所有草稿标记求助。先答错端点、再答对半径，仍能找到原来错的那一步。

这是一款给大学生用的学习应用。无需账号就能读课、答题、对照原文和做实验。接入自己的模型网关或团队服务后，才能使用生成式辅导。公开网页没有内置付费额度。

<p>
  <img src="docs/screens/beta5-today.png" width="31%" alt="网页版首页，可找课、拍照或录课堂">
  <img src="docs/screens/beta5-wrong.png" width="31%" alt="第一次漏掉收敛区间的右端点，按自己的选项得到反馈">
  <img src="docs/screens/beta51-repair.png" width="31%" alt="同节另一题答对后，仍可找回漏判端点的第二步并重做">
</p>

### 旧版第一次用，试哪一题

1. 在[找课](https://xkr66607.github.io/Shiwen-AI/#/courses)输入「高数幂级数」，点第 12.3 节。不必从第一章开始。看例题推演，自己判断区间的两个端点。
2. 如果认为两个端点都能收敛，先代入右端点。观察这一次的分母是 `n` 还是 `n²`。回到讲义核对，再用「换情境」自己做一次。原答案、看过帮助的记录和新作答分别保留。
3. 有自己的板书时，从「录课堂」打点，或拍照圈出一行，校正符号再提问。记不住一个词就先遮住它。答错后当场改对，与隔天重新答对分开显示。

想直接看条件如何改变答案，可以打开[我的实验](https://xkr66607.github.io/Shiwen-AI/#/labs)。在区间 [0, 2] 上，把 `y=2x−1` 改成 `y=2x−3`。定积分从 2 变成 −2，几何面积仍为 2.5。核对图形，留一道明天练的题。详见[板书、换元与循环](docs/beta5/experiment.md)。

### 旧版资料和产出

| 你手边有 | 可以试的操作 | 留下的结果 |
| --- | --- | --- |
| 只有一门课的名字 | [查教材、学期与班级范围](docs/beta5/curriculum.md) | 分节练习、可继续的答卷、按版本保存的批注 |
| 课堂、纸笔推导或视频 | [打点、校正一行、对照上下两步](docs/beta5/classroom.md) | 能回到原帧、原句或指定行的疑问和本人更正 |
| 两份不同格式的脱敏费用表，或两张同场景照片 | [学 Python 月报，或做一组摄影作品](docs/beta5/projects.md) | 哪一行退款漏算了，或两张图同一区域的变化 |
| 获准使用的短片和本人录音 | [改字幕、标噪声、练一秒再录整句](docs/beta5/practice.md) | 两次可比较的练习，原速、慢练与个人自评分开 |
| 两篇同源报道和一次独立调查 | [对照来源、写报告和可编辑演示文稿](docs/beta5/research.md) | 有依据的段落和需复核的引文。可只邀请同学评论一段 |
| 团队作品和个人贡献 | [移交小组](docs/beta5/handover.md)，[筛选个人档案](docs/beta5/portfolio.md) | 接任人获得小组管理权。个人资料仍由本人保管 |

[试用包说明](docs/beta5/field-kit.md)里有能在电脑上展示的板书、两张表、一个循环、一份特意留错的字幕和三段自编材料。先自己做，再打开答案文件。旧版七节线代短课的教师复核页也在包内。

**课程范围**按[指定教材或公开大纲](docs/beta5/sources.md)计 30 门、279 个章节组、1,113 节。课内 2,781 项，124 份模拟卷或作品考核中另有 650 项。3,431 项里有 1,923 项需要按要点自评。其中 604 节能反查到卷题，详见[逐节清单](docs/beta5/curriculum.md)与[内容复核](docs/beta5/content-review.md)。旧短课、复习包、同名班和上下册不重复计数。课程为自编，未经逐节教师审定，校内考试以任课教师通知为准。

</details>

## 模型、账号与离线

- **只想在本机学**　在网页「我的」中准备离线资源。保持同一浏览器、网址和资料库。安卓安装后可直接使用随包内容。删除站点数据或卸载会失去未备份记录。
- **用百炼接 DeepSeek**　安装 Node.js 24，双击 [启动拾问.cmd](启动拾问.cmd) 或在根目录运行 `npm --prefix server run setup:bailian`。首次生成 `server/.env`，只需在 `DASHSCOPE_API_KEY=` 后填入自己的[百炼北京 API Key](https://help.aliyun.com/zh/model-studio/get-api-key/)。保存后再次双击启动，或运行 `npm --prefix server run local`。打开窗口显示的网址，用 8 位连接码配对，预览时核对 `DeepSeek / Bailian/deepseek-v4.1-flash-1214`。确认发送会将所选文字提交给百炼，可能计费。
- **已有配置**　升级不会覆盖 `server/.env`。切换百炼、DeepSeek 官方或 Ollama 请看[网关说明](docs/model-service.md)。`npm --prefix server run check` 仅检查本机配置。浏览器和手机都不要填 API Key，不要把 `.env` 上传到 GitHub。
- **给队友用**　由一位运营者按[学习账号说明](docs/beta5/account.md)启动团队服务并签发一次性注册码。异地连接需要可信 HTTPS。学生登录后连接账号模型，确认本次允许发送的选段。不要把个人网关暴露到公网。
- **什么会被发送**　普通本机学习不自动开通同步。使用在线辅导前可看问题、所选原句并取消。生成回答要核对出处。查看[真实 DeepSeek、模型拒绝和离线回放记录](docs/beta5/model.md)。共读正文与加密学习库的可见范围不同。[资料边界](docs/beta5/data.md)和[权限清单](docs/beta5/access-checks.md)列出了备份、导出、撤回和同步的限制。

用匿名自写材料试用。公开演示站不适合存放敏感资料。录制前征得许可。个人档案是明文，已经分享给他人的文件不能远程收回。

## 从源码运行

本轮代码在 `refactor/shiwen-workspace-1`。公开网页仍运行 Beta 5.1。可[下载第一阶段源码 ZIP](https://github.com/xkr66607/Shiwen-AI/archive/refs/heads/refactor/shiwen-workspace-1.zip) 并完整解压，或用下面的命令克隆到独立目录。若已解压，请在含有 `docs/phase1` 的源码根目录直接执行两条 npm 命令。网页需要共享课程、模型、字体和计算模块。

```powershell
git clone --branch refactor/shiwen-workspace-1 --single-branch https://github.com/xkr66607/Shiwen-AI.git Shiwen-AI-phase1
cd Shiwen-AI-phase1
npm --prefix web ci --ignore-scripts
npm --prefix web run dev
```

Node.js 24 是建议的本机环境。预览离线功能需运行生产构建并使用本机地址或 HTTPS。静态包解压后可在含 `index.html` 的目录运行 `python -m http.server 8080 --bind 127.0.0.1`。不要用文件协议打开主应用。[完整网页说明](docs/web.md)

```powershell
npm --prefix web run build
npm --prefix web run preview
```

安卓需要 JDK 21、Android SDK Platform 35、Build Tools 35.0.0 和 Platform Tools。设置 `JAVA_HOME` 和 `ANDROID_HOME`，首次构建要联网。调试包输出在 `app/build/outputs/apk/debug/app-debug.apk`，和签名发布版分开安装。macOS 或 Linux 可用 `./gradlew`。

```powershell
.\gradlew.bat :core:test :app:assembleDebug :app:assembleDebugAndroidTest
node tools/check.mjs
node tools/check-curriculum.mjs
node --test tools/test-course-revisions.mjs
python tools/course-evidence.py --check
npm --prefix web test
npm --prefix server test
```

| 代码入口 | 内容 |
| --- | --- |
| [app](app) · [core](core) | Android Compose、采集、存储、学习规则和测试 |
| [web](web) | React、TypeScript、离线缓存、资料库和浏览器测试 |
| [server](server) | 个人模型网关、学习账号、共读服务和部分共享计算 |
| [curriculum](curriculum) · [resources](resources) · [courses](courses) · [activities](activities) | 学期课、教学依据、工具、讲义和短课 |
| [tools](tools) | 课程复算、音视频准备、试用包、录屏和验证 |

## Beta 5.1 历史记录

[第六次反馈与复验](docs/beta5/review-6.md)　·　[下载逐项结果 JSON](https://github.com/xkr66607/Shiwen-AI/releases/download/shiwen-v1.0.0-beta.5.1/Shiwen-1.0.0-beta.5.1-checks.json)　·　[六条任务与缺口](docs/beta5/acceptance.md)　·　[16 个模块与 20 项扩展](docs/beta5/module-checks.md)　·　[网络与离线](docs/beta5/network-checks.md)　·　[操作对照](docs/beta5/comparison.md)　·　[复测记录](docs/beta5/validation.md)　·　[路线图](docs/roadmap.md)

本版用于试用。浏览器自动化、安卓模拟器、合成音视频和代码验算各有适用范围。真实学生的长期效果、实体手机录课表现、校方系统对接和正式服务运维尚未验证。

参与本阶段开发前，请核对分支与提交。不要提交真实学生资料、内部课件、账号、服务口令、密钥、签名文件或本机数据库。自编源码按 [MIT](LICENSE) 开源，依赖与资源另见[第三方说明](THIRD_PARTY_NOTICES.md)。[技术结构](docs/architecture.md) · [Beta 4.2 记录](docs/beta42/validation.md) · [早期示例](docs/walkthrough.md)
