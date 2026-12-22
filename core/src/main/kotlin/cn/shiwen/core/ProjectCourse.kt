package cn.shiwen.core

import java.time.LocalDate
import kotlin.math.*
import kotlinx.serialization.Serializable

data class ProjectLesson(
    val title: String,
    val minutes: Int,
    val brief: String,
    val read: String,
    val demo: String,
)

@Serializable
enum class ProjectKind(val title: String, val goal: String) {
    Ledger("Python 费用月报", "会计零基础，每天一小时学 Python 做月报"),
    Portrait("手机人像组照", "每天四十分钟，用手机学人像摄影");

    val lessons
        get() = if (this == Ledger) ledgerCourse else portraitCourse
}

private val ledgerCourse =
    listOf(
        ProjectLesson(
            "读表算一类费用",
            30,
            "认出文本金额，先估算一类费用，再写筛选条件核算。",
            "《从原表到整数分》",
            "表格读入的往往是文本。Python 中 \"12\" + \"30\" 得到 \"1230\"。先转成 1200 分与 3000 分，再相加得到 42.00 元。不要把字符串拼接当求和。",
        ),
        ProjectLesson(
            "月末查漏与对账",
            55,
            "合并多个月份的记录，按月和类别汇总。只改一项条件，指出第一处差异。",
            "《一次只改一个条件》",
            "同一张 50 元凭证完整复制两次，另有 8 元退款。照抄正数得 108 元，只去重变成 58 元，再把退款记负才是 42 元。若两笔同额交易确实不同，先补不同凭证号。",
        ),
        ProjectLesson(
            "换表交一份月报",
            60,
            "带上另一张列名不同、含异常的表。重新映射列，交整月分类表并说明口径。",
            "《复算一张月报》",
            "先定义范围，再筛选。下面把四月整月交给 month 判断，原表和结果里的行号一一对应。漏掉的记录究竟是坏行、重复，还是你的代码漏选？",
        ),
    )
private val portraitCourse =
    listOf(
        ProjectLesson(
            "定下主体位置",
            20,
            "先预测主体在哪，再自行拍一张，点按照片标出双眼之间或主体中心。",
            "《用三分线取景》",
            "试着让眼睛靠近上方横线，视线前面留空。居中也可以形成对称。想好为什么这样选，再拍第一张。",
        ),
        ProjectLesson(
            "保持机位，改变光线",
            35,
            "拍第二张，再标记同一位置。核对亮度差和构图位移，说明能否比较。",
            "《窗边侧光实验》",
            "让模特转向窗边，保持距离与焦段，锁定曝光。测的是标记附近像素亮度，背景会干扰。换机位、美颜、遮挡都可能让差值失去解释力。",
        ),
        ProjectLesson(
            "编排两张成组",
            40,
            "复查两张照片的先后顺序和可比条件，给组照命名，写下取舍。",
            "《把观看顺序变成故事》",
            "先放环境再放主体，说明为何这样安排。照片可以有意不同，但新背景下的变化不能归因给光线。请本人确认风格，不为人脸打分。",
        ),
    )

fun projectGoal(s: String): ProjectKind? =
    when {
        Regex("拍照|摄影|人像|拍摄").containsMatchIn(s) -> ProjectKind.Portrait
        Regex("python|编程|财务|月报|报销|账单|会计|费用|记账|csv", RegexOption.IGNORE_CASE).containsMatchIn(s) ->
            ProjectKind.Ledger
        else -> null
    }

@Serializable
data class ProjectPlan(
    val goal: String,
    val minutes: Int,
    val start: String,
    val resource: String = "",
) {
    val summary
        get() = "$start 起 · $minutes 分钟 / 天 · $goal · " + resource.ifBlank { "本机短讲" }
}

@Serializable
data class ProjectTrial(
    val stage: Int,
    val prediction: String,
    val task: ProjectTask,
    val hinted: Boolean,
)

@Serializable
data class SavedLedgerDraft(
    val stage: Int,
    val task: ProjectTask,
    val prediction: String,
    val note: String,
)

