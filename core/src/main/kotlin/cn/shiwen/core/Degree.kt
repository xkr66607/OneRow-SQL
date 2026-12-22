package cn.shiwen.core

import java.text.Normalizer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private fun String.canonical() = Normalizer.normalize(this, Normalizer.Form.NFKC)

private val blanks = Regex("\\s+")

private fun String.token() = canonical().replace(blanks, "").lowercase()

private fun String.courseCode() = token().uppercase()

private val amount = Regex("""\d{1,3}(?:\.\d{1,2})?""")

private fun String.hundredths(): Int {
    val v = canonical()
    if (!amount.matches(v)) return -1
    return v.substringBefore('.').toInt() * 100 + v.substringAfter('.', "").padEnd(2, '0').toInt()
}

fun points(value: Int) =
    when {
        value % 100 == 0 -> (value / 100).toString()
        else ->
            (value / 100).toString() + "." + (value % 100).toString().padStart(2, '0').trimEnd('0')
    }

private fun String.fragments() =
    split('+', '、').map { it.trim() }.filter { it.isNotEmpty() && it != "-" }

private val slot =
    Regex(
        """(?:周|星期)([一二三四五六日天1-7])([0-1]?\d|2[0-3]):([0-5]\d)[~\-至–—]([0-1]?\d|2[0-3]):([0-5]\d)([单双])?(?:\[(\d{1,2})(?:-(\d{1,2}))?(?:;停(\d{1,2}(?:/\d{1,2})*))?\])?""",
    )

data class Period(val day: Int, val a: Int, val b: Int, val parity: String, val weeks: Set<Int>)

fun hours(raw: String): List<Period> =
    raw.token().fragments().map { x ->
        val m = slot.matchEntire(x)?.groupValues ?: return emptyList()
        val a = m[2].toInt() * 60 + m[3].toInt()
        val b = m[4].toInt() * 60 + m[5].toInt()
        if (a >= b) return emptyList()
        val start = m[7].toIntOrNull() ?: 1
        val end = m[8].toIntOrNull() ?: m[7].toIntOrNull() ?: 53
        val skip = m[9].split('/').mapNotNull { it.toIntOrNull() }.toSet()
        if (start < 1 || end > 53 || start > end || skip.any { it !in start..end })
            return emptyList()
        val weeks =
            (start..end)
                .filter {
                    (m[6].isEmpty() || m[6] == (if (it % 2 == 1) "单" else "双")) && it !in skip
                }
                .toSet()
        if (weeks.isEmpty()) return emptyList()
        Period(m[1].toIntOrNull() ?: minOf(7, " 一二三四五六日天".indexOf(m[1])), a, b, m[6], weeks)
    }

fun overlap(a: List<Period>, b: List<Period>) = a.any { x ->
    b.any { y ->
        x.day == y.day && x.a < y.b && x.b > y.a && x.weeks.any { it in y.weeks }
    }
}

data class SectionOffer(
    val id: String,
    val code: String,
    val label: String,
    val value: Int,
    val group: String,
    val teacher: String,
    val times: String,
    val campus: String,
    val requires: List<String>,
    val exam: String,
    val source: String,
    val status: String,
    val topics: List<String>,
    val row: Int,
    val section: String = "",
) {
    val periods = hours(times)
    val enrolled = status in setOf("已录取", "正式录取") && source.isNotEmpty() && source != "-"

    fun shared(other: SectionOffer) = topics.filter { x ->
        other.topics.any { it.token() == x.token() }
    }

    fun distinct(other: SectionOffer) = topics - shared(other).toSet()
}

data class Earned(
    val code: String,
    val key: String,
    val label: String,
    val group: String,
    val value: Int,
    val form: String,
    val source: String,
    val row: Int,
    val flags: MutableList<String> = mutableListOf(),
) {
    val accepted
        get() = flags.isEmpty()
}

data class Quota(
    val group: String,
    val required: Int,
    val source: String,
    var got: Int = 0,
    val row: Int = 0,
) {
    val missing
        get() = maxOf(0, required - got)
}

data class Selection(
    val offer: SectionOffer,
    val lock: Boolean,
    val why: List<String>,
    val interest: Int,
    val useful: Int,
)

