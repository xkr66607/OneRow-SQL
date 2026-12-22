package cn.shiwen.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.Normalizer
import kotlin.math.*
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Serializable
enum class ExperimentMode(
    val title: String,
    val labels: List<String>,
    val samples: List<String>,
    val axes: List<Int>,
    val help: String,
    val ask: String,
) {
    CURVE(
        "曲线与面积",
        listOf("函数 f(x)", "积分起点", "积分终点", "切点横坐标"),
        listOf("x² − 1", "-2", "2", "1"),
        listOf(1, 2, 3),
        "常数与 x 的多项式，最高 6 次。按原顺序积分，面积按区间累计。拖动边界或切点再预测。",
        "交换积分上下限，几何面积会怎样？",
    ),
    MOTION(
        "位移与路程",
        listOf("第一段位移（米）", "第二段位移（米）"),
        listOf("4", "-6"),
        listOf(0, 1),
        "一维直线，从原点出发，两段各自不折返。向右为正，向左为负。横轴是段次，不代表用时。",
        "把第二段改成反向，位移和路程哪个会变？",
    ),
    MATRIX(
        "两次矩阵变换",
        listOf("矩阵 A（逐行 4 个数）", "矩阵 B（逐行 4 个数）", "向量 x", "向量 y"),
        listOf("1 1\n0 1", "2 0\n0 1", "1", "2"),
        listOf(2, 3),
        "二维列向量。先 A 后 B 和先 B 后 A 各算一次。可调节向量两个分量。只对当前输入下结论。",
        "同一向量交换两个变换的先后，终点还相同吗？",
    ),
    CIRCUIT(
        "RC 波形与频谱",
        listOf("电阻（kΩ）", "电容（μF）", "正弦频率（Hz）", "采样率（Hz）", "本人等间隔输出电压（V，可选）"),
        listOf("1", "1", "100", "1600", ""),
        listOf(0, 1, 2),
        "理想串联 RC，电容两端取输出。输入峰值 1 V，稳态单频。可粘贴一列 8–128 个等间隔电压值，仅在本机计算。",
        "只增大电阻，截止频率和输出幅值会怎样？",
    ),
}

@Serializable
data class ExperimentRef(
    val id: String,
    val version: Int,
    val epoch: Long,
    val guide: String,
    val segment: Int,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val localOnly: Boolean = false,
) {
    fun valid(e: Entry?) =
        e != null &&
            e.accessible &&
            !e.hidden &&
            e.protected == localOnly &&
            !e.reviewSource &&
            e.id == id &&
            e.version == version &&
            e.privacyEpoch == epoch &&
            !e.waitingForCheck &&
            e.guidance.any {
                it.id == guide && it.current(e) && (if (it.checked) it.segment else -1) == segment
            }

    fun candidate(e: Entry?): LabInput? {
        if (localOnly || !valid(e)) return null
        val lines = Tutor.lines(requireNotNull(e))
        val chosen = if (segment < 0) lines.take(2) else listOfNotNull(lines.getOrNull(segment))
        return LabMath.infer(chosen.joinToString("\n") { it.text })
    }
}

@Serializable
data class LabInput(
    val mode: ExperimentMode = ExperimentMode.CURVE,
    val fields: List<String> = mode.labels.map { "" },
) {
    init {
        require(fields.size == mode.labels.size && fields.all { it.length <= 2300 })
    }

    fun diff(other: LabInput): String {
        if (mode != other.mode) return "更换了模型，数值不能直接比较。"
        val rows =
            fields.indices
                .filter { fields[it] != other.fields[it] }
                .map {
                    if (it == 4) "本人电压样本"
                    else
                        mode.labels[it] +
                            " " +
                            fields[it].take(42) +
                            " → " +
                            other.fields[it].take(42)
                }
        return when (rows.size) {
            0 -> "输入相同，复核原结论。"
            1 -> "只改了 " + rows[0]
            else -> "同时改动多项，不能单独归因。" + rows.joinToString("、")
        }
    }
}

