package cn.shiwen.core

import java.time.LocalDate
import kotlinx.serialization.Serializable

data class ProjectLine(val line: Int, val data: List<String>)

data class ProjectTable(val headers: List<String>, val rows: List<ProjectLine>)

@Serializable
data class ProjectColumns(
    val date: String = "",
    val amount: String = "",
    val category: String = "",
    val ticket: String = "",
    val flow: String = "",
) {
    val list
        get() = listOf(date, amount, category, ticket, flow)

    fun set(i: Int, v: String) =
        when (i) {
            0 -> copy(date = v)
            1 -> copy(amount = v)
            2 -> copy(category = v)
            3 -> copy(ticket = v)
            else -> copy(flow = v)
        }
}

@Serializable
data class ProjectTask(
    val columns: ProjectColumns,
    val merge: Boolean = true,
    val reimburse: Boolean = true,
    val expression: String = "",
    val target: String = "",
)

data class CleanRow(
    val line: Int,
    val date: String,
    val month: String,
    val category: String,
    val cents: Long,
)

data class ProjectProof(
    val source: ProjectLine,
    val why: String,
    val selected: Boolean,
    val total: Long,
    val flag: Boolean,
    val row: CleanRow? = null,
)

data class ReportPart(val month: String, val category: String, val cents: Long, val count: Int)

data class ProjectRun(
    val proof: List<ProjectProof>,
    val total: Long,
    val chosen: Int,
    val good: Int,
    val flagged: Int,
    val parts: List<ReportPart>,
    val missing: String?,
)

data class ProjectCondition(val field: String, val op: String, val value: String) {
    fun matches(r: CleanRow): Boolean {
        val diff =
            when (field) {
                "month" -> r.month.compareTo(value)
                "date" -> r.date.compareTo(value)
                "category" -> r.category.compareTo(value)
                else -> r.cents.compareTo(value.toLong())
            }
        return when (op) {
            "==" -> diff == 0
            "!=" -> diff != 0
            "<" -> diff < 0
            ">" -> diff > 0
            "<=" -> diff <= 0
            else -> diff >= 0
        }
    }
}

object ProjectLedger {
    const val sampleSheet =
        "凭证,日期,类别,金额,方向\nA1,2026-04-02,交通,12,支出\nA2,2026-04-09,交通,30,支出\n\nA2,2026-04-09,交通,30,支出\nA3,2026-04-16,餐饮,18.50,支出\nA4,2026-04-21,交通,5,退款\nA5,2026-05-01,交通,3,支出"
    const val secondSheet =
        "用途,报销日,单号,人民币,收支\n文具,2026/5/1,D1,16.40,付\n住宿,2026/5/3,D2,\"1,120.00\",付\n文具,2026/5/4,D3,6.40,退\n住宿,2026/5/3,D2,\"1,120.00\",付\n文具,2026/5/32,D4,40,付\n住宿,2026/6/1,D5,85,付"
    const val sheetLimit = 120000
    val labels = listOf("日期", "金额", "类别", "凭证号（可不选）", "方向（可不选）")

