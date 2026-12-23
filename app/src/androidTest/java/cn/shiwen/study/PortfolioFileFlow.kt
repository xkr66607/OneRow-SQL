package cn.shiwen.study

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** M16/F20. Simulate only the picker result. The app writes and reopens actual content URIs. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class PortfolioFileFlow {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val ins
        get() = InstrumentationRegistry.getInstrumentation()

    private val ctx
        get() = ins.targetContext

    private val resolver
        get() = ctx.contentResolver

    private val store
        get() = Store.get(ctx)

    private val journal
        get() = store.shelf.value.growth

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        app.waitForIdle()
        if (app.onAllNodes(m).fetchSemanticsNodes().isEmpty())
            runCatching {
                app.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(m)
            }
        app.waitUntil(15000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        return app.onAllNodes(m).onFirst()
    }

    private fun hit(label: String) =
        app.tapVisible(node(hasText(label) and hasClickAction()), label)

    private fun toggle(label: String) =
        app.tapVisible(node(hasContentDescription(label) and hasClickAction()), label)

    private fun pending(use: (Uri) -> Unit) {
        val prefix = "shiwen-folio-" + uid()
        val props =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$prefix.swfolio")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, props))
        try {
            use(uri)
        } finally {
            val name =
                checkNotNull(
                        resolver.query(
                            uri,
                            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                            null,
                            null,
                            null,
                        ),
                    )
                    .use {
                        check(it.moveToFirst())
                        it.getString(0)
                    }
            check(uri.authority == MediaStore.AUTHORITY && name.startsWith(prefix))
            assertEquals(1, resolver.delete(uri, null, null))
            assertTrue("Unexpected file extension: $name", name.endsWith(".swfolio"))
        }
    }

    private fun pick(action: String, button: String, uri: Uri, verify: () -> Unit) {
        val filter =
            IntentFilter(action).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                addDataType(
                    if (action == Intent.ACTION_CREATE_DOCUMENT) "application/octet-stream"
                    else "*/*",
                )
            }
        val monitor =
            ins.addMonitor(
                filter,
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)),
                true,
            )
        try {
            hit(button)
            verify()
            assertEquals(1, monitor.hits)
        } finally {
            ins.removeMonitor(monitor)
        }
    }

    private fun export(mine: Statement, excluded: List<String>) {
        toggle("选入 " + mine.title)
        hit("预览所选 1 条")
        toggle("简历节选")
        val expected = FolioFile("shiwen-growth-v1", listOf(mine))
        val expectedBytes = expected.json().encodeToByteArray()
        pending { uri ->
            pick(Intent.ACTION_CREATE_DOCUMENT, "下载个人档案", uri) {
                var data = byteArrayOf()
                app.waitUntil(15000) {
                    data = checkNotNull(resolver.openInputStream(uri)).use { it.limited(16384) }
                    data.size >= expectedBytes.size
                }
                val raw = data.decodeToString(throwOnInvalidSequence = true)
                for (value in excluded) assertFalse(raw.contains(value))
                assertEquals(expected, Portfolio.read(raw))
                assertArrayEquals(expectedBytes, data)
            }
        }
        hit("关闭")
    }

    private fun merge(uri: Uri, add: Boolean) {
        pick(Intent.ACTION_OPEN_DOCUMENT, "选择档案文件", uri) {
            val counts = if (add) "可添加 1 条 · 已有或已删 0 条" else "可添加 0 条 · 已有或已删 1 条"
            node(hasText(counts + " · 内容冲突 0 条")).assertExists()
            if (add) hit("确认导入档案")
            else {
                node(hasText("确认导入档案") and hasClickAction()).assertIsNotEnabled()
                hit("取消")
            }
        }
    }

    private fun importAndRemove(remote: Statement) {
        val local = journal
        val incoming = Artifact(remote, imported = true)
        pending { uri ->
            val data = FolioFile("shiwen-growth-v1", listOf(remote)).json().encodeToByteArray()
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(data) }
            merge(uri, true)
            app.waitUntil(15000) { journal.works.firstOrNull() == incoming }
            val imported = local.copy(works = listOf(incoming) + local.works)
            assertEquals(imported, journal)
            merge(uri, false)
            assertEquals(imported, journal)

            // Filter to the just-imported row before touching the destructive control.
            val label = hasText("查能力或贡献")
            node(hasSetTextAction() and (label or hasAnyDescendant(label)))
                .performScrollTo()
                .performTextReplacement(remote.title)
            node(hasText(remote.role)).assertExists()
            node(hasText("导入记录 · 请重核本人贡献与原件")).assertExists()
            app.onAllNodes(hasContentDescription("选入 " + remote.title)).assertCountEquals(0)
            val delete = hasText("删除证明") and hasClickAction()
            node(delete)
            app.onAllNodes(delete).assertCountEquals(1)
            hit("删除证明")
            hit("确认删除证明")
            app.waitUntil(15000) { remote.id in journal.removed }
            // The filtered lazy list can still be replacing the deleted row. Check its
            // visible empty state before the same file is selected again.
            node(hasText("没有对应经历。可补录自己的贡献或沿学习路线提交成果。"))
                .performScrollTo()
                .assertIsDisplayed()
            app.onAllNodes(hasText(remote.role)).assertCountEquals(0)
            merge(uri, false)
            val deleted = local.copy(removed = local.removed + remote.id)
            assertEquals(deleted, journal)
            val saved = runBlocking(Dispatchers.IO) { store.db.snapshot().growth }
            assertEquals(deleted.works.associateBy { it.id }, saved.works.associateBy { it.id })
            assertEquals(deleted.removed, saved.removed)
        }
    }

    private fun report(title: String, role: String, by: String) =
        Statement(uid(), "整理证据", "2026 秋季", title, role, "复查" + title, "独立完成", by, now(), now())

    @Test
    fun selectedFileAndDeletedImport() {
        assumeTrue(ctx.packageName == "cn.shiwen.study.debug" && Build.HARDWARE == "ranchu")
        val vm = app.runOnIdle { ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(20000) { store.ready.value && vm.contentReady }
        val original = journal
        assumeTrue(
            "Guest only, no existing portfolio entries",
            vm.studio == null && original.works.isEmpty(),
        )
        val row =
            CourseResult(
                "t:n",
                0,
                "原始答句",
                false,
                "lesson",
                "yes",
                "内部原题",
                1,
                "提交记录",
                "内部参考",
                "批注原稿",
                "讲评",
            )
        val sheet =
            CourseSheet(
                course = "calculus",
                version = "v2",
                lesson = "lesson",
                name = "内部答卷",
                form = "quiz",
                results = listOf(row),
            )
        val mine = report("步行距离估算", "重算四个区间的累积路程", "模拟作者甲")
        val personal = report("访谈编码底稿", "仅供本人查阅的逐字稿分段", "私有署名乙")
        val remote = report("轮渡样线校对", "复查各站间距与样线比例", "模拟作者丙")
        val proof = Workbook(sheets = listOf(sheet)).courseProofs().single()
        val ids = setOf(mine.id, personal.id, remote.id)
        check(
            ids.size == 3 &&
                original.removed.none { it in ids } &&
                original.routes.none { it.id in ids },
        )
        check(store.shelf.value.workbook.sheets.none { it.id == sheet.id })
        try {
            runBlocking {
                store.workbook { it.copy(sheets = listOf(sheet) + it.sheets) }
                store.journal {
                    it.put(Artifact(personal, retained = true)).put(Artifact(mine, ref = proof.ref))
                }
            }
            app.runOnIdle { vm.go(Place.PORTFOLIO) }
            node(hasContentDescription("选入 " + personal.title)).assertIsOff()
            export(
                mine,
                listOf(
                    personal.id,
                    personal.title,
                    personal.role,
                    personal.by,
                    personal.review,
                    sheet.id,
                    sheet.name,
                    row.question,
                    row.answer,
                    "原始答句",
                ),
            )
            importAndRemove(remote)
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking {
                store.journal { g ->
                    g.copy(
                        works = g.works.filterNot { it.id in ids },
                        removed = g.removed - remote.id,
                    )
                }
                store.workbook { w -> w.copy(sheets = w.sheets.filterNot { it.id == sheet.id }) }
            }
            assertEquals(original, journal)
            assertTrue(store.shelf.value.workbook.sheets.none { it.id == sheet.id })
        }
    }
}
