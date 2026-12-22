package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*

// Wrapping short choices keeps the page as their only scroll parent, including at large font sizes.
@Composable
internal fun PracticeChoices(labels: List<String>, selected: Int, pick: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEachIndexed { i, label -> Choose(label, i == selected) { pick(i) } }
    }
}

private fun Growth.priorPractice(id: String) = works.firstOrNull {
    it.ref?.id == id && it.ref?.kind == "项目"
}

@Composable
fun PracticeRecordView(
    vm: StudyModel,
    s: Shelf,
    p: Project,
    r: PracticeWindow,
    blocked: Boolean,
    retain: () -> Unit,
) {
    if (p.archived || p.needsCheck) return
    val previous = s.growth.priorPractice(p.id)
    val pair = p.practicePair()
    val selected =
        p.rounds.getOrNull(pair.first)?.id == r.a && p.rounds.getOrNull(pair.second)?.id == r.b
    val own =
        listOf(r.a, r.b).all { id -> p.rounds.firstOrNull { it.id == id }?.isOwnTake(s) == true }
    if (!own) {
        Caption("仅在这里新录的两版个人练习可存档。课堂录音、外部材料和受限原件不能替代。")
        return
    }
    if (!selected) {
        Caption("这组对照还未保留。先保存版本和回听位置，下次可继续练。")
        LightAction("保留这组对照", enabled = !blocked) { retain() }
        return
    }
    val facts = remember(s, p) { p.practiceFacts(s) }
    if (facts == null) {
        Caption("请用本人两次不同的有效录音，再记录到成长档案。")
        return
    }
    var preview by remember(p.id, p.updated, previous) { mutableStateOf<OriginLink?>(null) }
    Label("我的两版练习")
    Caption(facts.summary())
    when {
        previous?.revoked == true -> Caption("已撤回展示。是否恢复请到成长档案核对。")
        previous != null && !previous.editablePractice() -> Caption("这份练习已另行记入档案，保留你写的内容。请在档案中核对。")
        previous?.ref?.version == p.updated.toString() -> Caption("这组练习已在档案中，按自评保存。")
        else -> {
            if (previous != null) Caption("练习有更新。旧证明需重新核对，同一条记录不会重复计入。")
            LightAction(if (previous == null) "记录这两版到档案" else "重新核对档案记录", enabled = !blocked) {
                val link =
                    Portfolio.sources(s).firstOrNull { it.ref.kind == "项目" && it.ref.id == p.id }
                if (link?.practice == null) vm.notice("请先核对练习使用的全部录音、材料和权限。") else preview = link
            }
        }
    }
    if (previous != null) Link("查看成长档案") { vm.go(Place.PORTFOLIO) }
    preview
        ?.takeIf { it.practice == facts }
        ?.let { link ->
            PracticePreview(vm, link, previous) { preview = null }
        }
}

@Composable
private fun PracticePreview(
    vm: StudyModel,
    link: OriginLink,
    previous: Artifact?,
    close: () -> Unit,
) {
    val f = checkNotNull(link.practice)
    var help by remember { mutableStateOf("") }
    var allowed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val modes = listOf("独立完成", "有提示", "借助 AI", "同伴协作").filterNot { f.aided && it == "独立完成" }
    val entry =
        remember(link, previous, help) {
            if (help.isBlank()) null else link.practiceWork(previous, help)
        }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Head("核对本人练习", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Body(f.summary())
                Caption("只保存本人的练习摘要和本机关联。不会自动带入视频、字幕、录音、项目名和自评原文。对外使用请在档案中另行选择并确认公开范围。")
                if (previous != null) Caption("确认后将使用下方内容更新旧记录，原项目仍保留每一版。")
                if (f.aided) Caption("至少一版借助了提示。请记录实际帮助程度。")
                Label("这两版的参与方式")
                PracticeChoices(modes, modes.indexOf(help)) { i ->
                    help = modes[i]
                    allowed = false
                }
                if (entry != null) {
                    val text = entry.report
                    Body(text.title + " · " + text.term + " · " + text.skill)
                    Caption(text.role + " 参与方式记录本人分工，不能代替能力复测。")
                    Toggle("两版都是我的录音，我有权保留这份练习摘要", allowed) { if (!busy) allowed = it }
                }
            }
        },
        confirmButton = {
            Action(
                if (previous == null) "确认记入个人档案" else "确认更新同一份档案",
                enabled = entry != null && allowed && !busy,
            ) {
                if (entry != null && allowed && !busy) {
                    busy = true
                    vm.job {
                        try {
                            journal { g ->
                                val owner = link.ref.id
                                check(
                                    g.priorPractice(owner) == previous && previous?.revoked != true,
                                )
                                check(
                                    Portfolio.sources(shelf.value).any {
                                        it.ref == link.ref && it.practice == f
                                    },
                                )
                                g.put(entry)
                            }
                            if (this === vm.store) close()
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        },
        dismissButton = { Link("返回练习") { if (!busy) close() } },
    )
}
