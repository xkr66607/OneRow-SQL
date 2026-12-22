package cn.shiwen.study

import android.graphics.Paint
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.shiwen.core.*
import kotlin.math.*

private val projectionQuestion =
    Regex(
        """^([^。]{1,30})。无悬空的单位方块，柱高从后到前为 ([0-3]{4}/[0-3]{4}/[0-3]{4})，每排四列从左向右。(主视|左视|俯视)图""",
    )
private val planes = listOf("主视", "左视", "俯视")

private fun order(view: String) =
    when (view) {
        "主视" -> "左 → 右"
        "左视" -> "后 → 前"
        else -> "后 ↓ 前"
    }

internal data class BlockObject(
    val name: String,
    val code: String,
    val target: String,
) {
    val heights = code.split('/').map { row -> row.map { it.digitToInt() } }

    fun project(view: String): String =
        when (view) {
            "主视" -> (0..3).joinToString("") { x -> heights.maxOf { it[x] }.toString() }
            "左视" -> heights.joinToString("") { it.max().toString() }
            else ->
                heights.joinToString("/") { row ->
                    row.joinToString("") { if (it > 0) "1" else "0" }
                }
        }

    fun valid(q: CourseQuestion): Boolean {
        val options = q.options ?: return false
        val expected = q.correct ?: return false
        val pattern =
            Regex(
                when (target) {
                    "主视" -> "[0-3]{4}"
                    "左视" -> "[0-3]{3}"
                    else -> "[01]{4}/[01]{4}/[01]{4}"
                },
            )
        return options.size == 4 &&
            options.distinct().size == 4 &&
            options.all { it.matches(pattern) } &&
            options.getOrNull(expected) == project(target)
    }

    val lines
        get() =
            when (target) {
                "主视" -> 4
                "左视" -> 3
                else -> 12
            }

    fun highlight(x: Int, y: Int, k: Int) =
        when (target) {
            "主视" -> x == k
            "左视" -> y == k
            else -> 4 * y + x == k
        }

    fun hint(k: Int): String {
        val path =
            when (target) {
                "主视" -> heights.map { it[k] }
                "左视" -> heights[k]
                else -> {
                    val h = heights[k / 4][k % 4]
                    return "第 ${k/4+1} 排第 ${k%4+1} 列，柱高 $h，俯视" + if (h > 0) "有方块" else "留空"
                }
            }
        val label = if (target == "主视") "列" else "排"
        return "第 ${k+1} $label，沿线柱高 " + path.joinToString("、") + "，投影高度 " + path.max()
    }
}

internal fun readBlockObject(question: String): BlockObject? {
    val parts = projectionQuestion.find(question)?.groupValues ?: return null
    return BlockObject(parts[1], parts[2], parts[3])
}

private val GridBack = Color(0xFFF0F6F0)
private val VoxelLine = Color(0xFF194738)
private val FaceDark = Color(0xFF488B76)
private val FaceLight = Color(0xFF85C6A0)
private val FaceTop = Color(0xFFD3F0A0)
private val PlaneEmpty = Color(0xFFE7EFEB)
private val Highlight = Color(0xFFE88C29)

private data class Cube(val x: Int, val y: Int, val z: Int, val depth: Double)

