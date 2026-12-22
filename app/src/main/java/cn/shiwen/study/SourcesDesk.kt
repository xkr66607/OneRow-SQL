package cn.shiwen.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun OnReturn(vm: StudyModel, s: Shelf, p: Project, update: ProjectWriter) {
    val r = p.activeEvidence
    Column(
        Modifier.fillMaxWidth().background(Bud, Mini).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (r != null) {
            Label("回到材料 ${p.rounds.indexOf(r)+1} · " + r.family.ifBlank { "待核实" }, color = Pine)
            r.ref?.let { pin ->
                val e = pin.lookup(s)
                val line = e?.let { Tutor.lines(it).getOrNull(pin.segment) }
                if (e == null) Caption("暂停展示引用，原件已变更或受限。", color = Ochre)
                else {
                    Body(
                        line?.text ?: e.question,
                        16,
                        Ink,
                        Modifier.fillMaxWidth().background(Color(0xfffef6cd)).padding(9.dp),
                        lines = 6,
                    )
                    Link("回到所选原资料") { vm.openEvidence(p.id, pin) }
                }
            }
            if (r.body.isNotBlank()) Body(r.body, lines = 5)
            Caption("局限　" + r.limit.ifBlank { "暂未说明还缺什么" }, color = Ochre)
        }
        ProjectText(p.next, "尚未解决的问题", lines = 2) { text -> update { it.copy(next = text) } }
    }
}

@Composable
fun SourcesDesk(vm: StudyModel, s: Shelf, p: Project, update: ProjectWriter) {
    var added by rememberSaveable { mutableStateOf(false) }
    val current = p.documents
    Column(
        Modifier.fillMaxWidth().background(Color(0xfff5f0e1), Mini).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Section(if (current.isEmpty()) "两份材料，一起读" else "在原文上圈句")
        if (!added) LightAction(if (current.isEmpty()) "导入两篇原文" else "加一篇原文") { added = true }
        if (added) DocumentInputs(vm, p, s) { added = false }
        if (!added) ContrastView(vm, s, p, update) { added = true }
        if (current.isNotEmpty()) {
            Caption("从开头最多 20 句试选。也可点下方原文换句，出处稍后再填。")
            current.forEachIndexed { i, pin ->
                key(pin) {
                    val entry = pin.lookup(s)
                    val lines = remember(entry) { entry?.let { Tutor.lines(it) }.orEmpty() }
                    var page by rememberSaveable { mutableIntStateOf(0) }
                    var query by rememberSaveable { mutableStateOf("") }
                    val results =
                        lines.withIndex().filter {
                            query.isBlank() || it.value.text.contains(query.trim(), true)
                        }
                    val offset =
                        (page * 10).coerceAtMost(((results.size - 1) / 10).coerceAtLeast(0) * 10)
                    Column(Modifier.fillMaxWidth().background(PaperWhite).padding(11.dp)) {
                        Caption("原文 ${i+1} · 第 ${pin.version} 版")
                        if (entry == null) Caption("旧版已变更、删除或受限，暂停展示原文。", color = Ochre)
                        else {
                            Label(entry.question)
                            if (lines.size > 10)
                                Field(
                                    query,
                                    {
                                        query = it
                                        page = 0
                                    },
                                    "筛选原文 ${i+1}",
                                    max = 100,
                                )
                            results.drop(offset).take(10).forEach { (n, line) ->
                                val point = Pinpoint.from(entry, n)
                                val existing = p.rounds.find { it.ref == point }
                                Text(
                                    (if (existing == null) line.id
                                    else "证" + (p.rounds.indexOf(existing) + 1)) + "　" + line.text,
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .background(
                                                if (point in p.highlights) Color(0xfff8dc84)
                                                else Color.Transparent,
                                            )
                                            .clickable {
                                                if (existing != null) {
                                                    update {
                                                        it.copy(
                                                            focusId = existing.id,
                                                            preview = emptyList(),
                                                        )
                                                    }
                                                    vm.replace(Place.PROJECT, p.id, "resume")
                                                } else update { it.tag(point) }
                                            }
                                            .padding(vertical = 9.dp, horizontal = 4.dp),
                                    fontSize = 16.sp,
                                    fontFamily = FontFamily.Serif,
                                    lineHeight = 26.sp,
                                    color = Ink,
                                )
                            }
                            if (results.size > 10)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (offset > 0) Link("上一页") { page-- }
                                    if (offset + 10 < results.size) Link("下一页") { page++ }
                                }
                            if (results.isEmpty()) Caption("没有找到这句话。")
                        }
                        Link("从对读区移出") {
                            update {
                                it.copy(
                                    documents = it.documents - pin,
                                    preview = emptyList(),
                                    highlights = emptyList(),
                                    upstream = "",
                                )
                            }
                        }
                    }
                }
            }
        }
        if (p.highlights.isNotEmpty()) {
            val both = p.highlights.size == 2
            val ok =
                p.highlights.all { q ->
                    q.lookup(s)?.let { Tutor.lines(it).getOrNull(q.segment) } != null
                }
            p.highlights.forEach { q ->
                q.lookup(s)
                    ?.let { Tutor.lines(it).getOrNull(q.segment) }
                    ?.let { Body(it.text, 14, Ochre) }
            }
            if (!ok) Notice("原件已受限，请取消选择。", tone = Sand)
            if (!both) Toggle("单独采访", p.interview) { v -> update { it.copy(interview = v) } }
            ProjectText(p.upstream, if (both) "共同出处" else "出处或受访者", max = 240) { v ->
                update { it.copy(upstream = v) }
            }
            Action(
                if (both) "标为同源并保存" else "单独列为证据",
                Modifier.fillMaxWidth(),
                enabled = ok && p.upstream.isNotBlank(),
            ) {
                val selected = p.highlights
                vm.job { project(p.id) { if (it.highlights == selected) it.cite() else it } }
            }
            Link("取消圈选") { update { it.copy(highlights = emptyList(), upstream = "") } }
        }
    }
}

