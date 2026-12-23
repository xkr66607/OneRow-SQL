package cn.shiwen.study

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import cn.shiwen.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun CarryPanel(w: StudioWork) {
    val target = w.session.accountStore ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Workbook?>(null) }
    var chosen by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val guest = Store.get(ctx)
    if (source == null) {
        Link("从本机带入一门课") {
            if (!busy) {
                message = ""
                if (!guest.ready.value) message = "暂时无法预览本机库，请稍后再试。"
                else source = guest.shelf.value.workbook
            }
        }
        if (message.isNotEmpty()) Caption(message)
        return
    }
    val before = source ?: return
    val choices = before.carryChoices()
    val account by target.shelf.collectAsState()
    val exists = account.workbook.occupied(before)
    val title = { id: String -> w.vm.semesters.find { it.id == id }?.title ?: id }
    Panel(bg = Bud) {
        Label("预览本机课程")
        Body("仅在本人设备操作。确认后复制到 " + w.session.me.login + " 的独立库。本机原件保留，已有进度不覆盖。", 14)
        Link("取消带入") {
            if (!busy) {
                source = null
                chosen = ""
                message = ""
            }
        }
        if (choices.isEmpty()) Caption("本机还没有公共课学习记录。")
        if (chosen.isBlank()) {
            for (id in choices) LightAction(title(id) + (if (id in exists) " · 账号库已有" else "")) {
                chosen = id
            }
        } else {
            val part = before.pickCarry(chosen)
            Label(title(chosen))
            Link("换一门课") {
                if (!busy) {
                    chosen = ""
                    message = ""
                }
            }
            Body(
                "${part.visits.size} 次定位 · ${part.notes.size} 条批注 · ${part.drafts.size} 份草稿 · ${part.sheets.size} 份答卷",
                14,
            )
            Caption(
                "随卷保留原答案、用过的帮助及自评。另有 ${part.dates.size} 项复习安排、${part.issues.size} 条纠错。不带班级通知、私人疑问、录音或保密资料。带入后会进入该账号的加密同步范围。",
            )
            if (
                part.drafts.any { d ->
                    account.workbook.visits.any {
                        it.course == chosen && it.version == d.version &&
                            maxOf(it.at, it.alsoReadAt) >= d.started
                    }
                }
            )
                Caption("开卷后读过这门课。续答时只对同版同节的题目询问是否参考，不会把整卷记为求助。")
            if (part.notes.isNotEmpty()) {
                var show by remember(chosen) { mutableStateOf(false) }
                Link(if (show) "收起批注" else "复核本节批注") { show = !show }
                if (show) part.notes.forEach { Body(it.lesson + "　" + it.body, 14) }
            }
            if (chosen in exists) Caption("账号库已有这门课的学习记录，未覆盖已有进度。")
            else
                Action("确认复制到当前账号", enabled = !busy) {
                    busy = true
                    val id = chosen
                    scope.launch {
                        try {
                            target.workbook { current ->
                                require(w.vm.studio === w.session && w.session.library == null) {
                                    "学习库已切换或正在同步，请重新预览。"
                                }
                                require(guest.shelf.value.workbook.pickCarry(id) == part) {
                                    "本机进度已变动，请关闭后重新预览。"
                                }
                                current.carryCourse(part, id)
                            }
                            message = "已带入「" + title(id) + "」，本机原件保留。"
                            source = null
                            chosen = ""
                        } catch (t: CancellationException) {
                            throw t
                        } catch (t: Exception) {
                            message =
                                if (t is IllegalArgumentException) t.message ?: "未能带入"
                                else "未能带入，请核对本机空间。"
                        } finally {
                            busy = false
                        }
                    }
                }
        }
        if (message.isNotBlank()) Caption(message)
    }
}
