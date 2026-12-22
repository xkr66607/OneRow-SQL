package cn.shiwen.core

import java.io.File
import kotlinx.serialization.Serializable
import org.junit.*
import org.junit.Assert.*

@Serializable
private data class DemoQuote(
    val title: String,
    val family: String,
    val body: String,
    val n: String,
    val year: String,
    val conditions: String,
    val role: String,
)

@Serializable
private data class PaperFixture(
    val goal: String,
    val sources: List<DemoQuote>,
    val data: String,
    val omit: List<Int>,
)

class ManuscriptTest {
    private val root = listOf(File("."), File("..")).first { File(it, "web/tests").isDirectory }
    private val demo =
        codec.decodeFromString<PaperFixture>(
            File(root, "web/tests/inquiry-example.json").readText(),
        )
    private val run =
        DataRun(
            name = "北门计时",
            unit = "分钟",
            condition = "晚课后",
            raw = demo.data,
            omitted = demo.omit,
            why = "重号与设备故障",
        )
    private val shelf =
        Shelf(items = demo.sources.map { Entry(question = it.title, source = it.body) })
    private val rows =
        demo.sources.mapIndexed { i, x ->
            RoundNote(
                family = x.family,
                ref = Pinpoint.from(shelf.items[i]),
                citation = Citation(year = x.year, sample = x.n, conditions = x.conditions),
            )
        }
    private val part =
        ClaimNote(
            "发现",
            text = "这次记录证明了所有情况都有帮助。",
            reason = "预约区不同",
            links = rows.mapIndexed { i, r -> r.link(demo.sources[i].role) },
            run = run.id,
        )
    private val draft = PaperDraft(demo.goal, author = "林同学", paragraphs = listOf(part))
    private val m = Manuscript(draft, runs = listOf(run))
    private val p = Project(ActivityKind.INQUIRY, goal = demo.goal, rounds = rows, manuscript = m)

    @Test
    fun ideaIntakeIsExplicitAndBounded() {
        val words = "我想做入口提示。会缩短等候。反例是临时封闭。比较两个入口。"
        val rows = ideaLines(words)
        assertEquals(
            listOf(IdeaSlot.Angle, IdeaSlot.Difference, IdeaSlot.Counter, IdeaSlot.Measure),
            rows.map { it.slot },
        )
        val v = IdeaRecord(author = "作者", angle = "原方向", reason = "保留理由")
        val accepted =
            checkNotNull(v.appendIdea(rows.dropLast(1) + rows.last().copy(slot = IdeaSlot.Omit)))
        assertEquals("原方向 我想做入口提示。", accepted.angle)
        assertEquals("会缩短等候。", accepted.difference)
        assertEquals("反例是临时封闭。", accepted.counter)
        assertEquals(v.measure, accepted.measure)
        assertEquals(v.reason, accepted.reason)
        assertEquals(v.author, accepted.author)
        assertEquals(v.origin, accepted.origin)
        assertNull(v.appendIdea(emptyList()))
        assertNull(v.appendIdea(rows.map { it.copy(slot = IdeaSlot.Omit) }))
        assertNull(v.appendIdea(ideaLines("。".repeat(9))))
        assertNull(v.copy(angle = "字".repeat(180)).appendIdea(rows))
        assertTrue(ideaLines("字".repeat(421)).isEmpty())
    }

