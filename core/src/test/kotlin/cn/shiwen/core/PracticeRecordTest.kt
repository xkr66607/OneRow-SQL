package cn.shiwen.core

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PracticeRecordTest {
    private val root = listOf(File("."), File("..")).first { File(it, "web/tests").isDirectory }
    private val original = "原速 · 同一句"
    private val partial = "慢练 0.75× · 片段 · 2 秒 · 停顿 · " + original
    private val clips =
        (1..4).map {
            Lecture(
                title = "练习 · 第 " + it + " 次",
                duration = if (it == 3) 2000 else 6000,
                ended = true,
            )
        }
    private val notes = clips.map {
        Entry(
            question = "导师姓名 337",
            course = "实践训练",
            source = "私人字幕 642",
            anchor = Anchor(recording = it.id, fileLabel = it.title),
        )
    }
    private val rows = notes.mapIndexed { i, x ->
        RoundNote(
            condition = if (i == 2) partial else original,
            review = "不公开的细节 257",
            at = 10L + i,
            ref = Pinpoint.from(x),
            noise = if (i == 1) listOf(Clip(0, 1000)) else emptyList(),
        )
    }
    private val project =
        Project(
            ActivityKind.SKILL,
            goal = "他人作品 443",
            topic = "精听跟读",
            rounds = rows,
            rehearsal = PracticeWindow(rows[0].id, rows[1].id, duration = 2, stage = "whole"),
        )

    private fun library(p: Project = project) =
        Shelf(items = notes, lectures = clips, projects = listOf(p))

    private fun voice(s: Shelf) =
        Portfolio.sources(s).firstOrNull { it.ref.kind == "项目" && it.ref.id == project.id }

    @Test
    fun reselectingASlowRoundRestoresWholeConditionAndKeepsEarlierNoise() {
        val p = project.copy(rounds = rows.take(3))
        val plan = PracticeWindow(rows[2].id, rows[3].id, duration = 2, slow = true)
        val local = plan.next(project, false)
        assertEquals(partial, local.draft.condition)
        val next = plan.next(project, true)
        assertEquals(original, next.draft.condition)
        assertFalse(next.rehearsal!!.slow)
        assertTrue(p.practiceFacts(library(p))!!.slow)
        assertFalse(p.practiceFacts(library(p))!!.retake)
        val previous =
            project.copy(rehearsal = PracticeWindow(rows[1].id, rows[2].id, duration = 1))
        assertEquals(1 to 2, previous.practicePair())
        val marked = previous.practiceFacts(library(previous))!!
        assertTrue(marked.noise && marked.slow)
        assertFalse(marked.retake)
        val moved = previous.copy(rehearsal = previous.rehearsal!!.copy(fromA = 1000))
        val safe = moved.practiceFacts(library(moved))!!
        assertTrue(safe.outside && !safe.noise)
        assertTrue(moved.rounds[1].hasNoise(Clip(500, 1500)))
        assertEquals(0 to 3, project.practicePair())
        val recovered = project.practiceFacts(library())!!
        assertTrue(recovered.retake && !recovered.noise && !recovered.local && !recovered.slow)
        assertEquals(1, recovered.noisyVersions)
        assertEquals(1, recovered.parts)
        val pending = project.copy(rounds = rows.take(2))
        assertFalse(pending.practiceFacts(library(pending))!!.retake)
    }

    @Test
    fun selfAssessmentCannotSatisfyIndependentOrOrdinaryTargets() {
        val s = library()
        val link = checkNotNull(voice(s))
        val fresh = link.practiceWork(null, "独立完成")
        assertEquals("自评记录", participation(fresh, link))
        val step = LearningStep("比较", "核对", "独立完成", "", 20, proof = fresh.id)
        val path =
            LearningRoute(
                "口语表达",
                "",
                "当前",
                "",
                "",
                "2026-01-01",
                "2026-01-03",
                20,
                listOf(step),
                "",
            )
        assertTrue(Growth().put(fresh).credit(path, listOf(link)).isEmpty())
        assertTrue(proofGap(path, step.copy(check = "留一份记录"), fresh, link).isNotEmpty())
        val helped = project.copy(rounds = rows.dropLast(1) + rows.last().copy(help = true))
        val assisted = checkNotNull(voice(library(helped)))
        assertTrue(runCatching { assisted.practiceWork(null, "独立完成") }.isFailure)
        assertFalse(fresh.inspect(listOf(assisted)).ok)
        assertTrue(runCatching { link.practiceWork(null, "") }.isFailure)
        assertEquals("有辅助", participation(assisted.practiceWork(null, "有提示"), assisted))
        val group = Growth().put(fresh)
        val again = link.practiceWork(fresh, "有提示")
        assertEquals(fresh.id, again.id)
        assertEquals(1, group.put(again).works.size)
        assertTrue(runCatching { link.practiceWork(fresh.copy(revoked = true), "有提示") }.isFailure)
        assertTrue(
            runCatching {
                link.practiceWork(
                    fresh.copy(report = fresh.report.copy(title = "本人已手改")),
                    "有提示",
                )
            }
                .isFailure,
        )
    }

    @Test
    fun revisedRestrictedOrMissingAudioCannotReviveOrExportOldEvidence() {
        val s = library()
        val link = checkNotNull(voice(s))
        val item = link.practiceWork(null, "独立完成")
        val stale = library(project.copy(updated = project.updated + 1))
        val repeated =
            project.copy(rounds = rows.dropLast(1) + rows.last().copy(ref = rows.first().ref))
        for (next in
            listOf(
                stale,
                library(repeated),
                s.copy(lectures = clips.dropLast(1)),
                s.copy(items = notes.drop(1)),
                s.copy(items = notes.dropLast(1) + notes.last().copy(protected = true)),
                s.copy(items = notes.dropLast(1) + notes.last().copy(course = "课堂")),
                s.copy(items = notes.dropLast(1) + notes.last().copy(privacyEpoch = 1)),
                library(project.copy(archived = true)),
                library(project.copy(rounds = rows.take(1))),
            )) {
            val links = Portfolio.sources(next)
            assertFalse(item.inspect(links).ok)
            assertTrue(runCatching { Portfolio.export(listOf(item), links) }.isFailure)
            assertTrue(runCatching { publicPortfolio(listOf(item), links, emptyMap()) }.isFailure)
        }
        val blocked = notes.last().copy(protected = true)
        assertFalse(Pinpoint.from(notes.last()).lookup(s.copy(items = listOf(blocked))) != null)
    }

    @Test
    fun crossPlatformPersonalFileAndExplicitPublicRoles() {
        val expected = Portfolio.read(File(root, "web/tests/practice-profile.json").readText())
        val originalRow = expected.works.single()
        val link = checkNotNull(voice(library()))
        val auto = link.practiceWork(null, "独立完成", originalRow.at)
        val item =
            auto.copy(report = auto.report.copy(id = originalRow.id, term = originalRow.term))
        val file = Portfolio.export(listOf(item), listOf(link))
        assertEquals(expected, file)
        val shared = publicPortfolio(listOf(item), listOf(link), mapOf(item.id to "对照两次练习"))
        assertTrue(shared.contains("仅自评") && shared.contains("已按原速条件重录"))
        assertTrue(
            runCatching { publicPortfolio(listOf(item), listOf(link), mapOf(item.id to "泄露原句")) }
                .isFailure,
        )
        for (word in
            listOf("337", "642", "257", "443", "练习 · 第", "原速 · 同一句", project.id) +
                notes.map { it.id } +
                clips.map { it.id }) {
            assertFalse(shared.contains(word))
            assertFalse(file.json().contains(word))
        }
        val after = expected.merge(Growth()).next
        assertFalse(after.works.single().inspect(listOf(link)).ok)
        assertEquals(0, expected.merge(after).added)
    }
}
