package cn.shiwen.study

import android.content.Context
import androidx.compose.runtime.*
import cn.shiwen.core.*
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

class StudioProblem(val code: Int) :
    Exception(
        when (code) {
            400,
            413 -> "请检查输入长度、称呼、期限或段落数。"
            401 -> "账号或密码错误，或此设备登录已结束。"
            403 -> "无权访问、口令或邀请已失效。"
            409 -> "有更新，请刷新核对。你的输入仍在。"
            422 -> "当面核对码不一致，未开放题面。请核对收件人屏幕。"
            429 -> "达到次数或容量上限，请先核对已有内容或五分钟后再试。"
            else -> "未能确认服务结果。检查网络和服务地址，重新提交前先刷新。"
        },
    )

fun Throwable.studioMessage() = (this as? StudioProblem)?.message ?: "服务数据异常，检查输入、服务和可用空间。"

class StudioClient(val endpoint: String, val token: String = "") {
    init {
        require(
            Tutor.endpoint(endpoint) == endpoint &&
                endpoint.length <= 300 &&
                (token.isBlank() || Regex("[\\w-]{43}").matches(token)),
        )
    }

    suspend fun send(action: String, fields: Array<out Pair<String, Any>>): String =
        withContext(Dispatchers.IO) {
            val json = buildJsonObject {
                fields.forEach { (k, v) ->
                    when (v) {
                        is Boolean -> put(k, v)
                        is Number -> put(k, v)
                        is String -> put(k, v)
                        else -> error("bad field")
                    }
                }
                put("action", action)
            }
            val bytes = codec.encodeToString(json).toByteArray()
            if (bytes.size > 198000) throw StudioProblem(413)
            val c = URL("$endpoint/studio/v1").openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 8000
                c.readTimeout = 12000
                c.requestMethod = "POST"
                c.useCaches = false
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.setRequestProperty("Accept", "application/json")
                if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
                if (c.responseCode != 200) throw StudioProblem(c.responseCode)
                c.inputStream
                    .use { it.limited(900000) }
                    .decodeToString(throwOnInvalidSequence = true)
            } catch (e: java.io.IOException) {
                throw StudioProblem(0)
            } finally {
                c.disconnect()
            }
        }

    suspend inline fun <reified T> call(action: String, vararg fields: Pair<String, Any>): T =
        codec.decodeFromString(send(action, fields))
}

// Credentials and open rooms only live in the application process.
class StudioSession(
    val client: StudioClient,
    profile: StudioUser,
    val accountStore: Store? = null,
) {
    var library by mutableStateOf<LibrarySession?>(null)
    var attachedModel by mutableStateOf<GatewayInfo?>(null)
    var me by mutableStateOf(profile.copy(token = ""))
        private set

    suspend fun refresh() {
        val user = client.call<StudioUser>("self")
        require(user.user == me.user && user.device == me.device)
        me = user
    }

    suspend fun open(raw: String): HandoffLock {
        refresh()
        val lock = HandoffLock(me.user, raw)
        if (me.proof.isEmpty()) {
            val proof = lock.proof()
            lock.verify(proof)
            client.call<StudioAck>("pair", "proof" to proof, "capability" to lock.capability)
            refresh()
        }
        lock.verify(me.proof)
        return lock
    }

    suspend fun tips(lock: HandoffLock) =
        client.call<HandoffIndex>("pads", "capability" to lock.capability).list

    suspend fun fetch(lock: HandoffLock, id: String): PendingPage {
        val r = client.call<RemotePage>("download", "id" to id, "capability" to lock.capability)
        return PendingPage(lock.decodePage(id, r), r.rev, r.op)
    }

    suspend fun push(lock: HandoffLock, p: PendingPage): Int {
        val result =
            client.call<PageReceipt>(
                "upload",
                "capability" to lock.capability,
                "id" to p.item.id,
                "op" to p.op,
                "rev" to p.base,
                "box" to lock.encrypted(p),
            )
        require(result.rev == p.base + 1)
        return result.rev
    }
}

// This store contains authenticated ciphertext, never a key or a room. It is excluded from
// system backup by the application manifest. Stop on disk failure rather than claiming a save.
class LocalHandoff(ctx: Context, val lock: HandoffLock) {
    private val prefs =
        ctx.applicationContext.getSharedPreferences("pending-" + lock.user, Context.MODE_PRIVATE)

    suspend fun copies() =
        withContext(Dispatchers.IO) {
            val items =
                prefs.all.mapNotNull { (name, value) ->
                    runCatching { lock.local(value as String).also { require(it.op == name) } }
                        .getOrNull()
                }
            items to (prefs.all.size - items.size)
        }

    suspend fun put(p: PendingPage, prior: String) =
        withContext(Dispatchers.IO) {
            val edit = prefs.edit()
            if (prior.isNotEmpty()) edit.remove(prior)
            check(edit.putString(p.op, lock.draft(p)).commit())
        }

    suspend fun remove(op: String) =
        withContext(Dispatchers.IO) { if (op.isNotEmpty()) check(prefs.edit().remove(op).commit()) }
}