data class DegreeCheck(
    val quotas: List<Quota>,
    val credits: List<Earned>,
    val offers: List<SectionOffer>,
    val errors: List<String>,
    val warnings: List<String>,
    val passed: Set<String>,
) {
    fun rank(d: DegreeProfile): List<Selection> {
        val words = d.focus.split(Regex("[\\s,，、+]")).map { it.token() }.filter(String::isNotEmpty)
        val fixed = offers.filter { it.enrolled || it.id in d.locked }
        return offers
            .map { x ->
                val why = mutableListOf<String>()
                val unmet = x.requires - passed
                if (unmet.isNotEmpty()) why.add("先修待确认 " + unmet.joinToString("、"))
                if (x.status != "可选" && !x.enrolled) why.add("开放对象待核")
                if (x.source.isBlank() || x.source == "-") why.add("缺少开课依据")
                if (x.periods.isEmpty()) why.add("上课时段待核")
                if (x.campus.isBlank() || x.campus == "-" || d.campus.isBlank()) why.add("校区待核")
                else if (x.campus.token() != d.campus.token()) why.add("跨校区")
                if (x.code in passed) why.add("已有该课记录")
                fixed
                    .filter { it.id != x.id }
                    .forEach { p ->
                        val group = (p.teacher + " " + p.section).trim()
                        if (x.code == p.code) why.add("同课不同班 · " + group)
                        if (overlap(x.periods, p.periods))
                            why.add("时间冲突 · " + p.label + " " + group)
                    }
                val useful =
                    minOf(quotas.firstOrNull { it.group == x.group }?.missing ?: 0, x.value)
                val haystack = (x.label + x.exam + x.topics.joinToString(" ")).token()
                Selection(
                    x,
                    !x.enrolled && x.id in d.locked,
                    why,
                    words.count { haystack.contains(it) },
                    useful,
                )
            }
            .sortedWith(
                compareByDescending<Selection> { it.offer.enrolled }
                    .thenByDescending { it.lock }
                    .thenBy { it.why.size }
                    .thenByDescending { it.interest }
                    .thenByDescending { it.useful }
                    .thenBy { it.offer.row },
            )
    }

    fun plan(d: DegreeProfile): List<String> {
        val remain = quotas.associate { it.group to it.missing }.toMutableMap()
        val rows = rank(d)
        val chosen = offers.filter { !it.enrolled && it.id in d.locked }.toMutableList()
        rows.forEach { row ->
            val x = row.offer
            if (row.why.isNotEmpty()) return@forEach
            if (!row.lock && !x.enrolled) {
                if (chosen.size >= 150 || row.interest == 0 && (remain[x.group] ?: 0) == 0)
                    return@forEach
                if (chosen.any { it.code == x.code || overlap(it.periods, x.periods) })
                    return@forEach
                chosen.add(x)
            }
            remain[x.group] = maxOf(0, (remain[x.group] ?: 0) - x.value)
        }
        return chosen.map { it.id }
    }
}

