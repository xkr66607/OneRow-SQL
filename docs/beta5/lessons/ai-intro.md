# 人工智能导论 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro) · [课程清单](../curriculum.md) · [范围与复算记录](../ai-intro.md) · [全部原始字段](../../../curriculum/ai-intro.json)

2026.12.1 · 课程 4/4 单元。北工大 0010923，实验与设计分路线。共 4 组、23 节、54 项课内任务。15 节有考核直接定位，另 8 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

按北京工业大学《人工智能导论 A》公开通识选修大纲 0010923 的四个单元编排。原课面向理工类大一学生，32 学时。本版用校园学习、设备示教和仿真数据讲解，实训给课堂实验与课程设计两条路线。按模块评估，不宣称完成线下实践或学分认证。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 任务、环境与可检验目标](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~1.1) | 常规 | syllabus（章） | [自动排版算不算智能？为什么这个问题难以只用一个“是”回答？](../../../curriculum/ai-intro.json#L86) | 1 / 1 | 1.1 |
| [1.2 表示、相似度与简化数学](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~1.2) | 常规 | syllabus（章） | [两页笔记长度差得很大，为什么仍可能被判作主题相似？](../../../curriculum/ai-intro.json#L125) | 1 / 2 | 1.2 |
| [1.3 认知、反馈与责任边界](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~1.3) | 常规 | syllabus（章） | [看到学生反复回放一段课，可以推断他已经听不懂了吗？](../../../curriculum/ai-intro.json#L173) | 1 / 1 | 3.4 |
| [1.4 自然语言、生成和证据核对](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~1.4) | 常规 | syllabus（章） | [模型逐字给出的解释很流畅，为什么还会把课件页码写错？](../../../curriculum/ai-intro.json#L212) | 1 / 1 | 1.4 |
| [1.5 视觉、声音与多模态对齐](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~1.5) | 常规 | syllabus（章） | [字幕正好写着“这里加负号”，为什么当前视频帧却看不见负号？](../../../curriculum/ai-intro.json#L251) | 1 / 1 | 1.3 |
| [1.6 合成讲解、数字人与可访问性](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~1.6) | 选学 | syllabus（章） | [课堂增加一个会说话的虚拟讲解员，就一定更容易学会吗？](../../../curriculum/ai-intro.json#L289) | 1 / 1 | 未单列 |
| [1.7 科学计算中的预测与验证](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~1.7) | 选学 | syllabus（章） | [模型拟合了十组小车数据，能直接宣布发现了新的物理定律吗？](../../../curriculum/ai-intro.json#L327) | 1 / 1 | 未单列 |
| [1.8 框架、平台与运行成本](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~1.8) | 常规 | syllabus（章） | [同一份笔记交给手机端和云端，为什么要在两者之间作选择？](../../../curriculum/ai-intro.json#L365) | 1 / 2 | 未单列 |
| [2.1 标签、学习方式与样本单位](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.1) | 常规 | syllabus（章） | [给笔记贴课程标签和把相似笔记分成几堆，为什么是不同的任务？](../../../curriculum/ai-intro.json#L421) | 1 / 1 | 未单列 |
| [2.2 训练集、验证集与数据泄漏](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.2) | 常规 | syllabus（章） | [同一张黑板连拍十张后打散分组，测试分为什么会显得很高？](../../../curriculum/ai-intro.json#L459) | 1 / 2 | 2.1 |
| [2.3 线性预测、损失与一步更新](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.3) | 常规 | syllabus（章） | [模型把目标 6 预测成 2，调参时该往哪个方向动？](../../../curriculum/ai-intro.json#L508) | 1 / 1 | 2.2 |
| [2.4 近邻、分支规则与量纲](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.4) | 常规 | syllabus（章） | [一道题与另一道题只差一分钟，怎么会比难度差两级的题还远？](../../../curriculum/ai-intro.json#L547) | 1 / 1 | 未单列 |
| [2.5 混淆矩阵与阈值取舍](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.5) | 常规 | syllabus（章） | [总准确率 95%，为什么学生仍然一次也没收到有效提醒？](../../../curriculum/ai-intro.json#L585) | 1 / 2 | 2.3 |
| [2.6 神经元、非线性与反向传播](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.6) | 常规 | syllabus（章） | [连续放很多个线性层，模型就一定能画出弯曲的分类边界吗？](../../../curriculum/ai-intro.json#L633) | 1 / 1 | 未单列 |
| [2.7 过拟合、模型选择与误差切片](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.7) | 常规 | syllabus（章） | [训练越久越准确，为什么在新同学的材料上表现反而下降？](../../../curriculum/ai-intro.json#L671) | 1 / 1 | 未单列 |
| [2.8 文本向量、注意力与检索](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.8) | 常规 | syllabus（章） | [回答问题时模型在某句话上分配了高注意力，这就说明事实来自那句话吗？](../../../curriculum/ai-intro.json#L709) | 1 / 1 | 未单列 |
| [2.9 卷积、局部图形与音频窗口](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~2.9) | 常规 | syllabus（章） | [为什么同一条竖线移到画面另一处，模型还可能识别出来？](../../../curriculum/ai-intro.json#L748) | 1 / 2 | 2.4 |
| [3.1 医工交叉课堂的图文助读](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~3.1) | 常规 | syllabus（章） | [在医工展览的示教模型旁，怎样评价一个能朗读说明牌的辅助工具？](../../../curriculum/ai-intro.json#L804) | 1 / 1 | 3.1 |
| [3.2 机器人仿真中的感知与动作](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~3.2) | 常规 | syllabus（章） | [模拟机器人每一格都选离终点更近的位置，为什么有时绕不出去？](../../../curriculum/ai-intro.json#L844) | 1 / 1 | 3.2 |
| [3.3 AI 课堂助手的证据设计](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~3.3) | 常规 | syllabus（章） | [如果学生只给一张板书，要如何判断提示真的帮助他完成了下一步？](../../../curriculum/ai-intro.json#L883) | 1 / 2 | 3.3 |
| [4.1 手算一次阈值实验](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~4.1) | 常规 | syllabus（章） | [如果只允许在三种提醒阈值里选一个，怎样说明自己的选择没有偷看测试数据？](../../../curriculum/ai-intro.json#L941) | 1 / 2 | 4.1 |
| [4.2 用 Python 复现实验和调试](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~4.2) | 常规 | syllabus（章） | [手算假阳性为 1，程序为什么算成了 2？](../../../curriculum/ai-intro.json#L990) | 1 / 1 | 4.2 |
| [4.3 课程设计、复核与迭代](https://xkr66607.github.io/OneRow-SQL/#/semester/ai-intro~4.3) | 常规 | syllabus（章） | [把分类准确率提高一点，怎样判断这次修改值得交给真实学生？](../../../curriculum/ai-intro.json#L1028) | 1 / 2 | 4.3、4.4 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 模块一 · 生成内容核验单 | 50 | 0 / 4 | 100 | 交付一份无需访问外部账号的核验单。每项给出原始观察、可支持结论和一条修订依据。 |
| 2 | 模块二 · 模型误差复算 | 55 | 0 / 4 | 100 | 用纸笔或本机程序复算。提交计算步骤及一项可能改变结论的假设，错误修订保留原始算式。 |
| 3 | 模块三 · 跨领域应用评审 | 60 | 0 / 4 | 100 | 以展品导览、仿真机器人和课堂提示为独立案例。复核后说明接受或拒绝一条意见的依据。 |
| 4 | 模块四 · 一次离线实验和一次设计迭代 | 90 | 0 / 4 | 100 | 提交实验表、最小程序或手算轨迹、课程设计说明及修订前后差异。先写预期再看样例解析，不把教学数据写成真实试用。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 课程主线 | syllabus | 《人工智能导论 A》通识教育选修课教学大纲 | 北京工业大学信息学部课程团队 | 北京工业大学 | 课程编号 0010923，公开大纲第 56 至 61 页 | 未列 |
| 补充参阅 | press | 人工智能导论 | 郭军（出版社列名，北工大书单另列徐蔚然） | 北京邮电大学出版社 | 第一版，2021 年 10 月 | 9787563565313 |
| 补充参阅 | second | 人工智能：一种现代的方法 | Stuart J. Russell、Peter Norvig | 清华大学出版社 | 第三版英文影印本，2011 年 6 月 | 9787302252955 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| syllabus | [北京工业大学 · 人工智能导论 A](<https://sist.bjut.edu.cn/tongshijiaoyukechengjiaoxuedagangheji-xinxixueyuan.pdf#page=56>) | 2026-12-21 | 已收到 PDF 标头 | PDF 第 56 页列课程对象和教材，第 58 至 59 页列四章及主题，第 60 至 61 页列分模块考核。按明细表的四章组织，未复刻学校平台。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| university | [中国大学 MOOC · 人工智能导论](<https://www.icourse163.org/course/detail.htm?cid=1450299169>) | 2026-12-21 | 已收到网页标题 | 核对机器学习、感知器、反向传播和卷积等主题。该公开课还包括搜索、群智能等内容，不计入本课程四章的覆盖范围。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| press | [北京邮电大学出版社 · 人工智能导论](<https://www.buptpress.com/StaticPage/bookcontent_BF28930010423AE2.html>) | 2026-12-21 | 已核公开索引正文 · 原地址暂未打开 | 出版社书页列郭军、出版日期、书号和目录。北工大书单同时列徐蔚然，授课参考与正式版本著录并列保留。 | 可查书目信息与公开目录，未获正文、例题、插图或配套资源分发授权。 |
| second | [清华大学出版社 · 人工智能：一种现代的方法（第 3 版）](<https://www.tup.tsinghua.edu.cn/bookscenter/book_03508501.html>) | 2026-12-21 | 已收到网页标题 | 核对第三版英文影印本的 ISBN 与 2011 年 6 月出版信息。只作方法论参考，未收入原著文本。 | 只核对公开图书与目录信息，未取得原著或配套材料分发许可。 |
