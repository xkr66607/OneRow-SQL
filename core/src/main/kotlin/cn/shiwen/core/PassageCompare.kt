package cn.shiwen.core

import kotlinx.serialization.Serializable

@Serializable
data class ComparisonNote(
    val ids: List<String>,
    val source: String = "unknown",
    val thought: String = "",
    val note: String = "",
    val reported: String = "",
) {
    init {
        require(
            ids.size in 1..2 &&
                ids.distinct().size == ids.size &&
                source in listOf("same", "different", "unknown"),
        )
        require(thought.length <= 2000 && note.length <= 2000)
    }
}

data class StatedFacts(
    val measure: String,
    val basis: String,
    val group: String,
    val sample: String,
    val period: String,
    val method: String,
    val source: String,
    val trend: String,
)

data class PassageFinding(
    val a: StatedFacts,
    val b: StatedFacts,
    val source: String,
    val finding: String,
    val weight: Int,
)

data class PageLine(
    val pin: Pinpoint,
    val e: Entry,
    val text: String,
    val before: String?,
    val after: String?,
)

fun Pinpoint.excerpt(s: Shelf): PageLine? {
    val e = lookup(s) ?: return null
    val lines = Tutor.lines(e)
    return PageLine(
        this,
        e,
        lines.getOrNull(segment)?.text ?: return null,
        lines.getOrNull(segment - 1)?.text,
        lines.getOrNull(segment + 1)?.text,
    )
}

object PassageCompare {
    private val measure =
        Regex(
            "(?:报名|参与|参加|出勤|就业|合格|通过|录取|入学|参赛|到场|参会|注册|报告|预约|借阅|访问|入馆|进馆|应聘|提交)(?:总人数|人数|人次|比例|率)|总人数|人均|占比|百分比|发生率|覆盖率|完成率|平均值|中位数|总量|营业额|营业收入|利润|销售量|销量|销售额|降水量|雨量|产量|租金|房租|价格|气温|客流量",
        )
    private val basis = Regex("同比|环比|较上年同期|比去年同期|与去年同期相比|较上月|较上期|比上期")
    private val group =
        Regex(
            "本科生|研究生|硕士生|博士生|大学生|中学生|小学生|新生|师生|学生|教师|志愿者|受访者|居民|患者|青少年|儿童|成年人|老年人|企业|学校|家庭|全市|全校|全国",
        )
    private val sample =
        Regex(
            """(?:样本量|样本数|(?<![A-Za-z])n(?![A-Za-z]))\s*(?:为|共|=|:)?\s*\d+(?:\.\d+)?\s*(?:万|千)?(?:人|例|名|份|户|所|家)?|(?:调查|访谈|采访|回收|抽取|招募|选取|纳入|跟踪)(?:了|共|到)?\s*\d+(?:\.\d+)?\s*(?:万|千)?(?:名|例|人|份|所|户|家)|\d+\s*(?:名|份)(?=学生|本科生|研究生|受访者|问卷|样本)""",
            RegexOption.IGNORE_CASE,
        )
    private val period =
        Regex(
            """(?:19|20)\d{2}年?(?:第?[一二三四1-4]季度|\d{1,2}月(?:\d{1,2}日)?|上半年|下半年)?|(?:本|上|下)(?:月|周|学期|季度)|今年|去年""",
        )
    private val method = Regex("随机对照|抽样调查|问卷调查|问卷|走访|访谈|采访|调查|实测|实验|观测|观察|统计|普查|登记|模拟|测量|模型估计")
    private val title = Regex("""《([^《》\n]{2,60})》""")
    private val source =
        Regex("""(?:根据|据|援引|转引自?|引自|来自|引用)([^，。,、\n]{0,24}?(?:报告|公报|通报|周报|月报|年报|公告|简报|年鉴|数据|通知))""")
    private val trend = Regex("未见变化|不变|持平|(?:并未|没有|未|不)?(?:上升|增加|增长|提高|上涨|下降|减少|下滑|降低|下跌)")
    private val unit = Regex("总人数|人数|人次|比例|率")
    private val rate = Regex("占比|比例|百分比|率")
    private val count = Regex("人数|人次")

    private val place = Regex("图书馆|博物馆|美术馆|体育馆|阅报室|阅览室|档案馆|展厅|科技馆|校园|实验室|会场|园区|校门|剧场|报告厅")
    private val condition = Regex("(?:凭|持|出示)[^，。！？、；]{0,10}(?:卡|证|票|码|牌|函)|受邀|经授权|仅限|预约后|登记后")
    private val admission = Regex("进馆|进场|入馆|入场|入园|入内|进入|进去|通行|参观|进校|入校")
    private val reach = Regex("公众|全体|全城|全校|市民|所有人|所有读者|所有访客|社会大众|任何人|人人|不限人群|所有学生")

