# 拾问网页版

[公开网页](https://xkr66607.github.io/OneRow-SQL/) · [预构建静态包](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.5.1/Shiwen-Web-1.0.0-beta.5.1.zip) · [本次修订与复验](beta5/review-6.md) · [网关接入](model-service.md)

## 从一份空资料库开始

1. 在[找课](https://xkr66607.github.io/OneRow-SQL/#/courses)输入「高数幂级数」，可直接去 12.3，或先看[学期目录与覆盖](beta5/curriculum.md)。收藏后在同一浏览器和路径继续阅读。
2. 在[我的实验](https://xkr66607.github.io/OneRow-SQL/#/labs)用自己的整数列表推演循环。先预测，再改一个上界。想交带原表的作品可走[月报实作课](beta5/projects.md)。
3. 先看清题目、状态和授权，再关页面。显示正在保存时先等写入，存储不足先保留现有页面再腾出空间重试，避免直接清站点数据。网页的存储位置、媒体权限与安卓独立。

## 先按任务找入口

工具栏或 Ctrl+K 打开[全部工具](https://xkr66607.github.io/OneRow-SQL/#/tools)。找短课用「互动短课」。按章节刷题进[公共资料](https://xkr66607.github.io/OneRow-SQL/#/resources)，校内入口在[跨库找资料](https://xkr66607.github.io/OneRow-SQL/#/sources)里登记。查自己的笔记和字幕请用[找回原句](https://xkr66607.github.io/OneRow-SQL/#/recall)。[任务入口与保存范围](beta4/coverage.md)

## 不带课件时

在[今日学习](https://xkr66607.github.io/OneRow-SQL/#/today)直接开课。手机点「找课程学」，桌面用左栏「找课」。想优先记疑问，在首页底部切换到「任务优先」。[学习项目](https://xkr66607.github.io/OneRow-SQL/#/projects)可直接开始空间回忆、记录两次尝试或对照证据。资料详情中也有「用这份资料继续」。

[六条任务](beta5/acceptance.md) · [数据与备份边界](beta5/data.md)

## 只换设备学一门课

1. 课程详情 → 换设备接着学 → 带走本课。文件默认省略自写文字。若需要随课带走笔记、自写理由和异议说明，请先勾选。设置 8 至 128 个字符的独立口令，确认下载成功。
2. 在安卓或另一浏览器打开同一版同一门课 → 换设备接着学 → 从文件接续，选自己的 `.swc`，解密后核对新增记录、跳过数量、笔记和未交单题，再确认合并。已有笔记优先，可自行选择追加。口令和导出文件分开保管。
3. 单课文件上限 8 MiB。模拟卷中途的整卷草稿、私人附件和学习项目留在原设备。想把网页个人库和项目一起带到另一浏览器，用下文的 `.shiwen`。两个格式均不向服务器自动同步。

## 从一份自己的资料开始

网页首屏可以直接拖入图片、PDF、TXT 或 Markdown，也可以用「拍照提问」进入预览页，再选择文件。图片支持 JPG、PNG、WebP，单个文件上限 24 MiB。手写适合保留推导过程，印刷体识别对连续手写和公式没有可靠性保证。手机浏览器的拍照、录音和下载权限由浏览器与系统共同决定。

1. 找一份获准使用的多页讲义，把课程和主题写清楚。翻到对应页，拖出选区，必要时旋转或重选。文字型 PDF 可提取本页文字，扫描件走本地识别。检查数字和单位后再保存。关闭「保留原图」或「保留整份 PDF」后只保留所选文字，无法回到图片位置。
2. 选择提问、摘录、挖空或遮挡。答题需要的材料和想遮住的部分可以来自不同选区。只有自己确认过的原词适合做精确匹配。开放问题以学生自评为准。
3. 从资料库找回原文。原题使用过提示时，第二天从「今日复习」进入，先独立作答，按需要再查看提示或原文。准备换题时可以手写情境，连接模型后也可以请求练习草稿。检查题目、条件和参考答案后方能关联。
4. 课上录音需要事先获得许可。建议保持页面在前台，单段最多约 60 分钟或 50 MiB。「刚刚没听懂」记录相对时间，保存后可回听前 60 秒、后 30 秒内的实际片段。未授权可直接改用文字。保存后可在标记处转写普通话并回听。切后台或麦克风中断会提示缺口，请返回前台按提示继续。关闭前请结束并保存。

![电脑浏览器内的选区识别和用户校对](beta2/web-select.png)

## 离线与更新

首次联网打开 [设置与隐私](https://xkr66607.github.io/OneRow-SQL/#/settings)，如只需阅读和 OCR，点「只准备识字与阅读」。如需本机视频与课堂普通话转写，点「准备离线包」，完整包多下载约 48 MB。等待「当前版本的页面、OCR 和 PDF 资源已存到本浏览器」，再断网刷新。下载失败时检查空闲空间和站点权限，重试会补齐缺少的文件。模型网关仍需能连通。

生产包使用相对地址与哈希路由。Service Worker 只缓存发布时列出的同站静态文件，按站点路径和构建版本区分。新版本准备好后，先保存手头内容并关闭本站所有标签页，再联网重开，在「设置与隐私」底部确认版本。新版按 SHA-256 逐份检查旧缓存，只复用内容一致的离线文件。若设备空间不足或文件有变化，点「准备离线包」补齐。网页不会为了更新在后台自动下载整套识别模型。不要通过清除站点数据来更新，否则可能丢失资料。

## 安卓端转到网页

在安卓「我的 → 隐私与导出」导出个人文字 JSON。只在自己的可信设备间传输，导出文件是明文。在网页「设置与隐私 → 从安卓接着学」选择文件，然后检查每条课程、问题与日期。单文件上限 12 MiB、5,000 条。预览默认没有勾选任何记录。

| 内容 | 导入规则 |
| --- | --- |
| 问题、课程、文字、笔记、提示、参考 | 作为个人文字记录，默认设为仅本机。通过「资料库 → 安卓导入 → 在本页显示标题」区分多条记录 |
| 安卓作答、理由、修订和计划 | 保留文字摘要，单独折叠在「安卓文字记录」。不计入网页答题统计。可勾选带入新记录未结束的手动日期与收藏日期 |
| 早先导入过的相同记录 | 识别原记录编号与内容摘要，已导入的项目自动跳过。两个同名文件不会按名称合并 |
| 原编号有新版本 | 网页原记录保持不动，导入的另一版本单独存档，不激活复习任务 |
| 保护、停用、示例、格式不兼容 | 不导入。缺原图的遮挡卡仅留文字存档。当前不迁移音频、图片、完整 PDF、手写作答、对读引用关系、模型对话或换题关联 |

这是一次性迁移。手机后续改动、删除和停用不会远程影响网页副本。网页也不会回写手机。确认导入结果后，妥善保管明文导出件。

## 同伴共读和跨端接力

[共读与接力](https://xkr66607.github.io/OneRow-SQL/#/studio)需要[团队服务与学习账号](beta5/account.md)。普通本机资料不会自动上传。服务端可以读取房间里共同使用的正文，私人接力稿采用另一套权限和恢复码。课堂录音、保密夹和原视频都不随接力走。

## 网页换浏览器或电脑

- 在「设置与隐私 → 备份与恢复」设置 8 到 128 个字符的密码，下载 `.shiwen`。备份包含已保存的附件、录音、问答、笔记、答卷、计划，也包含标为仅本机的项目。备份操作本身会在所选保存位置创建副本。原视频与视频的本机副本、校内入口与书签索引、保密夹和独立服务登录信息不随这份备份走。恢复视频项目后需要重新选择原视频。它不带走模型服务口令，不包含尚未保存的临时录音或尚未提交的页面输入。
- 备份上限为 90 MiB。浏览器本地使用 PBKDF2-SHA256 派生密钥和 AES-256-GCM 加密验证。密码无法找回。重要数据要先在另一个个人浏览器配置里检查能否解密、翻页和回听，再处理旧设备。
- 选择 `.shiwen` 后先预览，再合并。相同记录跳过，编号相同但内容有差异的另存为已存档副本。密码错误或文件损坏不会继续写入。并发标签页发生版本冲突时，先核对另一页已保存的内容再决定如何合并。
- 未单独加密的日常数据库与加密导出文件分开。浏览器配置、协议、域名、端口和页面路径都影响资料库位置。路径命名只能避免意外混用，不能隔离同一来源的其他脚本。团队处理真实材料时请使用专用可信来源，保留原件。

## 开发与复测

从仓库根目录运行。不需要安装 Android SDK。使用 Node.js 22.14+ 的 22 LTS 或 24 LTS。依赖版本由 [package-lock.json](../web/package-lock.json) 锁定。页面与网关共同使用 [纯计算模块](../server/learning/contrast.mjs)，请保留完整仓库目录。

```powershell
npm --prefix web ci --ignore-scripts
npm --prefix web run dev
```

开发网址为 [127.0.0.1 端口 5173](http://127.0.0.1:5173/)，不注册生产缓存。关闭开发进程后可在仓库根目录生成生产包并预览。

```powershell
node tools/check.mjs
npm --prefix web test
npm --prefix server test
npm --prefix web run build
npm --prefix web run preview
```

浏览器端到端验证使用 Python 3.11+、Playwright 和已安装的 Chrome。保持预览服务器运行，另开终端从仓库根目录执行以下命令。使用自己的 Python 虚拟环境即可。脚本使用独立浏览器配置、自制课件与模拟麦克风，不请求日常浏览器资料。可指定 `--channel msedge` 或 `--url`，截图与测试文件默认写在 `work/` 下。

```powershell
python -m venv work/web-qa
.\work\web-qa\Scripts\python.exe -m pip install playwright
.\work\web-qa\Scripts\python.exe web/tests/browser.py
.\work\web-qa\Scripts\python.exe web/tests/devices.py
.\work\web-qa\Scripts\python.exe web/tests/bridge.py
```

要验证升级，先构建网页。下面的脚本自行在本机启动临时静态站点，先留一条疑问并下载离线包，再让新版接管，断网后检查版本和原记录。它还会在隔离的测试浏览器里放入一份内容错误的缓存，验证只补齐缺失文件。默认模拟两代构建，也可给 `--prior` 传入本项目受信任的 [Beta 4.2 网页包](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.4.2/Shiwen-Web-1.0.0-beta.4.2.zip) 进行实测。

```powershell
.\work\web-qa\Scripts\python.exe web/tests/upgrade.py
.\work\web-qa\Scripts\python.exe web/tests/upgrade.py --channel msedge --prior outputs/Shiwen-Web-1.0.0-beta.4.2.zip
```

想复测短课、学习项目、单课文件和跨标签页授权，可按[本轮说明](beta4/validation.md)选择对应的脚本。

额外的真实模型用例需要已经启动 Ollama 并安装所选模型。它只使用本机网页、临时端口和随机网关口令，检查点击确认前没有模型请求、选句范围、存疑记录与刷新后口令失效。

```powershell
.\work\web-qa\Scripts\python.exe web/tests/local_model.py --model qwen2.5-coder:14b
```

## 托管静态文件

`npm --prefix web run build` 会校验 OCR 资源、准备字库与工作线程，生成 `web/dist`。也可以解压 [该版本静态包](https://github.com/xkr66607/OneRow-SQL/releases/download/shiwen-v1.0.0-beta.5.1/Shiwen-Web-1.0.0-beta.5.1.zip)，在解压目录运行 `python -m http.server 8080 --bind 127.0.0.1`，然后访问 [127.0.0.1 端口 8080](http://127.0.0.1:8080/)。不要用 `file://` 打开。

发布使用 HTTPS 静态站点。仅发布 `web/dist` 下的文件和目录，包含 `.nojekyll`、`sw.js`、`assets/`、`pack/` 和许可说明。确认 `.mjs` 以 JavaScript MIME 类型提供。仓库采用 [GitHub Pages 分支发布](https://docs.github.com/en/pages/getting-started-with-github-pages/configuring-a-publishing-source-for-your-github-pages-site)，源为 `gh-pages` 分支根目录。`main` 存放源码，推送 `main` 不会自动替换网页。静态站点不运行 Node 网关。

阅读组件见 [PDF.js 示例](https://mozilla.github.io/pdf.js/examples/)，本地识别组件见 [Tesseract.js](https://github.com/naptha/tesseract.js)。构建后的工作线程、识别数据和字体都从本站加载。
