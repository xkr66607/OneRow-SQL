package cn.shiwen.core

import java.text.Normalizer
import kotlin.random.Random

/** The same hand-written exercise families as server/learning/step.mjs. No model dependency. */
object LocalPractice {
    private val hints =
        mapOf(
            "loop" to
                listOf(
                    "把下标和累计值分两列",
                    "先只走第一轮。循环变量指向哪个元素，更新前累计量是多少？",
                    "每一轮写下下标、读到的元素、更新前和更新后的值，再移动下标。",
                    "这里的 += 表示用原有数值加上读到的元素，再保存新值。初值也参与计算。下标从循环指定的起点走到上界之前，仍要核对每次访问是否在数组范围内。",
                ),
            "integral" to
                listOf(
                    "先分清两种面积",
                    "先找横轴的位置。给下方的那一块记数时，几何面积和定积分分别该用什么符号？",
                    "沿横轴从左到右，每块先写两个量，一列保留符号，一列只看大小。",
                    "求定积分时下方取负，上方取正。求几何总面积时两块都按大小相加。",
                ),
            "travel" to
                listOf(
                    "区分位移和路程",
                    "先画一条数轴。你记下的是终点相对起点的位置，还是每一段走了多远？",
                    "先标出起点和正方向。终点在哪一侧？若还不知道，单凭步数能判断吗？",
                    "沿一维直线，位移是终点坐标减起点坐标。路程要把每段走过的长度相加。",
                ),
            "share" to
                listOf(
                    "先核对分母",
                    "你比较的是人数还是占比？两次可以参加的总人数相同吗？",
                    "把每次的参与人数和总人数写成分数。缺少分母时先说明还缺什么。",
                    "人数变化看人数之差，占比变化看两个百分数相差多少个百分点。分母变大时，人数增加而占比下降也可能成立。",
                ),
        )

    private val firstSteps =
        listOf(
            Triple(
                "loop",
                Regex("""覆盖|替换|赋值|重置|只剩|只保留|清空|清零|丢掉|丢了|舍弃|初始值|旧值"""),
                "把第一次更新前的值换成另一个数。读到的元素不变，这次更新的结果会跟着变吗？",
            ),
            Triple(
                "loop",
                Regex("""下标|索引|越界|第[一1](?:个|项|次|周|天|件)|[1一]\s*开始"""),
                "先别按第几项来猜下标。第一次进入循环体时，方括号里的变量取值由哪一步决定？",
            ),
            Triple(
                "integral",
                Regex(
                    "绝对值|绝对号|取正|去掉负号|变成正|变为正|变成了正|负变正|abs\\s*\\(|[|｜][^|｜\\n]{1,40}[|｜]",
                    RegexOption.IGNORE_CASE,
                ),
                "你是在积分前还是积分后取绝对值？先看横轴下方的部分，这两种做法保留的符号一样吗？",
            ),
            Triple(
                "integral",
                Regex("奇函数|对称|抵消|相消|正负相抵", RegexOption.IGNORE_CASE),
                "先看两块能否抵消。把下方那块绕横轴翻到上面，几何大小和带符号的值分别会怎么变？",
            ),
            Triple(
                "integral",
                Regex("相加|加起来|加在一起|求和|直接加|加法|加到一起|合计", RegexOption.IGNORE_CASE),
                "把图沿横轴分成两块。你相加时，给下方的那一块留了哪个符号？",
            ),
            Triple(
                "travel",
                Regex("来回|返回|折返|往返|反向|转向|掉头|调头|回到|原路|返程", RegexOption.IGNORE_CASE),
                "在往返的例子里，把去的方向设成正方向，回来那段在算位移和算路程时各用什么符号？",
            ),
            Triple(
                "share",
                Regex("总数|基数|分母|总人数|总量|两组人数|全班人数", RegexOption.IGNORE_CASE),
                "先核对统计范围。分别写出两次计算的分母，再看它们统计的是同一类人吗？",
            ),
        )

    private fun steps(family: String, attempt: String): List<String> {
        val standard = hints.getValue(family)
        val first =
            firstSteps.firstOrNull { it.first == family && it.second.containsMatchIn(attempt) }
                ?: return standard
        return standard.mapIndexed { index, step -> if (index == 1) first.third else step }
    }