    fun parse(text: String): ProjectTable {
        require(text.length <= sheetLimit && '\u0000' !in text) {
            "请换成 12 万字以内的 UTF-8 文本表格。Excel 请先另存为 CSV。"
        }
        val data = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val first = data.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val header = first.replace(Regex("\"[^\"]*\""), "")
        val sep = if ('\t' in header) '\t' else if (';' in header && ',' !in header) ';' else ','
        val rows = mutableListOf<ProjectLine>()
        var start = 1
        var line = 1
        var quoted = false
        var closed = false
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var i = 0
        while (i <= data.length) {
            if (i == data.length && data.endsWith('\n') && !quoted) break
            val ch = data.getOrNull(i) ?: '\n'
            if (quoted) {
                if (ch == '"') {
                    if (data.getOrNull(i + 1) == '"') {
                        cell.append('"')
                        i++
                    } else {
                        quoted = false
                        closed = true
                    }
                } else {
                    if (ch == '\n') line++
                    cell.append(ch)
                }
            } else if (ch == sep || ch == '\n') {
                row.add(cell.toString().trim())
                require(row.size <= 32) { "请保留任务所需的列，每张表最多 32 列。" }
                closed = false
                cell.clear()
                if (ch == '\n') {
                    if (rows.isNotEmpty() || row.any { it.isNotEmpty() })
                        rows.add(ProjectLine(start, row))
                    require(rows.size <= 1001) { "一次最多读 1000 条记录。请先按月份分表。" }
                    row = mutableListOf()
                    line++
                    start = line
                }
            } else if (closed) {
                require(ch.isWhitespace()) { "第 $line 行引号后有多余字符，请检查分隔符。" }
            } else if (ch == '"') {
                require(cell.isBlank()) { "第 $line 行引号未转义。单元格内的引号请写成两个引号。" }
                quoted = true
                cell.clear()
            } else cell.append(ch)
            i++
        }
        require(!quoted) { "第 $start 行引号没有闭合。" }
        val headers = rows.firstOrNull()?.data.orEmpty()
        require(headers.size >= 3 && rows.size >= 2) { "请保留表头和至少一条记录，用逗号、分号或制表符分隔日期、金额、类别等列。" }
        require(
            headers.all { it.isNotEmpty() && it.length <= 60 } &&
                headers.distinct().size == headers.size,
        ) {
            "表头应唯一、非空，每列名称不超过 60 字。"
        }
        return ProjectTable(headers, rows.drop(1))
    }

    fun infer(headers: List<String>): ProjectColumns {
        fun col(pattern: String): String {
            val regex = Regex(pattern, RegexOption.IGNORE_CASE)
            return headers.firstOrNull { regex.matches(it) }.orEmpty()
        }
        return ProjectColumns(
            col("日期|交易日期|时间|入账日期?|发生日期|报销日期?|日期时间|date|day"),
            col("金额(?:元|（元）|\\(元\\))?|人民币|费用|支出|实付|amount|price|cost"),
            col("类别|分类|科目|项目|用途|费用类别|category|item"),
            col("凭证号?|单号|订单号|编号|流水号|id|ticket"),
            col("方向|收支|收支类型|交易类型|type|flow|direction"),
        )
    }

    private val dateRx = Regex("""(\d{4})([-/.])(\d{1,2})\2(\d{1,2})""")
    private val monthRx = Regex("""[1-9]\d{3}-(0[1-9]|1[0-2])""")

    fun cleanDate(s: String): String {
        val groups = dateRx.matchEntire(s)?.groupValues ?: return ""
        if (groups[1].toInt() < 1000) return ""
        return runCatching {
                LocalDate.of(groups[1].toInt(), groups[3].toInt(), groups[4].toInt()).toString()
            }
            .getOrDefault("")
    }

    private val amountRx =
        Regex("""[¥￥]?([+-]?)(\d{1,10}|\d{1,3}(?:,\d{3}){1,3})(?:\.(\d{1,2}))?""")

    fun readMoney(s: String): Long? {
        val parts = amountRx.matchEntire(s.trim())?.groupValues ?: return null
        val units = parts[2].replace(",", "").toLong()
        if (units > 9999999999L) return null
        return (if (parts[1] == "-") -1L else 1L) * (units * 100 + parts[3].padEnd(2, '0').toLong())
    }

    fun money(cents: Long): String {
        val amount = kotlin.math.abs(cents)
        return (if (cents < 0) "-" else "") +
            (amount / 100) +
            "." +
            (amount % 100).toString().padStart(2, '0')
    }

    private val compareRx =
        Regex(
            """^r\[\s*(["'])(month|date|category|cents)\1\s*\]\s*(==|!=|>=|<=|>|<)\s*(?:"([^"\\\r\n]*)"|'([^'\\\r\n]*)'|(-?(?:[1-9]\d{0,11}|0)))(?:\s+and\s+(?=\S)|$)""",
        )

