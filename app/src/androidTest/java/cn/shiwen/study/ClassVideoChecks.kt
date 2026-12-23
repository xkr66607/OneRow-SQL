package cn.shiwen.study

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClassVideoChecks {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val test = InstrumentationRegistry.getInstrumentation()
    private val ctx
        get() = test.targetContext

    private val store
        get() = Store.get(ctx)

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            val longClass =
                (InstrumentationRegistry.getArguments().getString("cameraSeconds")?.toIntOrNull()
                    ?: 0) > 120
            app.waitUntil(if (longClass) 180000 else 20000) {
                app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            throw AssertionError("Missing: " + m.description, e)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun see(text: String) = node(hasText(text, substring = true))

    private fun hit(text: String) {
        val n = node(hasText(text) and hasClickAction() and isEnabled())
        runCatching { n.performScrollTo() }
        n.assertIsDisplayed().performClick()
    }

    private fun toggle(label: String) {
        val n = node(hasContentDescription(label))
        if (!n.isDisplayed()) n.performScrollTo()
        n.assertIsDisplayed().performClick()
    }

    private fun field(label: String, value: String) {
        val n = node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        n.performScrollTo().performTextReplacement(value)
    }

    private fun viewModel(): StudyModel {
        app.waitUntil(20000) { store.ready.value }
        lateinit var vm: StudyModel
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(30000) { vm.contentReady }
        return vm
    }

    @Test
    fun clipBoundariesAndSceneCandidates() {
        val after = VideoBookmark(uid(), 2600, "疑问", 3, "")
        val media = VideoSegment(after.part, false, duration = 30000, capturedMs = 26000)
        val aligned = media.align(after)
        assertEquals(3000L, aligned.at)
        assertEquals(2600L, aligned.capturedAt)
        assertEquals(aligned, media.align(aligned))
        assertEquals(after, media.copy(capturedMs = null).align(after))
        assertTrue(VideoLecture("双时钟", parts = listOf(media)).timingWarning)
        assertEquals(Clip(0, 30000), after.copy(at = 48000).window(30000))
        assertEquals(Clip(18000, 108000), after.copy(at = 78000).window(220000))
        assertEquals(Clip(0, 9000), after.window(9000))
        assertEquals(Clip(800, 3200), after.copy(range = Clip(800, 3200)).window(9000))
        assertEquals(Clip(1499, 1500), after.copy(range = Clip(1700, 4500)).window(1500))
        assertEquals(0L, videoRemaining(VIDEO_RESERVE, 0, false))
        assertEquals(0L, videoRemaining(100, 0, true))
        assertTrue(videoRemaining(180000000L, 0, true) < videoRemaining(180000000L, 0, false))
        val dark = IntArray(960)
        val flicker = IntArray(960) { 7 }
        val writing = IntArray(960) { if (it % 3 == 0) 240 else 0 }
        assertFalse(changedBoard(dark, flicker))
        assertTrue(changedBoard(dark, writing))
        assertFalse(enoughContrast(flicker))
        assertTrue(enoughContrast(writing))
    }

    @Test
    fun archiveRejectsStaleWritesAndKeepsTruncatedDataReadable() {
        val label = "class-check-" + uid()
        val db = Vault(ctx, label)
        val archive = VideoArchive(db, ctx)
        val original = VideoLecture("测试 · 未完成的课堂")
        val segment = VideoSegment(audio = false)
        val box = cn.shiwen.core.Box(0.3f, 0.1f, 0.2f, 0.4f)
        val marker = VideoBookmark(segment.id, 800, "重点", 4, "测试用", box = box)
        val file = archive.raw(segment)
        val data = ByteArray(560123) { (it % 191).toByte() }
        try {
            runBlocking {
                val v = archive.begin(original, segment)
                assertTrue(runCatching { archive.deleteAll() }.isFailure)
                file.writeBytes(data)
                archive.update(v.withMark(marker), marker.id to byteArrayOf(1, 2, 3))
                assertTrue(runCatching { archive.update(v) }.isFailure)
                val ended = archive.finish(v.id)
                assertFalse(file.exists())
                assertFalse(ended.ended)
                val part = ended.parts.single()
                assertTrue(part.sealed)
                assertEquals(data.size.toLong(), part.bytes)
                assertTrue(part.reason.contains("不完整"))
                val reopened = VideoArchive(db, ctx)
                assertEquals(ended, reopened.list().single())
                assertEquals(box, reopened.list().single().marks.single().box)
                assertTrue(
                    runCatching { ended.withMark(marker.copy(box = box.copy(w = 1f))).validate() }
                        .isFailure,
                )
                reopened.source(part).use { source ->
                    val block = ByteArray(8000)
                    assertEquals(8000, source.readAt(260000, block, 0, 8000))
                    assertArrayEquals(data.copyOfRange(260000, 268000), block)
                    assertEquals(3, source.readAt(data.size - 3L, block, 0, 8))
                    assertEquals(-1, source.readAt(data.size.toLong(), block, 0, 1))
                }
                assertTrue(runCatching { reopened.delete(v) }.isFailure)
                var notesRemoved = false
                assertTrue(
                    runCatching { reopened.deleteReviewed(listOf(v), true) { notesRemoved = true } }
                        .isFailure,
                )
                assertTrue(
                    runCatching {
                        reopened.deleteReviewed(emptyList(), true) { notesRemoved = true }
                    }
                        .isFailure,
                )
                assertFalse(notesRemoved)
                assertEquals(ended, reopened.list().single())
                reopened.deleteAll()
                assertTrue(reopened.list().isEmpty())
                assertTrue(runCatching { db.read("class-still/" + marker.id) }.isFailure)
                assertTrue(runCatching { db.read("class-footage/" + part.id) }.isFailure)
            }
        } finally {
            runBlocking { runCatching { archive.finish(original.id) } }
            db.close()
            val target = ctx.getDatabasePath("$label.db")
            check(
                target.canonicalFile.parentFile ==
                    ctx.getDatabasePath("study.db").canonicalFile.parentFile,
            )
            check(target.name.startsWith("class-check-"))
            ctx.deleteDatabase(target.name)
            java.security.KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("cn.shiwen.vault.v1.$label")
            }
        }
    }

    @Test fun timerOnlyCreatesProtectedNotesWithoutAnyRecording() = checkTextNote()

    private fun checkTextNote() {
        val vm = viewModel()
        val title = "测试 · 文字计时 " + uid().take(8)
        val permissions = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        val before = permissions.map(ctx::checkSelfPermission)
        try {
            app.runOnIdle { vm.go(Route(Place.LIVE, opt = "video-notes", incoming = title)) }
            field("随手记", "测试 · 时间戳")
            hit("这里没听懂")
            app.waitUntil(9000) { store.shelf.value.items.any { it.course == title } }
            val made = store.shelf.value.items.single { it.course == title }
            assertTrue(made.protected)
            assertTrue(made.anchor.recording.isEmpty())
            assertFalse(LectureService.state.value.busy)
            assertEquals(before, permissions.map(ctx::checkSelfPermission))
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking {
                store.shelf.value.items
                    .filter { it.course == title }
                    .forEach { store.delete(it.id) }
            }
        }
    }

    // Optional fixtures run on a test-only Android 15 emulator. They never touch the
    // release package, and the default suite does not modify system thermal state.
    private fun requireTestDevice() {
        check(ctx.packageName == "cn.shiwen.study.debug")
        check(Build.HARDWARE == "ranchu" && Build.VERSION.SDK_INT == 35)
    }

    private fun deniedPermission(vm: StudyModel, denyCamera: Boolean) {
        requireTestDevice()
        val camera =
            if (denyCamera) PackageManager.PERMISSION_DENIED else PackageManager.PERMISSION_GRANTED
        assertEquals(camera, ctx.checkSelfPermission(Manifest.permission.CAMERA))
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO),
        )
        val title = "测试 · 拒绝权限 " + uid().take(8)
        val ui = test.uiAutomation
        val info = ui.serviceInfo
        val flags = info.flags
        try {
            info.flags =
                flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            ui.serviceInfo = info
            app.runOnIdle { vm.go(Route(Place.LIVE, opt = "video", incoming = title)) }
            toggle("同时录音")
            toggle("课堂允许且相关人员已同意")
            hit("预览取景")
            app.waitUntil(12000) {
                val dialog = ui.rootInActiveWindow ?: return@waitUntil false
                val name = dialog.packageName?.toString()
                if (
                    name != "com.android.permissioncontroller" &&
                        name != "com.google.android.permissioncontroller"
                )
                    return@waitUntil false
                val button =
                    listOf(
                            "com.android.permissioncontroller",
                            "com.google.android.permissioncontroller",
                        )
                        .firstNotNullOfOrNull { prefix ->
                            dialog
                                .findAccessibilityNodeInfosByViewId(
                                    prefix + ":id/permission_deny_button",
                                )
                                .firstOrNull { it.isVisibleToUser && it.isEnabled }
                        }
                button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            see(if (denyCamera) "相机没有授权，未申请麦克风" else "麦克风没有授权，相机未开启")
            app.onNodeWithText("开始录像").assertDoesNotExist()
            assertEquals(camera, ctx.checkSelfPermission(Manifest.permission.CAMERA))
            assertEquals(
                PackageManager.PERMISSION_DENIED,
                ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO),
            )
            assertTrue(
                runBlocking { VideoArchive(store.db, ctx).list().none { it.title == title } },
            )
        } finally {
            info.flags = flags
            ui.serviceInfo = info
            app.runOnIdle { vm.home() }
        }
        checkTextNote()
    }

    private fun emulateHighTemperature() {
        requireTestDevice()
        val power = ctx.getSystemService(PowerManager::class.java)
        fun thermal(command: String): String {
            val fd = test.uiAutomation.executeShellCommand(command)
            return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use {
                it.readText()
            }
        }
        val before = thermal("dumpsys thermalservice")
        check(
            "IsStatusOverride: false" in before &&
                power.currentThermalStatus == PowerManager.THERMAL_STATUS_NONE,
        )
        try {
            thermal("cmd thermalservice override-status 3")
            app.waitUntil(5000) { power.currentThermalStatus == PowerManager.THERMAL_STATUS_SEVERE }
            see("设备温度过高")
        } finally {
            thermal("cmd thermalservice reset")
            app.waitUntil(5000) { power.currentThermalStatus == PowerManager.THERMAL_STATUS_NONE }
            check("IsStatusOverride: false" in thermal("dumpsys thermalservice"))
        }
    }

    /** Requires an emulator explicitly started with a virtual rear camera and silent audio. */
    @Test
    fun virtualCameraBackgroundRecovery() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(
            "Emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        Assume.assumeTrue(
            args.getString("virtualCamera") == "true" && args.getString("silentMic") == "true",
        )
        val vm = viewModel()
        val archive = VideoArchive(store.db, ctx)
        val fixture = args.getString("classEvent")
        if (fixture == "denyCamera" || fixture == "denyMic")
            return deniedPermission(vm, fixture == "denyCamera")
        val hot = fixture == "thermal"
        val title = "测试 · 前后台 " + uid().take(8)
        if (
            ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
        )
            test.uiAutomation.grantRuntimePermission(ctx.packageName, Manifest.permission.CAMERA)
        val micBefore = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        try {
            app.runOnIdle { vm.go(Route(Place.LIVE, opt = "video", incoming = title)) }
            toggle("课堂允许且相关人员已同意")
            hit("预览取景")
            hit("开始录像")
            see("正在录像")
            SystemClock.sleep(1800)
            hit("这里没听懂")
            see("已记下")
            if (hot) emulateHighTemperature()
            else {
                app.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                SystemClock.sleep(1200)
                app.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            }
            see("重新预览，准备继续")
            val v = runBlocking { archive.list().single { it.title == title } }
            val part = v.parts.single()
            assertFalse(v.ended)
            assertFalse(part.audio)
            assertTrue(part.sealed && part.bytes > 0)
            assertEquals(micBefore, ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
            if (hot) assertTrue(part.reason.contains("温度过高"))
            else assertTrue(part.reason.contains("前台") || part.reason.contains("中断"))
            archive.source(part).use { data ->
                val media = MediaExtractor()
                try {
                    media.setDataSource(data)
                    assertEquals(1, media.trackCount)
                    assertTrue(
                        media
                            .getTrackFormat(0)
                            .getString(MediaFormat.KEY_MIME)
                            ?.startsWith("video/") == true,
                    )
                } finally {
                    media.release()
                }
            }
            app.runOnIdle { vm.home() }
            // Restore a recording whose former notebook entry has already been removed.
            val stale = v.marks.first { it.type == "疑问" }
            runBlocking {
                archive.update(
                    v.copy(
                        marks =
                            v.marks.map {
                                if (it.id == stale.id) it.copy(entries = listOf(uid())) else it
                            },
                    ),
                )
            }
            app.runOnIdle { vm.go(Place.LIVE, v.id, "video-review") }
            see("上次录制未完成")
            hit("回放选段")
            see("暂停回看")
            hit("删除这处标记")
            hit("确认删除标记")
            app.waitUntil(10000) {
                runBlocking {
                    archive.list().single { it.id == v.id }.marks.none { it.id == stale.id }
                }
            }
            hit("删除这节录像")
            hit("确认删除录像")
            app.waitUntil(10000) { runBlocking { archive.list().none { it.id == v.id } } }
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking {
                repeat(20) {
                    val leftover =
                        archive.list().firstOrNull { it.title == title } ?: return@runBlocking
                    if (runCatching { archive.delete(leftover) }.isSuccess) return@runBlocking
                    kotlinx.coroutines.delay(250)
                }
            }
        }
    }

    private fun logParts(archive: VideoArchive, v: VideoLecture) {
        for ((i, part) in v.parts.withIndex()) {
            archive.source(part).use { data ->
                val media = MediaExtractor()
                try {
                    media.setDataSource(data)
                    val tracks =
                        (0 until media.trackCount).joinToString { j ->
                            val format = media.getTrackFormat(j)
                            val us =
                                if (format.containsKey(MediaFormat.KEY_DURATION))
                                    format.getLong(MediaFormat.KEY_DURATION)
                                else 0L
                            "${format.getString(MediaFormat.KEY_MIME)}=${us / 1000}"
                        }
                    val at = v.marks.filter { it.part == part.id }.lastOrNull()?.at
                    android.util.Log.i(
                        "ClassDuration",
                        "part=${i + 1} bytes=${part.bytes} reason=${part.reason} wall=${part.capturedMs} ms=${part.duration} latest=${at} $tracks",
                    )
                } finally {
                    media.release()
                }
            }
        }
    }

    @Test
    fun virtualSegmentAndLowSpace() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(
            "Emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        Assume.assumeTrue(
            args.getString("virtualCamera") == "true" && args.getString("silentMic") == "true",
        )
        viewModel()
        val archive = VideoArchive(store.db, ctx)
        val title = "测试 · 分段 " + uid().take(8)
        for (permission in listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) {
            if (ctx.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED)
                test.uiAutomation.grantRuntimePermission(ctx.packageName, permission)
        }
        val target = args.getString("segmentCount")?.toIntOrNull()?.coerceIn(2, 8) ?: 2
        val segment = (if (target > 2) 390L else 160L) * 1024L
        var bytes = VIDEO_RESERVE - 1
        val camera = ClassCamera(ctx, archive, null, capacity = { bytes }, segmentBytes = segment)
        lateinit var texture: android.view.TextureView
        try {
            app.runOnIdle {
                camera.preview(true)
                assertTrue(camera.message.contains("空间不足"))
                assertEquals(CameraStage.IDLE, camera.stage)
                bytes = VIDEO_RESERVE + 400000000
                camera.preview(true)
                texture = android.view.TextureView(app.activity)
                app.activity.addContentView(texture, android.view.ViewGroup.LayoutParams(480, 640))
                camera.attach(texture)
            }
            app.waitUntil(18000) { camera.stage == CameraStage.PREVIEW }
            app.runOnIdle { camera.start(title) }
            app.waitUntil(16000) { camera.stage == CameraStage.LIVE }
            SystemClock.sleep(1100)
            app.runOnIdle { assertTrue(camera.mark("疑问", "第一段")) }
            for (i in 2..target) {
                app.waitUntil(35000) {
                    (camera.lesson?.parts?.size ?: 0) >= i || camera.stage != CameraStage.LIVE
                }
                assertEquals(CameraStage.LIVE, camera.stage)
                if (target > 2) {
                    val previous = checkNotNull(camera.lesson).parts[i - 2]
                    android.util.Log.i(
                        "ClassDuration",
                        "part=${i-1} measured ms=${previous.duration}",
                    )
                }
            }
            SystemClock.sleep(1500)
            app.runOnIdle {
                assertTrue(camera.mark("重点", "后续分段"))
                bytes = VIDEO_RESERVE - 1
                camera.tick()
            }
            app.waitUntil(18000) { camera.stage == CameraStage.PAUSED }
            assertTrue(camera.message.contains("空间不足"))
            val row = runBlocking { archive.list().single { it.title == title } }
            assertFalse(row.ended)
            assertTrue(row.parts.size >= target)
            if (target > 2) logParts(archive, row)
            assertTrue(row.parts.first().bytes > 0)
            assertTrue(row.parts.all { it.sealed })
            val first = row.marks.first { it.note == "第一段" }
            val last = row.marks.first { it.note == "后续分段" }
            assertNotEquals(first.part, last.part)
            assertTrue(row.time(last) > row.time(first))
            val photo = runBlocking {
                archive.retrieve(row.parts.first { it.id == first.part }, first.at)
            }
            assertTrue(photo.width > 0)
            photo.recycle()
        } finally {
            app.runOnIdle {
                camera.dispose()
                (texture.parent as? android.view.ViewGroup)?.removeView(texture)
            }
            runBlocking {
                repeat(20) {
                    val leftover =
                        archive.list().firstOrNull { it.title == title } ?: return@runBlocking
                    if (runCatching { archive.delete(leftover) }.isSuccess) return@runBlocking
                    kotlinx.coroutines.delay(250)
                }
            }
        }
    }

    @Test
    fun darkAndLightBoardsPreserveTheOriginal() {
        viewModel()
        val examples =
            listOf(
                "函数的极限\n自变量的取值\n左右极限相等",
                "流动资产\n库存现金\n应收账款",
                "操作系统\n资源调度策略\n进程的状态",
                "平面图形\n旋转与平移\n三视图的方向",
            )
        var baseline = 0
        var adjusted = 0
        for ((i, words) in examples.withIndex()) {
            val dark = i % 2 == 1
            val sample = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sample)
            val background = if (dark) Color.rgb(23, 59, 54) else Color.WHITE
            canvas.drawColor(background)
            val paint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = listOf(68f, 46f, 37f, 56f)[i]
                    color = if (dark) Color.WHITE else Color.BLACK
                }
            for ((y, row) in words.lines().withIndex()) canvas.drawText(
                row,
                72f,
                150f + y * 190f,
                paint,
            )
            val before = Paper.jpg(sample)
            val options = boardSampling(sample)
            assertEquals(dark, options.invert)
            assertTrue(options.scale in .5..1.3)
            fun score(text: String) =
                words.lines().count { it in text.filterNot(Char::isWhitespace) }
            val old = score(LocalMedia.readText(ctx, sample, null))
            val fresh = score(readVideoBoard(ctx, sample, null))
            baseline += old
            adjusted += fresh
            android.util.Log.i("ClassBoard", "slide=${i+1} dark=$dark base=$old sampled=$fresh")
            assertArrayEquals(before, Paper.jpg(sample))
            sample.recycle()
        }
        android.util.Log.i("ClassBoard", "matched=$adjusted original=$baseline of 12")
        assertTrue(adjusted >= 6)
    }

    @Test
    fun checkedBoardWordsCanFindAnIndependentQuestion() {
        val catalog = viewModel().semesters
        fun picks(title: String, source: String) =
            videoMatches(catalog, title, source).map { it.course + "/" + it.lesson }
        assertEquals(
            listOf("calculus/4.2", "calculus/5.3"),
            picks("高数 · 换元", "先令 t=x²，再由微分换元。"),
        )
        assertEquals(listOf("calculus/4.1"), picks("高数", "求不定积分。"))
        assertEquals(listOf("linear-algebra/3.2"), picks("线代", "矩阵的秩与线性方程组"))
        assertEquals(listOf("os/3.4"), picks("操作系统", "讨论进程通信。"))
        assertEquals(listOf("probability/1.5"), picks("概率论", "条件概率"))
        assertEquals(listOf("drawing/3.1"), picks("工程制图", "三视图的方向"))
        assertEquals(listOf("economics/1.3"), picks("经济学原理", "比较机会成本"))
        assertEquals(listOf("structures/2.1"), picks("数据结构", "把链表的指针反转"))
        assertEquals(listOf("linear-algebra/2.3"), picks("课堂录像", "应用逆矩阵"))
        assertTrue(picks("高数 · 换元", "这一步显然").isEmpty())
        assertTrue(picks("线代", "求不定积分").isEmpty())
        assertTrue(picks("高数", "不考换元，今天不涉及定积分。").isEmpty())
        assertTrue(picks("高数", "换元有误").isEmpty())
    }

    private fun enterAndConfirmFormula(item: Entry, formula: String) {
        fun active() = store.shelf.value.entry(item.id)?.ink?.active

        val step = checkNotNull(active()).id
        field("这步算式", formula)
        app.waitUntil(12000) {
            active()?.let { it.id == step && it.text == formula && !it.checked } == true
        }
        val label = "确认这行文字"
        app.tapVisible(node(hasText(label) and hasClickAction() and isEnabled()), label)
        app.waitUntil(12000) {
            active()?.let { it.id == step && it.checked && it.text == formula } == true
        }
        see("这行已确认")
    }

    private fun replayAsOneProblem(vm: StudyModel, item: Entry) {
        hit("在原页标注与推导")
        hit("第2行")
        hit("推导")
        enterAndConfirmFormula(item, "y=x")
        field("指着这里想问什么", "为什么定积分与面积不同？")
        app.waitUntil(12000) {
            store.shelf.value.entry(item.id)?.ink?.active?.ask == "为什么定积分与面积不同？"
        }
        hit("另存并用本机提示")
        hit("另存")
        app.waitUntil(12000) { vm.route.place == Place.GUIDE }
        val child = checkNotNull(store.shelf.value.entry(vm.route.id))
        assertEquals(item.id, child.anchor.inkReturn?.owner)
        assertTrue(child.protected && child.anchor.image.isBlank())
        assertEquals("y=x", child.source)
        field("我试到哪一步", "两边都当成正面积")
        hit("只给一步提示")
        hit("手填条件做本机实验")
        see("请手动填写条件")
        fun experiment() =
            store.shelf.value.labs.firstOrNull { it.experiment?.parent?.id == child.id }?.experiment
        val current = checkNotNull(experiment())
        assertTrue(current.input.fields.all { it.isBlank() })
        assertNull(checkNotNull(current.parent).candidate(child))
        field("函数 f(x)", "x")
        field("积分起点", "-1")
        field("切点横坐标", "0")
        for ((i, end) in listOf("1", "2").withIndex()) {
            field("积分终点", end)
            field("预测这次的变化", if (i == 0) "正负抵消" else "多出一块正面积")
            hit("计算并核对")
            app.waitUntil(12000) { experiment()?.history?.size == i + 1 }
        }
        see("只改了 积分终点")
        see("定积分 1.5 · 几何面积 2.5")
        val labId = vm.route.id
        hit("留一道明天练")
        see("提前打开会留下记录")
        app.waitUntil(12000){experiment()?.pendingLab()==1}
        // Shift only the fixture, never the device clock.
        runBlocking {
          store.lab(labId){lab->
           val w=checkNotNull(lab.experiment)
           lab.copy(experiment=w.copy(history=w.history.map{r->r.copy(check=r.check?.copy(created=day()-1))}))
          }
        }
        app.runOnIdle {
            vm.home()
        }
        see("只换一个条件")
        hit("独立试一次")
        see("第 2 / 2 轮")
        hit("开始换题")
        see("2 → 3")
        field("定积分","8/2")
        app.waitUntil(12000){experiment()?.history?.last()?.check?.first=="8/2"}
        app.runOnIdle{vm.home()}
        see("只换一个条件")
        hit("接着做")
        hit("继续换题")
        see("8/2")
        field("几何面积","5")
        field("这次怎么算的","负半块要取绝对值。")
        hit("我没用帮助")
        hit("交卷并复算")
        see("两项数值都对 · 跨日首次打开 · 自报独立")
        app.waitUntil(12000){experiment()?.let{LabChecks.mark(it,1)?.independent}==true}
        hit("回到实验")
        hit("回到原题")
        see("两边都当成正面积")
        hit("回到原稿这一步")
        see("y=x")
        enterAndConfirmFormula(item, "y=2*x")
        app.runOnIdle { vm.go(Place.GUIDE, child.id) }
        see("原稿已变更或不可用")
        app.onNodeWithText("回到原稿这一步").assertDoesNotExist()
        app.runOnIdle { vm.go(Place.LAB, labId) }
        see("原材料有变，暂停这次换题")
        app.onNodeWithText("回看换题").assertDoesNotExist()
        app.onNodeWithText("回到原题").assertDoesNotExist()
        app.runOnIdle { vm.item(item.id) }
        app.waitUntil(12000) { vm.route.place == Place.ITEM }
    }

    @Test
    fun virtualClassroomCamera() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(
            "Emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        Assume.assumeTrue(
            args.getString("virtualCamera") == "true" && args.getString("silentMic") == "true",
        )
        val vm = viewModel()
        val archive = VideoArchive(store.db, ctx)
        val title = "高数 · 测试板书 " + uid().take(8)
        var homeworkRef = ""
        val seconds = args.getString("cameraSeconds")?.toIntOrNull()?.coerceIn(4, 7000) ?: 5
        val original = app.activity.requestedOrientation
        for (permission in listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) {
            if (ctx.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED)
                test.uiAutomation.grantRuntimePermission(ctx.packageName, permission)
        }
        try {
            app.runOnIdle { vm.go(Route(Place.LIVE, opt = "video", incoming = title)) }
            node(hasText("预览取景")).assertIsNotEnabled()
            toggle("同时录音")
            toggle("课堂允许且相关人员已同意")
            hit("预览取景")
            see("仅预览")
            field("课件页", "6")
            hit("开始录像")
            see("正在录像")
            SystemClock.sleep(1600)
            hit("这里没听懂")
            see("已记下")
            hit("暂停录像")
            see("主动暂停")
            app.runOnIdle {
                app.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            hit("重新预览，准备继续")
            hit("继续录像")
            see("正在录像")
            val begin = SystemClock.elapsedRealtime()
            while (SystemClock.elapsedRealtime() - begin < seconds * 1000L) {
                val remaining = seconds * 1000L - (SystemClock.elapsedRealtime() - begin)
                SystemClock.sleep(remaining.coerceIn(1L, 60000L))
                see("正在录像")
                if (seconds > 120)
                    android.util.Log.i(
                        "ClassDuration",
                        "virtual camera active ms=" + (SystemClock.elapsedRealtime() - begin),
                    )
            }
            if (seconds < 60) {
                field("随手记", "明天18:00交分组反思原稿")
                hit("作业")
                see("已记下")
            }
            hit("重点")
            see("已记下")
            hit("结束录像")
            see(if (seconds < 60) "这节课标了 3 处" else "这节课标了 2 处")
            app.runOnIdle { app.activity.requestedOrientation = original }
            val v = runBlocking { archive.list().single { it.title == title } }
            assertTrue(v.ended)
            assertTrue(v.parts.size >= 2)
            assertTrue(v.duration >= seconds * 700)
            if (seconds > 120) {
                android.util.Log.i(
                    "ClassDuration",
                    "saved ms=" +
                        v.duration +
                        " parts=" +
                        v.parts.size +
                        " bytes=" +
                        v.parts.sumOf { it.bytes },
                )
                assertTrue(v.duration >= seconds * 940)
            }
            assertTrue(v.parts.all { it.bytes > 0 && it.sealed && it.audio })
            if (seconds > 120) {
                logParts(archive, v)
            }
            assertEquals(6, v.marks.first { it.type == "疑问" }.page)
            if (seconds < 60) assertTrue(v.marks.any { it.type == "作业" })
            val last = v.marks.first { it.type == "重点" }
            assertNotEquals(v.parts.first().id, last.part)
            assertTrue(v.time(last) > v.parts.first().duration)
            assertNotNull(runBlocking { archive.image(last) })
            val second = v.parts.first { it.id == last.part }
            if (seconds > 120) {
                val wallMs = checkNotNull(second.capturedMs)
                val markMs = checkNotNull(last.capturedAt)
                val fromEnd = second.duration - last.at
                val elapsedFromEnd = wallMs - markMs
                android.util.Log.i(
                    "ClassDuration",
                    "capture ms=${v.capturedMs} tail ms=$fromEnd wallTail ms=$elapsedFromEnd",
                )
                assertEquals(v.parts.last().id, second.id)
                assertTrue(v.capturedMs >= seconds * 995L)
                assertTrue(elapsedFromEnd in 0..5000L)
                assertTrue(fromEnd in 1..5000L)
            }
            val sample = runBlocking {
                archive.retrieve(second, minOf(second.duration / 2, last.at))
            }
            assertTrue(sample.width > 0 && sample.height > 0)
            sample.recycle()
            archive.source(second).use { data ->
                val media = MediaExtractor()
                try {
                    media.setDataSource(data)
                    val tracks =
                        (0 until media.trackCount).map {
                            media.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                        }
                    assertTrue(tracks.any { it?.startsWith("video/") == true })
                    assertTrue(tracks.any { it?.startsWith("audio/") == true })
                } finally {
                    media.release()
                }
            }
            hit("回放选段")
            see("暂停回看")
            hit("用回放当前帧")
            see("已更新关键帧")
            val sheet = node(hasContentDescription("材料原页"))
            sheet.performScrollTo().assertIsDisplayed().performTouchInput {
                swipe(Offset(width * .10f, height * .20f), Offset(width * .70f, height * .55f), 360)
            }
            see("识别选区")
            field("板书原文", "先令 t = x²，再由微分换元。")
            field("本段字幕", "先检查条件。")
            field("这一刻的疑问或笔记", "测试 · 怎样确定这个微分")
            hit("保存校对")
            see("已保存本处校对")
            hit("取消选区")
            hit("放弃修改")
            node(hasContentDescription("材料原页与标记选区"))
            toggle("我已核对上述原文")
            hit("用这一步提问和练习")
            hit("仅本机保存并继续")
            app.waitUntil(12000) { vm.route.place == Place.ITEM }
            val item = checkNotNull(store.shelf.value.entry(vm.route.id))
            assertTrue(item.protected && item.anchor.image.isNotBlank())
            assertTrue(item.source.contains("换元"))
            assertTrue(item.anchor.box?.valid() == true)
            if (seconds < 60) {
                replayAsOneProblem(vm, item)
                val cue = "从「换元」找讲义和练习"
                hit(cue)
                see("高等数学 4.2 · 换元积分法")
                see("高等数学 5.3 · 定积分的换元法和分部积分法")
                hit("不相关，收起")
                app.onNodeWithText("练 4.2").assertDoesNotExist()
                hit(cue)
                hit("练 4.2")
                app.waitUntil(12000) { vm.route.place == Place.TRIAL }
                assertEquals("calculus", vm.route.id)
                assertEquals("4.2", vm.route.opt)
                see("换元积分法")
                app.runOnIdle { vm.back() }
                app.waitUntil(12000) { vm.route.place == Place.ITEM }
            }
            hit("回到课堂画面")
            app.waitUntil(10000) {
                vm.route.id == v.id && vm.route.incoming == v.marks.first { it.type == "疑问" }.id
            }
            see("已核对上述原文")
            node(hasContentDescription("材料原页与标记选区"))
            if (seconds < 60) {
                val homework = v.marks.single { it.type == "作业" }
                homeworkRef = "mark-" + homework.id
                val marker = node(hasText(" · 作业", substring = true) and hasClickAction())
                marker.performScrollTo().performClick()
                hit("把作业加入日程")
                see("按录课当天推测日期")
                hit("确认加入日程")
                hit("查看作业日程")
                val task =
                    store.shelf.value.term.tasks.single {
                        it.basis.any { b -> b.from == homeworkRef }
                    }
                assertEquals("18:00", task.time)
                assertTrue(task.basis.single().body.isEmpty())
                assertFalse(task.toString().contains("分组反思原稿"))
                hit("回到本机作业片段")
                see("查看作业日程")
                assertEquals(homework.id, vm.route.incoming)
                assertEquals(
                    1,
                    store.shelf.value.term.tasks.count {
                        it.basis.any { b -> b.from == homeworkRef }
                    },
                )
            }
            hit("删除这节录像")
            toggle("同时删除关联的 1 条资料及答卷")
            hit("确认删除录像")
            app.waitUntil(12000) { store.shelf.value.entry(item.id) == null }
            app.waitUntil(12000) { runBlocking { archive.list().none { it.id == v.id } } }
        } finally {
            app.runOnIdle {
                app.activity.requestedOrientation = original
                vm.home()
            }
            runBlocking {
                if (homeworkRef.isNotEmpty())
                    store.agenda { t ->
                        t.copy(
                            tasks =
                                t.tasks.filterNot { it.basis.any { b -> b.from == homeworkRef } },
                        )
                    }
                val own = store.shelf.value.items.filter { it.course == title }.map { it.id }.toSet()
                store.shelf.value.labs.filter { it.experiment?.parent?.id?.let(own::contains) == true }
                    .forEach { store.removeLab(it.id) }
                own.forEach { store.delete(it) }
                repeat(20) {
                    val leftover =
                        archive.list().firstOrNull { it.title == title } ?: return@runBlocking
                    if (runCatching { archive.delete(leftover) }.isSuccess) return@runBlocking
                    kotlinx.coroutines.delay(250)
                }
            }
        }
    }
}
