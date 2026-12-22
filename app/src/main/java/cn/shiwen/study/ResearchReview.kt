package cn.shiwen.study

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal fun reviewRecords(ctx: Context, user: String): SharedPreferences =
    ctx.applicationContext.getSharedPreferences("review-v1-" + user, Context.MODE_PRIVATE)

private fun StudyModel.receipts(session: StudioSession) =
    reviewRecords(
        getApplication<Application>(),
        session.me.user + session.accountStore?.db?.fileScope.orEmpty(),
    )

private const val PendingClose = "本机已限制引用。在线评议尚未确认关闭，请联网后用原账号回共读室复核。"

// Only IDs, a version number, selected field flags and dates. No drafts or credentials.
// A confirmed final version may stay open after a new draft. A revoked source may not.
private val discussionSweep = Mutex()

// Recheck when the owner returns to this device, resumes the app or changes
// an original through another screen. Inactive accounts never supply credentials.
@Composable
internal fun WatchResearchReviews(vm: StudyModel) {
    val account = vm.studio ?: return
    if (!account.me.discussionAvailable || !studioVisible()) return
    LaunchedEffect(vm, account) {
        var last = ""
        vm.store.shelf
            .distinctUntilChanged { older, newer ->
                older.items === newer.items && older.projects === newer.projects
            }
            .collectLatest {
                delay(750)
                for (pause in listOf(0L, 8000L, 30000L)) {
                    if (pause > 0) delay(pause)
                    if (vm.studio !== account) return@collectLatest
                    val status = vm.reviewDiscussions()
                    if (vm.studio !== account) return@collectLatest
                    if (status.isNotEmpty() && status != last) vm.notice(status)
                    last = status
                    if (status != PendingClose) break
                }
            }
    }
}

internal suspend fun StudyModel.reviewDiscussions(): String {
    val account = studio ?: return "如有评议，请用发起账号回共读室复核。"
    if (!account.me.discussionAvailable) return "如有评议，请登录支持单段评议的服务复核。"
    return discussionSweep.withLock {
        if (studio !== account) return@withLock PendingClose
        try {
            sweepDiscussions(account)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PendingClose
        }
    }
}

private suspend fun StudyModel.sweepDiscussions(account: StudioSession): String {
    val prefs = receipts(account)
    val client = account.client
    val rows = withContext(Dispatchers.IO) { prefs.all }
    val s = store.shelf.value
    var closed = 0
    var pending = false
    for ((id, data) in rows) {
        try {
            val v = JSONObject(data as String)
            if (v.getString("service") != client.endpoint) continue
            val ref =
                DiscussionRef(
                    v.getString("project"),
                    v.getString("para"),
                    v.getInt("edition"),
                    v.getLong("at"),
                    v.optInt("ideaFields", 0),
                )
            val valid = !v.optBoolean("revoked") && ref.offer(s, latest = false) != null
            if (valid && System.currentTimeMillis() - v.getLong("created") <= 7 * 86400000L)
                continue
            // A restored local project cannot revive a pending withdrawal.
            if (!valid && !v.optBoolean("revoked"))
                withContext(Dispatchers.IO) {
                    prefs.edit().putString(id, v.put("revoked", true).toString()).commit()
                }
            if (studio !== account) return PendingClose
            val current = client.call<StudioRoom>("room", "room" to id)
            if (valid) continue
            if (studio !== account) return PendingClose
            check(current.id == id && current.owner && current.discussionOnly)
            client.call<StudioAck>("close", "room" to id, "rev" to current.rev)
            prefs.edit().remove(id).apply()
            closed++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is StudioProblem && e.code == 403) prefs.edit().remove(id).apply()
            else pending = true
        }
    }
    return when {
        pending -> PendingClose
        closed > 0 -> "已关闭受影响的 " + closed + " 个单段评议室，旧邀请失效。"
        else -> ""
    }
}

internal suspend fun StudyModel.discuss(selected: DiscussionOffer, room: String): StudioRoom {
    val account = checkNotNull(studio)
    val client = account.client
    val prefs = receipts(account)
    check(account.me.discussionAvailable)
    val ref = selected.ref
    val data =
        JSONObject()
            .put("service", client.endpoint)
            .put("project", ref.project)
            .put("para", ref.para)
            .put("edition", ref.edition)
            .put("at", ref.at)
            .put("ideaFields", ref.ideaFields)
            .put("created", System.currentTimeMillis())
            .toString()
    // Register before the request, even if the response is lost.
    withContext(Dispatchers.IO) { check(prefs.edit().putString(room, data).commit()) }
    check(studio === account && ref.offer(store.shelf.value) == selected)
    val r =
        client.call<StudioRoom>(
            "createDiscussion",
            "room" to room,
            "mode" to "room",
            "days" to 1,
            "discussionOnly" to true,
            "body" to selected.body,
        )
    check(
        r.id == room &&
            r.owner &&
            r.mode == "room" &&
            r.discussionOnly &&
            r.lines == listOf(selected.body),
    )
    prefs.edit().putString(room, data).apply()
    if (studio !== account || ref.offer(store.shelf.value) != selected) {
        withContext(Dispatchers.IO) {
            prefs.edit().putString(room, JSONObject(data).put("revoked", true).toString()).commit()
        }
        client.call<StudioAck>("close", "room" to room, "rev" to r.rev)
        prefs.edit().remove(room).apply()
        error("稿件或权限改变，已关闭本次评议。")
    }
    return r
}

