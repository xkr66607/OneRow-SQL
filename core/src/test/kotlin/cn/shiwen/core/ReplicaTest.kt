package cn.shiwen.core

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ReplicaTest {
    private val note = Entry(question = "两组为何不同", note = "分母不是同一批学生")

    private fun state(e: Entry) = Shelf(items = listOf(e))

    private fun checkpoint(r: Reconciled) = LibraryCheck(1, "", r.seen)

    @Test
    fun ordinaryCardAndConsentCannotLeakToOtherDevices() {
        val privateNote = Entry(question = "只在设备上出现", protected = true)
        val media = note.copy(id = uid(), source = "讲课片段", anchor = Anchor(recording = "private"))
        val report = note.copy(id = uid(), memo = "有待查证的假设", lastContext = "私人上下文")
        val shelf =
            Shelf(
                items = listOf(privateNote, media, report),
                profile = Profile(token = "模拟鉴权占位", gateway = "私有地址"),
                term = Term(draft = "未保存的通知"),
            )
        val plan = reconcileLibrary(shelf, emptyMap(), LibraryCheck())
        val raw = codec.encodeToString(ParcelRows(rows = plan.merged))
        assertEquals(1, plan.merged.size)
        for (value in
            listOf(
                privateNote.question,
                media.source,
                report.memo,
                report.lastContext,
                shelf.profile.token,
                shelf.profile.gateway,
                shelf.term.draft,
            )) assertFalse(raw.contains(value))
        val second = reconcileLibrary(Shelf(), plan.merged, LibraryCheck())
        assertEquals(report.copy(memo = "", lastContext = ""), second.next.items.single())
        val masked =
            reconcileLibrary(state(report.copy(protected = true)), plan.merged, checkpoint(plan))
        assertTrue(masked.merged.getValue("n/" + report.id).isEmpty())
        assertTrue(masked.next.items.single().protected)
    }

    @Test
    fun webRestoredParentsSurviveMobileProjection() {
        val source = Entry(question = "本人原文", source = "文字内容。")
        val child = Entry(question = "恢复副本", source = "文字内容。")
        val sent =
            reconcileLibrary(Shelf(items = listOf(note, source, child)), emptyMap(), LibraryCheck())
        val key = "n/" + child.id
        val raw = codec.parseToJsonElement(sent.merged.getValue(key)).jsonObject
        val web = buildJsonObject { put("restoredFrom", source.id) }
        val wire =
            JsonObject(
                raw +
                    mapOf(
                        "browser" to JsonPrimitive(web.toString()),
                        "mobile" to JsonPrimitive(""),
                    ),
            )
        val remote = sent.merged + (key to wire.toString())
        val got = reconcileLibrary(Shelf(), remote, LibraryCheck())
        val entry = checkNotNull(got.next.entry(child.id))
        assertEquals(setOf(source.id), entry.ownerIds())
        assertEquals(sent.merged.keys, portableRows(got.next).rows.keys)
        val missing = reconcileLibrary(Shelf(), remote - ("n/" + source.id), LibraryCheck())
        assertTrue(checkNotNull(missing.next.entry(child.id)).protected)
        assertEquals(setOf("n/" + note.id), portableRows(missing.next).rows.keys)
        val locked =
            got.next.copy(
                items =
                    got.next.items.map {
                        if (it.id == source.id) it.copy(protected = true) else it
                    },
            )
        val saved = reconcileLibrary(locked, remote, checkpoint(got))
        assertEquals("", saved.merged.getValue(key))
        assertTrue(saved.merged.getValue("n/" + note.id).isNotEmpty())
    }

    @Test
    fun changedEntryIsNotOverwrittenOnConflictOrAfterDeletion() {
        val original = state(note)
        val a = reconcileLibrary(original, emptyMap(), LibraryCheck())
        val b = reconcileLibrary(state(note.copy(note = "分母需注明时间")), a.merged, checkpoint(a))
        val edited = state(note.copy(note = "时间不在同一天"))
        val c = reconcileLibrary(edited, b.merged, checkpoint(a))
        val clash = c.conflicts.single()
        val both =
            reconcileLibrary(
                edited,
                b.merged,
                checkpoint(a),
                mapOf(clash.id to LibraryDecision(clash.stamp, LibraryChoice.BOTH)),
            )
        assertEquals(2, both.next.items.map { it.id }.distinct().size)
        val again = reconcileLibrary(both.next, both.merged, checkpoint(both))
        assertEquals(0, again.pushed + again.pulled)
        val deleted = reconcileLibrary(Shelf(), a.merged, checkpoint(a))
        assertTrue(reconcileLibrary(original, deleted.merged, checkpoint(a)).next.items.isEmpty())
        assertEquals(1, reconcileLibrary(edited, deleted.merged, checkpoint(a)).conflicts.size)
        assertEquals(1, reconcileLibrary(edited, deleted.merged, LibraryCheck()).conflicts.size)
    }

    @Test
    fun sharedWorkbooksRespectQuestionIdsAndSubmissionState() {
        val task = Todo("验算", "高等数学", "其他", "2026-12-22", basis = listOf(Basis()))
        val x =
            CourseDraft(
                course = "calculus",
                lesson = "12.3",
                version = "a",
                name = "验端点",
                form = "推演",
                items = listOf(ChosenItem("s:12.3:0", 0)),
            )
        val original =
            Shelf(term = Term(tasks = listOf(task)), workbook = Workbook(drafts = listOf(x)))
        val a = reconcileLibrary(original, mapOf("b/study" to "opaque"), LibraryCheck())
        val full =
            CourseSheet(
                id = x.id,
                course = x.course,
                lesson = x.lesson,
                version = x.version,
                name = x.name,
                form = x.form,
                results =
                    listOf(
                        CourseResult(
                            "s:12.3:0",
                            0,
                            "",
                            false,
                            "12.3",
                            "no",
                            "收敛吗",
                            1,
                            "是",
                            "否",
                            "看正端点",
                            "调和级数发散",
                        ),
                    ),
            )
        val changed = original.copy(workbook = Workbook(sheets = listOf(full)))
        val b = reconcileLibrary(changed, a.merged, checkpoint(a))
        val c = reconcileLibrary(original, b.merged, checkpoint(a))
        assertEquals(changed, c.next)
        assertEquals("opaque", c.merged.getValue("b/study"))
        val offline = original.copy(workbook = Workbook(drafts = listOf(x.copy(spent = 3600))))
        assertEquals(1, reconcileLibrary(offline, b.merged, checkpoint(a)).conflicts.size)
        val invalid = b.merged + ("w/exam/" + x.id to codec.encodeToString(full.copy(index = 9)))
        assertThrows(IllegalArgumentException::class.java) {
            reconcileLibrary(original, invalid, checkpoint(a))
        }
    }

    @Test
    fun chunkLabelsAndNonBmpLettersSurviveBoundaries() {
        val phrase = HandoffLock.create()
        val lock = HandoffLock(uid(), phrase)
        val data = "中".repeat(39999) + "🎓" + "♠".repeat(40002)
        val parts = splitLibrary(data)
        assertEquals(3, parts.size)
        val header = LibraryHead(1, uid(), parts.size)
        val boxes = parts.mapIndexed { i, text -> lock.seal(header.label(i), 1, text) }
        assertTrue(boxes.all { it.length in 44..180000 })
        assertEquals(
            data,
            boxes
                .mapIndexed { i, text -> lock.read(header.label(i), 1, text) }
                .joinToString("")
                .trimEnd(),
        )
        assertTrue(runCatching { lock.read(header.label(1), 1, boxes[0]) }.isFailure)
    }
}