    fun predicates(code: String): List<ProjectCondition> {
        require(code.length <= 350) { "条件最多 350 字。" }
        var rest = code.trim()
        if (rest.isEmpty() || rest == "True") return emptyList()
        val parsed = mutableListOf<ProjectCondition>()
        while (rest.isNotEmpty()) {
            val m =
                requireNotNull(compareRx.find(rest)) {
                    "仅支持 r[\"month\"] == \"2026-04\" 等条件，用 and 连接。字段限 month、date、category 和整数 cents。"
                }
            val field = m.groupValues[2]
            val op = m.groupValues[3]
            val v = m.groups[4]?.value ?: m.groups[5]?.value ?: m.groupValues[6]
            if (field == "cents") require(m.groups[6] != null) { "cents 的单位是分，请输入不带引号的整数。" }
            else {
                require(m.groups[6] == null && v.isNotBlank()) { "日期、月份、类别请写成带引号的非空文本。" }
                require(field != "category" || op == "==" || op == "!=") { "类别只比较 == 或 !=。" }
                require(field != "month" || monthRx.matches(v)) { "月份使用 YYYY-MM。" }
                require(field != "date" || cleanDate(v) == v) { "日期使用有效的 YYYY-MM-DD。" }
            }
            parsed.add(ProjectCondition(field, op, v))
            rest = rest.drop(m.value.length)
        }
        return parsed
    }

    fun newTask(g: ProjectTable): ProjectTask {
        val columns = infer(g.headers)
        val i = g.headers.indexOf(columns.date)
        val month =
            g.rows
                .asSequence()
                .map { cleanDate(it.data.getOrNull(i).orEmpty()) }
                .firstOrNull { it.isNotEmpty() }
                ?.take(7)
                .orEmpty()
        return ProjectTask(columns, target = month)
    }

    fun hint(g: ProjectTable, t: ProjectTask, stage: Int): String {
        val rows = report(g, t.copy(expression = "")).proof.mapNotNull { it.row }
        val field = if (stage == 0) "category" else "month"
        val v =
            if (stage == 0) {
                requireNotNull(
                    rows
                        .map { it.category }
                        .firstOrNull { s ->
                            s.length < 320 &&
                                '\\' !in s &&
                                '\n' !in s &&
                                '\r' !in s &&
                                !('"' in s && '\'' in s)
                        },
                ) {
                    "没有可用的类别。请检查有效行，暂不支持含换行、反斜杠或单双引号混用的类别。"
                }
            } else
                requireNotNull(rows.find { it.month == t.target }?.month) {
                    "核对月份没有有效记录。请先确认表头和要统计的月份。"
                }
        val q = if ('"' in v) "'" else "\""
        return "r[\"$field\"] == $q$v$q"
    }

    private val refunds = setOf("退款", "退回", "退费", "退", "冲销", "refund", "return")
    private val expenses =
        setOf("付", "支出", "付款", "消费", "开支", "报销", "正常", "debit", "expense", "pay", "payment")

