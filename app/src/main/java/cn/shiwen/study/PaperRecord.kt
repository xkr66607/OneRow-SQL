package cn.shiwen.study

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*

@Composable
internal fun PaperRecord(w: WritingDesk, item: PaperSource) {
    val vm = w.vm
    val ref = item.link.ref
    val known = w.shelf.growth.works.find { it.ref == ref }
    if (known != null) {
        Link(if (known.revoked) "已撤回此条贡献" else "查看已记贡献") { vm.go(Place.PORTFOLIO) }
        return
    }
    var open by remember(ref) { mutableStateOf(false) }
    var busy by remember(ref) { mutableStateOf(false) }
    Link("记本人贡献") { open = true }
    if (!open) return
    var role by remember(ref) { mutableStateOf("") }
    var help by remember(ref) { mutableStateOf("") }
    var consent by remember(ref) { mutableStateOf(false) }
    val term = remember(ref) { Portfolio.term() }
    Dialog(onDismissRequest = { if (!busy) open = false }) {
        Panel(Modifier.verticalScroll(rememberScrollState())) {
            Head("研究写作 · 本人贡献", 20)
            Label(item.link.title)
            Body(term + " · " + item.link.info + "。仅记录本人参与，不证明结论成立。版次按这一段上次定稿计。", 14, Sub)
            Body("这一段里你具体做了什么？")
            DeskOptions(item.roles, role) {
                role = it
                consent = false
            }
            Body("怎么完成这一步的？")
            DeskOptions(Portfolio.levels.filterNot { it == "仅观摩" }, help) {
                help = it
                consent = false
            }
            Body("仅登记上面的数字摘要、学期和本人自述。原件、题录、稿件、署名和讲稿不进入这条贡献。任何引用失效后，暂停该条展示。去成长档案可撤回或选择导出。", 14, Sub)
            if (role.isNotEmpty() && help.isNotEmpty())
                Toggle("确认为本人贡献", consent, role + " · " + help) { consent = it }
            Action("记入成长档案", enabled = consent && !busy) {
                val record = item.credit(role, help, term)
                busy = true
                vm.job {
                    try {
                        journal { growth ->
                            val s = shelf.value
                            val current = s.projects.first { it.id == w.p.id }.researchLinks(s)
                            check(item in current && growth.works.none { it.ref == ref })
                            growth.put(record)
                        }
                        open = false
                        vm.notice("已加入成长档案。原件失效时将暂停这条贡献的展示。")
                    } finally {
                        busy = false
                    }
                }
            }
            Link("取消") { if (!busy) open = false }
        }
    }
}
