# 概率论与数理统计 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/probability) · [课程清单](../curriculum.md) · [范围与复算记录](../probability.md) · [全部原始字段](../../../curriculum/probability.json)

2026.12.21.1 · 教材 65/65 节。浙大五版，含第 10 章及后续。共 15 组、65 节、179 项课内任务。24 节有考核直接定位，另 41 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

对照浙江大学盛骤等编第五版，自编 15 章 65 节，含 3 节星号选学，第 10–15 章保留自助法、R、随机过程和时间序列。通用自学范围，一学期主干及扩展卷分列。资料与算例已交叉核对，未经教师审定。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 随机试验](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~1.1) | 常规 | hep、nce | [用同一台设备测十次，怎样才算做了十次可比较的随机试验？](../../../curriculum/probability.json#L163) | 1 / 1 | 未单列 |
| [1.2 样本空间、随机事件](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~1.2) | 常规 | hep、nce | [连续两次投篮，“至少一次命中”和“恰好一次命中”差在哪个结果？](../../../curriculum/probability.json#L207) | 3 / 0 | 2.1 |
| [1.3 频率与概率](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~1.3) | 常规 | hep、nce | [两个班提交率分别为 90% 和 60%，把两数平均就是全体提交率吗？](../../../curriculum/probability.json#L256) | 1 / 1 | 未单列 |
| [1.4 等可能概型（古典概型）](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~1.4) | 常规 | hep、nce | [两枚骰子的点数和有 11 种可能，为什么不能说每种概率都是 1/11？](../../../curriculum/probability.json#L300) | 1 / 1 | 1.1 |
| [1.5 条件概率](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~1.5) | 常规 | hep、nce | [“晚交的作业里有多少做过修改”和“做过修改的作业里有多少晚交”为什么会相差很大？](../../../curriculum/probability.json#L345) | 2 / 1 | 1.3 |
| [1.6 独立性](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~1.6) | 常规 | hep、nce | [两次事件不能同时发生，是说明它们相互独立吗？](../../../curriculum/probability.json#L395) | 1 / 2 | 未单列 |
| [2.1 随机变量](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~2.1) | 常规 | hep、nce | [把两次掷骰结果记成总点数，为什么结果空间有 36 个点，记录值却只有 11 种？](../../../curriculum/probability.json#L488) | 1 / 1 | 未单列 |
| [2.2 离散型随机变量及其分布律](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~2.2) | 常规 | hep、nce | [同样统计出错次数，什么时候用二项分布，什么时候更适合泊松分布？](../../../curriculum/probability.json#L533) | 2 / 0 | 2.3 |
| [2.3 随机变量的分布函数](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~2.3) | 常规 | hep、nce | [知道累计比例后，怎样读出某个时刻恰好发生的概率？](../../../curriculum/probability.json#L583) | 2 / 1 | 1.2 |
| [2.4 连续型随机变量及其概率密度](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~2.4) | 常规 | hep、nce | [密度曲线的高度超过 1，是不是就违反概率不能大于 1 的规定？](../../../curriculum/probability.json#L627) | 2 / 0 | 未单列 |
| [2.5 随机变量的函数的分布](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~2.5) | 常规 | hep、nce | [把有正有负的误差改成平方误差，求密度时能只保留正平方根吗？](../../../curriculum/probability.json#L676) | 1 / 3 | 1.4 |
| [3.1 二维随机变量](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~3.1) | 常规 | hep、nce | [一次作业同时记用时和得分，知道各自的平均数就能知道又快又好的人占多少吗？](../../../curriculum/probability.json#L769) | 2 / 1 | 未单列 |
| [3.2 边缘分布](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~3.2) | 常规 | hep、nce | [联合数据里暂时不关心另一个变量，直接把它固定为零可以吗？](../../../curriculum/probability.json#L814) | 2 / 0 | 未单列 |
| [3.3 条件分布](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~3.3) | 常规 | hep、nce | [在有“已知提交时间”的前提下看分数分布，为何还要把概率重新归一？](../../../curriculum/probability.json#L863) | 2 / 1 | 1.5 |
| [3.4 相互独立的随机变量](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~3.4) | 常规 | hep、nce | [两台仪器测得的数值相关系数为零，是否可以把联合概率写成乘积？](../../../curriculum/probability.json#L926) | 2 / 1 | 未单列 |
| [3.5 两个随机变量的函数的分布](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~3.5) | 常规 | hep、nce | [两段排队时间相加，怎样求总等待时间的分布，而不仅是平均值？](../../../curriculum/probability.json#L977) | 1 / 2 | 2.4 |
| [4.1 数学期望](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~4.1) | 常规 | hep、nce | [一次抽奖的平均奖励是 2.4 分，但奖池里没有 2.4 分的奖项，这矛盾吗？](../../../curriculum/probability.json#L1071) | 2 / 1 | 未单列 |
| [4.2 方差](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~4.2) | 常规 | hep、nce | [两门课平均分一样，怎样量化哪门课成绩更分散？](../../../curriculum/probability.json#L1116) | 2 / 0 | 未单列 |
| [4.3 协方差及相关系数](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~4.3) | 常规 | hep、nce | [两个读数换了单位，为什么协方差改变了，相关系数却可能保持不变？](../../../curriculum/probability.json#L1165) | 1 / 2 | 2.6 |
| [4.4 矩、协方差矩阵](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~4.4) | 常规 | hep、nce | [多个传感器有共同误差，能否用一张表预测任何加权读数的波动？](../../../curriculum/probability.json#L1210) | 1 / 2 | 2.2 |
| [5.1 大数定律](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~5.1) | 常规 | hep、nce | [连续抛硬币出现了很多正面，接下来的反面会更多来补回差距吗？](../../../curriculum/probability.json#L1304) | 2 / 1 | 2.5 |
| [5.2 中心极限定理](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~5.2) | 常规 | hep、nce | [单个包裹重量分布明显不对称，很多件的总重量为什么还能近似用正态分布？](../../../curriculum/probability.json#L1349) | 1 / 3 | 1.6 |
| [6.1 随机样本](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~6.1) | 常规 | hep、nce | [从同一个班连续抽四人，和把名单复制四次，为什么两组数据的可信度不同？](../../../curriculum/probability.json#L1443) | 2 / 1 | 未单列 |
| [6.2 直方图和箱线图](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~6.2) | 常规 | hep、nce | [两个班把分数分成不同宽度的组，能只凭哪个柱子高就说哪里的人更多吗？](../../../curriculum/probability.json#L1488) | 1 / 1 | 未单列 |
| [6.3 抽样分布](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~6.3) | 常规 | hep、nce | [样本标准差也要从这批数据中估计，为什么均值检验的查表值会换成 t 分布？](../../../curriculum/probability.json#L1532) | 2 / 2 | 3.1 |
| [7.1 点估计](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~7.1) | 常规 | hep、nce | [打印机每天的卡纸次数不同，怎样只用一组记录估计平均次数？](../../../curriculum/probability.json#L1631) | 2 / 1 | 3.3 |
| [7.2 基于截尾样本的最大似然估计](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~7.2) | 选学 | hep、nce | [一组灯泡测试到第 5 小时还有一些亮着，怎样用上这些未失效记录？](../../../curriculum/probability.json#L1677) | 2 / 1 | 未单列 |
| [7.3 估计量的评选标准](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~7.3) | 常规 | hep、nce | [两个平均数长期都不偏，怎么判断哪一个更值得采用？](../../../curriculum/probability.json#L1739) | 1 / 2 | 3.2 |
| [7.4 区间估计](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~7.4) | 常规 | hep、nce | [置信水平 95% 到底描述的是哪件会反复发生的事？](../../../curriculum/probability.json#L1785) | 1 / 1 | 未单列 |
| [7.5 正态总体均值与方差的区间估计](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~7.5) | 常规 | hep、nce | [样本里只能算出 S，把 S 代入正态表是否就能给出精确区间？](../../../curriculum/probability.json#L1830) | 1 / 2 | 未单列 |
| [7.6 0-1 分布参数的区间估计](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~7.6) | 常规 | hep、nce | [抽了 10 份问卷都赞成，支持率的区间真的能缩成一个点吗？](../../../curriculum/probability.json#L1875) | 1 / 1 | 未单列 |
| [7.7 单侧置信区间](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~7.7) | 常规 | hep、nce | [要承诺平均等待时间不超过某个值，该报告上界还是下界？](../../../curriculum/probability.json#L1920) | 1 / 1 | 未单列 |
| [8.1 假设检验](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~8.1) | 常规 | hep、nce | [把一个本来合格的流程判为异常，和漏掉一次真实异常，是同一种风险吗？](../../../curriculum/probability.json#L2014) | 2 / 1 | 未单列 |
| [8.2 正态总体均值的假设检验](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~8.2) | 常规 | hep、nce | [同一批同学在两套界面上完成任务，比较耗时时为什么不能直接当成两批独立样本？](../../../curriculum/probability.json#L2059) | 1 / 1 | 3.4 |
| [8.3 正态总体方差的假设检验](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~8.3) | 常规 | hep、nce | [工位平均速度没变，能据此认为每次完成的时间同样稳定吗？](../../../curriculum/probability.json#L2105) | 1 / 1 | 未单列 |
| [8.4 置信区间与假设检验之间的关系](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~8.4) | 选学 | hep、nce | [报告里给了均值差的 95% 置信区间，还要重新查表才能判断差异吗？](../../../curriculum/probability.json#L2150) | 1 / 1 | 未单列 |
| [8.5 样本容量的选取](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~8.5) | 选学 | hep、nce | [一次实验没检出差别，如何在下一轮前就估计需要多少样本？](../../../curriculum/probability.json#L2195) | 1 / 1 | 未单列 |
| [8.6 分布拟合检验](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~8.6) | 常规 | hep、nce | [观察到的类别频数看起来不整齐，怎样判断这种起伏是否超过随机误差？](../../../curriculum/probability.json#L2241) | 1 / 2 | 未单列 |
| [8.7 假设检验问题的 p 值法](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~8.7) | 常规 | hep、nce | [p=0.03 能解释成“这次判断错的概率是 3%”吗？](../../../curriculum/probability.json#L2286) | 2 / 2 | 未单列 |
| [9.1 单因素试验的方差分析](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~9.1) | 常规 | hep、raov | [有三种复习方式时，为何不直接挨个做两组均值检验？](../../../curriculum/probability.json#L2398) | 1 / 1 | 3.5 |
| [9.2 双因素试验的方差分析](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~9.2) | 常规 | hep | [一种笔记模板在手机上有帮助，在平板上却拖慢操作，平均效果会把这种变化藏起来吗？](../../../curriculum/probability.json#L2443) | 1 / 1 | 未单列 |
| [9.3 一元线性回归](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~9.3) | 常规 | hep、rlm | [一条直线是怎么从散点里算出来的？怎么检查拟合值有没有抄错？](../../../curriculum/probability.json#L2486) | 2 / 2 | 3.6 |
| [9.4 多元线性回归](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~9.4) | 常规 | hep、rlm | [同时记录学习时长和到课率后，为什么“每小时对应的分数变化”可能改变？](../../../curriculum/probability.json#L2532) | 1 / 2 | 未单列 |
| [10.1 非参数自助法](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~10.1) | 常规 | hep、sample | [只有这一次调查，怎么估算样本中位数在重新调查时会有多大波动？](../../../curriculum/probability.json#L2626) | 2 / 1 | 4.3 |
| [10.2 参数自助法](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~10.2) | 常规 | hep | [历史记录最大发生 4 次，模拟时可以生成一次发生 5 次的样本吗？](../../../curriculum/probability.json#L2671) | 1 / 2 | 未单列 |
| [10.3 自助法假设检验](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~10.3) | 常规 | hep | [若用原始均值较高的数据反复抽样，为什么总会有一大半重抽结果看起来也很高？](../../../curriculum/probability.json#L2715) | 1 / 2 | 未单列 |
| [11.1 概述](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~11.1) | 常规 | hep、rmean | [导入一列分数后，为什么 mean() 给出 NA，怎样查清是哪里的记录有问题？](../../../curriculum/probability.json#L2809) | 2 / 1 | 未单列 |
| [11.2 箱线图](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~11.2) | 常规 | hep、rbox | [打印 R 的箱线图时，为什么最高的点很高，上须却停在更低的位置？](../../../curriculum/probability.json#L2853) | 1 / 1 | 未单列 |
| [11.3 假设检验](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~11.3) | 常规 | hep、rtest | [t.test() 的结果有 statistic、parameter、p.value，哪一项用于和显著性水平比较？](../../../curriculum/probability.json#L2898) | 1 / 2 | 未单列 |
| [11.4 方差分析](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~11.4) | 常规 | hep、raov | [课程分成 1、2、3 三组，把分组列直接送进 R 和先写 factor() 有差别吗？](../../../curriculum/probability.json#L2944) | 1 / 1 | 4.1 |
| [11.5 线性回归](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~11.5) | 常规 | hep、rlm | [R 返回一串拟合值和残差，能用原数据检查回归系数吗？](../../../curriculum/probability.json#L2989) | 1 / 2 | 未单列 |
| [11.6 自助法](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~11.6) | 常规 | hep、sample | [同学运行相同的重抽代码却得到不同结果，怎么让他复现并检查抽样方式？](../../../curriculum/probability.json#L3035) | 1 / 1 | 未单列 |
| [12.1 随机过程的概念](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~12.1) | 常规 | hep、ecn | [一整天的排队人数记录，是一个随机变量，还是很多个随机变量？](../../../curriculum/probability.json#L3129) | 2 / 1 | 未单列 |
| [12.2 随机过程的统计描述](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~12.2) | 常规 | hep、ecn | [两时刻读数都可能偏高，怎样区分共同趋势和真正的同步波动？](../../../curriculum/probability.json#L3174) | 1 / 2 | 未单列 |
| [12.3 泊松过程和维纳过程](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~12.3) | 常规 | hep、ecn | [一小时内新增的请求数和随时间漂移的读数，为什么不能用同一种增量模型？](../../../curriculum/probability.json#L3219) | 1 / 2 | 4.4 |
| [13.1 定义与例子](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~13.1) | 常规 | hep、ecn | [只知道今天的天气就能预测明天，是否意味着昨天和明天完全没有关联？](../../../curriculum/probability.json#L3314) | 2 / 1 | 未单列 |
| [13.2 多步转移概率的确定](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~13.2) | 常规 | hep、ecn | [连续两天以后还在原状态，是否只要把一天留下的概率平方？](../../../curriculum/probability.json#L3359) | 1 / 2 | 未单列 |
| [13.3 遍历性](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~13.3) | 常规 | hep、ecn | [找到一个乘上转移矩阵后不变的分布，就能保证任意起点最后都接近它吗？](../../../curriculum/probability.json#L3403) | 1 / 2 | 4.5 |
| [14.1 平稳随机过程的概念](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~14.1) | 常规 | hep | [每天平均值相同就能说这个过程稳定吗？昨天与今天的相关程度要不要检查？](../../../curriculum/probability.json#L3496) | 1 / 1 | 4.2 |
| [14.2 各态历经性](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~14.2) | 常规 | hep | [只记录同一个人的很长一段时间，就能代替在同一时刻观察很多人吗？](../../../curriculum/probability.json#L3539) | 1 / 2 | 未单列 |
| [14.3 相关函数的性质](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~14.3) | 常规 | hep、acf | [若一个软件给出的滞后相关系数超过 1 或正负滞后不相同，该从哪里查错？](../../../curriculum/probability.json#L3583) | 2 / 1 | 未单列 |
| [14.4 平稳随机过程的功率谱密度](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~14.4) | 常规 | hep、spectrum | [两台设备的波动方差相同，为什么一台变化缓慢，另一台却频繁抖动？](../../../curriculum/probability.json#L3628) | 1 / 2 | 未单列 |
| [15.1 平稳时间序列](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~15.1) | 常规 | hep、acf | [按天记录的自习时长越来越高，看到强自相关后能马上就说今天会影响明天吗？](../../../curriculum/probability.json#L3721) | 1 / 1 | 未单列 |
| [15.2 线性自回归滑动平均模型](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~15.2) | 常规 | hep、time | [昨天的观测值和昨天无法预料的冲击，是同一种模型输入吗？](../../../curriculum/probability.json#L3766) | 2 / 1 | 4.6 |
| [15.3 模型的应用](https://xkr66607.github.io/OneRow-SQL/#/semester/probability~15.3) | 常规 | hep、time | [一个预测模型在整段历史上拟合得很好，怎样知道它对下周有没有用？](../../../curriculum/probability.json#L3811) | 2 / 3 | 未单列 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 期中 A 卷 | 90 | 2 / 4 | 100 | 先画条件事件或支持集，再核对积分归一与量纲。正态近似题应写清所用的是总量还是均值。 |
| 2 | 期中 B 卷 | 90 | 2 / 4 | 100 | 遇到同时结束与先结束的问题先改写成最大值或最小值事件。进行最优加权时先确认协方差项的符号。 |
| 3 | 期末 A 卷 | 90 | 2 / 4 | 100 | 写清样本独立性、参数化和尾部。方差分析要区分总平方和与均方，建模题须解释系数及模型限制。 |
| 4 | 期末 B 卷 | 90 | 2 / 4 | 100 | 先区分独立记录、配对与连续轨道。检查状态定义、估计量单位和多步预测中的共同项。R 题可用手算推导。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 教材主线 | hep | 概率论与数理统计 | 浙江大学 盛骤、谢式千、潘承毅 | 高等教育出版社 | 第五版（2020） | 9787040516609 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| hep | [高等教育出版社 · 概率论与数理统计（第五版）](<https://xuanshu.hep.com.cn/front/book/findBookDetails?bookId=5c9a64e9f18f967ee7f3805c>) | 2026-12-21 | 已收到网页标题 | 2020 年 10 月出版。核对编者、ISBN、15 章分节与 7.2、8.4、8.5 的选学标记。 | 仅引用书目及章节定位。未获原书正文、习题或配套数据的复制许可。 |
| sd | [山东华宇工学院 · 通识教育学院教材选用公示](<https://jichubu.huayu.edu.cn/info/1094/3073.htm>) | 2026-12-21 | 已收到网页标题 | 2025–2026 学年第二学期，课程 207000204 列本书第五版及同一书号。 | 只核对课程名与教材，不分发原表及其附件。 |
| sy | [三亚学院 · 信智学院春季教材目录](<https://iie.sanyau.edu.cn/2026/0209/c1930a410944/page.htm>) | 2026-12-21 | 已收到网页标题 | 2025–2026 学年春季学期，概率论与数理统计列盛骤等编第五版、相同书号。 | 公开书目信息，不据此推定班级考题。 |
| nce | [华北电力大学（保定） · 概率论与数理统计](<https://www.icourse163.org/course/NCEPUB-1461077161?tid=1470089521>) | 2026-12-21 | 已收到网页标题 | 教学内容涵盖概率、分布、数字特征、极限定理、抽样、估计和假设检验，参考资料含第五版教材。 | 交叉核对前八章主干，平台材料请通过课程入口访问。 |
| ecn | [华东师范大学 · 随机过程](<https://www.icourse163.org/course/ecnu-1466011171?tid=1467048470>) | 2026-12-21 | 已收到网页标题 | 对照随机过程、泊松过程与马氏链等概念。该课程另用《应用随机过程》，只作知识范围参照。 | 可直接前往公开课，未内嵌课程视频或题库。 |
| rmean | [R 官方手册 · mean](<https://stat.ethz.ch/R-manual/R-devel/library/base/html/mean.html>) | 2026-12-21 | 已收到网页标题 | 向量均值、缺失值与截尾选项。 | 只核对函数参数和行为，示例及数据为自编。 |
| rbox | [R 官方手册 · boxplot.stats](<https://stat.ethz.ch/R-manual/R-devel/library/grDevices/html/boxplot.stats.html>) | 2026-12-21 | 已收到网页标题 | 箱线图铰链值、须与异常点约定。 | 只核对函数参数和行为，示例及数据为自编。 |
| rtest | [R 官方手册 · t.test](<https://stat.ethz.ch/R-manual/R-devel/library/stats/html/t.test.html>) | 2026-12-21 | 已收到网页标题 | 单样本、配对与两独立样本的参数含义。 | 只核对函数参数和行为，示例及数据为自编。 |
| raov | [R 官方手册 · aov](<https://stat.ethz.ch/R-manual/R-devel/library/stats/html/aov.html>) | 2026-12-21 | 已收到网页标题 | 方差分析的模型公式和返回对象。 | 只核对函数参数和行为，示例及数据为自编。 |
| rlm | [R 官方手册 · lm](<https://stat.ethz.ch/R-manual/R-devel/library/stats/html/lm.html>) | 2026-12-21 | 已收到网页标题 | 线性模型拟合、系数、残差。 | 只核对函数参数和行为，示例及数据为自编。 |
| sample | [R 官方手册 · sample](<https://stat.ethz.ch/R-manual/R-devel/library/base/html/sample.html>) | 2026-12-21 | 已收到网页标题 | 有放回抽样和样本大小。 | 只核对函数参数和行为，示例及数据为自编。 |
| acf | [R 官方手册 · acf](<https://stat.ethz.ch/R-manual/R-devel/library/stats/html/acf.html>) | 2026-12-21 | 已收到网页标题 | 自协方差和自相关估计。 | 只核对函数参数和行为，示例及数据为自编。 |
| spectrum | [R 官方手册 · spectrum](<https://stat.ethz.ch/R-manual/R-devel/library/stats/html/spectrum.html>) | 2026-12-21 | 已收到网页标题 | 频率谱密度估计及标度。 | 只核对函数参数和行为，示例及数据为自编。 |
| time | [R 官方手册 · arima](<https://stat.ethz.ch/R-manual/R-devel/library/stats/html/arima.html>) | 2026-12-21 | 已收到网页标题 | 时间序列模型参数次序与移动平均号数约定。 | 只核对函数参数和行为，示例及数据为自编。 |