@Composable
private fun DocumentInputs(vm: StudyModel, p: Project, s: Shelf, close: () -> Unit) {
    val fixed =
        p.displayPins()
            .singleOrNull()
            ?.takeIf { p.highlights.isEmpty() || p.singleHighlight() != null }
            ?.excerpt(s)
    val limit = if (fixed == null) 2 else 1
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var title1 by remember { mutableStateOf("") }
    var title2 by remember { mutableStateOf("") }
    var pins by remember { mutableStateOf(listOf<Pinpoint>()) }
    var error by remember { mutableStateOf("") }
    var library by remember { mutableStateOf(false) }
    var word by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var target by rememberSaveable { mutableIntStateOf(0) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    busy = true
                    error = ""
                    try {
                        val text = readUtf8(ctx, uri, 50000)
                        val label =
                            withContext(Dispatchers.IO) {
                                ctx.contentResolver
                                    .query(
                                        uri,
                                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                        null,
                                        null,
                                        null,
                                    )
                                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                                    .orEmpty()
                                    .take(120)
                            }
                        if (target == 0 && first.isEmpty()) {
                            first = text
                            if (title1.isBlank()) title1 = label
                        } else if (target == 1 && second.isEmpty()) {
                            second = text
                            if (title2.isBlank()) title2 = label
                        } else error = "原文已有内容，未覆盖输入。"
                    } catch (t: CancellationException) {
                        throw t
                    } catch (_: Exception) {
                        error = "文件不可读。请选择 UTF-8 的 TXT 或 Markdown 文本，最多五万字。"
                    } finally {
                        busy = false
                    }
                }
        }
    fun choose(slot: Int) {
        target = slot
        picker.launch(arrayOf("text/*", "application/octet-stream"))
    }
    val items =
        listOf(first, second).mapIndexedNotNull { i, t ->
            if (t.isBlank()) null
            else
                Entry(
                    question =
                        (if (i == 0) title1 else title2).trim().ifBlank {
                            "未命名原文 " + (p.documents.size + i + 1)
                        },
                    source = t.trim(),
                    course = "研读材料",
                )
        }
    val count = items.size + pins.size
    if (fixed == null) Caption("输入 1 到 2 份有权使用的原文，单份最多五万字。新原文同时存入本机资料库，未确认前请勿离开。")
    else {
        Label("材料甲 · 已保留 S${fixed.pin.segment + 1}")
        Body(fixed.text, 14)
        Caption("补上材料乙。请选择有权使用的原文，最多五万字，同时存入本机资料库。")
    }
    if (s.real.isNotEmpty()) Link("从个人资料库选择 · ${pins.size}") { library = !library }
    if (library) {
        Field(word, { word = it }, "按题目或课程筛选")
        s.active
            .filter {
                !it.protected &&
                    !it.reviewSource &&
                    !it.sample &&
                    it.source.isNotBlank() &&
                    p.documents.none { doc -> doc.id == it.id && doc.lookup(s) != null } &&
                    (it.question + it.course).contains(word, true)
            }
            .take(18)
            .forEach { e ->
                val pin = Pinpoint.from(e)
                Choose(e.question.take(50), pin in pins) {
                    pins = if (pin in pins) pins - pin else (pins + pin).takeLast(limit)
                }
            }
    }
    val tag = if (fixed == null) "甲" else "乙"
    if (first.isEmpty()) LightAction("$tag · 选 TXT 或 Markdown", enabled = !busy) { choose(0) }
    Field(title1, { title1 = it }, "材料${tag}标题", max = 120)
    Field(first, { first = it }, "材料${tag}正文", "粘贴原文或从资料库选择", lines = 2, max = 50000)
    if (fixed == null) {
        if (second.isEmpty()) LightAction("乙 · 选 TXT 或 Markdown", enabled = !busy) { choose(1) }
        Field(title2, { title2 = it }, "材料乙标题", max = 120)
        Field(second, { second = it }, "材料乙正文", "可选", lines = 2, max = 50000)
    }
    if (error.isNotBlank()) Caption(error, color = Ochre)
    if (count > limit) Caption(if (fixed == null) "一次最多放入两份原文。" else "材料甲已保留。请选择一份资料，或单独粘贴材料乙。")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Action("放入对读区", enabled = !busy && count in 1..limit) {
            if (!busy) {
                busy = true
                vm.job {
                    try {
                        appendDocuments(p.id, items, pins)
                        close()
                    } catch (e: IllegalStateException) {
                        error = "检查原文是否重复或受限。重复内容请直接从资料库选择。最多 12 份。"
                    } finally {
                        busy = false
                    }
                }
            }
        }
        Link("取消导入") { if (!busy) close() }
    }
}