@Serializable
data class ProjectSheet(
    val raw: String,
    val sample: Boolean,
    val task: ProjectTask,
    val runs: List<ProjectTrial> = emptyList(),
    val current: Int = -1,
    val drafts: List<SavedLedgerDraft> = emptyList(),
) {
    val grid
        get() = ProjectLedger.parse(raw)

    val trial
        get() = runs.getOrNull(current)

    val result
        get() = trial?.let { ProjectLedger.report(grid, it.task) }

    fun replay(i: Int): ProjectSheet = copy(task = runs[i].task, current = i)

    companion object {
        fun parse(raw: String): ProjectSheet {
            val g = ProjectLedger.parse(raw)
            val task = ProjectLedger.newTask(g)
            val sample =
                listOf(ProjectLedger.sampleSheet, ProjectLedger.secondSheet).any {
                    ProjectLedger.sameRows(g, ProjectLedger.parse(it))
                }
            return ProjectSheet(raw, sample, task)
        }
    }
}

@Serializable data class HandinTable(val raw: String, val task: ProjectTask)

@Serializable
data class PhotoDraft(val stage: Int, val title: String, val note: String, val comparable: Boolean)

@Serializable
data class ProjectHandin(
    val name: String,
    val stage: Int,
    val date: String,
    val evidence: String,
    val note: String,
    val help: String,
    val next: String,
    val resource: String,
    val goal: String,
    val source: HandinTable? = null,
    val previews: List<String> = emptyList(),
) {
    val written
        get() =
            listOf(name, "$date · $help", goal, resource, evidence, "我的依据\n$note", next)
                .joinToString("\n\n")
}

