package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

private fun conciseLibraryValue(raw: String): String {
    if (raw.isBlank()) return "已从学习库移除"
    val obj = codec.parseToJsonElement(raw).jsonObject
    return listOf(
            "course",
            "question",
            "name",
            "title",
            "source",
            "note",
            "body",
            "answer",
            "term",
            "lesson",
            "reason",
        )
        .mapNotNull { (obj[it] as? JsonPrimitive)?.content?.takeIf(String::isNotBlank) }
        .joinToString("\n")
        .ifBlank { "展开查看详细版本" }
}

@Composable
private fun LibraryDetails(label: String, value: String, other: String?) {
    var expanded by remember { mutableStateOf(false) }
    Head(label, 16)
    SelectionContainer { Body(conciseLibraryValue(value), 15) }
    if (other != null) {
        val unique =
            remember(value, other) {
                val old =
                    codec.decodeFromString<Entry>(other).attempts.mapTo(mutableSetOf()) { it.id }
                codec.decodeFromString<Entry>(value).attempts.filter { it.id !in old }
            }
        Label("独有作答 · ${unique.size} 次")
        unique.takeLast(3).forEach { a ->
            Caption(stampStudio(a.at) + " · " + a.submitted.help.label)
            Body("提交内容　" + a.submitted.response)
            a.submitted.initialAnswer
                ?.response
                ?.takeIf { it != a.submitted.response }
                ?.let { Caption("提示前　" + it) }
        }
        if (unique.size > 3) Caption("展开详细版本可查阅早期作答。")
    }
    if (value.isNotBlank()) {
        Link(if (expanded) "收起详情" else "查看详细版本") { expanded = !expanded }
        if (expanded) SelectionContainer { Text(value) }
    }
}

@Composable
private fun LibraryPick(sync: LibrarySession, c: LibraryClash, close: () -> Unit) {
    fun pick(keep: LibraryChoice) {
        sync.decide(c, keep)
        close()
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("两端都改过这条记录") },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Body("只选一份会替换另一份。如果继续编辑，稍后会重新核对。")
                if (c.duplicate && c.id.startsWith("n/"))
                    Body("只采用一版时，另一版的笔记和可跨端作答不会保留。还要核对原答，请选“两份都留”。")
                if (c.combine)
                    Body("同一张挖空卡有不同作答。选“两份都留”会在一张卡中分段保存两份笔记和各自的原答与提示记录。复习列表只出现一项，按较早日期提醒。")
                LibraryDetails("这台设备", c.here, if (c.combine) c.there else null)
                LibraryDetails("另一端", c.there, if (c.combine) c.here else null)
                if (c.duplicate)
                    Action("两份都留", enabled = !sync.status.busy) { pick(LibraryChoice.BOTH) }
                LightAction(
                    if (c.here.isBlank()) "确认本机删除" else "采用本机版",
                    enabled = !sync.status.busy,
                ) {
                    pick(LibraryChoice.HERE)
                }
                LightAction(
                    if (c.there.isBlank()) "确认另一端删除" else "采用另一版",
                    enabled = !sync.status.busy,
                ) {
                    pick(LibraryChoice.THERE)
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("暂不处理") } },
    )
}

@Composable
fun LibraryControl(w: StudioWork) {
    var expanded by remember { mutableStateOf(false) }
    val sync = w.session.library
    val visible = studioVisible()
    if (!visible) return
    LightAction(
        if (expanded) "收起学习库同步" else if (sync != null) "学习库同步 · 查看" else "自动同步学习库",
        icon = Icons.Outlined.Cloud,
    ) {
        expanded = !expanded
    }
    if (!expanded) {
        if (sync != null) Caption(sync.status.text)
        return
    }
    Panel {
        Head("跨设备接着学", 17)
        Body("开启后，前台自动对齐普通文字资料、课程笔记、答卷、日程与专注记录。教材文字、项目、短课和成长记录仅在相同平台恢复。", 15)
        Caption("保密夹、只在本机和受限内容、录音录像和附件、账号设置、AI 记忆授权和发送记录留在本机。关闭同步不会移除已保存的副本。")
        if (sync != null) {
            var ask by remember { mutableStateOf(false) }
            var selected by remember { mutableStateOf<LibraryClash?>(null) }
            val status = sync.status
            Body(status.text, 15, Pine)
            if (status.at > 0) Caption("第 ${status.rev} 版 · " + stampStudio(status.at))
            status.conflicts.forEach { c ->
                LightAction("核对版本 · " + conciseLibraryValue(c.here.ifBlank { c.there }).take(28)) {
                    selected = c
                }
            }
            selected?.let { LibraryPick(sync, it) { selected = null } }
            if (status.paused) Action("确认用本机资料重新同步") { sync.resume() }
            else LightAction("立即核对", enabled = !status.busy) { sync.request() }
            LightAction("停止同步并上锁") { w.session.library = null }
            if (status.rev > 0 && !status.paused && !status.busy) Link("移除云端学习库") { ask = true }
            if (ask)
                Confirm(
                    "移除云端学习库？",
                    "将从服务活动数据表中移除同步内容，其他设备会停止自动上传。离线副本、接力稿和共读室仍在。",
                    "确认移除并暂停",
                    true,
                    { ask = false },
                ) {
                    ask = false
                    sync.purge()
                }
        } else {
            var phrase by remember { mutableStateOf("") }
            var raw by remember { mutableStateOf("") }
            var consent by remember { mutableStateOf(false) }
            var msg by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val first = w.session.me.proof.isBlank()
            if (!busy && phrase.isEmpty() && raw.isEmpty()) CarryPanel(w)
            Body(if (first) "请先保存学习恢复码" else "解锁已建立的加密区", 16, Pine)
            Caption("与私人接力稿共用学习恢复码。它与登录恢复码不同，服务无法找回。退出账号或结束应用进程后需重新解锁。服务能看到密文大小和同步时间。")
            if (first && phrase.isEmpty()) LightAction("生成学习恢复码") { phrase = HandoffLock.create() }
            else {
                if (first) SelectionContainer { Text(phrase, fontFamily = FontFamily.Monospace) }
                Field(
                    raw,
                    { raw = it },
                    if (first) "输入已另存的学习恢复码" else "学习恢复码",
                    password = true,
                    max = 46,
                )
                Toggle("这是我的私人设备", consent, "同意将这份本机学习库绑定到当前账号，并在前台自动同步上述范围。") { consent = it }
                if (msg.isNotBlank()) Body(msg)
                Action("解锁并开启自动同步", enabled = consent && !busy && raw.trim().length == 43) {
                    if (first && phrase != raw.trim()) {
                        msg = "请按原样输入另存的学习恢复码。"
                        return@Action
                    }
                    busy = true
                    val text = raw.trim()
                    scope.launch {
                        try {
                            val key = w.session.open(text)
                            val current = LibrarySession(w.session, key)
                            w.vm.store.libraryCheckpoint(current.owner)
                            ensureActive()
                            if (w.vm.studio === w.session) w.session.library = current
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: LibraryOwnerChanged) {
                            msg = "学习库已绑定其他账号，请切回原账号或使用独立设备。"
                        } catch (e: StudioProblem) {
                            msg = e.studioMessage()
                            if (e.code == 401) w.clear()
                        } catch (e: Exception) {
                            msg = "未解锁。请核对账号和完整学习恢复码。"
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        }
    }
}
