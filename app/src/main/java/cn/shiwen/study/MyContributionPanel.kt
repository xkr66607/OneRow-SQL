package cn.shiwen.study

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import cn.shiwen.core.StudioRoom
import cn.shiwen.core.now
import java.text.Normalizer
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable

@Serializable
internal data class MemberContribution(
    val rev: Int,
    val support: Int,
    val limit: Int,
    val question: Int,
    val connection: Int,
    val merged: Int,
    val assigned: Int,
    val finished: Int,
) {
    val count
        get() = support + limit + question + connection

    val empty
        get() = count + assigned == 0

    init {
        require(
            rev > 0 &&
                listOf(support, limit, question, connection).all { it in 0..160 } &&
                count <= 160,
        )
        require(merged in 0..count && assigned in 0..64 && finished in 0..assigned)
    }

    fun render(summary: String) = buildList {
        add("小组共读 · 我的贡献")
        add("本次入组记录 · 房间版本 " + rev)
        add("批注 " + count + " 条，已并入共同稿 " + merged + " 条")
        add("支持 " + support + " · 局限 " + limit + " · 待核 " + question + " · 跨科联系 " + connection)
        add("认领任务 " + assigned + " 项，已完成 " + finished + " 项")
        if (summary.isNotBlank()) add("本人自述（未经核实）　" + summary.trim())
        add("个人留存，不代表小组认证。")
    }
        .joinToString("\n")
}

// This only detects obvious overlap. Nothing is sent to an external checker.
private val separators = Regex("[^\\p{L}\\p{N}]")
private val contact = Regex("[\\p{C}\\p{Zl}\\p{Zp}@]|https?:|www[.]|://", RegexOption.IGNORE_CASE)

private fun compact(s: String) =
    Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().replace(separators, "")

private fun summaryProblem(raw: String, b: StudioRoom): String {
    val key = compact(raw)
    if (key.isEmpty() || raw.length > 160) return "用自己的话写一句贡献，最多 160 字。"
    if (
        contact.containsMatchIn(Normalizer.normalize(raw, Normalizer.Form.NFKC)) ||
            Regex("[0-9]{6}").containsMatchIn(key)
    )
        return "请去掉联系方式、长编号、链接和换行。"
    val names =
        b.members.map { it.alias } +
            b.notes.map { it.alias } +
            b.tasks.map { it.alias } +
            b.invites.map { it.alias }
    if (names.map(::compact).any { it.isNotEmpty() && key.contains(it) })
        return "请去掉成员称呼，用自己的话说清做了什么。"
    val fragments = buildList {
        add(b.title)
        add(b.source)
        addAll(b.lines)
        b.notes.forEach { add(it.text) }
        b.tasks.forEach { add(it.text) }
        b.workshop?.let { w ->
            add(w.question)
            w.people.forEach {
                add(it.meaning)
                add(it.boundary)
            }
            w.paths.forEach {
                add(it.bridge)
                add(it.limit)
            }
            w.options.forEach { add(it.reason) }
        }
    }
        .map(::compact)
    val original = "请改写与房间材料重复的片段，不要粘贴原文或批注。"
    if (fragments.any { it.length >= 4 && key.contains(it) }) return original
    val room = fragments.joinToString("\n")
    if (key.windowed(6).any { room.contains(it) }) return original
    return ""
}

internal data class ContributionSave(val stats: MemberContribution, val summary: String)

private suspend fun RoomWork.contribution(rev: Int): MemberContribution {
    val result = w.client.call<MemberContribution>("myContribution", "room" to id, "rev" to rev)
    check(result.rev == rev && enabled && w.vm.studio === w.session)
    return result
}