@Serializable
data class LabRound(
    val input: LabInput,
    val prediction: String,
    val summary: String,
    val basis: String,
    val at: Long = now(),
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val check: LabCheck? = null,
) {
    init {
        require(
            prediction.isNotBlank() &&
                prediction.length <= 280 &&
                summary.length <= 600 &&
                basis.length <= 20,
        )
    }

    fun replay() = runCatching {
        LabMath.calculate(input)
    }
        .getOrNull()
        ?.takeIf { it.summary == summary }
}

@Serializable
data class Experiment(
    val input: LabInput = LabInput(),
    val parent: ExperimentRef? = null,
    val prediction: String = "",
    val why: String = "",
    val history: List<LabRound> = emptyList(),
    val basis: String = "本人输入",
) {
    init {
        require(
            prediction.length <= 280 &&
                why.length <= 600 &&
                history.size <= 24 &&
                basis.length <= 20,
        )
    }

    fun execute(): Experiment {
        require(prediction.isNotBlank()) { "请先预测这一次会发生什么。" }
        require(history.size < 24) { "已存 24 轮。可以另做一组，保留旧实验。" }
        require(history.lastOrNull()?.input != input) { "本轮条件没有变化。请改动至少一项，或回看上轮。" }
        val r = LabMath.calculate(input)
        return copy(
            prediction = "",
            history = history + LabRound(input, prediction.trim(), r.summary, basis),
        )
    }

    fun summaryAt(index: Int): String {
        val curr = history[index]
        val before = history.getOrNull(index - 1)
        fun describe(t: LabRound) =
            t.input.fields
                .mapIndexed { i, v -> t.input.mode.labels[i] + " " + v.take(120) }
                .joinToString("，")
        return buildList {
                add("本人实验 · " + curr.input.mode.title + " · " + curr.basis)
                if (before != null) {
                    add("上一轮 " + describe(before))
                    add(before.summary)
                    add(before.input.diff(curr.input))
                }
                add("本轮 " + describe(curr))
                add("预测 " + curr.prediction)
                add("本机计算 " + curr.summary)
                if (why.isNotBlank()) add("复盘 " + why)
            }
            .joinToString("\n")
    }
}

typealias LabPoint = Pair<Double, Double>

data class LabSeries(val label: String, val dots: List<LabPoint>)

data class LabOutput(
    val metrics: Pair<Double, Double>,
    val summary: String,
    val steps: List<String>,
    val lines: List<LabSeries>,
    val caution: String = "",
    val spectrum: List<LabSeries> = emptyList(),
)

object LabMath {
    fun number(v: Double): String {
        require(v.isFinite()) { "计算超出本机范围，请缩小输入。" }
        if (abs(v) < 1e-10) return "0"
        val rounded =
            BigDecimal.valueOf(v).round(MathContext(7, RoundingMode.HALF_UP)).stripTrailingZeros()
        return if (abs(v) >= 1e7 || abs(v) < 1e-6) rounded.toString().lowercase()
        else rounded.toPlainString()
    }

    private val digits = Regex("""[+-]?(?:\d{1,7}(?:\.\d{1,6})?|\.\d{1,6})""")

    private fun read(raw: String, name: String, min: Double = -20.0, max: Double = 20.0): Double {
        val v = numericText(raw)
        require(digits.matches(v) && v.toDouble() in min..max) {
            name + " 请填 " + number(min) + " 到 " + number(max) + " 的数，最多 6 位小数。"
        }
        return v.toDouble()
    }

    private fun values(raw: String, label: String): List<Double> {
        val s = numericText(raw)
        require(s.isNotEmpty() && !Regex("""(?:^|[,;、])\s*(?:[,;、]|$)""").containsMatchIn(s)) {
            label + " 里有空项，请核对原记录。"
        }
        return s.split(Regex("""[\s,;、]+""")).mapIndexed { i, v ->
            read(v, label + " 第 " + (i + 1) + " 个数", -1000.0, 1000.0)
        }
    }

    private fun superscript(s: String) =
        Regex("[⁰¹²³⁴⁵⁶⁷⁸⁹]+").replace(s) {
            "^" + Normalizer.normalize(it.value, Normalizer.Form.NFKC)
        }

    private val monomial =
        Regex(
            """([+-]?)(?:(\d{1,4}(?:\.\d{1,6})?|\.\d{1,6})(?:\*?(x)(?:\^([0-6]))?)?|(x)(?:\^([0-6]))?)""",
        )