@Composable
fun InviteReview(w: WritingDesk, row: EvidenceCheck) {
    if (w.m.versions.isEmpty()) return
    val vm = w.vm
    val offer = w.p.latestDiscussion(w.shelf, row.part)
    if (offer == null) {
        if (row.issues.isEmpty()) Body("此段与上一版不同。请先在版本页保存。", 14, Sub)
        return
    }
    PostSelection(
        vm,
        offer,
        "邀请评议第 " + row.number + " 段",
        "第 " + offer.ref.edition + " 版 · 第 " + row.number + " 段",
    )
}

@Composable
fun IdeaInGroup(w: WritingDesk, item: IdeaRecord) {
    val index = w.m.ideas.indexOfLast { it.origin == item.origin }
    if (item.status != "选为课题" || index < 0 || w.m.ideas[index] != item) return
    var mask by remember(item) { mutableIntStateOf(0) }
    var choose by remember(item) { mutableStateOf(false) }
    Link(if (choose) "收起分享选项" else "请小组评议这个课题") {
        choose = !choose
        mask = 0
    }
    if (!choose) return
    Body("选择愿意发给小组的内容。只允许评议，作者、原件、录音和其他判断不会附带。更新这次判断后，会尝试关闭旧评议。", 14, Sub)
    IdeaSlot.entries
        .filter { it.bit != 0 }
        .forEach { slot ->
            Toggle("分享" + slot.label, mask and slot.bit != 0, "") { checked ->
                mask = if (checked) mask or slot.bit else mask and slot.bit.inv()
            }
        }
    if (mask == 0) return
    val offer = DiscussionRef(w.p.id, item.origin, index + 1, item.at, mask).offer(w.shelf)
    if (offer == null) Body("这次判断或关联依据需要重新核对。", 14, Ochre)
    else PostSelection(w.vm, offer, "预览选中内容", "小组课题 · 仅所选字段")
}

@Composable
private fun PostSelection(vm: StudyModel, offer: DiscussionOffer, label: String, caption: String) {
    var room by remember(offer.ref) { mutableStateOf("") }
    var allow by remember(offer) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf("") }
    Link(label) {
        room = uid()
        allow = false
        warning = ""
    }
    if (room.isNotEmpty())
        Dialog(onDismissRequest = { if (!busy) room = "" }) {
            Panel(Modifier.verticalScroll(rememberScrollState())) {
                Head("单段评议", 20)
                Body(
                    caption + " · 以下为全部发送正文，换行已合并",
                    15,
                    Sub,
                )
                Panel(bg = Bud) { Body(offer.body) }
                Body("此服务会保存这段文字一天。其他段落、标题、讲稿、原件、题录和实验明细不会随附。同学获准后仅能阅读或批注这一段。", 15)
                Body("本机保留编号，引用失效时会尝试关闭评议。离线或换账号后，服务收到撤回前仍可访问。请在此设备用原账号联网回共读室复核，另存副本无法收回。", 14, Sub)
                val user = vm.studio?.me
                when {
                    user == null ->
                        LightAction("登录共读后返回选段") {
                            room = ""
                            vm.go(Place.STUDIO)
                        }
                    !user.discussionAvailable -> Notice("当前服务不支持单段评议，请升级后重新登录。", tone = Sand)
                    else -> {
                        Toggle("我有权发布本段", allow, "已删除敏感内容，同意失效后关闭评议。") { if (!busy) allow = it }
                        Action("只发布这一段", enabled = allow && !busy) {
                            val id = room
                            val screen = vm.route
                            busy = true
                            vm.job {
                                try {
                                    val result = vm.discuss(offer, id)
                                    room = ""
                                    if (vm.route == screen) vm.go(Place.STUDIO, result.id)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    warning =
                                        if (e is StudioProblem) e.studioMessage()
                                        else "未能确认评议范围，请回共读室复核。"
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                }
                if (warning.isNotEmpty()) Body(warning, 15, Red)
                Link("取消评议") { if (!busy) room = "" }
            }
        }
}
