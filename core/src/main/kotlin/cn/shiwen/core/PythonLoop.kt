package cn.shiwen.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** One assignment, after the loop variable has been bound. Negative indexes keep both positions. */
data class PythonFrame(
    val round: Int,
    val index: Int,
    val position: Int,
    val value: Int,
    val before: Int,
    val after: Int,
)

data class PythonRange(val start: Int, val stop: Int, val step: Int)

data class PythonTrace(
    val list: String,
    val values: List<Int>,
    val total: String,
    val initial: Int,
    val variable: String,
    val range: PythonRange?,
    val operator: String,
    val prints: Boolean,
    val frames: List<PythonFrame>,
) {
    val result
        get() = frames.lastOrNull()?.after ?: initial

    fun preview(): String {
        val indexes = frames.joinToString("、", limit = 8, truncated = "…") { it.index.toString() }
        val iteration =
            when {
                range == null -> "$variable 依次取 $list 中的值"
                else -> "$variable 从 ${range.start} 开始，步长 ${range.step}，不含终点 ${range.stop}"
            }
        val operand = if (range == null) variable else "$list[$variable]"
        return "$list 共 ${values.size} 项，$total 从 $initial 开始。\n" +
            "$iteration。共 ${frames.size} 轮" +
            (if (frames.isEmpty()) "，不会执行赋值。" else "，下标 $indexes。") +
            "\n每轮执行 $total $operator $operand。" +
            if (prints) "最后输出 $total。" else "末尾没有 print。"
    }

    private fun bound(row: PythonFrame) = if (range == null) row.value else row.index

    fun describe(row: PythonFrame): String {
        val at =
            if (range == null) "$variable = ${row.value}"
            else "$variable = ${row.index}，$list[${row.index}] = ${row.value}"
        val index = if (row.index < 0) "（对应下标 ${row.position}）" else ""
        return "第 ${row.round} 轮 · $at$index\n$total 从 ${row.before} 变为 ${row.after}"
    }

    /** Compare execution, not the pasted spelling or just the final number. */
    fun differenceFrom(old: PythonTrace): String {
        val changes = buildList {
            if (values != old.values) add("列表内容改变")
            if (initial != old.initial) add("初值 ${old.initial} → $initial")
            if (old.range != null && range != null) {
                if (old.range.start != range.start) add("起点 ${old.range.start} → ${range.start}")
                if (old.range.stop != range.stop) add("终点 ${old.range.stop} → ${range.stop}")
                if (old.range.step != range.step) add("步长 ${old.range.step} → ${range.step}")
            } else if (old.range != range) add("遍历方式改变")
            if (operator != old.operator) add("赋值 ${old.operator} → $operator")
            if (prints != old.prints) add(if (prints) "增加输出" else "去掉输出")
            if (variable != old.variable || total != old.total || list != old.list) add("变量改名")
        }
        val first =
            (0 until maxOf(old.frames.size, frames.size)).firstOrNull {
                val a = old.frames.getOrNull(it)
                val b = frames.getOrNull(it)
                a != b || (a != null && b != null && old.bound(a) != bound(b))
            }
        val detail =
            when {
                old.initial != initial -> "进入循环前，初值已经不同。"
                first == null -> "两次逐轮取值和变量变化相同。"
                else -> {
                    fun resultOf(trace: PythonTrace): String {
                        val f = trace.frames.getOrNull(first) ?: return "已经结束"
                        return "${trace.variable} = ${trace.bound(f)}，取 ${f.value}，得到 ${f.after}"
                    }
                    "第 ${first + 1} 轮开始不同。上次 ${resultOf(old)}，本次 ${resultOf(this)}。"
                }
            }
        return changes.joinToString("、").ifEmpty { "计算条件相同" } +
            "。\n" +
            detail +
            "\n最终值 ${old.result} → $result。"
    }
}