    // Only constant coefficients, x, and integer powers. A partial match is an error.
    fun polynomial(raw: String): List<Double> {
        require(raw.length <= 140 && !Regex("""\d\s+\d|[xX]\s+\d""").containsMatchIn(raw)) {
            "请检查多项式的空格和长度。"
        }
        val s =
            numericText(superscript(raw))
                .lowercase()
                .replace(Regex("""\s+"""), "")
                .replace(Regex("""^([yf]|f\(x\))="""), "")
                .replace(Regex("[×·]"), "*")
        val p = MutableList(7) { 0.0 }
        val terms = Regex("""[+-]?[^+-]+""").findAll(s).map { it.value }.toList()
        val bad = "暂不支持这个式子。可写 2x^3 − x + 1，括号、分式和高于 6 次的幂需先整理。"
        require(terms.size in 1..24 && terms.joinToString("") == s) { bad }
        for (token in terms) {
            val m = requireNotNull(monomial.matchEntire(token)) { bad }.groupValues
            val degree = m[4].toIntOrNull() ?: m[6].toIntOrNull() ?: if (m[3] + m[5] != "") 1 else 0
            p[degree] += (if (m[1] == "-") -1.0 else 1.0) * (m[2].toDoubleOrNull() ?: 1.0)
        }
        while (p.size > 1 && p.last() == 0.0) p.removeAt(p.lastIndex)
        return p
    }

    private fun value(p: List<Double>, x: Double) = p.foldRight(0.0) { c, a -> a * x + c }

    private fun derivative(p: List<Double>) = p.drop(1).mapIndexed { i, c -> (i + 1) * c }

    private fun roots(p: List<Double>, a: Double, b: Double): List<Double> {
        if (p.size < 2 || a >= b) return emptyList()
        if (p.size == 2) return listOf(-p[0] / p[1]).filter { it > a && it < b }
        val cuts = listOf(a) + roots(derivative(p), a, b) + b
        return buildList {
            for (i in 1..cuts.lastIndex) {
                var l = cuts[i - 1]
                var r = cuts[i]
                val left = value(p, l)
                if (i > 1 && abs(left) < 1e-9) add(l)
                if (left * value(p, r) >= 0) continue
                repeat(62) {
                    val mid = (l + r) / 2
                    if (left * value(p, mid) > 0) l = mid else r = mid
                }
                add((l + r) / 2)
            }
        }
    }

    private fun curve(f: List<String>): LabOutput {
        val p = polynomial(f[0])
        val a = read(f[1], "积分起点")
        val b = read(f[2], "积分终点")
        val t = read(f[3], "切点横坐标")
        val low = min(a, b)
        val high = max(a, b)
        val integral = listOf(0.0) + p.mapIndexed { i, v -> v / (i + 1) }
        val net = value(integral, b) - value(integral, a)
        val cuts = listOf(low) + roots(p, low, high) + high
        val area =
            cuts.zipWithNext().sumOf { (l, r) -> abs(value(integral, r) - value(integral, l)) }
        val y = value(p, t)
        val slope = value(derivative(p), t)
        val start = min(low, t)
        val end = max(high, t)
        val pad = max((end - start) * .12, .25)
        val xa = start - pad
        val xb = end + pad
        val dots =
            (0..150).map {
                val x = xa + (xb - xa) * it / 150
                x to value(p, x)
            }
        return LabOutput(
            net to area,
            "定积分 " + number(net) + " · 几何面积 " + number(area) + " · 斜率 " + number(slope),
            listOf(
                "在 x = " + number(t) + " 处，函数值 " + number(y) + "，导数 " + number(slope) + "。",
                "原函数代入上限再减下限，F(" + number(b) + ") − F(" + number(a) + ") = " + number(net) + "。",
                "按从小到大的分点 " +
                    cuts.joinToString("、", transform = ::number) +
                    "，把各段积分取绝对值后相加，得到 " +
                    number(area) +
                    "。",
            ),
            listOf(
                LabSeries("f(x)", dots),
                LabSeries(
                    "切线",
                    listOf(xa to y + slope * (xa - t), t to y, xb to y + slope * (xb - t)),
                ),
                LabSeries("上下限", listOf(a to value(p, a), a to 0.0, b to 0.0, b to value(p, b))),
            ),
            "分点用单调区间二分近似，图线取样仅作示意。很接近的零点和极小量请核算。",
        )
    }