// Register above the room's foreground-only content. During the Android system picker
// only the checked counters and optional personal statement remain in memory.
@Composable
internal fun rememberContributionSave(
    desk: RoomWork,
    visible: Boolean,
): (ContributionSave) -> Unit {
    val w = desk.w
    val resolver = LocalContext.current.contentResolver
    var pending by remember(desk) { mutableStateOf<ContributionSave?>(null) }
    var chosen by remember(desk) { mutableStateOf<Uri?>(null) }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            if (uri == null) pending = null else if (pending != null) chosen = uri
        }
    LaunchedEffect(visible, chosen, desk) {
        if (!visible) return@LaunchedEffect
        val uri = chosen ?: return@LaunchedEffect
        val selected = pending ?: return@LaunchedEffect
        var writing = false
        try {
            check(uri.scheme == ContentResolver.SCHEME_CONTENT && w.vm.studio === w.session)
            val b = w.client.call<StudioRoom>("room", "room" to desk.id)
            check(b.id == desk.id && b.rev == selected.stats.rev && b.writing && !b.discussionOnly)
            check(selected.summary.isEmpty() || summaryProblem(selected.summary, b).isEmpty())
            val current = desk.contribution(b.rev)
            check(current == selected.stats && !current.empty && b.expires > now())
            val bytes = current.render(selected.summary).encodeToByteArray()
            writing = true
            withContext(Dispatchers.IO) {
                ensureActive()
                checkNotNull(resolver.openOutputStream(uri, "wt")).use { out ->
                    ensureActive()
                    out.write(bytes)
                }
            }
            w.vm.notice("已保存我的贡献，文件副本无法撤回。")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!writing) {
                desk.hide()
                if (e is StudioProblem) w.failed(e)
            }
            w.vm.notice(if (writing) "保存失败，请检查目标位置和剩余空间。" else "未能核对权限或版本，未写入贡献。请重新预览，已选位置可能留下空文件。")
        } finally {
            pending = null
            chosen = null
        }
    }
    return { selection ->
        if (
            desk.enabled &&
                pending == null &&
                desk.current?.rev == selection.stats.rev &&
                !selection.stats.empty
        ) {
            pending = selection
            try {
                save.launch("拾问-我的贡献.txt")
            } catch (_: Exception) {
                pending = null
                w.vm.notice("未能打开系统文件选择器。")
            }
        }
    }
}

@Composable
internal fun MyContributionPanel(desk: RoomWork, b: StudioRoom, save: (ContributionSave) -> Unit) {
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<MemberContribution?>(null) }
    var busy by remember { mutableStateOf(false) }
    var withText by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var approved by remember { mutableStateOf(false) }
    fun reset() {
        preview = null
        withText = false
        text = ""
        approved = false
    }
    Panel(bg = Celery) {
        Head("仅导出我的贡献", 18)
        Body("本次入组的批注与任务统计。文件不含房间标题、原文、成员身份、批注和任务正文。换版本、离开页面或断网后需重新预览。", 14, Sub)
        val stats = preview
        if (stats == null) {
            LightAction("预览本人贡献", enabled = !busy && !desk.w.busy) {
                busy = true
                scope.launch {
                    try {
                        val snapshot = desk.contribution(b.rev)
                        if (snapshot.rev == desk.current?.rev && b.expires > now())
                            preview = snapshot
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        desk.hide()
                        desk.w.failed(e)
                        desk.w.vm.notice("未能核对版本或权限，没有导出。请联网刷新后重新预览。")
                    } finally {
                        busy = false
                    }
                }
            }
        } else {
            if (stats.empty) Body("本次入组尚无本人批注或认领记录。")
            else {
                Toggle("附上本人原创说明", withText) {
                    withText = it
                    text = ""
                    approved = false
                }
                val issue = if (withText) summaryProblem(text, b) else ""
                if (withText) {
                    Field(
                        text,
                        {
                            text = it
                            approved = false
                        },
                        "本人原创说明",
                        max = 160,
                    )
                    Body("仅在此处填写，不上传。请勿包含姓名、联系方式或私料。自动检查可能有遗漏。", 14, Sub)
                    if (issue.isNotEmpty()) Body(issue, 14, Red)
                }
                Head("文件全文预览", 16)
                Body(stats.render(text), 15)
                if (issue.isEmpty()) Toggle("已核对不含私料，知道副本无法撤回", approved) { approved = it }
                Action("复核并保存贡献", enabled = issue.isEmpty() && approved && !desk.w.busy) {
                    save(ContributionSave(stats, text))
                    reset()
                }
            }
            Link("取消预览") { reset() }
        }
    }
}
