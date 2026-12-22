package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class PortfolioTest {
    private val report =
        Statement(
            "3e19b6a0-3d15-4257-9a75-a04fdb6c4316",
            "私下技能",
            "私人学期",
            "导师旁注",
            "同伴乙负责联络",
            "私有评语",
            "独立完成",
            "原署名甲",
            5000,
            123456,
        )
    private val row =
        CourseResult(
            "t:a",
            0,
            "我的答案",
            false,
            "lesson",
            "yes",
            "老师给的题",
            1,
            "业务数据",
            "参考解答",
            "解释",
            "讲评",
        )
    private val sheet =
        CourseSheet(
            course = "calculus",
            version = "v2",
            lesson = "lesson",
            name = "内部答卷",
            form = "quiz",
            results = listOf(row),
            at = 310,
        )
    private val book = Workbook(sheets = listOf(sheet))
    private val link = book.courseProofs().single()
    private val work = Artifact(report, ref = link.ref)
    private val step = LearningStep("复现", "独立复现", "自检", "", 20, proof = work.id)
    private val route =
        LearningRoute(
            "岗位目标",
            "说明",
            "秋季",
            "基础",
            "纸笔",
            "2026-09-01",
            "2026-09-08",
            30,
            listOf(step),
            "验收",
        )

    private fun valid(a: Artifact, l: OriginLink = link) =
        Growth().put(a).credit(route, listOf(l)) == setOf(0)

    private fun relink(r: CourseResult): OriginLink =
        Workbook(sheets = listOf(sheet.copy(results = listOf(r)))).courseProofs().single()

    @Test
    fun crossCoursePracticeIsNotIndependentByDefault() {
        assertEquals("course/310/0/0/1/1/0/0/0/0/calculus/v2", link.ref.version)
        assertTrue(valid(work))
        assertEquals("独立记录", participation(work, link))
        for ((level, label) in
            listOf("同伴协作" to "团队贡献", "有提示" to "有辅助", "借助 AI" to "有辅助", "仅观摩" to "仅观摩")) {
            val other = work.copy(report = report.copy(help = level))
            assertEquals(label, participation(other, link))
            assertFalse(valid(other))
        }
        val self = relink(row.copy(status = "self", right = ""))
        assertEquals("自评记录", participation(work, self))
        assertFalse(valid(work.copy(ref = self.ref), self))
        assertFalse(valid(work.copy(ref = null, retained = true)))
        val aid = relink(row.copy(help = true))
        assertFalse(work.copy(ref = aid.ref).inspect(listOf(aid)).ok)
        val retry = relink(row.copy(status = "no"))
        assertFalse(valid(work.copy(ref = retry.ref), retry))
        val unrelated = step.copy(task = "比较两个相互独立的方案")
        val team = work.copy(report = report.copy(help = "同伴协作"))
        assertEquals("", proofGap(route, unrelated, team, link))
        assertTrue(team.matchesWork(link, "同伴乙"))
        assertTrue(team.matchesWork(link, "lesson"))
    }

    @Test
    fun staleOrHeldGradeNeedsReviewEvenIfLaterReinstated() {
        assertTrue(Portfolio.sources(Shelf(workbook = book)).single() == link)
        val mark =
            CourseMark(
                course = sheet.course,
                version = sheet.version,
                lesson = sheet.lesson,
                sheet = sheet.id,
                key = row.key,
                rating = "hold",
                at = 800,
            )
        val held = book.copy(ratings = listOf(mark))
        for (rating in listOf("hold", "exclude")) {
            assertTrue(
                held.copy(ratings = listOf(mark.copy(rating = rating))).courseProofs().isEmpty(),
            )
        }
        val restored = held.copy(ratings = listOf(mark, mark.copy(at = 900, rating = "")))
        assertFalse(work.inspect(restored.courseProofs()).ok)
        assertTrue(
            runCatching { Portfolio.export(listOf(work), restored.courseProofs()) }.isFailure,
        )
        assertTrue(
            runCatching { publicPortfolio(listOf(work), restored.courseProofs(), emptyMap()) }
                .isFailure,
        )
        assertFalse(
            work.inspect(book.copy(sheets = listOf(sheet.copy(version = "v3"))).courseProofs()).ok,
        )
        assertTrue(
            book
                .copy(sheets = listOf(sheet.copy(results = listOf(row.copy(status = "skip")))))
                .courseProofs()
                .isEmpty(),
        )
        assertTrue(work.canNotify(false))
        assertFalse(work.canNotify(true))
    }

    @Test
    fun publicSelectionUsesOnlyFixedLabels() {
        val shown = publicPortfolio(listOf(work), listOf(link), mapOf(work.id to "整理错题"))
        assertTrue(shown.contains("整理错题") && shown.contains("未用提示答对 1 / 1"))
        for (secret in
            listOf(
                report.role,
                report.skill,
                report.title,
                report.term,
                report.by,
                report.review,
                report.id,
                sheet.id,
                sheet.name,
                row.question,
                row.answer,
                row.chosen,
                row.right,
                link.ref.version,
            )) {
            assertFalse(shown.contains(secret))
        }
        assertTrue(
            runCatching {
                publicPortfolio(listOf(work), listOf(link), mapOf(work.id to report.role))
            }
                .isFailure,
        )
        assertTrue(
            runCatching {
                publicPortfolio(listOf(work.copy(revoked = true)), listOf(link), emptyMap())
            }
                .isFailure,
        )
        assertEquals(
            report,
            Portfolio.read(Portfolio.export(listOf(work), listOf(link)).json()).works.single(),
        )
    }

    @Test
    fun scopeOfManualRetractionIsOneUnverifiedCopy() {
        val file = Portfolio.export(listOf(work), listOf(link))
        val unrelated = work.copy(report = report.copy(id = uid()))
        val imported = file.merge(Growth().put(unrelated)).next
        val copy = imported.works.first()
        val code = work.copy(revoked = true).withdrawalCode()
        assertEquals("SW1-2n9c-00330f6931df925b35ac", code)
        assertTrue(copy.matchesWithdrawal(code))
        assertFalse(work.matchesWithdrawal(code))
        assertFalse(
            copy.copy(report = report.copy(updated = report.updated + 1)).matchesWithdrawal(code),
        )
        for (other in
            listOf(report.copy(id = uid()), report.copy(at = 5010), report.copy(by = "代签"))) {
            assertFalse(copy.copy(report = other).matchesWithdrawal(code))
        }
        assertTrue(runCatching { imported.retireImported(copy, code, false) }.isFailure)
        assertTrue(runCatching { imported.put(work).retireImported(copy, code, true) }.isFailure)
        val kept = imported.retireImported(copy, code, true)
        assertEquals(listOf(unrelated), kept.works)
        assertEquals(listOf(work.id), kept.removed)
        assertEquals(0, file.merge(kept).added)
        val caps = file.copy(works = listOf(report.copy(id = report.id.uppercase())))
        assertEquals(0, caps.merge(kept).added)
        assertEquals(1, caps.merge(imported).duplicates)
        assertEquals(0, file.merge(Growth().put(work.copy(revoked = true))).added)
    }
}
