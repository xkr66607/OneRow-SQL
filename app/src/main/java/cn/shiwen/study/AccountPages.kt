package cn.shiwen.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString

@Composable
fun AccountPage(vm: StudyModel, s: Shelf) {
    var edit by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(s.profile.userName) }
    val real = s.real
    val independent = real.sumOf { x -> x.attempts.count { Practice.independent(x, it) } }
    val reflection = real.sumOf { x -> x.attempts.count { it.reflection != null } }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Sides)
            .padding(top = 21.dp, bottom = 35.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        Head("我的拾问", 28)
        LightAction("学习账号 · AI 辅导与加密同步") { vm.go(Place.STUDIO) }
        Caption("学法草稿、练习自述和星图关系只保存在当前设备的学习库里，不随账号同步。")
        Link("共读与接力") { vm.go(Place.STUDIO) }
        Panel(bg = Night, pad = 19, gap = 15) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(painterResource(R.drawable.flight), null, Modifier.size(62.dp))
                Column(Modifier.weight(1f)) {
                    Head(s.profile.userName.ifBlank { "本机学习者" }, 19, color = PaperWhite)
                    Caption("无需登录  ·  只在这台设备", color = Bud)
                }
                IconTouch(Icons.Outlined.Edit, "修改昵称", fg = PaperWhite) { edit = true }
            }
            HorizontalDivider(color = Color.White.copy(alpha = .18f))
            Row(Modifier.fillMaxWidth()) {
                listOf("我的疑问" to real.size, "独立完成" to independent, "自评次数" to reflection).forEach {
                    (label, n) ->
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Head(n.toString(), 25, color = Lime)
                        Caption(label, color = PaperWhite)
                    }
                }
            }
            Body("独立完成只统计本机规则核实的无提示作答。示例不计入这些数字。", 12, Bud)
        }
        ComfortPanel()
        Panel(pad = 12, gap = 5) {
            LineItem("学习项目", Icons.Outlined.Route, "空间回忆、作品对比、研究记录") { vm.go(Place.PROJECTS) }
            LineItem("答卷与错题", Icons.AutoMirrored.Outlined.Assignment, "查看课内练习、复测和错题") {
                vm.go(Place.ANSWERS)
            }
            LineItem("我的资料去了哪里？", Icons.Outlined.Security, "查看发送确认和权限") { vm.go(Place.TRUST) }
            LineItem("个人学习记录", Icons.AutoMirrored.Outlined.MenuBook, "追溯每条问题、尝试与反馈") {
                vm.go(Place.SEARCH, opt = "个人")
            }
            Separation()
            LineItem("学习足迹", Icons.Outlined.BarChart, "近七天的作答、帮助、跨日换题和待核实记录", Sky to Ocean) {
                vm.go(Place.JOURNAL)
            }
            Separation()
            LineItem(
                "伙伴记忆",
                Icons.Outlined.Spa,
                "${real.count {it.memo.isNotBlank() && TeachingMemory.eligible(it)}} 条由你确认的经验",
                Celery to Pine,
            ) {
                vm.go(Place.MEMORIES)
            }
            Separation()
            LineItem("学习实验室", Icons.Outlined.AutoAwesome, "体验两门课、跨科迁移与讲义勘误", Sand to Ochre) {
                vm.go(Place.SAMPLES)
            }
        }
        Panel(pad = 12, gap = 5) {
            LineItem(
                "模型服务",
                Icons.Outlined.CloudQueue,
                if (vm.studio?.attachedModel != null) "已连接账号模型"
                else if (s.profile.enabled) "已配置 · 每次发送前确认" else "未连接 · 仅使用本机能力",
                Sky to Ocean,
            ) {
                vm.go(Place.AI_SETTINGS)
            }
            Separation()
            LineItem("本机保密夹", Icons.Outlined.Lock, "独立口令，私密文字自测") { vm.go(Place.LOCKER) }
            LineItem("隐私与导出", Icons.Outlined.Shield, "权限说明、离线范围与个人文字备份") { vm.go(Place.PRIVACY) }
        }
        Link(
            "拾问  ${BuildConfig.VERSION_NAME}  ·  开源许可",
            Modifier.align(Alignment.CenterHorizontally),
            Sub,
        ) {
            vm.go(Place.LICENSES)
        }
    }
    if (edit)
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Head("怎么称呼你？", 20) },
            text = {
                Field(name, { name = it }, "本机昵称", "可留空", max = 16)
            },
            confirmButton = {
                Link("保存") {
                    vm.job { settings { it.copy(userName = name.trim()) } }
                    edit = false
                }
            },
            dismissButton = { Link("取消") { edit = false } },
            containerColor = PaperWhite,
        )
}

@Composable
fun OpenSource(vm: StudyModel) {
    val ctx = LocalContext.current
    val available =
        linkedMapOf(
            "Apache 2.0" to "Apache-2.0.txt",
            "Noto Serif SC  /  OFL" to "NotoSerifSC-OFL.txt",
            "Leptonica" to "Leptonica.txt",
            "libpng" to "libpng.txt",
            "Independent JPEG Group" to "IJG.txt",
        )
    var selected by rememberSaveable { mutableStateOf("") }
    val body by
        produceState("", selected) {
            value =
                if (selected.isBlank()) ""
                else
                    withContext(Dispatchers.IO) {
                        ctx.assets.open(available.getValue(selected)).bufferedReader().use {
                            it.readText()
                        }
                    }
        }
    FlowPage(vm, "开源许可") {
        Label("拾问 · Shiwen")
        Body(
            "本应用的原创代码以 MIT 许可发布。感谢 AndroidX、Kotlin、Material、Vosk、JNA、Tesseract 和 Tesseract4Android 社区。",
        )
        Body(
            "普通话模型 vosk-model-small-cn-0.22 与中英文 tessdata_fast 按 Apache 2.0 提供。标题字由 Noto Serif SC 修改，按 OFL 1.1 分发。",
            14,
            Sub,
        )
        Body("This software is based in part on the work of the Independent JPEG Group.", 14, Sub)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            available.keys.forEach { name -> Choose(name, selected == name) { selected = name } }
        }
        if (selected.isNotBlank()) {
            Label(selected)
            body.chunked(3500).forEach { Body(it, 13, Sub) }
        }
        Caption("源码与完整说明   github.com/xkr66607/OneRow-SQL")
    }
}