    @Test
    fun onlyChosenFieldsOfLatestIdeaAreAvailableAndNoRetiredDecisionCanReopen() {
        val x =
            IdeaRecord(
                author = "内部作者",
                status = "选为课题",
                angle = "入口提示",
                difference = "内部假设",
                counter = "内部反例",
                measure = "两组\n比较",
                reason = "内部决定",
                links = part.links,
            )
        val ref = DiscussionRef(p.id, x.origin, 1, x.at, 9)
        fun data(vararg ideas: IdeaRecord) =
            shelf.copy(projects = listOf(p.copy(manuscript = m.copy(ideas = ideas.toList()))))
        val live = data(x)
        val shown = checkNotNull(ref.offer(live))
        assertEquals("候选方向　入口提示 / 最小验证　两组 比较", shown.body)
        assertFalse(shown.body.contains("内部"))
        assertNull(ref.copy(ideaFields = 16).offer(live))
        assertNull(ref.copy(ideaFields = 0).offer(live))
        assertNull(ref.copy(at = x.at + 1).offer(live))
        assertNull(ref.offer(data(x.copy(status = "待验证"))))
        assertNull(ref.offer(data(x.copy(counter = ""))))
        assertNull(ref.offer(live.copy(items = live.items.dropLast(1)), latest = false))
        assertNull(
            ref.offer(live.copy(projects = listOf(live.projects.single().copy(needsCheck = true)))),
        )
        assertNull(ref.offer(data(x, x.copy(status = "暂时淘汰")), latest = false))
        assertNull(ref.offer(data(x, x.copy(reason = "再次确认")), latest = false))
        assertEquals(shown, ref.offer(data(x, x.copy(origin = uid()))))
    }

    @Test
    fun showsBothCasesAndUnknown() {
        val report = p.printable(shelf).plain()
        assertEquals(2, p.paperReview(shelf).paragraphs.single().count)
        assertTrue(
            listOf("样本 100", "样本 未披露", "同源引用", "[3] 反例", "n=4", "中位数 2.5").all { it in report },
        )
        assertFalse(listOf("样本 0", "S05", "本周观察了100名学生").any { it in report })
        assertFalse(
            p.paperReview(shelf, draft.copy(paragraphs = listOf(part.copy(reason = "")))).allow,
        )
        val noData = draft.copy(paragraphs = listOf(part.copy(run = "")))
        assertEquals("没有其他支持依据", p.withdrawalPreview(shelf, rows[1], noData).single().note)
        assertTrue(p.withdrawalPreview(shelf, rows[2]).single().lostCounter)
    }

    @Test
    fun linkOneVersionAtATimeWithoutIncludingResearchMaterialInPortfolio() {
        val own = ClaimNote("独立段", text = "私稿不随档案走", links = listOf(rows[0].link("支持")))
        val full = draft.copy(paragraphs = draft.paragraphs + own)
        val published = m.publish("署名版", full)
        val paper = p.copy(manuscript = published)
        val refs = paper.researchLinks(shelf)
        assertEquals(2, refs.size)
        val work = refs.map { it.credit("梳理引用关系", "同伴协作") }
        assertTrue(runCatching { refs[1].credit("整理实测数据", "独立完成") }.isFailure)
        val file = Portfolio.export(work, refs.map { it.link })
        for (secret in listOf("林同学", "私稿", "预约", "北门", p.id, part.id, own.id)) assertFalse(
            secret in file.json(),
        )
        val revision =
            published.publish(
                "仅改第一段",
                full.copy(paragraphs = listOf(part.copy(text = "另行验证"), own)),
            )
        val adjusted = paper.copy(manuscript = revision)
        val next = Portfolio.sources(shelf.copy(projects = listOf(adjusted)))
        assertTrue(runCatching { Portfolio.export(work, next) }.isFailure)
        assertEquals(1, Portfolio.export(work.drop(1), next).works.size)
        val hidden =
            shelf.copy(
                items = shelf.items.dropLast(1) + shelf.items.last().copy(protected = true),
                projects = listOf(paper),
            )
        val remaining = Portfolio.sources(hidden)
        assertTrue(runCatching { Portfolio.export(work, remaining) }.isFailure)
        assertEquals(1, Portfolio.export(work.drop(1), remaining).works.size)
        assertTrue(paper.copy(archived = true).researchLinks(shelf).isEmpty())
    }