    /** A deterministic trace over the student's rows. No Python or shell evaluation. */
    fun report(g: ProjectTable, t: ProjectTask): ProjectRun {
        val c = t.columns
        val picks = c.list.filter { it.isNotEmpty() }
        require(
            c.date.isNotEmpty() &&
                c.amount.isNotEmpty() &&
                c.category.isNotEmpty() &&
                g.headers.containsAll(picks),
        ) {
            "请把原表中的日期、金额和类别三列选全。"
        }
        require(picks.distinct().size == picks.size) { "每列只能扮演一个角色。" }
        val conditions = predicates(t.expression)
        val idx = c.list.map(g.headers::indexOf)
        val signatures = mutableMapOf<String, List<String>>()
        val conflicts = mutableSetOf<String>()
        if (c.ticket.isNotEmpty())
            for (r in g.rows) {
                val id = r.data.getOrNull(idx[3]).orEmpty()
                if (id.isBlank()) continue
                if (id in signatures && signatures[id] != r.data) conflicts.add(id)
                signatures[id] = r.data
            }
        val seen = mutableMapOf<List<String>, Int>()
        val groups = linkedMapOf<Pair<String, String>, ReportPart>()
        var total = 0L
        var chosen = 0
        var good = 0
        var flagged = 0
        val proof =
            g.rows.map { source ->
                fun get(k: Int) = source.data.getOrNull(idx[k]).orEmpty()
                fun skip(why: String): ProjectProof {
                    flagged++
                    return ProjectProof(source, why, false, total, true)
                }
                if (source.data.all { it.isEmpty() }) return@map skip("空行")
                if (source.data.size != g.headers.size) return@map skip("列数不符")
                val date = cleanDate(get(0))
                val category = get(2)
                val amount = readMoney(get(1))
                val ticket = get(3)
                val flow = get(4).lowercase()
                val refund = flow in refunds
                if (ticket in conflicts) return@map skip("凭证号相同、内容不同，整组待核")
                if (date.isEmpty()) return@map skip("无效日期")
                if (amount == null) return@map skip("金额不是两位以内小数或超出范围")
                if (category.isEmpty()) return@map skip("类别缺失")
                if (c.flow.isNotEmpty() && !refund && flow !in expenses) return@map skip("方向未识别")
                if (c.ticket.isNotEmpty() && ticket.isEmpty()) return@map skip("凭证号缺失")
                val key = if (ticket.isEmpty()) source.data else listOf(ticket)
                val dup = seen[key]
                if (dup != null && t.merge) return@map skip("重复第 $dup 行，保留首条")
                if (dup == null) seen[key] = source.line
                val row =
                    CleanRow(
                        source.line,
                        date,
                        date.take(7),
                        category,
                        if (refund && t.reimburse) -kotlin.math.abs(amount) else amount,
                    )
                val selected = conditions.all { it.matches(row) }
                good++
                if (selected) {
                    total += row.cents
                    chosen++
                    val k = row.month to category
                    val group = groups[k] ?: ReportPart(row.month, category, 0, 0)
                    groups[k] = group.copy(cents = group.cents + row.cents, count = group.count + 1)
                }
                val flag = dup != null || refund || amount < 0
                if (flag) flagged++
                val why =
                    (if (dup != null) "重复仍保留 · " else "") +
                        (if (!refund) "" else if (t.reimburse) "退款按负值 · " else "退款沿用原符号 · ") +
                        (if (selected) "计入" else "条件不符")
                ProjectProof(source, why, selected, total, flag, row)
            }
        val missing = proof.firstOrNull { p ->
            p.row != null && (p.row.month == t.target) != p.selected
        }
        val reason = missing?.let {
            "第 " +
                it.source.line +
                " 行" +
                (if (it.selected) "多算" else "漏算") +
                "，按 " +
                t.target +
                " 整月核对条件。"
        }
        return ProjectRun(proof, total, chosen, good, flagged, groups.values.toList(), reason)
    }

    fun sameRows(a: ProjectTable, b: ProjectTable): Boolean {
        fun keys(g: ProjectTable) =
            g.rows
                .filter { it.data.any(String::isNotBlank) }
                .map { it.data.sorted() }
                .groupingBy { it }
                .eachCount()
        return keys(a) == keys(b)
    }

    fun oneChange(a: ProjectTask, b: ProjectTask): String {
        if (a.target != b.target || a.columns != b.columns) return ""
        fun norm(s: String) =
            predicates(s)
                .map {
                    if (it.field == "cents") it.copy(value = it.value.toLong().toString()) else it
                }
                .toSet()
        return listOfNotNull(
                "重复记录".takeIf { a.merge != b.merge },
                "退款符号".takeIf { a.reimburse != b.reimburse },
                "筛选条件".takeIf { norm(a.expression) != norm(b.expression) },
            )
            .singleOrNull()
            .orEmpty()
    }

