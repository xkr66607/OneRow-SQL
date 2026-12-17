package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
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
import kotlin.math.roundToInt
import kotlinx.coroutines.*

@Composable
fun Journal(vm: StudyModel, s: Shelf) {
    var filter by rememberSaveable { mutableStateOf(ViewBy.ALL) }
    val rows = remember(s.items) { StudyLog.collect(s) }
    val week = remember(rows, vm.today) { StudyLog.week(rows, vm.today) }
    val max = week.maxOf { it.volume }.coerceAtLeast(1)
    val selected = remember(rows, filter) { rows.filter(filter::accepts) }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "学习足迹")
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Sides, end = Sides, top = 10.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Panel(bg = Night, pad = 18, gap = 12) {
                    Caption("近七天  ·  实际作答次数", color = Bud)
                    Head("${week.sumOf{it.volume}} 次作答", 24, color = PaperWhite)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        week.forEach { d ->
                            Column(
                                Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Body(d.volume.toString(), 13, PaperWhite)
                                Box(
                                    Modifier.height(72.dp)
                                        .width(18.dp)
                                        .clip(Mini)
                                        .background(Color.White.copy(alpha = .10f)),
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .fillMaxHeight(d.volume.toFloat() / max)
                                            .background(Color(0xff639684)),
                                    )
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .fillMaxHeight(d.correct.toFloat() / max)
                                            .background(Lime),
                                    )
                                }
                                Body(
                                    if (d.date == vm.today) "今"
                                    else d.date.date().dayOfMonth.toString(),
                                    13,
                                    Bud,
                                )
                            }
                        }
                    }
                    Body("亮色部分   ·   ${week.sumOf{it.correct}} 次无提示独立答对", 14, Lime)
                }
            }
            item {
                Caption("只统计个人记录。自评、看过提示或待确认的作答不并入独立答对。示例和停用材料不计入。")
            }
            item {
                Head("全部时间  ·  ${selected.size} 次", 19)
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    ViewBy.entries.forEach { option ->
                        Choose(option.title, filter == option) { filter = option }
                    }
                }
            }
            if (selected.isEmpty())
                item {
                    Panel(bg = Bud) {
                        Label(if (rows.isEmpty()) "从自己的材料开始" else "暂时没有这类记录")
                        Body(
                            if (rows.isEmpty()) "先记下一个问题。完成第一次作答后，会在这里留下可回看的记录。"
                            else "分类可交叉，同一份答卷只展示一次。",
                            14,
                            Sub,
                        )
                        Link(if (rows.isEmpty()) "记下一个问题" else "查看全部") {
                            if (rows.isEmpty()) vm.go(Place.CAPTURE) else filter = ViewBy.ALL
                        }
                    }
                }
            items(selected, key = { it.attempt.id }) { row ->
                val x = row.entry
                val a = row.attempt
                Panel(onClick = { vm.go(Place.RESULT, x.id, a.id) }) {
                    Caption(formatTime(a.at) + "   ·   " + if (x.protected) "仅本机" else x.course)
                    Label(if (x.protected) "保密记录" else a.prompt, 16, lines = 2)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Chip(row.outcome, if (row.pending) Sand else Bud)
                        Chip(a.submitted.help.label, MilkyTag, Sub)
                        if (row.crossDay) Chip("隔日换题", Lilac, Purple)
                    }
                    if (!x.protected && a.takeaway.isNotBlank()) Caption("当时的反思  ·  " + a.takeaway)
                }
            }
        }
    }
}

@Composable
fun ConditionLab(variant: Int) {
    val start = Trend.example(variant)
    var last by rememberSaveable { mutableIntStateOf(start.lastYear) }
    var previous by rememberSaveable { mutableIntStateOf(start.previous) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val value = start.copy(lastYear = last, previous = previous)
    val scale = if (variant == 0) 200 else 700
    Panel(bg = Bud, pad = 14, gap = 9) {
        LineItem("动手改一个条件", Icons.Outlined.Tune, if (expanded) "收起小实验" else "保持本月不变，观察同比与环比") {
            expanded = !expanded
        }
        if (expanded) {
            Caption("只改这里的实验值，作答和成绩不变。百分数最多保留两位小数。")
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf("环比" to value.monthly, "同比" to value.yearly).forEach { (title, rate) ->
                    Panel(Modifier.weight(1f), pad = 11, gap = 5) {
                        Body(title, 13, Sub)
                        Head(rate, 19, color = if (title == "同比") Ochre else Pine)
                    }
                }
            }
            Label("今年本月固定为 ${value.current}", 15)
            Label("去年同月  $last", 15, Ochre)
            Slider(
                last.toFloat(),
                { last = it.roundToInt() },
                valueRange = 0f..scale.toFloat(),
                modifier = Modifier.semantics { contentDescription = "去年同月" },
                colors = SliderDefaults.colors(thumbColor = Ochre, activeTrackColor = Ochre),
            )
            Label("今年上月  $previous", 15, Pine)
            Slider(
                previous.toFloat(),
                { previous = it.roundToInt() },
                valueRange = 0f..scale.toFloat(),
                modifier = Modifier.semantics { contentDescription = "今年上月" },
            )
            Body(
                when {
                    last == 0 || previous == 0 -> "分母为 0 时，不能直接算对应的增长率。"
                    last == previous -> "两个基数相同，结果碰巧相等。试试只改去年同月。"
                    else -> "环比用今年上月 $previous 作分母，同比用去年同月 $last 作分母。"
                },
                14,
            )
            Row {
                if (variant == 0)
                    Link("去年改为 100") {
                        last = 100
                        previous = start.previous
                    }
                Link("恢复题设") {
                    last = start.lastYear
                    previous = start.previous
                }
            }
        }
    }
}
