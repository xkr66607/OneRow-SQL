package cn.shiwen.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PassageTest {
    private val a = Entry(question = "甲", source = "引言。据《校园年报》，2023年对240名本科生开展问卷，参与人数增长20%。另有访谈。")
    private val b = Entry(question = "乙", source = "摘要。据《校园年报》，2024年参与率下降。尚不清楚分母。")
    private val shelf = Shelf(items = listOf(a, b))
    private val pins = listOf(Pinpoint.from(a, 1), Pinpoint.from(b, 1))
    private val blank = Project(ActivityKind.INQUIRY)

    @Test
    fun addAndResume() {
        val single = blank.addEvidence(shelf, listOf(pins.first()))
        assertEquals("", single.goal)
        assertEquals(pins.first(), single.activeEvidence?.ref)
        assertEquals(pins, PassageCompare.preview(single, listOf(Pinpoint.from(b)), shelf))
        val pair = single.addEvidence(shelf, pins)
        assertEquals(2, pair.addEvidence(shelf, pins).rounds.size)
        val raw = Json.encodeToString(pair)
        assertFalse(raw.contains("参与率"))
        val loaded = Json.decodeFromString<Project>(raw)
        assertEquals(pins.last(), loaded.activeEvidence?.ref)
        assertEquals("摘要。", loaded.activeEvidence?.ref?.excerpt(shelf)?.before)
        assertEquals("尚不清楚分母。", loaded.activeEvidence?.ref?.excerpt(shelf)?.after)
    }

    @Test
    fun compareIndependentDecisions() {
        val info = PassageCompare.inspect(a.source, b.source)
        assertEquals("本科生", info.a.group)
        assertEquals("2023年", info.a.period)
        assertTrue(info.a.sample.contains("240"))
        assertEquals("问卷", info.a.method)
        assertEquals("校园年报", info.source)
        assertTrue(info.finding.contains("分母"))
        assertTrue(PassageCompare.inspect("下周有雨。", "学生返校。").finding.contains("暂未发现可比结论"))
        assertTrue(PassageCompare.inspect("本科生参与率增加。", "研究生参与率降低。").finding.contains("对象不同"))
        assertEquals(
            pins,
            PassageCompare.preview(blank, listOf(Pinpoint.from(a), Pinpoint.from(b)), shelf),
        )
    }

    @Test
    fun notesAndReportsKeepOnlyOwnJudgmentAndLocations() {
        var pair = blank.addEvidence(shelf, pins)
        assertTrue(pair.rounds.all { it.family.isBlank() })
        pair = pair.confirmOrigin(shelf, "same")
        assertTrue(Project.relation(pair.rounds.first(), pair.rounds.last()).contains("同源"))
        pair = pair.confirmOrigin(shelf, "different")
        assertTrue(pair.rounds.all { it.family.isBlank() })
        pair =
            pair
                .confirmOrigin(shelf, "unknown")
                .updateComparison(shelf) { it.copy(thought = "核实范围", note = "已存笔记") }
                .includeInReport(shelf)
        val part = pair.manuscript!!.draft.paragraphs.single()
        assertEquals("核实范围", part.text)
        assertEquals(pair.rounds.map { it.id }, part.links.map { it.row })
        assertTrue(part.links.all { it.side == "背景" })
        assertTrue(runCatching { pair.includeInReport(shelf) }.isFailure)
        assertFalse(Json.encodeToString(pair.manuscript).contains("校园年报"))
        assertEquals("已存笔记", pair.comparisonOf()?.note)
    }

    @Test
    fun correctedOrWithdrawnStopsDisplay() {
        for (changed in
            listOf(
                b.copy(hidden = true),
                b.copy(protected = true),
                b.copy(version = 2),
                b.copy(privacyEpoch = 1),
                b.copy(reviewSource = true),
            )) {
            val s = shelf.copy(items = listOf(a, changed))
            assertNull(pins.last().excerpt(s))
            assertTrue(runCatching { blank.addEvidence(s, pins) }.isFailure)
        }
    }

    @Test
    fun chainsConflictsAndWithdrawals() {
        val third = Entry(question = "丙", source = "据《校园年报》，南部参与率下降。")
        val all = shelf.copy(items = listOf(a, b, third))
        val ab = pins
        val bc = listOf(pins[1], Pinpoint.from(third))
        val ac = listOf(pins[0], Pinpoint.from(third))
        fun update(p: Project, refs: List<Pinpoint>, value: String) =
            p.copy(preview = refs).confirmOrigin(all, value)
        var pair = update(blank, ab, "same").updateComparison(all) { it.copy(thought = "分母待查") }
        pair = update(pair, bc, "same")
        assertEquals(1, pair.rounds.map { it.family }.distinct().size)
        assertEquals("分母待查", pair.comparisonOf(ab)?.thought)
        assertNull(pair.comparisonOf(ac))
        val revoked = all.copy(items = listOf(a, b.copy(protected = true), third))
        assertTrue(pair.originMap(revoked).names.values.all { it.isEmpty() })
        val prior = pair.rounds.map { it.edition }
        pair = update(pair, ab.reversed(), "same")
        assertEquals(prior, pair.rounds.map { it.edition })
        pair = update(pair, ac, "different")
        assertEquals(3, pair.originMap(all).conflicts.size)
        assertTrue(pair.rounds.all { it.family.isBlank() })
        pair = update(pair, bc, "unknown")
        assertTrue(pair.originMap(all).conflicts.isEmpty())
        assertEquals(2, pair.rounds.map { it.family }.distinct().size)
        assertTrue(pair.rounds.last().family.isEmpty())
        assertEquals("分母待查", pair.comparisonOf(ab)?.thought)
        val period = PassageCompare.inspect("参与率同比下降。", "参与率环比未下降。")
        assertEquals("未下降", period.b.trend)
        assertTrue(period.finding.contains("基期不同"))
        assertEquals("同比", period.a.basis)
        assertEquals(0, PassageCompare.inspect("今年雨量增加。", "家电销量下降。").weight)
    }

    @Test
    fun oneChangedConditionAndUnrelatedAccessAreNotAnAnswerKey() {
        val a = "据《东区通报》，2026年本科生预约人数同比上升。"
        val b = "据《东区通报》，2026年本科生预约率同比下降。"
        val same = b.replace("预约率", "预约人数")
        fun finding(left: String, right: String) = PassageCompare.inspect(left, right).finding
        assertTrue("分母" in finding(a, b))
        assertTrue("方向词" in finding(a, same))
        assertTrue("基期不同" in finding(a, same.replace("同比", "环比")))
        assertTrue("对象不同" in finding(a, same.replace("本科生", "研究生")))
        assertEquals(0, PassageCompare.inspect("气温同比上升。", "原材料价格同比下降。").weight)
        val english = PassageCompare.inspect("Version 2025 study", "N = 40")
        assertEquals("", english.a.sample)
        assertEquals("N = 40", english.b.sample)
        val limited = "凭借阅证可进入图书馆。"
        val broad = "图书馆向全体读者开放。"
        for ((first, second) in
            listOf(limited to broad, broad to limited, "持预约码未能进场。" to "剧场面向公众开放。")) {
            val note = PassageCompare.inspect(first, second)
            assertTrue("准入条件" in note.finding)
            assertFalse("能进入" in note.finding)
            assertTrue(note.weight > 0)
        }
        for ((first, second) in
            listOf(
                limited to broad.replace("图书馆", "体育馆"),
                "员工工牌丢失。" to "数据已开放。",
                limited to "本次资料向公众开放。",
            )) {
            val note = PassageCompare.inspect(first, second)
            assertTrue("暂未发现可比结论" in note.finding)
            assertEquals(0, note.weight)
        }
    }

    @Test
    fun singleWordAndOrderedItems() {
        val text = "机会成本是选择一项方案放弃的最佳替代收益。"
        val cue = KeywordReview.terms(text).first()
        var r = KeywordReview(listOf(cue))
        val t = now()
        assertEquals("机会成本", r.answer(text))
        assertFalse(r.mask(text).contains("机会成本"))
        r = r.copy(hint = true, typed = "机会成本").evaluate(text, t)
        assertTrue(r.log.first().help)
        assertEquals(day(t), r.cues.first().due)
        assertEquals(listOf(0), r.missing)
        r = r.retry().copy(typed = "机会成本", mode = "card").evaluate(text, t)
        assertFalse(r.log.first().help)
        assertEquals(day(t) + 1, r.cues.first().due)
        assertEquals(0, r.missing.size)
        assertFalse(Json.encodeToString(r).contains("机会成本"))
        val list = "步骤依次是取样、测量、复核。"
        val words = KeywordReview.ordered(list)
        assertEquals(listOf("取样", "测量", "复核"), words.map { list.substring(it.begin, it.end) })
        var route = KeywordReview(words, mode = "route").copy(typed = "错").evaluate(list)
        route = route.retry(1).copy(typed = "测量", mode = "card").evaluate(list)
        assertEquals(listOf(0), route.missing)
    }

    @Test
    fun exactOccurrenceWithWhitespaceMultilineAndSurrogates() {
        val source = "第一句又出现。\n\n  第一句又出现。\n  第三句又出现。"
        val e = Entry(question = "定位练习", source = source)
        val begin = source.indexOf("又出现", source.indexOf('\n'))
        assertEquals(
            LineFocus(1, WordGap(3, 6), false),
            KeywordReview.pinpoint(e, begin, begin + 3),
        )
        assertEquals(LineFocus(1, null, true), KeywordReview.pinpoint(e, begin, source.length))
        assertNull(KeywordReview.pinpoint(e, begin, source.length + 1))
        assertNull(KeywordReview.selectedWord("小🧭在地图上", 1, 2))
        assertEquals(WordGap(1, 3), KeywordReview.selectedWord("小🧭在地图上", 1, 3))
        assertNull(KeywordReview.selectedWord("  。", 0, 3))
    }

    @Test
    fun orderedListsNeedARealSequence() {
        for (s in listOf("苹果、梨子、香蕉。", "第一个、第三个、第二个。", "步骤的好处、成本、局限。")) assertTrue(
            KeywordReview.ordered(s).isEmpty(),
        )
        for (s in listOf("流程：预习，提问，复盘。", "预习→提问→复盘。", "第一步预习、第二步提问、第三步复盘。")) assertEquals(
            listOf("预习", "提问", "复盘"),
            KeywordReview.ordered(s).map { s.substring(it.begin, it.end) },
        )
    }

    @Test
    fun nextDayHidesAnswersAndKeepsMissedItemAndDraft() {
        val s = "流程：预习，提问，复盘。"
        val at = now()
        val today = day(at)
        val tomorrow = today + 1
        var r =
            KeywordReview(KeywordReview.ordered(s), mode = "route", typed = "预习").evaluate(s, at)
        r = r.retry(1).copy(typed = "提问", hint = true).evaluate(s, at)
        r = r.retry(2).copy(typed = "复盘").evaluate(s, at)
        assertEquals(r, r.onOpen(today = today))
        assertEquals(1, r.onOpen(true, today).active)
        val next = r.onOpen(today = tomorrow)
        assertFalse(next.revealed)
        assertEquals(1, next.active)
        assertFalse(next.hint)
        assertEquals(3, next.log.size)
        val draft = next.copy(typed = "一半", hint = true)
        assertEquals(draft, draft.onOpen(true, tomorrow))
        val paused = r.copy(cues = r.cues.map { it.copy(due = null) })
        assertEquals(paused, paused.onOpen(today = tomorrow))
    }

    @Test
    fun countOnlyInteriorQuietPeriods() {
        val pcm = ByteArray(64000)
        assertNull(PracticeWindow.pauses(pcm))
        for (i in 5001..15999 step 2) pcm[i] = 60
        for (i in 33001..49001 step 2) pcm[i] = 60
        assertEquals(1, PracticeWindow.pauses(pcm))
        val first = RoundNote(condition = "自然速度")
        val second = RoundNote()
        val trial = Project(ActivityKind.SKILL, rounds = listOf(first, second))
        val window = PracticeWindow(first.id, second.id)
        assertTrue(window.next(trial, false).draft.condition.contains("8 秒"))
        assertEquals("自然速度", window.next(trial, true).draft.condition)
        val band = Clip(200, 1200)
        val noisy = first.flagNoise(band)
        assertTrue(noisy.hasNoise(Clip(1199, 2200)))
        assertFalse(noisy.hasNoise(Clip(1200, 2200)))
        assertEquals(1, noisy.flagNoise(band).noise.size)
        assertFalse(noisy.flagNoise(band, true).hasNoise(band))
        assertTrue(runCatching { first.flagNoise(Clip(1, 1)) }.isFailure)
        val slow = window.copy(slow = true)
        assertTrue(slow.next(trial, false).draft.condition.contains("慢练 0.75×"))
        assertFalse(slow.next(trial, true).rehearsal!!.slow)
    }
}
