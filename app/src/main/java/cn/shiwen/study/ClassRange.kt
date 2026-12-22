package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*

@Composable
internal fun StudyScope(vm: StudyModel, info: CourseInfo, w: Workbook, close: () -> Unit) {
    val rows = w.joins.filter { it.course == info.id }.sortedByDescending { it.at }
    val origin = rows.firstOrNull()
    var selected by rememberSaveable { mutableStateOf(origin?.id.orEmpty()) }
    key(selected) {
        val stored = remember(selected) { rows.firstOrNull { it.id == selected } }
        val seed = remember {
            stored
                ?: CourseJoin(
                    course = info.id,
                    school = origin?.school.orEmpty(),
                    major = origin?.major.orEmpty(),
                    alias = origin?.alias.orEmpty(),
                    edition = origin?.edition.orEmpty(),
                )
        }
        var cohort by rememberSaveable { mutableStateOf(seed.cohort) }
        var source by rememberSaveable { mutableStateOf(seed.source) }
        var notice by rememberSaveable { mutableStateOf(seed.notice) }
        var chosen by rememberSaveable { mutableStateOf(seed.chapters) }
        var school by rememberSaveable { mutableStateOf(seed.school) }
        var alias by rememberSaveable { mutableStateOf(seed.alias) }
        var term by rememberSaveable { mutableStateOf(seed.term) }
        var major by rememberSaveable { mutableStateOf(seed.major) }
        var edition by rememberSaveable { mutableStateOf(seed.edition) }
        var outline by rememberSaveable { mutableStateOf(seed.outline) }
        var detail by rememberSaveable { mutableStateOf(false) }
        var showChapters by rememberSaveable { mutableStateOf(false) }
        var preview by rememberSaveable { mutableStateOf(false) }
        var classes by rememberSaveable { mutableStateOf(false) }
        var error by remember { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }
        val lines = remember(notice) { syllabusRows(notice) }
        val draft =
            seed.copy(
                cohort = cohort.trim(),
                source = source.trim(),
                notice = notice.trim(),
                chapters = chosen,
                school = school.trim(),
                major = major.trim(),
                alias = alias.trim(),
                term = term.trim(),
                edition = edition.trim(),
                outline = outline.trim(),
            )
        val plan = remember(info, chosen, outline) { info.classPlan(draft) }
        AlertDialog(
            onDismissRequest = close,
            title = { Head("我的班级范围", 21) },
            containerColor = PaperWhite,
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (rows.isNotEmpty()) {
                        Link(if (classes) "收起教学班" else "切换教学班 · " + rows.size) {
                            classes = !classes
                        }
                        if (classes)
                            rows.forEach { r ->
                                Link((if (r.id == selected) "✓ " else "") + r.classTitle()) {
                                    selected = r.id
                                }
                            }
                        if (selected.isNotBlank()) Link("另存新学期") { selected = "" }
                    }
                    Caption("通用目录有 " + info.size + " 节。按本班通知选择整章或填写课次，重复的节只算一次。")
                    Field(term, { term = it }, "学期", "2026 秋", max = 120)
                    Field(cohort, { cohort = it }, "教学班", "信息 2 班", max = 400)
                    Field(alias, { alias = it }, "本校课程名", "填好后可直接搜索", max = 180)
                    Link(if (detail) "收起教材信息" else "学校、专业与教材") { detail = !detail }
                    if (detail) {
                        Field(school, { school = it }, "学校", max = 160)
                        Field(major, { major = it }, "专业方向", max = 160)
                        Field(edition, { edition = it }, "本班用书与版次", max = 400)
                        info.editions.forEach { b ->
                            Link(b.title + " · " + b.edition) {
                                edition = (b.title + " · " + b.edition).take(400)
                            }
                        }
                        Caption("讲义沿用当前课程版本。若班级用书不同，请按标题核对节号。")
                    }
                    Field(
                        notice,
                        {
                            notice = it
                            preview = false
                        },
                        "班级通知或教学大纲",
                        "粘贴原文，也可留空",
                        lines = 2,
                        max = 12000,
                    )
                    if (notice.isNotBlank()) Link("从通知找课次") { preview = true }
                    if (preview) {
                        if (lines.isBlank()) Caption("暂未找到明确课次，可直接按节或整章选择。")
                        else {
                            Body(lines, 14)
                            Link("采用以上课次") {
                                val next =
                                    (outline.lines() + lines.lines())
                                        .filter { it.isNotBlank() }
                                        .distinct()
                                        .joinToString("\n")
                                if (next.length <= 12000) {
                                    outline = next
                                    preview = false
                                    error = ""
                                } else error = "课次太长，请整理后重试。"
                            }
                        }
                    }
                    Field(
                        outline,
                        { outline = it },
                        "按课次对照",
                        "第 3 讲：1.8、5.2\n第 4 讲：第 6 章、校内材料",
                        lines = 3,
                        max = 12000,
                    )
                    Caption("每行一次。填节号、完整节名或“第 3 章”，1.1–1.3 表示连续范围。未匹配项保留，不参与组卷。")
                    if (plan.stale) Caption("讲义已更新，请核对新目录再保存。")
                    if (plan.missing.isNotEmpty())
                        Body("待核 · " + plan.missing.take(8).joinToString("、"), 14)
                    Link(if (showChapters) "收起章节" else "按整章选择 · " + chosen.size + " 章") {
                        showChapters = !showChapters
                    }
                    if (showChapters) {
                        Link(if (chosen.isEmpty()) "全选" else "清除整章范围") {
                            chosen =
                                if (chosen.isEmpty()) info.chapters.map { it.id } else emptyList()
                        }
                        info.chapters.forEach { ch ->
                            Toggle(ch.id + "  " + ch.title, ch.id in chosen) { on ->
                                chosen = if (on) chosen + ch.id else chosen - ch.id
                            }
                        }
                    }
                    Field(source, { source = it }, "依据与日期", "如 12 月 8 日任课教师通知", max = 400)
                    Caption("保存后这份范围成为当前教学班，旧答卷不变。开启学习库同步时，班级信息随学习记录加密同步。")
                    if (error.isNotBlank()) Body(error, 14)
                }
            },
            confirmButton = {
                Column {
                    Caption("匹配 " + plan.sections.size + " 节 · 待核 " + plan.missing.size + " 项")
                    Link(if (saving) "保存中…" else "保存本班范围") {
                        if (!saving) {
                            saving = true
                            vm.job {
                                try {
                                    workbook { b ->
                                        val previous = b.joins.firstOrNull { it.id == seed.id }
                                        check(previous?.at == stored?.at) { "这份范围在别处改过，请重开核对。" }
                                        val latest = b.joinFor(info.id)
                                        val row =
                                            draft.copy(
                                                at = maxOf(now(), (latest?.at ?: 0) + 1L),
                                                active = latest?.active ?: true,
                                                outlineVersion = info.version,
                                            )
                                        b.copy(joins = b.joins.withNewest(row))
                                    }
                                    close()
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = { Link("取消", color = Sub) { close() } },
        )
    }
}