    fun checkAssignment(
        g: ProjectTable,
        t: ProjectTask,
        r: ProjectRun,
        stage: Int,
        first: ProjectTable?,
    ) {
        require(r.good > 0) { "没有能计算的行。请核对列名、日期、方向与原始凭证。" }
        val expected = infer(g.headers)
        require(expected.flow.isEmpty() || t.columns.flow.isNotEmpty()) {
            "表里有方向列，请先对应它，避免把正数退款当支出。"
        }
        require(expected.ticket.isEmpty() || t.columns.ticket.isNotEmpty()) {
            "表里有凭证号列，请先对应它，再核对同号冲突。"
        }
        if (stage == 0) {
            val category =
                requireNotNull(
                    predicates(t.expression)
                        .find { it.field == "category" && it.op == "==" }
                        ?.value,
                ) {
                    "今天只统计一个类别，请写 category 等于某个类别的条件。"
                }
            val missed = r.proof.find { it.row?.category == category && !it.selected }
            require(missed == null) { "第 " + missed?.source?.line + " 行也是这一类，额外条件漏算了它。" }
        }
        if (stage >= 1) {
            require(monthRx.matches(t.target)) { "请写下核对月份，例如 2026-04。" }
            require(predicates(t.expression).any { it.field == "month" || it.field == "date" }) {
                "请在代码中写出月份或日期条件，避免把下个月也算进去。"
            }
            require(r.missing == null) { r.missing.orEmpty() }
            require(t.merge && t.reimburse) { "本次要求仅保留首条重复记录，退款记负。请从对照条件切回后再核算。" }
            if (stage == 2) {
                requireNotNull(first) { "请先保留一张起步表，再导入第二张新表。" }
                require(g.headers.toSet() != first.headers.toSet()) { "新表至少要有一个不同的列名，仅调整顺序不算换表。" }
                require(!sameRows(g, first)) { "只有表头或顺序改变了。请换一张明细也不同的表。" }
                require(r.proof.any { it.flag && it.why != "空行" }) {
                    "新表还需至少一条异常、重复或退款记录，用来核对处理方式。"
                }
            }
        }
        require(r.chosen > 0) { "没有符合条件的记录。请检查类别大小写、日期和金额单位。" }
    }

    fun contrast(a: ProjectRun, b: ProjectRun): String {
        val right = b.proof.associateBy { it.source.line }
        val changes =
            a.proof.filter { l ->
                val r = right[l.source.line]
                r != null &&
                    (l.selected != r.selected || (r.selected && r.row?.cents != l.row?.cents))
            }
        if (changes.isEmpty()) return "改动没有改变计入的行与金额。"
        val l = changes.first()
        val r = right.getValue(l.source.line)
        val delta = b.total - a.total
        fun item(p: ProjectProof) =
            if (p.selected) money(requireNotNull(p.row).cents) + " 元" else p.why
        return "差额 " +
            (if (delta > 0) "+" else "") +
            money(delta) +
            " 元 · " +
            changes.size +
            " 行变化。首处第 " +
            l.source.line +
            " 行，" +
            item(l) +
            " → " +
            item(r) +
            "。"
    }

    fun pythonLesson(r: ProjectRun, t: ProjectTask): String {
        fun literal(v: String) = kotlinx.serialization.json.JsonPrimitive(v).toString()
        val cond =
            predicates(t.expression)
                .joinToString(" and ") { p ->
                    "r[" +
                        literal(p.field) +
                        "] " +
                        p.op +
                        " " +
                        (if (p.field == "cents") p.value.toLong().toString() else literal(p.value))
                }
                .ifBlank { "True" }
        return buildString {
            appendLine("# 已按本机表头、去重和退款选择清洗。此文件包含转换后的所有有效行，请勿公开。")
            appendLine("# line 是原表行号；cents 是整数分。可用 Python 3 离线复算下方筛选。")
            appendLine("rows = [")
            r.proof
                .mapNotNull { it.row }
                .forEach { v ->
                    appendLine(
                        "    {\"line\":" +
                            v.line +
                            ",\"date\":" +
                            literal(v.date) +
                            ",\"month\":" +
                            literal(v.month) +
                            ",\"category\":" +
                            literal(v.category) +
                            ",\"cents\":" +
                            v.cents +
                            "},",
                    )
                }
            appendLine("]")
            appendLine("matched = [r for r in rows if $cond]")
            appendLine("print([r[\"line\"] for r in matched])")
            appendLine("print(sum(r[\"cents\"] for r in matched))")
            appendLine("groups = {}")
            appendLine("for r in matched:")
            appendLine("    key = (r[\"month\"], r[\"category\"])")
            appendLine("    groups[key] = groups.get(key, 0) + r[\"cents\"]")
            appendLine("for key, cents in groups.items():")
            appendLine("    print(*key, cents)")
        }
    }
}
