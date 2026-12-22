package cn.shiwen.core

import kotlin.math.abs
import kotlin.math.floor
import kotlinx.serialization.Serializable

@Serializable
data class LabCheck(
    val created: Long,
    val replacement: String,
    val opened: Long? = null,
    val first: String = "",
    val second: String = "",
    val why: String = "",
    val helped: Boolean? = null,
    val submitted: Long? = null,
    val through: Int? = null,
    val snapshot: String? = null,
) {
    init {
        require(created in -719162L..2932895L && replacement.length in 1..30)
        require(first.length <= 40 && second.length <= 40 && why.length <= 360)
        require(opened == null || opened in created..2932896L)
        if (submitted != null)
            require(
                opened != null &&
                    submitted in opened..2932896L &&
                    through != null &&
                    through in 1..24 &&
                    snapshot != null &&
                    snapshot.length in 1..600 &&
                    helped != null &&
                    why.isNotBlank() &&
                    first.isNotBlank() &&
                    second.isNotBlank(),
            )
        else
            require(
                through == null &&
                    snapshot == null &&
                    (opened != null ||
                        (first.isEmpty() && second.isEmpty() && why.isEmpty() && helped == null)),
            )
    }

    val due
        get() = created + 1
}

data class LabTask(
    val result: LabOutput,
    val input: LabInput,
    val ask: Pair<String, String>,
    val k: Int,
    val changed: String,
)

data class LabMark(val matches: Pair<Boolean, Boolean>, val label: String, val independent: Boolean)

fun Experiment.validSource(s: Shelf): Boolean {
    val ref = parent ?: return true
    val e = s.entry(ref.id) ?: return false
    if (!ref.valid(e)) return false
    val link = e.anchor.inkReturn ?: return true
    return link.resolve(e, s.entry(link.owner)) != null
}

fun Experiment.pendingLab(today: Long? = null) = history.indexOfFirst { r ->
    r.check?.let {
        it.submitted == null && (today == null || it.opened != null || today > it.created)
    } == true
}

object LabChecks {
    private val spec =
        mapOf(
            ExperimentMode.CURVE to (2 to ("定积分" to "几何面积")),
            ExperimentMode.MOTION to (1 to ("位移（米）" to "路程（米）")),
            ExperimentMode.MATRIX to (2 to ("先 A 再 B 的横坐标" to "先 B 再 A 的横坐标")),
            ExperimentMode.CIRCUIT to (0 to ("截止频率（Hz）" to "模拟输出峰值（V）")),
        )

    private val decimal = Regex("""[-+]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d{1,3})?""")

    fun number(v: String): Double? {
        if (v.length > 40) return null
        val parts = numericText(v).split("/").map { it.trim() }
        if (parts.size > 2 || parts.any { !decimal.matches(it) || !it.toDouble().isFinite() })
            return null
        return (parts[0].toDouble() / (parts.getOrNull(1)?.toDouble() ?: 1.0)).takeIf {
            it.isFinite()
        }
    }

    private fun close(x: Double, r: Double) = abs(x - r) <= maxOf(1e-6, abs(r) * 1e-4)

    private fun same(a: LabOutput, b: LabOutput) =
        close(a.metrics.first, b.metrics.first) && close(a.metrics.second, b.metrics.second)

    private fun make(row: LabRound, replacement: String): LabTask {
        val mode = row.input.mode
        val (k, ask) = spec.getValue(mode)
        val fields = row.input.fields.toMutableList()
        val from = fields[k]
        fields[k] = replacement
        // Model changes cannot reuse a measurement from a different circuit.
        if (mode == ExperimentMode.CIRCUIT) fields[4] = ""
        val input = LabInput(mode, fields)
        return LabTask(
            LabMath.calculate(input),
            input,
            ask,
            k,
            mode.labels[k] + "　" + from + " → " + replacement,
        )
    }

    fun task(row: LabRound): LabTask? {
        val c = row.check ?: return null
        if (row.replay() == null) return null
        val t = runCatching { make(row, c.replacement) }.getOrNull() ?: return null
        return t.takeIf { c.snapshot == null || it.result.summary == c.snapshot }
    }

    private fun alreadyTried(w: Experiment, index: Int, result: LabOutput, through: Int): Boolean {
        val mode = w.history[index].input.mode
        w.history.take(through).forEachIndexed { i, r ->
            if (r.input.mode == mode) {
                val old = r.replay() ?: return true
                if (same(old, result)) return true
                if (i != index && r.check?.submitted != null) {
                    val previous = task(r) ?: return true
                    if (same(previous.result, result)) return true
                }
            }
        }
        return false
    }

    fun schedule(w: Experiment, index: Int, today: Long): LabCheck {
        val row = w.history.getOrNull(index)
        require(row != null && row.check == null && w.pendingLab() == -1 && row.replay() != null) {
            "请先完成已留的题，或换一轮可复现的实验。"
        }
        val x = numericText(row.input.fields[spec.getValue(row.input.mode).first]).toDouble()
        for (d in listOf(1.0, -1.0, 2.0, -2.0, 3.0, -3.0, 5.0, -5.0, 10.0, -10.0, .5, -.5)) {
            val replacement =
                java.math.BigDecimal.valueOf(floor((x + d) * 1e6 + .5) / 1e6)
                    .stripTrailingZeros()
                    .toPlainString()
            val t = runCatching { make(row, replacement) }.getOrNull() ?: continue
            if (!alreadyTried(w, index, t.result, w.history.size))
                return LabCheck(today, replacement)
        }
        error("没有找到能改变答案的新条件，试试换一组输入。")
    }

    fun submit(w: Experiment, index: Int, today: Long): LabCheck {
        val row = w.history[index]
        val c = row.check
        val t = task(row)
        require(t != null && c != null && c.opened != null && c.submitted == null) {
            "这道题无法再次提交，请检查原记录。"
        }
        require(today >= c.opened) { "设备日期早于开题日，请先检查日期。" }
        require(number(c.first) != null && number(c.second) != null) { "两处都要填有限数值，可以写 2/3 或 −1.5。" }
        require(c.why.isNotBlank() && c.helped != null) { "请写下思路，并选择有没有用帮助。" }
        return c.copy(submitted = today, through = w.history.size, snapshot = t.result.summary)
    }

    fun mark(w: Experiment, index: Int): LabMark? {
        val row = w.history.getOrNull(index) ?: return null
        val c = row.check ?: return null
        val t = task(row) ?: return null
        if (
            c.opened == null ||
                c.submitted == null ||
                c.through == null ||
                c.through !in index + 1..w.history.size
        )
            return null
        val a = number(c.first) ?: return null
        val b = number(c.second) ?: return null
        val matches = close(a, t.result.metrics.first) to close(b, t.result.metrics.second)
        // Freeze the visible history at submission. Later calculation does not alter this attempt.
        val seen = alreadyTried(w, index, t.result, c.through)
        val label =
            when {
                c.helped == true -> "用过帮助"
                seen -> "本组已算过相同结果"
                c.opened <= c.created -> "当天已见题"
                else -> "跨日首次打开 · 自报独立"
            }
        return LabMark(
            matches,
            label,
            c.helped == false && !seen && c.opened > c.created && matches.first && matches.second,
        )
    }
}
