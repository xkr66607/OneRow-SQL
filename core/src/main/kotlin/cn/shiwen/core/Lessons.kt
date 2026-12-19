package cn.shiwen.core

import kotlin.math.abs

data class Sentence(val code: String, val text: String, val record: Int)

data class Reading(
    val title: String,
    val topic: String,
    val sentences: List<Sentence>,
    val question: String,
    val comparison: String,
    val examples: List<String>,
)

object Lessons {
    val history =
        listOf(
            Reading(
                "临江阅报室",
                "1919 年春，阅报室已经向全城开放了吗？",
                listOf(
                    Sentence("甲1", "《河畔报》转引林先生 3 月 2 日的家书：“码头边的阅报室本周已开门迎客。”", 0),
                    Sentence("甲2", "报社评论：“或能让全城工人读报。”", 2),
                    Sentence("乙1", "《城中旬刊》据同一封林氏家书称，阅报室已经开门。", 0),
                    Sentence("乙2", "该刊记者另访守门人。守门人说：“我在 3 月 4 日放了十二名持工牌的工友进去。”", 1),
                ),
                "选出支持自己判断的原句。两篇报道能提供几条独立线索？有哪些结论仍需查证？",
                "甲1 和乙1 都来自林氏家书，只能算一条来源。乙2 有单独采访，能补充某日有人进入。甲2 是评论，不能证明开放范围。",
                listOf(
                    "我倾向于已经有限开放。甲1 和乙1 只是同一封信，乙2 独立采访记录了 12 名工友入内。两条线索支持实际接待读者，但不能说明所有人都能进。",
                    "我暂不接受“向全城开放”。甲2 是愿望，甲1 和乙1 的家书重复，乙2 只确认持工牌者在某日入内。也许是一次试开，需要查对外告示和连续的入馆记录。",
                ),
            ),
            Reading(
                "北岸渡口",
                "1932 年秋，渡口是否已经恢复日常通航？",
                listOf(
                    Sentence("甲1", "《江声》转述九月初港务处的电报：“北岸渡口具备通船条件。”", 0),
                    Sentence("甲2", "随报刊出的船夫日记影印件记载：“九月五日载客两趟，风起后停航。”", 1),
                    Sentence("乙1", "《水路新闻》引用九月初港务处同一份电报，称渡口已具备通航条件。", 0),
                    Sentence("乙2", "编辑在文末预计，中秋前或能恢复常态。", 2),
                ),
                "请引用具体句子，判断报道中的信息是否相互独立，提出你能支持的结论及其边界。",
                "甲1 和乙1 同出一份电报。甲2 是另一份直接记录，证明一天内发生过渡运。乙2 是预测。现有证据不足以推断连续正常运营。",
                listOf(
                    "甲2 独立于甲1、乙1 共引的电报。我认为至少已试航载客，但不能证明已经每天恢复通航。",
                    "我会暂缓认定恢复日常运营。甲1、乙1 的电报只论条件，甲2 仅说明一天有航次，乙2 只是预测，还要核查航班表和收费记录。",
                ),
            ),
        )
    const val sales = "去年 3 月 120 件，今年 2 月 120 件，今年 3 月 132 件。"
    const val books = "去年 5 月 500 册，今年 4 月 400 册，今年 5 月 460 册。"
    const val erratum = "去年 3 月 100 件，今年 2 月 120 件，今年 3 月 132 件。"
    const val wrongLine = "应以去年 3 月的 100 件作比较，增幅为 32%。"
    const val correctedLine = "环比应以今年 2 月的 120 件作比较，增幅为 10%。"

    private val contexts =
        linkedMapOf(
            "会计明细" to "把账簿中的 8、14、5 元依次加进小计。total 从 0 开始，每次只加当前一行的金额。",
            "跑步训练" to "把三段练习的 8、14、5 分钟累加。total 从 0 开始，每次只加这一段的时长。",
            "图书整理" to "将三个书箱里的 8、14、5 本书逐箱计入总册数。total 从 0 开始，每次只计当前箱。",
        )
    val scenes
        get() = contexts.keys.toList()