    private fun compareAdmission(specific: String, general: String): Boolean {
        if (
            !condition.containsMatchIn(specific) ||
                !admission.containsMatchIn(specific) ||
                !reach.containsMatchIn(general)
        )
            return false
        val left = place.find(specific)?.value
        val right = place.find(general)?.value
        if (left != null && right != null && left != right) return false
        return admission.containsMatchIn(general) || (right != null && "开放" in general)
    }

    private fun population(s: String) = s.replace(unit, "").replace("参加", "参与")

    private fun claim(text: String): StatedFacts {
        val s = Handbook.nfkc(text)
        fun first(re: Regex) = re.find(s)?.value.orEmpty()
        val name = (title.find(s) ?: source.find(s))?.groupValues?.get(1).orEmpty()
        return StatedFacts(
            first(measure),
            first(basis),
            first(group),
            first(sample),
            first(period),
            first(method),
            name,
            first(trend),
        )
    }

    fun inspect(a: String, b: String): PassageFinding = compare(claim(a), claim(b), a, b)

    private fun compare(a: StatedFacts, b: StatedFacts, x: String, y: String): PassageFinding {
        val (m, n) = a.measure to b.measure
        val common = m.isNotBlank() && n.isNotBlank() && population(m) == population(n)
        val paired =
            common &&
                ((count.containsMatchIn(m) && rate.containsMatchIn(n)) ||
                    (count.containsMatchIn(n) && rate.containsMatchIn(m)))
        val match = m.isNotBlank() && m == n
        val shared =
            if (a.source.isNotBlank() && a.source.trim().equals(b.source.trim(), true)) a.source
            else ""
        val access = compareAdmission(x, y) || compareAdmission(y, x)
        fun annual(value: String) = value.contains("同比") || value.contains("同期")
        val different =
            a.basis.isNotBlank() && b.basis.isNotBlank() && annual(a.basis) != annual(b.basis)
        val changes =
            listOf(
                    Triple("对象", a.group, b.group),
                    Triple("样本", a.sample, b.sample),
                    Triple("时间", a.period, b.period),
                    Triple("方法", a.method, b.method),
                )
                .filter { it.second.isNotBlank() && it.third.isNotBlank() && it.second != it.third }
                .joinToString("、") { it.first }
        val directions = a.trend.isNotBlank() && b.trend.isNotBlank()
        val finding =
            when {
                paired -> "人数或人次是数量，比例要看分母。两者可以反向变化，暂不能判断冲突。先核对统计范围和重复计数。"
                different && common -> "同比和环比的基期不同。先确认与上年同期还是上一期比较。"
                match && changes.isNotEmpty() -> "两句都提到「$m」，但" + changes + "不同。先统一条件，再判断结论。"
                match && directions -> "两句都提到「$m」。先核实样本、基期与方法是否一致，方向词不能单独说明冲突。"
                common && m != n -> "统计口径可能不同。请确认「$m」与「$n」能否直接比较。"
                access -> "一处提到准入条件，另一处涉及开放范围。先核对是否同一场所、受众和生效时间，再判断能否推广。"
                else -> "暂未发现可比结论。请检查两句是否在回答同一个问题。"
            }
        val weight =
            when {
                paired -> 12
                match -> 8
                common -> 4
                access -> 3
                else -> 0
            } +
                (if (shared.isNotBlank()) 3 else 0) +
                (if ((common || shared.isNotBlank()) && directions) 1 else 0)
        return PassageFinding(a, b, shared, finding, weight)
    }

    fun preview(p: Project, added: List<Pinpoint>, s: Shelf): List<Pinpoint> {
        val prev =
            p.displayPins().singleOrNull()?.takeIf {
                p.highlights.isEmpty() || p.singleHighlight() != null
            } ?: p.activeEvidence?.ref ?: p.preview.lastOrNull()
        val fixed = prev?.takeIf { added.size == 1 && it.id != added[0].id && it.lookup(s) != null }
        val pair = (listOfNotNull(fixed) + added).takeLast(2)
        if (pair.size != 2) return pair
        val candidates = pair.map { q ->
            val lines = q.lookup(s)?.let(Tutor::lines).orEmpty()
            lines
                .withIndex()
                .filter { (i, _) -> if (fixed == q) i == q.segment else i < 20 }
                .map { (i, l) -> Triple(q.copy(segment = i), l.text, claim(l.text)) }
        }
        var score = 0
        var best = pair
        for (a in candidates[0]) for (b in candidates[1]) {
            val weight = compare(a.third, b.third, a.second, b.second).weight
            if (weight > score) {
                score = weight
                best = listOf(a.first, b.first)
            }
        }
        return best
    }
}

fun Project.singleHighlight() =
    highlights.singleOrNull()?.takeIf { upstream.isBlank() && !interview }

