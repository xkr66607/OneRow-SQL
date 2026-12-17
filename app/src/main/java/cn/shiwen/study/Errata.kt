package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowRightAlt
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun Errata(vm: StudyModel, s: Shelf) {
    val applied = s.profile.demo
    val examples = remember(vm.today) { Corrections.demonstration(vm.today) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var reset by remember { mutableStateOf(false) }
    var replaceReport by remember { mutableStateOf(false) }
    val scenario = examples[selected]
    val item = if (applied) scenario.after else scenario.before
    val tabs = listOf("甲 · 曾被判错", "乙 · 看过解析", "丙 · 无关题")
    FlowPage(
        vm,
        "勘误实验",
        actions = {
            if (applied) Link("重置示例") { reset = true }
        },
        footer = {
            Foot {
                if (!applied)
                    Action(
                        "确认教师勘误，查看影响",
                        Modifier.fillMaxWidth(),
                        Icons.Outlined.PublishedWithChanges,
                    ) {
                        vm.job { settings { it.copy(demo = true) } }
                    }
                else
                    Action(
                        if (selected < 2) "查看" + tabs[selected + 1].take(1) + "的记录" else "完成对照",
                        Modifier.fillMaxWidth(),
                        Icons.AutoMirrored.Outlined.ArrowRightAlt,
                    ) {
                        if (selected < 2) selected++ else vm.back()
                    }
            }
        },
    ) {
        Head("一条勘误，三份记录")
        Caption("虚构的课堂演示，独立于个人笔记。先看旧记录，再确认老师的新版本。")
        Panel(bg = if (applied) Bud else Sand) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("统计学基础 · 月度销量", modifier = Modifier.weight(1f))
                Chip(if (applied) "v2 已核实" else "v1 待更正", PaperWhite)
            }
            Body(Lessons.erratum)
            Separation()
            Label("旧解析", 14, Ochre)
            Text(
                Lessons.wrongLine,
                fontSize = 15.sp,
                color = Ochre,
                textDecoration = if (applied) TextDecoration.LineThrough else TextDecoration.None,
            )
            Label("教师勘误 · 仅调整环比题", 14, Pine)
            Body(Lessons.correctedLine)
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tabs.forEachIndexed { i, label -> Choose(label, selected == i) { selected = i } }
        }
        Head(scenario.name, 19)
        if (applied)
            Notice(
                scenario.notice,
                if (selected == 2) "不涉及本题" else "处理结果",
                if (selected == 1) Sand else Bud,
                Icons.AutoMirrored.Outlined.FactCheck,
            )
        Panel {
            Label("原始记录")
            Body(item.question)
            if (item.attempts.isEmpty()) {
                Caption("只读过旧版讲解，没有作答过程。")
                Chip("掌握情况未验证", Sand, Ochre)
            }
            item.attempts.forEachIndexed { index, a ->
                if (index > 0) {
                    Separation()
                    Label("之后的独立复测", 14, Pine)
                    Body(a.prompt)
                }
                Body("${a.submitted.response}　${a.submitted.reasoning}")
                val original = a.original.result.label
                val mark = item.grade(a).result.label
                Chip(
                    if (original != mark) "$original  →  $mark" else mark,
                    if (item.grade(a).result == Result.BAD) SoftRed else Bud,
                    if (item.grade(a).result == Result.BAD) Red else Pine,
                )
            }
        }
        if (selected == 1)
            Panel {
                Label("乙的报告片段")
                Body(s.profile.demoReport.ifBlank { item.report })
                if (applied && s.profile.demoReport.isEmpty()) {
                    Caption("此句引用了旧解析。只有作者确认才修改。")
                    LightAction("以作者身份复核修改", Modifier.fillMaxWidth()) { replaceReport = true }
                } else if (applied) Caption("作者已确认修改，旧文可在重置示例后查看。")
                if (applied) Link("自选复练，不预判掌握状态") { vm.openSample(Kind.RATIO) }
            }
        if (item.plans.isNotEmpty())
            Panel {
                Label("1 项计划 · ${item.plans.size} 个原因")
                scenario.before.plans.forEach { p ->
                    val removed = p !in item.plans
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (removed) Icons.Outlined.RemoveCircleOutline
                            else Icons.Outlined.CheckCircle,
                            null,
                            tint = if (removed) Fine else Pine,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(9.dp))
                        Body(p.origin.label, 15, if (removed) Fine else Ink, Modifier.weight(1f))
                        Caption(if (removed) "已撤销" else p.due.date().toString())
                    }
                }
            }
        Caption("这里演示本机练习的修订，不更改校内成绩，也不访问其他同学的数据。")
    }
    if (reset)
        Confirm(
            "恢复到勘误前？",
            "仅重置三份示例与报告修改，你自己的笔记和练习保留。",
            "重置",
            close = { reset = false },
        ) {
            vm.job {
                settings { it.copy(demo = false, demoReport = "") }
                selected = 0
            }
        }
    if (replaceReport)
        Confirm(
            "替换这句话？",
            "修改为“根据更正后的讲义，三月销量环比增长 10%。”",
            "作者确认",
            close = { replaceReport = false },
        ) {
            vm.job { settings { it.copy(demoReport = "根据更正后的讲义，三月销量环比增长 10%。") } }
        }
}
