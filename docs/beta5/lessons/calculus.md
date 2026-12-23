# 高等数学 · 逐节对照

[开始学习](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus) · [课程清单](../curriculum.md) · [范围与复算记录](../calculus.md) · [全部原始字段](../../../curriculum/calculus.json)

2026.12.23.1 · 教材 82/82 节。同济八版上 46、下 36，附录及习题栏另计。共 12 组、82 节、224 项课内任务。43 节有考核直接定位，另 39 节可练但未单列考核。本人教学班待导入通知或大纲后另核。

对照同济第八版上下册，自编 12 章 82 节，含 7 个选学整节和节内选读。上册对应第一学期，下册对应第二学期，均为通用范围。各校进度、删节和考核另以本班大纲为准。8 套独立模拟卷含自评题。内容经资料交叉核对和程序复算，未经教师审定。

## 从一节课反查

点节号进课堂，点问题看该节源码中的讲解、条件、演示例、易错处、训练、换情境及解析。带（章）的依据沿用所在章的主书目或大纲，未细标到原书逐页。选 / 评分别为有答案键的选择题与按要点自评的开放题，含定位于该节的章题。卷题用「卷序.题序」从 1 编号，未单列只指没有以本节为主定位的卷题。

| 节及入口 | 范围 | 依据编号 | 核心问题与内容行 | 课内选 / 评 | 卷题 |
| --- | --- | --- | --- | ---: | --- |
| [1.1 映射与函数](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.1) | 常规 | hep1、tj | [传感器把位置 x 换成读数 x²，拿到读数 4 就能确定位置吗？](../../../curriculum/calculus.json#L131) | 2 / 0 | 未单列 |
| [1.2 数列的极限](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.2) | 常规 | hep1、tj | [记录值偶尔高、偶尔低，怎样保证之后每次都足够接近目标？](../../../curriculum/calculus.json#L180) | 2 / 0 | 2.1 |
| [1.3 函数的极限](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.3) | 常规 | hep1、tj | [曲线在某处有一个小孔，左右靠近时还能谈极限吗？](../../../curriculum/calculus.json#L229) | 1 / 1 | 3.1 |
| [1.4 无穷小与无穷大](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.4) | 常规 | hep1、tj | [分母越来越接近零，商一定冲向正无穷吗？](../../../curriculum/calculus.json#L272) | 3 / 0 | 未单列 |
| [1.5 极限运算法则](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.5) | 常规 | hep1、tj | [代入出现 0/0，计算该从哪一步继续？](../../../curriculum/calculus.json#L321) | 2 / 0 | 2.3 |
| [1.6 极限存在准则与两个重要极限](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.6) | 常规 | hep1、tj | [函数在快速振荡，怎样不用追踪每次峰谷就判断趋势？](../../../curriculum/calculus.json#L371) | 2 / 0 | 未单列 |
| [1.7 无穷小的比较](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.7) | 常规 | hep1、tj | [两项都趋于零，什么时候可以用更简单的量替掉其中一项？](../../../curriculum/calculus.json#L421) | 1 / 1 | 1.1 |
| [1.8 函数的连续性与间断点](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.8) | 常规 | hep1、tj | [同一传感器切换量程时，改掉切换瞬间的读数，能不能接平整条曲线？](../../../curriculum/calculus.json#L466) | 3 / 1 | 1.3 |
| [1.9 连续函数的运算与初等函数的连续性](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.9) | 常规 | hep1、tj | [计算器把开方、对数和除法串起来，在哪些点可以直接代入求极限？](../../../curriculum/calculus.json#L534) | 2 / 0 | 未单列 |
| [1.10 闭区间上连续函数的性质](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~1.10) | 常规，选读一致连续性 | hep1、tj | [在两个时刻测得温度分别低于和高于阈值，中途一定恰好达到过阈值吗？](../../../curriculum/calculus.json#L584) | 1 / 3 | 未单列 |
| [2.1 导数概念](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~2.1) | 常规 | hep1、tj | [手机每秒只记录一次位置，怎样从一段路的平均速度逼近某一刻的速度？](../../../curriculum/calculus.json#L692) | 1 / 1 | 1.2 |
| [2.2 函数的求导法则](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~2.2) | 常规 | hep1、tj | [把长度和宽度都扩大时，面积的导数为什么不能直接把两条边的导数相乘？](../../../curriculum/calculus.json#L737) | 3 / 0 | 未单列 |
| [2.3 高阶导数](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~2.3) | 常规 | hep1、tj | [位置一直在增加，为什么加速度仍可能为负？](../../../curriculum/calculus.json#L786) | 2 / 0 | 未单列 |
| [2.4 隐函数及参数方程求导与相关变化率](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~2.4) | 常规 | hep1、tj | [梯脚向外滑，梯顶向下的速度为什么会变？](../../../curriculum/calculus.json#L835) | 1 / 2 | 1.4、2.4 |
| [2.5 函数的微分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~2.5) | 常规 | hep1、tj | [已知测量误差只有 1 毫米，怎样迅速估计它在面积结果里会放大多少？](../../../curriculum/calculus.json#L880) | 2 / 1 | 4.1 |
| [3.1 微分中值定理](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~3.1) | 常规 | hep1、tj | [一辆车全程平均时速为 60 km/h，能断言中间曾经恰好以这个速度行驶吗？](../../../curriculum/calculus.json#L979) | 2 / 1 | 1.5 |
| [3.2 洛必达法则](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~3.2) | 常规 | hep1、tj | [分子和分母都趋于零，为什么有时能把它们各自求导再算极限？](../../../curriculum/calculus.json#L1024) | 2 / 0 | 2.2 |
| [3.3 泰勒公式](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~3.3) | 常规 | hep1、tj | [用一个二次式代替指数函数，怎么知道误差在不在容许范围内？](../../../curriculum/calculus.json#L1075) | 2 / 0 | 2.5 |
| [3.4 函数的单调性与曲线的凹凸性](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~3.4) | 常规 | hep1、tj | [一条曲线一直上升，能不能在中间从越走越陡变成越走越缓？](../../../curriculum/calculus.json#L1125) | 2 / 1 | 未单列 |
| [3.5 函数的极值与最大值最小值](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~3.5) | 常规 | hep1、tj | [把目标函数的导数设为零后，为什么有时仍找不到真正最优的方案？](../../../curriculum/calculus.json#L1175) | 1 / 2 | 2.6 |
| [3.6 函数图形的描绘](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~3.6) | 常规 | hep1、tj | [图形软件在竖直断口处画了一条直线，怎样判断哪一段是真正的函数图形？](../../../curriculum/calculus.json#L1220) | 2 / 0 | 未单列 |
| [3.7 曲率](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~3.7) | 常规，选读曲率中心、渐屈线与渐伸线 | hep1、tj | [两段弯道在接缝处斜率相同，为什么车辆转弯的急缓可能不同？](../../../curriculum/calculus.json#L1271) | 1 / 2 | 未单列 |
| [3.8 方程的近似解](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~3.8) | 常规 | hep1、tj | [二分、切线和割线都能逼近根，怎样知道计算可以停了？](../../../curriculum/calculus.json#L1330) | 2 / 0 | 1.6 |
| [4.1 不定积分的概念与性质](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~4.1) | 常规 | hep1、tj | [已知物体每一刻的速度，为什么还需要一个初始位置才能确定整条运动轨迹？](../../../curriculum/calculus.json#L1430) | 2 / 1 | 未单列 |
| [4.2 换元积分法](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~4.2) | 常规 | hep1、tj | [一眼看出分母里有平方和，怎样决定用分母本身换元还是设三角函数？](../../../curriculum/calculus.json#L1475) | 1 / 1 | 3.2 |
| [4.3 分部积分法](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~4.3) | 常规 | hep1、tj | [多项式和指数函数相乘，能不能把难处理的部分越算越简单？](../../../curriculum/calculus.json#L1520) | 1 / 2 | 未单列 |
| [4.4 有理函数的积分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~4.4) | 常规 | hep1、tj | [面对一个多项式分式，为什么有时结果是对数，有时又出现 arctan？](../../../curriculum/calculus.json#L1565) | 2 / 1 | 未单列 |
| [4.5 积分表的使用](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~4.5) | 常规 | hep1、tj | [查到的公式和手头题目只差几个系数，怎样判断套表后还差什么？](../../../curriculum/calculus.json#L1615) | 1 / 1 | 4.3 |
| [5.1 定积分的概念与性质](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~5.1) | 常规 | hep1、tj | [电表每隔一段时间采一次功率，把读数直接相加能算出用电量吗？](../../../curriculum/calculus.json#L1709) | 3 / 0 | 未单列 |
| [5.2 微积分基本公式](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~5.2) | 常规 | hep1、tj | [水表给的是“到现在累计多少升”，对这条曲线求导为什么能取回此刻的流量？](../../../curriculum/calculus.json#L1759) | 3 / 2 | 3.3 |
| [5.3 定积分的换元法和分部积分法](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~5.3) | 常规 | hep1、tj | [换过变量后为什么不能沿用旧上下限，分部积分又为什么多出一对端点值？](../../../curriculum/calculus.json#L1840) | 1 / 1 | 4.4 |
| [5.4 反常积分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~5.4) | 常规 | hep1、tj | [一段曲线无限延伸，或者在边界冲得无限高，围出的面积还能有限吗？](../../../curriculum/calculus.json#L1886) | 2 / 1 | 3.4、4.2 |
| [5.5 反常积分的审敛法与 Γ 函数](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~5.5) | 选学 | hep1、tj | [找不到初等原函数时，怎样先判断积分有没有意义？](../../../curriculum/calculus.json#L1936) | 1 / 1 | 未单列 |
| [6.1 定积分的元素法](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~6.1) | 常规 | hep1、tj | [一条材料带从左到右越来越厚，只知道每米的质量，怎么求整条带子的质量？](../../../curriculum/calculus.json#L2030) | 3 / 0 | 未单列 |
| [6.2 定积分在几何学上的应用](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~6.2) | 常规 | hep1、tj | [同一块平面区域绕轴转一周，直接把两条边界之差平方，能得到截面面积吗？](../../../curriculum/calculus.json#L2080) | 1 / 2 | 3.5 |
| [6.3 定积分在物理学上的应用](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~6.3) | 常规 | hep1、tj | [闸门上方和下方受到的水压不同，能用最深处的压强乘整块面积吗？](../../../curriculum/calculus.json#L2125) | 1 / 2 | 4.5 |
| [7.1 微分方程的基本概念](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.1) | 常规 | hep1、tj | [只给“当前变化率与当前数量成正比”，能反推出唯一的一条曲线吗？](../../../curriculum/calculus.json#L2219) | 2 / 1 | 未单列 |
| [7.2 可分离变量的微分方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.2) | 常规 | hep1、tj | [把未知量移到等号一侧时，为什么有时会丢掉整条解？](../../../curriculum/calculus.json#L2264) | 2 / 0 | 未单列 |
| [7.3 齐次方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.3) | 常规，选读可化为齐次的方程 | hep1、tj | [右侧总是 y/x 的组合，能把这个比值本身当成未知函数吗？](../../../curriculum/calculus.json#L2314) | 2 / 1 | 未单列 |
| [7.4 一阶线性微分方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.4) | 常规，选读伯努利方程 | hep1、tj | [冷却过程中环境温度也随时间变，没法分离变量怎么办？](../../../curriculum/calculus.json#L2377) | 1 / 2 | 3.6 |
| [7.5 可降阶的高阶微分方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.5) | 常规 | hep1、tj | [二阶方程里只看见速度和加速度，能不能先把速度单独解出来？](../../../curriculum/calculus.json#L2436) | 2 / 0 | 未单列 |
| [7.6 高阶线性微分方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.6) | 常规，选读常数变易法 | hep1、tj | [已经知道一个受迫系统的响应，再叠加哪种振动不会改变外力？](../../../curriculum/calculus.json#L2486) | 1 / 2 | 未单列 |
| [7.7 常系数齐次线性微分方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.7) | 常规 | hep1、tj | [相同的二阶系统，为什么有的只衰减，有的却一边衰减一边振荡？](../../../curriculum/calculus.json#L2545) | 2 / 1 | 未单列 |
| [7.8 常系数非齐次线性微分方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.8) | 常规 | hep1、tj | [外力恰好和系统自身的一种响应同形，为什么照着外力猜特解会完全消失？](../../../curriculum/calculus.json#L2594) | 1 / 2 | 4.6 |
| [7.9 欧拉方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.9) | 选学 | hep1、tj | [方程里每多求一次导数，前面就多一个 x，能否让这些变系数抵消？](../../../curriculum/calculus.json#L2639) | 2 / 0 | 未单列 |
| [7.10 常系数线性微分方程组解法举例](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~7.10) | 选学 | hep1、tj | [两个量互相推动，怎样看出哪些组合保持不变、哪些差异逐渐消失？](../../../curriculum/calculus.json#L2689) | 1 / 1 | 未单列 |
| [8.1 向量及其线性运算](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~8.1) | 常规 | hep2、tj、syllabus | [导航里“离开起点多远”和“沿指定方向前进多少”是同一件事吗？](../../../curriculum/calculus.json#L2784) | 2 / 0 | 5.1 |
| [8.2 数量积、向量积与混合积](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~8.2) | 常规，选读混合积 | hep2、tj、syllabus | [两根支架的夹角、铺板面积和三根支架撑出的体积，分别该怎么算？](../../../curriculum/calculus.json#L2834) | 4 / 0 | 未单列 |
| [8.3 平面及其方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~8.3) | 常规 | hep2、tj、syllabus | [给定安装点和一根垂直墙面的杆，怎样确定整面墙的位置？](../../../curriculum/calculus.json#L2903) | 1 / 1 | 5.3、6.1 |
| [8.4 空间直线及其方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~8.4) | 常规 | hep2、tj、syllabus | [两条不平行的空间轨迹，一定会相遇吗？](../../../curriculum/calculus.json#L2949) | 2 / 1 | 8.1 |
| [8.5 曲面及其方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~8.5) | 常规 | hep2、tj、syllabus | [只看 x²+y²=4，画出来应该是一个圆还是一张面？](../../../curriculum/calculus.json#L2999) | 1 / 1 | 未单列 |
| [8.6 空间曲线及其方程](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~8.6) | 常规 | hep2、tj、syllabus | [两张面相交得到一条轨迹，只看俯视图能不能恢复它的高度？](../../../curriculum/calculus.json#L3044) | 1 / 2 | 6.3 |
| [9.1 多元函数的基本概念](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.1) | 常规，选读n 维空间 | hep2、tj、syllabus | [沿横轴、纵轴测量都趋于零，能保证从任意方向靠近都得到零吗？](../../../curriculum/calculus.json#L3138) | 2 / 1 | 6.4 |
| [9.2 偏导数](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.2) | 常规 | hep2、tj、syllabus | [模型输出同时依赖温度和湿度，只问温度上升一点的影响，应固定什么？](../../../curriculum/calculus.json#L3204) | 2 / 0 | 5.2 |
| [9.3 全微分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.3) | 常规，选读全微分的近似计算 | hep2、tj、syllabus | [测量长和宽时都带误差，能否把各自影响直接相加？](../../../curriculum/calculus.json#L3255) | 2 / 1 | 5.4 |
| [9.4 多元复合函数的求导法则](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.4) | 常规 | hep2、tj、syllabus | [温度场随位置变化，传感器同时向东、向北移动，读数的变化率如何合成？](../../../curriculum/calculus.json#L3320) | 2 / 1 | 6.5 |
| [9.5 隐函数的求导公式](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.5) | 常规 | hep2、tj、syllabus | [曲面由一条约束方程给出，不先解出高度，能直接算局部坡度吗？](../../../curriculum/calculus.json#L3366) | 1 / 1 | 6.2 |
| [9.6 多元函数微分学的几何应用](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.6) | 常规 | hep2、tj、syllabus | [空间曲线的切线和曲面的法线，哪些由求导直接得到？](../../../curriculum/calculus.json#L3412) | 1 / 1 | 5.5 |
| [9.7 方向导数与梯度](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.7) | 常规 | hep2、tj | [地图上给出东、西方向的变化率，朝东北走一步会升高多少？](../../../curriculum/calculus.json#L3459) | 2 / 1 | 7.1 |
| [9.8 多元函数的极值及其求法](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.8) | 常规 | hep2、tj、syllabus | [把两个偏导都设为零，怎样分辨山顶、洼地和马鞍？](../../../curriculum/calculus.json#L3509) | 1 / 2 | 5.6、6.6 |
| [9.9 二元函数的泰勒公式](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.9) | 选学 | hep2、tj | [二次近似里为什么交叉项会出现两次，它怎样影响极值？](../../../curriculum/calculus.json#L3555) | 1 / 1 | 未单列 |
| [9.10 最小二乘法](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~9.10) | 选学 | hep2、tj | [三次测量没有落在一条直线上，怎样用一条直线概括趋势，并检查拟合是否合理？](../../../curriculum/calculus.json#L3600) | 1 / 1 | 未单列 |
| [10.1 二重积分的概念与性质](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~10.1) | 常规 | hep2、tj、syllabus | [热力图上每格都标了一个温度，为什么简单平均各格读数可能会偏？](../../../curriculum/calculus.json#L3693) | 2 / 0 | 未单列 |
| [10.2 二重积分的计算法](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~10.2) | 常规，选读一般二重积分换元 | hep2、tj、syllabus | [有一条积分界线依赖另一个变量，交换积分次序时怎样避免漏掉一块区域？](../../../curriculum/calculus.json#L3744) | 3 / 1 | 7.3 |
| [10.3 三重积分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~10.3) | 常规 | hep2、tj、syllabus | [已知立体上、下表面，怎样决定先按高度切，还是从球心向外扫？](../../../curriculum/calculus.json#L3809) | 1 / 2 | 8.2 |
| [10.4 重积分的应用](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~10.4) | 常规 | hep2、tj、syllabus | [同一块薄板，求质量、找平衡点、估转动难度时分别在积分里乘什么？](../../../curriculum/calculus.json#L3855) | 1 / 2 | 未单列 |
| [10.5 含参变量的积分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~10.5) | 选学 | hep2、tj | [调节一个参数既改变曲线高度又移动积分上限，总量变化该算几部分？](../../../curriculum/calculus.json#L3902) | 1 / 1 | 未单列 |
| [11.1 对弧长的曲线积分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~11.1) | 常规 | hep2、tj、syllabus | [把一根密度随位置变化的细线折成弧形，质量应按水平长度累加，还是沿线累加？](../../../curriculum/calculus.json#L3997) | 1 / 1 | 未单列 |
| [11.2 对坐标的曲线积分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~11.2) | 常规 | hep2、tj、syllabus | [同一条路去程和返程，为什么力做的功会变号，而线的质量不会？](../../../curriculum/calculus.json#L4043) | 3 / 0 | 未单列 |
| [11.3 格林公式及其应用](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~11.3) | 常规，选读曲线积分基本定理 | hep2、tj、syllabus | [不断细分一个平面区域，内部边界上的有向积分为什么会互相抵消？](../../../curriculum/calculus.json#L4094) | 2 / 1 | 7.4 |
| [11.4 对面积的曲面积分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~11.4) | 常规 | hep2、tj、syllabus | [给倾斜屋面铺一层厚度均匀的材料，为什么不能按平面图的面积买料？](../../../curriculum/calculus.json#L4160) | 2 / 1 | 未单列 |
| [11.5 对坐标的曲面积分](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~11.5) | 常规 | hep2、tj、syllabus | [空气斜穿窗户，只计算风速乘窗面积会多算哪一部分？](../../../curriculum/calculus.json#L4226) | 2 / 2 | 7.5 |
| [11.6 高斯公式、通量与散度](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~11.6) | 常规，选读零通量条件、通量与散度 | hep2、tj、syllabus | [封闭容器有很多面，能否绕开逐面计算，直接从内部判断净流出？](../../../curriculum/calculus.json#L4291) | 1 / 3 | 8.5 |
| [11.7 斯托克斯公式、环流量与旋度](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~11.7) | 常规，选读空间路径无关条件、环流量与旋度 | hep2、tj、syllabus | [空间闭合线很难逐段参数化，能否改用它围出的任意一张合适曲面？](../../../curriculum/calculus.json#L4351) | 1 / 2 | 8.4 |
| [12.1 常数项级数的概念和性质](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~12.1) | 常规，选读柯西审敛原理 | hep2、tj、syllabus | [无限多段越来越短的路，加起来一定走不远吗？](../../../curriculum/calculus.json#L4460) | 3 / 1 | 未单列 |
| [12.2 常数项级数的审敛法](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~12.2) | 常规，选读绝对收敛级数的性质 | hep2、tj、syllabus | [符号交替的级数已经收敛，去掉正负号后还会收敛吗？](../../../curriculum/calculus.json#L4526) | 2 / 1 | 7.2、8.3 |
| [12.3 幂级数](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~12.3) | 常规 | hep2、tj、syllabus | [我已经算出收敛半径 R=1，为什么作业还标出两个没有核对的端点？](../../../curriculum/calculus.json#L4591) | 6 / 1 | 7.6 |
| [12.4 函数展开成幂级数](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~12.4) | 常规 | hep2、tj | [把函数反复求导得到一串系数，能保证级数加回去等于原函数吗？](../../../curriculum/calculus.json#L4715) | 1 / 2 | 未单列 |
| [12.5 函数的幂级数展开式的应用](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~12.5) | 常规 | hep2、tj | [计算器只保留有限项，怎样在动手前保证近似误差足够小？](../../../curriculum/calculus.json#L4760) | 1 / 1 | 未单列 |
| [12.6 函数项级数的一致收敛性及其基本性质](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~12.6) | 选学 | hep2、tj | [每个点最终都算得准，能不能给整张图只设置一个统一的截断次数？](../../../curriculum/calculus.json#L4805) | 1 / 1 | 未单列 |
| [12.7 傅里叶级数](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~12.7) | 常规 | hep2、tj | [用一组正弦和余弦重建周期波形，遇到跳变时会取哪一个值？](../../../curriculum/calculus.json#L4850) | 1 / 1 | 未单列 |
| [12.8 一般周期函数的傅里叶级数](https://xkr66607.github.io/OneRow-SQL/#/semester/calculus~12.8) | 常规，选读傅里叶级数的复数形式 | hep2、tj | [传感器每 6 秒重复一次，为什么不能直接把所有基函数写成 sin(nt)？](../../../curriculum/calculus.json#L4895) | 2 / 1 | 8.6 |

## 独立考核

每份为自编任务。题面和其他任务不同。同类知识可能再次出现。开放题只留作答与对照要点，不自动给满分。

| 卷序 | 名称 | 分钟 | 选 / 评 | 标示分 | 复核与重做 |
| ---: | --- | ---: | ---: | ---: | --- |
| 1 | 上册期中 A 卷 | 90 | 2 / 4 | 100 | 先用单侧极限查拼接，再用差商和链式法则区分斜率。写最值题时列出可行域和端点。求根题保留每步区间与误差方向。 |
| 2 | 上册期中 B 卷 | 90 | 2 / 4 | 100 | 对数列先判断能否取极限，复杂差式先找抵消项。分清参数速度与切线斜率。误差估计要给统一导数上界，优化说明边界情况。 |
| 3 | 上册期末 A 卷 | 90 | 2 / 4 | 100 | 先确认极限特征和积分定义域，再练复合上限、带参数求值。应用题逐段画出截面。微分方程写清初值如何进入通解。 |
| 4 | 上册期末 B 卷 | 90 | 2 / 4 | 100 | 先看定义域和非光滑点，估算时核查误差符号。定积分换元要移动上下限。常系数受迫方程先分清特征根和外力频率。 |
| 5 | 下册期中 A 卷 | 90 | 2 / 4 | 100 | 先检验法向是否非零、两点是否共线。全微分与沿路径求导分开作答。极值题需交代候选点是否可行以及是否有边界遗漏。 |
| 6 | 下册期中 B 卷 | 90 | 2 / 4 | 100 | 针对空间约束先写参数再消元。否定多元极限找两条路径，证明极限找统一界。遇到圆形约束，分别比较内部驻点与边界。 |
| 7 | 下册期末 A 卷 | 90 | 2 / 4 | 100 | 从图形先写范围和定向，再选积分公式。几何因子与函数权重分开检查。幂级数同时记录半径、端点和内部运算的适用区间。 |
| 8 | 下册期末 B 卷 | 90 | 2 / 4 | 100 | 先核坐标范围和向量叉积次序。闭面由外法向定号，开面依边界右手定则。傅里叶题先判断对称性，再核对周期和跳点。 |

## 书目、版本与取用范围

| 用途 | 来源 | 名称 | 主编或团队 | 出版或发布 | 版次与适用期 | ISBN |
| --- | --- | --- | --- | --- | --- | --- |
| 教材主线 | hep1 | 高等数学（上册） | 同济大学数学科学学院 | 高等教育出版社 | 第八版（2023） | 9787040589818 |
| 教材主线 | hep2 | 高等数学（下册） | 同济大学数学科学学院 | 高等教育出版社 | 第八版（2023） | 9787040588682 |

## 来源

| 编号 | 原始页面 | 核对日期 | 链路 | 依据与适用范围 | 使用边界 |
| --- | --- | --- | --- | --- | --- |
| hep1 | [高等教育出版社 · 高等数学第八版上册](<https://xuanshu.hep.com.cn/front/book/findBookDetails?bookId=6a060101e119ac9729026246>) | 2026-12-21 | 已收到网页标题 | 出版记录为 2023 年 5 月。核对编者、ISBN、前七章 46 节与选学标记。 | 可通过出版页查询和购买。这里只引用书目与章节定位，未获原书正文、配套课件或习题的分发授权。 |
| hep2 | [高等教育出版社 · 高等数学第八版下册](<https://xuanshu.hep.com.cn/front/book/findBookDetails?bookId=62bc8b97938b7cc2960eebb7>) | 2026-12-21 | 已收到网页标题 | 出版记录为 2023 年 5 月。核对第 8–12 章 36 节、曲面积分两类及节内选学标记。 | 可通过出版页查询和购买。这里只引用书目与章节定位，未分发教材及配套原题。 |
| catalog | [新华书店 · 下册书目补核](<https://item.xhsd.com/items/110000104247910>) | 2026-12-21 | 已收到网页标题 | ISBN 9787040588682。用于补核出版社网页末字截断的节名，包括 10.2、11.4、11.5 和 12.6。 | 仅核目录与书号，未复制书页、封面或商家介绍。 |
| tj | [同济大学 · 高等数学（一）课程说明](<https://www.icourse163.org/course/HIT-53004>) | 2026-12-21 | 已收到网页标题 | 课程介绍分四段说明全课知识范围，教材栏列第八版上下册。与本课 1–3、4–7、8–9、10–12 章相互对照。 | 提供正规课程入口。按平台规则观看，未打包课程视频、电子教案或考试题。 |
| syllabus | [安阳师范学院 · 高等数学授课大纲](<https://www.icourse163.org/course/AYNU-1465538167?tid=1487246442>) | 2026-12-21 | 已收到网页标题 | 该期下册课程的 4.4、4.5 区分两类曲面积分，5.3 为幂级数。该校范围比教材短，本课仍覆盖整册。 | 用于核实教学分段，视频、讨论和测验按平台授权访问。 |
| use3 | [山东工业职业学院 · 上册教材收订表](<https://www.sdivc.edu.cn/__local/F/65/0B/8762595678C782E16250E2D2B83_B4E39AA3_579B2.pdf#page=9>) | 2026-12-21 | 已收到 PDF 标头 | 2025–2026 学年第一学期，第 9 页教材代码 0380019501 列上册第八版及相同书号。此处仅证明选书。 | 公开书目查验入口。未分发原表及班级数据。 |
| use2 | [山东华宇工学院 · 下册选用公示](<https://jichubu.huayu.edu.cn/info/1094/3073.htm>) | 2026-12-21 | 已收到网页标题 | 2025–2026 学年第二学期，高等数学（A）Ⅱ（107000202A）列下册第八版，书号与出版社一致。 | 引用选用信息，未取得教材或校内考核材料的分发权。 |
| use1 | [华侨大学数学科学学院 · 春季学期选用公示](<https://maths.hqu.edu.cn/info/1034/18604.htm>) | 2026-12-21 | 已收到网页标题 | 2027 年春季选用公示中高等数学 A+（1007020251）同时列两册 ISBN。仅说明选书计划。编者称谓、月份按出版社口径。 | 公开公示用于交叉核验，不据此推断任一具体班级的教学、考题或版权许可。 |
