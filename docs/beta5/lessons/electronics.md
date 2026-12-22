# 电工电子技术 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics) · [课程清单](../curriculum.md) · [范围与复算记录](../electronics.md) · [全部原始字段](../../../curriculum/electronics.json)

2026.12.1 · 课程 10/10 章。课程 1207182804。共 10 组、29 节、73 项课内任务。20 节有考核直接定位，另 9 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

按中国大学 MOOC 课程 1207182804 的十章公开授课大纲编排，覆盖电路、电机和控制、模拟与数字电子基础。将直播复习、器件导入合入相应章。全部为理想模型、离线算例和纸面仿真，不涉及真实接线、设备起动或实验操作。校内授课进度、实验和选学需另核。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 参考方向、电位差与功率](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~1.1) | 常规 | syllabus（章） | [算出电流是负数，就表示电路有错吗？](../../../curriculum/electronics.json#L93) | 1 / 1 | 未单列 |
| [1.2 串并联、开路与带载](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~1.2) | 常规 | syllabus（章） | [一个分压模型空载给出 6 V，接入负载后为何下滑？](../../../curriculum/electronics.json#L131) | 1 / 2 | 未单列 |
| [1.3 节点电流和回路电压](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~1.3) | 常规 | syllabus（章） | [同一条支路在两个回路中，方程要写两次电流吗？](../../../curriculum/electronics.json#L179) | 1 / 1 | 1.1 |
| [1.4 叠加、源变换与端口等效](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~1.4) | 常规 | syllabus（章） | [不同电源分别算出的功率，能像电流一样相加吗？](../../../curriculum/electronics.json#L216) | 1 / 2 | 2.1 |
| [2.1 峰值、有效值与相位差](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~2.1) | 常规 | syllabus（章） | [同一正弦波标 10 V 和 14.14 V，哪一个错了？](../../../curriculum/electronics.json#L271) | 1 / 1 | 未单列 |
| [2.2 RLC 阻抗与功率平衡](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~2.2) | 常规 | syllabus（章） | [电感和电容各有压降，为何相加反而可能接近零？](../../../curriculum/electronics.json#L309) | 1 / 2 | 1.2 |
| [2.3 对称三相的线量与相量](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~2.3) | 常规 | syllabus（章） | [三相相电压相加为零，负载为什么仍可得到功率？](../../../curriculum/electronics.json#L357) | 1 / 2 | 2.2 |
| [3.1 安匝、磁阻与气隙](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~3.1) | 常规 | syllabus（章） | [气隙很短，为什么能影响整个磁路？](../../../curriculum/electronics.json#L412) | 1 / 1 | 2.3 |
| [3.2 正弦感应电动势与理想变压器](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~3.2) | 常规 | syllabus（章） | [一次匝数翻倍，为什么同一负载折算过去的阻抗变为四倍？](../../../curriculum/electronics.json#L450) | 1 / 2 | 1.3 |
| [4.1 旋转磁场、极对和转差](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~4.1) | 常规 | syllabus（章） | [转子若正好跟磁场同速，为什么通常不能再带负载？](../../../curriculum/electronics.json#L506) | 1 / 1 | 未单列 |
| [4.2 等效支路与气隙功率](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~4.2) | 常规 | syllabus（章） | [转子铜耗已经算过，为什么求轴功率时还要再扣一项？](../../../curriculum/electronics.json#L544) | 1 / 1 | 1.4 |
| [4.3 机械特性、起动与稳定性仿真](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~4.3) | 常规 | syllabus（章） | [两条转矩曲线相交，就一定能稳定运转吗？](../../../curriculum/electronics.json#L582) | 1 / 2 | 2.4 |
| [5.1 元件功能与逻辑状态](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~5.1) | 常规 | syllabus（章） | [灯亮就能证明执行部件已经动作了吗？](../../../curriculum/electronics.json#L638) | 1 / 1 | 2.5 |
| [5.2 保持逻辑与优先级测试](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~5.2) | 常规 | syllabus（章） | [开始按钮只按一拍，为什么动画仍在运行？](../../../curriculum/electronics.json#L675) | 1 / 2 | 1.5 |
| [6.1 载流子与二极管的判区](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~6.1) | 常规 | syllabus（章） | [是不是只要阳极电位略高，二极管就必有很大的电流？](../../../curriculum/electronics.json#L731) | 1 / 1 | 未单列 |
| [6.2 稳压支路的电流预算](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~6.2) | 常规 | syllabus（章） | [稳压值写着 4 V，输出为何仍随负载变化？](../../../curriculum/electronics.json#L768) | 1 / 2 | 3.1 |
| [6.3 双极型晶体管的三个工作区](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~6.3) | 常规 | syllabus（章） | [给了电流放大倍数，为什么还不能直接乘基极电流？](../../../curriculum/electronics.json#L816) | 1 / 2 | 4.1 |
| [7.1 共射偏置与反相](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~7.1) | 常规 | syllabus（章） | [放大器输出变小也可能代表输入变大吗？](../../../curriculum/electronics.json#L872) | 1 / 1 | 未单列 |
| [7.2 分压偏置与负反馈](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~7.2) | 常规 | syllabus（章） | [同样的分压比，为什么换一套更大的电阻后工作点改变？](../../../curriculum/electronics.json#L910) | 1 / 1 | 3.2 |
| [7.3 射极输出器与负载效应](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~7.3) | 常规 | syllabus（章） | [电压增益不到 1 的级，为什么还能提高负载端电压？](../../../curriculum/electronics.json#L948) | 1 / 2 | 4.2 |
| [8.1 反馈极性与虚短条件](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~8.1) | 常规 | syllabus（章） | [运放两个输入端没连在一起，为什么有时能当成等电位？](../../../curriculum/electronics.json#L1004) | 1 / 1 | 未单列 |
| [8.2 反相、同相与加权求和](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~8.2) | 常规 | syllabus（章） | [两个输入同时送到反相节点，能分别控制它们的权重吗？](../../../curriculum/electronics.json#L1042) | 1 / 2 | 3.3 |
| [8.3 积分、阈值比较与限幅](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~8.3) | 常规 | syllabus（章） | [恒定输入经过模拟积分器，输出为什么不是恒定？](../../../curriculum/electronics.json#L1090) | 1 / 2 | 4.3 |
| [9.1 与或非、异或与门等价](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~9.1) | 常规 | syllabus（章） | [两个输入不同才点亮，为什么用一个或门会多亮一次？](../../../curriculum/electronics.json#L1146) | 1 / 1 | 未单列 |
| [9.2 TTL 接口与噪声容限](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~9.2) | 常规 | syllabus（章） | [输出被称作高电平，为什么后级不一定可靠认成 1？](../../../curriculum/electronics.json#L1183) | 1 / 1 | 4.4 |
| [9.3 从真值表到组合逻辑](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~9.3) | 常规 | syllabus（章） | [一位加法里“和”和“进位”为什么要分两路？](../../../curriculum/electronics.json#L1221) | 1 / 3 | 3.4 |
| [10.1 边沿触发与保持](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~10.1) | 常规 | syllabus（章） | [输入在两个时钟沿之间变了两次，输出也会变两次吗？](../../../curriculum/electronics.json#L1287) | 1 / 1 | 未单列 |
| [10.2 并行装载和移位寄存器](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~10.2) | 常规 | syllabus（章） | [先改第一位再读第二位，会不会把刚写的新值一路传到底？](../../../curriculum/electronics.json#L1325) | 1 / 1 | 3.5 |
| [10.3 模数、分频和非法状态](https://xkr66607.github.io/OneRow-SQL/#/semester/electronics~10.3) | 常规 | syllabus（章） | [用三位二进制计六次，其余两个编码怎么办？](../../../curriculum/electronics.json#L1362) | 1 / 2 | 4.5 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 期中独立卷 A | 90 | 0 / 5 | 100 | 给定数据只用于仿真。先标方向和单位，再用 KCL 或能量账反查，状态题逐拍读旧值。 |
| 2 | 期中独立卷 B | 90 | 0 / 5 | 100 | 本卷独立使用虚拟工作点。检查端口与内部量的区别，按相量类型换算，明确未给量不可推断。 |
| 3 | 期末独立卷 A | 100 | 0 / 5 | 100 | 先写模型假设。比较电流区间，再检查增益和限幅，逻辑题给完整真值表或逐拍轨迹。 |
| 4 | 期末独立卷 B | 100 | 0 / 5 | 100 | 卷面均用虚拟参数。提交模型切换依据、单位、逻辑或时序反例。不能用实际接线代替分析。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 课程主线 | syllabus | 《电工电子技术》公开授课大纲 | 电工电子技术课程组 | 中国大学 MOOC | 课程号 1207182804，十章版 | 未列 |
| 补充参阅 | press | 电工学简明教程 | 秦曾煌 | 高等教育出版社 | 第三版，教材书目日期 2015 年 3 月 | 9787040344967 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| syllabus | [中国大学 MOOC · 电工电子技术](<https://www.icourse163.org/course/detail.htm?cid=1207182804>) | 2026-12-21 | 已收到网页标题 | 核对第 1 至 10 章主题和课程书单。秦曾煌第三版在这里标 2015 年 10 月，出版社同版物料书目记为 2015 年 3 月，实际印次需核版权页。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| university | [北京工业大学 · 电工电子技术 1、2 教学大纲](<https://undergrad.bjut.edu.cn/__local/6/F4/43/C03FE3248FD92287CFC443C42F4_133A2D43_E033C5.pdf#page=31>) | 2026-12-21 | 已收到 PDF 标头 | 机械工程专业课程编码 0007223 和 0008002 分别为 32、48 学时，先修与上下册安排可对照。学校两门课的试卷范围未合并计入主大纲。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| press | [高等教育出版社 · 电工学简明教程（第三版）](<https://xuanshu.hep.com.cn/front/book/findBookDetails?bookId=63f104ec938b7cc2960ef925>) | 2026-12-21 | 已收到网页标题 | 核实秦曾煌编著版次、ISBN 及上篇电工、下篇电子的范围。物料号 34496-A1 页面出版时间为 2015 年 3 月 17 日。 | 可查书目信息与公开目录，未获正文、例题、插图或配套资源分发授权。 |
| second | [上海建桥学院 · 电工电子技术课程大纲](<https://gzxy.gench.edu.cn/_upload/article/files/04/7f/5e8207994b31b304ad58702175ab/231b6062-0cd3-479e-9903-50fad79a9db2.pdf#page=1>) | 2026-12-21 | 已收到 PDF 标头 | 0080036 面向机电一体化一年级，64 学时，选林平勇版。用于核对基础顺序与不同班型，不主张练习覆盖这门课的实践学时。 | 核对公开课程范围及书目，未转载讲稿、原题或课件。 |
| supplement | [MIT OpenCourseWare · Circuits and Electronics](<https://ocw.mit.edu/courses/6-002-circuits-and-electronics-spring-2007/pages/lecture-notes/>) | 2026-12-21 | 已收到网页标题 | 讲义目录第 2、3、20 讲可核对电路分析、叠加与端口等效、运算放大器主题。 | 仅作主题核对并提供原站入口，不分发原讲义。 |
| notes | [University of Utah · ECE 3600 异步电机算例](<https://my.ece.utah.edu/~ece3600/ECE3600_Week08_F22.pdf#page=12>) | 2026-12-21 | 已收到 PDF 标头 | 交叉检查转差率、气隙功率、转换功率和转矩的关系。原课程的例题数据和图示未采用。 | 仅链接公开教学材料，自编仿真算例。 |
