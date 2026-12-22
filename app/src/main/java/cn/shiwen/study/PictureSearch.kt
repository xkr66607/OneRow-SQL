package cn.shiwen.study

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import kotlinx.coroutines.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RelatedCourses(vm: StudyModel, s: Shelf, e: Entry) {
    if (!Recall.visible(e)) return
    var open by remember(e.id) { mutableStateOf(false) }
    var name by remember(e.id) { mutableStateOf("") }
    val known = e.courseNames.map { Recall.key(it) }
    Link(
        if (open) "收起课程关联"
        else if (e.courseLinks.isEmpty()) "关联其它课程" else "也关联到 " + e.courseLinks.joinToString("、"),
    ) {
        open = !open
    }
    if (open) {
        Caption(
            "主课程为「" +
                e.course +
                "」。只增加查找入口，原件和考试范围不变。" +
                if (e.permit != null) "改动后请重新授权笔记。" else "",
        )
        e.courseLinks.forEach { l -> Link("移除关联 " + l) { vm.edit(e) { it.linkCourse(l, true) } } }
        if (e.courseLinks.size < 12) {
            Field(name, { name = it }, "关联课程名称", "输入或选另一门课", max = 48)
            val choices =
                remember(s.items, known, name) {
                    s.items
                        .asSequence()
                        .filter { Recall.visible(it) }
                        .flatMap { it.courseNames }
                        .distinct()
                        .filter {
                            Recall.key(it) !in known && Recall.key(it).contains(Recall.key(name))
                        }
                        .take(4)
                        .toList()
                }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in choices) Choose(c, name == c) { name = c }
            }
            if (name.isNotBlank() && Recall.key(name) in known) Caption("已经在这门课中了。")
            Action("添加关联", enabled = Recall.key(name).isNotEmpty() && Recall.key(name) !in known) {
                val n = name
                vm.job {
                    edit(e.id) { it.linkCourse(n) }
                    name = ""
                }
            }
        }
    }
}

private fun samplePicture(bytes: ByteArray): List<ShadeMatch> {
    val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt)
    require(opt.outWidth in 1..65536 && opt.outHeight in 1..65536)
    opt.inJustDecodeBounds = false
    opt.inSampleSize = 1
    while (maxOf(opt.outWidth, opt.outHeight) / opt.inSampleSize > 256) opt.inSampleSize *= 2
    val b = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt))
    val side = PictureFinder.SIDE
    val pixels = IntArray(side * side)
    try {
        val scaled = Bitmap.createScaledBitmap(b, side, side, true)
        try {
            scaled.getPixels(pixels, 0, side, 0, 0, side, side)
        } finally {
            if (scaled !== b) scaled.recycle()
        }
    } finally {
        b.recycle()
    }
    return PictureFinder.measure(pixels)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PictureSearch(vm: StudyModel, s: Shelf, dates: RecallFilter) {
    var open by remember { mutableStateOf(false) }
    var tone by remember { mutableIntStateOf(0) }
    var ground by remember { mutableStateOf(false) }
    var limit by remember { mutableIntStateOf(8) }
    if (!open) {
        Link("凭颜色找图") {
            open = true
            limit = 8
        }
        return
    }
    val items = remember(s.items, dates) { s.items.filter { it.pictureIn(dates) } }
    val rows = remember(items) { mutableStateMapOf<String, List<ShadeMatch>?>() }
    LaunchedEffect(items) {
        for (e in items) {
            ensureActive()
            rows[e.id] =
                try {
                    withContext(Dispatchers.IO) { samplePicture(vm.store.db.read(e.anchor.image)) }
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Exception) {
                    null
                }
        }
    }
    val done = rows.size == items.size
    Section("凭颜色找图", if (done) "收起" else "停止查找") { open = false }
    Caption("只在本机按上方课程和日期查普通图片。无需关键词，保密、草稿和练习不查。按缩略图估计，颜色少于约 8% 不显示。")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PictureFinder.colors.forEachIndexed { i, (name, hex) ->
            val selectedNow = tone == i
            Row(
                Modifier.heightIn(min = 48.dp)
                    .background(if (selectedNow) Bud else PaperWhite, CircleShape)
                    .border(1.dp, if (selectedNow) Pine else Mist, CircleShape)
                    .semantics { selected = selectedNow }
                    .clickable(role = Role.Button) {
                        tone = i
                        limit = 8
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(16.dp)
                        .background(Color(hex), CircleShape)
                        .border(1.dp, Sub.copy(alpha = .25f), CircleShape),
                )
                Label(name, 14, if (selectedNow) Pine else Sub)
            }
        }
    }
    val label = PictureFinder.colors[tone].first
    Toggle("只找可能是" + label + "背景的图", ground) {
        ground = it
        limit = 8
    }
    val hits =
        items
            .mapNotNull { e ->
                rows[e.id]
                    ?.get(tone)
                    ?.takeIf { it.area >= 8 && (!ground || it.ground) }
                    ?.let { e to it }
            }
            .sortedWith(
                compareByDescending<Pair<Entry, ShadeMatch>> { it.second.score }
                    .thenByDescending { it.first.created },
            )
    val failed = rows.values.count { it == null }
    Caption(
        when {
            !done -> "已查 " + rows.size + " / " + items.size
            dates.category !in listOf("", "图片") -> "请先把资料类型切换为图片或全部。"
            dates.from >= dates.until -> "日期没有交集。"
            items.isEmpty() -> "当前范围没有可查的图片。"
            else ->
                hits.size.toString() +
                    " 张符合 · 已查 " +
                    items.size +
                    " 张" +
                    if (failed > 0) "，其中 " + failed + " 张无法读取原图" else ""
        },
    )
    hits.take(limit).forEach { (e, v) ->
        LineItem(
            e.question,
            Icons.Outlined.Image,
            e.course + " · " + recallDate(e.created) + " · v" + e.version,
        ) {
            vm.item(e.id)
        }
        Caption(
            label + "约 " + v.area + "% · 边缘约 " + v.border + "%" + if (v.ground) " · 可能为背景" else "",
        )
    }
    if (hits.size > limit) Link("再看 8 张") { limit += 8 }
    HorizontalDivider(color = Mist)
}
