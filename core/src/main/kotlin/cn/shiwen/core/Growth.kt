package cn.shiwen.core

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PathPattern(
    val id: String,
    val name: String,
    val goal: String,
    val match: String,
    val advice: String,
    val stages: List<LearningStep>,
)

@Serializable
data class LearningStep(
    val label: String,
    val task: String,
    val check: String,
    val unit: String,
    val minutes: Int,
    val proof: String = "",
    val waive: Boolean = false,
    val date: String = "",
    val personal: String = "",
) {
    init {
        require(
            label.length in 1..140 &&
                task.length in 1..800 &&
                check.length in 1..800 &&
                minutes in 1..300 &&
                personal.length <= 2000,
        )
    }
}

@Serializable
data class TimePlan(val at: Long, val start: String, val deadline: String, val daily: Int)

@Serializable
data class LearningRoute(
    val goal: String,
    val topic: String,
    val term: String,
    val base: String,
    val tools: String,
    val start: String,
    val deadline: String,
    val daily: Int,
    val steps: List<LearningStep>,
    val advice: String,
    val id: String = uid(),
    val at: Long = now(),
    val updated: Long = at,
    val history: List<TimePlan> = emptyList(),
) {
    init {
        require(goal.isNotBlank() && term.isNotBlank() && steps.size in 1..40 && daily in 1..300)
    }

    fun plan(
        done: Set<Int>,
        begin: String,
        end: String,
        minutes: Int,
        record: Boolean = true,
        at: Long = now(),
    ): Replan {
        require(Agenda.validDay(begin) && Agenda.validDay(end) && begin <= end && minutes in 1..300)
        val first = LocalDate.parse(begin)
        val days = LocalDate.parse(end).toEpochDay() - first.toEpochDay() + 1
        val capacity = days * minutes
        var work = 0
        val range = steps.mapIndexed { i, s ->
            when {
                i in done -> s
                s.waive -> s.copy(date = "")
                else -> {
                    work += s.minutes
                    s.copy(
                        date =
                            if (work > capacity) ""
                            else first.plusDays((work - 1L) / minutes).toString(),
                    )
                }
            }
        }
        val older =
            if (record) (listOf(TimePlan(at, start, deadline, daily)) + history).take(70)
            else history
        val next =
            copy(
                start = begin,
                deadline = end,
                daily = minutes,
                steps = range,
                history = older,
                updated = at,
            )
        return Replan(
            next,
            work,
            maxOf(0, work - capacity).toInt(),
            range.filterIndexed { i, s -> i !in done && !s.waive && s.date == "" },
            first.plusDays(maxOf(0L, (work - 1L) / minutes)).toString(),
            ((work + days - 1) / days).toInt(),
        )
    }

    fun step(i: Int, block: (LearningStep) -> LearningStep) =
        copy(steps = steps.mapIndexed { j, v -> if (j == i) block(v) else v }, updated = now())
}

data class Replan(
    val route: LearningRoute,
    val total: Int,
    val shortage: Int,
    val late: List<LearningStep>,
    val extend: String,
    val raise: Int,
)

@Serializable data class Pointer(val kind: String, val id: String, val version: String)

data class OriginLink(
    val ref: Pointer, val title: String, val dest: String, val info: String,
    val quiz: QuizFacts? = null,
    val practice: PracticeFacts? = null,
)

@Serializable
data class Statement(
    val id: String,
    val skill: String,
    val term: String,
    val title: String,
    val role: String,
    val review: String,
    val help: String,
    val by: String,
    val at: Long,
    val updated: Long,
) {
    fun validate() {
        require(Regex("[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}").matches(id))
        require(at in 0..8640000000000000 && updated in 0..8640000000000000)
        require(listOf(title, skill, term).all { it.isNotBlank() && it.length <= 140 })
        require(
            role.isNotBlank() &&
                role.length <= 800 &&
                review.length <= 800 &&
                by.length <= 140 &&
                help in Portfolio.levels,
        )
    }
}