/** A closed grammar. It has no expression evaluator, filesystem, imports or runtime calls. */
object PythonLoop {
    const val example =
        "daily = [9, 4, 7, 3, 8, 5]\ncurrent = 20\nfor pos in range(1, 3):\n    current += daily[pos]\nprint(current)"
    const val maxLength = 4096
    private const val id = "[A-Za-z_][A-Za-z0-9_]*"
    private const val space = "[ \\t]*"
    private const val gap = "[ \\t]+"
    private val reserved =
        ("False None True and as assert async await break class continue def del elif else except " +
                "finally for from global if import in is lambda nonlocal not or pass raise return try " +
                "while with yield print len range")
            .split(" ")
            .toSet()
    private val array = Regex("""($id)$space=$space\[(.*)\]""")
    private val start = Regex("""($id)$space=$space(.+)""")
    private val header = Regex("""for$gap($id)${gap}in$gap(.+):""")
    private val rangeCall = Regex("""range$space\((.*)\)""")
    private val length = Regex("""len$space\($space($id)$space\)""")
    private val update = Regex("""$gap($id)$space(\+=|-=|=)$space(.+)""")
    private val index = Regex("""($id)$space\[$space($id)$space\]""")
    private val output = Regex("""print$space\($space($id)$space\)""")
    private val literal = Regex("""[+-]?(?:0|[1-9][0-9]*)""")

    private fun integer(raw: String, line: Int): Int {
        val n = raw.trim(' ', '\t')
        require(literal.matches(n)) { "第 $line 行只接受十进制整数，多位数不能有前导零。" }
        return requireNotNull(n.toIntOrNull()?.takeIf { it in -1_000_000..1_000_000 }) {
            "第 $line 行的整数绝对值不能超过 1000000。"
        }
    }

    private fun name(n: String, line: Int): String {
        require(n.length <= 40) { "第 $line 行变量名最多 40 个字符。" }
        require(n !in reserved) { "第 $line 行不能用保留字或 print、len、range 作变量名。" }
        return n
    }

    private fun bounds(text: String, list: String, size: Int, line: Int): PythonRange? {
        if (text == list) return null
        val call =
            requireNotNull(rangeCall.matchEntire(text)) {
                "第 $line 行请直接遍历 $list，或使用 range。"
            }
        val params = call.groupValues[1].split(',')
        require(params.size in 1..3) { "第 $line 行的 range 只接受 1 到 3 个参数。" }
        val args = params.map {
            val len = length.matchEntire(it.trim(' ', '\t'))
            if (len == null) integer(it, line)
            else {
                require(len.groupValues[1] == list) { "第 $line 行只能取 len($list)。" }
                size
            }
        }
        val first = if (args.size == 1) 0 else args[0]
        val stop = if (args.size == 1) args[0] else args[1]
        val step = args.getOrElse(2) { 1 }
        require(step != 0) { "第 $line 行的步长不能为 0。" }
        return PythonRange(first, stop, step)
    }

