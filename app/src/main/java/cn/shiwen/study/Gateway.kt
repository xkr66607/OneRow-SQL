package cn.shiwen.study

import cn.shiwen.core.*
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

class GatewayError(val messageForUser: String) : Exception()

object Gateway {
    // Keep legacy requests byte-compatible. Empty optional fields are not part of consent.
    private val wire = Json(codec) { encodeDefaults = false }

    private fun message(c: HttpURLConnection): String {
        val code = runCatching {
            val body = c.errorStream.use { it.limited(2048) }.decodeToString()
            wire.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content
        }
            .getOrNull()
        return when (code) {
            "code_invalid" -> "连接码无效或已失效，请在启动窗口按回车换码。"
            "session_limit" -> "本次演示次数已用完，可继续用本机辅导。"
            "provider_auth" -> "DeepSeek 未接受密钥，请在电脑上检查 server/.env 后重启。"
            "provider_balance" -> "DeepSeek 账户余额不足，可继续用本机辅导。"
            "provider_access" -> "该账户无权使用所选模型。"
            "provider_config" -> "请检查电脑上的模型名与参数。"
            "model_empty",
            "model_length",
            "model_format" -> "模型没有返回完整结果，未保存，也不会自动重试。"
            "model_changed" -> "服务使用的模型已更换。请到模型设置重新核对。"
            "hint_inconsistent" -> "提示没有问到关键条件，或与原句有冲突，已拦截。可先用本机提示。"
            "missing_amount" -> cn.shiwen.core.EvidenceGap.message
            "incomplete_check",
            "unverified_sources",
            "hint_too_direct" -> "原句、提示或换题未通过核对，未保存。"
            else ->
                when (c.responseCode) {
                    401,
                    403 -> "访问口令无效。若电脑已重启，请用新的连接码。"
                    404 -> "网关地址不正确或版本较旧。"
                    429 -> "请求过于频繁，请稍后手动再试。"
                    503,
                    504 -> "模型暂时不可用或已超时。可以继续本机学习。"
                    else -> "服务未返回可用结果，内容不会自动重发。"
                }
        }
    }

    private suspend fun post(address: String, path: String, token: String?, body: String): String =
        withContext(Dispatchers.IO) {
            val endpoint = Tutor.endpoint(address)
            val c = URL("$endpoint/v1/$path").openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 10_000
                c.readTimeout = if (path == "help") 95_000 else 10_000
                c.requestMethod = "POST"
                c.useCaches = false
                c.setRequestProperty("Accept", "application/json")
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (token != null) {
                    require(Tutor.validToken(token))
                    c.setRequestProperty("Authorization", "Bearer $token")
                }
                val payload = body.toByteArray()
                c.doOutput = true
                c.setFixedLengthStreamingMode(payload.size)
                c.outputStream.use { it.write(payload) }
                if (c.responseCode != 200) throw GatewayError(message(c))
                c.inputStream.use { it.limited(32 * 1024) }.decodeToString()
            } finally {
                c.disconnect()
            }
        }

    suspend fun connect(address: String, secret: String): GatewayInfo {
        val endpoint = Tutor.endpoint(address)
        val pairing = secret.matches(Regex("[0-9]{8}"))
        val result =
            if (pairing) {
                if (!endpoint.matches(Regex("http://127[.]0[.]0[.]1:[0-9]+")))
                    throw GatewayError("连接码仅限 USB 转发到本机端口。")
                post(endpoint, "pair", null, wire.encodeToString(mapOf("code" to secret)))
            } else {
                require(Tutor.validToken(secret))
                post(endpoint, "status", secret, "{}")
            }
        return wire.decodeFromString<GatewayInfo>(result).verify(pairing).let {
            if (pairing) it else it.copy(token = secret)
        }
    }

    suspend fun ask(profile: Profile, request: Request): Reply {
        require(profile.enabled && Tutor.validToken(profile.token))
        val sent = request.copy(target = profile.modelTarget.ifBlank { null })
        val result = post(profile.gateway, "help", profile.token, wire.encodeToString(sent))
        val reply = wire.decodeFromString<Reply>(result)
        if (!Tutor.validate(sent, reply)) throw GatewayError("回应的引用或格式不符合要求，未写入记录。")
        return reply
    }
}