    fun sample(kind: Kind, scene: String = scenes.first()): Entry =
        when (kind) {
            Kind.RATIO ->
                Entry(
                    kind = kind,
                    sample = true,
                    course = "统计学基础",
                    question = "10% 算对了吗？",
                    source = sales + "\n本月相对前一月的增幅，叫作环比增长率。同比则比较上年同月。",
                    anchor = Anchor(page = 8, pageCount = 12, selected = "基期选择"),
                    answer = "本月和上月相差 12 件，以上月的 120 件为分母，12 ÷ 120 = 10%。",
                )
            Kind.HISTORY ->
                Entry(
                    kind = kind,
                    sample = true,
                    course = "史料研读",
                    question = "两篇报道，算几份证据？",
                    source = history[0].sentences.joinToString("\n") { it.code + "  " + it.text },
                    answer = history[0].comparison,
                )
            Kind.ANALOGY ->
                Entry(
                    kind = kind,
                    sample = true,
                    course = "跨科学习",
                    question = "用$scene 理解 Python 循环",
                    source =
                        contexts.getValue(scene) +
                            "\n\n" +
                            "total = 0\nfor x in [8, 14, 5]:\n    total += x",
                    answer = "三轮后依次为 8、22、27。total 每次保留前面的累计值。",
                    lastContext = scene,
                )
            else -> error("未提供此示例")
        }

    fun material(e: Entry, v: Int) =
        when (e.kind) {
            Kind.RATIO -> if (v == 0) sales else books
            Kind.HISTORY -> history[v].sentences.joinToString("\n") { it.code + "  " + it.text }
            Kind.ANALOGY ->
                if (v == 0) "total = 0\nfor x in [8, 14, 5]:\n    total += x"
                else "能耗读数是 4、7、3。程序从 1 开始累计。\n\ntotal = 1\nfor x in [4, 7, 3]:\n    total += x"
            else -> ""
        }

    fun prompt(e: Entry, v: Int): String =
        when (e.kind) {
            Kind.RATIO -> if (v == 0) "今年 3 月的销量环比增长了多少？" else "今年 5 月图书馆的借阅量环比增长了多少？"
            Kind.HISTORY -> history[v].topic
            Kind.ANALOGY -> "循环结束后 total 是多少？说说每一步发生了什么。"
            else -> if (v == 1) requireNotNull(e.alternate).prompt else e.question
        }

    fun key(e: Entry, v: Int) =
        if (v == 0) e.answer
        else
            when (e.kind) {
                Kind.RATIO -> "比较今年 4 月与 5 月。增加 60 册，除以 4 月的 400 册，增长率是 15%。"
                Kind.HISTORY -> history[1].comparison
                Kind.ANALOGY -> "初值 1。三轮依次为 5、12、15，最后是 15。"
                else -> e.alternate?.reference.orEmpty()
            }

    fun hint(e: Entry, v: Int) =
        when (e.kind) {
            Kind.RATIO -> "先选比较的两个月，再想“增长”是相对哪一个月而言的。"
            Kind.HISTORY -> "把每个原句连到最初的记录人。不同报纸的消息是否来自同一个人？评论能当作见证吗？"
            Kind.ANALOGY ->
                if (v == 0) e.source.substringBefore("\n") else "不要漏掉循环之前 total 的初值，逐次写下累计结果。"
            else ->
                if (v == 1) e.alternate?.focus.orEmpty()
                else e.hint.ifBlank { "把题目改写成一句自己的话。列出已知条件，再指出最不确定的一步。" }
        }

    fun probe(v: Int) =
        if (v == 0) "如果去年 3 月改成 100 件，刚才的环比会变吗？你比较的是哪两个月？" else "只改去年 5 月的借阅量，环比会变吗？你的分母来自几月？"

