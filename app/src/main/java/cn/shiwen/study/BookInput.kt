package cn.shiwen.study

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

suspend fun readBookFile(ctx: Context, uri: Uri, report: (Int, Int) -> Unit): Pair<String, String> =
    withContext(Dispatchers.IO) {
        require(uri.scheme == "content" && uri.authority != ctx.packageName + ".camera")
        val resolver = ctx.contentResolver
        val pdf =
            resolver.getType(uri) == "application/pdf" ||
                resolver.openInputStream(uri)?.use { f ->
                    val header = ByteArray(5)
                    f.read(header) == 5 && String(header, Charsets.US_ASCII) == "%PDF-"
                } == true
        if (!pdf) return@withContext readUtf8(ctx, uri, 800000, 3200000) to "文本"
        if (Build.VERSION.SDK_INT < 35) throw UnsupportedOperationException()
        val file = checkNotNull(resolver.openFileDescriptor(uri, "r"))
        try {
            require(file.statSize in 1..24L * 1024 * 1024)
            val raw = StringBuilder()
            PdfRenderer(file).use { doc ->
                require(doc.pageCount in 1..3000)
                for (i in 0 until doc.pageCount) {
                    ensureActive()
                    if (i > 0) raw.append('\u000c')
                    doc.openPage(i).use { page ->
                        raw.append(
                            page.textContents
                                .joinToString("\n") { it.text.replace('\u000c', ' ') }
                                .trim(),
                        )
                    }
                    require(raw.length <= 800000)
                    if (i % 10 == 0 || i + 1 == doc.pageCount)
                        withContext(Dispatchers.Main) { report(i + 1, doc.pageCount) }
                }
            }
            require(raw.isNotBlank())
            raw.toString() to "PDF 文字层"
        } finally {
            runCatching { file.close() }
        }
    }

@Composable
fun SaySelection(allowed: Boolean, line: String) {
    val ctx = LocalContext.current
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var result by remember { mutableStateOf<Int?>(null) }
    var start by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val foreground = studioVisible()
    LaunchedEffect(allowed, line, foreground) {
        if (!foreground || !allowed || speaking) {
            tts?.stop()
            start = false
            speaking = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            tts?.stop()
            tts?.shutdown()
        }
    }
    LaunchedEffect(result, start, allowed, foreground, line) {
        if (!start || !allowed || !foreground || result == null) return@LaunchedEffect
        val engine = tts ?: return@LaunchedEffect
        val language = if (line.any { it in '\u4e00'..'\u9fff' }) "zh" else "en"
        val voice =
            if (result == TextToSpeech.SUCCESS)
                engine.voices?.firstOrNull { v ->
                    !v.isNetworkConnectionRequired && v.locale.language == language
                }
            else null
        if (
            voice == null ||
                engine.setVoice(voice) != TextToSpeech.SUCCESS ||
                engine.voice?.isNetworkConnectionRequired != false
        ) {
            issue = "没有可用的离线语音，不会切到网络语音。"
            start = false
            return@LaunchedEffect
        }
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    scope.launch { speaking = false }
                }

                @Deprecated("Required by older engines")
                override fun onError(utteranceId: String?) {
                    scope.launch {
                        speaking = false
                        issue = "本机语音未能播放。"
                    }
                }
            },
        )
        speaking = engine.speak(line, TextToSpeech.QUEUE_FLUSH, null, uid()) == TextToSpeech.SUCCESS
        if (!speaking) issue = "本机语音未能播放。"
        start = false
    }
    LightAction(if (speaking) "停止朗读" else "本机朗读", enabled = allowed && !start) {
        if (speaking) {
            tts?.stop()
            speaking = false
        } else {
            start = true
            issue = ""
            if (tts == null)
                tts = TextToSpeech(ctx.applicationContext) { v -> scope.launch { result = v } }
        }
    }
    if (issue.isNotEmpty()) Body(issue, 14, Sub)
}

