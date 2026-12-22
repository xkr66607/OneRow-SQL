package cn.shiwen.study

import androidx.compose.runtime.*
import cn.shiwen.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.Serializable

@Serializable private data class LibraryPart(val box: String)

data class LibraryState(
    val text: String = "等待同步",
    val busy: Boolean = false,
    val rev: Int = 0,
    val at: Long = 0,
    val paused: Boolean = false,
    val conflicts: List<LibraryClash> = emptyList(),
)

class LibrarySession(private val session: StudioSession, private val lock: HandoffLock) {
    val owner = replicaHash(lock.user + "\n" + session.client.endpoint)
    var status by mutableStateOf(LibraryState())
        private set

    private val choices = mutableMapOf<String, LibraryDecision>()
    private var remote: Pair<LibraryHead, Map<String, String>>? = null
    private var permitClear = 0
    private var accepted: Shelf? = null
    private var synced = -1
    private var remove = false
    val trigger = Channel<Unit>(Channel.CONFLATED)

    fun request() {
        accepted = null
        trigger.trySend(Unit)
    }

    fun decide(x: LibraryClash, keep: LibraryChoice) {
        choices[x.id] = LibraryDecision(x.stamp, keep)
        request()
    }

    fun resume() {
        permitClear = status.rev
        request()
    }

    fun purge() {
        remove = true
        request()
    }

    private suspend inline fun <reified T> call(name: String, vararg fields: Pair<String, Any>): T {
        currentCoroutineContext().ensureActive()
        if (session.library !== this) throw CancellationException()
        return session.client.call("library" + name, "capability" to lock.capability, *fields)
    }

    private suspend fun download(h: LibraryHead): Map<String, String> {
        remote
            ?.takeIf { it.first == h }
            ?.let {
                return it.second
            }
        if (h.parts == 0) return emptyMap()
        val all = StringBuilder()
        for (i in 0 until h.parts) {
            val part =
                call<LibraryPart>(
                    "Read",
                    "op" to h.op,
                    "parts" to h.parts,
                    "rev" to h.rev,
                    "index" to i,
                )
            all.append(withContext(Dispatchers.Default) { lock.read(h.label(i), h.rev, part.box) })
        }
        return withContext(Dispatchers.Default) {
                codec.decodeFromString<ParcelRows>(all.toString()).rows
            }
            .also { remote = h to it }
    }

    private suspend fun publish(
        h: LibraryHead,
        rows: Map<String, String>,
        checkLocal: () -> Unit,
    ): LibraryHead {
        val pieces =
            withContext(Dispatchers.Default) {
                splitLibrary(codec.encodeToString(ParcelRows(rows = rows)))
            }
        val next = h.copy(rev = h.rev + 1, parts = pieces.size, op = uid())
        for ((i, p) in pieces.withIndex()) {
            val box = withContext(Dispatchers.Default) { lock.seal(next.label(i), next.rev, p) }
            checkLocal()
            call<StudioAck>(
                "Write",
                "op" to next.op,
                "parts" to next.parts,
                "rev" to h.rev,
                "index" to i,
                "box" to box,
            )
        }
        checkLocal()
        val done =
            call<LibraryHead>("Commit", "op" to next.op, "parts" to next.parts, "rev" to h.rev)
        require(done == next.copy(updated = done.updated))
        remote = done to rows
        return done
    }

    suspend fun tick(vm: StudyModel): Long {
        val store = vm.store
        val before = status
        val erase = remove
        remove = false
        val context = currentCoroutineContext()
        val alive = { context.isActive && vm.studio === session && session.library === this }
        status = before.copy(text = if (erase) "正在移除云端副本…" else "正在核对学习库…", busy = true)
        try {
            var base = store.libraryCheckpoint(owner)
            val h = call<LibraryHead>("Head")
            check(h.rev > base.rev || h.rev == base.rev && h.op == base.op)
            if (erase) {
                if (h.rev != before.rev) throw LibraryEdited()
                val cleared = call<LibraryHead>("Erase", "op" to uid(), "rev" to h.rev)
                require(cleared.parts == 0 && cleared.floor == h.rev + 1)
                permitClear = 0
                remote = null
                accepted = null
                status = LibraryState("云端学习库已移除，本机副本仍在。已暂停自动上传。", rev = cleared.rev, paused = true)
                return 30000
            }
            if (h.floor > base.rev) {
                if (permitClear < h.floor) {
                    status = LibraryState("该账号曾清空云端学习库，已阻止本机旧副本重新上传。", rev = h.rev, paused = true)
                    return 30000
                }
                base = LibraryCheck()
            }
            val d = store.shelf.value
            if (accepted === d && synced == h.rev && base.rev == h.rev) {
                status = before.copy(busy = false)
                return 8000
            }
            fun unchanged() {
                if (!alive() || d !== store.shelf.value) throw LibraryEdited()
            }
            val snapshot = download(h)
            val answers = choices.toMap()
            val result =
                withContext(Dispatchers.Default) { reconcileLibrary(d, snapshot, base, answers) }
            unchanged()
            val receipt = if (result.pushed > 0) publish(h, result.merged, ::unchanged) else h
            unchanged()
            val mark = LibraryCheck(receipt.rev, receipt.op, result.seen)
            if (result.next !== d || mark != base)
                store.commitLibrary(owner, d, result.next, base, mark, alive)
            accepted = store.shelf.value.takeIf { it == result.next }
            synced = receipt.rev
            choices.clear()
            val n = result.conflicts.size
            status =
                LibraryState(
                    (if (n == 0) "已同步 · 发出 ${result.pushed} 条，接收 ${result.pulled} 条"
                    else "${n} 处需要你选版本。其余内容已同步。") +
                        if (result.paused > 0) " 有 ${result.paused} 条疑问因答卷附图暂停同步。" else "",
                    rev = receipt.rev,
                    at = now(),
                    conflicts = result.conflicts,
                )
            return 8000
        } catch (e: CancellationException) {
            status = before.copy(busy = false)
            throw e
        } catch (e: Exception) {
            accepted = null
            if (e is StudioProblem && e.code in listOf(401, 403)) {
                session.library = null
                vm.notice("登录失效或设备已撤销，自动同步已停止。")
                if (e.code == 401 && vm.studio === session) vm.leaveStudio(session)
                return 30000
            }
            val txt =
                when {
                    e is LibraryOwnerChanged -> "学习库绑定了其他账号，请切回原账号。"
                    e is LibraryEdited || e is StudioProblem && e.code == 409 -> "两端有新改动，稍后重新核对。"
                    e is StudioProblem && e.code == 0 -> "暂时离线。本机修改已保留，联网后自动重试。"
                    e is StudioProblem -> e.studioMessage()
                    e.message?.contains("超过同步容量") == true -> "学习库超过容量，云端仍保留原版本。"
                    else -> "无法核对完整版本，已保留本机内容，稍后重试。"
                }
            status = before.copy(text = txt, busy = false)
            return if (e is LibraryEdited) 1000 else 12000
        }
    }
}

@Composable
fun RunLibrary(vm: StudyModel, shelf: Shelf) {
    val session = vm.studio?.library ?: return
    val visible = studioVisible()
    LaunchedEffect(session, shelf) { session.trigger.trySend(Unit) }
    LaunchedEffect(session, visible) {
        if (visible)
            while (isActive) {
                session.trigger.tryReceive()
                val interval = session.tick(vm)
                if (
                    withTimeoutOrNull(interval) {
                        session.trigger.receive()
                        true
                    } == true
                )
                    delay(900)
            }
    }
}