    fun discussion(work: Work, v: Int): List<String> {
        val chosen = history[v].sentences.filter { it.code in work.lines }
        return buildList {
            if (chosen.none { it.code.startsWith("甲") } || chosen.none { it.code.startsWith("乙") })
                add("尚未同时定位甲乙两篇的具体句子。")
            if (chosen.count { it.record == 0 } >= 2) add("选中了两处同源转述。请核对是否把转载计成了两份证据。")
            if (chosen.none { it.record == 1 }) add("还有一处独立记录。它会改变你对结论强度的判断吗？")
            if (chosen.any { it.record == 2 }) add("引用了意见或预测，要说明它和事实记录的差别。")
            if (work.link.isBlank()) add("请说明哪些句子有共同来源，哪些可独立核实。")
            if (work.limit.isBlank()) add("请补充不能确定的事，或指出还缺哪种证据。")
            if (work.response.isBlank()) add("可以保留判断，并写清暂时无法下结论的原因。")
            if (isEmpty()) add("已提交原句、判断和边界。请再检查主张是否超出原句。")
        }
    }
}

object Grader {
    private fun clean(t: String) =
        t.trim()
            .lowercase()
            .replace(Regex("\\s+"), "")
            .replace('％', '%')
            .replace('．', '.')
            .replace('，', ',')
            .removeSuffix("。")

