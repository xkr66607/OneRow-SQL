# 大学计算机基础 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/computing) · [课程清单](../curriculum.md) · [范围与复算记录](../computing.md) · [全部原始字段](../../../curriculum/computing.json)

2026.12.1 · 课程 10/10 编排组。九讲及数据库专题重组，3 项 WPS 实验另组一章。共 10 组、25 节、63 项课内任务。20 节有考核直接定位，另 5 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

按中国大学 MOOC 课程 1002854010 的九讲、数据库专题和三项 WPS 实验重组。适合大一通识入门，文件管理、表格和汇报可离线推演后上机操作。学校编程比重不同，Python 专门教学和特定办公软件版本的逐屏操作另按班级安排。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 机械计算、电子计算与存储程序](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~1.1) | 常规 | syllabus（章） | [用齿轮能做加法，为什么人们还强调存储程序？](../../../curriculum/computing.json#L95) | 1 / 1 | 2.1 |
| [1.2 图灵机、状态与算法边界](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~1.2) | 常规 | syllabus（章） | [看似简单的“找出最后一个打卡者”，为什么还要说明名单何时截止？](../../../curriculum/computing.json#L132) | 1 / 3 | 1.1 |
| [2.1 二进制、十六进制与位权](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~2.1) | 常规 | syllabus（章） | [为什么地址末两位写成 2F，F 怎么能算数字？](../../../curriculum/computing.json#L198) | 1 / 1 | 2.2 |
| [2.2 补码的范围与溢出](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~2.2) | 常规 | syllabus（章） | [两个正整数相加，屏幕为什么会显示成负数？](../../../curriculum/computing.json#L236) | 1 / 1 | 1.2 |
| [2.3 文本编码、字节与换行](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~2.3) | 常规 | syllabus（章） | [三个汉字加两个数字为什么超过了“八字节”限制？](../../../curriculum/computing.json#L273) | 1 / 1 | 1.3 |
| [2.4 小数、浮点与舍入](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~2.4) | 常规 | syllabus（章） | [同样是十进制一位小数，为什么 0.5 容易精确表示，0.1 却不行？](../../../curriculum/computing.json#L311) | 1 / 2 | 2.3 |
| [3.1 处理器、内存与存储层次](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~3.1) | 常规 | syllabus（章） | [磁盘还空着一百多 GB，为什么同时开很多程序仍会卡？](../../../curriculum/computing.json#L366) | 1 / 1 | 未单列 |
| [3.2 接口、外设与吞吐量](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~3.2) | 常规 | syllabus（章） | [一台读卡器标注 480 Mb/s，复制 600 MB 视频只用一秒吗？](../../../curriculum/computing.json#L404) | 1 / 2 | 1.4 |
| [4.1 系统软件与应用分工](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~4.1) | 常规 | syllabus（章） | [打印按钮就在编辑器里，为什么还会提示驱动或队列问题？](../../../curriculum/computing.json#L459) | 1 / 1 | 未单列 |
| [4.2 源程序、翻译与运行环境](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~4.2) | 常规 | syllabus（章） | [电脑上运行正常的一段程序，为什么复制到手机就不一定能跑？](../../../curriculum/computing.json#L497) | 1 / 1 | 2.4 |
| [4.3 移动应用的文件边界](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~4.3) | 常规 | syllabus（章） | [手机上看见刚拍的照片，为什么学习应用里仍提示“无法读取”？](../../../curriculum/computing.json#L535) | 1 / 2 | 未单列 |
| [5.1 路径、扩展名与文件组织](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~5.1) | 常规 | syllabus（章） | [桌面两个同名图标，为什么改了一个另一个没跟着变？](../../../curriculum/computing.json#L591) | 1 / 1 | 1.5 |
| [5.2 窗口、任务与系统设置](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~5.2) | 常规 | syllabus（章） | [关闭一个窗口，为什么任务管理器里还看得到程序？](../../../curriculum/computing.json#L629) | 1 / 2 | 2.5 |
| [6.1 拓扑、交换与路由](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~6.1) | 常规 | syllabus（章） | [教室内多台电脑围着一台交换机连接，任意一根线断开会全班掉线吗？](../../../curriculum/computing.json#L685) | 1 / 1 | 3.1 |
| [6.2 协议层次、带宽和延迟](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~6.2) | 常规 | syllabus（章） | [网速变成原来的十倍，打开很多小页面怎么仍然慢？](../../../curriculum/computing.json#L723) | 1 / 2 | 4.2 |
| [7.1 IP 地址、域名解析与基本服务](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~7.1) | 常规 | syllabus（章） | [明明连着同一个网站，为什么有时会得到不同的 IP 地址？](../../../curriculum/computing.json#L779) | 1 / 1 | 未单列 |
| [7.2 可疑消息、恶意软件与恢复](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~7.2) | 常规 | syllabus（章） | [群里有人发“更新后才能查看成绩”的附件，怎样判断下一步？](../../../curriculum/computing.json#L817) | 1 / 2 | 4.3 |
| [8.1 像素、色深与图像压缩](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~8.1) | 常规 | syllabus（章） | [两张图片都显示为 800×600，为什么文件大小差很多？](../../../curriculum/computing.json#L873) | 1 / 1 | 3.2 |
| [8.2 音频采样与视频码率](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~8.2) | 常规 | syllabus（章） | [只录一分钟声音，为什么立体声原始文件比单声道大一倍？](../../../curriculum/computing.json#L911) | 1 / 3 | 4.1 |
| [9.1 实体、属性与多对多关系](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~9.1) | 常规 | syllabus（章） | [同一门课有多位学生，一个学生又可选多门课，为什么要用第三张表？](../../../curriculum/computing.json#L976) | 1 / 1 | 3.3 |
| [9.2 主键、外键与完整性](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~9.2) | 常规 | syllabus（章） | [删掉一门课以后，选课表里剩下的编号还能指向哪里？](../../../curriculum/computing.json#L1014) | 1 / 1 | 未单列 |
| [9.3 筛选、连接与汇总](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~9.3) | 常规 | syllabus（章） | [三名同学的成绩表统计只得到两份成绩，另一人是零分吗？](../../../curriculum/computing.json#L1051) | 1 / 2 | 4.4 |
| [10.1 文字样式、分页与目录](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~10.1) | 常规 | syllabus（章） | [报告从五页改成七页，能不用一条一条地重打目录页码吗？](../../../curriculum/computing.json#L1107) | 1 / 1 | 4.5 |
| [10.2 表格、相对引用与图表](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~10.2) | 常规 | syllabus（章） | [向下填充同一条公式，为什么有些单元格地址应该跟着变，有些不能变？](../../../curriculum/computing.json#L1144) | 1 / 2 | 3.4 |
| [10.3 演示结构、图表与放映](https://xkr66607.github.io/OneRow-SQL/#/semester/computing~10.3) | 常规 | syllabus（章） | [投影上所有数字都放得下，听众为什么还是看不出变化？](../../../curriculum/computing.json#L1192) | 1 / 2 | 3.5 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 期中 A 卷 · 数字档案入门 | 55 | 0 / 5 | 100 | 准备一张位权表，逐题写出假设和推导。最后复查位宽、单位和文件起点。 |
| 2 | 期中 B 卷 · 机房互助单 | 55 | 0 / 5 | 100 | 画出输入、处理、输出的边界，复习换算、舍入与应用状态。每项提出能改变结论的证据。 |
| 3 | 期末 A 卷 · 校园展览数据包 | 65 | 0 / 5 | 100 | 围绕展览资料交付复习单位、分层、关系表、绝对引用和阅读体验。除算式外写验收依据。 |
| 4 | 期末 B 卷 · 社团线上课程 | 65 | 0 / 5 | 100 | 复习传输时间、持续码率、缺失值与引用。每个结果标出单位、约束和最容易误读之处。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 课程主线 | syllabus | 《大学计算机基础》授课大纲 | 中国大学 MOOC 课程教学团队 | 中国大学 MOOC | 课程号 1002854010，2026 年 12 月核对的九讲及实验版 | 未列 |
| 补充参阅 | syllabus | 大学计算机基础（微课版） | 刘擎、李培、白琳、牛晓晨 | 西安电子科技大学出版社 | 2021 年 8 月，主大纲参考书 | 9787560661681 |
| 补充参阅 | university | 大学信息技术 | 上海市教育委员会组编 | 华东师范大学出版社 | 第三版，2022 年 8 月 | 9787576028867 |
| 补充参阅 | press | 大学计算机基础 | 李暾、毛晓光、刘万伟、陈立前、周竞文、周海芳 | 清华大学出版社 | 第四版，2023 年 6 月 | 9787302636243 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| syllabus | [中国大学 MOOC · 大学计算机基础](<https://www.icourse163.org/course/detail.htm?cid=1002854010>) | 2026-12-21 | 已收到网页标题 | 提供九讲、数据库专题、WPS 文字与表格及演示实验。公开页参考书列刘擎等的微课版，面向一年级，未标当前班级课表。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| university | [上海建桥学院 · 大学信息技术](<https://xxjs.gench.edu.cn/_upload/article/files/18/38/cf8d6ab34080bd907f8323f7951e/b6cc771f-cb62-4d46-8f58-8b5a7376e43d.pdf#page=1>) | 2026-12-21 | 已收到 PDF 标头 | 2024 级非计算机专业专科大纲，第 1 页有 32 学时、理论实践安排及教材版本，说明同类通识课也有不同的书和考查方式。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| press | [清华大学出版社 · 大学计算机基础（第 4 版）](<https://www.tup.tsinghua.edu.cn/bookscenter/book_10014901.html>) | 2026-12-21 | 已收到网页标题 | 可核对出版时间、作者、ISBN 和信息表示、系统、网络、数据库及多媒体主题。该版含 Python 实践，和本课实验重点有差异。 | 可查书目信息与公开目录，未获正文、例题、插图或配套资源分发授权。 |
| second | [海南医科大学 · 大学计算机基础](<https://www.muhn.edu.cn/__local/7/13/3C/F0303A74F1F3637C66047A7EE1B_FBC26B19_65FC8.pdf#page=8>) | 2026-12-21 | 已收到 PDF 标头 | 课程编码 2301002K，2024 年 7 月临床本科新医科班大纲，第 7 至 8 页列数字化、数据处理与 Python 等主题及参考教材。仅用于比较专业范围。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
