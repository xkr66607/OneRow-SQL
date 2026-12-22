package cn.shiwen.study

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun ClassReminder(
    vm: StudyModel,
    s: Shelf,
    video: VideoLecture,
    b: VideoBookmark,
    disabled: Boolean,
) {
    val context = LocalContext.current
    val ref = "mark-" + b.id
    val prior =
        s.term.tasks.firstOrNull { t ->
            t.basis.any { it.from == ref && it.version == "class-video-v1" }
        }
    var show by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("完成课堂作业") }
    var date by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var detected by remember { mutableStateOf(false) }
    LightAction(if (prior == null) "把作业加入日程" else "查看作业日程", enabled = !disabled && !working) {
        if (prior != null) vm.go(Place.AGENDA, prior.id)
        else {
            val recorded =
                Instant.ofEpochMilli(video.created).atZone(ZoneId.systemDefault()).toLocalDate()
            val candidate = runCatching {
                Agenda.proposals(b.note, recorded.toString()).singleOrNull()?.takeIf {
                    it.date.isNotBlank()
                }
            }
                .getOrNull()
            date = candidate?.date.orEmpty()
            time = candidate?.time.orEmpty()
            detected = candidate != null
            show = true
        }
    }
    if (!show) return
    val item = NoticeItem(name.trim(), "交付", date, time, "", "")
    AlertDialog(
        onDismissRequest = { if (!working) show = false },
        title = { Head("确认课堂作业", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (b.note.isNotBlank()) Body(b.note)
                Caption(if (detected) "按录课当天推测日期，请核对。" else "未找到唯一日期，请选择。")
                Field(name, { name = it }, "日程标题", max = 140)
                LightAction("截止日期 · " + date.ifBlank { "选择" }) {
                    val base = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now() }
                    DatePickerDialog(
                            context,
                            { _, y, m, d -> date = LocalDate.of(y, m + 1, d).toString() },
                            base.year,
                            base.monthValue - 1,
                            base.dayOfMonth,
                        )
                        .show()
                }
                Field(time, { time = it }, "截止时刻", "全天，或 18:00", max = 5)
                if (item.valid() && s.term.conflicts(item).isNotEmpty()) Caption("与已有安排重叠，请核对时刻。")
                Caption("只保存标题、时间和随机定位码。开启同步后，日程可跨设备，原话、视频和标记仍留本机。删除录像不会删除日程。")
            }
        },
        confirmButton = {
            Action("确认加入日程", enabled = !working && item.valid()) {
                if (!working) {
                    working = true
                    vm.job {
                        try {
                            val task =
                                Todo(
                                    item.title,
                                    "课堂作业",
                                    "交付",
                                    item.date,
                                    item.time,
                                    basis =
                                        listOf(
                                            Basis(
                                                type = "课程",
                                                from = ref,
                                                version = "class-video-v1",
                                            ),
                                        ),
                                )
                            agenda { current ->
                                check(current.tasks.none { t -> t.basis.any { it.from == ref } })
                                current.set(task)
                            }
                            show = false
                            vm.notice("已加入日程。回看录像可从日程依据进入。")
                        } finally {
                            working = false
                        }
                    }
                }
            }
        },
        dismissButton = { Link("取消") { if (!working) show = false } },
    )
}

@Composable
internal fun ClassTaskOrigin(vm: StudyModel, ref: String) {
    val context = LocalContext.current
    Link("回到本机作业片段") {
        val from = vm.route.nonce
        vm.job {
            val mark = ref.removePrefix("mark-")
            val video =
                VideoArchive(db, context).list().singleOrNull { v -> v.marks.any { it.id == mark } }
            if (vm.route.nonce == from) {
                if (video != null)
                    vm.go(Route(Place.LIVE, video.id, opt = "video-review", incoming = mark))
                else vm.notice("本机已找不到这段录像，日程仍在。")
            }
        }
    }
}
