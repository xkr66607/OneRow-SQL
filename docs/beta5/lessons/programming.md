# 程序设计基础 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/programming) · [课程清单](../curriculum.md) · [范围与复算记录](../programming.md) · [全部原始字段](../../../curriculum/programming.json)

2026.12.1 · 课程 11/11 单元。上海建桥学院 2050419，C 语言。共 11 组、25 节、64 项课内任务。20 节有考核直接定位，另 5 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

以上海建桥学院 2050419 公开本科大纲的 11 单元为主线，采用 C17 的常用子集。该大纲面向 2023 级网络工程中本贯通，原课 64 学时。适合初学者对照自学，不代表所在学校的学期或考试范围。示例中的文本操作针对简单 ASCII 样本，数值和下标另列约束。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 源文件、构建和第一个程序](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~1.1) | 常规 | syllabus（章） | [写好的 .c 文件能直接当成可执行文件吗？](../../../curriculum/programming.json#L77) | 1 / 1 | 2.1 |
| [1.2 测试样本与定位错误](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~1.2) | 常规 | syllabus（章） | [有一组输入能得到正确结果，为什么老师还要看失败样本？](../../../curriculum/programming.json#L114) | 1 / 2 | 1.1 |
| [2.1 定义、初始化与赋值](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~2.1) | 常规 | syllabus（章） | [数学上 x=x+1 不可能成立，在程序里为什么有用？](../../../curriculum/programming.json#L170) | 1 / 1 | 未单列 |
| [2.2 格式化输入和输出](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~2.2) | 常规 | syllabus（章） | [scanf 读整数为什么写 &n，而 printf 打印整数却只写 n？](../../../curriculum/programming.json#L208) | 1 / 2 | 1.2 |
| [3.1 数值范围、整数除法与转换](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~3.1) | 常规 | syllabus（章） | [已经用 double 变量存结果，为什么 5 除以 2 还是得 2？](../../../curriculum/programming.json#L264) | 1 / 2 | 1.3 |
| [3.2 字符、表达式和数学函数](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~3.2) | 常规 | syllabus（章） | [读到字符 '7'，直接加 1 为什么得不到整数 8？](../../../curriculum/programming.json#L312) | 1 / 2 | 2.2 |
| [4.1 关系运算、短路和区间](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~4.1) | 常规 | syllabus（章） | [数学上的 0≤x≤100 能直接改成 0&lt;=x&lt;=100 吗？](../../../curriculum/programming.json#L368) | 1 / 1 | 未单列 |
| [4.2 多分支、嵌套与 switch](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~4.2) | 常规 | syllabus（章） | [为什么执行一个 case 之后，下一项的提示也被打印出来了？](../../../curriculum/programming.json#L406) | 1 / 2 | 2.3 |
| [5.1 for、while 与循环不变量](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~5.1) | 常规 | syllabus（章） | [从 0 开始循环 n 次，最后的下标应该写 n 还是 n−1？](../../../curriculum/programming.json#L462) | 1 / 2 | 2.4 |
| [5.2 哨兵、break 与 continue](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~5.2) | 常规 | syllabus（章） | [输入一个标志值结束时，怎样保证它不会被当成正常成绩？](../../../curriculum/programming.json#L512) | 1 / 2 | 1.4 |
| [6.1 文件流、模式与资源释放](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~6.1) | 常规 | syllabus（章） | [第二次运行后，昨天写进日志的记录怎么全不见了？](../../../curriculum/programming.json#L568) | 1 / 1 | 1.5 |
| [6.2 逐项读取、末尾与格式错误](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~6.2) | 常规 | syllabus（章） | [feof 返回假，下一次 fscanf 就肯定能读到一个数吗？](../../../curriculum/programming.json#L606) | 1 / 2 | 2.5 |
| [7.1 原型、调用和按值传参](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~7.1) | 常规 | syllabus（章） | [函数里明明把 n 加了 1，调用者的 n 为什么没变？](../../../curriculum/programming.json#L662) | 1 / 1 | 未单列 |
| [7.2 宏展开和函数边界](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~7.2) | 常规 | syllabus（章） | [宏定义看上去像函数，为什么传入 2+3 后结果却出乎意料？](../../../curriculum/programming.json#L701) | 1 / 1 | 4.1 |
| [7.3 递归与终止度量](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~7.3) | 选学 | syllabus（章） | [函数调用自己，怎样保证最终能返回？](../../../curriculum/programming.json#L739) | 1 / 2 | 未单列 |
| [8.1 地址、间接访问与交换](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~8.1) | 常规 | syllabus（章） | [把两个变量的地址传入函数，仍然是按值传递吗？](../../../curriculum/programming.json#L795) | 1 / 1 | 3.3 |
| [8.2 作用域、存储期与函数结果](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~8.2) | 常规 | syllabus（章） | [函数内部定义的计数器，为什么有的每次都从零开始，有的会累加？](../../../curriculum/programming.json#L833) | 1 / 2 | 4.5 |
| [9.1 下标、遍历与统计](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~9.1) | 常规 | syllabus（章） | [数组声明了十格，只读进三个值，求均值时分母为什么不能用十？](../../../curriculum/programming.json#L889) | 1 / 1 | 未单列 |
| [9.2 顺序查找与折半边界](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~9.2) | 常规 | syllabus（章） | [有重复成绩时，怎样找到第一个不小于目标的位置？](../../../curriculum/programming.json#L928) | 1 / 2 | 3.4 |
| [9.3 选择排序与冒泡排序](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~9.3) | 常规 | syllabus（章） | [第一轮过后最小值到了开头，能凭这一点判断用的是选择排序吗？](../../../curriculum/programming.json#L976) | 1 / 2 | 4.4 |
| [10.1 终止符、长度和安全拼接](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~10.1) | 常规 | syllabus（章） | [char name[3] 存三个英文字母后，为什么不能直接按字符串输出？](../../../curriculum/programming.json#L1032) | 1 / 1 | 4.3 |
| [10.2 fgets、文件行与文本比较](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~10.2) | 常规 | syllabus（章） | [读取一行文字后，看起来完全一样，strcmp 为什么还说不相等？](../../../curriculum/programming.json#L1070) | 1 / 1 | 3.2 |
| [10.3 截取和朴素模式匹配](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~10.3) | 常规 | syllabus（章） | [已经匹配了两个字符又失配，为什么朴素搜索只把起点右移一格？](../../../curriculum/programming.json#L1108) | 1 / 2 | 4.2 |
| [11.1 成员、结构指针与按值传递](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~11.1) | 常规 | syllabus（章） | [函数里把某位同学的分数改了，主表为什么没有改变？](../../../curriculum/programming.json#L1165) | 1 / 1 | 3.1 |
| [11.2 结构数组、稳定排序与报告](https://xkr66607.github.io/OneRow-SQL/#/semester/programming~11.2) | 常规 | syllabus（章） | [成绩排序后每一列都像是对的，为什么学号和分数却对不上了？](../../../curriculum/programming.json#L1204) | 1 / 2 | 3.5 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 期中 A 卷 · 机房计时器 | 65 | 0 / 5 | 100 | 练习从输入约定得到边界表，再写 C17 片段或伪代码。每个失败分支说明是否保留已有数据。 |
| 2 | 期中 B 卷 · 手工跟踪和改错 | 65 | 0 / 5 | 100 | 先按语句填写旧值和新值，再针对一处故障提出能检验修改的对照。 |
| 3 | 期末 A 卷 · 课程成绩单 | 85 | 0 / 5 | 100 | 约定最多 100 条，学号为恰好四位 ASCII 数字，分数为 0 至 100 的整数。要求保留原表，展示各项失败处理。 |
| 4 | 期末 B 卷 · 文本和边界复核 | 85 | 0 / 5 | 100 | 使用独立样本。所有指针指向有效对象的要求、失败返回值和长度单位都要明确，递归选学不纳入。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 课程主线 | syllabus | 《程序设计基础（C 语言）》本科课程教学大纲 | 上海建桥学院信息技术学院 | 上海建桥学院 | 课程代码 2050419，2023 级网络工程中本贯通，11 单元 | 未列 |
| 补充参阅 | press | C 语言程序设计 | 何钦铭、颜晖 | 高等教育出版社 | 第四版，2020 年 8 月，上海建桥学院课程书单 | 9787040545067 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| syllabus | [上海建桥学院 · 程序设计基础（C 语言）](<https://xxjs.gench.edu.cn/_upload/article/files/8b/23/c752e66549bcbcc9218cdc0c07b6/e029af6f-4374-4e8e-8c79-49bc7d0f9cd6.pdf#page=1>) | 2026-12-21 | 已收到 PDF 标头 | PDF 第 1 页给课程名称、对象、教材及书号，第 3 至 4 页列 11 个教学单元的内容和重点。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| university | [东北电力大学 · 程序设计基础](<https://cs.neepu.edu.cn/jxdg/1.chengxushejijichu.pdf#page=1>) | 2026-12-21 | 已收到 PDF 标头 | 课程代码 063210092，计算机科学与技术专业，52 学时，参考用书与主线有差异。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| press | [高等教育出版社 · C 语言程序设计（第 4 版）](<https://xuanshu.hep.com.cn/front/book/findBookDetails?bookId=61f2d2b4938b7cc2960ee599>) | 2026-12-21 | 已收到网页标题 | 与上海建桥学院书单交叉核对作者、版次和 ISBN。书中另有编译预处理与命令行参数，章节次序与学校大纲不同。 | 可查书目信息与公开目录，未获正文、例题、插图或配套资源分发授权。 |
| second | [中国大学 MOOC · 程序设计基础](<https://www.icourse163.org/course/detail.htm?cid=1002528022>) | 2026-12-21 | 已收到网页标题 | 对照 12 讲中的表达式、循环、函数、宏、数组与指针，文件和结构类型按学校大纲保留。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