// x grows to the right, y towards the front. Draw far cubes first and omit shared faces.
@Composable
private fun BlockModel(
    d: BlockObject,
    modifier: Modifier,
    turn: Int = 0,
    high: Boolean = false,
    ray: Int = -1,
) {
    val a = Math.toRadians(35.0 + 45 * turn)
    val tilt = Math.toRadians(if (high) 59.0 else 29.0)
    val sinA = sin(a)
    val cosA = cos(a)
    val up = sin(tilt)
    val front = cos(tilt)
    val dx = if (-sinA > 0) 1 else -1
    val dy = if (cosA > 0) 1 else -1
    val cubes =
        remember(d, turn, high) {
            buildList {
                for (y in 0..2) for (x in 0..3) for (z in 0 until d.heights[y][x]) {
                    add(Cube(x, y, z, (-sinA * x + cosA * y) * front + z * up))
                }
            }
                .sortedBy { it.depth }
        }
    Canvas(
        modifier.semantics {
            contentDescription = "方块模型。柱高从后到前 ${d.code}，每排从左往右。"
            stateDescription = "方位 ${turn+1}，" + (if (high) "高视角" else "低视角")
        },
    ) {
        val scale = min(size.width / 320f, size.height / 240f)
        fun pos(x: Double, y: Double, z: Double): Offset {
            val u = x - 2
            val v = y - 1.5
            return Offset(
                size.width / 2 + scale * 36 * (u * cosA + v * sinA).toFloat(),
                size.height / 2 +
                    scale * (-4 + 36 * ((-u * sinA + v * cosA) * up - (z - 1.5) * front)).toFloat(),
            )
        }
        fun at(x: Int, y: Int, z: Int) = pos(x.toDouble(), y.toDouble(), z.toDouble())
        fun face(color: Color, line: Color, pa: Offset, pb: Offset, pc: Offset, pd: Offset) {
            val outline =
                Path().apply {
                    moveTo(pa.x, pa.y)
                    lineTo(pb.x, pb.y)
                    lineTo(pc.x, pc.y)
                    lineTo(pd.x, pd.y)
                    close()
                }
            drawPath(outline, color)
            drawPath(
                outline,
                line,
                style = Stroke(width = max(0.8f, scale), join = StrokeJoin.Round),
            )
        }
        for (y in 0..2) for (x in 0..3) {
            val chosen = d.highlight(x, y, ray)
            face(
                if (chosen) Sand else Color(0xFFDFEBE4),
                if (chosen) Ochre else Color(0xFFADC8B9),
                at(x, y, 0),
                at(x + 1, y, 0),
                at(x + 1, y + 1, 0),
                at(x, y + 1, 0),
            )
        }
        for ((x, y, z) in cubes) {
            val u = x + if (dx > 0) 1 else 0
            val v = y + if (dy > 0) 1 else 0
            val chosen = d.highlight(x, y, ray)
            val line = if (chosen) Ochre else VoxelLine
            if ((d.heights[y].getOrNull(x + dx) ?: 0) <= z) {
                face(
                    if (chosen) Color(0xFFD27028) else FaceDark,
                    line,
                    at(u, y, z),
                    at(u, y + 1, z),
                    at(u, y + 1, z + 1),
                    at(u, y, z + 1),
                )
            }
            if ((d.heights.getOrNull(y + dy)?.get(x) ?: 0) <= z) {
                face(
                    if (chosen) Color(0xFFFFA94B) else FaceLight,
                    line,
                    at(x, v, z),
                    at(x + 1, v, z),
                    at(x + 1, v, z + 1),
                    at(x, v, z + 1),
                )
            }
            if (d.heights[y][x] == z + 1) {
                face(
                    if (chosen) Color(0xFFFFCC72) else FaceTop,
                    line,
                    at(x, y, z + 1),
                    at(x + 1, y, z + 1),
                    at(x + 1, y + 1, z + 1),
                    at(x, y + 1, z + 1),
                )
            }
        }
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 12 * scale
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
        fun tag(s: String, at: Offset) {
            drawCircle(VoxelLine, 11 * scale, center = at)
            drawContext.canvas.nativeCanvas.drawText(s, at.x, at.y + 4 * scale, paint)
        }
        tag(if (dx < 0) "左" else "右", pos(if (dx < 0) -.52 else 4.52, 1.5, 0.0))
        tag(if (dy > 0) "前" else "后", pos(2.0, if (dy > 0) 3.53 else -.53, 0.0))
    }
}

internal fun silhouette(view: String, code: String): List<List<Boolean>> =
    if (view == "俯视") code.split('/').map { row -> row.map { it == '1' } }
    else (3 downTo 1).map { z -> code.map { it.digitToInt() >= z } }