fun Project.displayPins(): List<Pinpoint> {
    if (highlights.isNotEmpty()) return highlights
    if (preview.isNotEmpty()) return preview
    val focus = activeEvidence ?: return emptyList()
    val here = focus.ref ?: return emptyList()
    val other = rounds.lastOrNull { it.ref != null && it.ref.id != here.id } ?: return listOf(here)
    return rounds.filter { it.id == focus.id || it.id == other.id }.mapNotNull { it.ref }
}

fun Project.comparisonOf(pins: List<Pinpoint> = displayPins()): ComparisonNote? {
    val ids = pins.map { q -> rounds.find { it.ref == q }?.id }
    return comparisons.find { it.ids.size == ids.size && ids.containsAll(it.ids) }
}

fun Project.addEvidence(s: Shelf, pins: List<Pinpoint> = displayPins()): Project {
    require(kind == ActivityKind.INQUIRY && !archived)
    require(
        pins.size in 1..2 &&
            pins.distinctBy { it.id }.size == pins.size &&
            pins.all { it.excerpt(s) != null },
    )
    val list = rounds.toMutableList()
    val docs = documents.toMutableList()
    val rows = pins.map { q ->
        list.firstOrNull { it.ref == q }
            ?: RoundNote(at = now(), ref = q).also {
                list.add(it)
                val doc = q.copy(segment = 0)
                if (doc !in docs) docs.add(doc)
            }
    }
    require(list.size <= 150 && docs.size <= 12)
    return copy(
        rounds = list,
        documents = docs,
        focusId = rows.last().id,
        preview = pins,
        highlights = emptyList(),
        upstream = "",
        interview = false,
    )
}

fun Project.updateComparison(
    s: Shelf,
    pins: List<Pinpoint> = displayPins(),
    change: (ComparisonNote) -> ComparisonNote,
): Project {
    val q = addEvidence(s, pins)
    val record = q.comparisonOf(pins)
    val ids = pins.map { point -> q.rounds.first { it.ref == point }.id }
    val next = change(record ?: ComparisonNote(ids))
    val list = listOf(next) + q.comparisons.filterNot { it == record }
    require(list.size <= 150)
    return q.copy(comparisons = list)
}

data class OriginMap(val names: Map<String, String>, val conflicts: Set<String>)

// Rebuild only automatic groups. Manual labels and suspended references cannot connect two groups.
fun Project.originMap(s: Shelf): OriginMap {
    val rows = rounds.filter {
        (it.family.isBlank() || it.family.startsWith("学生确认同源 · ")) && it.ref?.lookup(s) != null
    }
    val leader = rows.mapIndexed { i, row -> row.id to i }.toMap().toMutableMap()
    val edges = comparisons.filter { it.ids.size == 2 && it.ids.all(leader::containsKey) }
    for (edge in edges) {
        if (edge.source != "same") continue
        val (a, b) = edge.ids.map(leader::getValue)
        if (a == b) continue
        for ((id, i) in leader) if (i == maxOf(a, b)) leader[id] = minOf(a, b)
    }
    val contested = mutableSetOf<Int>()
    for (edge in edges) {
        if (edge.source != "different") continue
        val (a, b) = edge.ids.map(leader::getValue)
        if (a == b) contested.add(a)
    }
    val sizes = leader.values.groupingBy { it }.eachCount()
    val names = leader.mapValues { (_, i) ->
        if (i in contested || sizes[i] == 1) "" else "学生确认同源 · " + rows[i].id.take(8)
    }
    return OriginMap(names, leader.filterValues { it in contested }.keys)
}

fun Project.confirmOrigin(s: Shelf, choice: String): Project {
    val next = updateComparison(s) { it.copy(source = choice) }
    require(next.comparisons.first().ids.size == 2)
    val names = next.originMap(s).names
    val rows =
        next.rounds.map {
            val family = names[it.id]
            if (family != null && family != it.family) it.copy(family = family, edition = uid())
            else it
        }
    return next.copy(rounds = rows)
}

fun Project.includeInReport(s: Shelf): Project {
    val next = updateComparison(s) { it }
    val current = next.comparisons.first()
    val doc = manuscript ?: Manuscript(PaperDraft(goal.take(180).ifBlank { "原文对照" }))
    val parts = doc.draft.paragraphs
    require(parts.size < 36 && parts.none { it.id == current.reported })
    val linked = current.ids.map { id -> next.rounds.first { it.id == id } }
    require(linked.none { it.problem(s).isNotBlank() })
    val part =
        ClaimNote(
            "原文对照",
            text = current.thought.trim().ifBlank { current.note.trim() },
            links = linked.map { it.link("背景") },
        )
    val blank = parts.size == 1 && parts[0] == ClaimNote("发现", id = parts[0].id)
    val revised = next.updateComparison(s) { it.copy(reported = part.id) }
    return revised.copy(
        manuscript =
            doc.copy(
                draft = doc.draft.copy(paragraphs = if (blank) listOf(part) else parts + part),
            ),
    )
}
