package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*

private class Collaboration(
    val room: RoomWork,
    val b: StudioRoom,
    val w: DisciplineWorkshop,
    val row: Int,
    val read: (Int) -> Unit,
) {
    val user
        get() = room.w.user

    val busy
        get() = room.w.busy

    fun name(id: String): String {
        if (id == user) return "我"
        return displayName(b.members.firstOrNull { it.user == id }?.alias ?: "组员", id)
    }

    fun send(action: String, vararg args: Pair<String, Any>, done: () -> Unit = {}) {
        room.mutate(action, "topic" to w.topic, *args, done = done)
    }

    fun offer(id: String) = w.people.first { it.id == id }

    fun title(option: DisciplinePair) =
        offer(option.left).concept + " × " + offer(option.right).concept
}

private const val tagsHelp = "最多 8 项，用顿号分开，每项不超过 24 字。"
private const val scopeInfo = "仅本房间现在及后续有批注权限的成员可看自述和方向。请勿填写学号、联系方式或受限内容。"
private val separator = Regex("[，,；;、]")

private fun splitLabels(s: String) =
    s.split(separator).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

private fun validLabels(s: String) =
    s.length <= 220 &&
        splitLabels(s).let { values -> values.size in 1..8 && values.all { it.length <= 24 } }

@Composable
private fun TeamTopic(d: Collaboration, close: () -> Unit) {
    val current = d.w.topic.isNotBlank()
    var question by remember { mutableStateOf(d.w.question) }
    var needs by remember { mutableStateOf(d.w.needs.joinToString("、")) }
    var confirm by remember { mutableStateOf(false) }
    fun save() {
        d.send(
            "frameProblem",
            "question" to question,
            "needs" to needs,
            "accept" to true,
            done = close,
        )
    }
    Panel {
        Head(if (current) "重新定题" else "先约定共同问题", 18)
        Field(question, { question = it }, "共同问题", "调整路标后，能更快找到入口吗？", max = 160)
        Field(needs, { needs = it }, "需要的能力", "现场计时、访谈、绘图", max = 220)
        Body(tagsHelp, 14, Sub)
        if (current) Body("换问题或改要求会清空这轮自述和已存方向，原批注和已发布分工保留。请先和组员商量。", 14, Sub)
        Action(
            if (current) "确认更换问题" else "发布共同问题",
            enabled = !d.busy && question.isNotBlank() && validLabels(needs),
        ) {
            if (current) confirm = true else save()
        }
        if (current) Link("保留原问题", onClick = close)
    }
    if (confirm)
        Confirm("重新定题？", "重设后每人都要重新授权，原来的方向会移除。", "重设并清空方向", true, { confirm = false }) { save() }
}

@Composable
private fun TeamSource(d: Collaboration, p: DisciplineOffer) {
    val note = d.b.notes.first { it.id == p.note }
    var include by remember(p.id) { mutableStateOf(false) }
    Panel(bg = Celery) {
        Body(d.name(p.user) + " · " + p.major, 14, Sub)
        Head(p.concept, 17)
        Body(p.meaning)
        Body("边界　" + p.boundary, 14, Ink)
        Body("自选能力　" + p.skills.joinToString("、"), 14, Pine)
        Link((if (include) "收起依据" else "查看依据") + " · 第 " + note.row + " 段") { include = !include }
        if (include) {
            Body(d.b.source, 14, Sub)
            Body(d.b.lines[note.row - 1])
            Body("本人的批注　" + note.text, 15, Ink)
            Link("核对第 " + note.row + " 段") { d.read(note.row) }
        }
    }
}