@Composable
fun AddVolume(vm: StudyModel, s: Shelf, b: Volume?) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(b?.title.orEmpty()) }
    var course by remember { mutableStateOf(b?.course.orEmpty()) }
    var meta by remember { mutableStateOf(PaperMeta()) }
    var offset by remember { mutableStateOf("0") }
    var raw by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("文本") }
    var busy by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var more by remember { mutableStateOf(false) }
    var first by remember { mutableIntStateOf(0) }
    var last by remember { mutableIntStateOf(0) }
    fun jump(i: Int) {
        first = i
        last = minOf(raw.length, i + 3600)
        if (last in 1 until raw.length && raw[last - 1].isHighSurrogate()) last--
    }
    val choose =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    busy = true
                    issue = ""
                    pending = "正在本机读取…"
                    try {
                        val result = readBookFile(ctx, uri) { i, n -> pending = "提取文字 $i / $n 页" }
                        raw = result.first
                        kind = result.second
                        selected = null
                        jump(0)
                    } catch (t: CancellationException) {
                        throw t
                    } catch (_: UnsupportedOperationException) {
                        issue = "整本 PDF 文字提取需要 Android 15。可以导入 TXT、MD，或先逐页识别。"
                    } catch (_: Exception) {
                        issue = "请选择 80 万字内的 UTF-8 文本，或本地 24 MiB 内、3000 页内且有文字层的 PDF。可先逐页识别。"
                    } finally {
                        busy = false
                        pending = ""
                    }
                }
        }
    var warn by remember { mutableStateOf(false) }
    fun browse() {
        choose.launch(arrayOf("text/*", "application/pdf", "application/octet-stream"))
    }
    if (b == null) {
        Field(title, { title = it }, "书名或论文标题", max = 160)
        Field(course, { course = it }, "课程或主题", max = 160)
    } else Head(b.title, 20)
    Field(meta.label, { meta = meta.copy(label = it) }, "版次或日期", max = 160)
    Field(offset, { offset = it }, "书页减文件页", "文件页 7 是书页 1，填 -6", max = 5)
    Toggle("书目信息", more) { more = it }
    if (more) {
        Field(meta.author, { meta = meta.copy(author = it) }, "作者或译者", max = 160)
        Field(meta.publisher, { meta = meta.copy(publisher = it) }, "出版方或期刊", max = 160)
        Field(meta.code, { meta = meta.copy(code = it) }, "ISBN 或 DOI", max = 160)
    }
    LightAction("选 TXT、MD 或 PDF", enabled = !busy) {
        if (raw.isNotBlank()) warn = true else browse()
    }
    if (warn)
        Confirm("替换当前输入？", "将用新文件的内容替换未保存的文本。", "选文件", false, { warn = false }) {
            warn = false
            browse()
        }
    if (raw.isEmpty() && !busy) {
        val list =
            s.real.filter {
                it.accessible &&
                    !it.hidden &&
                    !it.protected &&
                    !it.reviewSource &&
                    it.movie == null &&
                    it.links.isEmpty() &&
                    it.source.isNotBlank()
            }
        if (list.isNotEmpty()) {
            var open by remember { mutableStateOf(false) }
            Link("从普通资料复制文字") { open = !open }
            if (open)
                list.take(50).forEach { entry ->
                    Link(entry.question.take(80)) {
                        raw = entry.source
                        kind = "文本"
                        selected = entry
                        jump(0)
                        if (b == null && title.isBlank()) title = entry.question.take(160)
                    }
                }
        }
    }
    if (!busy) {
        key(first) {
            Field(
                raw.substring(first, last),
                { part ->
                    if (part.length > 12000) issue = "这一段超过 12000 字，已保留原文。长文请从文件导入。"
                    else if (raw.length - last + first + part.length > 800000)
                        issue = "合并后超过 80 万字，原文未变。"
                    else {
                        raw = raw.substring(0, first) + part + raw.substring(last)
                        last = first + part.length
                        kind = "本人校正"
                        issue = ""
                    }
                },
                "长文正文",
                "长文请从文件导入，按 # 或第几章自动建目录。",
                lines = 6,
                max = 800001,
            )
        }
        Body("预览 " + first + " – " + last + " / " + raw.length + " 字 · 保存时包含全部文字。", 14, Sub)
        if (first > 0)
            Link("上一段预览") {
                var i = maxOf(0, first - 3600)
                if (i > 0 && raw[i].isLowSurrogate()) i--
                val end = first
                jump(i)
                last = end
            }
        if (last < raw.length) Link("下一段预览") { jump(last) }
    }
    Body("本机只保存文字副本、版次和页码，不保留原 PDF。请核对扫描缺页、双栏顺序和公式。编辑会改变内容，原件之后的变更不会传过来。", 14, Sub)
    if (raw.length >= 12000 && first == 0 && last == 12000)
        Body("手动粘贴单段上限 12000 字。更长文本请从文件导入。", 14, Ochre)
    if (issue.isNotBlank()) Body(issue, 14, Red)
    if (pending.isNotBlank()) Body(pending, 14, Pine)
    Action(
        if (b != null) "保存新版" else "存入并阅读",
        enabled = !busy && title.isNotBlank() && meta.label.isNotBlank() && raw.isNotBlank(),
    ) {
        busy = true
        pending = "正在整理目录…"
        issue = ""
        val text = raw
        val prior = selected
        val info = meta
        vm.job {
            try {
                if (prior != null) require(shelf.value.entry(prior.id) == prior)
                val edition =
                    withContext(Dispatchers.Default) {
                        Edition.sections(text, info.copy(offset = offset.toInt()), kind)
                    }
                if (b == null) {
                    val v = Volume(title, course, listOf(edition))
                    shelve(v)
                    vm.replace(Place.VOLUME, v.id)
                } else {
                    volume(b.id) { it.add(edition) }
                    vm.notice("已保留原版，请在换版核对中逐条关联。")
                    vm.back()
                }
            } catch (t: CancellationException) {
                throw t
            } catch (_: Exception) {
                issue = "核对资料状态、页码差、版次是否重复及容量。每版最多 80 万字、2 万句和 3000 页。"
            } finally {
                busy = false
                pending = ""
            }
        }
    }
}