    private fun motion(f: List<String>): LabOutput {
        val a = read(f[0], "第一段", -10000.0, 10000.0)
        val b = read(f[1], "第二段", -10000.0, 10000.0)
        val end = a + b
        val distance = abs(a) + abs(b)
        return LabOutput(
            end to distance,
            "位移 " + number(end) + " m · 路程 " + number(distance) + " m",
            listOf(
                "原点 0 → " + number(a) + " → " + number(end) + " m。",
                "位移保留方向，" + number(a) + " + (" + number(b) + ") = " + number(end) + " m。",
                "路程各取长度，" +
                    number(abs(a)) +
                    " + " +
                    number(abs(b)) +
                    " = " +
                    number(distance) +
                    " m。",
            ),
            listOf(
                LabSeries("位置（米）", listOf(0.0 to 0.0, 1.0 to a, 2.0 to end)),
                LabSeries("累计路程（米）", listOf(0.0 to 0.0, 1.0 to abs(a), 2.0 to distance)),
            ),
        )
    }

    private fun matrix(f: List<String>): LabOutput {
        val a = values(f[0], "矩阵 A")
        val b = values(f[1], "矩阵 B")
        require(a.size == 4 && b.size == 4) { "每个矩阵须有 4 个数，先填第一行，再填第二行。" }
        val p = read(f[2], "向量 x") to read(f[3], "向量 y")
        fun mul(m: List<Double>, q: LabPoint) =
            (m[0] * q.first + m[1] * q.second) to (m[2] * q.first + m[3] * q.second)
        fun det(m: List<Double>) = m[0] * m[3] - m[1] * m[2]
        val u = mul(a, p)
        val v = mul(b, p)
        val ba = mul(b, u)
        val ab = mul(a, v)
        val d = det(a) * det(b)
        fun pair(q: LabPoint) = "(" + number(q.first) + ", " + number(q.second) + ")"
        val same = abs(ba.first - ab.first) < 1e-8 && abs(ba.second - ab.second) < 1e-8
        return LabOutput(
            ba.first to ab.first,
            "BAp " + pair(ba) + " · ABp " + pair(ab),
            listOf(
                "先 A 再 B，" + pair(p) + " → " + pair(u) + " → " + pair(ba) + "。",
                "先 B 再 A，" + pair(p) + " → " + pair(v) + " → " + pair(ab) + "。",
                "行列式乘积 " +
                    number(d) +
                    "，面积放大 " +
                    number(abs(d)) +
                    " 倍。" +
                    (if (abs(d) < 1e-10) "结果可能退化到一条线或一点。" else if (d < 0) "方向翻转。" else "方向保持。"),
            ),
            listOf(
                LabSeries("先 A 后 B", listOf(p, u, ba)),
                LabSeries("先 B 后 A", listOf(p, v, ab)),
                LabSeries("起始向量", listOf(0.0 to 0.0, p)),
            ),
            if (same) "这一个向量的终点近似相同，不能据此断定两个矩阵可交换。" else "两个终点不同，这个向量已能说明变换顺序有影响。",
        )
    }

    private fun frequency(samples: List<Double>, rate: Double): List<LabPoint> {
        val n = samples.size
        return (0..n / 2).map { k ->
            var re = 0.0
            var im = 0.0
            samples.forEachIndexed { i, y ->
                val p = 2 * PI * k * i / n
                re += y * cos(p)
                im -= y * sin(p)
            }
            (k * rate / n) to (hypot(re, im) * (if (k == 0 || k * 2 == n) 1 else 2) / n)
        }
    }