@Composable
private fun Silhouette(view: String, code: String, compare: String? = null) {
    val grid = remember(view, code) { silhouette(view, code) }
    val other = remember(view, compare) { compare?.let { silhouette(view, it) } }
    Canvas(Modifier.width(62.dp).height(48.dp).semantics { contentDescription = "$view 图 $code" }) {
        val cols = grid[0].size
        val step = min(size.width / cols, size.height / 3)
        val margin = step * .08f
        val side = step - 2 * margin
        grid.forEachIndexed { y, row ->
            row.forEachIndexed { x, filled ->
                val different = other != null && other[y][x] != filled
                drawRoundRect(
                    if (different) Highlight else if (filled) Pine else PlaneEmpty,
                    topLeft =
                        Offset(
                            (size.width - step * cols) / 2 + x * step + margin,
                            (size.height - 3 * step) / 2 + y * step + margin,
                        ),
                    size = Size(side, side),
                    cornerRadius = CornerRadius(margin),
                )
            }
        }
    }
}

private fun Workbook.projectionDraft(c: Syllabus, key: String) =
    drafts
        .filter { x ->
            x.form == "projection" &&
                x.course == c.id &&
                x.version == c.version &&
                x.items.singleOrNull()?.key == key
        }
        .maxByOrNull { it.at }

private fun Workbook.projectionRecord(c: Syllabus, key: String) =
    sheets
        .filter { x ->
            x.course == c.id && x.version == c.version && x.results.any { it.key == key }
        }
        .maxByOrNull { it.at }

private data class DrawingItem(val item: CourseItem, val model: BlockObject)

@Composable
fun DrawingStudio(vm: StudyModel, w: Workbook, c: Syllabus, l: CourseLesson) {
    val list =
        remember(c, l) {
            val bank = c.bank()
            l.tasks.mapIndexedNotNull { i, t ->
                val obj = readBlockObject(t.question) ?: return@mapIndexedNotNull null
                DrawingItem(bank.getValue("l:" + l.id + ":" + i), obj)
            }
        }
    if (list.isEmpty()) return
    var open by rememberSaveable(l.id) { mutableStateOf(false) }
    var index by rememberSaveable(l.id) { mutableIntStateOf(0) }
    val pending = list.indexOfFirst { w.projectionDraft(c, it.item.key) != null }
    val unseen = list.indexOfFirst { w.projectionRecord(c, it.item.key) == null }
    val target = if (pending >= 0) pending else maxOf(0, unseen)
    val count = list.count { w.projectionRecord(c, it.item.key) != null }
    Row(
        Modifier.fillMaxWidth()
            .clip(Mini)
            .background(Bud)
            .clickable {
                index = target
                open = true
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BlockModel(list[target].model, Modifier.size(80.dp, 72.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label("三视图实验台", 17, Pine)
            Caption("旋转模型，补一张投影图")
            Caption((if (pending >= 0) "有草稿 · " else "") + "已作答 $count / ${list.size}")
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Pine)
    }
    if (open)
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                Modifier.fillMaxSize()
                    .background(PaperWhite)
                    .safeDrawingPadding()
                    .padding(horizontal = 15.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Label("三视图实验台", 18, Pine, Modifier.weight(1f))
                    Link("回到本节") { open = false }
                }
                CourseChips {
                    list.forEachIndexed { i, it ->
                        val past =
                            when {
                                w.projectionRecord(c, it.item.key) != null -> " ✓"
                                w.projectionDraft(c, it.item.key) != null -> " ·"
                                else -> ""
                            }
                        Choose("${i+1} · ${it.model.target}$past", i == index) { index = i }
                    }
                }
                val current = list.getOrElse(index) { list.first() }
                key(current.item.key) {
                    ProjectionExercise(
                        vm,
                        w,
                        c,
                        current,
                        index == list.lastIndex,
                        {
                            if (index == list.lastIndex) open = false else index++
                        },
                        { id ->
                            open = false
                            vm.go(Place.MARKED, id)
                        },
                    )
                }
            }
        }
}