    private fun number(raw: String): Double? {
        val t =
            clean(raw)
                .substringAfterLast('=')
                .substringAfterLast('＝')
                .removePrefix("增长率")
                .removePrefix("是")
                .removePrefix("增长")
                .removePrefix("为")
        return t.removeSuffix("%").toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    fun base(reason: String, v: Int): Reason {
        val month = if (v == 0) "(?:2|二|两)" else "(?:4|四)"
        val same = if (v == 0) "(?:3|三)" else "(?:5|五)"
        val previous = "(?:上个?月|前一?个?月|(?:今年)?(?<!\\d)$month(?:月|、))"
        val year = "(?:(?:去年|上年)(?:${same}月|同期|同月)?|同期|同比)"
        val negative = "(?:而?不是|不应该?|不需要|不用|不能|无需|并非|非|不看|不选|不与|不和)(?:再|用|选|拿|看|以|取|比较|考虑)*"
        val t =
            clean(reason)
                .replace(Regex("(与|跟|和)?$year(?:数据|的数值)?(?:无关|没关系|不影响环比)"), "")
                .replace(Regex("$negative(?:$year|$previous)"), "")
                .replace(Regex("(?:同比才|同比是|只有同比)(?:是|要|看|用|比较|取|才|与)*$year"), "")
        val denom =
            Regex("(?:除以|/|÷|分母(?:为|是|用|取)?)(\\d{3,})(?!\\d)")
                .findAll(t)
                .map { it.groupValues[1] }
                .toList()
        val expected = if (v == 0) "120" else "400"
        val wrong =
            Regex("$year|变成32|变为32|(?<!\\d)32%").containsMatchIn(t) || (v == 1 && "500" in denom)
        val right =
            Regex("$previous|今年$month(?!\\d)|(?:分母|以)$month(?!\\d)").containsMatchIn(t) ||
                (v == 1 && expected in denom)
        return when {
            denom.any { it != expected && !(v == 1 && it == "500") } -> Reason.MISSING
            Regex("(?:分母(?:为|是|用|取)?(?:今年)?${same}月|(?:今年)?${same}月(?:作|当|为)分母)")
                .containsMatchIn(t) -> Reason.MISSING
            right && wrong -> Reason.MISSING
            wrong -> Reason.WRONG
            right -> Reason.CLEAR
            else -> Reason.MISSING
        }
    }

    fun ratio(work: Work, v: Int): Grade {
        val n =
            number(work.response)
                ?: return Grade(Result.UNKNOWN, detail = "请在结果栏填写数字或百分数，推导可写在理由里。")
        val target = if (v == 0) 10.0 else 15.0
        val ok =
            abs(n - target) < 1e-7 || ('%' !in clean(work.response) && abs(n - target / 100) < 1e-7)
        val basis = base(work.reasoning, v)
        if (!ok)
            return Grade(
                Result.BAD,
                basis,
                if (basis == Reason.CLEAR) "比较对象已经选对。再检查差值、除数和百分数换算。"
                else "先指出分母来自哪一月，再算增长量相对它的比例。",
            )
        return when (basis) {
            Reason.CLEAR -> Grade(Result.OK, basis, "结果正确。你指出了相邻月份，无需追加追问。")
            Reason.WRONG -> Grade(Result.OK, basis, "数字碰巧对上了。你使用的是去年同月，属于同比。请回到原句找出上月的数。")
            else ->
                Grade(
                    Result.OK,
                    Reason.MISSING,
                    if (v == 0) "结果正确，比较依据未确认。两个 120 恰好相同，还分不清用的是上月还是去年同月。"
                    else "结果正确，比较依据未确认。还需要区分用的是上月还是去年同月。",
                    Probe.OFFER,
                )
        }
    }

    fun evaluate(e: Entry, work: Work, v: Int): Grade =
        if (v == 1 && !e.isDemo) {
            Grade(Result.OPEN, detail = "对照新条件和参考思路，说明哪一步发生了变化。换题仅供自评，原题的答案不会套用到这里。")
        } else
            when (e.kind) {
                Kind.RATIO -> ratio(work, v)
                Kind.CLOZE -> exact(e.answer, work.response)
                Kind.ANALOGY -> exact(if (v == 0) "27" else "15", clean(work.response))
                Kind.HISTORY ->
                    Grade(Result.OPEN, detail = Lessons.discussion(work, v).joinToString("\n"))
                else ->
                    Grade(
                        Result.OPEN,
                        detail =
                            if (e.answer.isBlank()) "暂无标准答案。请结合原文自评，或保留为待核实。"
                            else "对照原始依据自评。自评和规则判分会分开保留。",
                    )
            }

    fun exact(key: String, response: String): Grade =
        when {
            key.isBlank() -> Grade(Result.UNKNOWN, detail = "没有可用的参考答案。")
            // Spaces and case can carry meaning in a quoted term (e.g. mW versus MW).
            key.trim() == response.trim() -> Grade(Result.OK, detail = "与保存的参考答案一致。")
            else -> Grade(Result.BAD, detail = "与保存的文字不一致。若只是表达方式不同，可以标记待核实。")
        }

    fun follow(a: Attempt, reply: String?): Attempt {
        if (a.latest.probe != Probe.OFFER) return a
        if (reply == null)
            return a.copy(
                amended = a.latest.copy(probe = Probe.SKIP, detail = "结果正确，比较依据未确认。你跳过了追问。"),
            )
        require(reply.isNotBlank())
        val t = clean(reply)
        val r =
            when {
                Regex("^(?:会)?(?:变成|变为)?32%?$").matches(t) -> Reason.WRONG
                Regex("不变|不会|没(有)?变|无变化|不受影响|仍(是|为|然)|还是|不发生变化").containsMatchIn(t) ->
                    base(t.replace(Regex("不(?:会)?变[成为]32%?"), ""), a.variant)
                Regex("变成32|变为32").containsMatchIn(t) -> Reason.WRONG
                base(t, a.variant) == Reason.WRONG -> Reason.WRONG
                else -> Reason.MISSING
            }
        val why =
            when (r) {
                Reason.CLEAR -> "解释与环比一致。你找到了相邻月份。"
                Reason.WRONG -> "再看一下分母来自哪一月。改变去年同月只会影响同比，不会改变环比。"
                else -> "已保存你的解释，现有信息还不足以确认比较依据。"
            }
        return a.copy(
            follow = reply,
            amended = a.latest.copy(reason = r, detail = why, probe = Probe.REPLIED),
        )
    }
}
