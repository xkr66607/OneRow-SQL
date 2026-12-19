package cn.shiwen.study

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*
import kotlinx.coroutines.*

fun Entry.canAnnotate() =
    accessible &&
        !sample &&
        !waitingForCheck &&
        !hidden &&
        !protectsAnswer &&
        draft == null &&
        (ink != null || anchor.image.isNotBlank())

@Composable
fun BlankDraft(vm: StudyModel, course: String, fromTool: Boolean = false) {
    var open by remember { mutableStateOf(fromTool) }
    var title by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LightAction("多页推导草稿", icon = Icons.Outlined.EditNote) { open = true }
    if (open)
        Dialog(onDismissRequest = { if (!busy) open = false }) {
            Panel {
                Head("多页推导草稿", 20)
                Body("先写几步，再圈出想核对的地方。仅在本机保存，过程回放默认关闭。")
                Field(title, { title = it }, "草稿名称", "例如 二项式展开", max = 120)
                Action("打开空白纸", enabled = title.isNotBlank() && !busy) {
                    if (!busy) {
                        val record =
                            Entry(
                                question = title.trim(),
                                course = course.trim().ifBlank { "我的学习" },
                                protected = true,
                                ink = InkBook(),
                            )
                        val route = vm.route
                        busy = true
                        vm.job {
                            try {
                                insert(record)
                                open = false
                                if (vm.route == route) vm.replace(Place.INK, record.id)
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
                Link("取消") { if (!busy) open = false }
            }
        }
}

private typealias SaveInk = ((InkBook) -> InkBook) -> Unit

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InkChoices(labels: List<String>, current: String, selected: (String) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        labels.forEach { label -> Choose(label, label == current) { selected(label) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InkPage(vm: StudyModel, e: Entry) {
    if (!e.canAnnotate()) {
        FailurePane("请先回到原稿", "有原文待核对、材料已归档或尚有作答未完成。", "返回") { vm.back() }
        return
    }
    val a = e.ink ?: InkBook()
    val s = a.active
    var photo by remember(e.anchor.image) { mutableStateOf<Bitmap?>(null) }
    var error by remember(e.anchor.image) { mutableStateOf(false) }
    var tool by remember(e.id) { mutableStateOf("写字") }
    var color by remember(e.id) { mutableStateOf("墨色") }
    var replay by remember(e.id) { mutableStateOf<Int?>(null) }
    var play by remember(e.id) { mutableStateOf(false) }
    var choice by remember(e.id) { mutableStateOf<InkArea?>(null) }
    var pending by remember(e.id) { mutableIntStateOf(0) }
    var message by remember(e.id) { mutableStateOf("") }
    val image = if (a.page == 0) photo else null
    val waiting = e.anchor.image.isNotEmpty() && a.page == 0 && image == null
    val blocked = a.paused || replay != null || waiting || a.frozen
    LaunchedEffect(e.anchor.image) {
        if (e.anchor.image.isNotBlank())
            try {
                photo =
                    withContext(Dispatchers.IO) {
                        val bytes = vm.store.db.read(e.anchor.image)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                if (photo == null) error = true
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                error = true
            }
    }
    LaunchedEffect(play, replay) {
        if (play) {
            val t = replay
            if (t == null || t >= a.tick) play = false
            else {
                delay(360)
                replay = t + 1
            }
        }
    }
    val save: SaveInk = { op ->
        pending++
        vm.job {
            try {
                edit(e.id) { old ->
                    check(
                        old.canAnnotate() &&
                            old.version == e.version &&
                            old.privacyEpoch == e.privacyEpoch,
                    )
                    old.copy(ink = op(old.ink ?: InkBook()))
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                message = "这次修改未保存。请检查空间、原件状态和页数。每本最多 600 笔、24000 个点、48 个标记。"
            } finally {
                pending--
            }
        }
    }
    fun setPage(index: Int) {
        tool = "写字"
        choice = null
        save { it.flip(index) }
    }
    fun focus(st: InkStep) {
        choice = null
        tool = "写字"
        save { b ->
            require(!b.paused && b.steps.any { it.id == st.id })
            b.copy(page = st.page, selected = st.id)
        }
    }
    fun mark(box: InkArea, force: Boolean = false) {
        if (blocked) return
        if (!box.valid()) {
            vm.notice("请把圈选范围再画大一点")
            return
        }
        val again = tool == "重绑"
        if (!again && !force && a.overlaps(box).isNotEmpty()) {
            choice = box
            return
        }
        save { b ->
            require(b.page == a.page && (!again || b.selected == s?.id))
            b.bind(box, again)
        }
        choice = null
        tool = "写字"
    }
    FlowPage(vm, "推导草稿", actions = { Link("原记录") { vm.item(e.id) } }) {
        Label(e.question, 17)
        Caption(
            if (pending > 0) "保存中…"
            else if (e.ink == null) "写第一笔后保存" else if (message.isEmpty()) "已存本机" else "请核对未保存的修改",
        )
        if (message.isNotEmpty()) {
            Notice(message, tone = Sand)
            Link("知道了") { message = "" }
        }
        if (!a.paused && replay == null && (a.mode != "独立训练" || a.handed))
            InkChoices(listOf("静默记录", "边写边查", "独立训练"), a.mode) { mode ->
                save { b -> b.copy(mode = mode, handed = false) }
            }
        else Chip(a.mode)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("第 " + (a.page + 1) + " / " + a.total + " 页", modifier = Modifier.weight(1f))
            if (replay == null)
                Link(if (a.paused) "继续书写" else "暂停") { save { it.copy(paused = !it.paused) } }
        }
        if (a.paused) Notice("已暂停，当前不记录笔迹或修改。")
        if (!blocked) {
            InkChoices(listOfNotNull("写字", "圈这里", "重绑".takeIf { s != null }), tool) { tool = it }
        }
        if (waiting) {
            if (error) Notice("这页原图无法读取，请检查原件。", tone = Sand)
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        } else
            DraftBoard(
                a,
                image,
                tool,
                color,
                replay,
                blocked,
                vm::notice,
                { points ->
                    val pen = color
                    save { b ->
                        require(a.page == b.page)
                        b.add(pen, points)
                    }
                },
                { mark(it) },
            )
        if (!blocked) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                inkColors.forEach { (name, tint) ->
                    TextButton(
                        onClick = { color = name },
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = tint,
                                containerColor =
                                    if (color == name) tint.copy(alpha = 0.13f)
                                    else Color.Transparent,
                            ),
                    ) {
                        Text(name)
                    }
                }
                if (a.visible().isNotEmpty()) Link("撤销末笔") { save { it.undo() } }
            }
            Caption(if (tool == "写字") "从两侧留白处滑动翻看。也可以点行号，直接标出一步。" else "在纸上拖动，或点行号。滑出纸面取消。")
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(5) { i -> Link("第" + (i + 1) + "行") { mark(InkArea.row(i)) } }
            }
        }
        if (!a.paused && replay == null) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (a.page > 0) Link("上一页草稿") { setPage(a.page - 1) }
                if (a.page < a.total - 1) Link("下一页草稿") { setPage(a.page + 1) }
                if (!a.frozen && a.total < 8) Link("添一页草稿") { setPage(a.total) }
            }
        }
        if (replay == null && !a.paused)
            Toggle("保留后续书写过程", a.history, "开启后，撤销的笔也会留在回放中。关闭会清除过程，只保留现稿。") { on ->
                save { it.retain(on) }
            }
        if (a.history && a.tick > 0 && !a.paused) {
            val cut = replay
            if (cut == null) Link("回放此页新笔迹") { replay = 0 }
            else {
                Label("全稿第 " + cut + " / " + a.tick + " 笔操作 · 只显示本页")
                Slider(
                    cut.toFloat(),
                    {
                        play = false
                        replay = it.toInt()
                    },
                    valueRange = 0f..a.tick.toFloat(),
                )
                Row {
                    Link(if (play) "暂停回放" else "播放过程") {
                        if (cut == a.tick) replay = 0
                        play = !play
                    }
                    Link("返回当前稿") {
                        play = false
                        replay = null
                    }
                }
            }
        }
        if (!a.paused && replay == null && !waiting) {
            if (a.mode == "独立训练") {
                if (!a.handed) Caption("先独立完成，再交卷核对。交卷前不会试算或给提示。")
                Action(if (a.handed) "重新作答" else "交卷并试算", enabled = pending == 0) {
                    save { it.copy(handed = !it.handed) }
                }
            }
            if (a.steps.isNotEmpty())
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    a.steps.forEachIndexed { i, st ->
                        Choose((i + 1).toString() + " · " + st.tag, st.id == a.selected) {
                            focus(st)
                        }
                    }
                }
            if (s != null) key(s.id) { DraftStep(vm, e, a, s, image, save, { focus(it) }) }
            else Caption("给每一步标上「推导」，即可试算相邻表达式。也可以记录现场观察。")
        }
    }
    choice?.let { box ->
        Dialog(onDismissRequest = { choice = null }) {
            Panel {
                Head("这里已有标记", 19)
                Column(Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState())) {
                    a.overlaps(box).forEach { old ->
                        Link("回到标记 " + (a.steps.indexOf(old) + 1) + " · " + old.tag) { focus(old) }
                    }
                }
                LightAction("另建标记") { mark(box, true) }
                Link("取消") { choice = null }
            }
        }
    }
}

