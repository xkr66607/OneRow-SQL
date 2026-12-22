package cn.shiwen.study

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.shiwen.core.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString

class PrivateDrawer(ctx: Context, db: Vault? = null) {
    private val file =
        AtomicFile(File(ctx.noBackupFilesDir, "private-cards-v1" + db?.fileScope.orEmpty()))

    companion object {
        private val gate = Mutex()
    }

    private fun box(): CardEnvelope? {
        val raw =
            try {
                file.readFully()
            } catch (e: java.io.FileNotFoundException) {
                if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) throw e
                return null
            }
        require(raw.size <= 12000000)
        return codec.decodeFromString<CardEnvelope>(String(raw, Charsets.UTF_8))
    }

    private fun save(session: DrawerSession, cards: PrivateCards): DrawerSession {
        val (next, cipher) = session.save(box(), cards)
        val payload = codec.encodeToString(cipher).toByteArray()
        val stream = file.startWrite()
        try {
            stream.write(payload)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        require(box() == cipher)
        return next
    }

    suspend fun exists() = withContext(Dispatchers.IO) { gate.withLock { box() != null } }

    suspend fun unlock(pass: CharArray, expected: Boolean) =
        withContext(Dispatchers.IO) {
            try {
                gate.withLock {
                    val saved = box()
                    check((saved != null) == expected)
                    val (key, cards) = CardKey.unlock(pass, saved)
                    val current = DrawerSession(key, saved?.revision, cards)
                    if (saved == null) save(current, cards) else current
                }
            } finally {
                pass.fill('\u0000')
            }
        }

    suspend fun write(session: DrawerSession, cards: PrivateCards) =
        withContext(Dispatchers.IO) { gate.withLock { save(session, cards) } }
}

// A short-lived serial writer distinct from the library. Do not persist the key or UI state.
private class CardWriter(private val drawer: PrivateDrawer, initial: DrawerSession) {
    private var current = initial
    private var next: PrivateCards? = null
    private var writing = false
    var cards by mutableStateOf(initial.cards)
        private set

    var message by mutableStateOf("已加密保存")
        private set

    var blocked by mutableStateOf(false)
        private set

    fun put(vm: StudyModel, content: PrivateCards) {
        if (blocked) return
        next = content
        cards = content
        message = "正在加密…"
        if (writing) return
        writing = true
        vm.job {
            try {
                while (true) {
                    val changes = next ?: break
                    next = null
                    current = drawer.write(current, changes)
                }
                message = "已加密保存"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                blocked = true
                message = "未写入，请检查存储空间或重新解锁。新输入仅在当前页面。"
                vm.notice("保密夹有未保存的更改。")
            } finally {
                writing = false
            }
        }
    }
}

@Composable
fun LockerPage(vm: StudyModel) {
    val context = LocalContext.current.applicationContext
    val drawer = remember(vm.store) { PrivateDrawer(context, vm.store.db) }
    var exists by remember { mutableStateOf<Boolean?>(null) }
    var session by remember { mutableStateOf<CardWriter?>(null) }
    var pass by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var agree by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var token by remember { mutableIntStateOf(0) }
    var used by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val life = LocalLifecycleOwner.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun clear() {
        pass = ""
        repeat = ""
        agree = false
    }
    fun lock() {
        token++
        clear()
        session = null
        busy = false
        error = ""
        keyboard?.hide()
    }
    fun activity() {
        val tick = SystemClock.elapsedRealtime()
        if (tick - used >= CardKey.IDLE_MS && session != null) lock()
        used = tick
    }
    DisposableEffect(life) {
        val watch = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) lock()
        }
        life.lifecycle.addObserver(watch)
        onDispose {
            life.lifecycle.removeObserver(watch)
            token++
        }
    }
    LaunchedEffect(token) {
        runCatching { drawer.exists() }
            .onSuccess { exists = it }
            .onFailure { if (it !is CancellationException) error = "无法验证保密夹，原件保留。" }
    }
    LaunchedEffect(used, session, pass.isNotEmpty() || repeat.isNotEmpty()) {
        if (session != null || pass.isNotEmpty() || repeat.isNotEmpty()) {
            delay((used + CardKey.IDLE_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            if (SystemClock.elapsedRealtime() - used >= CardKey.IDLE_MS) lock()
        }
    }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.changes.any { it.pressed }) activity()
                }
            }
        },
    ) {
        val w = session
        if (w != null) key(w) { PrivateDesk(vm, w, ::activity, ::lock) }
        else
            FlowPage(vm, "本机保密夹") {
                Caption("独立口令 · 切到后台或闲置 90 秒上锁")
                Head(
                    when (exists) {
                        true -> "保密夹已锁定"
                        false -> "创建独立保密夹"
                        null -> "正在检查本机存储"
                    },
                    20,
                )
                Body("只用于获准保留的文字。不会进入资料库、AI、同步或普通备份。输入法、外拍或部分设备截屏可能留下副本。", 15)
                val seen = exists
                if (seen != null) {
                    Field(
                        pass,
                        {
                            activity()
                            pass = it
                        },
                        "独立口令",
                        "至少 12 个非空白字符",
                        max = 128,
                        password = true,
                    )
                    if (!seen) {
                        Field(
                            repeat,
                            {
                                activity()
                                repeat = it
                            },
                            "再输一次口令",
                            max = 128,
                            password = true,
                        )
                        Toggle("我已单独保留原件", agree, "遗失口令、清空数据或卸载后无法恢复。") { agree = it }
                    }
                    Action(if (busy) "正在核对…" else if (seen) "解锁保密夹" else "创建并打开", enabled = !busy) {
                        when {
                            pass.count { !it.isWhitespace() } < 12 -> error = "口令至少需要 12 个非空白字符。"
                            !seen && (pass != repeat || !agree) -> error = "请核对两次口令，并确认已了解遗失风险。"
                            else -> {
                                val password = pass.toCharArray()
                                val n = token
                                keyboard?.hide()
                                clear()
                                busy = true
                                error = ""
                                vm.job {
                                    try {
                                        val ready = drawer.unlock(password, seen)
                                        if (
                                            n == token &&
                                                life.lifecycle.currentState.isAtLeast(
                                                    Lifecycle.State.RESUMED,
                                                )
                                        ) {
                                            activity()
                                            exists = true
                                            session = CardWriter(drawer, ready)
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        if (n == token)
                                            error =
                                                if (seen) "口令不匹配或内容无法验证，未改动原件。"
                                                else "无法创建保密夹，检查存储空间。"
                                    } finally {
                                        password.fill('\u0000')
                                        if (n == token) busy = false
                                    }
                                }
                            }
                        }
                    }
                }
                if (error.isNotBlank()) Body(error, 15, Color(0xffa13b28))
                Caption("这里与资料库的仅本机选项分开。不会自动迁移、删除或加密资料库里的旧记录。")
            }
    }
}