    private fun circuit(f: List<String>): LabOutput {
        val r = read(f[0], "电阻", .001, 1000.0)
        val c = read(f[1], "电容", .001, 1000.0)
        val hz = read(f[2], "频率", .01, 100000.0)
        val rate = read(f[3], "采样率", 1.0, 1000000.0)
        require(rate > 2 * hz) { "采样率须高于输入频率的两倍。当前样本可能混叠，无法据此还原。" }
        val measured = if (f[4].isBlank()) emptyList() else values(f[4], "电压")
        require(measured.isEmpty() || measured.size in 8..128) { "请保留 8–128 个等间隔电压值，不含标题和时间列。" }
        val tau = .001 * r * c
        val fc = 1 / (2 * PI * tau)
        val gain = 1 / hypot(1.0, hz / fc)
        val phase = -atan(hz / fc)
        val count = if (measured.isEmpty()) 96 else measured.size
        fun wave(amp: Double, d: Double) =
            List(count) { i -> (i * 1000 / rate) to (amp * sin(2 * PI * hz * i / rate + d)) }
        val predicted = wave(gain, phase)
        val lines = mutableListOf(LabSeries("正弦输入", wave(1.0, 0.0)), LabSeries("模拟输出", predicted))
        val spectrum =
            mutableListOf(LabSeries("模拟幅频点", frequency(predicted.map { it.second }, rate)))
        val steps =
            mutableListOf(
                "时间常数 " + number(tau * 1000) + " ms，截止频率 1/(2πRC) = " + number(fc) + " Hz。",
                "幅值比 1/√(1 + (f/fc)²) = " + number(gain) + "，相位 " + number(phase * 180 / PI) + "°。",
                count.toString() + " 个采样点，单边幅度频谱的间隔 " + number(rate / count) + " Hz。",
            )
        if (measured.isNotEmpty()) {
            val dots = frequency(measured, rate)
            lines.add(LabSeries("录入样本", measured.mapIndexed { i, v -> (i * 1000 / rate) to v }))
            spectrum.add(LabSeries("样本幅频点", dots))
            val peak = dots.drop(1).maxBy { it.second }
            steps.add(
                if (peak.second < 1e-9) "没有明显的非直流分量。"
                else "样本最强非直流频点 " + number(peak.first) + " Hz，幅值约 " + number(peak.second) + " V。",
            )
        }
        return LabOutput(
            fc to gain,
            "截止 " + number(fc) + " Hz · 模拟输出峰值 " + number(gain) + " V",
            steps,
            lines,
            (if (measured.isEmpty()) "当前只有模拟波形。" else "样本由本人录入，采集条件和相位未经核实。") +
                "有限窗口有频谱泄漏，不把最大频点当成真实频率或噪声诊断。",
            spectrum,
        )
    }

    fun calculate(input: LabInput) =
        when (input.mode) {
            ExperimentMode.CURVE -> curve(input.fields)
            ExperimentMode.MATRIX -> matrix(input.fields)
            ExperimentMode.MOTION -> motion(input.fields)
            ExperimentMode.CIRCUIT -> circuit(input.fields)
        }

    fun infer(text: String): LabInput? {
        val src = numericText(superscript(text))
        val move =
            Regex(
                    """向(左|右)(?:走|行进|移动)?\s*(\d+(?:\.\d+)?)\s*米.{0,12}?向(左|右)(?:走|行进|移动)?\s*(\d+(?:\.\d+)?)\s*米""",
                )
                .find(src)
                ?.groupValues
        if (move != null)
            return LabInput(
                ExperimentMode.MOTION,
                listOf(1, 3).map { (if (move[it] == "左") "-" else "") + move[it + 1] },
            )
        val eq =
            Regex(
                    """(?:^|[^a-z0-9_])(?:y|f\s*\(\s*x\s*\))\s*=\s*([^\n,;。:!?]{1,140}?)(?=\s*(?:在|当|区间|上|的|时|[\n,;。:!?]|$))""",
                    RegexOption.IGNORE_CASE,
                )
                .find(src)
                ?.groupValues
                ?.get(1)
                ?.trim() ?: return null
        if (runCatching { polynomial(eq) }.isFailure) return null
        val limits =
            Regex("""\[\s*([+-]?\d+(?:\.\d+)?)\s*,\s*([+-]?\d+(?:\.\d+)?)\s*\]""")
                .find(src)
                ?.groupValues
        return LabInput(
            ExperimentMode.CURVE,
            listOf(eq, limits?.get(1).orEmpty(), limits?.get(2).orEmpty(), ""),
        )
    }
}
