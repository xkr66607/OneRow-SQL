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
class AccountSpaceFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: StudyModel

    private fun until(fn: () -> Boolean) = app.waitUntil(14000, fn)

    private fun node(match: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(match).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError(
                "No matching control on " + vm.route.place + " " + match.description,
                t,
            )
        }
        val n = app.onAllNodes(match).onFirst()
        runCatching { n.performScrollTo() }
        return n
    }

    private fun hit(label: String) {
        node(hasText(label) and hasClickAction()).assertIsDisplayed().performClick()
        app.waitForIdle()
    }

    private fun field(label: String, value: String) {
        node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
            .assertIsDisplayed()
            .performTextReplacement(value)
        app.waitForIdle()
    }

    private fun toggle(label: String) {
        node(hasContentDescription(label) and hasClickAction()).assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun start(place: Place, id: String = "", extra: String = "") {
        app.runOnIdle { vm.go(place, id, extra) }
        app.waitForIdle()
    }

    @Test
    fun cancelPendingSignInAndKeepLocalCourses() {
        Assume.assumeTrue(Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"))
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        until { vm.contentReady && vm.store.ready.value }
        Assume.assumeTrue(vm.studio == null && !LectureService.state.value.busy)
        val local = vm.store
        start(Place.STUDIO)
        hit("先不登录，去找课")
        until { vm.route.place == Place.COURSES }
        start(Place.STUDIO)
        field("共读服务地址", "https://learn.example.org/?invite=unknown")
        node(hasText("地址里不能有", substring = true))
        // This loopback listener deliberately sends no answer during the request.
        val address = java.net.InetAddress.getByName("127.0.0.1")
        java.net.ServerSocket(0, 1, address).use { server ->
            server.soTimeout = 3500
            val target = "http://127.0.0.1:" + server.localPort
            field("共读服务地址", target + "/#/studio")
            field("个人账号", "campus5")
            field("独立密码", HandoffLock.create())
            toggle("我信任此服务")
            hit("登录服务")
            server.accept().use { delayed ->
                assertTrue(delayed.inetAddress.isLoopbackAddress)
                node(hasText(target))
                hit("取消等待")
                node(hasText("已停止等待", substring = true))
                node(hasText("登录服务") and hasClickAction()).assertIsNotEnabled()
            }
            field("共读服务地址", target)
            toggle("我信任此服务")
            node(hasText("登录服务") and hasClickAction()).assertIsNotEnabled()
            assertNull(vm.studio)
            assertSame(local, vm.store)
            app.runOnIdle { vm.home(Place.COURSES) }
        }
    }

    @Test
    fun independentLocalStoresAndAnExplicitGuestChoice() {
        val args = InstrumentationRegistry.getArguments()
        val port = args.getString("spacePort")?.toIntOrNull() ?: 0
        Assume.assumeTrue("Use web/tests/account_device.py", port in 1024..65535)
        Assume.assumeTrue(Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"))
        val endpoint = "http://127.0.0.1:" + port
        val enrollment = requireNotNull(args.getString("spaceJoin"))
        val password = HandoffLock.create()
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        until { vm.contentReady && vm.store.ready.value }
        Assume.assumeTrue(vm.studio == null && !LectureService.state.value.busy)
        val device = vm.store
        val before = device.shelf.value.workbook

        fun sign(n: Int, registration: Boolean = false, personal: Boolean = false) {
            start(Place.STUDIO)
            field("共读服务地址", if (registration) endpoint + "/#/studio" else endpoint)
            if (registration) {
                hit("注册")
                field("服务注册口令", enrollment)
                field("组内称呼", "试课" + n)
            }
            field("个人账号", "space-test-" + n)
            field("独立密码", password)
            if (personal) toggle("沿用本机库（仅个人设备）")
            toggle("我信任此服务")
            hit(if (registration) "创建个人账号" else "登录服务")
            until { vm.studio != null }
            assertEquals(personal, vm.store === device)
            assertEquals(personal, vm.store.db.fileScope.isEmpty())
            node(hasText(if (personal) "正在沿用本机库" else "独立账号库 · 退出后切回本机"))
        }
        fun leave(offline: Boolean = false) {
            start(Place.STUDIO, "device")
            hit(if (offline) "离线清除当前凭据" else "退出本机登录")
            until { vm.studio == null && vm.store === device }
            assertEquals(before, vm.store.shelf.value.workbook)
            assertEquals(1, vm.stack.size)
            assertEquals(Place.STUDIO, vm.route.place)
        }
        val one = "窗边日照秋季 672"
        val two = "二号楼坡道测绘 124"
        fun save(value: String) {
            assertTrue(vm.store.shelf.value.workbook.notes.isEmpty())
            start(Place.SEMESTER, "calculus", "1.10")
            field("写下条件或还没想明白的地方", value)
            until { vm.store.shelf.value.workbook.notes.singleOrNull()?.body == value }
            assertEquals(
                value,
                runBlocking(Dispatchers.IO) { vm.store.db.snapshot().workbook.notes.single().body },
            )
        }
        try {
            sign(1, true)
            save(one)
            val spaceA = vm.store.db.fileScope
            leave()
            sign(2, true)
            assertNotEquals(spaceA, vm.store.db.fileScope)
            save(two)
            leave(true)
            sign(1)
            assertEquals(spaceA, vm.store.db.fileScope)
            start(Place.SEMESTER, "calculus", "1.10")
            node(hasText(one))
            app.onAllNodes(hasText(two, true)).assertCountEquals(0)
            leave()
            sign(2)
            assertEquals(two, vm.store.shelf.value.workbook.notes.single().body)
            leave()
            val marker = "本机带入 " + uid().take(8)
            val memo =
                LessonMemo(course = "calculus", version = "fixture", lesson = "1.10", body = marker)
            try {
                runBlocking { device.workbook { it.copy(notes = listOf(memo) + it.notes) } }
                sign(3, true)
                hit("自动同步学习库")
                hit("从本机带入一门课")
                val label = vm.semesters.first { it.id == "calculus" }.title
                hit(label)
                hit("取消带入")
                assertTrue(vm.store.shelf.value.workbook.notes.isEmpty())
                hit("从本机带入一门课")
                hit(label)
                hit("复核本节批注")
                node(hasText(marker, true))
                hit("确认复制到当前账号")
                until { vm.store.shelf.value.workbook.notes.any { it == memo } }
                node(hasText("本机原件保留", true))
                hit("从本机带入一门课")
                hit(label + " · 账号库已有")
                node(hasText("未覆盖已有进度", true))
                assertEquals(1, vm.store.shelf.value.workbook.notes.count { it.id == memo.id })
                assertEquals(emptyList<CourseJoin>(), vm.store.shelf.value.workbook.joins)
                assertTrue(vm.store.shelf.value.items.isEmpty())
                assertNull(vm.studio?.library)
            } finally {
                runBlocking {
                    device.workbook { it.copy(notes = it.notes.filterNot { x -> x.id == memo.id }) }
                }
            }
            leave()
            sign(1, personal = true)
            assertEquals(before, vm.store.shelf.value.workbook)
            leave()
        } finally {
            app.runOnIdle {
                vm.studio?.let { vm.leaveStudio(it) }
                vm.home()
            }
            assertEquals(before, device.shelf.value.workbook)
        }
    }
}