    data class Focus(val family: String, val steps: List<String>, val quotes: List<Passage>) {
        fun example(basic: Approach) =
            when (family) {
                "loop" ->
                    basic.copy(
                        unit = "rpy3",
                        contrast = "同一张清单，如果从中间的一行开始读，前面的项目不会自动计入。",
                        next = "只改循环的起点，第一轮读到的元素和最后累计值分别受什么影响？",
                        analogy = "像登记入库单，行号帮你找到这次的数量，账面余额记录上一轮的结果。类比只适用于每次逐项相加的程序。",
                        criteria = listOf("下标,索引,行号,起点", "初值,旧值,原值,上一次", "累计,累加,逐项,更新"),
                    )
                "integral" ->
                    basic.copy(
                        unit = "rcal7",
                        contrast = "若曲线始终在横轴下方，定积分为负，围出的几何面积仍为正。",
                        next = "如果左右两段的几何面积不相等，哪一段用负号？为什么？",
                        analogy = "把横轴上下两块想成账本的收入和支出。算净变化保留收支方向，算交易总量看每笔大小。",
                        criteria = listOf("横轴,上方,下方,正负", "符号,负号,取负,抵消", "面积,大小,绝对值"),
                    )
                "travel" ->
                    basic.copy(
                        unit = "rphy1",
                        contrast = "沿同一直线去图书馆又返回，位移为零，走过的路程却大于零。",
                        next = "改变折返点但保持起点和终点，哪一个量跟着改变？",
                        analogy = "看地图上的起终点能确定一维位移，看计步轨迹才能累计路程。",
                        criteria = listOf("方向,左右,取负,正负", "起点,终点,位置", "路程,长度,相加"),
                    )
                "share" ->
                    basic.copy(
                        unit = "rsoc2",
                        contrast = "一组有 20 人中的 10 人参加，另一组有 50 人中的 15 人参加。人数更多的那组占比更低。",
                        next = "要复核两次占比，除了参与人数你还需要查什么？",
                        analogy = "投票时要同时看票数和投票总数。两个百分数相减时，差额用百分点表示。",
                        criteria = listOf("分母,总人数,基数", "人数,数量", "占比,参与率,比例,百分点"),
                    )
                else -> basic
            }
    }

    // Recognise the loop pattern only. Never execute user code.
    private val cLoop =
        Regex(
            """\bfor\s*\(\s*(?:int\s+)?([a-zA-Z_]\w{0,31})\s*=\s*(\d{1,3})\s*;\s*\1\s*<\s*(\d{1,3})\s*;\s*(?:\+\+\s*\1|\1\s*\+\+)\s*\)\s*\{?\s*[a-zA-Z_]\w{0,31}\s*\+=\s*[a-zA-Z_]\w{0,31}\s*\[\s*\1\s*\]\s*;""",
        )
    private val pythonLoop =
        Regex(
            """\bfor\s+([a-zA-Z_]\w{0,31})\s+in\s+range\s*\(\s*(?:(\d{1,3})\s*,\s*)?(\d{1,3})\s*\)\s*:\s*[a-zA-Z_]\w{0,31}\s*\+=\s*[a-zA-Z_]\w{0,31}\s*\[\s*\1\s*\](?!\s*[-+*/%.\[])""",
        )
    private val loopQuery =
        Regex(
            """程序|循环|跟踪|数组|下标|索引|越界|旧值|赋值|覆盖|替换|累加|清空|重置|只保留|清零|for\s*[( ]|\+=|range\s*\(""",
            RegexOption.IGNORE_CASE,
        )

    private fun indexedLoop(source: String): Boolean {
        val m = cLoop.find(source) ?: pythonLoop.find(source) ?: return false
        return (m.groupValues[2].toIntOrNull() ?: 0) <
            (m.groupValues[3].toIntOrNull() ?: return false)
    }

    private fun detect(source: String, q: String): String? {
        val e = Normalizer.normalize(source, Normalizer.Form.NFKC)
        fun evidence(pattern: String) = Regex(pattern).containsMatchIn(e)
        fun prompt(pattern: String) = Regex(pattern).containsMatchIn(q)
        return when {
            loopQuery.containsMatchIn(q) && indexedLoop(e) -> "loop"
            evidence("位移|速度积分|路程|运动方向") &&
                prompt("位移|来回|折返|路程|速度|变向") &&
                evidence("积分|方向|变向|折返|往返") -> "travel"
            evidence("(?<!不)定积分|有向面积|∫") &&
                evidence("面积|横轴|正负|带方向|上下方") &&
                prompt("面积|定积分|三角形|横轴|正负") -> "integral"
            evidence("""(?:参与|参加|出勤|到课|报名|到场|合格|通过|入选)(?:人数|者|了)|\d+\s*人""") &&
                evidence("(?:参与|参加|到课|出勤|到场|合格|通过|入选)率|占比|百分比") &&
                prompt("人数|总数|分母|比例|率|占比|矛盾|冲突|增长") -> "share"
            else -> null
        }
    }

