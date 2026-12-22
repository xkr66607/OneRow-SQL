package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConfirmTargetFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val latest
        get() = store.shelf.value

    private lateinit var vm: StudyModel

    private fun db() = runBlocking(Dispatchers.IO) { store.db.snapshot() }

    @Before
    fun start() {
        Assume.assumeTrue(Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"))
        app.waitUntil(15000) { store.ready.value }
        vm = app.runOnIdle { ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(15000) { vm.contentReady }
        Assume.assumeTrue(vm.studio == null && vm.store === store)
    }

    private fun open(place: Place) {
        app.runOnIdle { vm.go(place) }
        app.waitForIdle()
    }

    private fun search(label: String, value: String) {
        val field =
            app.onNode(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        if (!field.isDisplayed()) field.performScrollTo()
        field.assertIsDisplayed().performTextReplacement(value)
        app.waitForIdle()
    }

    private fun tap(label: String, match: SemanticsMatcher = hasText(label)) {
        val button = match and hasClickAction()
        if (app.onAllNodes(button).fetchSemanticsNodes().isEmpty())
            app.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(button)
        app.tapVisible(app.onNode(button), label)
    }

    // Confirm dismisses its dialog before invoking the action. The selected ID must survive that.
    private fun cancelThenConfirm(
        title: String,
        yes: String,
        show: () -> Unit,
        unchanged: () -> Unit,
    ) {
        show()
        app.onNodeWithText(title).assertIsDisplayed()
        tap("取消")
        app.onNodeWithText(title).assertDoesNotExist()
        unchanged()
        show()
        app.onNodeWithText(title).assertIsDisplayed()
        tap(yes)
    }

    @Test
    fun deleteOnlySelectedBooklet() {
        Assume.assumeTrue(latest.booklets.isEmpty())
        fun paper(name: String) =
            Booklet(
                    book = "数学",
                    name = name,
                    mode = "考核",
                    rows = listOf(AnswerSlip(ReviewItem(uid(), "一加二", "3", "整数相加"), "3")),
                )
                .finish()
        val target = paper("周一自测")
        val keep = paper("周二自测")
        try {
            runBlocking {
                store.startBooklet(target)
                store.startBooklet(keep)
            }
            open(Place.BOOKLETS)
            cancelThenConfirm(
                "删除这份答卷？",
                "删除答卷",
                {
                    tap("周一自测", hasContentDescription("删除答卷 " + target.name))
                },
            ) {
                assertEquals(setOf(target, keep), db().booklets.toSet())
            }
            app.waitUntil(10000) { latest.booklets.none { it.id == target.id } }
            assertEquals(listOf(keep), db().booklets)
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking {
                listOf(target, keep).forEach { paper ->
                    if (latest.booklets.any { it.id == paper.id }) store.removeBooklet(paper.id)
                }
            }
        }
    }

    @Test
    fun deleteOnlySelectedPortfolioProof() {
        Assume.assumeTrue(latest.growth.works.isEmpty())
        fun proof(title: String) =
            Artifact(
                Statement(uid(), "整理材料", "2026 秋季", title, "本人整理", "", "独立完成", "", now(), now()),
                retained = true,
            )
        val target = proof("展签校对")
        val keep = proof("访谈记录")
        val ids = setOf(target.id, keep.id)
        try {
            runBlocking { store.journal { it.put(target).put(keep) } }
            open(Place.PORTFOLIO)
            search("查能力或贡献", target.report.title)
            cancelThenConfirm("删除这份证明？", "确认删除证明", { tap("删除证明") }) {
                val saved = db().growth
                assertEquals(setOf(target, keep), saved.works.toSet())
                assertTrue(saved.removed.none { it in ids })
            }
            app.waitUntil(10000) { target.id in latest.growth.removed }
            val saved = db().growth
            assertEquals(listOf(keep), saved.works)
            assertEquals(listOf(target.id), saved.removed.filter { it in ids })
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking {
                store.journal { g ->
                    g.copy(works = g.works.filterNot { it.id in ids }, removed = g.removed - ids)
                }
            }
        }
    }

    @Test
    fun removeOnlySelectedResourceAndItsMarks() {
        Assume.assumeTrue(latest.profile.resourceIndex == ResourceIndex())
        fun link(name: String, path: String) =
            SchoolLink(title = name, scope = "地理选修", url = "https://uni.example.edu/" + path)
        val target = link("西坡地貌剖面册", "profile")
        val keep = link("河流水文", "river")
        val other = ResourceIndex().add(keep).pin(keep.id).flag(keep.id, "需登录")
        val both = other.add(target).pin(target.id).flag(target.id, "需登录")
        try {
            runBlocking { store.settings { it.copy(resourceIndex = both) } }
            open(Place.SOURCES)
            search("跨库关键词", target.title)
            tap("记录访问情况")
            app.onNode(hasSetTextAction() and hasText(target.title)).assertIsNotFocused()
            cancelThenConfirm("移除本机入口？", "确认移除入口", { tap("移除入口") }) {
                assertEquals(both, db().profile.resourceIndex)
            }
            app.waitUntil(10000) { latest.profile.resourceIndex.links.none { it.id == target.id } }
            assertEquals(other, db().profile.resourceIndex)
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking {
                store.settings {
                    it.copy(resourceIndex = it.resourceIndex.drop(target.id).drop(keep.id))
                }
            }
        }
    }
}
