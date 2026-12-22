package cn.shiwen.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

data class LoopFrame(val number: Int, val prior: Long, val value: Long, val total: Long)

@Serializable data class Estimate(val round: Int, val raw: String, val seen: Boolean = false)

@Serializable
data class Loop(
    val input: String = "3, 5, 2, 7",
    val edit: String = input,
    val index: Int = 0,
    val peek: Int = 0,
    val guesses: List<Estimate> = emptyList(),
    val prediction: String = "",
    val note: String = "",
    val paper: String = "",
    val inspected: Boolean = false,
    val printed: Boolean = false,
    val lineByLine: Boolean = false,
    val loaded: Boolean = false,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val python: PythonNotebook? = null,
) {
    fun state(): List<LoopFrame> {
        var sum = 0L
        return numbers(input).mapIndexed { i, x ->
            val previous = sum
            sum += x
            LoopFrame(i + 1, previous, x, sum)
        }
    }

    fun at(n: Int, answer: String? = null): Loop {
        val target = n.coerceIn(0, state().size)
        val updated =
            if (answer == null) guesses
            else {
                require(valid(answer) && target == index + 1)
                (guesses + Estimate(target, answer, target <= peek)).takeLast(300)
            }
        return copy(
            index = target,
            peek = maxOf(target, peek),
            prediction = "",
            guesses = updated,
            printed = false,
            loaded = false,
        )
    }

    fun move(dir: Int): Loop {
        val length = state().size
        if (length == 0) return this
        return when {
            dir == 1 && index >= length -> copy(printed = true, loaded = false)
            dir == 1 && lineByLine && !loaded -> copy(loaded = true)
            dir == 1 -> at(index + 1)
            printed -> copy(printed = false)
            loaded -> copy(loaded = false)
            index == 0 -> this
            else -> at(index - 1).copy(loaded = lineByLine)
        }
    }

    fun firstMiss(): Estimate? {
        val history = state()
        return guesses
            .filter { !it.seen && history.getOrNull(it.round - 1)?.total != number(it.raw) }
            .minByOrNull { it.round }
    }

    fun different(): Int? {
        val rows = state()
        val mine = numbers(paper, 30_000_000_000L)
        if (mine.size != rows.size || rows.isEmpty()) return null
        return rows.firstOrNull { mine[it.number - 1] != it.total }?.number ?: 0
    }

    companion object {
        private val decimal = Regex("""[+-]?(?:\d{1,9}(?:\.\d{1,3})?|\.\d{1,3})""")

        fun number(s: String): Long? {
            val x = Handbook.nfkc(s).trim()
            if (!decimal.matches(x)) return null
            return BigDecimal(x).movePointRight(3).longValueExact()
        }

        fun valid(s: String) = number(s) != null

        fun show(n: Long) = BigDecimal.valueOf(n, 3).stripTrailingZeros().toPlainString()

        fun numbers(raw: String, cap: Long = 1_000_000_000L): List<Long> {
            val t = Handbook.nfkc(raw).trim().removeSurrounding("[", "]").trim()
            if (t.isEmpty() || Regex("""^[,;、]|[,;、]$|[,;、]\s*[,;、]""").containsMatchIn(t))
                return emptyList()
            val vals = t.split(Regex("""[\s,;、]+"""))
            if (vals.size > 30) return emptyList()
            return vals.map { number(it)?.takeIf { x -> abs(x) <= cap } ?: return emptyList() }
        }
    }
}

@Serializable
enum class Base {
    LAST,
    YEAR,
}

@Serializable
enum class Verdict {
    OPEN,
    ASK,
    NUMBER,
    BASIS,
    PASS,
    LIMIT,
}