    fun read(code: String): PythonTrace {
        require(code.length <= maxLength) { "程序过长，请缩短到 $maxLength 个字符以内。" }
        require(code.all { it in ' '..'~' || it == '\t' || it == '\r' || it == '\n' }) {
            "代码只支持半角英文字母、数字、符号和常规缩进。"
        }
        val rows = code.lines().withIndex().filter { it.value.isNotBlank() }
        require(rows.size in 4..5) { "请保留列表、初值、循环和赋值四行，末尾可另加一行 print。" }
        val lines = rows.map { it.value.trimEnd() }
        fun line(i: Int) = rows[i].index + 1
        val items =
            requireNotNull(array.matchEntire(lines[0])) {
                "第 ${line(0)} 行请定义一个整数列表，如 daily = [9, 4, 7]。"
            }
        val list = name(items.groupValues[1], line(0))
        val parts = items.groupValues[2].split(',')
        require(parts.size in 1..64 && parts.first().isNotBlank()) { "列表须有 1 到 64 个整数。" }
        val values = parts.map { integer(it, line(0)) }
        val base =
            requireNotNull(start.matchEntire(lines[1])) {
                "第 ${line(1)} 行请给另一个变量设置整数初值。"
            }
        val total = name(base.groupValues[1], line(1))
        require(total != list) { "第 ${line(1)} 行变量名不能和列表重名。" }
        val initial = integer(base.groupValues[2], line(1))
        val loop =
            requireNotNull(header.matchEntire(lines[2])) {
                "第 ${line(2)} 行请写 for 变量 in 列表名或 range(...)，行末加英文冒号。"
            }
        val variable = name(loop.groupValues[1], line(2))
        require(variable != total && variable != list) { "第 ${line(2)} 行循环变量不能与前面的变量重名。" }
        val range = bounds(loop.groupValues[2].trimEnd(), list, values.size, line(2))
        val body =
            requireNotNull(update.matchEntire(lines[3])) {
                "第 ${line(3)} 行须缩进，只能用 +=、-= 或 = 给 $total 赋值。"
            }
        require(body.groupValues[1] == total) { "第 ${line(3)} 行只能更新 $total。" }
        val operator = body.groupValues[2]
        val operand = body.groupValues[3]
        if (range == null) {
            require(operand == variable) { "第 ${line(3)} 行右侧只能使用 $variable。" }
        } else {
            val take = index.matchEntire(operand)
            require(
                take != null && take.groupValues[1] == list && take.groupValues[2] == variable,
            ) {
                "第 ${line(3)} 行右侧只支持 $list[$variable]，请核对变量名。"
            }
        }
        if (lines.size == 5)
            require(output.matchEntire(lines[4])?.groupValues?.get(1) == total) {
                "第 ${line(4)} 行只支持不缩进的 print($total)。"
            }
        val span = range ?: PythonRange(0, values.size, 1)
        val distance = if (span.step > 0) span.stop - span.start else span.start - span.stop
        val count = if (distance <= 0) 0 else 1 + (distance - 1) / kotlin.math.abs(span.step)
        require(count <= 64) { "超过 64 轮，请缩小范围或加大步长。" }
        var running = initial
        // At most 65 terms of magnitude 1,000,000 including the initial value.
        val frames =
            List(count) { round ->
                val i = span.start + round * span.step
                val position = if (i < 0) i + values.size else i
                require(position in values.indices) {
                    "第 ${round + 1} 轮下标 $i 越界。请核对第 ${line(3)} 行，" +
                        "$list 的可用下标是 ${-values.size} 到 ${values.lastIndex}。"
                }
                val value = values[position]
                val before = running
                running =
                    when (operator) {
                        "+=" -> running + value
                        "-=" -> running - value
                        else -> value
                    }
                PythonFrame(round + 1, i, position, value, before, running)
            }
        return PythonTrace(
            list,
            values,
            total,
            initial,
            variable,
            range,
            operator,
            lines.size == 5,
            frames,
        )
    }

    fun predictions(raw: String, count: Int): List<Int> {
        require(raw.length <= 1024 && raw.isNotBlank()) { "请先填写预测结果，最多 1024 个字符。" }
        val terms = raw.trim().split(Regex("[\\s，,、]+"))
        require(terms.size == 1 || count > 0 && terms.size == count) {
            "请填 $count 个逐轮结果，或只填一个最终值。"
        }
        return terms.map { token ->
            requireNotNull(
                token.toIntOrNull()?.takeIf {
                    literal.matches(token) && it in -100_000_000..100_000_000
                },
            ) {
                "请填写绝对值不超过一亿且无多余前导零的整数。"
            }
        }
    }
}