@Composable
private fun TeamOffer(d: Collaboration, me: DisciplineOffer?, close: () -> Unit) {
    val mine = d.b.notes.filter { it.user == d.user && !it.alumni }
    if (mine.isEmpty()) {
        Panel {
            Head("先留下一条自己的观察", 17)
            Body("选房间原文中的一段，写出你核过的材料、作品结果或疑问。提交后回来，自己选择哪一条用于比较。")
            Body("原批注对全室可见。个人资料库和文件不会自动加入。", 14, Sub)
            LightAction("去对读写批注") { d.read(d.row) }
        }
        return
    }
    var note by remember { mutableStateOf(me?.note.orEmpty()) }
    var major by remember { mutableStateOf(me?.major.orEmpty()) }
    var skills by remember { mutableStateOf(me?.skills?.joinToString("、").orEmpty()) }
    var concept by remember { mutableStateOf(me?.concept.orEmpty()) }
    var meaning by remember { mutableStateOf(me?.meaning.orEmpty()) }
    var boundary by remember { mutableStateOf(me?.boundary.orEmpty()) }
    var preview by remember { mutableStateOf(false) }
    var expand by remember { mutableStateOf(false) }
    val item = mine.find { it.id == note }
    val valid =
        validLabels(skills) && listOf(major, concept, meaning, boundary).all { it.isNotBlank() }
    if (preview && valid && item != null) {
        Panel {
            Head("本次授权给谁看", 18)
            Body(scopeInfo, 14, Sub)
            Head(major + " · " + splitLabels(skills).joinToString("、"), 16)
            Body("第 " + item.row + " 段 · 我的批注「" + item.text + "」")
            Body("$concept · $meaning")
            Body("失效条件　" + boundary)
            Body(
                "撤回后移除关联方向。原批注仍按房间约定保存，其他人另存的副本无法收回。" + if (me != null) "替换也会移除引用旧版的方向。" else "",
                14,
                Sub,
            )
            Action("确认授权本轮使用", enabled = !d.busy) {
                d.send(
                    "offerSkill",
                    "note" to note,
                    "major" to major,
                    "skills" to skills,
                    "concept" to concept,
                    "meaning" to meaning,
                    "boundary" to boundary,
                    "accept" to true,
                    done = close,
                )
            }
            Link("返回修改") { preview = false }
        }
        return
    }
    Panel {
        Head(if (me == null) "从我的批注选一条" else "调整我的能力与材料", 18)
        Box {
            LightAction("选择我的材料") { expand = true }
            DropdownMenu(expanded = expand, onDismissRequest = { expand = false }) {
                mine.forEachIndexed { i, n ->
                    DropdownMenuItem(
                        text = {
                            Text("材料 " + (i + 1) + " · 第 " + n.row + " 段 · " + n.text.take(42))
                        },
                        onClick = {
                            note = n.id
                            expand = false
                        },
                    )
                }
            }
        }
        if (item != null) {
            Body("第 " + item.row + " 段 · " + d.b.source, 14, Sub)
            Body(d.b.lines[item.row - 1])
            Body("我的批注　" + item.text, 15, Ink)
        }
        Field(major, { major = it }, "专业或学习方向", max = 36)
        Field(skills, { skills = it }, "我能做什么", max = 220)
        Body(tagsHelp, 14, Sub)
        d.w.needs.chunked(2).forEach { items ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEach { tag ->
                    val list = splitLabels(skills)
                    Choose(tag, tag in list, Modifier.weight(1f)) {
                        val changed =
                            (if (tag in list) list - tag else list + tag).joinToString("、")
                        if (changed.isEmpty() || validLabels(changed)) skills = changed
                    }
                }
            }
        }
        Body("点选你能做的，也可自填。按标签匹配，不从专业推断能力。", 14, Sub)
        Field(concept, { concept = it }, "本领域的概念", "例如，到达率", max = 48)
        Field(meaning, { meaning = it }, "材料如何体现它", "每分钟从东门进入的人数", max = 180)
        Field(boundary, { boundary = it }, "何时不再适用", "临时开放了第二个入口", max = 160)
        Action("预览我的授权", enabled = valid && item != null && !d.busy) { preview = true }
        if (me != null) Link("取消修改", onClick = close)
    }
}

@Composable
private fun TeamMaterials(d: Collaboration, me: DisciplineOffer?) {
    var edit by remember { mutableStateOf(false) }
    var drop by remember { mutableIntStateOf(0) }
    if (me == null || edit) {
        TeamOffer(d, me) { edit = false }
        return
    }
    val note = d.b.notes.first { it.id == me.note }
    Section("已授权本轮使用")
    TeamSource(d, me)
    Body(scopeInfo, 14, Sub)
    LightAction("修改能力与材料") { edit = true }
    Link("撤回我的授权") { drop = 1 }
    if (!note.merged) Link("撤回并删除原批注") { drop = 2 }
    Body(
        (if (note.merged) "这条批注已按本人约定署名并入，保留到房间关闭或到期。" else "原批注独立于本轮授权。") + "无法收回他人已经另存的副本。",
        14,
        Sub,
    )
    if (drop != 0) {
        val remove = drop == 2
        Confirm(
            "撤回我的授权？",
            if (remove) "同时删除未并入的原批注，涉及它的方向也会移除。" else "撤回后会移除我的自述和相关方向，保留原批注和已发布任务。",
            "确认撤回授权",
            true,
            { drop = 0 },
        ) {
            if (remove) d.send("retract", "id" to note.id)
            else d.send("withdrawSkill", "id" to me.id)
        }
    }
}

private fun DisciplinePair.matches(p: DisciplinePath) = left == p.left && right == p.right