@Composable
private fun ProjectionExercise(
    vm: StudyModel,
    w: Workbook,
    c: Syllabus,
    case: DrawingItem,
    last: Boolean,
    next: () -> Unit,
    review: (String) -> Unit,
) {
    val d = case.model
    val item = case.item
    val t = item.task
    val k = item.key
    if (!d.valid(t)) {
        Notice("题面和几何复算不一致，已暂停这道题。请回本节反馈勘误。", tone = Sand)
        return
    }
    val draft = w.projectionDraft(c, k)
    val chosen = draft?.items?.first()?.pick ?: -1
    val history = w.projectionRecord(c, k)
    var turn by rememberSaveable(k) { mutableIntStateOf(0) }
    var high by rememberSaveable(k) { mutableStateOf(false) }
    var ray by rememberSaveable(k) { mutableIntStateOf(-1) }
    var revealed by rememberSaveable(k) { mutableStateOf(false) }
    var finished by rememberSaveable(k) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var start by rememberSaveable(k) { mutableLongStateOf(now()) }
    val sent = w.sheets.find { it.id == finished }
    val reply = sent?.results?.singleOrNull { it.key == k }
    val active = reply?.pick ?: chosen
    val helped = draft?.items?.singleOrNull()?.help == true || history != null
    val code = d.project(d.target)
    val answers = t.options.orEmpty()
    val letters = "ABCD"
    fun current(book: Workbook): CourseDraft? {
        val saved = book.projectionDraft(c, k)
        check(saved == draft)
        return saved
    }
    fun store(option: Int, hint: Boolean = false) {
        if (busy || reply != null) return
        busy = true
        failed = false
        vm.job {
            try {
                workbook { book ->
                    val row =
                        current(book)
                            ?: c.beginCourse(listOf(item), "三视图 · " + d.name, "projection")
                                .copy(started = start)
                    val help =
                        hint || row.items.single().help || book.projectionRecord(c, k) != null
                    book.saveDraft(
                        row.copy(at = now(), items = listOf(ChosenItem(k, option, help = help))),
                    )
                }
                if (hint) ray = 0
            } catch (e: Exception) {
                failed = true
                throw e
            } finally {
                busy = false
            }
        }
    }
    fun grade() {
        if (busy || reply != null || draft == null || chosen !in answers.indices) return
        busy = true
        failed = false
        vm.job {
            try {
                workbook { book ->
                    val actual = checkNotNull(current(book))
                    check(d.valid(t))
                    book.handIn(c, actual)
                }
                finished = draft.id
                val attempt = answers[chosen].replace("/", "")
                val correct = code.replace("/", "")
                ray = correct.indices.firstOrNull { attempt[it] != correct[it] } ?: -1
            } catch (e: Exception) {
                failed = true
                throw e
            } finally {
                busy = false
            }
        }
    }
    val scroll = rememberScrollState()
    val still = LocalComfort.current.still
    LaunchedEffect(reply?.key) {
        if (reply != null) {
            withFrameNanos {}
            if (still) scroll.scrollTo(scroll.maxValue) else scroll.animateScrollTo(scroll.maxValue)
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label(d.name + " · 补" + d.target + "图", 18)
        Body(
            "各柱从底向上堆叠，无悬空。转动模型不改变原方位。" + if (d.target == "俯视") "从上方看每格是否有方块。" else "沿视线查看每列的轮廓高度。",
            14,
            Sub,
        )
        Column(
            Modifier.fillMaxWidth().clip(Mini).background(GridBack).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            BlockModel(d, Modifier.fillMaxWidth().height(200.dp), turn, high, ray)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                LightAction("左转", Modifier.weight(1f)) { turn = (turn + 7) % 8 }
                LightAction(if (high) "降低视角" else "抬高视角", Modifier.weight(1.45f)) { high = !high }
                LightAction("右转", Modifier.weight(1f)) { turn = (turn + 1) % 8 }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                planes
                    .filter { it != d.target }
                    .forEach { v ->
                        Row(
                            Modifier.weight(1f).clip(Mini).background(PaperWhite).padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            Silhouette(v, d.project(v))
                            Column {
                                Label(v, 14)
                                Caption(order(v))
                            }
                        }
                    }
            }
        }
        Link(if (revealed) "收起柱高" else "核对原始柱高与方位") { revealed = !revealed }
        if (revealed) {
            Caption("三排从后到前，每排从左到右。数字表示该位置的方块数。")
            d.heights.forEachIndexed { y, row ->
                Label(listOf("后排", "中排", "前排")[y] + "　" + row.joinToString("　"), 15)
            }
            Caption("第一角画法。主视从前看，左视从左看，俯视从上看。这里只核对投影占位，不考轮廓线型。")
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(d.target + " · " + order(d.target), 15, Pine, Modifier.weight(1f))
            Link(if (ray >= 0) "收起投射线" else if (reply != null) "逐格复核" else "沿投射线看 · 记提示") {
                if (!busy)
                    when {
                        ray >= 0 -> ray = -1
                        reply != null -> ray = 0
                        else -> store(chosen, true)
                    }
            }
        }
        if (ray >= 0) {
            Row(
                Modifier.fillMaxWidth().clip(Mini).background(Sand).padding(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconTouch(Icons.Outlined.ChevronLeft, "上一条投射线") {
                    ray = (ray + d.lines - 1) % d.lines
                }
                Body(d.hint(ray), 14, Ochre, Modifier.weight(1f))
                IconTouch(Icons.Outlined.ChevronRight, "下一条投射线") { ray = (ray + 1) % d.lines }
            }
        }
        for (r in 0..1) Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (i in r * 2..r * 2 + 1) {
                val option = answers[i]
                val correct = reply != null && option == code
                val picked = active == i
                val mistaken = reply != null && picked && !correct
                val outline =
                    when {
                        mistaken -> Ochre
                        correct || picked -> Pine
                        else -> Color(0xFFCCDED7)
                    }
                Row(
                    Modifier.weight(1f)
                        .heightIn(min = 76.dp)
                        .clip(Mini)
                        .background(
                            when {
                                mistaken -> Sand
                                correct || picked -> Bud
                                else -> PaperWhite
                            },
                        )
                        .border(if (correct || picked) 2.dp else 1.dp, outline, Mini)
                        .semantics {
                            contentDescription = "选项 ${letters[i]} $option"
                            selected = picked
                        }
                        .clickable(enabled = !busy && reply == null, role = Role.Button) {
                            store(i)
                        }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(letters[i].toString(), 16, Pine)
                    Silhouette(d.target, option, if (mistaken) code else null)
                    Label(if (correct) "✓" else if (mistaken) "×" else "　", 16, outline)
                }
            }
        }
        if (failed) Notice("未能写入。请重新打开本节核对草稿。", tone = Sand)
        if (reply != null) {
            Panel(bg = Bud, pad = 12) {
                Label(
                    (if (reply.status == "yes") "与模型投影一致" else "橙色格与模型不符") +
                        " · 正确图 " +
                        letters[answers.indexOf(code)],
                    16,
                    Pine,
                )
                Body((if (reply.status == "no") reply.why + " " else "") + reply.explain)
                Caption(if (reply.help) "已记录为看过提示或重做" else "首次作答 · 未看投射线提示")
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Link("重做此题") {
                        finished = ""
                        ray = -1
                        start = now()
                    }
                    LightAction(if (last) "回到本节讲义" else "下一幅") { next() }
                }
            }
        } else {
            Caption(
                if (busy) "保存中…"
                else
                    (if (draft != null) "草稿已保存 · " else "") +
                        (if (helped) "会保留提示或重做记录" else "旋转查看不计提示"),
            )
            Action(
                "核对这张投影图",
                Modifier.fillMaxWidth(),
                enabled = !busy && chosen in answers.indices,
            ) {
                grade()
            }
        }
        (sent ?: history)?.let { sheet -> Link("查看这道题的答卷") { review(sheet.id) } }
    }
}
