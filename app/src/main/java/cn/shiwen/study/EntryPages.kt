package cn.shiwen.study

import android.graphics.Bitmap
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun Detail(vm: StudyModel, s: Shelf, e: Entry) {
    val pinned = s.profile.pinned == e.id
    val history =
        remember(e, vm.tutorProfile(s.profile).enabled) {
            Dialogue.history(e, vm.tutorProfile(s.profile).enabled)
        }
    var confirm by remember { mutableStateOf("") }
    var note by rememberSaveable(e.id) { mutableStateOf(e.note) }
    val relay = PaperRelay.allowed(e)
    var baseNote by rememberSaveable(e.id) { mutableStateOf(e.note) }
    val changedElsewhere = relay && baseNote != e.note && note != e.note && note != baseNote
    LaunchedEffect(e.id, e.note, relay) {
        if (relay && (note == baseNote || note == e.note)) {
            baseNote = e.note
            note = e.note
        }
    }
    var memo by
        remember(e.id, e.memo, e.version, e.note, e.course, s.profile.memoryAllowed) {
            mutableStateOf(e.memo)
        }
    var addSource by remember { mutableStateOf(false) }
    var content by rememberSaveable(e.id) { mutableStateOf(e.source) }
    var repeatChoice by remember { mutableStateOf(false) }
    val linked = s.items.filter { x -> x.links.any { it.ownerId == e.id } }
    var removeCopies by remember { mutableStateOf(false) }
    val latest = e.attempts.lastOrNull()
    var expanded by remember(e.id, e.version) { mutableStateOf(false) }
    val show = !e.protectsAnswer || expanded
    fun openSource() {
        vm.edit(e) { it.inspectReference() }
        vm.go(Place.SOURCE, e.id)
    }
    val recording = s.recording(e.anchor.recording)
    val continueText =
        when {
            e.draft != null -> "继续作答"
            latest == null -> "先自己试试"
            e.canVary -> "换题再试"
            else -> "再次自测"
        }
    FlowPage(
        vm,
        "疑问详情",
        actions = {
            if (!e.hidden)
                IconTouch(
                    if (pinned) Icons.Outlined.PushPin else Icons.Outlined.Place,
                    if (pinned) "取消固定" else "固定到今日",
                    fg = if (pinned) Pine else Fine,
                ) {
                    vm.job {
                        settings { it.copy(pinned = if (pinned) "" else e.id) }
                        vm.notice(if (pinned) "取消固定" else "已固定到今日首位")
                    }
                }
            IconTouch(Icons.Outlined.DeleteOutline, "删除疑问", fg = Fine) { confirm = "delete" }
        },
        footer = {
            Foot {
                if (e.hidden)
                    Action("恢复到学习中", Modifier.fillMaxWidth()) {
                        vm.edit(e) { it.copy(hidden = false) }
                    }
                else if (e.reviewSource)
                    Action("复核参考答案", Modifier.fillMaxWidth()) { vm.go(Place.REVISE, e.id) }
                else if (e.accessible) {
                    LightAction("问一问", Modifier.weight(.9f), Icons.Outlined.AutoAwesome) {
                        vm.go(Place.TALK, e.id)
                    }
                    Action(continueText, Modifier.weight(1.15f), Icons.Outlined.PlayArrow) {
                        vm.startTest(e)
                    }
                }
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            Chip(e.course)
            if (e.sample) Chip("示例", Lilac, Purple)
            if (e.protected) Chip("本机保密", Sand, Ochre)
            if (pinned) Chip("已固定", Celery, Pine)
        }
        Head(e.question, if (e.question.length > 60) 18 else 24)
        if (note == e.note && content == e.source && remember(s) { StudyTasks(s).entry(e.id) != null }) {
            val known = s.desk.pages.any { it.id == e.id }
            LightAction(if (known) "回到学习任务" else "从这份材料开始学习", icon = Icons.Outlined.Explore) {
                vm.enterTask(e)
            }
        }
        RelatedCourses(vm, s, e)
        if (e.accessible && !e.hidden && !e.reviewSource)
            LineItem(
                if (e.guidance.isEmpty()) "分步辅导" else "继续分步辅导",
                Icons.Outlined.AutoAwesome,
                "本机 · 找依据、验算、举反例",
                Celery to Pine,
            ) {
                vm.go(Place.GUIDE, e.id)
            }
        Caption("${formatTime(e.created)}    ·    ${e.kind.label}    ·    ${Practice.level(e)}")
        e.movie?.let { link ->
            val valid =
                s.films.firstOrNull {
                    it.id == link.id && it.digest == link.digest && it.duration >= link.range.end
                }
            if (valid != null)
                Link("返回网课片段 · " + link.range.range) {
                    vm.job {
                        movie(link.id) {
                            it.copy(
                                window = link.range,
                                position = link.range.start,
                                stop = true,
                                loop = false,
                            )
                        }
                        vm.go(Place.FILM, link.id)
                    }
                }
            else Caption("原片记录已移除，只保留当时的文字。")
        }
        if (e.revisions.isNotEmpty()) {
            val rev = e.revisions.last()
            Notice(rev.message, "对我的影响", Sand, Icons.AutoMirrored.Outlined.FactCheck)
            if (!e.sample) Link("查看原答和更正前后") { vm.go(Place.CHANGES, e.id) }
        }
        if (
            e.protectsAnswer &&
                (e.links.isNotEmpty() || e.edits.isNotEmpty() || e.revisions.isNotEmpty())
        ) {
            Panel(bg = Bud, gap = 4, pad = 13) {
                Caption(if (show) "已展开引用及更正依据" else "引用与更正内容已折叠，先试着自己回答。")
                Link(if (show) "收起依据" else "展开引用与更正依据") {
                    if (!show) vm.edit(e) { it.inspectReference() }
                    expanded = !expanded
                }
            }
        }
        if (show || (e.links.isEmpty() && e.edits.isEmpty())) CitationPanel(vm, e, s, linked)
        if (e.isDemo && latest == null) {
            Panel(bg = Bud) {
                Label(
                    when (e.kind) {
                        Kind.RATIO -> "为什么数字相同，理由可能不同？"
                        Kind.HISTORY -> "每句话的出处都一样吗？"
                        else -> "选一个熟悉的比喻"
                    },
                )
                Body(
                    when (e.kind) {
                        Kind.RATIO -> "先试着算一次。如果结果还不足以说明你的思路，会有一道可以跳过的追问。"
                        Kind.HISTORY -> "两篇虚构的地方报道里，引用、采访和评论交织在一起。请选出原句并说明判断边界。"
                        else -> e.source.substringBefore("\n")
                    },
                    14,
                )
                if (e.kind == Kind.ANALOGY) Link("换个熟悉的例子") { vm.go(Place.SAMPLES) }
            }
        }
        if (
            e.accessible &&
                !e.isDemo &&
                !e.waitingForCheck &&
                e.kind != Kind.CLOZE &&
                e.kind != Kind.COVER
        )
            CourseMatch(vm, e)
        if (e.accessible) {
            Panel(gap = 9) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("当时的材料", 16, modifier = Modifier.weight(1f))
                    Link("查看原文") { openSource() }
                }
                if (e.anchor.fileLabel.isNotBlank() && show)
                    Caption(e.anchor.fileLabel + " · " + formatTime(e.created))
                if (show && e.accessible && e.anchor.fileLabel.startsWith("课堂视频 · "))
                    VideoOrigin(vm, e.id)
                if (e.anchor.image.isNotBlank() && (show || e.kind == Kind.COVER))
                    StoredPage(vm, e, !show && e.kind == Kind.COVER) { openSource() }
                if (show && e.canAnnotate())
                    LightAction(
                        if (e.ink == null) "在原页标注与推导" else "继续推导草稿 · " + e.ink?.total + " 页",
                        icon = Icons.Outlined.Draw,
                    ) {
                        vm.go(Place.INK, e.id)
                    }
                if (e.source.isNotBlank()) {
                    if (!show)
                        Caption(if (e.draft != null) "打开依据会记录本次作答查看过讲解。" else "原文已折叠。练习时提交后再核对答案。")
                    else {
                        Body(e.source, 14, Sub, lines = 5)
                        PassageActions(vm, s, e, note = note)
                    }
                }
                if (recording != null) {
                    LineItem(
                        "回到 ${stamp(e.anchor.markMs)}",
                        Icons.Outlined.GraphicEq,
                        recording.title,
                    ) {
                        vm.go(Place.RECORDING, recording.id)
                    }
                    if (recording.ended && recording.duration > 0) {
                        if (show && !e.hidden && e.draft == null) ClassroomTag(vm, e, recording, s)
                        AudioWindow(vm, e, recording)
                    }
                }
                if (
                    !e.sample &&
                        e.kind != Kind.CLOZE &&
                        e.links.isEmpty() &&
                        linked.isEmpty() &&
                        !e.reviewSource &&
                        !(e.draft != null && e.draftVariant == 1)
                ) {
                    if (!addSource)
                        Link(if (e.source.isBlank()) "补充原文" else "补充摘录") {
                            content = e.source
                            addSource = true
                        }
                    else {
                        if (e.source.isNotBlank()) Caption("在原文末尾追加新材料。若要修改原句请使用「更正原文，检查引用」。")
                        Field(content, { content = it }, "材料原文", lines = 4, max = 16000)
                        Row {
                            Link("取消") { addSource = false }
                            if (content.startsWith(e.source) && content.trim() != e.source.trim())
                                Link("保存补充") {
                                    vm.edit(e) { old ->
                                        check(old.version == e.version)
                                        old.copy(source = content.trim())
                                    }
                                    addSource = false
                                }
                        }
                    }
                }
                if (
                    !e.sample && e.source.isBlank() && recording == null && e.anchor.image.isBlank()
                )
                    Caption("只有文字疑问，尚未添加原始材料。")
                if (e.source.isNotBlank() && !e.reviewSource)
                    LightAction("从原文再做一张卡", Modifier.fillMaxWidth(), Icons.Outlined.Style) {
                        vm.go(Place.CARD, e.id)
                    }
                if (Evidence.eligible(e)) Link("更正原文，检查引用") { vm.go(Place.CORRECT, e.id) }
            }
        }
        if (history.isNotEmpty())
            Panel(onClick = { vm.go(Place.TALK, e.id) }) {
                Label("上次问答", 16)
                if (show) Body(history.last().reply.text, 14, Sub, lines = 3)
                if (history.any { it.reply.pendingReview }) Caption("有回答待核实", color = Ochre)
                Caption("${history.size} 轮对话   ·   回到问答")
            }
        if (!e.hidden && e.accessible && !e.reviewSource) {
            if (!e.isDemo)
                Panel(bg = Bud, pad = 12) {
                    LineItem(
                        if (e.alternate == null) "准备一道换题" else "已关联一题 · 查看或调整",
                        Icons.Outlined.SwapHoriz,
                        when {
                            e.transfer != null && e.alternate == null -> "依据有更新，请先核对旧题"
                            e.alternate != null -> "复测时先隐藏提示和上次的答案"
                            else -> "手写新情境，或请学习伙伴出一题"
                        },
                    ) {
                        vm.go(Place.TRANSFER, e.id)
                    }
                }
            Schedule(vm, e)
        }
        if (e.attempts.isNotEmpty()) {
            Section("我的尝试 · ${e.attempts.size}")
            Panel(pad = 12, gap = 6) {
                e.attempts.asReversed().forEachIndexed { i, a ->
                    if (i > 0) Separation()
                    LineItem(
                        (if (a.variant == 0) "原题" else "换题") + "  ·  " + e.grade(a).result.label,
                        if (Practice.independent(e, a)) Icons.Outlined.CheckCircle
                        else Icons.Outlined.EditNote,
                        formatTime(a.at) +
                            "  ·  " +
                            a.submitted.help.label +
                            (a.reflection?.let { " · " + it.label } ?: ""),
                    ) {
                        vm.go(Place.RESULT, e.id, a.id)
                    }
                }
                if (e.canVary && !e.hidden && !e.reviewSource)
                    Link("重新做原题") {
                        if (e.draft != null && e.draftVariant != 0) repeatChoice = true
                        else vm.startTest(e, 0)
                    }
            }
        }
        if (show && e.revisions.isNotEmpty()) {
            Section("历次更正")
            e.revisions.asReversed().forEach { rev ->
                Panel {
                    Caption("v${rev.previous} → v${rev.previous+1}    ·    ${formatTime(rev.at)}")
                    Body(rev.explanation)
                    Body("旧参考  " + rev.keyBefore.ifBlank { "未填写" }, 14, Sub)
                    Body("现参考  " + rev.keyAfter, 14, Pine)
                    Caption("关联 ${rev.affected.size} 次作答。" + rev.message)
                }
            }
        }
        Panel {
            Label("我的笔记")
            if (changedElsewhere) {
                Notice("另一端的笔记已更新，你的草稿还在。请核对新版再保存。")
                Body(e.note)
                val merged = PaperRelay.append(note, e.note)
                if (merged.length <= 8000)
                    Link("保留两边的文字") {
                        note = merged
                        baseNote = e.note
                    }
                Link("放弃草稿并采用新版") {
                    note = e.note
                    baseNote = e.note
                }
            } else {
                if (relay && show) key(e.id, e.version) { RelayDesk(vm, s, e, note) { note = it } }
                if (!e.sample) MethodActions(vm, s, e, note = note)
            }
            Field(note, { note = it }, "整理思路", "记下今天最关键的一步。", 3, max = 8000)
            if (note != e.note && !changedElsewhere)
                Link("保存笔记") {
                    val draft = note
                    vm.edit(e) { old ->
                        if (relay) check(old.note == e.note && PaperRelay.allowed(old))
                        old.copy(note = draft)
                    }
                }
            if (e.note.isNotBlank()) Caption("已保存 · 仅本人可见")
            if (s.profile.memoryAllowed && TeachingMemory.eligible(e)) {
                Separation()
                Label("允许伙伴稍后提醒我")
                Field(memo, { memo = it }, "只记住这一句", "例如 用图形解释导数更容易理解。", 2, max = 250)
                if (memo.isNotBlank())
                    Caption("建议讲法 · ${TeachingStyle.suggest(memo).label}，使用前会再问你。")
                if (note != e.note) Caption("先保存笔记，再确认记忆。")
                else if (e.memo != memo.trim()) Link("更新记忆") { vm.job { saveReminder(e, memo) } }
                Caption("只在本机的同一课程使用。撤回、修订或归档来源会同时移除提醒。")
            }
        }
        Panel(pad = 12, gap = 4) {
            if (!e.sample && e.accessible) {
                LineItem("更正参考答案", Icons.Outlined.Difference, "保留原答和新旧差异") {
                    vm.go(Place.REVISE, e.id)
                }
                Separation()
                Toggle("仅限本机", e.protected, "禁止发送给模型并隐藏旧模型问答。本机引导仍可用。") {
                    if (!it) confirm = "unprotect"
                    else vm.edit(e) { old -> old.copy(protected = true, memo = "") }
                }
                Separation()
            }
            if (Access.canPause(e)) {
                LineItem("停用这份材料", Icons.Outlined.Lock, "暂停检索、引用、导出和复测") { confirm = "pause" }
                Separation()
            }
            if (!e.hidden)
                LineItem("结束追踪，存入档案", Icons.Outlined.Archive, "保留材料与作答，清除提醒和未交草稿。") {
                    confirm = "archive"
                }
        }
    }
    when (confirm) {
        "pause" ->
            Confirm(
                "暂时停用？",
                "材料仍在本机。关联的 ${linked.size} 条记录也会暂停使用，复习计划、个人作答和手写笔记都保留。可从资料库的「已停用」恢复。独立副本及已发给模型的内容不受影响。",
                "确认停用",
                close = { confirm = "" },
            ) {
                vm.job {
                    restrict(e.id, true)
                    vm.home(Place.LIBRARY)
                    vm.notice("可在资料库的「已停用」管理")
                }
            }
        "archive" ->
            Confirm(
                "结束追踪？",
                "疑问可以从资料库恢复。未提交草稿和相关的复习安排将清除。",
                "存档",
                close = { confirm = "" },
            ) {
                vm.job {
                    edit(e.id) { it.archive() }
                    vm.home(Place.LIBRARY)
                }
            }
        "unprotect" ->
            Confirm(
                "解除本机限制？",
                "解除后可用于引用或同步。其他受保护的副本需分别解除。发送给模型仍要逐次预览并确认。",
                "解除限制",
                close = { confirm = "" },
            ) {
                vm.edit(e) { it.copy(protected = false) }
            }
        "delete" ->
            AlertDialog(
                onDismissRequest = { confirm = "" },
                title = { Head("删除这条疑问？", 20) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Body("原图、笔记、问答、记忆、作答和计划将从本机移除。保留独立副本和课堂录音。操作无法撤销。")
                        if (linked.isNotEmpty())
                            Toggle(
                                "同时删除 ${linked.size} 条引用记录",
                                removeCopies,
                                "开启将连同相关卡片、对读笔记及其作答整体删除。关闭时仍保留它们的文字快照。",
                            ) {
                                removeCopies = it
                            }
                    }
                },
                confirmButton = {
                    Link("确认删除", color = Red) {
                        confirm = ""
                        vm.job {
                            delete(e.id, removeCopies)
                            vm.home(Place.LIBRARY)
                            vm.notice("疑问已删除")
                        }
                    }
                },
                dismissButton = { Link("取消") { confirm = "" } },
                containerColor = PaperWhite,
            )
    }
    if (repeatChoice)
        Confirm("切换回原题？", "未提交的换题草稿将丢失。", "切换", close = { repeatChoice = false }) {
            vm.job {
                edit(e.id) { it.copy(draft = null) }
                vm.startTest(e, 0)
            }
        }
}

