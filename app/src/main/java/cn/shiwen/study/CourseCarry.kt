package cn.shiwen.study

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*

@Composable
fun CourseCarry(vm: StudyModel, b: Book, s: Campus) {
    var visible by remember { mutableStateOf(false) }
    Panel(pad = 12) {
        LineItem("换设备接着学", Icons.Outlined.Devices, "用加密文件在安卓和网页之间带走这一门课") { visible = true }
    }
    if (visible) Exchange(vm, b, s) { visible = false }
}

@Composable
internal fun CompareCourseNotes(
    book: Book,
    merge: CourseMerge,
    busy: Boolean,
    choose: (String, Boolean) -> Unit,
) {
    val diffs = merge.differences
    if (diffs.isEmpty()) return
    Label("对照两端笔记", 16)
    Caption("先保留本机内容。用空行分段，整段相同时只留本机原文。按节勾选后再确认。")
    diffs.forEachIndexed { i, d ->
        key(d.topic) {
            val title = book.lessons.first { it.id == d.topic }.title
            var expanded by remember { mutableStateOf(i == 0) }
            val state =
                when {
                    d.addition.isEmpty() -> "段落都在本机"
                    !d.fits -> "超出长度，保留本机"
                    d.selected -> "将追加新段落"
                    else -> "保留本机"
                }
            HorizontalDivider(color = Mist)
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clickable(enabled = !busy, role = androidx.compose.ui.semantics.Role.Button) {
                        expanded = !expanded
                    }
                    .padding(vertical = 7.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Label(title, 15, Pine)
                    Caption(state)
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (expanded) "收起对照" else "展开对照",
                    tint = Pine,
                )
            }
            if (expanded) {
                Panel(pad = 11, gap = 4) {
                    Caption("本机笔记")
                    Body(d.local, 14)
                }
                Panel(bg = Sand, pad = 11, gap = 4) {
                    Caption("文件笔记")
                    Body(d.incoming, 14)
                }
                if (d.addition.isNotEmpty() && d.addition != d.incoming)
                    Panel(bg = Bud, pad = 11, gap = 4) {
                        Caption("本机缺少的段落")
                        Body(d.addition, 14)
                    }
                val total = d.local.length + 2 + d.addition.length
                when {
                    d.addition.isEmpty() -> Caption("整段内容都已存在，不改变本机顺序。")
                    !d.fits -> Caption("合并需要 " + total + " 字符，超过 1800。请保留原文件，整理本机笔记后再导入。")
                    else ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(
                                value = d.selected,
                                enabled = !busy,
                                role = androidx.compose.ui.semantics.Role.Switch,
                            ) {
                                choose(d.topic, it)
                            },
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Label("追加到这节笔记末尾", 14, Pine)
                                Caption("合并后 " + total + " / 1800 字符")
                            }
                            Switch(checked = d.selected, onCheckedChange = null, enabled = !busy)
                        }
                }
            }
        }
    }
    Caption(
        "准备追加 " + merge.joined + " 节 · 其余 " + (diffs.size - merge.joined) + " 节保留本机",
        color = Pine,
    )
}