@Serializable
data class Artifact(
    val report: Statement,
    val ref: Pointer? = null,
    val imported: Boolean = false,
    val revoked: Boolean = false,
    val retained: Boolean = false,
) {
    val id
        get() = report.id

    fun inspect(links: List<OriginLink>): ReviewState {
        if (revoked) return ReviewState("已撤回展示")
        if (imported) return ReviewState("导入记录 · 请重核本人贡献与原件")
        val link = links.find { it.ref.kind == ref?.kind && it.ref.id == ref.id }
        if (ref != null && link == null) return ReviewState("原件已移除、受限或状态改变")
        if (link != null && link.ref.version != ref?.version) return ReviewState("原件已更新 · 请重新核对")
        if (link == null && !retained) return ReviewState("缺少原件 · 待补证")
        if (link?.practice?.aided == true && report.help == "独立完成")
            return ReviewState("练习有提示记录 · 请核对参与方式", false, link)
        if ((link?.quiz?.uncertain ?: 0) > 0 && report.help == "独立完成")
            return ReviewState("作答时查阅过讲义 · 与答卷的关联待确认", false, link)
        if ((link?.quiz?.helped ?: 0) > 0 && report.help == "独立完成")
            return ReviewState("答卷有帮助或重做记录 · 请核对参与方式", false, link)
        if (report.help == "仅观摩") return ReviewState("仅观摩 · 需要实际尝试", false, link)
        return ReviewState(
            (if (link == null) "线下自述" else "本机有记录") + " · " + report.help +
                if (link?.practice != null) " · 仅自评" else "",
            true,
            link,
        )
    }
}

data class ReviewState(val message: String, val ok: Boolean = false, val link: OriginLink? = null)

@Serializable
data class Warmup(
    val id: String,
    val unit: String,
    val day: String,
    val title: String,
    val reply: String = "",
    val score: String = "",
    val updated: Long = now(),
) {
    val key
        get() = id + "/" + day + "/" + unit
}

@Serializable
data class Growth(
    val routes: List<LearningRoute> = emptyList(),
    val works: List<Artifact> = emptyList(),
    val previews: List<Warmup> = emptyList(),
    val removed: List<String> = emptyList(),
) {
    fun credit(x: LearningRoute, links: List<OriginLink>) =
        x.steps
            .mapIndexedNotNull { i, step ->
                val w = works.find { it.id == step.proof } ?: return@mapIndexedNotNull null
                val status = w.inspect(links)
                if (status.ok && proofGap(x, step, w, status.link).isEmpty()) i else null
            }
            .toSet()

    fun put(x: LearningRoute): Growth {
        require(x.id !in removed)
        return copy(routes = listOf(x) + routes.filterNot { it.id == x.id })
    }

    fun adjust(id: String, fn: (LearningRoute) -> LearningRoute): Growth {
        val x = routes.first { it.id == id }
        return put(fn(x))
    }

    fun put(x: Artifact): Growth {
        x.report.validate()
        require(x.id !in removed)
        return copy(works = listOf(x) + works.filterNot { it.id == x.id })
    }

    fun put(x: Warmup) = copy(previews = listOf(x) + previews.filterNot { it.key == x.key })

    fun remove(id: String) =
        copy(
            works = works.filterNot { it.id == id },
            routes = routes.filterNot { it.id == id },
            removed = (removed + id).distinct(),
        )
}

@Serializable
data class FolioFile(val format: String, val works: List<Statement>) {
    init {
        require(format == "shiwen-growth-v1" && works.size in 1..200)
        works.forEach { it.validate() }
    }

