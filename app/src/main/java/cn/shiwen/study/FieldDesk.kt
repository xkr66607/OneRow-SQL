package cn.shiwen.study

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlin.math.roundToInt
import kotlinx.coroutines.*

@Composable
private fun RateChart(w: FieldSheet, n: Int, weight: Int) {
    val m = w.measure(n, weight) ?: return
    val all = m.pairs.flatten().maxOrNull()?.coerceAtLeast(0.01) ?: return
    var formula by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Label("甲　" + w.a + "　　乙　" + w.b)
        Caption("每分钟" + w.unit + " · 最多三位小数，比较用原始分数")
        m.pairs.forEachIndexed { i, pair ->
            val title = listOf(w.early, w.late, "按实际时长合并", "统一占比后 · 假设")[i]
            val result = listOf(m.early, m.late, m.result, m.fixed)[i]
            Label(title + "　乙比甲" + result, 16)
            pair.forEachIndexed { j, rate ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Caption(if (j == 0) "甲" else "乙")
                    Box(Modifier.weight(1f).height(12.dp).background(Mist)) {
                        Box(
                            Modifier.fillMaxHeight()
                                .fillMaxWidth((rate / all).toFloat())
                                .background(if (j == 0) Pine else Ochre),
                        )
                    }
                    Label(FieldSheet.show(rate), 15)
                }
            }
            HorizontalDivider(color = Mist)
        }
        Panel(bg = Sand) {
            Label(m.verdict, 16)
            Body(
                w.early +
                    "占甲的 " +
                    FieldSheet.show(m.share[0]) +
                    "%，占乙的 " +
                    FieldSheet.show(m.share[1]) +
                    "%。把总次数除以总分钟数，观察更久的时段有更高的权重。",
                15,
            )
        }
        Link(if (formula) "收起算式" else "核对算式与适用条件") { formula = !formula }
        if (formula) {
            m.totals.forEachIndexed { i, p ->
                Body(
                    (if (i == 0) "甲　" else "乙　") +
                        p.first +
                        " × 60 ÷ " +
                        p.second +
                        " 秒 = " +
                        FieldSheet.show(m.pairs[2][i]) +
                        "。统一占比后是 " +
                        FieldSheet.show(m.pairs[0][i]) +
                        " × " +
                        weight +
                        "% ＋ " +
                        FieldSheet.show(m.pairs[1][i]) +
                        " × " +
                        (100 - weight) +
                        "%。",
                    15,
                )
            }
            Caption("统一占比只回答假设问题。请核对同向计数、时段、天气。客流量本身不能判断效率或证明因果。")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FieldDesk(vm: StudyModel, id: String, stored: FieldSheet) {
    var w by remember(id) { mutableStateOf(stored) }
    var failed by remember(id) { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var sampling by rememberSaveable { mutableStateOf(false) }
    var logs by rememberSaveable { mutableStateOf(false) }
    var preview by rememberSaveable { mutableIntStateOf(-1) }
    var pending by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            val out = pending
            pending = null
            if (uri != null && out != null)
                vm.job {
                    val ok = exportField(context, vm.store, id, out.first, out.second, uri)
                    vm.notice(if (ok) "已导出本次观察" else "找不到原始对照，未写入。")
                }
        }
    fun set(next: FieldSheet) {
        if (failed) return
        w = next
        vm.job {
            if (!failed)
                try {
                    lab(id) { it.copy(field = next) }
                } catch (e: Exception) {
                    failed = true
                    throw e
                }
        }
    }
    val active = w.active()
    val done = active.count { it != null && it.reason.isBlank() }
    val m = w.measure()
    val next = !w.revealed || w.frozen
    if (failed) {
        Body("本次改动未写入，请保留输入并检查可用空间。")
        Link("重试写入") {
            failed = false
            set(w)
        }
    }
    Panel(bg = Night) {
        Caption(if (w.demo) "练习数据 · 不计入本人采集" else "校园实测 · " + done + " / 4 组", color = Lime)
        Head("分时段看和合在一起看，结论一样吗？", 19, color = PaperWhite)
        Body(w.aim + "。在两处、两个时段各计一次。只记总数，不拍人脸。", 15, PaperWhite)
        Link(if (w.demo) "另开我的观察" else "另开一组练习数据", color = Lime) {
            vm.newLab(LabNote(field = if (w.demo) FieldSheet() else FieldSheet.example()))
        }
    }
    if (!w.demo && w.history.isEmpty()) {
        Link(if (settings) "收起采集口径" else "改地点、时段、单位和规则") { settings = !settings }
        if (settings || !w.validPlan) {
            Field(w.a, { set(w.copy(a = it)) }, "甲地点", max = 40)
            Field(w.b, { set(w.copy(b = it)) }, "乙地点", max = 40)
            Field(w.early, { set(w.copy(early = it)) }, "时段一", max = 40)
            Field(w.late, { set(w.copy(late = it)) }, "时段二", max = 40)
            Field(w.unit, { set(w.copy(unit = it)) }, "计数单位", max = 40)
            Field(w.aim, { set(w.copy(aim = it)) }, "记录规则", lines = 2, max = 160)
            if (!w.validPlan) Caption("请填写完整，两个地点和两个时段要能区分。")
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (j in 0..1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in listOf(2 * j, 2 * j + 1)) {
                    val v = active[i]
                    val current = !w.demo && w.cell == i
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (current) Celery else Mist)
                            .clickable(enabled = !w.demo && next && (!w.dirty || current)) {
                                set(w.copy(cell = i))
                                sampling = true
                            }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Caption(w.names[i])
                        Label(
                            when {
                                v == null -> "待记录"
                                v.reason.isNotBlank() -> "需补测"
                                else -> v.events.toString() + w.unit + " / " + v.seconds + " 秒"
                            },
                            15,
                        )
                        if (current) Caption("当前格")
                    }
                }
            }
        }
    }
    if (!w.demo && m != null && !sampling && !w.dirty && next) Link("选择一格补测") { sampling = true }
    if (!w.demo && next && (m == null || sampling || w.dirty)) {
        Panel {
            Label(w.names[w.cell] + if (active[w.cell] != null) " · 补测" else "")
            val value = w.events.toIntOrNull() ?: 0
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconTouch(Icons.Outlined.Remove, "撤回一次计数") {
                    if (value > 0) set(w.copy(events = (value - 1).toString()))
                }
                Box(Modifier.weight(1f)) {
                    Field(
                        w.events,
                        { s -> set(w.copy(events = s.filter { it in '0'..'9' })) },
                        "本次数量",
                        max = 4,
                    )
                }
                IconTouch(Icons.Outlined.Add, "加一次计数") {
                    if (value < 9999) set(w.copy(events = (value + 1).toString()))
                }
            }
            Field(
                w.seconds,
                { s -> set(w.copy(seconds = s.filter { it in '0'..'9' })) },
                "观察秒数",
                "10 至 3600，1 分钟为 60",
                max = 4,
            )
            Field(
                w.condition,
                { set(w.copy(condition = it)) },
                "观察时间与条件",
                "周二 11:50，晴，单向进门",
                max = 160,
            )
            Toggle("本次漏计或口径不一致", w.skip) { set(w.copy(skip = it)) }
            if (w.skip) {
                Field(w.reason, { set(w.copy(reason = it)) }, "需补测的原因", max = 160)
                Caption("失败记录不会当作零。补测前暂停比较。")
            } else Caption("没看见人通过请明确填 0。补测会保留原始记录。")
            Action(if (w.skip) "保留失败记录" else "记下本次观察", enabled = w.validReading && !failed) {
                if (w.validReading) {
                    keyboard?.hide()
                    set(w.record())
                    sampling = false
                }
            }
            if (w.dirty)
                Link("清空本格未提交输入") {
                    set(
                        w.copy(
                            events = "",
                            seconds = "",
                            condition = "",
                            reason = "",
                            skip = false,
                        ),
                    )
                }
        }
    }
    if (w.history.isNotEmpty()) {
        Link(
            "原始记录 " +
                w.history.size +
                " 次 · 失败 " +
                w.history.count { it.reason.isNotBlank() } +
                " 次",
        ) {
            logs = !logs
        }
        if (logs)
            w.history.forEachIndexed { i, v ->
                Label("#" + (i + 1) + " " + w.names[v.cell])
                Caption(formatTime(v.at) + " 录入 · " + v.condition)
                Body(
                    if (v.reason.isNotBlank()) "失败 · " + v.reason + "，不算零"
                    else
                        v.events.toString() +
                            w.unit +
                            " / " +
                            v.seconds +
                            " 秒 · " +
                            if (active[v.cell] === v) "采用" else "已被后测替代",
                )
            }
    }
    when {
        m == null -> Caption("再完成 " + (4 - done) + " 组，就可以作预测。要是临时封路，请记下原因，换天补测。")
        !w.revealed -> {
            Head("先猜一下", 19)
            Body("两段时间合起来，乙地点每分钟" + w.unit + "比甲地点如何？")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldSheet.outcomes.forEach { v ->
                    Choose(v, w.guess == v) { set(w.copy(guess = v)) }
                }
            }
            Action("验证预测", enabled = w.guess.isNotBlank() && !w.dirty && !failed) {
                if (!w.revealed) set(w.checkGuess())
            }
            if (w.dirty) Caption("请先记下或清空未提交的观察。")
        }
        else -> {
            Label("你的预测　乙比甲" + w.guess + " · " + if (m.result == w.guess) "预测相符" else "与结果不同")
            Body(
                "统一时段占比　" +
                    w.early +
                    " " +
                    w.weight +
                    "% / " +
                    w.late +
                    " " +
                    (100 - w.weight) +
                    "%",
            )
            var step by remember(w.history.size) { mutableIntStateOf(w.weight) }
            Slider(
                step.toFloat(),
                { step = it.roundToInt() },
                valueRange = 0f..100f,
                steps = 99,
                onValueChangeFinished = { set(w.copy(weight = step)) },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 25, 50, 75, 100).forEach { v ->
                    Choose(v.toString() + "%", step == v) {
                        step = v
                        set(w.copy(weight = v))
                    }
                }
            }
            RateChart(w, w.history.size, step)
            Field(
                w.why,
                { set(w.copy(why = it)) },
                "我的解释与还需核实的条件",
                "固定了哪项比例？还可能受什么影响？",
                lines = 3,
                max = 600,
            )
            Action(
                if (w.frozen) "已记录本次对照" else "保存对照与解释",
                enabled = w.why.isNotBlank() && !w.frozen && w.snapshots.size < 80 && !failed,
            ) {
                if (!w.frozen) {
                    keyboard?.hide()
                    sampling = false
                    set(w.save())
                }
            }
            if (!w.demo && !w.frozen) Caption("保存本次对照后可补测。调整占比可再留一组解释。")
        }
    }
    w.snapshots.forEachIndexed { i, row ->
        Link("回看第 " + (i + 1) + " 次 · " + row.weight + "%") { preview = i }
    }
    w.snapshots.getOrNull(preview)?.let { old ->
        AlertDialog(
            onDismissRequest = { preview = -1 },
            title = { Head("回看第 " + (preview + 1) + " 次", 19) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RateChart(w, old.n, old.weight)
                    Body(old.explanation)
                    if (preview > 0) Body(w.changes(preview))
                    var showSummary by remember(preview) { mutableStateOf(false) }
                    Link(if (showSummary) "收起匿名计数摘要" else "预览匿名计数摘要") {
                        showSummary = !showSummary
                    }
                    if (showSummary) Body(w.summary(preview))
                    Caption("仅保留编号与统计量，省略地点、日期、原始备注及个人解释。小样本仍需自行核对能否分享。")
                    LightAction("导出匿名计数摘要") {
                        if (pending == null) {
                            pending = preview to w.summary(preview)
                            export.launch("拾问-匿名计数.txt")
                        }
                    }
                    Caption("明文包含截至本轮的计数、地点、条件与失败原因。仅导出允许保留的记录。")
                }
            },
            confirmButton = {
                Link("导出本次 TXT") {
                    if (pending == null) {
                        pending = preview to w.output(preview)
                        export.launch("拾问-双时段观察.txt")
                    }
                }
            },
            dismissButton = { Link("关闭对照") { preview = -1 } },
        )
    }
}

suspend fun exportField(
    ctx: Context,
    store: Store,
    id: String,
    index: Int,
    expected: String,
    uri: Uri,
): Boolean =
    withContext(Dispatchers.IO) {
        if (uri.scheme != "content" || uri.authority == ctx.packageName + ".camera")
            return@withContext false
        val field =
            store.shelf.value.labs.firstOrNull { it.id == id }?.field ?: return@withContext false
        if (
            runCatching { field.output(index) }.getOrNull() != expected &&
                runCatching { field.summary(index) }.getOrNull() != expected
        )
            return@withContext false
        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
            it.write(expected.toByteArray())
        }
        true
    }
