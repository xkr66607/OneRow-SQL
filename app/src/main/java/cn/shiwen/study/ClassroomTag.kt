package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

private val classKinds = listOf("疑问", "老师明确要求", "任务", "自己的推测", "私人想法", "板书", "手写")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassTags(type: String, select: (String) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        classKinds
            .filter { it != "板书" && it != "手写" }
            .forEach { t -> Choose(t, type == t) { select(t) } }
    }
}

@Composable
fun ClassroomTag(vm: StudyModel, e: Entry, l: Lecture, s: Shelf) {
    val a = e.anchor
    val current = a.classroom ?: ClassMarker()
    var editor by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf(false) }
    var speaker by remember(e.id) { mutableStateOf(current.speaker) }
    var chapter by remember(e.id) { mutableStateOf(current.chapter) }
    var role by remember(e.id) { mutableStateOf(current.type) }
    var busy by remember { mutableStateOf(false) }
    Label(
        listOf(current.type, current.speaker, current.chapter)
            .filter { it.isNotBlank() }
            .joinToString(" · "),
        15,
    )
    Link(if (editor) "收起标记信息" else "改说话人、标记和章节") { editor = !editor }
    if (editor) {
        if (e.protected || role != "私人想法") ClassTags(role) { role = it }
        Field(speaker, { speaker = it }, "说话人", "例如 课堂助教", max = 48)
        Field(chapter, { chapter = it }, "所属章节", max = 64)
        if (role == "私人想法" && !e.protected) Caption("保存后，会将本条设为保密记录。录音原件只在本机保存。")
        LightAction("保存标记信息", enabled = !busy) {
            if (!busy) {
                busy = true
                val change =
                    current.copy(type = role, speaker = speaker.trim(), chapter = chapter.trim())
                vm.job {
                    try {
                        edit(e.id) { old ->
                            check(
                                old.anchor == a &&
                                    old.privacyEpoch == e.privacyEpoch &&
                                    !old.hidden,
                            )
                            old.copy(
                                anchor = a.copy(classroom = change),
                                protected = old.protected || change.type == "私人想法",
                            )
                        }
                        editor = false
                        vm.notice("已保存标记分类和章节")
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
    Link(if (recent) "收起此前五分钟" else "回顾此前五分钟") { recent = !recent }
    if (recent) {
        Caption("截至 " + stamp(a.markMs) + "，按有效录音时间列出你标过的内容，不推测缺失讲解。")
        val rows =
            s.items
                .filter {
                    it.accessible &&
                        !it.hidden &&
                        !it.waitingForCheck &&
                        it.anchor.recording == l.id &&
                        it.anchor.markMs in (a.markMs - 300000)..a.markMs
                }
                .sortedBy { it.anchor.markMs }
        rows.takeLast(45).forEach { item ->
            val pos = item.anchor
            val meta = pos.classroom ?: ClassMarker()
            val visible = !item.protected || item.id == e.id
            val tag =
                if (visible)
                    listOf(meta.type, meta.speaker, meta.chapter)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                else "保密记录"
            LineItem(
                stamp(pos.markMs) + " · " + tag,
                Icons.Outlined.BookmarkBorder,
                if (visible) item.question else "打开本人记录",
            ) {
                vm.item(item.id)
            }
            if (visible && item.draft == null && !item.protectsAnswer) {
                meta.quotes
                    .filter { item.source.contains(it.text) }
                    .takeLast(2)
                    .forEach { Body(it.text.take(160), 14, Sub) }
            }
        }
        if (rows.size > 45) Caption("仅显示最近 45 条。其余请回到录音查看。")
    }
}

@Composable
fun ClassClip(
    vm: StudyModel,
    e: Entry,
    l: Lecture,
    clip: Clip,
    locked: Boolean,
    clear: () -> Unit,
) {
    val a = e.anchor
    val meta = a.classroom ?: ClassMarker()
    val t = a.markMs.coerceIn(0, l.duration)
    val zone = Cut.segment(t, l.duration, l.gaps, meta.part)
    var select by remember(clip) { mutableStateOf(false) }
    var start by remember(clip) { mutableLongStateOf(clip.start) }
    var end by remember(clip) { mutableLongStateOf(clip.end) }
    var busy by remember { mutableStateOf(false) }
    fun apply(range: Clip?) {
        if (busy || locked) return
        busy = true
        vm.job {
            try {
                edit(e.id) { old ->
                    check(old.anchor == a && old.privacyEpoch == e.privacyEpoch && !old.hidden)
                    val mark = meta.copy(selection = range)
                    if (range != null)
                        require(Cut.window(t, l.duration, l.gaps, mark = mark) == range)
                    old.copy(anchor = a.copy(classroom = mark, extendMs = 0))
                }
                clear()
                select = false
                vm.notice(if (range == null) "已恢复默认范围" else "已保存本次范围")
            } finally {
                busy = false
            }
        }
    }
    if (!locked) {
        if (!select) {
            Link("调整标记回听范围") { select = true }
            if (meta.selection != null) Link("恢复默认选段") { apply(null) }
        } else {
            Label("从 " + stamp(start) + " 到 " + stamp(end), 15)
            if (zone.start < t)
                Slider(
                    start.toFloat(),
                    { start = it.toLong() },
                    valueRange = zone.start.toFloat()..t.toFloat(),
                    modifier = Modifier.semantics { contentDescription = "回听起点" },
                )
            if (zone.end > t)
                Slider(
                    end.toFloat(),
                    { end = it.toLong() },
                    valueRange = t.toFloat()..zone.end.toFloat(),
                    modifier = Modifier.semantics { contentDescription = "回听终点" },
                )
            Caption("不能越过暂停处，单段最长十分钟。不会剪掉原音。")
            LightAction("保存范围", enabled = !busy && end - start in 1..600000) {
                apply(Clip(start, end))
            }
            Link("取消调整") {
                select = false
                start = clip.start
                end = clip.end
            }
        }
    }
    if (!e.protectsAnswer && e.draft == null && !e.hidden)
        meta.quotes
            .filter {
                it.text.isNotEmpty() &&
                    e.source.contains(it.text) &&
                    it.clip.start >= zone.start &&
                    it.clip.end <= zone.end
            }
            .forEach { q ->
                Body(q.text, 14, Sub)
                Player(vm, l, q.clip, "回听已核对的原文")
                if (!e.protected && !e.sample && e.accessible && !e.reviewSource)
                    Link("用这句排日程") {
                        vm.go(Place.AGENDA, "notice", e.id + "~" + meta.quotes.indexOf(q))
                    }
            }
}