@Serializable
data class ProjectCourse(
    val kind: ProjectKind,
    val plan: ProjectPlan,
    val stage: Int = 0,
    val history: List<String> = emptyList(),
    val skipped: Set<Int> = emptySet(),
    val hints: Set<Int> = emptySet(),
    val work: List<ProjectHandin> = emptyList(),
    val first: ProjectSheet? = null,
    val other: ProjectSheet? = null,
    val a: ProjectFrame? = null,
    val b: ProjectFrame? = null,
    val reverse: Boolean = false,
    val photoDraft: PhotoDraft? = null,
) {
    companion object {
        fun create(kind: ProjectKind, input: String, date: LocalDate): ProjectCourse {
            val goal = input.trim().ifEmpty { kind.goal }
            val count = Regex("""(\d{1,3})\s*(分钟|分|小时)""").find(goal)?.groupValues
            val minutes =
                when {
                    count != null -> count[1].toInt() * (if (count[2] == "小时") 60 else 1)
                    "八分钟" in goal -> 8
                    "一小时" in goal || "一个小时" in goal -> 60
                    "半小时" in goal || "半个小时" in goal || "三十分钟" in goal -> 30
                    "四十分钟" in goal -> 40
                    kind == ProjectKind.Ledger -> 60
                    else -> 40
                }
            return ProjectCourse(kind, ProjectPlan(goal, minutes.coerceIn(1, 360), date.toString()))
        }
    }

    val sheet
        get() = if (stage == 2) other else first

    val lesson
        get() = kind.lessons[stage]

    fun withSheet(s: ProjectSheet) = if (stage == 2) copy(other = s) else copy(first = s)

    fun hint() = copy(hints = hints + stage)

    fun move(index: Int, skip: Boolean = false) =
        copy(stage = index % 3, skipped = if (skip) skipped + stage else skipped - index)

    fun schedule(p: ProjectPlan = plan): List<String> {
        require(p.goal.isNotBlank() && (projectGoal(p.goal) ?: kind) == kind) {
            "请填写这条路线的目标。切换主题可从课程首页另开一条，旧作品保留。"
        }
        require(
            p.start == ProjectLedger.cleanDate(p.start) && p.start in "2000-01-01".."2100-12-31",
        ) {
            "请给出有效日期 YYYY-MM-DD。"
        }
        require(p.minutes in 1..360) { "每天 1 至 360 分钟，填整数。" }
        var sum = 0
        return kind.lessons.mapIndexed { i, l ->
            when {
                work.any { it.stage == i } -> "已交"
                i in skipped -> "跳过"
                else -> {
                    sum += l.minutes
                    LocalDate.parse(p.start).plusDays((sum - 1L) / p.minutes).toString()
                }
            }
        }
    }

    val ledgerDraft
        get() = sheet?.drafts?.firstOrNull { it.stage == stage }

    fun keepDraft(draft: SavedLedgerDraft? = null): ProjectCourse {
        val current = requireNotNull(sheet) { "先导入脱敏表。" }
        require(draft == null || draft.stage == stage)
        return withSheet(
            current.copy(
                drafts = current.drafts.filterNot { it.stage == stage } + listOfNotNull(draft),
            ),
        )
    }

    fun run(t: ProjectTask, prediction: String): ProjectCourse {
        val s = requireNotNull(sheet) { "先导入脱敏表。" }
        require(ProjectLedger.readMoney(prediction) != null) { "先预测合计金额，单位元。可写负数，最多两位小数。" }
        ProjectLedger.report(s.grid, t)
        val trial = ProjectTrial(stage, prediction, t, stage in hints)
        return withSheet(s.copy(task = t, runs = s.runs + trial, current = s.runs.size)).keepDraft()
    }

    fun hand(
        name: String,
        evidence: String,
        note: String,
        help: String,
        next: String,
        date: LocalDate,
        mini: Boolean = false,
        source: HandinTable? = null,
        previews: List<String> = emptyList(),
    ): ProjectCourse {
        require(note.isNotBlank()) { "写一句依据或取舍，留给复看时的自己。" }
        val entry =
            ProjectHandin(
                name,
                if (mini) -1 else stage,
                date.toString(),
                evidence,
                note,
                help,
                next,
                plan.resource.ifBlank { lesson.read },
                plan.goal,
                source,
                previews,
            )
        return copy(work = listOf(entry) + work, skipped = if (mini) skipped else skipped - stage)
    }

    fun ledgerWork(note: String, date: LocalDate): ProjectCourse {
        val s = sheet
        val trial = s?.trial
        require(s != null && trial != null && trial.stage == stage) { "请先在本节课中写条件、预测并运行。" }
        ledgerDraft?.let {
            require(it.prediction.isBlank() && it.task == trial.task) { "草稿条件或预测有变动，请重新运行。" }
        }
        val t = trial.task
        val g = s.grid
        val r = ProjectLedger.report(g, t)
        ProjectLedger.checkAssignment(g, t, r, stage, first?.grid)
        val previous = s.runs.getOrNull(s.current - 1)
        val changed =
            if (previous?.stage == stage) ProjectLedger.oneChange(previous.task, t) else ""
        if (stage == 1)
            require(changed.isNotEmpty()) { "请在本节连续跑两次。保持列和核对月份，只改筛选、去重或退款中的一项，最后按整月口径核对。" }
        val helped = trial.hinted || stage in hints
        val mismatch = ProjectLedger.readMoney(trial.prediction) != r.total
        val steps = s.runs.count { it.stage == stage }
        val help =
            listOf(
                    if (s.sample) "内置练习表" else "自带材料",
                    if (helped) "看过提示" else "未看提示",
                    if (steps == 1) "首次核算" else "重算 $steps 次",
                    if (mismatch) "预测有偏差" else "预测相符",
                )
                .joinToString(" · ")
        val next =
            when {
                mismatch -> "先回看首条异常与筛选行，再核对预测。"
                helped -> "下次独立重写筛选条件。"
                stage == 2 -> "尝试另一个月份，复核异常凭证。"
                else -> "可以进入下一节。"
            }
        val evidence = buildString {
            appendLine(t.expression.ifBlank { "True" })
            if (stage > 0) appendLine("核对月份 " + t.target)
            if (changed.isNotBlank() && previous != null)
                appendLine(
                    "只改了" +
                        changed +
                        " · " +
                        ProjectLedger.contrast(ProjectLedger.report(g, previous.task), r),
                )
            appendLine(
                "计入原表第 " +
                    r.proof.filter { it.selected }.joinToString("、") { it.source.line.toString() } +
                    " 行",
            )
            appendLine(
                "预测 " +
                    trial.prediction +
                    " 元 · " +
                    r.chosen +
                    "/" +
                    r.proof.size +
                    " 条 · 合计 " +
                    ProjectLedger.money(r.total) +
                    " 元",
            )
            r.parts.forEach {
                appendLine(
                    it.month +
                        " " +
                        it.category +
                        " × " +
                        it.count +
                        " = " +
                        ProjectLedger.money(it.cents) +
                        " 元",
                )
            }
            appendLine("列对应 " + t.columns.list.joinToString(" / ") { it.ifEmpty { "—" } })
            appendLine(
                (if (t.merge) "去重" else "保留重复") + " · " + (if (t.reimburse) "退款记负" else "沿用原符号"),
            )
            r.proof
                .filter { !it.selected && it.why != "条件不符" }
                .forEach { appendLine("第 " + it.source.line + " 行 · " + it.why) }
        }
        return keepDraft()
            .hand(
                lesson.title,
                evidence.trimEnd(),
                note,
                help,
                next,
                date,
                source = HandinTable(s.raw, t),
            )
    }

    fun photoWork(
        note: String,
        date: LocalDate,
        comparable: Boolean,
        title: String,
    ): ProjectCourse {
        requireNotNull(a) { "请先拍摄并标记第一版。" }
        val data = mutableListOf("A · " + a.light().description)
        if (stage != 0) {
            requireNotNull(b) { "请导入第二版并标记同一位置。" }
            data.add("B · " + b.light().description)
            data.add(a.compare(b, comparable))
        }
        require(stage != 2 || title.isNotBlank()) { "给组照起一个名字。" }
        val next =
            when {
                stage != 0 && !comparable -> "先固定机位并重拍一张。"
                stage == 0 -> "保留第一版，将光源方向作为下次变量。"
                stage == 1 -> "构思两张的观看顺序。"
                else -> "尝试换一个环境独立再拍。"
            }
        val name =
            if (stage == 2) title + " · " + (if (reverse) "B → A" else "A → B") else lesson.title
        val previews =
            (if (stage == 0) listOf(a) else listOfNotNull(a, b))
                .map { it.mini }
                .filter(String::isNotEmpty)
        return copy(photoDraft = null)
            .hand(
                name,
                data.joinToString("\n"),
                note,
                if (stage in hints) "看过提示 · 本人选点" else "独立选点 · 本人自评",
                next,
                date,
                previews = if (stage == 2 && reverse) previews.reversed() else previews,
            )
    }
}