@Composable
private fun DraftStep(
    vm: StudyModel,
    e: Entry,
    a: InkBook,
    s: InkStep,
    image: Bitmap?,
    save: SaveInk,
    focus: (InkStep) -> Unit,
) {
    var verify by remember { mutableStateOf(false) }
    var copy by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    fun edit(op: (InkStep) -> InkStep) {
        save { b -> b.mark(s.id, op) }
    }
    Section("标记 " + (a.steps.indexOf(s) + 1) + " · 第 " + (s.page + 1) + " 页")
    if (!a.frozen) {
        InkChoices(listOf("疑问", "推导", "错步", "收藏", "现场观察"), s.tag) { tag ->
            edit { it.copy(tag = tag) }
        }
        if (s.tag == "现场观察") {
            val objectView = vm.fieldGuide.first { it.objectName == s.target }
            val lens = objectView.lenses.first { it.name == s.lens }
            Caption("本人确认的对象")
            InkChoices(vm.fieldGuide.map { it.objectName }, s.target) { item ->
                edit {
                    it.copy(
                        target = item,
                        lens = vm.fieldGuide.first { it.objectName == item }.lenses.first().name,
                    )
                }
            }
            Caption("观察角度")
            InkChoices(objectView.lenses.map { it.name }, s.lens) { item ->
                edit { it.copy(lens = item) }
            }
            Panel {
                Label(lens.look, 16)
                Caption(lens.limit)
                Caption(lens.next)
            }
            key(s.target, s.lens) {
                val field = s.fact()
                fun record(op: (SiteNote) -> SiteNote) {
                    edit { old ->
                        require(old.target == s.target && old.lens == s.lens)
                        old.observation(op)
                    }
                }
                ProjectText(field.fact, "直接看见或听见的", lines = 2, max = 360) { v ->
                    record { it.copy(fact = v) }
                }
                ProjectText(field.guess, "我的猜想", max = 360) { v -> record { it.copy(guess = v) } }
                ProjectText(field.check, "还要验证什么", max = 360) { v -> record { it.copy(check = v) } }
            }
            s.notes
                .filter { it.target != s.target || it.lens != s.lens }
                .forEach { old ->
                    Link(old.target + " · " + old.lens + " · " + old.fact.take(22)) {
                        edit { it.copy(target = old.target, lens = old.lens) }
                    }
                }
        } else {
            key(s.version) {
                ProjectText(s.text, if (s.tag == "推导") "这步算式" else "圈出的文字", max = 360) { v ->
                    edit { it.transcribe(v) }
                }
            }
            Link("识别或补拍局部") { verify = true }
            Toggle("看不清", s.locked, "符号或分母不清时不试算。") { v ->
                edit { it.copy(locked = v, checked = false) }
            }
            LightAction(
                if (s.checked) "这行已确认" else "确认这行文字",
                enabled = s.text.isNotBlank() && !s.locked && !s.checked,
            ) {
                edit { it.copy(checked = true) }
            }
            ProjectText(s.ask, "指着这里想问什么", max = 360) { v -> edit { it.copy(ask = v) } }
            if (s.prior.isNotEmpty())
                s.prior.forEach { Caption("核对前 v" + it.version + "　" + it.text) }
        }
    } else {
        if (s.tag == "现场观察") Body(s.fact().fact + "　" + s.fact().guess)
        else Body(s.text + "\n" + s.ask)
    }
    val report = remember(a, s) { a.inspect(s) }
    if (report != null) {
        Panel {
            Label(report.title, 17)
            Body(report.detail)
            val wrong =
                remember(a) {
                    a.sequence().firstOrNull { a.inspect(it)?.title?.contains("不相等") == true }
                }
            if (wrong != null)
                Link("第一处试算不等 · 第 " + (wrong.page + 1) + " 页标记 " + (a.steps.indexOf(wrong) + 1)) {
                    focus(wrong)
                }
            Caption("只试算等式或相邻表达式，不判定解方程步骤，不代替证明。")
        }
    }
    if (s.tag != "现场观察" && (a.mode != "独立训练" || a.handed))
        LightAction(
            "另存并用本机提示",
            enabled = !copying && s.checked && !s.locked && s.text.isNotBlank(),
        ) {
            copy = true
        }
    if (copy)
        Confirm(
            "把这行另存为仅本机疑问？",
            "只复制已确认的文字和问题。仅一句时将它选为依据并记录已读。原稿日后的修改和删除不会改变这份副本。",
            "另存",
            close = { copy = false },
        ) {
            if (!copying) {
                val prompt = s.ask.trim().ifBlank { if (s.tag == "推导") "如何核对这步算式？" else "" }
                val note =
                    Entry(
                        course = e.course,
                        question = prompt.ifBlank { "草稿里圈出的一句话" },
                        source = s.text,
                        protected = true,
                        anchor =
                            Anchor(
                                fileLabel = "本人核对的草稿 · 第 " + (s.page + 1) + " 页 · v" + s.version,
                            ),
                    )
                val row =
                    if (Tutor.lines(note).size == 1)
                        Guidance.new(note, prompt)
                            .copy(checked = true, segment = 0)
                            .attach(note, Aid.EXAMPLE)
                    else note
                copying = true
                val route = vm.route
                vm.job {
                    try {
                        insert(row) { shelf ->
                            val source = checkNotNull(shelf.entry(e.id))
                            val b = checkNotNull(source.ink)
                            check(
                                source.canAnnotate() &&
                                    source.privacyEpoch == e.privacyEpoch &&
                                    source.version == e.version &&
                                    !b.paused &&
                                    (b.mode != "独立训练" || b.handed) &&
                                    b.active == s &&
                                    s.checked &&
                                    !s.locked,
                            )
                        }
                        if (vm.route == route) vm.go(Place.GUIDE, row.id)
                    } finally {
                        copying = false
                    }
                }
            }
        }
    if (verify)
        LocalInkCheck(a, s, image, { verify = false }) { value ->
            verify = false
            edit { old ->
                require(old == s)
                old.transcribe(value).copy(checked = true, locked = false)
            }
        }
}
