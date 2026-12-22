package cn.shiwen.study

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaperStatusFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val ins
        get() = InstrumentationRegistry.getInstrumentation()

    private val ctx
        get() = ins.targetContext

    private val store
        get() = Store.get(ctx)

    private val latest
        get() = store.shelf.value

    private lateinit var vm: StudyModel
    private val doi = "10.5555/focus.2"
    private val item = Entry(question = "资料片段", source = "SYNTH_PRIV 合成原句。")
    private val row =
        RoundNote(ref = Pinpoint.from(item), family = "演示来源", citation = Citation(year = "2025"))
    private val claim = ClaimNote("小结", text = "SYNTH_PRIV 保留原段。", links = listOf(row.link("支持")))
    private val manuscript =
        Manuscript(PaperDraft("原稿", author = "学生甲", paragraphs = listOf(claim))).publish("保留原样")
    private val project =
        Project(
            ActivityKind.INQUIRY,
            goal = "来源复核",
            rounds = listOf(row),
            documents = listOf(Pinpoint.from(item)),
            manuscript = manuscript,
        )
    private val vault
        get() = StatusVault(store.db, "device", project.id)

    private fun book() = runBlocking { vault.read() }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            app.waitUntil(20000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Missing " + m.description, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun see(s: String) = node(hasText(s, true))

    private fun hit(s: String) {
        val target = node(hasText(s) and hasClickAction())
        runCatching { target.performScrollTo() }
        app.waitForIdle()
        if (!target.isDisplayed()) {
            target.performScrollTo()
            app.waitForIdle()
        }
        target.assertIsDisplayed().assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun enter(value: String) {
        val label = hasText("公开 DOI")
        node(hasSetTextAction() and (label or hasAnyDescendant(label)))
            .performScrollTo()
            .performTextReplacement(value)
        app.waitForIdle()
    }

    private fun show() {
        app.runOnIdle { vm.go(Place.PROJECT, project.id, "paper/对照") }
        hit("论文状态复核")
        see("导入公开元数据 JSON")
    }

    private fun local(text: String, ready: String) {
        val resolver = ctx.contentResolver
        val name = "doi-fixture-" + uid()
        val props =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name + ".json")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, props))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(text.encodeToByteArray()) }
            val filter =
                IntentFilter(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addDataType("*/*")
                }
            val pick =
                ins.addMonitor(
                    filter,
                    Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)),
                    true,
                )
            try {
                hit("导入公开元数据 JSON")
                see(ready)
                assertEquals(1, pick.hits)
            } finally {
                ins.removeMonitor(pick)
            }
        } finally {
            val stored =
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
            check(uri.authority == MediaStore.AUTHORITY && stored.startsWith(name))
            assertEquals(1, resolver.delete(uri, null, null))
        }
    }

    private val json =
        """{"status":"ok","message-type":"work","message":{"DOI":"10.5555/focus.2","title":["公开题录"],"abstract":"DO_NOT_KEEP","indexed":{"date-time":"2026-04-03T00:00:00Z"},"updated-by":[{"DOI":"10.5555/note.8","type":"retraction","source":"publisher","updated":{"date-parts":[[2025,4,3]]}}]}}"""
    private var own = false

    @Before
    fun setup() {
        Assume.assumeTrue(
            "Synthetic API 29 or newer emulator only",
            Build.VERSION.SDK_INT >= 29 &&
                (Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk")),
        )
        app.waitUntil(20000) { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(20000) { vm.contentReady }
        Assume.assumeTrue(
            "Keep existing work",
            latest.projects.isEmpty() && latest.real.isEmpty() && vm.studio == null,
        )
        own = true
        runBlocking {
            store.insert(item)
            store.beginProject(project)
        }
    }

    @After
    fun clean() {
        if (!own) return
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        runBlocking {
            val b = vault.read()
            if (b.rows.isNotEmpty()) vault.write(b, emptyList())
            if (latest.projects.any { it.id == project.id }) store.removeProject(project.id)
            if (latest.entry(item.id) != null) store.delete(item.id)
        }
    }

    @Test
    fun reviewFilesAndWithdrawOriginal() {
        show()
        enter(doi)
        hit("本地关联 · 仅本项目 · 不指定依据")
        hit("依据 1 · 演示来源")
        hit("预览查询")
        see(PaperStatus.url(doi))
        hit("取消查询")
        assertTrue(book().rows.isEmpty())
        local(json.replace(doi, "10.5555/wrong"), "返回的 DOI 与预览不符")
        assertTrue(book().rows.isEmpty())
        local(json, "本篇收到撤稿通知")
        see("本机文件未经在线验证")
        see("本项目待查 · 1 段")
        assertFalse(book().rows.single().daily)
        hit("确认用这版作对照")
        hit("确认切换")
        app.waitUntil(12000) { book().rows.single().chosen > 0 }
        enter(doi)
        local(json.replace("updated-by", "update-to"), "本篇是更新通知")
        see("历史含撤稿")
        see("同一索引时间下的记录存在差异")
        hit("确认用这版作对照")
        hit("确认切换")
        val current = book().rows.single().copies.first().received
        app.waitUntil(12000) { book().rows.single().chosen == current }
        hit("历史与差异 · 2 版")
        hit("查看第 1 版")
        hit("回退到这版对照")
        hit("确认切换")
        app.waitUntil(12000) { book().rows.single().chosen != current }
        hit("核对第 1 段 · 直接引用")
        see(claim.text)
        hit("对照")
        hit("论文状态复核")
        see("本篇是更新通知")
        hit("核对依据 1")
        hit("撤回引用并归档原文")
        hit("确认撤回")
        see("原件受限、变更或已撤回")
        hit("论文状态复核")
        see("原依据已变更、缺失或受限")
        app.onNode(hasText(doi)).assertDoesNotExist()
        hit("移除此条跟踪")
        hit("确认移除跟踪")
        app.waitUntil(12000) { book().rows.isEmpty() }
    }

    @Test
    fun separateRecordsAndUnsubscribe() {
        val original = book()
        // Future check is not due. The default suite makes no network call.
        val fake =
            WatchedPaper(doi, daily = true)
                .received(PaperStatus.parse(json.toByteArray(), doi), true, now())
        runBlocking {
            vault.write(original, listOf(fake))
            assertTrue(StatusVault(store.db, "test-" + uid(), project.id).read().rows.isEmpty())
            assertTrue(StatusVault(store.db, "device", uid()).read().rows.isEmpty())
            assertFalse(portableRows(store.db.snapshot()).rows.values.any { it.contains(doi) })
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { vault.write(original, emptyList()) }
        }
        show()
        see("前台每日复核")
        hit("退订每日复核")
        see("未订阅")
        assertFalse(book().rows.single().daily)
        hit("移除此条跟踪")
        hit("确认移除跟踪")
        app.waitUntil(12000) { book().rows.isEmpty() }
        // Optional independent live acceptance probe, fixed public example only.
        if (InstrumentationRegistry.getArguments().getString("paperStatusPublic") == "1") {
            enter("10.1016/s0140-6736(97)11096-0")
            hit("预览查询")
            hit("确认本次查询")
            app.waitUntil(22000) { book().rows.isNotEmpty() }
            val real = book().rows.single()
            assertTrue("Crossref: " + real.issue, real.success > 0)
            see("本篇收到更正通知")
            see("本篇收到撤稿通知")
        }
    }
}
