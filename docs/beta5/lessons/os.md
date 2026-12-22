# 操作系统 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/os) · [课程清单](../curriculum.md) · [范围与复算记录](../os.md) · [全部原始字段](../../../curriculum/os.json)

2026.12.1 · 课程 7/7 单元。上海建桥学院 2050439。共 7 组、25 节、60 项课内任务。19 节有考核直接定位，另 6 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

对应上海建桥学院计科二年级《操作系统》公开本科大纲 2050439 的七单元，原课程 48 学时。以离线时序图、资源表、地址和磁盘轨迹推演为主，辅以本人教学环境可复查的 Linux 小练习。大纲与出版社同书号的副题写法不同，书目按出版社记录。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 资源抽象、特权与内核结构](https://xkr66607.github.io/OneRow-SQL/#/semester/os~1.1) | 常规 | syllabus（章） | [两个应用都觉得自己拥有一片连续内存，物理内存真被平均切开了吗？](../../../curriculum/os.json#L77) | 1 / 1 | 未单列 |
| [1.2 批处理、分时与并行](https://xkr66607.github.io/OneRow-SQL/#/semester/os~1.2) | 常规 | syllabus（章） | [单核电脑上两个下载同时前进，能说明两条计算指令真正同时执行吗？](../../../curriculum/os.json#L115) | 1 / 1 | 1.1 |
| [1.3 虚拟机与可重复实验](https://xkr66607.github.io/OneRow-SQL/#/semester/os~1.3) | 常规 | syllabus（章） | [给虚拟机分配 8 GiB 内存和 80 GiB 磁盘，为什么两项不能相加来判断能否运行？](../../../curriculum/os.json#L153) | 1 / 2 | 2.1 |
| [2.1 图形操作、命令和系统服务](https://xkr66607.github.io/OneRow-SQL/#/semester/os~2.1) | 常规 | syllabus（章） | [点开文件和程序调用读函数，最终是不是都要经过 Shell？](../../../curriculum/os.json#L209) | 1 / 1 | 1.2 |
| [2.2 管道、参数和退出状态](https://xkr66607.github.io/OneRow-SQL/#/semester/os~2.2) | 常规 | syllabus（章） | [竖线把两个命令连起来，传过去的是文件名还是输出内容？](../../../curriculum/os.json#L247) | 1 / 2 | 2.2 |
| [3.1 进程控制、线程与状态](https://xkr66607.github.io/OneRow-SQL/#/semester/os~3.1) | 常规 | syllabus（章） | [下载进度条停着时，程序是在排队等处理器，还是等网络？](../../../curriculum/os.json#L303) | 1 / 1 | 未单列 |
| [3.2 先来先服务与短作业](https://xkr66607.github.io/OneRow-SQL/#/semester/os~3.2) | 常规 | syllabus（章） | [短任务为什么可能等了很久才运行？完成时刻和等待时间怎样区别？](../../../curriculum/os.json#L341) | 1 / 2 | 2.3 |
| [3.3 时间片与优先级](https://xkr66607.github.io/OneRow-SQL/#/semester/os~3.3) | 常规 | syllabus（章） | [把时间片调得更短，所有任务都会更快结束吗？](../../../curriculum/os.json#L389) | 1 / 1 | 1.3 |
| [3.4 进程通信与原子性](https://xkr66607.github.io/OneRow-SQL/#/semester/os~3.4) | 常规 | syllabus（章） | [两名助教各登记一名学生，计数器为什么只增加一次？](../../../curriculum/os.json#L427) | 1 / 1 | 2.4 |
| [3.5 信号量、管程与有界缓冲](https://xkr66607.github.io/OneRow-SQL/#/semester/os~3.5) | 常规 | syllabus（章） | [队列已经满了，生产者为什么不能一边持有队列锁一边等空位？](../../../curriculum/os.json#L465) | 1 / 2 | 1.4 |
| [3.6 死锁条件与银行家算法](https://xkr66607.github.io/OneRow-SQL/#/semester/os~3.6) | 常规 | syllabus（章） | [系统现在还能继续运行，为什么银行家算法有时仍拒绝新的请求？](../../../curriculum/os.json#L513) | 1 / 1 | 1.5、2.5 |
| [3.7 Linux 调度与批处理观察](https://xkr66607.github.io/OneRow-SQL/#/semester/os~3.7) | 选学 | syllabus（章） | [终端显示的优先数据和课堂给出的完成顺序不同，能断定系统调度错了吗？](../../../curriculum/os.json#L551) | 1 / 2 | 未单列 |
| [4.1 动态分区、碎片和合并](https://xkr66607.github.io/OneRow-SQL/#/semester/os~4.1) | 常规 | syllabus（章） | [总空闲 70 KiB，为什么还放不下 40 KiB 的程序段？](../../../curriculum/os.json#L607) | 1 / 1 | 4.1 |
| [4.2 分页地址转换与页表](https://xkr66607.github.io/OneRow-SQL/#/semester/os~4.2) | 常规 | syllabus（章） | [页号可以改变，为什么页内偏移原样保留？](../../../curriculum/os.json#L645) | 1 / 2 | 3.1 |
| [4.3 分段与段页式地址](https://xkr66607.github.io/OneRow-SQL/#/semester/os~4.3) | 常规 | syllabus（章） | [同为偏移 600，为什么能访问代码段却不能访问某个数据段？](../../../curriculum/os.json#L693) | 1 / 1 | 4.2 |
| [4.4 按需装入、缺页与置换](https://xkr66607.github.io/OneRow-SQL/#/semester/os~4.4) | 常规 | syllabus（章） | [刚刚访问过的页面为什么仍可能被 FIFO 换出去？](../../../curriculum/os.json#L732) | 1 / 1 | 3.2 |
| [4.5 工作集、抖动与观察偏差](https://xkr66607.github.io/OneRow-SQL/#/semester/os~4.5) | 常规 | syllabus（章） | [进程越开越多，处理器反而经常空闲，是不是应该再开些程序提高利用率？](../../../curriculum/os.json#L770) | 1 / 2 | 未单列 |
| [5.1 轮询、中断、DMA 与通道](https://xkr66607.github.io/OneRow-SQL/#/semester/os~5.1) | 常规 | syllabus（章） | [磁盘把一大块数据送进内存时，CPU 必须一个字节一个字节搬吗？](../../../curriculum/os.json#L826) | 1 / 1 | 未单列 |
| [5.2 缓冲、设备独立性与假脱机](https://xkr66607.github.io/OneRow-SQL/#/semester/os~5.2) | 常规 | syllabus（章） | [打印应用很快提示已提交，打印机却还没出纸，任务到底完成了吗？](../../../curriculum/os.json#L864) | 1 / 1 | 4.3 |
| [5.3 寻道距离与服务公平性](https://xkr66607.github.io/OneRow-SQL/#/semester/os~5.3) | 常规 | syllabus（章） | [每次都挑离磁头最近的请求，为什么远处的小请求会被拖很久？](../../../curriculum/os.json#L902) | 1 / 2 | 3.3 |
| [6.1 文件对象、索引节点和目录](https://xkr66607.github.io/OneRow-SQL/#/semester/os~6.1) | 常规 | syllabus（章） | [把文件改名，数据块一定跟着换位置吗？](../../../curriculum/os.json#L958) | 1 / 1 | 4.4 |
| [6.2 分配方式、索引块与空闲位图](https://xkr66607.github.io/OneRow-SQL/#/semester/os~6.2) | 常规 | syllabus（章） | [同样大小的文件，为什么有些系统还要额外读一个索引块？](../../../curriculum/os.json#L996) | 1 / 1 | 3.4 |
| [6.3 授权、共享和一致性](https://xkr66607.github.io/OneRow-SQL/#/semester/os~6.3) | 常规 | syllabus（章） | [两个编辑器各自成功保存，为什么合并后还能少掉一位同学的修改？](../../../curriculum/os.json#L1035) | 1 / 2 | 未单列 |
| [7.1 多核、共享内存与加速上限](https://xkr66607.github.io/OneRow-SQL/#/semester/os~7.1) | 常规 | syllabus（章） | [把线程数从一加到八，为什么总时间不可能总是缩成八分之一？](../../../curriculum/os.json#L1091) | 1 / 1 | 3.5 |
| [7.2 网络资源与局部失效](https://xkr66607.github.io/OneRow-SQL/#/semester/os~7.2) | 常规 | syllabus（章） | [在远端提交作业超时，本机能确定服务器没有收到吗？](../../../curriculum/os.json#L1129) | 1 / 2 | 4.5 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 期中 A 卷 · 调度与合作 | 70 | 0 / 5 | 100 | 画出运行、等待、空闲三类时间段。若题目未另说，假设单核，不计切换开销。银行家算法逐项比较向量。 |
| 2 | 期中 B 卷 · 请求与状态 | 70 | 0 / 5 | 100 | 复习状态转换、Shell 流、先后次序、公平与死锁。每题说明能据现象确认什么、还缺什么。 |
| 3 | 期末 A 卷 · 从地址到外存 | 80 | 0 / 5 | 100 | 复习容量与单位、置换轨迹、机械寻道、索引块和并行比例。所有地址从 0 开始，1 KiB 等于 1024 B。 |
| 4 | 期末 B 卷 · 实验报告复查 | 80 | 0 / 5 | 100 | 对手算结果保留初态和每次变化，图示可用文字时序。最后写清哪些结论只在模型假设下成立。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 课程主线 | syllabus | 《操作系统》本科课程教学大纲 | 上海建桥学院信息技术学院 | 上海建桥学院 | 课程代码 2050439，计科二年级，七单元版 | 未列 |
| 补充参阅 | press | 计算机操作系统（慕课版） | 汤小丹、王红玲、姜华、汤子瀛 | 人民邮电出版社 | 第一版，2021 年，课程书单记作微课版 | 9787115561152 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| syllabus | [上海建桥学院 · 操作系统本科大纲](<https://xxjs.gench.edu.cn/_upload/article/files/ad/09/b91f0b9e4f088dd54e9affa38328/81f94e8f-050e-4ce7-8b37-e4a32b27017f.pdf#page=1>) | 2026-12-21 | 已收到 PDF 标头 | 第 1 页列计科二年级、理论 32 学时和实践 16 学时、选用教材。第 3 至 4 页列七单元及 Linux 实验。书单标为微课版，出版社同 ISBN 作慕课版，需以所持书版权页核对。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| university | [东北电力大学 · 操作系统教学大纲](<https://cs.neepu.edu.cn/jxdg/6.caozuoxitong.pdf#page=1>) | 2026-12-21 | 已收到 PDF 标头 | 课程编号 063311205，60 学时。学校使用张尧学等第四版，先修与范围可对照，不与主教学班合并。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| press | [人民邮电出版社 · 计算机操作系统（慕课版）](<https://www.ryjiaoyu.com/book/details/42942>) | 2026-12-21 | 已收到网页标题 | 人邮教育社区核对 ISBN、作者及十二章范围。出版方副题优先于学校书单记录。校内七单元对若干章有合并和删节。 | 可查书目信息与公开目录，未获正文、例题、插图或配套资源分发授权。 |
| second | [中国大学 MOOC · 操作系统](<https://www.icourse163.org/course/detail.htm?cid=1449971191>) | 2026-12-21 | 已收到网页标题 | 参考系统调用、进程、同步与存储等专题的划分。该课 Linux 扩展实验与学校大纲有差异。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
