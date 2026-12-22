package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
internal fun DegreeChooser(d: DegreeProfile, update: (DegreeProfile) -> Unit) {
    var target by remember(d.id) { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choose("查院校目录", target == "school", Modifier.weight(1f)) {
            target = if (target == "school") "" else "school"
        }
        Choose("查专业目录", target == "major", Modifier.weight(1f)) {
            target = if (target == "major") "" else "major"
        }
    }
    val ctx = LocalContext.current.applicationContext
    var resources by remember(ctx) { mutableStateOf<kotlin.Result<DegreeDirectory>?>(null) }
    if (target.isEmpty()) return
    // Read the packaged index once per editor. The worker never touches snapshot state.
    LaunchedEffect(ctx) {
        if (resources != null) return@LaunchedEffect
        val result =
            withContext(Dispatchers.IO) {
                runCatching {
                    ctx.assets.open("degree-directory.json").bufferedReader().use {
                        codec.decodeFromString<DegreeDirectory>(it.readText())
                    }
                }
            }
        withContext(Dispatchers.Main.immediate) { resources = result }
    }
    Row(Modifier.fillMaxWidth()) {
        Head(if (target == "school") "核对院校" else "核对专业与层次", 18, Modifier.weight(1f))
        Link("收起目录") { target = "" }
    }
    val index = resources?.getOrNull()
    when {
        resources == null -> Caption("正在打开目录…")
        index == null -> Notice("无法加载本机目录。请直接使用上方表单填写。")
        else ->
            key(target, d.school, d.major, d.alias) {
                DirectorySearch(index, d, target) { next ->
                    update(next)
                    target = ""
                }
            }
    }
}

@Composable
private fun DirectorySearch(
    index: DegreeDirectory,
    d: DegreeProfile,
    kind: String,
    apply: (DegreeProfile) -> Unit,
) {
    val school = kind == "school"
    val uri = LocalUriHandler.current
    var problem by remember { mutableStateOf(false) }
    var query by remember {
        mutableStateOf(if (school) d.school.ifBlank { d.alias } else d.major.substringBefore('（'))
    }
    var level by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var start by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf("") }
    var retain by remember { mutableStateOf(false) }
    val groups = remember(index, kind) { index.groups.filter { it.kind == kind } }
    val levels = remember(groups) { groups.flatMap { g -> g.rows.map { it[2] } }.distinct() }
    val published = remember(groups) { groups.sumOf { it.rows.size } }
    val matches =
        key(kind, query, level) {
            val term = query
            val tier = level
            produceState<List<DegreeCandidate>?>(null) {
                    val result = withContext(Dispatchers.Default) { index.lookup(kind, term, tier) }
                    withContext(Dispatchers.Main.immediate) { value = result }
                }
                .value
        }
    fun reset() {
        start = 0
        selected = ""
        retain = false
    }
    fun source(link: String) {
        problem = runCatching { uri.openUri(link) }.isFailure
    }
    Caption(
        "按教育部公开目录在本机查询。" +
            (if (school) "名单未含港澳台。" else "只核对名称和层次，无法据此推断某校开设该专业。") +
            "没有匹配项也可以直接手填。",
    )
    Field(
        query,
        {
            query = it
            reset()
        },
        if (school) "搜索校名或学校标识码" else "搜索专业名或专业代码",
        max = 120,
    )
    LightAction("筛选层次 · " + level.ifBlank { "全部层次" }) { options = !options }
    if (options) {
        (listOf("") + levels).forEach { tier ->
            Choose(tier.ifBlank { "全部层次" }, level == tier, Modifier.fillMaxWidth()) {
                level = tier
                reset()
                options = false
            }
        }
    }
    if (problem) Notice("无法打开外部来源，请确认浏览器可用且联网。")
    if (matches == null) Caption("正在检索…")
    else {
        Caption("${matches.size} 个候选 · 共收录 $published 条")
        if (matches.isEmpty()) Body("请改查正式名称、完整代码或名称中的关键字。异名和方向请自己核对。")
        matches.subList(start, minOf(start + 6, matches.size)).forEach { item ->
            key(item.code) {
                val active = selected == item.code
                Choose("核对 ${item.name} ${item.code}", active, Modifier.fillMaxWidth()) {
                    selected = if (active) "" else item.code
                    retain = false
                }
                Caption(
                    item.level +
                        " · " +
                        item.reason +
                        " · " +
                        item.source.edition +
                        if (item.legacy.isEmpty()) "" else " · 原代码 ${item.legacy}",
                )
                if (item.relation.isNotBlank()) Caption(item.relation)
                if (active) {
                    val former = (if (school) d.school else d.major).trim()
                    val aliases =
                        listOf(d.alias.trim(), former)
                            .distinct()
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                    val previous = if (school) aliases else former
                    val mayKeep = former != item.title && previous.isNotBlank()
                    val keep = retain && mayKeep
                    val value = item.title + if (!school && keep) " · $former" else ""
                    val valid = value.length <= 120 && (!keep || !school || aliases.length <= 120)
                    Label("准备填写 · $value")
                    Link("核对《${item.source.name}》 · ${item.source.edition} ↗") {
                        source(item.source.link)
                    }
                    val prior = item.source.prior
                    if (item.relation.isNotBlank() && prior != null) {
                        Caption("原专业可能对应多个现行类别，不能据此互认学分。")
                        Link("核对《${prior.name}》 · ${prior.edition} ↗") { source(prior.link) }
                    }
                    if (mayKeep) {
                        Caption("现有内容　$previous")
                        if (school && d.alias.isNotBlank()) Caption("换校会清空原别称。请仅在确认同校时保留。")
                        Toggle(if (school) "我确认是同一学校，保留原名为别称" else "我确认属于此专业，保留原方向", keep) {
                            retain = it
                        }
                    }
                    if (!valid) Caption("合并后超过 120 字，请先缩短原内容。")
                    Action(if (school) "确认使用这个校名" else "确认使用这个专业", enabled = valid) {
                        apply(
                            if (school)
                                d.copy(
                                    school = value,
                                    alias =
                                        when {
                                            former == value -> d.alias
                                            keep -> aliases
                                            else -> ""
                                        },
                                )
                            else d.copy(major = value),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (start > 0)
                Link("上一页") {
                    start -= 6
                    selected = ""
                    retain = false
                }
            if (start + 6 < matches.size)
                Link("下一页") {
                    start += 6
                    selected = ""
                    retain = false
                }
        }
    }
    Link(if (expanded) "收起范围与时间" else "范围与时间") { expanded = !expanded }
    if (expanded) {
        groups.forEach { group ->
            Link("${group.name} · ${group.edition} · ${group.rows.size} 条 ↗") { source(group.link) }
        }
        Caption("目录快照仅供检索。简称按字序提出候选，不直接合并。不同年份的更名、招生、班级和学分均需本人另核。")
    }
    HorizontalDivider()
}