data class ProjectLight(val subject: Int, val whole: Int, val description: String)

@Serializable
data class ProjectFrame(
    val jpeg: String,
    val luma: List<Int>,
    val x: Int = -1,
    val y: Int = -1,
    val mini: String = "",
) {
    fun light(): ProjectLight {
        require(x in 0..100 && y in 0..100 && luma.size == 24 * 24) { "请点按照片，标出你要比较的主体位置。" }
        fun center(p: Int) = min(23, p * 24 / 100)
        val cells = luma.filterIndexed { i, _ ->
            abs(i % 24 - center(x)) <= 2 && abs(i / 24 - center(y)) <= 2
        }
        val subject = cells.average().roundToInt()
        val whole = luma.average().roundToInt()
        val nearest = min(abs(y - 100.0 / 3), abs(y - 200.0 / 3)).roundToInt()
        return ProjectLight(
            subject,
            whole,
            "左起 $x% · 顶起 $y% · 离最近横三分线 $nearest% 画高 · 局部 $subject / 全图 $whole",
        )
    }

    fun compare(b: ProjectFrame, comparable: Boolean): String {
        require(jpeg != b.jpeg) { "两版是同一张，请拍摄并导入第二张。" }
        val la = light()
        val lb = b.light()
        if (!comparable) return "不可比 · 光线、机位、曝光或遮挡条件未核实。分别记录，请勿归因。"
        fun signed(n: Int) = (if (n > 0) "+" else "") + n
        return "B 相对 A · 横向 " +
            signed(b.x - x) +
            "% 画宽，纵向 " +
            signed(b.y - y) +
            "% 画高，局部亮度 " +
            signed(lb.subject - la.subject) +
            "。仅反映标记附近像素。"
    }
}