    @Test
    fun defenseAnswersStayWithTheirPromptAndRecordConsultation() {
        val other = ClaimNote("另一种解释", text = "未测量开放时长")
        val doc = m.copy(draft = draft.copy(paragraphs = listOf(part, other)))
        val role = DefenseRoles.first()
        val q = part.question(role)
        val saved =
            doc.recordReply(part.id, role, q) { it.copy(reply = "抽样限制") }
                .recordReply(part.id, role, q) { it.copy(consulted = true) }
        assertEquals(1, saved.practice.size)
        assertEquals("抽样限制", saved.resumeReply()?.reply)
        assertTrue(saved.replyFor(part, DefenseRoles.last()) == null)
        assertTrue(saved.replyFor(other, role) == null)
        val updated = part.copy(heading = "新标题")
        assertTrue(saved.replyFor(updated, role) == null)
        val changed = saved.copy(draft = draft.copy(paragraphs = listOf(updated)))
        assertTrue(changed.resumeReply() == null)
        assertTrue(runCatching { changed.recordReply(part.id, role, q, true) { it } }.isFailure)
        val done = saved.recordReply(part.id, role, q, true) { it.copy(consulted = false) }
        assertTrue(done.resumeReply() == null)
        assertTrue(done.practice.single().consulted == true)
        assertTrue(!done.practice.single().pending)
        val legacy = Rehearsal(role, q, "旧回答", false, part.id)
        assertTrue(!legacy.pending && legacy.consulted == null)
    }

    @Test
    fun sourcesAffectFiguresAndRestoringDoesNotReauthorize() {
        val test = part.copy(links = part.links.dropLast(1))
        val doc = draft.copy(paragraphs = listOf(test, ClaimNote("计划", text = "下次继续")))
        val before =
            m.copy(draft = doc, runs = listOf(run.copy(links = listOf(part.links.last()))))
                .publish("第一版")
        val project = p.copy(manuscript = before.restore(0))
        val record = shelf.items.last()
        for (stale in
            listOf(
                record.copy(hidden = true),
                record.copy(privacyEpoch = 2),
                record.copy(protected = true),
                record.copy(version = 4),
            )) {
            val s = shelf.copy(items = shelf.items.dropLast(1) + stale)
            assertEquals(listOf(1), project.paperReview(s).blocked.map { it.number })
            assertTrue(runCatching { project.printable(s) }.isFailure)
        }
        assertFalse(
            project
                .copy(rounds = rows.dropLast(1) + rows.last().copy(edition = uid()))
                .paperReview(shelf)
                .allow,
        )
    }

    @Test
    fun approvedParagraphIsIndependentFromDraftAndCannotReviveLostReferences() {
        val authorPart = part.copy(text = "两个来源。\n分开核实。")
        val ownPart = ClaimNote("补充", text = "只留个人的工作稿。", links = listOf(rows[0].link("支持")))
        val note = m.copy(draft = draft.copy(paragraphs = listOf(authorPart, ownPart)))
        val saved = p.copy(manuscript = note.publish("签名版"))
        val untouched = shelf.copy(projects = listOf(saved))
        val offer = checkNotNull(saved.latestDiscussion(untouched, authorPart))
        assertEquals("两个来源。 分开核实。", offer.body)
        assertEquals(offer, offer.ref.offer(untouched))
        val altered =
            saved.copy(
                manuscript =
                    checkNotNull(saved.manuscript)
                        .copy(
                            draft = note.draft.change(authorPart.id) { it.copy(text = "后来又改的草稿。") },
                        ),
            )
        val changed = shelf.copy(projects = listOf(altered))
        assertTrue(offer.ref.offer(changed) == null)
        assertEquals(offer, offer.ref.offer(changed, latest = false))
        val hidden =
            untouched.copy(items = shelf.items.dropLast(1) + shelf.items.last().copy(hidden = true))
        assertTrue(offer.ref.offer(hidden, latest = false) == null)
        assertTrue(runCatching { saved.printable(hidden) }.isFailure)
        val limited = saved.printable(hidden, setOf(ownPart.id))
        assertEquals(listOf(2), limited.parts.map { it.number })
        assertEquals(listOf(1), limited.parts.single().references)
        assertTrue(
            limited.citations.size == 1 && "两个来源" !in limited.plain() && "2.25" !in limited.plain(),
        )
        for (only in listOf(setOf(authorPart.id), setOf(uid()), emptySet<String>())) {
            assertTrue(runCatching { saved.printable(hidden, only) }.isFailure)
        }
    }

