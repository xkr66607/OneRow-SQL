package cn.shiwen.core

import java.util.Locale
import kotlin.math.*

data class Axis(
    val name: String,
    val min: Double,
    val max: Double,
    val start: Double,
    val inc: Double = 1.0,
    val options: List<String> = emptyList(),
) {
    val stops
        get() = ((max - min) / inc).roundToInt()

    fun clamp(v: Double?) =
        if (v == null || !v.isFinite()) start
        else round((v.coerceIn(min, max) - min) / inc) * inc + min
}

data class Observation(val heading: String, val text: String)

fun shortNum(x: Double) =
    String.format(Locale.ROOT, "%.2f", if (abs(x) < .000001) 0.0 else x).trimEnd('0').trimEnd('.')

object Experiments {
    private fun choice(name: String, vararg words: String) =
        Axis(name, 0.0, words.size - 1.0, 0.0, options = words.toList())

    val axes =
        mapOf(
            "lin1" to listOf(Axis("系数 a", 0.0, 3.0, 2.0), Axis("常数 b", 1.0, 4.0, 3.0)),
            "lin2" to listOf(Axis("横向倍数 k", 1.0, 3.0, 2.0)),
            "lin3" to listOf(Axis("第二列纵坐标 k", -1.0, 2.0, 1.0, .5)),
            "lin4" to listOf(Axis("u 的系数", -2.0, 2.0, 1.0), Axis("v 的系数", -2.0, 2.0, 2.0)),
            "lin5" to listOf(Axis("主元数 r", 1.0, 3.0, 2.0), choice("增广末行", "0 = 0", "0 = 1")),
            "lin6" to listOf(Axis("横向倍数 k", -2.0, 3.0, 2.0), Axis("向量的横坐标 x", -1.0, 1.0, 1.0)),
            "lin7" to
                listOf(Axis("交叉项系数的一半 k", -2.0, 2.0, 0.5, .5), choice("测试方向", "(1, −1)", "(1, 1)")),
            "cal1" to listOf(Axis("间距 h", -1.0, 1.0, 0.8, .05)),
            "cal2" to listOf(Axis("接近量 h", -1.0, 1.0, -0.6, .05)),
            "phy1" to
                listOf(Axis("坡度 tan θ", 0.0, 1.0, .3, .05), Axis("静摩擦系数 μₛ", .1, .8, .4, .05)),
            "phy2" to listOf(Axis("转化为内能 / J", 0.0, 50.0, 10.0, 5.0)),
            "soc1" to listOf(choice("比较口径", "百分点", "相对增幅")),
            "soc2" to listOf(choice("证据能支持哪句", "人数增加", "全因迁移", "人均收入上升")),
            "os1" to listOf(Axis("执行步骤", 0.0, 5.0, 2.0)),
            "os2" to listOf(Axis("执行步骤", 0.0, 6.0, 4.0), choice("调度方式", "交错执行", "整段加锁")),
        )

    fun values(id: String, list: List<Double> = emptyList()) =
        axes.getValue(id).mapIndexed { i, a -> a.clamp(list.getOrNull(i)) }

    data class Counter(val detail: String, val shared: Int, val local: List<Int>)

    fun counter(steps: Int, lock: Boolean): Counter {
        val seq = if (lock) listOf(0, 0, 0, 1, 1, 1) else listOf(0, 1, 0, 1, 0, 1)
        var shared = 0
        var detail = "初始状态"
        val local = intArrayOf(-1, -1)
        val n = intArrayOf(0, 0)
        seq.take(steps).forEach { i ->
            val op = n[i]++
            when (op) {
                0 -> local[i] = shared
                1 -> local[i]++
                2 -> shared = local[i]
            }
            detail = (if (i == 0) "A" else "B") + listOf(" 读取了 ", " 局部加一得到 ", " 写回 ")[op] + local[i]
        }
        return Counter(detail, shared, local.toList())
    }

