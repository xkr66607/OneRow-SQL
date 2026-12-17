package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class TransferTest {
    private val e = Entry(kind = Kind.CLOZE, question = "水在标准气压下的沸点为 ____ °C", answer = "100")
    private val t = Transfer("高山上的水一定要到 100 °C 才沸腾吗？", "不一定，要看大气压。", "分清温度和气压的关系。", 1)
    private val original = Practice.submit(e, Work("100"), 0)
    private val sales = Lessons.sample(Kind.RATIO)

    @Test
    fun aNewContextDoesNotUseTheOldClozeKey() {
        val paired = Practice.prepare(original, t, day() + 1)
        assertEquals(1, paired.nextVariant)
        assertEquals(t.prompt, Lessons.prompt(paired, 1))
        assertEquals(day() + 1, paired.due)
        val done = Practice.submit(paired, Work("不一定", "气压会变"), 1)
        val a = done.attempts.last()
        assertEquals(t.prompt, a.prompt)
        assertEquals(Result.OPEN, a.original.result)
        assertFalse(Practice.independent(done, a))
        val newer = Practice.prepare(done, t.copy(prompt = "压力锅里又如何？", reference = "压力增大。"))
        assertEquals(t, a.alternate)
        assertEquals(
            t,
            codec
                .decodeFromString<Entry>(codec.encodeToString(Entry.serializer(), newer))
                .attempts
                .last()
                .alternate,
        )
        assertNotEquals(Lessons.key(newer, 1), a.alternate!!.reference)
    }

    @Test
    fun manualCalendarAndVersionGuard() {
        val later = original.plan(Origin.PERSONAL, day() + 7)
        val paired = Practice.prepare(later, t, day() + 1)
        assertEquals(later.plans, paired.plans)
        val edited = Corrections.apply(paired, 1, "100.0", "明确精度")
        assertFalse(edited.canVary)
        assertEquals(0, edited.nextVariant)
        assertTrue(runCatching { Practice.submit(edited, Work("100"), 1) }.isFailure)
        assertTrue(runCatching { Practice.prepare(edited, t) }.isFailure)
        assertTrue(runCatching { Practice.prepare(e.copy(hidden = true), t) }.isFailure)
        assertTrue(
            runCatching { Practice.prepare(e.copy(draft = Work(), draftVariant = 1), t) }.isFailure,
        )
        assertTrue(runCatching { Practice.prepare(e, t.copy(prompt = e.question)) }.isFailure)
        assertTrue(
            runCatching { Practice.submit(Practice.prepare(e, t), Work("100"), 1) }.isFailure,
        )
    }

    @Test
    fun lookingUpTheSourceDoesNotAssignAGradeOrLabelTheNextDay() {
        val touched = e.inspectReference()
        assertEquals(setOf(1), touched.seenKeys)
        assertTrue(touched.attempts.isEmpty())
        assertNull(touched.draft)
        assertNull(touched.due)
        assertEquals(Aid.EXAMPLE, e.copy(draft = Work("未完成")).inspectReference().draft!!.help)
        assertTrue(e.protectsAnswer)
    }

    @Test
    fun noSpuriousHomeworkEvenAfterAHint() {
        val asked = Practice.submit(sales, Work("10%", help = Aid.HINT), 0)
        val skip = Practice.change(asked, Grader.follow(asked.attempts.single(), null))
        assertTrue(asked.plans.isEmpty())
        assertTrue(skip.plans.isEmpty())
        assertEquals("依据待确认", Practice.level(skip))
        assertEquals(Aid.HINT, skip.attempts.single().submitted.help)
        assertEquals(day() + 1, Practice.submit(sales, Work("10%", "以今年二月为分母"), 0).due)
    }

    @Test
    fun unambiguousAndConflictingBases() {
        listOf("以上月为基期", "用今年2月，不是去年3月", "不是同比，要看前一个月", "不用去年同期，比较二月和三月").forEach {
            assertEquals(it, Reason.CLEAR, Grader.base(it, 0))
        }
        listOf("去年三月", "不用今年二月，用去年三月", "上年同期的销量作分母").forEach {
            assertEquals(it, Reason.WRONG, Grader.base(it, 0))
        }
        listOf("今年2月和去年3月都有120", "12月", "132/120", "用2月的数，分母为132", "今年2月减3月，3月作分母").forEach {
            assertEquals(it, Reason.MISSING, Grader.base(it, 0))
        }
        assertEquals(Reason.CLEAR, Grader.base("(460-400)÷400", 1))
        assertEquals(Reason.WRONG, Grader.base("用500做基准，除以500", 1))
        assertEquals(Reason.MISSING, Grader.base("今年4月，除以500", 1))
    }
}