    @Test
    fun withdrawalCoversRestoredInterviewAndAllDerivedOutputs() {
        val owner = Entry(question = "私密来源题名", source = "私密访谈原句。")
        val derived = shelf.items.last().copy(question = "恢复的访谈题名", upstream = listOf(owner.id))
        val independent = ClaimNote("无关段落", text = "保留可用记录", links = listOf(rows[0].link("支持")))
        val linked = part.copy(speak = "访谈讲稿不外传", reason = "仅供组内讨论")
        val note = m.copy(draft = draft.copy(paragraphs = listOf(linked, independent)))
        val project = p.copy(manuscript = note.publish("确认两段"))
        val before =
            shelf.copy(
                items = shelf.items.dropLast(1) + derived + owner,
                projects = listOf(project),
            )
        val invite = checkNotNull(project.latestDiscussion(before, linked))
        val work = project.researchLinks(before).map { it.credit("梳理引用关系", "独立完成") }
        assertEquals(2, work.size)
        val after = before.copy(items = before.items.dropLast(1) + owner.copy(protected = true))
        assertNull(invite.ref.offer(after, latest = false))
        assertTrue(runCatching { project.printable(after) }.isFailure)
        val only = project.printable(after, setOf(independent.id))
        assertTrue("保留可用记录" in only.plain())
        val refs = Portfolio.sources(after)
        assertTrue(runCatching { Portfolio.export(work, refs) }.isFailure)
        val file = Portfolio.export(work.drop(1), refs)
        val outputs =
            listOf(only.plain(), only.slides(), file.text(true), file.text(false), file.json())
        for (needle in
            listOf(
                "私密来源题名",
                "私密访谈原句",
                "恢复的访谈题名",
                "访谈讲稿不外传",
                "仅供组内讨论",
                linked.text,
                owner.id,
                derived.id,
            )) assertTrue(outputs.none { needle in it })
        assertFalse(portableRows(after).rows.containsKey("a/projects/" + project.id))
    }

    @Test
    fun keepsFailedWorkWithoutDroppingRepeatedObservations() {
        val z = run.inspect()
        assertEquals(6, z.before.n)
        assertEquals(3.0, z.before.median)
        assertEquals(4, z.after.n)
        assertEquals(2.5, z.after.median)
        assertEquals(2.25, z.after.average)
        assertEquals(listOf(1, 1, 1, 1), listOf(z.invalid, z.missing, z.repeats, z.candidates))
        assertEquals(0.0, z.rows.last().value)
        assertEquals(demo.data, z.rows.joinToString("\n") { it.raw })
        assertTrue(run.copy(why = "").issue().contains("排除"))
        val none = run.copy(raw = "a,NaN\nb,未披露\nc,=1+2", omitted = emptyList())
        assertNull(none.inspect().before.average)
        assertTrue(none.issue().contains("失败"))
        assertTrue(none.copy(failure = "故障").issue().isEmpty())
    }

    @Test
    fun changeOneParagraphAndKeepHistory() {
        val old = ClaimNote("解释", text = "入口的的排队时间")
        val saved = m.copy(draft = draft.copy(paragraphs = listOf(part, old))).publish("初稿")
        val delta =
            saved.draft
                .change(part.id) { it.revise("证明了", false) }
                .change(old.id) { it.revise("的的", true) }
        val v = saved.copy(draft = delta)
        assertEquals("解释 · 正文", saved.draft.diff(v.draft).single().first)
        val txt = p.copy(manuscript = v).printable(shelf).plain()
        assertTrue("入口的排队时间" in txt && "证明了" in txt)
        val latest = v.restore(0)
        assertEquals(3, latest.versions.size)
        assertEquals(saved.draft, latest.draft)
        val raw = codec.encodeToString(Manuscript.serializer(), latest)
        assertEquals(latest, codec.decodeFromString<Manuscript>(raw))
        val bad =
            m.copy(
                draft =
                    draft.copy(title = "</title><script>alert(1)</script>").change(part.id) {
                        it.copy(speak = "<img src=x>")
                    },
            )
        val deck = p.copy(manuscript = bad).printable(shelf).slides()
        assertTrue(
            "default-src" in deck && "&lt;img" in deck && "<script" !in deck && "<img" !in deck,
        )
    }
}