@Composable
private fun PrivateDesk(vm: StudyModel, w: CardWriter, activity: () -> Unit, lock: () -> Unit) {
    var id by remember { mutableStateOf("") }
    var q by remember { mutableStateOf("") }
    var self by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf(false) }
    val card = w.cards.list.firstOrNull { it.id == id }
    fun select(x: String) {
        id = x
        self = false
        reveal = false
        answer = ""
    }
    fun edit(x: PrivateCard) {
        activity()
        w.put(vm, w.cards.replace(x))
    }
    FlowPage(vm, "本机保密夹", actions = { Link("立即上锁") { lock() } }) {
        Caption(w.message)
        if (card == null) {
            Head("私密卡片 · " + w.cards.list.size, 20)
            Action("新建私密卡", enabled = w.cards.list.size < 80 && !w.blocked) {
                val x = PrivateCard()
                edit(x)
                select(x.id)
            }
            if (w.cards.list.isEmpty()) {
                Caption("可以记个人反思或获准保留的采访要点，最多 80 张。独立口令，切到后台或闲置 90 秒上锁。")
            } else {
                Field(
                    q,
                    {
                        activity()
                        q = it
                    },
                    "仅在夹内查找",
                    max = 100,
                )
                val list =
                    w.cards.list.filter { it.cue.contains(q, true) || it.body.contains(q, true) }
                list.forEach { n ->
                    LineItem(
                        n.cue.ifBlank { "未命名卡片" },
                        Icons.Outlined.Lock,
                        recallDate(n.updated).toString(),
                    ) {
                        select(n.id)
                    }
                }
                if (list.isEmpty()) Caption("没有匹配的私密卡片。")
            }
        } else {
            Link("返回夹内目录") { select("") }
            if (self) {
                Head(card.cue.ifBlank { "试着复述这张卡" }, 19)
                Field(
                    answer,
                    {
                        activity()
                        answer = it
                    },
                    "先凭记忆写下回答",
                    lines = 4,
                    max = 12000,
                )
                Caption("本次回答只用于自己对照。退出练习或上锁即清除，不计分。")
                Action(if (reveal) "合起原文" else "对照原文") { reveal = !reveal }
                if (reveal) Body(card.body)
                Link("结束本次自测") { select(id) }
            } else {
                if (w.blocked) {
                    Body(card.cue)
                    Body(card.body)
                } else {
                    Field(card.cue, { edit(card.copy(cue = it)) }, "问题或标题", max = 160)
                    Field(card.body, { edit(card.copy(body = it)) }, "保密正文", lines = 6, max = 12000)
                    Caption(card.body.length.toString() + " / 12000 · 显示已加密保存后再关闭应用")
                    Action("遮住原文自测", enabled = card.body.isNotBlank()) { self = true }
                    Link("删除本张") { remove = true }
                }
            }
        }
    }
    if (remove && card != null)
        Confirm("删除这张私密卡？", "删除后无法通过普通备份找回，其余卡片会保留。", "确认删除本张", true, { remove = false }) {
            w.put(vm, PrivateCards(w.cards.list.filterNot { it.id == id }))
            remove = false
            select("")
        }
}
