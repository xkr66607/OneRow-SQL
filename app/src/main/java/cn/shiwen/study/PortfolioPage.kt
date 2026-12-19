package cn.shiwen.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun ProofDialog(
    vm: StudyModel,
    refs: List<OriginLink>,
    previous: Artifact?,
    skill: String,
    term: String,
    close: () -> Unit,
    merge: (Growth, Artifact) -> Growth = { g, _ -> g },
) {
    var data by remember {
        mutableStateOf(
            previous?.report ?: Statement(uid(), skill, term, "", "", "", "独立完成", "", now(), now()),
        )
    }
    var retained by remember { mutableStateOf(previous?.retained ?: false) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var ref by remember { mutableStateOf(previous?.ref) }
    val chosen = refs.find { it.ref == ref }
    val ready =
        runCatching { data.validate() }.isSuccess &&
            (chosen != null || retained) &&
            (previous?.imported != true || confirm)
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Head(if (previous == null) "记录自己的成果" else "核对这份成果", 21) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (previous?.imported == true) Notice("来自文件的自述，附件与权限未导入。请重新选原件或核对线下证明。")
                Field(data.title, { data = data.copy(title = it) }, "成果名称", max = 140)
                Field(data.skill, { data = data.copy(skill = it) }, "能力", max = 140)
                Field(data.term, { data = data.copy(term = it) }, "学期", max = 140)
                Caption("参与方式")
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Portfolio.levels.forEach { level ->
                        Choose(level, data.help == level) { data = data.copy(help = level) }
                    }
                }
                Field(data.role, { data = data.copy(role = it) }, "我做了什么", "本人具体负责哪一步，如何验证", 2, 800)
                Field(data.by, { data = data.copy(by = it) }, "署名", "可选", max = 140)
                Field(data.review, { data = data.copy(review = it) }, "不足与改进", "可选", 2, 800)
                Section("用什么说明？")
                Link("关联本机记录") { open = !open }
                if (open) {
                    Field(query, { query = it }, "查找可用记录", max = 100)
                    val list = refs.filter {
                        (it.title + it.info + it.ref.kind).contains(query, true)
                    }
                    if (list.isEmpty()) Caption("没有符合条件的本机记录。可先在本机存下学习成果。")
                    list.take(25).forEach { l ->
                        Choose(l.ref.kind + " · " + l.title.take(60), l.ref == ref) {
                            ref = l.ref
                            retained = false
                            open = false
                        }
                    }
                    if (list.size > 25) Caption("已显示前 25 条，可以按关键词查找。")
                }
                if (chosen != null) {
                    Label(chosen.title)
                    Caption(chosen.info)
                    Link("换成线下证明") { ref = null }
                } else {
                    if (ref != null) Notice("原件已更改或不可用。请选新的依据。", tone = Sand)
                    Toggle("我保留有线下证明", retained, "只选本人有权使用的作品。") {
                        retained = it
                        ref = null
                    }
                }
                if (previous?.imported == true) Toggle("已核对本人贡献与署名", confirm) { confirm = it }
                Caption("本人自述，未经第三方认证。")
            }
        },
        confirmButton = {
            TextButton(
                enabled = ready && !busy,
                onClick = {
                    busy = true
                    val saved =
                        Artifact(
                            data.copy(title = data.title.trim(), updated = now()),
                            ref = chosen?.ref,
                            revoked = previous?.revoked ?: false,
                            retained = chosen == null,
                        )
                    vm.job {
                        try {
                            journal { g ->
                                require(
                                    saved.ref == null ||
                                        Portfolio.sources(shelf.value).any { it.ref == saved.ref },
                                )
                                merge(g.put(saved), saved)
                            }
                            vm.notice("成果已存入个人档案")
                            close()
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text("保存成果")
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = close) { Text("放弃") } },
    )
}

@Composable
fun CollectionPage(vm: StudyModel, s: Shelf, refs: List<OriginLink>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val g = s.growth
    var term by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var panel by remember { mutableStateOf("") }
    var resume by remember { mutableStateOf(true) }
    var packageIn by remember { mutableStateOf<FolioFile?>(null) }
    var pending by remember { mutableStateOf<FolioFile?>(null) }
    var mode by remember { mutableStateOf("resume") }
    var error by remember { mutableStateOf("") }
    val edited = g.works.find { it.id == panel }
    val visible =
        g.works.filter { w ->
            (term == "" || w.report.term == term) &&
                (w.report.title + w.report.skill + w.report.role).contains(query, true)
        }
    val selected = visible.filter { it.id in picked && it.inspect(refs).ok }
    val write =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream"),
        ) { uri ->
            val file = pending
            pending = null
            if (uri != null && file != null)
                vm.job {
                    val latest = shelf.value
                    val live = latest.growth.works.filter { w -> file.works.contains(w.report) }
                    check(
                        live.size == file.works.size &&
                            live.all { it.inspect(Portfolio.sources(latest)).ok },
                    )
                    val data = if (mode == "archive") file.json() else file.text(mode == "resume")
                    withContext(Dispatchers.IO) {
                        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
                            it.write(data.encodeToByteArray())
                        }
                    }
                    vm.notice("已导出所选内容")
                }
        }
    val read =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    try {
                        error = ""
                        val raw = readUtf8(ctx, uri, 3000000, 3000000)
                        val imported =
                            withContext(Dispatchers.Default) {
                                Portfolio.read(raw).also { it.merge(g) }
                            }
                        packageIn = imported
                    } catch (t: CancellationException) {
                        throw t
                    } catch (_: Exception) {
                        error = "文件不可用。请选择拾问导出的 .swfolio 档案，最多 3 MB。"
                    }
                }
        }
    if (panel == "new" || edited != null)
        ProofDialog(vm, refs, edited, "", Portfolio.term(), { panel = "" })
    if (panel.startsWith("drop/"))
        Confirm("删除这份证明？", "相关路线会恢复待补证。原件和已导出的文件保留。", "确认删除证明", true, { panel = "" }) {
            val id = panel.substringAfter('/')
            picked = picked - id
            panel = ""
            vm.job { journal { it.remove(id) } }
        }
    val preview = if (selected.isEmpty()) null else Portfolio.export(selected, refs)
    if (panel == "preview" && preview != null)
        AlertDialog(
            onDismissRequest = { panel = "" },
            title = { Head("检查导出内容", 21) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Toggle("简历节选", resume, "隐藏署名与个人复盘。") { resume = it }
                    Caption("文件未加密。请排除他人信息与无权公开的内容，撤回不会影响已下载的文件。")
                    preview.works.forEach { w ->
                        Body(
                            FolioFile(preview.format, listOf(w))
                                .text(resume)
                                .substringAfter("\n\n"),
                        )
                        HorizontalDivider(color = Mist)
                    }
                    if (!resume) {
                        Caption("可重导入版本另含记录编号和时间，不包含原件、私有路径或权限。")
                        LightAction("下载个人档案") {
                            pending = preview
                            mode = "archive"
                            write.launch("拾问-个人档案.swfolio")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = preview
                        mode = if (resume) "resume" else "full"
                        write.launch("拾问-个人经历.txt")
                    },
                ) {
                    Text("导出文字")
                }
            },
            dismissButton = { TextButton(onClick = { panel = "" }) { Text("关闭") } },
        )
    packageIn?.let { file ->
        val summary = file.merge(g)
        AlertDialog(
            onDismissRequest = { packageIn = null },
            title = { Head("合并前核对", 21) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Label(
                            "可添加 " +
                                summary.added +
                                " 条 · 已有或已删 " +
                                summary.duplicates +
                                " 条 · 内容冲突 " +
                                summary.conflicts +
                                " 条",
                        )
                        Body("原有记录优先，导入经历暂按未核对处理。")
                    }
                    items(summary.next.works.take(summary.added)) { work ->
                        Body(work.report.term + " · " + work.report.title)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = summary.added > 0,
                    onClick = {
                        vm.job {
                            journal { file.merge(it).next }
                            packageIn = null
                            vm.notice("已导入，请重新核对证明。")
                        }
                    },
                ) {
                    Text("确认导入档案")
                }
            },
            dismissButton = { TextButton(onClick = { packageIn = null }) { Text("取消") } },
        )
    }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "成长档案") { Link("补录成果") { panel = "new" } }
        LazyColumn(
            contentPadding = PaddingValues(start = Sides, end = Sides, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Section("我的经历", "学习路线") { vm.go(Place.PATHS) }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (listOf("") + g.works.map { it.report.term }.distinct()).forEach { t ->
                        Choose(t.ifEmpty { "全部学期" }, term == t) {
                            term = t
                            picked = emptySet()
                        }
                    }
                }
                Field(
                    query,
                    {
                        query = it
                        picked = emptySet()
                    },
                    "查能力或贡献",
                    max = 100,
                )
                LightAction("预览所选 " + selected.size + " 条", enabled = selected.isNotEmpty()) {
                    resume = true
                    panel = "preview"
                }
                if (visible.isEmpty()) Caption("没有对应经历。可补录自己的贡献或沿学习路线提交成果。")
            }
            items(visible, key = { it.id }) { w ->
                val status = w.inspect(refs)
                Panel(bg = Celery, pad = 14, gap = 8) {
                    Caption(w.report.term + "　/　" + w.report.skill)
                    Head(w.report.title, 19)
                    Body(w.report.role)
                    Caption(status.message, color = Pine)
                    status.link?.let { l -> Link(l.info) { openSource(vm, l) } }
                    if (status.ok)
                        Toggle("选入 " + w.report.title, w.id in picked) { on ->
                            if (on && picked.size >= 200) vm.notice("一次最多导出 200 条。")
                            else picked = if (on) picked + w.id else picked - w.id
                        }
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow {
                        Link("核对与更正") { panel = w.id }
                        Link(if (w.revoked) "恢复展示" else "撤回展示") {
                            picked = picked - w.id
                            vm.job {
                                journal {
                                    it.put(
                                        w.copy(
                                            revoked = !w.revoked,
                                            report = w.report.copy(updated = now()),
                                        ),
                                    )
                                }
                            }
                        }
                        Link("删除证明", color = Ochre) { panel = "drop/" + w.id }
                    }
                }
            }
            item {
                Panel(bg = Bud) {
                    Head("带回自己的档案", 19)
                    Body("按记录编号合并。同编号内容不同时保留本机版本，已删内容不能用旧档案恢复。")
                    LightAction("选择档案文件") { read.launch(arrayOf("*/*")) }
                    if (error != "") Caption(error, color = Ochre)
                }
            }
        }
    }
}
