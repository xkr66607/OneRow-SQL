package cn.shiwen.core

import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class EffectiveTest {
    private val today = "2027-04-16"
    private val time =
        LocalDateTime.parse(today + "T12:00:00")
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    private val old = Entry(question = "旧校规", source = "原要求。名单须交纸质版。", created = 2)
    private val current = Entry(question = "新版校规", source = "新要求。名单须交电子版。", created = 3)

    private fun task(name: String, date: String, course: String = "甲校春季三班", kind: String = "交付") =
        Todo(
            name,
            course,
            kind,
            date,
            "14:00",
            basis = listOf(Basis(body = "日程原文：" + name, at = 12)),
            updated = 10,
        )

    private val anchor = task("第二稿", "2027-05-01")
    private val before = task("第一稿", "2027-04-30")
    private val after = task("第三稿", "2027-05-10")
    private val unrelated = task("另一个班", "2027-05-02", "甲校春季四班")
    private val wrongKind = task("阅读指南", "2027-05-02", kind = "阅读")
    private val term = Term(tasks = listOf(before, anchor, after, unrelated, wrongKind))
    private val shelf = Shelf(items = listOf(old, current), term = term)
    private val docs = shelf.ruleSources()
    private val policy =
        EffectiveRule(
            docs.first { it.source == old.id }.edition(1, "2027-01-01", "2027-01-03"),
            docs.first { it.source == current.id }.edition(1, today, anchor.date),
            "2027-05-10",
            anchor.id,
            false,
            listOf(before.id, anchor.id),
            scopeTag = anchor.scopeTag(),
            verified = time,
        )

    private fun state(
        r: EffectiveRule = policy,
        t: Term = term,
        sources: List<RuleSource> = docs,
        at: Long = time,
    ) = r.ruleState(t, sources, today, at)

    @Test
    fun onlyFutureDeadlinesWithinTheChosenClassAndPeriod() {
        assertEquals(listOf(anchor), state().pending.map { it.task })
        val all = policy.copy(whole = true, targets = emptyList())
        val skip =
            listOf(
                task("晚于截止", "2027-05-11"),
                task("已交", "2027-05-02").copy(done = 1),
                task("已取消", "2027-05-03").copy(closed = true),
                task("不提示", "2027-05-02").copy(alert = false),
                task("静默", "2027-05-03").copy(quiet = time + 2000),
            )
        val batch = term.copy(tasks = term.tasks + skip)
        assertEquals(listOf(anchor, after), state(all, batch).pending.map { it.task })
        assertTrue(state(t = term.copy(alarms = false)).pending.isEmpty())
        assertTrue(state(t = term.copy(hush = today)).pending.isEmpty())
        assertTrue(state(at = anchor.due()).pending.isEmpty())
        assertTrue(
            state(policy.copy(after = policy.after.copy(since = "2027-05-03"))).pending.isEmpty(),
        )
        assertEquals("old", policy.editionOn(before.date))
        assertEquals("new", policy.editionOn(anchor.date))
        assertEquals("new", policy.editionOn(after.date))
        assertNull(policy.editionOn("2027-05-11"))
        assertNull(policy.editionOn("2026-12-31"))
        assertTrue(runCatching { policy.copy(through = before.date) }.isFailure)
        assertTrue(
            runCatching { policy.copy(after = policy.after.copy(since = "2027-02-29")) }.isFailure,
        )
        assertTrue(
            policy.copy(targets = listOf(unrelated.id)).editError(term, docs, today).isNotEmpty(),
        )
    }

    @Test
    fun perTaskChoiceIsRecheckedAtItsDeadlineAndOnRevision() {
        val oldChosen = state().applyChoice(anchor, "old", time)
        assertEquals("old", state(oldChosen).affected.single().live?.action)
        assertTrue(state(oldChosen).pending.isEmpty())
        val undo = state(oldChosen).applyChoice(anchor, "undo", time)
        val adopted = state(undo).applyChoice(anchor, "new", time)
        assertEquals("new", state(adopted).affected.single().live?.action)
        val revised = anchor.copy(updated = 59)
        assertEquals(revised, state(adopted, term.set(revised)).pending.single().task)
        val later = state().applyChoice(anchor, "later", time)
        assertTrue(state(later, at = time + 1000).pending.isEmpty())
        assertEquals(1, state(later, at = time + 86400000).pending.size)
        assertTrue(runCatching { state().applyChoice(anchor, "new", anchor.due()) }.isFailure)
        val saved = term.recordRule(null, adopted)
        assertTrue(policy.copy(id = uid()).editError(saved, docs, today).contains("已登记"))
        assertTrue(
            policy
                .copy(id = uid(), targets = listOf(after.id))
                .editError(saved, docs, today)
                .isBlank(),
        )
        assertEquals(term.tasks, saved.tasks)
        assertTrue(runCatching { saved.recordRule(policy, null) }.isFailure)
        assertEquals(term, saved.recordRule(adopted, null))
        assertTrue(state(policy.copy(paused = true)).pending.isEmpty())
        assertTrue(state(policy.copy(enabled = false)).pending.isEmpty())
    }

    @Test
    fun missingOrProtectedSourcesDoNotReappearInDerivedViews() {
        for (item in
            listOf(
                current.copy(hidden = true),
                current.copy(protected = true),
                current.copy(reviewSource = true),
                current.copy(privacyEpoch = 3),
                current.copy(version = 2),
                current.copy(source = "新要求。名单改交纸质版。"),
                null,
            )) {
            val source = shelf.copy(items = listOfNotNull(old, item)).ruleSources()
            val changed = state(sources = source)
            assertNull(changed.after)
            assertEquals("名单须交纸质版。", changed.before?.text)
            assertTrue(changed.pending.isEmpty())
            assertTrue(runCatching { changed.applyChoice(anchor, "new", time) }.isFailure)
        }
        assertTrue(state(t = term.remove(anchor.id)).pending.isEmpty())
        val switched = term.set(anchor.copy(course = unrelated.course))
        assertTrue(state(policy.copy(whole = true), switched).pending.isEmpty())
        assertTrue(state(policy.copy(whole = true), switched).error.isNotEmpty())
        val notice = docs.first { it.source == anchor.id }
        val byNotice = policy.copy(after = notice.edition(0, today, anchor.date))
        assertEquals("日程原文：第二稿", state(byNotice).after?.text)
        val altered = anchor.copy(basis = listOf(anchor.basis.single().copy(body = "改规则")))
        assertNull(
            state(byNotice, sources = shelf.copy(term = term.set(altered)).ruleSources()).after,
        )
        assertTrue(
            shelf.copy(term = Term(tasks = listOf(anchor.setReceipt("已接收")))).ruleSources().none {
                it.text.contains("平台状态")
            },
        )
        assertNull(
            state(byNotice, sources = shelf.copy(term = term.remove(anchor.id)).ruleSources())
                .after,
        )
    }

    @Test
    fun oldDataAndPrivatePointersRoundTripWithoutFreeText() {
        assertEquals(emptyList<EffectiveRule>(), Json.decodeFromString<Term>("{}").effective)
        val saved = term.recordRule(null, policy)
        val decoded = Json.decodeFromString<Term>(Json.encodeToString(saved))
        assertEquals(saved, decoded)
        val pointers = Json.encodeToString(saved.effective)
        for (secret in
            listOf(
                anchor.title,
                anchor.course,
                current.question,
                current.source,
                "纸质版",
                "日程原文",
            )) assertFalse(secret in pointers)
        val diff = changedPhrases("名单须交纸质版。", "名单须交电子版。")
        assertEquals("纸质", diff.old)
        assertEquals("电子", diff.fresh)
        val more = changedPhrases("学生交卷", "学生提前交卷")
        assertEquals("", more.old)
        assertEquals("提前", more.fresh)
        assertEquals("😀", changedPhrases("第😀版", "第😃版").old)
    }
}