@Composable
fun SourcePage(vm: StudyModel, s: Shelf, e: Entry) {
    val ctx = LocalContext.current
    var requested by rememberSaveable { mutableIntStateOf(e.anchor.page) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    val lc = s.recording(e.anchor.recording)
    LaunchedEffect(requested) {
        if (requested != e.anchor.page && e.anchor.document.isNotEmpty()) {
            loading = true
            try {
                bitmap =
                    withContext(Dispatchers.IO) {
                        Paper.decode(ctx, vm.store.db.read(e.anchor.document), requested).bitmap
                    }
            } catch (t: CancellationException) {
                throw t
            } catch (_: Exception) {
                vm.notice("未能打开该页")
                requested = e.anchor.page
            } finally {
                loading = false
            }
        } else bitmap = null
    }
    FlowPage(vm, "原始依据") {
        if (e.accessible) {
            Head(e.course)
            val pin = s.campus.focusPin
            if (pin?.id == e.id && pin.lookup(s) != null) {
                Tutor.lines(e).getOrNull(pin.segment)?.let {
                    Notice(it.text, "刚才选中的原句 · " + it.id, Celery)
                }
                if (e.note.isNotBlank()) Caption("保留的笔记　" + e.note.take(240))
            }
            Caption("${formatTime(e.created)}   ·   v${e.version}")
            if (e.anchor.fileLabel.isNotBlank()) Body(e.anchor.fileLabel, 14, Sub)
            if (e.anchor.image.isNotBlank()) {
                Label("第 $requested / ${e.anchor.pageCount} 页")
                if (requested == e.anchor.page) StoredPage(vm, e)
                else if (!loading) bitmap?.let { Markable(it, null) }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (e.anchor.document.isNotBlank()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        if (requested > 1) Link("上一页") { requested-- }
                        Link("回原标记") { requested = e.anchor.page }
                        if (requested < e.anchor.pageCount) Link("下一页") { requested++ }
                    }
                } else if (e.anchor.pageCount > 1) Caption("只保留了标记页，未保存整份 PDF。")
            } else if (!e.sample && lc == null) Caption("没有留存原图。")
            if (lc != null && lc.ended && lc.duration > 0L) AudioWindow(vm, e, lc)
            if (e.source.isNotBlank()) {
                Head("已保存原文", 19)
                PassageActions(
                    vm,
                    s,
                    e,
                    segment = pin?.takeIf { it.lookup(s)?.id == e.id }?.segment ?: 0,
                )
                if (e.sample && e.anchor.pageCount > 1)
                    Caption("示例讲义第 ${e.anchor.page} 页 · ${e.anchor.selected}")
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tutor.lines(e).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                                Chip(row.id)
                                Body(row.text)
                            }
                        }
                    }
                }
            }
            if (e.source.isBlank() && e.anchor.image.isBlank() && lc == null)
                Notice("暂时只有你写下的问题，没有可以返回的原始材料。", tone = Sand)
            if (e.source.isNotBlank() && !e.reviewSource)
                LightAction("从原文制卡", Modifier.fillMaxWidth()) { vm.go(Place.CARD, e.id) }
        } else Notice("材料已撤权，旧引用已关闭。")
    }
}

