package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun AnswerCapture(
    vm: StudyModel,
    existing: String,
    artwork: String? = null,
    adopt: (String) -> Unit,
) {
    val spoken = artwork == null
    var show by remember(artwork) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Link(if (spoken) "口述作答" else "试读图中文字") {
        focus.clearFocus(force = true)
        show = true
    }
    if (!show) return
    val ctx = LocalContext.current
    var text by remember(artwork) { mutableStateOf<String?>(null) }
    var problem by remember(artwork) { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { show = false }
    if (artwork != null)
        LaunchedEffect(artwork) {
            try {
                val value =
                    withContext(Dispatchers.IO) {
                        val page = Paper.decode(ctx, vm.store.db.read(artwork))
                        try {
                            LocalMedia.readText(ctx, page.bitmap, null)
                        } finally {
                            page.bitmap.recycle()
                        }
                    }
                if (value.isBlank() || value.length > 2500) problem = true else text = value
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                problem = true
            }
        }
    if (text == null) {
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Head(if (spoken) "只录本人的作答" else "试读手写解答", 20) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (spoken) {
                        Caption("最长 20 秒。在本机转写，核对后再加到作答。切到后台即放弃，原声不保存。")
                        Dictate(vm) { value ->
                            if (value.length <= 2500) text = value else problem = true
                        }
                    } else Caption("本机识别中…")
                    if (problem) Caption("没有可用的结果。请对照原稿手动填写。")
                }
            },
            confirmButton = { Link("返回作答") { show = false } },
            containerColor = PaperWhite,
        )
        return
    }
    ReviewAnswerText(checkNotNull(text), spoken, existing, { show = false }) { value ->
        adopt(value)
        show = false
    }
}

@Composable
fun ReviewAnswerText(
    candidate: String,
    spoken: Boolean,
    existing: String,
    dismiss: () -> Unit,
    adopt: (String) -> Unit,
) {
    var draft by remember(candidate) { mutableStateOf(candidate) }
    val result = listOf(existing, draft.trim()).filter { it.isNotEmpty() }.joinToString("\n")
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Head("请先核对识别结果", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Caption("仔细核对数字、单位和符号。确认后追加到已有答案，不会自动提交。")
                Field(
                    draft,
                    { draft = it },
                    if (spoken) "校对语音作答" else "核对图中答案",
                    "请修正误识别的字和符号",
                    3,
                    max = 2500,
                )
                if (result.length > 2500) Caption("作答超过 2500 字，请先缩短。")
            }
        },
        confirmButton = {
            if (draft.isNotBlank() && result.length <= 2500) Link("把校对稿加到作答") { adopt(result) }
        },
        dismissButton = { Link("不用这份草稿", onClick = dismiss) },
        containerColor = PaperWhite,
    )
}

@Composable
fun AnswerTrace(e: Entry, a: Attempt) {
    val w = a.submitted
    val old =
        e.attempts
            .takeWhile { it.id != a.id }
            .lastOrNull {
                it.variant == 0 &&
                    it.version == a.version &&
                    it.objection.isBlank() &&
                    !e.invalid(it)
            }
    if (w.dictated) Caption("采用过校对后的口述 · 未保留原声")
    if (w.detached) Caption("此记录未含原附图。")
    w.initialAnswer?.let {
        Label("首次求助前", 14, Pine)
        if (it.response.isNotBlank()) Body(it.response)
        if (it.reasoning.isNotBlank()) Caption("当时的理由 · " + it.reasoning)
        if (it.pictured) Caption("当时已附图")
        if (it.dictated) Caption("当时已采用口述")
    }
    when {
        w.help != Aid.NONE -> Caption("本次用过帮助，不计为独立复测。")
        old != null && (a.variant == 0 || a.prompt.trim() == old.prompt.trim()) ->
            Caption("原题重做，不计为换条件复测。")
        old != null && a.onDay <= old.onDay -> Caption("同日换题，未验证隔日独立完成。")
        old != null && e.grade(a).result == Result.OPEN -> Caption("换题作答由本人核对，不能据此认定已经掌握。")
    }
}

@Composable
fun AttachedAnswer(vm: StudyModel, e: Entry, a: Attempt) {
    var confirm by remember(a.id) { mutableStateOf(false) }
    StoredPage(vm, e.copy(anchor = Anchor(image = a.submitted.artwork)))
    Caption("附图只在本机。此条暂停同步，其他设备保留此前文字。")
    Link("移除本次附图") { confirm = true }
    if (confirm)
        Confirm(
            "移除本机附图？",
            "保留文字记录，移除后无法恢复原图。没有其他附图时，普通资料可重新同步。",
            "移除附图",
            danger = true,
            close = { confirm = false },
        ) {
            vm.edit(e) { old ->
                check(old.accessible && !old.hidden && !old.reviewSource)
                old.copy(
                    attempts =
                        old.attempts.map {
                            if (it.id == a.id && it.submitted.artwork == a.submitted.artwork)
                                it.copy(submitted = it.submitted.withoutAnswerPhoto())
                            else it
                        },
                )
            }
        }
}