    fun observe(id: String, input: List<Double>): Observation {
        val v = values(id, input)
        val a = v.first()
        val b = v.getOrNull(1) ?: 0.0
        val i = a.toInt()
        val j = b.toInt()
        return when (id) {
            "lin1" -> {
                val y = (b - 2) / (a - 1)
                val outcome =
                    when {
                        a != 1.0 -> "相交 · 唯一解"
                        b == 2.0 -> "重合 · 无穷多解"
                        else -> "平行 · 无解"
                    }
                val explain =
                    when {
                        a != 1.0 -> "交点为 (${shortNum(2-y)}, ${shortNum(y)})。"
                        b == 2.0 -> "两条约束完全一样。"
                        else -> "左边为零，右边不为零。"
                    }
                Observation(outcome, "消去 x 后得到 ${i-1}y = ${j-2}。" + explain)
            }
            "lin2" ->
                Observation(
                    "ABv = (${2*i}, 1)　BAv = (2, $i)",
                    "v = (1, 2)。A 把横坐标乘以 $i，B 交换两坐标。" +
                        if (i == 1) "A 是单位矩阵。" else "先换后伸与先伸后换结果不同。",
                )
            "lin3" ->
                Observation(
                    "det = ${shortNum(2*a-1)}　面积 = ${shortNum(abs(2*a-1))}",
                    "列向量 (2, 1)、(1, ${shortNum(a)})。" +
                        when {
                            a == .5 -> "两列共线，矩阵不可逆。"
                            a > .5 -> "逆时针方向，行列式为正。"
                            else -> "顺时针方向，面积取绝对值。"
                        },
                )
            "lin4" ->
                Observation(
                    "合向量 = (${i+j}, $j)",
                    "u = (1,0)，v = (1,1)。" +
                        if (i == 2 && j == 1) "正好得到 (3,1)，表示唯一。" else "试着配出 (3,1)，先看谁能改变纵坐标。",
                )
            "lin5" ->
                Observation(
                    when {
                        j == 1 -> "无解"
                        i == 3 -> "唯一解"
                        else -> "无穷多解"
                    },
                    "三元方程组，两种秩分别为 $i 和 ${i+j}。" +
                        if (j == 1) "末行矛盾，不能套用自由变量判据。" else "相容，自由变量有 ${3-i} 个。",
                )
            "lin6" ->
                Observation(
                    "v = ($j, 1)　Av = (${i*j}, 1)",
                    "A = diag($i, 1)。" +
                        if (j == 0 || i == 1) "Av = v，因此 v 是特征向量，λ = 1。" else "纵坐标没变，横坐标却变了。",
                )
            "lin7" ->
                Observation(
                    "q = ${shortNum(2+2*a*(2*j-1))}　" +
                        when {
                            abs(a) < 1 -> "正定"
                            abs(a) == 1.0 -> "半正定"
                            else -> "不定"
                        },
                    "q = x² + 2kxy + y²。第一顺序主子式为 1，第二个为 ${shortNum(1-a*a)}。单个正值不足以证明正定。",
                )
            "cal1" ->
                if (abs(a) < .0001) Observation("切线斜率 = 2", "原差商无定义，两侧极限均为 2。")
                else Observation("割线斜率 = ${shortNum(2+a)}", "固定 P(1,1)，到 Q 的平均变化率为 2 + h。试着从两边靠近。")
            "cal2" ->
                if (abs(a) < .0001) Observation("原点不可导", "图像连续，但两侧斜率不同。")
                else
                    Observation(
                        "差商 = ${a.sign.toInt()}",
                        "|h| / h 在" + if (a < 0) "左边恒为 −1。" else "右边恒为 1。",
                    )
            "phy1" ->
                Observation(
                    when {
                        abs(a - b) < .0001 -> "临界静止"
                        a > b -> "开始下滑"
                        else -> "保持静止"
                    },
                    "倾角约 ${shortNum(Math.toDegrees(atan(a)))}°。所需摩擦力与支持力之比为 ${shortNum(a)}，最大静摩擦力与支持力之比为 ${shortNum(b)}。",
                )
            "phy2" ->
                Observation(
                    "末动能 ${50-i} J · 速度约 ${shortNum(sqrt(100-2*a))} m/s",
                    "1 kg 物块下降 5 m，g = 10 m/s²。减少的 50 J 势能分给动能和内能，忽略其他能量转移。",
                )
            "soc1" ->
                if (i == 0)
                    Observation(
                        "上升 0.89 个百分点",
                        "2024 与 2025 年末全国常住人口城镇化率相减。67.89% − 67.00% = 0.89 个百分点。",
                    )
                else Observation("相对增长约 1.33%", "(67.89 − 67.00) ÷ 67.00 ≈ 1.33%，分母用 2024 年末的比例。")
            "soc2" ->
                Observation(
                    if (i == 0) "材料直接支持" else "证据不足",
                    listOf(
                        "两年末相比，全国城镇常住人口增加 1,030 万人。",
                        "还需迁移、自然增减和统计区域调整等信息。",
                        "总人数无法单独推出收入变化，需要收入资料。",
                    )[i],
                )
            "os1" ->
                Observation(
                    listOf(
                        "两个入口各自运行",
                        "A 调入 f(2)",
                        "B 调入 f(9)",
                        "A 在 f 中调用 g",
                        "B 从 f 返回",
                        "A 从 g 回到 f",
                    )[i],
                    listOf(
                        "同一个进程，共用 f 的代码。",
                        "A 保存参数和返回位置。",
                        "B 的局部值 9 不会覆盖 A 的 2。",
                        "A 的下一层要回到自己的 f。",
                        "B 弹出自己的栈帧，A 的 g 仍在。",
                        "A 恢复的是自己的参数 2。隔离调用进度不等于内存绝对隔离。",
                    )[i],
                )
            "os2" ->
                counter(i, j == 1).let {
                    Observation(
                        it.detail + " · 共享值 " + it.shared,
                        when {
                            i < 6 -> "加一包括读、改、写三步。试着预测下一步。"
                            j == 1 -> "整段互斥，两次修改都生效。"
                            else -> "都读到旧值 0，后一次写回覆盖前一次。"
                        },
                    )
                }
            else -> error("没有对应的交互实验")
        }
    }
}
