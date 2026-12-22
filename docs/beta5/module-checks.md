# 拾问 Beta 5 · 逐项操作与验收边界

按交接书原编号和逐项复查清单整理。**状态只针对同行的操作**。点击 Web 或 Android 的状态能查看对应测试，末列链接给出材料、结果和限制。先用自己的获准材料重做，再只改变一个条件，检查旧记录和处理结果。

- **该任务通过**表示所列操作在注明环境有执行记录。**部分可用**表示只验证了部分步骤、输入范围受限，或专项和联合运行结果不一致。**仅示例**只适用于内置样例。**未测**没有对应实测记录。**受阻**需要尚未满足的外部条件。
- 网页依据 Chrome、Edge 的专项或流程记录，安卓依据 API 35 模拟器及单列的配对测试。涉及账号、协作、同步和在线辅导的步骤依赖[同一服务和相应权限](account.md)。一次脚本运行只证明该输入下的行为。测试入口存在本身不能证明执行成功。
- 材料以自拟文字、合成表格、音视频和测试账号为主。手动核对、模型分析、数值计算和本人自评分别看待。未据此判断真机表现、真人学习效果或真实跨学期留存。合版重跑结果另记。

## 一、记录、找回与阅读

| 编号与学生操作 | 换输入后核对什么 | Web | Android | 证据与限制 |
|---|---|---|---|---|
| **M01 智能学习眼**<br>拍照提问 → 多页推导草稿。圈第二行，标成看不清，再把 `(x+1)²` 的展开式 `x²+1` 补成 `x²+2x+1`。 | 未确认时先补图或改字。改前可找到反例，改后可重算。独立训练交卷后才显示试算。 | [部分可用](../../web/tests/ink.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) [圈行语音](../../web/tests/ink_voice.py)须先采用。两端另验[换元与只改一步](experiment.md)。未验证真实手写遮挡时边写边说“这里”的连续跟踪，试算不能证明恒等。 |
| **M02 课堂助手**<br>录课堂 → 标疑。录像时记课件页、插入板书，暂停再续录，重开跳回标记。另试拒绝麦克风。 | 暂停处形成分段，回看不跨空档。圈选并校正板书后可另存问题。无音源时仍能记时间点。 | [部分可用](../../web/tests/class_video.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/ClassVideoChecks.kt) | [课堂与操作](classroom.md) [录音与插图](../../web/tests/classroom.py)和录像分别测过。未在真实课堂验证多人说话、远场噪声和板书笔迹逐笔同步。 |
| **M03 个人知识库**<br>在资料里按蓝色背景、课程和日期找图，换成只有蓝边的图。给原图关联第二门课，再移除关联。 | 背景和边角分开筛，移除一门课后原图仍在。两份近似讲义可另查共用句与独有题。 | [部分可用](../../web/tests/pictures.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [长文对照](reading-audit.md) [找回原句](../../web/tests/recall.py)与颜色检索分开测。未完整走过两学期同名文件、改版和跨账号搜索的组合场景。 |
| **M04 智能阅读**<br>长文书架 → 句旁批注。读外文原句，从梯度下降追问到导数、函数，再逐层返回。把旧句在新版拆开。 | 原选句、疑问和译文保留。核对候选后才能看旧批注，不能用旧译文填充两句新文。 | [部分可用](../../web/tests/volumes.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [模型实测](model.md) [换版和页序](reading-audit.md)主要用文字层 PDF 和自拟长文。单句翻译做过联调，未覆盖任意扫描公式、图表、朗读的连贯操作。 |

## 二、网课、辅导与学习路线

| 编号与学生操作 | 换输入后核对什么 | Web | Android | 证据与限制 |
|---|---|---|---|---|
| **M05 网课播放器**<br>导入本地视频和双语字幕。更正字幕、译文和字幕偏移，再搜译文。重导同一份字幕后修改一句。 | 搜索可回到校正后的秒数，原笔记仍用原时刻。相同字幕可接回跟读，原句变化需重新核对。 | [部分可用](../../web/tests/films.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) 安卓字幕重导使用测试输入，未全程走系统选文件。原片与录音分别管理。双语配音及跨章自动更新讲义未验。 |
| **M06 私人教师**<br>疑问详情 → 问 AI。用同一段循环，分别写“从零开始”和“只保留最后一天”，只要一步提示。再去掉题目中的金额。 | 本机分别追问下标与更新前的值。缺金额时先补资料。实接模型曾混淆两种错误，拦截后会标明规则接替。 | [部分可用](../../web/tests/step_loop.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [模型实测](model.md) [账号接入](account.md)依赖已配置的团队服务。公共网页未提供通用额度，不能保证任何新问题都只给一步或类比都成立。 |
| **M07 交互知识实验室**<br>我的实验 → 先预测再计算。输入 `y=x`，先在 −1 到 1 上积分，只改上界为 2，再回看前一轮。换一种不支持的式子。 | 定积分从 0 变 1.5，面积从 1 变 2.5。可回看参数并返回原题，无法计算时停下，不当作实测。 | [该任务通过](../../web/tests/experiment.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [独立复算](experiment.md) 本行通过范围是自填公式改上界与回放。换用个人 Python 列表循环，预测再改终点也已验证，[网页](../../web/tests/loop_program.py)与[安卓](../../app/src/androidTest/java/cn/shiwen/study/PythonLoopFlow.kt)均只在本机按受限语法逐轮核对。另有[表格实验](projects.md)和[双时段观察](../../web/tests/counts.py)，不能运行任意源码或实验模型。 |
| **M08 学习路线与私人课程**<br>学习路线 → 带着自己的材料开课。先用费用表学 Python，再换不同列的表。另开手机摄影课，暂停一周后恢复。 | 正数筛选漏掉退款，改筛选后月报减去退款。换表须重核列名。组照换光线前后须先确认可比。 | [部分可用](../../web/tests/project_course.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/ProjectCourseFlows.kt) | [实作课](projects.md) [双路线复放](../../web/tests/project_materials.py)有网页入口等待异常的记录。安卓照片由测试输入提供。仅覆盖这两条实作课，教材为本人指定的出处。 |

## 三、作答、实践与研究

| 编号与学生操作 | 换输入后核对什么 | Web | Android | 证据与限制 |
|---|---|---|---|---|
| **M09 练习与记忆**<br>讲义选一词遮住回忆，再给疑问交手写附图和经校对的口述。先用提示，再更改题目条件独立作答。 | 提示后正确与独立作答分列，数值与理由分开核对。提出异议暂停推荐。删附图后文字可留。 | [部分可用](../../web/tests/answer_capture.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AnswerAttachmentFlow.kt) | [作答证据](answers.md) [跨日回忆](recall.md)与换题、附图是分段测试，安卓附图流程从前期超时到模拟器复测通过，另有[校对口述](../../app/src/androidTest/java/cn/shiwen/study/AnswerVoiceFlow.kt)。未验证真实学生隔日完成整条流程。 |
| **M10 实践与技能训练**<br>在网课选一句，录两版并对齐，标出有噪声的一秒。再局部慢练、整句原速重录，重开项目。 | 噪声区不可评，慢练和整句分别保存。更正原字幕后，须复听再确认关联。 | [该任务通过](../../web/tests/practice_record.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/PracticeRecordFlow.kt) | [跟读与入档](practice.md) 安卓分别验证了录音回读、原片修订和局部练习，从改字幕直达跟读曾遇到按钮不可见，已在联合运行复测通过。噪声由本人标注，未测发音评分。 |
| **M11 科研助手**<br>对照原句 → 研究与写作。选两篇同源公报和一份采访，补学后返回第二段。将一项调查读数改为缺失。 | 同源材料不累计成两份独立证据。缺样本数留空，可在副本排除异常，失败记录仍在。 | [部分可用](../../web/tests/research.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [研究与导出](research.md) [实测记录](../../web/tests/workshop.py)、同源与回到原句分别有证据。[论文更正](paper-status.md)另测。来源由人核实，未用真实研究数据全程验证统计图、失败实验和段落恢复。 |
| **M12 写作与成果创作**<br>用两段论证生成报告和可编辑演示稿，换答辩提问者。撤回仅支撑第一段的采访，再导出。 | 旧回答仍可回看。受影响的段落需复核，不进入新演示，第二段仍能输出。保留私人草稿。 | [该任务通过](../../web/tests/research_review.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/ResearchFlows.kt) | [研究与导出](research.md) 验收针对报告、PPTX 内容和答辩记录。安卓读取生成文件核对，未在手机 Office 逐页编辑。已被他人下载的旧文件无法远程收回。 |

## 四、日程、协作与成长

| 编号与学生操作 | 换输入后核对什么 | Web | Android | 证据与限制 |
|---|---|---|---|---|
| **M13 学习任务管理**<br>日程 → 拆通知。用文字登记提交，用校对后的语音登记展示。只提前提交日，随后登记学校回执。 | 提交日变更保留原时刻及依据，展示时间不动。回执不等于本人完成，再改期须重核回执。 | [该任务通过](../../web/tests/voice_notice.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) [冲突和回执](../../web/tests/lesson_review.py)和[安卓的单项改期](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt)须人工确认。语音用合成样本，年份由人补足，未接学校系统。 |
| **M14 学习陪伴与自律**<br>日程 → 临时专注。不打开摄像头，先查词、播放白噪声，暂停后恢复。对重播建议选择“我在抄笔记”。 | 暂停停止音效，关闭提醒后重开仍有效。可撤销对重播的解释。专注时长不自动换算成掌握情况。 | [该任务通过](../../web/tests/comfort.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) 仅验本机前台专注和[重播纠正](../../web/tests/focus_replay.py)。未验证长期学习状态判断或系统级后台陪伴。 |
| **M15 学习社区与协作**<br>共读与接力 → 共读室。保留署名批注并认领任务，移交管理。原管理员离线时由新管理员移除他，重连后重访旧地址。 | 交接后历史署名保留。旧地址和邀请失效，重新获邀后本人任务重新统计。可另邀同学只评一段。 | [部分可用](../../web/tests/handover.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/HandoverFlows.kt) | [项目移交](handover.md) [单段评议](research.md)只发经授权片段，未验证跨校教务身份、任意章节分权、自动合并矛盾笔记和共同练习全程。 |
| **M16 个人成长档案**<br>成长档案 → 补录成果。分别关联独立和提示后交卷，写本人分工，再撤下一份证明，在另一资料库重导。 | 自评、辅助、团队和独立分开。单独完成的目标不能用团队自述抵扣。旧证据撤回后须重新核实。 | [部分可用](../../web/tests/portfolio.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/PortfolioFlows.kt) | [档案与目标](portfolio.md) 网页实测独立资料库间导入。安卓另验了[文件写出、去重与删除](../../app/src/androidTest/java/cn/shiwen/study/PortfolioFileFlow.kt)，未在两台实体机切换真实账号重建。实作课另库保存。 |

## 五、提醒、恢复与选课

| 编号与学生操作 | 换输入后核对什么 | Web | Android | 证据与限制 |
|---|---|---|---|---|
| **F01 学习卡点识别**<br>在网课循环同一片段三次。先选“我在抄笔记”，撤销说明，再关闭这类提醒。 | 本段停止追问，撤销后仍可改选。关闭状态可保留，未新增作答或扣分。 | [该任务通过](../../web/tests/focus_replay.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) 已验本地重播提示。没有验证任意行为都能判明卡点，未测长期误报率。 |
| **F02 课前知识预判**<br>在本章练习中只答错第二题。点日程里的“五分钟预习”，再把当天上课时间从上午改到下午。 | 网页优先给第二道错题。改时后旧预习不再催促，旧答保留，需重选章节。 | [该任务通过](../../web/tests/lesson_review.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) 安卓界面验了从目录前章预习、保存和改时。精确挑出第二道错题有规则测试，未连同界面复验。 |
| **F03 学习中断恢复**<br>从第二段补学，中途留下半句回答，退出后回原文。再改为撤回这段依据。另试未交卷和视频回放。 | 可接着原问题与草稿继续。失效的引用不继续显示，本人写的内容仍能核查。视频和答卷分别有恢复路径。 | [部分可用](../../web/tests/applied.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/PassageFlows.kt) | [研究与导出](research.md) [答卷与视频接续](../../web/tests/offline_study.py)和原句是分开测的。未连贯验证跨设备选区、音视频位置、两份冲突草稿整套恢复。 |
| **F04 个人培养方案适配**<br>学分核对 → 导入培养要求和成绩。重复放入重修记录，换同名 PDF，再切转专业方案。 | 有效认定码相同只计一次，冲突项待核。同名不同版 PDF 拒绝跳页，转专业后要重新认定。 | [该任务通过](../../web/tests/degree.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/DegreeScopeFlows.kt) | [选课与认定](degree.md) 安卓验证了原页和目录，转专业流程曾有断言异常，模拟器重跑通过。仅核对本人导入的文字、表格及选定 PDF 页，学分由学校认定。 |
| **F05 个性化选课**<br>选课推演 → 固定同名课中的一个班，改兴趣后重排。加一项补课或已录取课程，检查不相容时段。 | 固定班保留，列出先修、校区和时间冲突。拟选与已录取分开，不能把拟选当完成学分。 | [该任务通过](../../web/tests/degree.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/DegreeScopeFlows.kt) | [选课与认定](degree.md) 安卓已有选课专项，通过情况与转专业联合流程分开看。组合按已知条件推荐，余量、通勤、考试冲突须自行核实。 |

## 六、换版、接力与证据

| 编号与学生操作 | 换输入后核对什么 | Web | Android | 证据与限制 |
|---|---|---|---|---|
| **F06 教材自动适配**<br>长文书架 → 加入新版。将旧句拆到两段，预览并确认关联，再撤销其中一条，回旧版找批注。 | 关联后能查旧句，旧译文不自动写入新版。撤销不删除原批注。 | [该任务通过](../../web/tests/volumes.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [长文对照](reading-audit.md) 通过范围是手动确认与撤销一对多关联。未证实用封面或 ISBN 自动匹配任意教材、换序合章及全部练习。 |
| **F07 多设备联合学习**<br>纸面接力 → 圈一处，校对后保存。在另一端按印刷页码找讲义。两端断网分别加笔记，重连后逐段确认。 | 已配对的网页与安卓可往返同一条疑问。浏览器多会话能在冲突时合并两段，不产生第二份作答。 | [部分可用](../../web/tests/paper_relay.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/PaperRelayFlow.kt) | [接力实测](relay.md) [网页与安卓联调](../../web/tests/library_device.py)需要同账号、同服务和同步授权。未用三台实体设备同时验证断网重连，不能指定单台接收。 |
| **F08 碰一碰分享**<br>共读与接力 → 只分享题面。双方核对账号和确认码。换成同名收件人、错误码或拒收，再试撤销。 | 确认前收件人不见题面。拒收和错误码不交付，获准后只见所选题面。过期拒绝由服务测试核对。 | [该任务通过](../../web/tests/nearby.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/NearbyFlows.kt) | [分享边界](nearby.md) 只验当面核对码这一替代方式。需要同一在线服务，不支持 NFC 或蓝牙发现。安卓在同一模拟器换账号，未测真机互碰。 |
| **F09 知识证据模式**<br>疑问详情 → 选本课原文，预览后只问一步，点引句回查。改成只有数量、没有实付金额的材料。 | 有依据时显示所选片段。缺金额的样例会要求补材料或改问方法，取消预览不发送。 | [部分可用](../../web/tests/step_flow.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [模型实测](model.md) [发送边界](../../web/tests/consent.py)、[本机回查](../../web/tests/guided.py)与[课堂回跳](classroom.md)分开验。未逐项验证生成回答的每个主张都能回到任意原页或原秒数。 |
| **F10 多来源交叉验证**<br>对照原句 → 选两篇引用同一公报的报道，再加一条独立采访。把“预约率”改成“预约人数”或修改基期。 | 同源报道不作两份独立佐证。网页更换口径后提示分母或基期差异。资料不足时可保留未决。 | [该任务通过](../../web/tests/source_variants.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/PassageFlows.kt) | [原句对照](passage.md) 安卓已验[三来源归因和撤销误标](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt)。不同口径样本由人复核，不能据此认定报道真伪。 |

## 七、资源、时效与现实任务

| 编号与学生操作 | 换输入后核对什么 | Web | Android | 证据与限制 |
|---|---|---|---|---|
| **F11 知识过期提醒**<br>日程 → 规则变更。登记两份通知并勾选任务，新规从下月 7 日生效，再改成 12 日。查 6 日适用哪一版，再退订。 | 6 日可查旧版，7、12 日两项变成仅 12 日一项。退订停止提醒，删除新版原件后不再展示失效内容。 | [该任务通过](../../web/tests/effective.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/EffectiveFlows.kt) | [规则日期](effective.md) 示例日期可替换，按本机截止时间重算。只验个人核对后的本机提醒，未自动抓取校规。另见[论文状态复核](paper-status.md)。 |
| **F12 学习资源聚合搜索**<br>跨库找资料 → 搜“回归入门 十分钟内可下载的中文材料”，核对后加入路线。换成需登录的校内入口。 | 本机章节可读、下载并加入路线。重复添加回到旧步骤。校内入口只记录可用范围和访问情况。 | [部分可用](../../web/tests/sources.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) [短读与考前隐藏答案](../../web/tests/lesson_review.py)有网页记录。阅读时长是估计，外链的费用、全文和权限需本人核对，未自动联查各校库。 |
| **F13 学习资源体检**<br>资料体检 → 对比两份讲义。印刷页从 7 跳到 9，再只改回 8。保持定义不变，把例题“四拍”改成“六拍”。 | 网页的跳号提示随页码纠正消失，例题变化后两版各列独有题。选择互补章节、标读完再移出，原件仍在。 | [该任务通过](../../web/tests/source_variants.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [长文对照](reading-audit.md) 安卓已验长文对照和清单，页码、例题换值有规则测试。未拿真实缺页扫描件复验。未读取决于本人标记，疑似跳号不等于确定缺页。 |
| **F14 现实生活知识关联**<br>拍照提问 → 圈桥梁同一区域，选现场观察，依次切换结构、材料和建筑史，再重开。 | 三种角度分别记录观察、猜想和待查问题。例如棕色覆盖层可见，“补漆”只作猜想，修缮年代待查。 | [该任务通过](../../web/tests/field_lenses.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) 网页用新绘制的桥图。安卓早期联合运行定位失败，最近的专项和联合运行均已通过。未验真实桥梁识别，不自动认定材料或承载力。 |
| **F15 现实实践任务**<br>实验室 → 双时段观察。选两处和两个时段，录四格匿名计数。把一格改为漏计，再补测为实际零人。 | 漏计暂停比较，实际零可计入。保留失败原因与两轮结果，可用相同比例重算，匿名摘要排除自填地点。 | [该任务通过](../../web/tests/counts.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) 仅验按既定口径统计和导出。现场数值为合成，录入的观察条件、样本偏差和因果判断仍由本人核实。 |

## 八、无障碍、跨科与个人档案

| 编号与学生操作 | 换输入后核对什么 | Web | Android | 证据与限制 |
|---|---|---|---|---|
| **F16 无障碍学习**<br>我的 → 显示与操作偏好。开大字、默认静音并加载字幕，再用键盘进答题页、填写理由和提交。 | 跨页面能恢复偏好。网页窄屏可用键盘提交，安卓实测按 Tab、Enter 没有把制表符写入答案。 | [部分可用](../../web/tests/comfort.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [课堂与操作](classroom.md) 已验焦点、按键、静音字幕和部分非拖动入口。未由读屏用户全程验证，也未测真实触感、极大字号和全程语音控制。 |
| **F17 跨学科知识碰撞**<br>共读室 → 跨科协作。四人各选能力和一条批注，定共同问题、对照两条依据并认领角色。撤销一人的授权。 | 候选方向随材料变化，撤权后依赖该条的方向不再用于新建议。只把确定的任务发布到共读室。 | [该任务通过](../../web/tests/disciplines.py) | [该任务通过](../../app/src/androidTest/java/cn/shiwen/study/DisciplineFlows.kt) | [跨科协作](disciplines.md) 使用同一服务的独立测试账号。安卓专项用模拟器。未验证四台真机同步操作，也未评估学科类比是否合理。 |
| **F18 创意孵化**<br>研究与写作 → 想法。录一句或手输，校对后选取候选方向，补作者、反例、淘汰理由和下次验证。只把验证方法送小组评议。 | 改成反例时不应填入验证方法。本人确认后才转入正文。只分享勾选字段，改变选题后需重核旧评议。 | [部分可用](../../web/tests/idea_review.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/ResearchFlows.kt) | [研究与导出](research.md) 网页有[语音校对](../../web/tests/idea_voice.py)。安卓手输和三项专项均通过，[录音与校对专项](../../app/src/androidTest/java/cn/shiwen/study/IdeaVoiceFlow.kt)分别覆盖拒绝、静音启停和合成语音。真人口述未测。小组评议不等于建立完整项目，离线撤回须等服务收到。 |
| **F19 能力目标反向规划**<br>学习路线 → 从目标开始。把同一旧作关联到两个目标，再试一个要求独立完成的步骤。撤回一项依据。 | 独立要求会排除辅助、团队和本人自述。缺证明与需重练分开，撤回后关联步骤重新核对。 | [该任务通过](../../web/tests/portfolio.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/AppliedFlows.kt) | [档案与目标](portfolio.md) 网页另测[一作多用](../../web/tests/pathway.py)。安卓测了换学期和撤回重算，未整体验证四种角色换目标。能力与岗位要求由本人核对。 |
| **F20 个人学习数字档案**<br>成长档案 → 跨学期选记录。分别预览公开版和个人档案，在另一资料库重复导入；先输错撤回码再确认正确码，最后重导旧文件。 | 公开版只列固定字段。个人档案按编号去重，已确认撤回的旧项不在同一资料库重现。另一个全新资料库无法事先得知撤回。 | [该任务通过](../../web/tests/portfolio.py) | [部分可用](../../app/src/androidTest/java/cn/shiwen/study/PortfolioFlows.kt) | [档案与目标](portfolio.md) 安卓实测独立测试文件读写，未由真实用户在系统文件管理器中选取并换账号重建。个人档案未加密，含自述，不迁移附件或原权限。 |