@Composable
private fun TeamDirection(d: Collaboration, option: DisciplinePair) {
    val left = d.offer(option.left)
    val right = d.offer(option.right)
    var style by remember { mutableStateOf("compare") }
    var bridge by remember { mutableStateOf("") }
    var boundary by remember { mutableStateOf("") }
    val paths = d.w.paths.filter { option.matches(it) }
    val mine = paths.any { it.user == d.user && it.style == style }
    Body(option.reason, 14, Sub)
    TeamSource(d, left)
    TeamSource(d, right)
    Section("试两个方向")
    Choose("对照机制", style == "compare", Modifier.fillMaxWidth()) { style = "compare" }
    Body("同一条件变化时，「" + left.concept + "」与「" + right.concept + "」会一起变化吗？")
    Choose("相互检验", style == "check", Modifier.fillMaxWidth()) { style = "check" }
    Body("观察到怎样的「" + right.concept + "」，会让我们重新解释「" + left.concept + "」？")
    Panel(bg = Bud) {
        Head(if (style == "compare") "试着分头记录" else "试着找反例", 16)
        Body(
            if (style == "compare")
                d.name(left.user) +
                    "用「" +
                    left.skills.first() +
                    "」看" +
                    left.concept +
                    "，" +
                    d.name(right.user) +
                    "用「" +
                    right.skills.first() +
                    "」看" +
                    right.concept +
                    "。先核对两份材料的对象、时间和单位是否可比。"
            else
                "先检查「" +
                    right.boundary +
                    "」这个条件。若它成立，第一份材料的「" +
                    left.meaning +
                    "」还能支持原判断吗？请在同一批对象上再核一次。",
            14,
            Ink,
        )
    }
    if (mine) Body("这个方向你已经保存过，可以选另一个，或移除原方向后重写。", 14, Sub)
    else {
        Field(bridge, { bridge = it }, "两条依据怎样联系", max = 180)
        Field(boundary, { boundary = it }, "联系何时失效", max = 160)
        Body("只写这两条依据的联系。双方来源随方向保留，任一变更，旧方向就会移除。", 14, Sub)
        Action(
            "保存这个方向",
            enabled =
                !d.busy && bridge.isNotBlank() && boundary.isNotBlank() && d.w.paths.size < 24,
        ) {
            d.send(
                "linkFields",
                "accept" to true,
                "left" to option.left,
                "right" to option.right,
                "style" to style,
                "bridge" to bridge,
                "limit" to boundary,
            ) {
                bridge = ""
                boundary = ""
            }
        }
    }
    if (d.w.paths.size >= 24) Body("最多 24 个方向，请先一起核对旧方向。", 14, Sub)
    paths.forEach { p ->
        key(p.id) {
            var confirm by remember { mutableStateOf(false) }
            Panel {
                Head(d.name(p.user) + " · " + if (p.style == "compare") "对照机制" else "相互检验", 16)
                Body(p.bridge)
                Body("失效条件　" + p.limit, 14, Sub)
                if (p.user == d.user || d.b.owner) Link("移除方向") { confirm = true }
            }
            if (confirm)
                Confirm("移除此方向？", "两人的原材料不变。", "确认移除", true, { confirm = false }) {
                    d.send("unlinkFields", "id" to p.id)
                }
        }
    }
}

@Composable
private fun TeamLinks(d: Collaboration) {
    val w = d.w
    if (w.options.isEmpty()) {
        Panel {
            Head("需要两位成员先授权", 17)
            Body("每人从本人的房间批注里选一条材料。成员退出、改授权或撤回原批注后，涉及旧材料的方向会移除。")
        }
        return
    }
    // Keep typing against this pair if another member changes the order of suggestions.
    var picked by remember { mutableStateOf(w.options.first().let { it.left + it.right }) }
    var show by remember { mutableStateOf(false) }
    val pair = w.options.find { it.left + it.right == picked } ?: w.options.first()
    LaunchedEffect(pair.left, pair.right) { picked = pair.left + pair.right }
    Section("对照两份材料")
    Body("优先展示不同学习方向、同段批注和能覆盖需求的组合。以下是待验证的问题。", 14, Sub)
    w.options
        .filter { o -> w.paths.any { o.matches(it) } }
        .forEach { o ->
            Link("已存 · " + d.title(o)) { picked = o.left + o.right }
        }
    Box {
        LightAction("选择两份材料 · " + w.options.size + " 组") { show = true }
        DropdownMenu(expanded = show, onDismissRequest = { show = false }) {
            w.options.forEach { o ->
                DropdownMenuItem(
                    text = {
                        Text(
                            d.title(o) +
                                " · " +
                                d.name(d.offer(o.left).user) +
                                " / " +
                                d.name(d.offer(o.right).user),
                        )
                    },
                    onClick = {
                        picked = o.left + o.right
                        show = false
                    },
                )
            }
        }
    }
    Head(d.title(pair), 17)
    key(pair.left, pair.right) { TeamDirection(d, pair) }
}