@Serializable
data class Rate(
    val data: List<String> = listOf("120", "120", "132"),
    val month: Int = 3,
    val unit: String = "件",
    val target: Base = Base.LAST,
    val chosen: Base? = null,
    val reply: String = "",
    val why: String = "",
    val follow: String = "",
    val forecast: String = "",
    val moved: String = data.first(),
    val tried: Int = 0,
    val first: String = "",
    val hint: Boolean = false,
    val transfer: Boolean = false,
    val verdict: Verdict = Verdict.OPEN,
    val show: Boolean = false,
) {
    init {
        require(data.size == 3 && month in 2..12)
    }

    val values
        get() = data.mapNotNull { quantity(it) }

    val ready
        get() = values.size == 3

    val labels
        get() = listOf("去年 ${month} 月", "今年 ${month-1} 月", "今年 ${month} 月")

    val which
        get() = if (target == Base.LAST) "环比" else "同比"

    val baseline
        get() = values[if (target == Base.LAST) 1 else 0]

    val graded
        get() = verdict != Verdict.OPEN && verdict != Verdict.ASK

    val result
        get() = pct(values.last(), baseline)

    val valid
        get() =
            parse(reply) != null ||
                reply.trim() in listOf("无定义", "无法计算", "没有定义", "不能计算", "不可计算", "分母为0")

    private fun reason(): Verdict {
        val s =
            Handbook.nfkc(if (verdict == Verdict.ASK) follow else why).replace(Regex("""\s+"""), "")
        val affirmative =
            s.replace(
                Regex(
                    "(而不是|不是|不选|不用|而非|不看)(去年(同期|[0-9]+月)?|上年|同期|同月|同比|(今年|本年)?[0-9]+月|上个?月|前一个月)",
                ),
                "",
            )
        val monthWord = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一")[month - 2]
        val last =
            Regex("""(上个?月|前一?个月|上期|相邻(的)?两?个月|(^|[^\d])${month-1}月|(^|[^十])${monthWord}月)""")
                .containsMatchIn(affirmative)
        val annual = Regex("(去年|同期|同月|上年)").containsMatchIn(affirmative)
        val indicated =
            when {
                last == annual -> null
                last -> Base.LAST
                else -> Base.YEAR
            }
        return when {
            (indicated != null && indicated != target) || (chosen != null && chosen != target) ->
                Verdict.BASIS
            indicated == target || chosen == target -> Verdict.PASS
            verdict == Verdict.ASK -> Verdict.LIMIT
            else -> Verdict.ASK
        }
    }

    fun checkAnswer(): Rate {
        if (!ready || !valid || graded) return this
        val value = parse(reply)
        val correct =
            if (baseline == 0L) value == null
            else value != null && value.compareTo(BigDecimal(result.removeSuffix("%"))) == 0
        val decision = if (!correct) Verdict.NUMBER else reason()
        val firstLine =
            reply +
                " · " +
                when (chosen) {
                    Base.LAST -> "上月"
                    Base.YEAR -> "去年同期"
                    null -> "没选月份"
                }
        return copy(
            verdict = decision,
            tried = tried + if (verdict == Verdict.OPEN) 1 else 0,
            first = first.ifBlank { firstLine },
        )
    }

    fun retry() =
        copy(
            verdict = Verdict.OPEN,
            chosen = null,
            reply = "",
            why = "",
            follow = "",
            show = false,
            forecast = "",
            moved = data.first(),
        )

    companion object {
        fun quantity(x: String) = Loop.number(x)?.takeIf { it in 0L..1_000_000_000L }

        fun parse(raw: String): BigDecimal? {
            val s = Handbook.nfkc(raw.trim()).removeSuffix("%").trim()
            if (!Regex("""[+-]?(?:\d{1,14}(?:\.\d{1,3})?|\.\d{1,3})""").matches(s)) return null
            return s.toBigDecimalOrNull()
        }

        fun pct(current: Long, base: Long): String =
            if (base == 0L) "无定义"
            else
                BigDecimal.valueOf((current - base) * 100)
                    .divide(BigDecimal.valueOf(base), 2, RoundingMode.HALF_UP)
                    .stripTrailingZeros()
                    .toPlainString() + "%"

        fun fresh(random: Random = Random.Default): Rate {
            val n = random.nextInt(2, 12) * 20
            val m = n + random.nextInt(1, 11) * 20
            val d = listOf(-30, -20, -15, -10, -5, 5, 10, 15, 20, 30).random(random)
            val last = random.nextBoolean()
            val vals = listOf(if (last) m else n, if (last) n else m, n * (100 + d) / 100)
            return Rate(
                data = vals.map { it.toString() },
                month = random.nextInt(2, 13),
                unit = listOf("件", "次", "册").random(random),
                target = if (last) Base.LAST else Base.YEAR,
                transfer = true,
            )
        }
    }
}

@Serializable
data class LabNote(
    val id: String = uid(),
    val updated: Long = now(),
    val loop: Loop? = null,
    val rate: Rate? = null,
    val field: FieldSheet? = null,
    val experiment: Experiment? = null,
    val name: String =
        if (experiment != null) experiment.input.mode.title + "实验"
        else if (field != null) (if (field.demo) "双时段练习" else "校园双时段观察")
        else if (loop != null) "我的循环推演" else if (rate?.transfer == true) "独立换题" else "我的月份比较",
) {
    init {
        require(listOfNotNull(loop, rate, field, experiment).size == 1)
    }
}