    fun text(resume: Boolean): String {
        val heading = if (resume) "个人实践节选 · 自述" else "我的学习经历 · 本人选录"
        return heading +
            "\n\n" +
            works.joinToString("\n\n") { w ->
                w.term +
                    "　" +
                    w.title +
                    "\n能力　" +
                    w.skill +
                    "\n参与方式　" +
                    w.help +
                    "\n贡献　" +
                    w.role +
                    (if (resume) "" else "\n署名　" + w.by.ifEmpty { "本人" } + "\n复盘　" + w.review)
            }
    }

    fun json() = Json.encodeToString(this)

    fun merge(g: Growth): MergePortfolio {
        val skip = (g.removed + g.routes.map { it.id }).map { it.lowercase() }.toSet()
        val known = g.works.associateBy { it.id.lowercase() }.toMutableMap()
        var conflicts = 0
        val incoming = mutableListOf<Artifact>()
        works.forEach { raw ->
            val w = raw.copy(id = raw.id.lowercase())
            val old = known[w.id]
            if (old != null) {
                if (old.report.copy(id = w.id) != w) conflicts++
            } else if (w.id !in skip) {
                val next = Artifact(w, imported = true)
                known[w.id] = next
                incoming += next
            }
        }
        require(g.works.size + incoming.size <= 1200)
        return MergePortfolio(
            g.copy(works = incoming + g.works),
            incoming.size,
            works.size - incoming.size - conflicts,
            conflicts,
        )
    }
}

data class MergePortfolio(val next: Growth, val added: Int, val duplicates: Int, val conflicts: Int)

class Paths(private val book: Handbook, private val data: List<PathPattern>) {
    val patterns =
        data +
            book.subjects.map { b ->
                PathPattern(
                    b.id,
                    b.name,
                    "独立完成" + b.name + "逐章复习",
                    b.keywords,
                    "按拾问现有提纲设计的巩固路线。跳过已会章节，交卷后选择实际答卷。请按本班范围补充遗漏。",
                    b.chapters.map { c ->
                        LearningStep(c.topic, c.questions[2].prompt, c.questions[2].why, c.id, 25)
                    },
                )
            }

    fun suggest(input: String): PathPattern {
        val value = Agenda.key(input)
        val score =
            patterns
                .map { x ->
                    val weight =
                        (x.match.split(Regex("""[\s、，,/]+""")) + x.name)
                            .map { Agenda.key(it) }
                            .filter { it.isNotBlank() && it in value }
                            .sumOf { it.length }
                    x to weight
                }
                .maxBy { it.second }
        return if (score.second > 0) score.first else data.first { it.id == "study" }
    }

    fun create(
        topic: String,
        goal: String,
        term: String,
        base: String,
        tools: String,
        start: String,
        end: String,
        daily: Int,
        custom: String = "",
    ): LearningRoute {
        val shape = patterns.find { it.id == topic }
        val steps =
            shape?.stages
                ?: custom
                    .lines()
                    .filter { it.isNotBlank() }
                    .map { line ->
                        val cells = line.split("|", "｜").map { it.trim() }
                        require(cells.size == 4)
                        LearningStep(cells[0], cells[1], cells[2], "", cells[3].toInt())
                    }
        val r =
            LearningRoute(
                goal,
                topic,
                term,
                base,
                tools,
                start,
                end,
                daily,
                steps,
                shape?.advice ?: "按自己的任务和标准安排。每步留存个人贡献。",
            )
        return r.plan(emptySet(), start, end, daily, false).route
    }

    fun warmupQuestion(base:ReviewChapter, records: List<Booklet>):ReviewItem {
        val missed = book.parent(base.id)?.let { book.wrong(records,it.id) }.orEmpty()
        return base.questions.firstOrNull { it.id in missed } ?: base.questions.first()
    }

