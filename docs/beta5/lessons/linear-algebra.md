# 线性代数 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra) · [课程清单](../curriculum.md) · [范围与复算记录](../linear-algebra.md) · [全部原始字段](../../../curriculum/linear-algebra.json)

2026.12.21.1 · 教材 30/30 节。同济七版，含第 6 章。共 6 组、30 节、80 项课内任务。19 节有考核直接定位，另 11 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

依据同济第七版主目录自编 6 章 30 节，含第 6 章选学 5 节。适用于一学期工科基础课自学。期中和期末各两卷，通用练习范围与具体班级进度可不同。已核书目并复算，未经教师审定。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 二阶与三阶行列式](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~1.1) | 常规 | hep、tj | [把一张方格纸按两个方向拉伸，为什么有向面积会出现负数？](../../../curriculum/linear-algebra.json#L82) | 1 / 1 | 未单列 |
| [1.2 全排列和对换](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~1.2) | 常规 | hep、tj | [行列式中同样是三个数相乘，为什么有的项要添一个负号？](../../../curriculum/linear-algebra.json#L126) | 2 / 0 | 1.1 |
| [1.3 n 阶行列式的定义](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~1.3) | 常规 | hep、tj | [四阶行列式一共有多少项，如何判断某个乘积有没有资格出现？](../../../curriculum/linear-algebra.json#L175) | 2 / 0 | 2.1 |
| [1.4 行列式的性质](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~1.4) | 常规 | hep、tj | [把一行的倍数加到另一行，为什么能消掉数字却不改行列式？](../../../curriculum/linear-algebra.json#L224) | 2 / 1 | 1.3 |
| [1.5 行列式按行（列）展开](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~1.5) | 常规 | hep、tj | [一列里只有一个非零数，还要遍历所有排列吗？](../../../curriculum/linear-algebra.json#L269) | 1 / 3 | 2.3 |
| [2.1 线性方程组和矩阵](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~2.1) | 常规 | hep、tj | [一张采购清单里，同一商品出现在不同订单中，怎样把未知单价和订单合计正确排成表？](../../../curriculum/linear-algebra.json#L362) | 1 / 1 | 未单列 |
| [2.2 矩阵的运算](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~2.2) | 常规 | hep、tj | [先剪切再拉伸和先拉伸再剪切，为什么同一个点最后落在不同位置？](../../../curriculum/linear-algebra.json#L406) | 2 / 1 | 1.4 |
| [2.3 逆矩阵](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~2.3) | 常规 | hep、tj | [把一张图像做了线性变换，还能把所有点唯一地变回去吗？](../../../curriculum/linear-algebra.json#L450) | 2 / 2 | 1.2、2.4、4.1 |
| [2.4 克拉默法则](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~2.4) | 常规 | hep、tj | [一个小型方程组只关心某一项未知量，需要先把所有未知量都消出来吗？](../../../curriculum/linear-algebra.json#L500) | 1 / 1 | 未单列 |
| [2.5 矩阵分块法](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~2.5) | 常规 | hep、tj | [两组变量分别处理，只有一小部分相互影响，能否分开运算再拼回结果？](../../../curriculum/linear-algebra.json#L545) | 1 / 1 | 2.5 |
| [3.1 矩阵的初等变换](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~3.1) | 常规 | hep、tj | [消元时为什么可以把一行的两倍加到另一行，却不能把某一行直接乘零？](../../../curriculum/linear-algebra.json#L639) | 2 / 1 | 1.5 |
| [3.2 矩阵的秩](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~3.2) | 常规 | hep、tj | [表格有一百列，怎样知道其中到底含有多少个互相独立的信息方向？](../../../curriculum/linear-algebra.json#L684) | 2 / 1 | 2.2 |
| [3.3 线性方程组的解](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~3.3) | 常规 | hep、tj | [方程比未知数多，为什么有时无解，有时反而还有无穷多解？](../../../curriculum/linear-algebra.json#L734) | 2 / 2 | 1.6、2.6、4.3 |
| [4.1 向量组及其线性组合](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~4.1) | 常规 | hep、tj | [只有两种标准配方，怎样快速判断某一份目标配方能不能调出来？](../../../curriculum/linear-algebra.json#L846) | 1 / 1 | 未单列 |
| [4.2 向量组的线性相关性](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~4.2) | 常规 | hep、tj | [每两支向量都不平行，整组就一定没有冗余吗？](../../../curriculum/linear-algebra.json#L890) | 1 / 1 | 3.1 |
| [4.3 向量组的秩](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~4.3) | 常规 | hep、tj | [从多列观测中删去冗余列，怎样保证还能重建原来的所有列？](../../../curriculum/linear-algebra.json#L934) | 3 / 0 | 3.3 |
| [4.4 向量空间](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~4.4) | 常规 | hep、tj | [一个平面可以用两条方向描述，为什么平移后却不一定还是向量子空间？](../../../curriculum/linear-algebra.json#L984) | 1 / 2 | 未单列 |
| [4.5 线性方程组的解的结构](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~4.5) | 常规 | hep、tj | [已经求出一个满足约束的方案，如何列出所有同样可行的调整方向？](../../../curriculum/linear-algebra.json#L1029) | 1 / 2 | 3.4 |
| [5.1 向量的内积、长度及正交性](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~5.1) | 常规 | hep、tj | [两个传感器方向有重合，怎样从第二个方向中扣除已被第一个解释的部分？](../../../curriculum/linear-algebra.json#L1123) | 1 / 1 | 3.5 |
| [5.2 方阵的特征值与特征向量](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~5.2) | 常规 | hep、tj | [一张网格受线性变换拉伸后，哪些方向只改变长度或翻转而不偏转到别的直线？](../../../curriculum/linear-algebra.json#L1168) | 4 / 0 | 未单列 |
| [5.3 相似矩阵](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~5.3) | 常规 | hep、tj | [同一个线性操作换一套坐标后，表格里的数字变了，哪些信息仍然保留？](../../../curriculum/linear-algebra.json#L1237) | 1 / 1 | 3.2、4.4 |
| [5.4 对称矩阵的对角化](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~5.4) | 常规 | hep、tj | [普通对角化可能拉歪坐标网格，有没有一种换基能保持角度和长度？](../../../curriculum/linear-algebra.json#L1282) | 1 / 1 | 4.5 |
| [5.5 二次型及其标准形](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~5.5) | 常规 | hep、tj | [二次式里出现 8xy，为什么对应矩阵中要放两个 4？](../../../curriculum/linear-algebra.json#L1327) | 2 / 1 | 未单列 |
| [5.6 用配方法化二次型成标准形](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~5.6) | 常规 | hep、tj | [二次型里一个平方项都没有，还能通过配方消去交叉项吗？](../../../curriculum/linear-algebra.json#L1376) | 1 / 2 | 未单列 |
| [5.7 正定二次型](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~5.7) | 常规 | hep、tj | [一个误差函数由多个传感器读数组成，怎样保证只有零误差才会使总惩罚等于零？](../../../curriculum/linear-algebra.json#L1420) | 1 / 1 | 3.6 |
| [6.1 线性空间的定义与性质](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~6.1) | 选学 | hep、tj | [向量必须是一列数字吗？多项式、矩阵和函数也可以相加与缩放，能把它们当成向量吗？](../../../curriculum/linear-algebra.json#L1514) | 1 / 1 | 4.2 |
| [6.2 维数、基与坐标](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~6.2) | 选学 | hep、tj | [同一个多项式在教室黑板和软件里显示为两组不同的数字，怎样确认它们描述同一对象？](../../../curriculum/linear-algebra.json#L1558) | 1 / 1 | 未单列 |
| [6.3 基变换与坐标变换](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~6.3) | 选学 | hep、tj | [为什么基向量放大两倍，同一实际向量的对应坐标反而要缩小？](../../../curriculum/linear-algebra.json#L1603) | 1 / 1 | 未单列 |
| [6.4 线性变换](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~6.4) | 选学 | hep、tj | [把函数求导、把坐标平移、把图像放大，这些操作都算线性变换吗？](../../../curriculum/linear-algebra.json#L1648) | 2 / 1 | 未单列 |
| [6.5 线性变换的矩阵表示式](https://xkr66607.github.io/OneRow-SQL/#/semester/linear-algebra~6.5) | 选学 | hep、tj | [只知道一个操作如何作用于基向量，能否还原它对任意输入的效果？](../../../curriculum/linear-algebra.json#L1694) | 1 / 3 | 4.6 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 期中 A 卷 | 90 | 2 / 4 | 100 | 先检查行操作的符号，再练有零列的展开与逆矩阵次序。参数题按特殊主元分类，代入原系统验证。 |
| 2 | 期中 B 卷 | 90 | 2 / 4 | 100 | 从列号判断符号，求逆后检查乘积。分块运算逐个写尺寸。对含多余约束的系统，先看相容性再讨论自由度。 |
| 3 | 期末 A 卷 | 90 | 2 / 4 | 100 | 从独立关系求极大无关组，分别写出特解和齐次方向。正交基要核验长度。相似与合同变换分开记录。 |
| 4 | 期末 B 卷 | 90 | 2 / 4 | 100 | 先由方程和基向量的像复核矩阵列，再分析重特征值。对称矩阵求主轴时归一化，换基后用同一输入校验。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 教材主线 | hep | 工程数学 线性代数 | 同济大学数学科学学院 | 高等教育出版社 | 第七版（2023） | 9787040592931 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| hep | [高等教育出版社 · 工程数学 线性代数 第七版](<https://xuanshu.hep.com.cn/front/book/findBookDetails?bookId=630508ea938b7cc2960ef14b>) | 2026-12-21 | 已收到网页标题 | 2023 年 3 月出版。核对六章分节、书号和第六章整章选学标记。 | 可在出版社页面查询、购买。仅引用书目与章节定位，未打包原书、习题或课件。 |
| xcc | [西昌学院信息技术学院 · 教材征订公示](<https://www.xcc.edu.cn/xxjsxy/366129/366131/788764/index.html>) | 2026-12-21 | 已收到网页标题 | 2024–2025 学年第二学期，线性代数 A，电子信息工程等专业列同济第七版、同一书号。 | 公开书目只用来核实课程名与选用，不复制原表。 |
| fj | [三明学院机电工程学院 · 教材选用公示](<https://www.fjsmu.edu.cn/jdgcxy/2023/0822/c1474a142790/page.htm>) | 2026-12-21 | 已收到网页标题 | 2023–2024 学年第一学期，课程代码 0811320011 列同一版次、ISBN 和编者。 | 仅核选书事实，不代表课程考题或资料获准分发。 |
| tj | [同济大学 · 线性代数公开课](<https://www.icourse163.org/course/0701TJU026-481001>) | 2026-12-21 | 已收到网页标题 | 课程说明覆盖行列式、矩阵、方程组、向量组、相似及二次型、线性空间与变换。参考书栏为第六版，仅对照教学范围。 | 按慕课平台规则另行学习，不复制视频、测试或平台讲义。 |
