# 数据结构 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/structures) · [课程清单](../curriculum.md) · [范围与复算记录](../structures.md) · [全部原始字段](../../../curriculum/structures.json)

2026.12.23.1 · 课程 12/12 讲。浙大课程 93001，原序重组。共 12 组、32 节、85 项课内任务。20 节有考核直接定位，另 12 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

对照浙江大学中国大学 MOOC 93001 的十二讲重组，适合已会基本程序设计的本科生。以可手工执行的状态推演、边界构造和复杂度论证为主，编程与判题由本班环境补充。大纲包含 KMP，配套教材另有 C 语言复习，顺序及分节有差异。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 抽象数据类型与存储选择](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~1.1) | 常规 | syllabus（章） | [同样是一份报名名单，为什么有人用数组，有人用链表？](../../../curriculum/structures.json#L86) | 1 / 1 | 未单列 |
| [1.2 规模、循环次数与辅助空间](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~1.2) | 常规 | syllabus（章） | [两个循环嵌在一起就一定是平方级吗？](../../../curriculum/structures.json#L124) | 1 / 2 | 2.1 |
| [1.3 最大连续子列和](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~1.3) | 常规 | syllabus（章） | [已经扫过的部分为负，为什么后面可以放心舍弃它？](../../../curriculum/structures.json#L172) | 1 / 2 | 1.1 |
| [2.1 顺序表、链表与指针反转](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~2.1) | 常规 | syllabus（章） | [单链表反转时只把 next 指回前一项，后面的节点去哪了？](../../../curriculum/structures.json#L228) | 4 / 1 | 未单列 |
| [2.2 栈、括号与后缀运算](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~2.2) | 常规 | syllabus（章） | [两个操作数出栈，做减法时谁减谁？](../../../curriculum/structures.json#L313) | 1 / 1 | 2.2 |
| [2.3 循环队列与空满条件](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~2.3) | 常规 | syllabus（章） | [数组尾端已经用到最后一格，前面的空位还能再用吗？](../../../curriculum/structures.json#L351) | 1 / 1 | 1.2 |
| [2.4 有序项合并与稀疏多项式](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~2.4) | 常规 | syllabus（章） | [两个最高次很高但项数很少的多项式，能不把每个零系数都存下来吗？](../../../curriculum/structures.json#L389) | 1 / 2 | 未单列 |
| [3.1 树、森林与孩子兄弟表示](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~3.1) | 常规 | syllabus（章） | [一个部门可有许多下属，为什么每个节点只设两个链接也够？](../../../curriculum/structures.json#L445) | 1 / 1 | 未单列 |
| [3.2 二叉树的顺序和链式存储](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~3.2) | 常规 | syllabus（章） | [同样只有四个节点，一棵树要放四格，另一棵却会用到第十五格？](../../../curriculum/structures.json#L483) | 1 / 1 | 未单列 |
| [3.3 深度、层序与同构](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~3.3) | 常规 | syllabus（章） | [知道先序和后序，为什么有时仍分不清左孩子与右孩子？](../../../curriculum/structures.json#L521) | 1 / 3 | 1.3 |
| [4.1 搜索、插入与删除](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~4.1) | 常规 | syllabus（章） | [删去一个有两个孩子的节点，能直接让任意一个孩子顶上来吗？](../../../curriculum/structures.json#L589) | 1 / 1 | 未单列 |
| [4.2 AVL 树的旋转](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~4.2) | 常规 | syllabus（章） | [插入新键后平衡因子变成 2，为什么有时一次旋转不够？](../../../curriculum/structures.json#L627) | 1 / 2 | 2.3 |
| [5.1 优先队列与二叉堆](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~5.1) | 常规 | syllabus（章） | [最小堆顶一定最小，为什么从第二格开始读并不一定有序？](../../../curriculum/structures.json#L684) | 1 / 1 | 1.4 |
| [5.2 哈夫曼树与前缀编码](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~5.2) | 常规 | syllabus（章） | [短码和长码混在一起，阅读器怎样知道某个字母结束了？](../../../curriculum/structures.json#L722) | 1 / 1 | 2.4 |
| [5.3 并查集与连通分组](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~5.3) | 常规 | syllabus（章） | [两位同学之间隔着好几位共同朋友，要知道他们是否同组，需要每次重走全部关系吗？](../../../curriculum/structures.json#L760) | 1 / 2 | 2.5 |
| [6.1 顶点、方向与邻接表示](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~6.1) | 常规 | syllabus（章） | [一张有两千个站点的稀疏路线图，需要存四百万个位置吗？](../../../curriculum/structures.json#L816) | 1 / 1 | 未单列 |
| [6.2 广度、深度与覆盖半径](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~6.2) | 常规 | syllabus（章） | [为什么最先用 DFS 找到的一条路，不一定经过最少的站？](../../../curriculum/structures.json#L854) | 1 / 3 | 1.5 |
| [7.1 非负权单源最短路](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~7.1) | 常规 | syllabus（章） | [有一条直达边，为什么 Dijkstra 还要等目标点被选定才停？](../../../curriculum/structures.json#L921) | 1 / 1 | 3.1 |
| [7.2 多源距离与中转顺序](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~7.2) | 常规 | syllabus（章） | [在全校任意两栋楼之间查询路线，为什么更新矩阵时要把中转点循环放在外层？](../../../curriculum/structures.json#L959) | 1 / 2 | 4.2 |
| [8.1 Prim、Kruskal 与最小生成树](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~8.1) | 常规 | syllabus（章） | [从宿舍到每栋楼都走最短路线，为什么总铺线费用不一定最低？](../../../curriculum/structures.json#L1015) | 1 / 1 | 3.2 |
| [8.2 拓扑序与关键路径](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~8.2) | 常规 | syllabus（章） | [两门课都可以先修，为什么一种拓扑序并不代表唯一的学习安排？](../../../curriculum/structures.json#L1054) | 1 / 2 | 4.1 |
| [9.1 冒泡、插入与逆序对](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~9.1) | 常规 | syllabus（章） | [一份基本有序的成绩单只新增一项，是否值得从头重排？](../../../curriculum/structures.json#L1109) | 1 / 1 | 未单列 |
| [9.2 希尔排序与堆排序](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~9.2) | 常规 | syllabus（章） | [排序中途末尾已有几个最大值，怎样判断前面的无序段是堆还是普通数组？](../../../curriculum/structures.json#L1147) | 1 / 1 | 未单列 |
| [9.3 归并排序与稳定性](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~9.3) | 常规 | syllabus（章） | [两半各自排好序，怎样只扫描一次就合成完整序列？](../../../curriculum/structures.json#L1185) | 1 / 2 | 3.3 |
| [10.1 快速排序的分区](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~10.1) | 常规 | syllabus（章） | [一次快速排序分区结束后，枢轴两侧为什么仍可能很乱？](../../../curriculum/structures.json#L1241) | 3 / 1 | 未单列 |
| [10.2 表排序与置换环](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~10.2) | 常规 | syllabus（章） | [记录里有整张图片，能不能只排编号，避免比较一次就搬运一张图？](../../../curriculum/structures.json#L1312) | 1 / 1 | 未单列 |
| [10.3 低位优先基数与算法选择](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~10.3) | 常规 | syllabus（章） | [先按个位排再按十位排，为什么个位的工作没有白做？](../../../curriculum/structures.json#L1350) | 1 / 2 | 4.3 |
| [11.1 地址映射与装填因子](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~11.1) | 常规 | syllabus（章） | [学号很多而数组只有十一个位置，两个学号落在同一格是不是程序一定错了？](../../../curriculum/structures.json#L1406) | 1 / 1 | 未单列 |
| [11.2 线性探测与删除状态](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~11.2) | 常规 | syllabus（章） | [开放寻址表删去一项后，为什么把该槽直接清空会让另一项查不到？](../../../curriculum/structures.json#L1444) | 1 / 1 | 3.4 |
| [11.3 平均查找代价与词频统计](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~11.3) | 常规 | syllabus（章） | [一张词表平均查找只要两次，为什么个别词要等很久？](../../../curriculum/structures.json#L1482) | 1 / 2 | 4.4 |
| [12.1 从操作痕迹还原约束](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~12.1) | 常规 | syllabus（章） | [只有排序中间帧或散列表最终状态，哪些操作先后可以确定，哪些不能？](../../../curriculum/structures.json#L1538) | 1 / 1 | 4.5 |
| [12.2 KMP 前缀表与重叠匹配](https://xkr66607.github.io/OneRow-SQL/#/semester/structures~12.2) | 常规 | syllabus（章） | [模式已经匹配四个字，下一字不同，为什么不用把正文位置退回去？](../../../curriculum/structures.json#L1578) | 1 / 3 | 3.5 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 期中 A 卷 · 候补与组织关系 | 70 | 0 / 5 | 100 | 先约定下标、空状态和操作顺序。每题附可复查的中间状态，并检查边界或代价。 |
| 2 | 期中 B 卷 · 结构不变量 | 70 | 0 / 5 | 100 | 复习最坏代价、链式读写、树高约定和连通代表。尽量用最短反例否定错误判断。 |
| 3 | 期末 A 卷 · 路线和索引 | 80 | 0 / 5 | 100 | 复习各种图算法选边的不同依据，画出排序有序区、开放寻址探测路径和字符串回退过程。 |
| 4 | 期末 B 卷 · 依赖与中间状态 | 80 | 0 / 5 | 100 | 先明确每个表的下标含义及概率假设。图题需要说明路径允许的中转点和活动时长约定。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 课程主线 | syllabus | 浙江大学《数据结构》公开授课大纲 | 陈越、何钦铭 | 中国大学 MOOC | 课程号 93001，2026 年 12 月核对的十二讲版 | 未列 |
| 补充参阅 | press | 数据结构 | 陈越、何钦铭、徐镜春、魏宝刚、杨枨 | 高等教育出版社 | 第二版，2016 年 6 月，完整作者见课程书目 | 9787040451108 |
| 补充参阅 | second | 数据结构（C 语言版） | 严蔚敏、李冬梅、吴伟民 | 人民邮电出版社 | 第二版，2021 年，河南农业大学课程书目 | 9787115576668 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| syllabus | [浙江大学 · 数据结构授课大纲](<https://www.icourse163.org/course/detail.htm?cid=93001>) | 2026-12-21 | 已收到网页标题 | 12 讲的主题、主讲人和教辅书目。原平台编程专场与习题选讲用自编问题替代，未复制原题。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| university | [南京航空航天大学 · 数据结构 A](<https://changkong.nuaa.edu.cn/_t1144/2023/0919/c10306a319840/page.htm>) | 2026-12-21 | 已收到网页标题 | 长空学院 2023 年 9 月 19 日介绍所开课程、推荐的第二版与五位作者，并给出对应的浙大慕课编号。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| press | [高等教育出版社 · 数据结构（第 2 版）](<https://xuanshu.hep.com.cn/front/book/findBookDetails?bookId=59cf22f5ba9eb884cf821196>) | 2026-12-21 | 已收到网页标题 | 核对 ISBN、陈越署名及全书八章结构。出版社详情页与学校推荐书目均列 2016 年 6 月，采用详情页月份。 | 可查书目信息与公开目录，未获正文、例题、插图或配套资源分发授权。 |
| second | [河南农业大学 · 信息类课程大纲](<https://xinxi.henau.edu.cn/__local/D/71/38/DFC4382D2A26E6956B8BC293225_8725C573_218D02.pdf?e=.pdf#page=194>) | 2026-12-21 | 已收到 PDF 标头 | PDF 第 194 页列严蔚敏等第二版及配套实验用书，说明另一种学校用书与课程范围。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
