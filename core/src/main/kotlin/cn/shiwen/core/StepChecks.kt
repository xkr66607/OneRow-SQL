package cn.shiwen.core

import java.text.Normalizer
import kotlinx.serialization.Serializable

@Serializable
data class Calculation(val kind: String, val a: Int, val b: Int) {
    fun valid() =
        kind in setOf("motion", "area", "share", "loop") &&
            a in 1..100 &&
            b in 1..200 &&
            (kind != "loop" || a <= 4)

    val labels
        get() =
            when (kind) {
                "loop" -> listOf("第二轮读取的下标", "第二轮结束时的累计值")
                "motion" -> listOf("位移（米）", "路程（米）")
                "area" -> listOf("定积分", "几何总面积")
                "share" -> listOf("人数变化（人）", "参与率变化（百分点）")
                else -> emptyList()
            }

    fun answers() =
        if (kind == "loop") {
            if (!valid()) emptyList()
            else {
                val tray = listOf(9, 4, 7, 3, 8, 5)
                listOf((a + 1).toDouble(), (b + tray[a] + tray[a + 1]).toDouble())
            }
        } else if (kind == "share") listOf((b - a).toDouble(), b / 2.0 - a)
        else listOf((a - b).toDouble(), (a + b).toDouble())

    fun accepts(values: List<String>) =
        valid() && values.size == 2 && values.all { numeric(it) != null }

    fun results(values: List<String>) = labels.mapIndexed { i, label ->
        val equal = values.getOrNull(i)?.let { numeric(it) } == answers().getOrNull(i) && valid()
        label + if (equal) " · 数值相符" else " · 再核对"
    }

    companion object {
        private val number = Regex("""[+-]?(?:[0-9]{1,6}(?:\.[0-9]{1,6})?|\.[0-9]{1,6})""")

        fun numeric(value: String): Double? {
            if (value.length > 20) return null
            val v = Normalizer.normalize(value, Normalizer.Form.NFKC).replace('−', '-').trim()
            return if (v.matches(number)) v.toDoubleOrNull() else null
        }
    }
}

/**
 * One ungraded transfer question. Its reveal time is independent of when the answer was submitted.
 */
@Serializable
data class StepProbe(
    val generation: Long,
    val due: Long? = null,
    val opened: Long? = null,
    val submitted: Long? = null,
    val response: String = "",
    val usedHelp: Boolean = false,
    val calculation: Calculation? = null,
    val values: List<String> = emptyList(),
    val guide: String? = null,
)

object StepChecks {
    fun usable(e: Entry, a: Turn, enabled: Boolean) =
        !e.waitingForCheck &&
            !e.hidden &&
            !e.protected &&
            e.accessible &&
            (if (a.viaGateway) Dialogue.permitted(e, enabled)
            else
                !Dialogue.usesGateway(a) &&
                    a.probe?.guide != null &&
                    a.probe.calculation != null) &&
            a.mode == Teaching.STEP.code &&
            a.version == e.version &&
            a.probe?.generation == e.privacyEpoch &&
            a.probe.calculation?.valid() != false &&
            !a.pendingReview &&
            a.quotes.isNotEmpty() &&
            a.reference.isNotBlank() &&
            a.next.isNotBlank() &&
            e.chat.singleOrNull { it.role == Role.COACH && it.at == a.at } == a

    fun next(s: Shelf, today: Long): Pair<Entry, Turn>? {
        for (e in s.real) {
            val a =
                e.chat.firstOrNull {
                    val check = it.probe
                    check?.due != null &&
                        check.due <= today &&
                        check.submitted == null &&
                        usable(e, it, s.profile.enabled)
                }
            if (a != null) return e to a
        }
        return null
    }

    private fun change(
        e: Entry,
        a: Turn,
        enabled: Boolean,
        transform: (StepProbe) -> StepProbe,
    ): Entry {
        require(usable(e, a, enabled))
        val before = requireNotNull(a.probe)
        require(before.submitted == null)
        return e.copy(chat = e.chat.map { if (it == a) it.copy(probe = transform(before)) else it })
    }

    fun plan(e: Entry, a: Turn, enabled: Boolean, due: Long?) =
        change(e, a, enabled) {
            require(it.opened == null)
            it.copy(due = due)
        }

    fun open(e: Entry, a: Turn, enabled: Boolean, at: Long = now()) =
        change(e, a, enabled) {
            it.copy(opened = it.opened ?: at, due = day(it.opened ?: at))
        }

    fun submit(
        e: Entry,
        a: Turn,
        enabled: Boolean,
        text: String,
        usedHelp: Boolean,
        values: List<String> = emptyList(),
        at: Long = now(),
    ) =
        change(e, a, enabled) {
            require(it.opened != null && text.isNotBlank() && text.length <= 1200)
            require(it.calculation?.accepts(values) ?: values.isEmpty())
            it.copy(
                response = text.trim(),
                submitted = at,
                usedHelp = usedHelp,
                values = values.toList(),
                due = null,
            )
        }
}