@Composable
private fun Exchange(vm: StudyModel, b: Book, s: Campus, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var taking by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var original by remember { mutableStateOf<Campus?>(null) }
    var error by remember { mutableStateOf("") }
    var file by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf<CourseFile?>(null) }
    var pending by remember { mutableStateOf<ByteArray?>(null) }
    val stale = preview != null && original != s
    val source = preview.takeUnless { stale }
    val merge =
        remember(source, selected, s) {
            source?.let { CourseFiles.merge(vm.catalog, b, s, it, selected = selected) }
        }
    val topics = remember(b) { b.lessons.map { it.id }.toSet() }
    val units = s.journals.count { it.topic in topics }
    val count = s.records.count { it.topic in topics }
    val unfinished =
        s.session?.let {
            it.mode in setOf("practice", "recall") &&
                it.until == 0L &&
                it.ids.first().substringBefore('-') in topics
        } == true
    val allowed =
        pass.length in 8..128 &&
            if (taking) pass == again && (count > 0 || units > 0 || unfinished) else file != null
    fun reset(mode: Boolean) {
        if (busy) return
        taking = mode
        pass = ""
        again = ""
        error = ""
        selected = emptySet()
        original = null
        file = null
        preview = null
        notes = false
        pending = null
    }
    fun submit(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error =
                    if (taking) "请检查保存位置、课程版本和容量。每个文件最多 4000 条作答、8 MB。"
                    else "未导入。请核对口令、课程版本、文件内容和存储空间。"
            } finally {
                busy = false
            }
        }
    }
    val export =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream"),
        ) { uri ->
            val data = pending
            pending = null
            if (uri != null && data != null)
                submit {
                    withContext(Dispatchers.IO) {
                        check(uri.scheme == "content")
                        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
                            it.write(data)
                        }
                    }
                    vm.notice("加密课程文件已保存。")
                    close()
                }
        }
    val open =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri?.scheme == "content") {
                file = uri
                error = ""
            }
        }
    fun handle() {
        if (stale) return
        if (merge != null && source != null)
            submit {
                vm.store.campus { old ->
                    check(old == s) { "预览后进度有变化，请重新核对。" }
                    merge.next
                }
                vm.notice(
                    "已合并 · 新增 " + merge.attempts + " 条作答" + if (merge.resume) "，可继续未交练习" else "",
                )
                close()
            }
        else if (taking)
            submit {
                pending =
                    withContext(Dispatchers.Default) {
                        val doc = CourseFiles.select(vm.catalog, b, s, notes)
                        CourseFiles.seal(doc, pass)
                    }
                pass = ""
                again = ""
                export.launch("Shiwen-Course-" + now() + ".swc")
            }
        else
            submit {
                val uri = checkNotNull(file)
                original = s
                preview =
                    withContext(Dispatchers.IO) {
                        val box = ByteArrayOutputStream()
                        checkNotNull(ctx.contentResolver.openInputStream(uri)).use { input ->
                            val block = ByteArray(16384)
                            while (true) {
                                val n = input.read(block)
                                if (n < 0) break
                                require(n > 0 && box.size() + n <= CourseFiles.limit)
                                box.write(block, 0, n)
                            }
                        }
                        CourseFiles.read(vm.catalog, b, box.toByteArray(), pass)
                    }
                pass = ""
            }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        containerColor = Milk,
        title = { Head("换设备接着学", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Label(b.name + " · " + b.edition, 14)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Choose("带走本课", taking, Modifier.weight(1f)) { reset(true) }
                    Choose("从文件接续", !taking, Modifier.weight(1f)) { reset(false) }
                }
                if (taking) {
                    Body(
                        "将带走 $units 节进度、$count 条作答" +
                            (if (unfinished) "和未交的单题练习" else "") +
                            "。含提示使用与待核实标记。",
                        14,
                    )
                    Toggle("附上笔记、自写理由和异议说明", notes) { if (!busy) notes = it }
                    Caption("默认不带自写文字。个人资料、未交试卷、项目、问答和模型口令留在本机。")
                    if (count == 0 && units == 0 && !unfinished) Caption("请先打开一节短课或完成一次练习。")
                } else if (stale) {
                    Notice("本机记录已变更，请重新选择「从文件接续」并核对。", tone = Sand)
                } else if (source != null && merge != null) {
                    Body(
                        "文件含 " +
                            source.journals.size +
                            " 节进度和 " +
                            source.records.size +
                            " 条作答，" +
                            if (source.withNotes) "含自写文字。" else "不含自写文字。",
                        14,
                    )
                    Notice(
                        "新增 " +
                            merge.added +
                            " 节、" +
                            merge.attempts +
                            " 条作答。跳过 " +
                            merge.skipped +
                            " 条重复、已删除或与本机草稿冲突的记录。",
                    )
                    if (merge.ignoredNotes > 0)
                        Caption("有 " + merge.ignoredNotes + " 节进度早于本机的清除时间，已跳过。")
                    if (source.session != null)
                        Caption(if (merge.resume) "将接续未交单题。" else "保留本机状态，不导入文件中的草稿。")
                    CompareCourseNotes(b, merge, busy) { topic, enabled ->
                        selected = if (enabled) selected + topic else selected - topic
                    }
                    Caption("阅读位置按较新的记录接续，已有笔记不会被覆盖。练习时间依赖设备时钟。")
                } else
                    LightAction(if (file == null) "选择课程接续文件" else "文件已选 · 重新选择", enabled = !busy) {
                        open.launch(arrayOf("*/*"))
                    }
                if (source == null && !stale) {
                    Field(
                        pass,
                        { if (!busy) pass = it },
                        "文件口令",
                        "8 至 128 个字符",
                        password = true,
                        max = 128,
                    )
                    if (taking) {
                        Field(
                            again,
                            { if (!busy) again = it },
                            "再输一次口令",
                            password = true,
                            max = 128,
                        )
                        if (again.isNotEmpty() && again != pass) Caption("两次口令不一致")
                    }
                }
                Caption("只打开自己生成的文件。换设备后进入同一课程，选「从文件接续」。口令无法找回，已导出的副本请自行保管或删除。")
                if (error.isNotEmpty()) Notice(error, tone = Sand)
            }
        },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Label("取消", 15, Sub) } },
        confirmButton = {
            TextButton(
                onClick = { handle() },
                enabled = !busy && !stale && (merge != null || allowed),
            ) {
                Label(
                    when {
                        busy -> "正在处理…"
                        taking -> "保存加密文件"
                        stale -> "需重新预览"
                        merge == null -> "解密并预览"
                        else -> "确认合并"
                    },
                    15,
                    if (!busy && (merge != null || allowed)) Pine else Sub,
                )
            }
        },
    )
}