    fun match(e: Entry, s: Guidance, lines: List<Passage> = Tutor.lines(e)): Focus? {
        if (!s.current(e) || s.question.isBlank() || e.waitingForCheck) return null
        val refs = if (s.checked) listOfNotNull(lines.getOrNull(s.segment)) else lines.take(2)
        if (EvidenceGap.missingAmount(Request(s.question, "diagnose", refs, s.tried))) return null
        val family =
            detect(refs.joinToString(" ") { it.text }, s.question + " " + s.tried) ?: return null
        return Focus(family, steps(family, s.tried), refs)
    }

    fun create(e: Entry, s: Guidance, random: Random = Random.Default): Entry {
        require(
            !e.protected &&
                s.step > 0 &&
                s.tried.isNotBlank() &&
                s in e.guidance &&
                e.chat.none { it.probe?.guide == s.id },
        )
        val focus = requireNotNull(match(e, s))
        val calc =
            if (focus.family == "loop")
                Calculation("loop", random.nextInt(1, 5), random.nextInt(2, 37))
            else if (focus.family == "share") {
                val a = 8 * random.nextInt(3, 10)
                val b = 2 * a + (if (random.nextBoolean()) -1 else 1) * 2 * random.nextInt(2, 10)
                Calculation("share", a, b)
            } else {
                val a = random.nextInt(2, 10)
                val b = random.nextInt(1, 10)
                Calculation(
                    if (
                        focus.family == "travel" &&
                            focus.quotes.any {
                                Regex("速度积分|(?<!不)定积分|∫|对速度.{0,5}积分").containsMatchIn(it.text)
                            }
                    )
                        "area"
                    else "motion",
                    a,
                    if (a == b) b + 1 else b,
                )
            }
        val a = calc.a
        val b = calc.b
        val (question, key) =
            when (calc.kind) {
                "loop" -> {
                    val counts = listOf(9, 4, 7, 3, 8, 5)
                    val first = b + counts[a]
                    "六个托盘的件数为 [9, 4, 7, 3, 8, 5]，下标从 0 开始。已有 $b 件，从下标 $a 开始逐盘往后累加，每轮读一盘。第二轮读取的下标是多少？这轮结束时共有几件？" to
                        "第一轮读下标 $a，共有 $b + ${counts[a]} = $first 件。第二轮读下标 ${a+1}，共有 $first + ${counts[a+1]} = ${first+counts[a+1]} 件。"
                }
                "share" ->
                    "上学期有 100 名符合条件的同学，其中 $a 人参加了讲座。本学期符合条件的有 200 人，参加的有 $b 人。人数和参与率分别比上学期变化多少？增加记正，减少记负。" to
                        "人数变化为 $b − $a = ${b-a} 人。两次参与率是 $a/100 = $a% 和 $b/200 = ${b/2}%，相差 ${b/2-a} 个百分点。两个学期的分母不同。"
                "area" ->
                    "在同一区间内，曲线与横轴围成的图形分为两块。横轴上方的几何面积为 $a，下方的几何面积为 $b。从左向右积分，定积分与几何总面积分别是多少？" to
                        "横轴下方计入定积分时带负号。定积分为 $a − $b = ${a-b}。几何面积都非负，合计 $a + $b = ${a+b}。"
                else ->
                    "机器人沿直线先向右行进 $a 米，再向左行进 $b 米。向右为正。相对起点的位移和走过的总路程分别是多少米？" to
                        "向左的一段取负。位移 = $a − $b = ${a-b} 米。路程按每一段的长度累计，为 $a + $b = ${a+b} 米。"
            }
        val time = maxOf(now(), (e.chat.lastOrNull()?.at ?: 0L) + 1)
        val reply =
            Turn(
                focus.steps[1],
                Role.COACH,
                at = time,
                attribution = "本机学习引导",
                version = e.version,
                quotes = focus.quotes,
                mode = Teaching.STEP.code,
                next = question,
                reference = key,
                probe = StepProbe(e.privacyEpoch, calculation = calc, guide = s.id),
            )
        return e.copy(
            chat = e.chat + Turn(s.question, Role.STUDENT, at = time, version = e.version) + reply,
        )
    }
}