@Serializable
data class PythonRun(
    val number: Int,
    val code: String,
    val guesses: List<Int>,
    val comparedWith: Int? = null,
    val cursor: Int = 0,
    val note: String = "",
) {
    @Transient val trace: PythonTrace = PythonLoop.read(code)

    init {
        require(number > 0 && (comparedWith == null || comparedWith in 1 until number))
        require(guesses.size == 1 || guesses.isNotEmpty() && guesses.size == trace.frames.size)
        require(guesses.all { it in -100_000_000..100_000_000 })
        require(cursor in 0..trace.frames.size && note.length <= 600)
    }

    val allRounds
        get() = guesses.size > 1 && guesses.size == trace.frames.size

    val firstMiss
        get() = trace.frames.firstOrNull { allRounds && guesses[it.round - 1] != it.after }

    fun feedback(): String {
        val miss = firstMiss
        return when {
            miss != null -> "第 ${miss.round} 轮首次偏差。你填 ${guesses[miss.round - 1]}，实际 ${miss.after}。"
            allRounds -> "逐轮预测都相符。"
            else ->
                "只核对最终值。你填 ${guesses.single()}，实际 ${trace.result}。" +
                    if (trace.frames.isEmpty()) "没有进入循环。" else "无法据此判断哪一轮开始算错。"
        }
    }

    /**
     * Test single changes against all supplied values, without assuming how the learner reasoned.
     */
    fun checkPrediction(): String {
        if (if (allRounds) firstMiss == null else guesses.single() == trace.result) return ""
        val trials = mutableListOf<String>()
        val r = trace.range
        val frames = trace.frames
        if (
            !allRounds && r != null && frames.size < 64 && r.start + frames.size * r.step == r.stop
        ) {
            val idx = if (r.stop < 0) trace.values.size + r.stop else r.stop
            val v = trace.values.getOrNull(idx)
            val end = r.stop + if (r.step > 0) 1 else -1
            if (v != null && end in -1_000_000..1_000_000) {
                val out =
                    when (trace.operator) {
                        "+=" -> trace.result + v
                        "-=" -> trace.result - v
                        else -> v
                    }
                if (out == guesses.single())
                    trials += "只把终点从 ${r.stop} 改成 $end，就会多读 ${trace.list}[${r.stop}] = $v。"
            }
        }
        for (op in listOf("+=", "-=", "=")) {
            if (op == trace.operator) continue
            var acc = trace.initial
            val outcome = frames.map { row ->
                acc =
                    when (op) {
                        "+=" -> acc + row.value
                        "-=" -> acc - row.value
                        else -> row.value
                    }
                acc
            }
            if (if (allRounds) outcome == guesses else acc == guesses.single())
                trials += "只把 ${trace.total} 的 ${trace.operator} 改成 $op。"
        }
        if (trials.isEmpty()) return ""
        if (trials.size > 1) return "有多种改法能得到你的预测。一次只改一处，看看中间值能否区分它们。" + trials.joinToString("")
        return "有一种改法能得到你的预测。" + trials.single() + "用「改一个条件再预测」试一次，再核对每一轮。"
    }

    fun evidence(previous: PythonRun?): String = buildString {
        append("第 $number 次本机推演 · ")
        val row = trace.frames.getOrNull(cursor - 1)
        if (row == null) append("初始化，${trace.total} = ${trace.initial}")
        else {
            append(trace.describe(row))
            if (allRounds) append("\n当时预测 ${guesses[row.round - 1]}。")
        }
        append("\n").append(feedback())
        if (previous != null) append("\n").append(trace.differenceFrom(previous.trace))
    }
}

/** One private lab. Draft code is never part of this object. */
@Serializable
data class PythonNotebook(
    val runs: List<PythonRun> = emptyList(),
    val selected: Int = runs.lastIndex,
) {
    init {
        require(runs.size <= 12 && runs.zipWithNext().all { (a, b) -> a.number < b.number })
        require(if (runs.isEmpty()) selected == -1 else selected in runs.indices)
    }

    val current
        get() = runs.getOrNull(selected)

    val previous
        get() = runs.find { it.number == current?.comparedWith }

    fun check(code: String, prediction: String): PythonNotebook {
        val trace = PythonLoop.read(code)
        val guesses = PythonLoop.predictions(prediction, trace.frames.size)
        val run = PythonRun((runs.lastOrNull()?.number ?: 0) + 1, code, guesses, current?.number)
        return PythonNotebook((runs + run).takeLast(12))
    }

    private fun replace(run: PythonRun) =
        copy(runs = runs.mapIndexed { i, it -> if (i == selected) run else it })

    fun move(round: Int) = replace(requireNotNull(current).copy(cursor = round))

    fun reflect(text: String) = replace(requireNotNull(current).copy(note = text.trim()))

    fun replay(index: Int) = copy(selected = index).move(0)
}
