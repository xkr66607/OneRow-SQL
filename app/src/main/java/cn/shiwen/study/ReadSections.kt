package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import cn.shiwen.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ReadCurrentSection(vm: StudyModel, b: Volume) {
    val v = b.current.v
    val s = LineSpot(v, b.editions[v].heading(b.current.i).i)
    val done = s in b.readSections
    Link(if (done) "本节已读完 · 撤销" else "我已读完本节") {
        vm.job { volume(b.id) { it.markRead(s, !done) } }
    }
}

@Composable
internal fun InspectPrintedPages(vm: StudyModel, b: Volume, v: Int) {
    val e = b.editions[v]
    val clues by
        produceState<PageClues?>(null, e) {
            value = null
            value = withContext(Dispatchers.Default) { e.pageClues() }
        }
    val pages = clues ?: return
    var take by remember(e) { mutableIntStateOf(5) }
    Section("印刷页码跳号 · " + pages.gaps.size + " 处待核对")
    Body(
        if (pages.labels < 2) "独立的印刷页码不足两处，无法判断是否缺页。" else "只比对页首或页尾明确的印刷页码与文件页序，重新编号也可能跳号。",
        14,
        Sub,
    )
    pages.gaps.take(take).forEach { gap ->
        Body(
            "文件页 " +
                gap.left.file +
                " → " +
                gap.right.file +
                "　印刷页 " +
                gap.left.print +
                " → " +
                gap.right.print +
                "，相差 " +
                gap.shortBy +
                " 页",
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Link("查前一处") { vm.openLine(b, LineSpot(v, gap.left.i), true) }
            Link("查后一处") { vm.openLine(b, LineSpot(v, gap.right.i), true) }
        }
    }
    if (pages.gaps.size > take) Link("更多跳号") { take += 10 }
}

@Composable
internal fun InspectSections(vm: StudyModel, b: Volume, v: Int) {
    val e = b.editions[v]
    var peer by rememberSaveable(v) { mutableIntStateOf(if (v == 0) 1 else 0) }
    val other = b.editions.getOrNull(peer)
    var expanded by rememberSaveable { mutableStateOf(false) }
    var queueTake by remember { mutableIntStateOf(12) }
    var filter by rememberSaveable(v) { mutableIntStateOf(0) }
    var take by remember(v, peer, filter) { mutableIntStateOf(8) }
    val done = remember(b.readSections) { b.readSections.toSet() }
    val selected = remember(b.readingList) { b.readingList.toSet() }
    val next = b.readingList.firstOrNull { it !in done }
    fun select(s: LineSpot, yes: Boolean) {
        vm.job { volume(b.id) { it.pickSection(s, yes) } }
    }
    Panel(bg = Bud) {
        Head("互补章节 · 已选 " + selected.size + " 节", 18)
        Body("按选择顺序读，不移动或删除原件。只有自己点过“我已读完本节”才算已读。", 14, Sub)
        if (next != null) LightAction("继续读所选章节") { vm.openLine(b, next, true) }
        if (selected.isNotEmpty()) Link(if (expanded) "收起清单" else "查看已选章节") { expanded = !expanded }
        if (expanded) {
            b.readingList.take(queueTake).forEachIndexed { n, s ->
                Link(
                    (n + 1).toString() +
                        " · " +
                        (if (s in done) "已读" else "未读") +
                        " · " +
                        b.spot(s),
                ) {
                    vm.openLine(b, s, true)
                }
                Link("移出清单") { select(s, false) }
            }
            if (queueTake < selected.size) Link("再看 12 项") { queueTake += 12 }
        }
        if (selected.size >= 200) Body("已选 200 节，请先移除不需要的章节。", 14, Ochre)
    }
    if (other == null) Body("要对读两份讲义，可用“加入新版”把第二份作为补充版，单独命名。", 14, Sub)
    else {
        Body("正在对照 " + other.meta.label + "。在顶部切换版次可看另一版的独有内容。", 14, Sub)
        if (b.editions.size > 2)
            b.editions.forEachIndexed { n, candidate ->
                if (n != v && n != peer) Link("改与 " + candidate.meta.label + " 对照") { peer = n }
            }
    }
    val content by
        produceState<List<SectionDiff>?>(null, e, other) {
            value = null
            value = withContext(Dispatchers.Default) { e.chapterDifferences(other) }
        }
    val rows = content ?: return
    val untouched = rows.filter { LineSpot(v, it.section.i) !in done }
    val shown =
        when (filter) {
            1 -> untouched
            2 -> rows.filter { it.examples.isNotEmpty() }
            else -> rows
        }
    Section(e.meta.label + " · 未标读完 " + untouched.size + " / " + rows.size + " 节")
    val filters = if (other == null) listOf("全部章节", "只看未读") else listOf("全部章节", "只看未读", "有独有例题候选")
    filters.forEachIndexed { n, f -> Choose(f, n == filter) { filter = n } }
    if (shown.isEmpty()) Body("该范围暂时没有章节。", 14, Sub)
    shown.take(take).forEach { x ->
        val s = LineSpot(v, x.section.i)
        val read = s in done
        val selectedHere = s in selected
        HorizontalDivider(color = Mist)
        Link(x.section.h + " · 第 " + (s.i + 1) + "–" + x.end + " 句") { vm.openLine(b, s, true) }
        Body(
            (if (read) "已读" else "未标读完") +
                if (other != null)
                    " · 共用原句 " + x.same.size + " 处 · 独有例题候选 " + x.examples.size + " 条"
                else "",
            14,
            Sub,
        )
        x.same.firstOrNull()?.let { (here, there) ->
            var reveal by remember(v, peer, s) { mutableStateOf(false) }
            Link(if (reveal) "收起共同表述" else "核对一处共同表述") { reveal = !reveal }
            if (reveal) {
                Body(e.lines[here].t)
                Link("本节位置") { vm.openLine(b, LineSpot(v, here), true) }
                Link("另一份的位置") { vm.openLine(b, LineSpot(peer, there), true) }
            }
        }
        x.examples.firstOrNull()?.let { i ->
            Link(e.lines[i].t) { vm.openLine(b, LineSpot(v, i), true) }
        }
        if (selectedHere || selected.size < 200)
            Link(if (selectedHere) "移出清单" else "加入互补清单") { select(s, !selectedHere) }
        Link(if (read) "改回未读" else "我已读完本节") {
            vm.job { volume(b.id) { it.markRead(s, !read) } }
        }
    }
    if (take < shown.size) Link("再看 12 节") { take += 12 }
    Body("共用原句仅统计去除空白差异后文字相同的较长句子，不代表两份材料观点一致。例题换一种写法也可能被列为候选。", 14, Sub)
}