    fun preview(unit: String, records: List<Booklet>): Pair<ReviewChapter, String>? {
        val subject = book.parent(unit) ?: return null
        val prior = subject.chapters.takeWhile { it.id != unit }
        val missed = book.wrong(records, subject.id).map { it.substringBefore('-') }.toSet()
        val weak = prior.lastOrNull { it.id in missed } ?: book.chapters[unit]?.takeIf { it.id in missed }
        return when {
            weak != null -> weak to "此前答卷有待重练题"
            prior.isNotEmpty() -> prior.last() to "目录前一章，供你自查"
            else -> book.chapters.getValue(unit) to "先查本章起点"
        }
    }
}

object Portfolio {
    val levels = listOf("独立完成", "同伴协作", "借助 AI", "有提示", "仅观摩")

    fun term(d: LocalDate = LocalDate.now()) =
        (if (d.monthValue < 2) d.year - 1 else d.year).toString() +
            if (d.monthValue in 2..7) " 春季" else " 秋季"

    fun sources(s: Shelf) = buildList {
        addAll(s.workbook.courseProofs())
        val allowed = s.usableSources()
        for (e in s.real) if (e.id in allowed)
            add(
                OriginLink(
                    Pointer(
                        "资料",
                        e.id,
                        e.version.toString() + "." + e.edits.size + "." + e.privacyEpoch,
                    ),
                    e.question,
                    e.id,
                    e.course + " · 本人整理",
                ),
            )
        for (x in s.labs) if (x.experiment?.parent?.localOnly != true) add(
            OriginLink(Pointer("实验", x.id, x.updated.toString()), x.name, x.id, "推演与操作记录"),
        )
        for (p in s.booklets) if (p.done) {
            val exact = p.rows.count { !it.help && it.self == "" && it.result == DeskMark.PASS }
            add(
                OriginLink(
                    Pointer("答卷", p.id, p.updated.toString()),
                    p.name,
                    p.id,
                    "未查讲义且数值相符 $exact / " + p.rows.size + "，不含自评分",
                    QuizFacts(
                        p.rows.size,
                        exact,
                        p.rows.count { it.help && it.result != DeskMark.SKIP },
                        p.rows.count { it.self != "" || it.result == DeskMark.CHECK },
                        p.rows.count { it.result == DeskMark.RETRY },
                        p.rows.count { it.result == DeskMark.SKIP },
                    ),
                ),
            )
        }
        for (x in s.projects) {
            for (part in x.researchLinks(s)) add(part.link)
            val pins =
                x.documents + x.highlights + x.preview + listOfNotNull(x.origin, x.draft.ref) +
                    x.rounds.mapNotNull { it.ref }
            if (!x.archived && !x.needsCheck && pins.all { it.lookup(s) != null }) {
                val voice = x.voiceProject(s)
                val practice = if (voice) x.practiceFacts(s) else null
                if (voice && practice == null) continue
                add(
                    OriginLink(
                        Pointer("项目", x.id, x.updated.toString()),
                        x.goal.ifBlank { x.topic.ifBlank { "学习项目" } },
                        x.id,
                        practice?.summary() ?: "项目记录 · 请区分本人和共同贡献",
                        practice = practice,
                    ),
                )
            }
        }
        for (a in s.films) for (c in a.comparisons) if (s.films.any { it.id == c.other })
            add(
                OriginLink(
                    Pointer("练习对照", c.id, c.at.toString()),
                    c.subject,
                    a.id,
                    if (c.comparable) "本人观察 · 条件可比" else "条件不同 · 尚需补测",
                ),
            )
        for (t in s.term.tasks) if (t.done != 0L && !t.closed)
            add(
                OriginLink(
                    Pointer("日程", t.id, t.updated.toString()),
                    t.title,
                    t.id,
                    t.course + " · 手动标记完成",
                ),
            )
    }

    fun export(rows: List<Artifact>, refs: List<OriginLink>): FolioFile {
        require(rows.all { it.inspect(refs).ok })
        return FolioFile("shiwen-growth-v1", rows.map { it.report })
    }

    fun read(raw: String): FolioFile = Json.decodeFromString(raw)
}