@Serializable
data class DegreeProfile(
    val id: String = uid(),
    val school: String = "",
    val alias: String = "",
    val campus: String = "",
    val major: String = "",
    val cohort: String = "",
    val term: String = "",
    val rules: String = "",
    val earned: String = "",
    val offers: String = "",
    val focus: String = "",
    val locked: List<String> = emptyList(),
    val updated: Long = now(),
    val pdf: List<DegreeProof> = emptyList(),
) {
    init {
        require(pdf.size <= 1200 && pdf.distinctBy { it.sheet to it.row }.size == pdf.size)
        require(
            listOf(school, alias, campus, major, cohort, term, focus).all { it.length <= 120 } &&
                listOf(rules, earned, offers).all { it.length <= 30000 },
        )
        require(
            locked.size <= 150 &&
                locked.distinct().size == locked.size &&
                locked.all { it.length <= 900 },
        )
    }

    fun carryGrades() =
        earned.lines().joinToString("\n") { line ->
            if (line.isBlank() || line.trim().startsWith("#")) line
            else {
                val sep = if ('\t' in line) "\t" else if (',' in line) "," else "，"
                val cells =
                    (if ('\t' in line) line.split('\t') else line.split(',', '，'))
                        .take(6)
                        .toMutableList()
                if (cells.size == 6) cells[4] = "转专业"
                cells.joinToString(sep)
            }
        }

    fun blankFork() =
        DegreeProfile(
            school = school,
            alias = alias,
            campus = campus,
            major = major,
            cohort = cohort,
            focus = focus,
        )

    fun ready(a: DegreeCheck) =
        listOf(school, major, term, cohort).none { it.isBlank() } &&
            (a.quotas.isNotEmpty() || a.offers.isNotEmpty() || a.credits.isNotEmpty()) &&
            a.errors.isEmpty()

    fun audit(): DegreeCheck {
        val quotas = mutableListOf<Quota>()
        val credits = mutableListOf<Earned>()
        val sections = mutableListOf<SectionOffer>()
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val passed = mutableSetOf<String>()
        fun table(s: String, title: String, min: Int, max: Int, read: (List<String>, Int) -> Unit) {
            val rows = s.lines()
            if (rows.size > 400) {
                errors.add(title + "最多 400 行")
                return
            }
            rows.forEachIndexed { i, line ->
                if (line.isBlank() || line.trim().startsWith("#")) return@forEachIndexed
                val cells =
                    (if ('\t' in line) line.split('\t') else line.split(',', '，')).map { it.trim() }
                if (cells.size !in min..max || cells.any { it.length > 160 })
                    errors.add(
                        title +
                            "第 " +
                            (i + 1) +
                            " 行，需 " +
                            (if (min == max) "$min" else "$min 至 $max") +
                            " 列，每格最多 160 字。",
                    )
                else read(cells, i + 1)
            }
        }
        table(rules, "要求", 3, 3) { v, i ->
            val required = v[1].hundredths()
            if (
                v[0].isBlank() ||
                    required < 0 ||
                    v[2].isBlank() ||
                    v[2] == "-" ||
                    quotas.any { it.group.token() == v[0].token() }
            )
                errors.add("要求第 $i 行，核对类别、学分和依据。")
            else quotas.add(Quota(v[0], required, v[2], row = i))
        }
        table(earned, "成绩", 6, 7) { v, i ->
            val a = v[0].courseCode()
            val key = (v.getOrNull(6)?.takeIf { it.isNotBlank() && it != "-" } ?: a).courseCode()
            val value = v[2].hundredths()
            if (a.isBlank() || a == "-" || v[1].isBlank() || value <= 0 || key.isBlank())
                errors.add("成绩第 $i 行，核对代码、课名和学分。")
            else {
                val x = Earned(a, key, v[1], v[3], value, v[4], v[5], i)
                if (quotas.none { it.group == x.group }) x.flags.add("未匹配培养要求")
                if (x.source.isBlank() || x.source == "-") x.flags.add("缺核验依据")
                if (x.form != "已确认") x.flags.add(x.form.ifBlank { "状态不明" } + "待核实")
                credits.add(x)
            }
        }
        // A repeated original course must not count twice under different equivalence codes.
        val parent = mutableMapOf<String, String>()
        fun root(k: String): String {
            var v = k
            while (parent.containsKey(v)) v = parent.getValue(v)
            return v
        }
        val verified = credits.filter { it.accepted }
        verified.forEach {
            val a = root(it.code)
            val b = root(it.key)
            if (a != b) parent[a] = b
        }
        verified
            .groupBy { root(it.key) }
            .values
            .forEach { items ->
                val first = items.first()
                if (
                    items.any {
                        it.value != first.value || it.group != first.group || it.key != first.key
                    }
                )
                    items.forEach { it.flags.add("同一认定代码存在类别、归属或学分冲突") }
                else {
                    items.drop(1).forEach { it.flags.add("与第 " + first.row + " 行重复，仅计一次") }
                    quotas.first { it.group == first.group }.got += first.value
                    items.forEach { passed.add(it.code) }
                    passed.add(first.key)
                }
            }
        table(offers, "开课", 11, 13) { v, i ->
            val a = v[0].courseCode()
            val value = v[2].hundredths()
            val section = v.getOrNull(12).orEmpty()
            val key =
                Json.encodeToString(
                    listOf(a, v[4], v[5], v[6], v[1]) +
                        listOfNotNull(section.takeIf { it.isNotBlank() }),
                )
            if (
                a.isBlank() ||
                    a == "-" ||
                    v[1].isBlank() ||
                    v[4].isBlank() ||
                    value <= 0 ||
                    v[3].isBlank()
            )
                errors.add("开课第 $i 行，核对代码、课名、教师、类别和学分。")
            else if (key.length > 900 || sections.any { it.id == key })
                errors.add("开课第 $i 行，授课班重复或字段过长。")
            else
                sections.add(
                    SectionOffer(
                        key,
                        a,
                        v[1],
                        value,
                        v[3],
                        v[4],
                        v[5],
                        v[6],
                        v[7].fragments().map { it.courseCode() },
                        v[8],
                        v[9],
                        v[10],
                        v.getOrNull(11).orEmpty().fragments(),
                        i,
                        section,
                    ),
                )
        }
        if (quotas.isEmpty()) warnings.add("没有培养方案，不估算毕业差额。")
        if (campus.isBlank()) warnings.add("未填写校区，无法核对跨校区通勤。")
        if (locked.any { key -> sections.none { it.id == key } }) warnings.add("固定的班级有变化，请重新选择。")
        return DegreeCheck(quotas, credits, sections, errors, warnings, passed)
    }
}
