package cn.shiwen.study

import cn.shiwen.core.*
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

class GatewayError(val messageForUser: String) : Exception()

object Gateway {
    suspend fun ask(profile: Profile, request: Request): Reply =
        withContext(Dispatchers.IO) {
            require(profile.enabled && profile.token.isNotEmpty())
            val endpoint = Tutor.endpoint(profile.gateway)
            val c = URL("$endpoint/v1/help").openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 10_000
                c.readTimeout = 95_000
                c.requestMethod = "POST"
                c.useCaches = false
                c.setRequestProperty("Accept", "application/json")
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.setRequestProperty("Authorization", "Bearer " + profile.token)
                val payload = codec.encodeToString(request).toByteArray()
                c.doOutput = true
                c.setFixedLengthStreamingMode(payload.size)
                c.outputStream.use { it.write(payload) }
                when (c.responseCode) {
                    200 -> Unit
                    401,
                    403 -> throw GatewayError("访问口令无效，请检查服务设置。")
                    429 -> throw GatewayError("请求过于频繁，请稍后手动再试。")
                    503,
                    504 -> throw GatewayError("模型暂时不可用或已超时。可以继续本机学习。")
                    else -> throw GatewayError("服务未返回可用结果，内容不会自动重发。")
                }
                val reply =
                    codec.decodeFromString<Reply>(
                        c.inputStream.use { it.limited(32 * 1024) }.decodeToString(),
                    )
                if (!Tutor.validate(request, reply)) throw GatewayError("回应的引用或格式不符合要求，未写入记录。")
                reply
            } finally {
                c.disconnect()
            }
        }
}