@Composable
private fun TeamRoles(d: Collaboration) {
    val w = d.w
    val missing = w.roles.filter { it.users.isEmpty() }
    val count = w.roles.count { it.task.isBlank() }
    var confirm by remember { mutableStateOf(false) }
    Section(if (missing.isEmpty()) "每项都有人自报会做" else "缺 " + missing.size + " 项能力")
    if (missing.isNotEmpty()) Body(missing.joinToString("、") { it.skill } + " · 先找同伴或补练，别根据专业指定人选。")
    Body("只按自选标签匹配，能否胜任由成员判断。认领和释放会同时更新房间的「分工」。", 14, Sub)
    if (count > 0) {
        if (d.b.owner) {
            LightAction(
                "发布待认领分工",
                enabled = !d.busy && w.paths.isNotEmpty() && d.b.tasks.size + count <= 64,
            ) {
                confirm = true
            }
            if (w.paths.isEmpty()) Body("先在「找联系」保存一个有依据的方向。", 14, Sub)
            if (d.b.tasks.size + count > 64) Body("房间剩余任务名额不足，最多 64 项。", 14, Sub)
        } else Body("待发起人发布分工后，即可认领。", 14, Sub)
    }
    if (confirm)
        Confirm(
            "发布待认领分工？",
            "将未发布的能力名称作为房间任务。全室可见，不带个人自述，换问题或撤回授权后任务仍保留，新题的同名任务也需重新认领。",
            "确认发布分工",
            close = { confirm = false },
        ) {
            d.send("openRoles", "accept" to true)
        }
    w.roles.forEach { r ->
        val task = d.b.tasks.find { it.id == r.task }
        Panel {
            Head(r.skill, 17)
            Body(
                if (r.users.isEmpty()) "暂无成员自选此能力"
                else "自选此能力　" + r.users.joinToString("、") { d.name(it) },
            )
            r.users.forEach { user ->
                val p = w.people.first { it.user == user }
                key(p.id) {
                    var show by remember { mutableStateOf(false) }
                    Link((if (show) "收起" else "核对") + d.name(user) + "的依据 · " + p.concept) {
                        show = !show
                    }
                    if (show) TeamSource(d, p)
                }
            }
            if (task != null) {
                Body(
                    if (task.user.isBlank() && !task.done) "待认领"
                    else
                        (if (task.done) "已完成 · " else "已认领 · ") +
                            if (task.user.isNotBlank()) d.name(task.user) else task.alias,
                    14,
                    Sub,
                )
                if (!task.done) {
                    if (task.user.isBlank())
                        Link("认领" + r.skill) { d.send("claim", "id" to task.id) }
                    else {
                        if (task.user == d.user || d.b.owner)
                            Link("释放" + r.skill) { d.send("release", "id" to task.id) }
                        if (task.user == d.user)
                            Link("完成" + r.skill) { d.send("finish", "id" to task.id) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DisciplineDesk(room: RoomWork, b: StudioRoom, row: Int, read: (Int) -> Unit) {
    val w = b.workshop ?: return
    if (!b.writing || b.discussionOnly) return
    val d = Collaboration(room, b, w, row, read)
    key(b.id, w.topic, d.user) {
        var editing by remember { mutableStateOf(false) }
        var stage by remember { mutableIntStateOf(0) }
        if (w.topic.isEmpty() || editing && b.owner) {
            if (b.owner) TeamTopic(d) { editing = false }
            else
                Panel {
                    Head("等发起人确定共同问题", 17)
                    Body("先在「对读」留一条自己的观察。定题后，选择能力和愿意用于比较的材料。")
                }
        } else {
            Panel(bg = Bud) {
                Body("共同问题 · " + w.people.size + " 人授权 · " + w.paths.size + " 个已存方向", 14, Sub)
                Head(w.question, 18)
                Body("需要　" + w.needs.joinToString("、"), 14, Ink)
                if (b.owner) Link("修改问题与要求") { editing = true }
            }
            StudioTabs(listOf("我的材料", "找联系", "谁来做"), stage) { stage = it }
            when (stage) {
                0 -> {
                    val me = w.people.find { it.user == d.user }
                    key(me?.id) { TeamMaterials(d, me) }
                }
                1 -> TeamLinks(d)
                2 -> TeamRoles(d)
            }
        }
    }
}