@Composable
fun Memories(vm: StudyModel, s: Shelf) {
    var remove by remember { mutableStateOf(false) }
    FlowPage(vm, "伙伴记忆") {
        Head("只记住你愿意留下的")
        Panel {
            Toggle("允许复用我的记忆", s.profile.memoryAllowed, "启用后，在个人疑问的笔记下方写一句经验。关闭后停止推荐，原有记录保留。") {
                choice ->
                vm.job { settings { it.copy(memoryAllowed = choice) } }
            }
        }
        Notice("不会从一次错误推断你的能力。只在同一课程中给出提醒。使用模型前只附上确认的通用讲法，不上传你写的私人提醒。", icon = Icons.Outlined.Spa)
        val rows = s.real.filter { it.memo.isNotBlank() && TeachingMemory.eligible(it) }
        if (rows.isEmpty()) Caption("暂时没有记忆。试试写下“先给我看一个例子，再讲公式”。")
        rows.forEach { x ->
            Panel {
                Caption("${x.course} · v${x.version} · ${TeachingStyle.suggest(x.memo).label}")
                Label(x.question, 15)
                Body(x.memo)
                Row {
                    Link("查看与修改") { vm.item(x.id) }
                    Link("忘掉这条", color = Red) { vm.edit(x) { it.copy(memo = "") } }
                }
            }
        }
        if (rows.isNotEmpty()) LightAction("清空并关闭记忆", tint = Red) { remove = true }
    }
    if (remove)
        Confirm(
            "清空记忆？",
            "所有明确留下的经验会被移除。你的原始笔记和作答保留。",
            "清空",
            true,
            { remove = false },
        ) {
            vm.job { forgetMemos() }
        }
}

@Composable
fun Privacy(vm: StudyModel, s: Shelf) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    val count = remember(s.items) { s.usableSources().size }
    val output =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json"),
        ) { uri ->
            if (uri != null)
                scope.launch {
                    try {
                        val rows = Access.exportable(vm.store.shelf.value)
                        withContext(Dispatchers.IO) {
                            check(uri.scheme == "content")
                            checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt"))
                                .bufferedWriter()
                                .use { writer ->
                                    writer.append("{\"format\":\"shiwen-text-v1\",\"entries\":[")
                                    rows.forEachIndexed { i, item ->
                                        if (i > 0) writer.write(",")
                                        writer.write(codec.encodeToString(item))
                                    }
                                    writer.write("]}")
                                }
                        }
                        vm.notice("已导出 ${rows.size} 条个人记录")
                    } catch (_: Exception) {
                        vm.notice("未完成导出，请检查保存位置与空间。")
                    }
                }
        }
    FlowPage(vm, "隐私与导出") {
        Head("资料归你保管")
        Panel {
            Label("这台设备")
            Body(
                "材料、图片和录音存入应用私有空间，用设备密钥保护。普通学习无需账号，共读与接力需要单独加入服务。保密夹的私密文字不会进入普通导出。卸载、清空应用数据或设备密钥失效会导致本地记录无法找回。",
            )
            Body("原始相册、外部相机自行保存的副本、源 PDF 和已经导出的文件不受应用控制。删除应用内记录不会清理这些外部副本。", 14, Sub)
        }
        Panel {
            Label("麦克风与相机")
            Body("语音输入最长 20 秒，音频只用于本地识别。录课须先确认许可，锁屏是否继续由你决定。拍照调用系统相机，不在后台观察行为。")
            Link("打开系统权限设置") {
                ctx.startActivity(
                    android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        ("package:" + ctx.packageName).toUri(),
                    ),
                )
            }
        }
        Panel {
            Label("本机与联网的边界")
            Body("本机提供普通话转写、印刷文字识别、原文检索、练习和复习计划。识别可能有误，请手动校准。模型只在你配置服务并确认发送后获得选中的文字。")
            Link("管理模型服务") { vm.go(Place.AI_SETTINGS) }
        }
        Panel(bg = Sand) {
            Label("导出个人文字记录", 16, Ochre)
            Body(
                "导出 $count 条可用记录，包括问题、原文、笔记、作答、修订与计划。学法草稿、练习自述、星图关系以及保密、归档、待核查或上游受限的记录不导出。无示例、公共课进度、学习项目、照片、整份 PDF、录音原件、聊天、草稿、伙伴记忆或密钥。",
            )
            Caption("导出为可读的明文 JSON，仅供个人留档。本版不支持导回。")
            Action(
                "选择保存位置",
                Modifier.fillMaxWidth(),
                Icons.Outlined.FileDownload,
                enabled = count > 0,
            ) {
                confirm = true
            }
        }
        Caption("课堂示例为虚构内容。请只处理获准使用的材料，成绩和学术判断以教师及本人核实为准。")
    }
    if (confirm)
        Confirm(
            "导出未加密的文字？",
            "请选可信的个人位置。其他能访问该文件的人也能查看笔记和作答。",
            "继续",
            close = { confirm = false },
        ) {
            output.launch("拾问-个人记录-${LocalDate.now()}.json")
        }
}
