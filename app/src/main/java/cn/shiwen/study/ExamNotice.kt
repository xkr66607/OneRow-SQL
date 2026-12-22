package cn.shiwen.study

import androidx.compose.runtime.*
import cn.shiwen.core.*

@Composable
fun NoticeLookup(vm: StudyModel, w: Workbook) {
    var selected by remember { mutableStateOf("") }
    val rows =
        w.joins.filter { r ->
            r.active &&
                w.joinFor(r.course)?.id == r.id &&
                r.notice.isNotBlank() &&
                vm.semesters.any { it.id == r.course }
        }
    if (rows.isEmpty()) {
        Caption("没有已保存的本班通知。可以在对应课程的「我的班级范围」补充通知与出处。")
        return
    }
    Panel {
        Label("只查一份本班通知")
        Caption("选择当前教学班，限本次在本机核对。不会发送给模型。")
        rows.forEach { r ->
            val info = vm.semesters.first { it.id == r.course }
            val active = selected == r.id + "@" + r.at
            LightAction(
                (if (active) "收起" else "查阅") + " · " + info.title + " · " + r.classTitle(),
            ) {
                selected = if (active) "" else r.id + "@" + r.at
            }
            if (active) key(selected) { ExamNotice(vm, r, info) }
        }
    }
}

@Composable
fun ClassEvidence(vm: StudyModel, row: CourseJoin, info: CourseInfo) {
    var open by remember(row.id, row.at) { mutableStateOf(false) }
    Link(if (open) "收起考试通知" else "下周考什么？核对本班通知") { open = !open }
    if (open) ExamNotice(vm, row, info)
}

@Composable
private fun ExamNotice(vm: StudyModel, row: CourseJoin, info: CourseInfo) {
    var personal by remember(row.id, row.at) { mutableStateOf("") }
    val answer =
        remember(row, info, vm.today, personal) {
            examEvidence(row, info.id, info.version, info.chapters, vm.today.date(), personal)
        }
    Label(answer.headline, 16)
    Caption("下周 " + answer.window + "　仅核对你保存的通知，未连接学校。")
    Label(info.title + " · " + row.classTitle(), 15)
    if (row.source.isNotBlank()) Caption("出处　" + row.source)
    if (answer.date.isNotBlank()) Body("原文日期　" + answer.date, 15)
    answer.reasons.forEach { Body(it, 14, Ochre) }
    if (answer.evidence.isEmpty()) Caption("没有可引用的考试通知。")
    else answer.evidence.forEach { (line, s) -> Body("第 " + line + " 行　" + s, 14) }
    if (answer.sections.isNotEmpty()) {
        Caption("通知可对应 " + answer.sections.size + " 节。可回原讲义核对，未改动组卷或日程。")
        CourseChips {
            answer.sections.forEach { id -> Link(id) { vm.go(Place.SEMESTER, info.id, id) } }
        }
        if (answer.missing.isNotEmpty()) Body("待核对　" + answer.missing.joinToString("、"), 14)
        else {
            Field(personal, { personal = it }, "对照我的复习笔记（选填节号）", "例如 1.8、5.2、12.3", max = 400)
            if (answer.extra.isNotEmpty())
                Label("仅笔记多列，通知未列　" + answer.extra.joinToString("、"), 15, Ochre)
            if (answer.unmatched.isNotEmpty())
                Caption("笔记暂未匹配　" + answer.unmatched.joinToString("、"))
            if (personal.isNotBlank() && answer.extra.isEmpty() && answer.unmatched.isEmpty())
                Caption("输入的节次都在上述范围内。")
        }
    }
}