@Composable
fun MakeCard(vm: StudyModel, e: Entry, r: Route, enabled: Boolean) {
    val suggestion = Dialogue.suggestion(e, enabled, r.opt)
    if (r.opt.isNotBlank() && suggestion == null) {
        FailurePane("暂时不能采用", "回答待核实、材料有变化或权限已关闭。", "回到疑问") { vm.item(e.id) }
        return
    }
    var term by rememberSaveable { mutableStateOf("") }
    var question by rememberSaveable { mutableStateOf(suggestion?.next.orEmpty()) }
    var answer by rememberSaveable { mutableStateOf(suggestion?.reference.orEmpty()) }
    var cloze by rememberSaveable { mutableStateOf(suggestion == null) }
    var saving by remember { mutableStateOf(false) }
    val canLink = e.links.isEmpty() && !e.sample && !e.reviewSource
    val passages = remember(e.source) { Tutor.lines(e) }
    var chosen by rememberSaveable { mutableStateOf("") }
    val line = passages.firstOrNull { it.id == chosen }
    val material = line?.text ?: e.source
    val word = term.trim()
    val ok =
        if (cloze) word.isNotBlank() && material.contains(word) && word != material.trim()
        else question.isNotBlank() && answer.isNotBlank()
    val q = if (cloze && ok) material.replace(word, "［　　　］") else question
    FlowPage(
        vm,
        "制作复习卡",
        footer = {
            Foot {
                Action("保存并加入明天", Modifier.fillMaxWidth(), enabled = ok && !saving) {
                    saving = true
                    val x =
                        Entry(
                                kind = if (cloze) Kind.CLOZE else Kind.NOTE,
                                course = e.course,
                                source = material,
                                question = q,
                                answer = if (cloze) word else answer,
                                protected = e.protected,
                                sample = e.sample,
                                links =
                                    if (canLink && line != null) listOf(Evidence.cite(e, line))
                                    else emptyList(),
                                anchor =
                                    Anchor(
                                        page = e.anchor.page,
                                        pageCount = e.anchor.pageCount,
                                        selected = e.id,
                                    ),
                            )
                            .plan(Origin.PERSONAL, vm.today + 1)
                    vm.job {
                        try {
                            insert(x) { current ->
                                val source = checkNotNull(current.entry(e.id))
                                check(
                                    source.accessible &&
                                        source.version == e.version &&
                                        source.protected == e.protected,
                                )
                                if (suggestion != null)
                                    check(
                                        Dialogue.suggestion(
                                            source,
                                            vm.tutorProfile(current.profile).enabled,
                                            r.opt,
                                        ) == suggestion,
                                    )
                            }
                            vm.replace(Place.ITEM, x.id)
                        } finally {
                            saving = false
                        }
                    }
                }
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choose("文字挖空", cloze) { cloze = true }
            Choose("问答卡", !cloze) { cloze = false }
        }
        if (e.source.isNotBlank())
            Panel {
                Label("来源 · ${e.course} v${e.version}", 14, Pine)
                if (canLink) {
                    Caption("点选一句可追踪后续勘误。不选则保存整段独立副本。")
                    passages.forEach { passage ->
                        SelectPassage(passage, chosen == passage.id) {
                            chosen = if (chosen == passage.id) "" else passage.id
                        }
                    }
                } else SelectionContainer { Body(e.source) }
            }
        if (cloze) {
            Field(term, { term = it }, "隐藏哪一个词？", max = 120)
            if (ok) Notice(q, "遮挡预览")
        } else {
            Field(question, { question = it }, "正面问题", lines = 3)
            Field(answer, { answer = it }, "背面参考", lines = 4)
        }
        Caption(if (line == null) "本卡独立保留文字快照。AI 草稿请先核对再保存。" else "已关联 ${line.id}，源材料发生更正时将检查这张卡。")
    }
}

@Composable
fun Revise(vm: StudyModel, e: Entry) {
    var key by rememberSaveable { mutableStateOf(e.answer) }
    var why by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var check by remember { mutableStateOf(false) }
    val ready =
        key.trim().isNotEmpty() && key.trim() != e.answer && why.isNotBlank() && e.draft == null
    val preview =
        if (ready) Corrections.apply(e, e.version, key.trim(), why.trim(), invalid) else null
    FlowPage(
        vm,
        "更正参考答案",
        footer = {
            Foot {
                Action("复核并确认更正", Modifier.fillMaxWidth(), enabled = ready) { check = true }
            }
        },
    ) {
        Head("保留原答，再核对变化")
        if (e.draft != null) Notice("有一份未提交答卷。先在原题完成或放弃答卷，草稿会原样保留。", tone = Sand)
        Panel {
            Caption("旧版 v${e.version}")
            Label(e.question)
            Body(e.answer.ifBlank { "暂无参考答案" })
        }
        Field(key, { key = it }, "更正后的参考", lines = 3)
        Field(why, { why = it }, "更正依据", "例如 教师勘误的日期、原句", lines = 2)
        Toggle("旧题不再有效", invalid, "题干或前提有变，原答会保留并退出本次判断。") { invalid = it }
        if (preview != null) {
            val rev = preview.revisions.last()
            Notice(rev.message, "影响预览 · ${rev.affected.size} 次作答")
            GradeDelta(preview, rev, true)
            e.attempts
                .filter { it.id in rev.affected }
                .forEach { a ->
                    Panel {
                        Caption(formatTime(a.at))
                        Body(a.submitted.response)
                        Label(e.grade(a).result.label + " → " + preview.grade(a).result.label)
                    }
                }
            Caption("只处理本机这条疑问。你另存的独立卡片不自动改写。")
        }
    }
    if (check)
        Confirm(
            "应用更正？",
            "旧答案与原始作答仍可查阅。只有明确关联的提醒会撤销。",
            "确认更正",
            close = { check = false },
        ) {
            vm.job {
                edit(e.id) { old ->
                    check(old == e && old.accessible)
                    Corrections.apply(old, e.version, key.trim(), why.trim(), invalid)
                        .copy(reviewSource = false)
                }
                vm.back()
                vm.notice("已更新，原始作答保留")
            }
        }
}
