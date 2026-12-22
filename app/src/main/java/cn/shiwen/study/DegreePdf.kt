package cn.shiwen.study

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.shiwen.core.*
import kotlinx.coroutines.*

internal data class DegreeImage(val page: Page, val version: String)

internal fun degreeOriginal(
    ctx: Context,
    bytes: ByteArray,
    number: Int,
    expected: DegreeProof?,
): DegreeImage {
    val version = degreePdfVersion(bytes)
    require(expected == null || expected.version == version && expected.page == number) {
        "原件版本不一致，未打开。请重选原文件，或先解除旧关联再核对新版。"
    }
    require(number in 1..9999) { "请填写 1 到 9999 的文件页。" }
    val page = Paper.decode(ctx, bytes, number)
    // The general reader clamps an invalid page to the document bounds. Never use it as evidence.
    if (page.number != number) {
        page.bitmap.recycle()
        throw IllegalArgumentException("页码超出文件范围，请核对实际页序。")
    }
    return DegreeImage(page, version)
}

@Composable
internal fun DegreePdfDialog(
    title: String,
    line: String,
    sheet: String,
    row: Int,
    source: String,
    reference: DegreeProof?,
    close: () -> Unit,
    change: (DegreeProof?) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember {
        mutableStateOf((reference?.page ?: degreeSourcePage(source)).toString())
    }
    var preview by remember { mutableStateOf<DegreeImage?>(null) }
    var busy by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf("") }
    var large by remember { mutableStateOf(false) }
    var unlink by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val number = text.toIntOrNull()?.takeIf { it in 1..9999 && !text.startsWith("0") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                revision++
                preview = null
                busy = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // One user-selected document per preview. No saved URI or persistable grant.
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null && number != null) {
                val current = ++revision
                busy = true
                preview = null
                issue = ""
                large = false
                scope.launch {
                    try {
                        val image =
                            withContext(Dispatchers.IO) {
                                degreeOriginal(ctx, Paper.import(ctx, uri), number, reference)
                            }
                        if (revision == current) preview = image
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IllegalArgumentException) {
                        if (revision == current)
                            issue =
                                when {
                                    e.message?.startsWith("原件版本") == true ||
                                        e.message?.startsWith("页码超出") == true -> e.message.orEmpty()
                                    else -> "无法核对，请检查文件授权、PDF 格式及页码范围。未替换原关联。"
                                }
                    } catch (_: Exception) {
                        if (revision == current) issue = "无法核对，请检查文件授权、PDF 格式及页码范围。未替换原关联。"
                    } finally {
                        if (revision == current) busy = false
                    }
                }
            }
        }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.fillMaxSize()
                .background(Milk)
                .safeDrawingPadding()
                .imePadding()
                .padding(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Head(title + " · 对照原件", 19, Modifier.weight(1f))
                Link("关闭") { close() }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Body(line, 15)
                Caption(
                    "请选择有权使用的本地 PDF 原件，最多 24 MiB。按文件实际页序计数，封面算第一页。仅在本次查看时读取，不保存文件或路径。标记核对后，页码和版本摘要会随加密方案同步。",
                )
                if (reference == null && !busy)
                    Field(
                        text,
                        {
                            text = it
                            preview = null
                            issue = ""
                        },
                        "原件文件页",
                        max = 4,
                    )
                if (reference != null) Body("已记住文件第 " + reference.page + " 页 · 需重新选择原件")
                if (number == null) Caption("请填 1 到 9999 的整数页码。")
                LightAction(
                    if (busy) "正在核对，请稍候" else "选择本机 PDF 核对",
                    enabled = !busy && number != null,
                ) {
                    preview = null
                    pick.launch("application/pdf")
                }
                if (issue.isNotBlank()) Body(issue, 15, Red)
                preview?.let { v ->
                    Body(
                        (if (reference == null) "首次打开，请本人逐项核对" else "文件与上次核对的版本一致") +
                            " · 文件页 " +
                            v.page.number +
                            " / " +
                            v.page.total,
                    )
                    Link(if (large) "适合宽度" else "放大原页") { large = !large }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val width = if (large) maxWidth * 2.5f else maxWidth
                        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            Image(
                                v.page.bitmap.asImageBitmap(),
                                "核对原件文件页 " + v.page.number,
                                Modifier.width(width)
                                    .aspectRatio(
                                        v.page.bitmap.width.toFloat() / v.page.bitmap.height,
                                    ),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                    if (reference == null)
                        Action("本人已核对，记住此版和页码") {
                            change(DegreeProof(sheet, row, v.page.number, v.version))
                        }
                }
                Caption("匹配只说明文件字节一致，学籍与认定仍以校方为准。文件不再可用时，解除关联即可保留手填记录。")
                if (reference != null) Link("解除本行 PDF 关联") { unlink = true }
            }
        }
    }
    if (unlink)
        Confirm("解除原件关联？", "仅移除本行的文件摘要和页码，导入文本保持不变。", "确认解除", true, { unlink = false }) {
            change(null)
        }
}
