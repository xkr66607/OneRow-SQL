package cn.shiwen.study

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import cn.shiwen.core.PrintablePaper
import java.io.ByteArrayInputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

const val PowerPointMime =
    "application/vnd.openxmlformats-officedocument.presentationml.presentation"
private const val Origin = "https://paper.shiwen.invalid"
private const val MaxEncoded = 8 * 1024 * 1024
private const val TooLarge = "演示较长，请分段导出。每份至多 120 页、6 MB。"
private const val Failed = "未能生成 PowerPoint，请检查系统浏览器组件或使用报告。"

private fun PrintablePaper.payload() =
    JSONObject()
        .put("title", title)
        .put("author", author)
        .put("audience", audience)
        .put("notes", JSONArray(notes))
        .put("citations", JSONArray(citations))
        .put(
            "parts",
            JSONArray(
                parts.map { part ->
                    JSONObject()
                        .put("number", part.number)
                        .put("title", part.title.substringAfter("　"))
                        .put("lines", JSONArray(part.lines))
                        .put("speech", part.speech)
                        .put("references", JSONArray(part.references))
                },
            ),
        )
        .toString()

// No view is attached to the activity. The page is a blank document, scripts come from the
// installed APK and only one message port receives bytes. User content is sent as data and
// cannot be interpolated into the HTML or the JavaScript program.
@SuppressLint("SetJavaScriptEnabled")
internal suspend fun PrintablePaper.powerPoint(ctx: Context): ByteArray =
    withContext(Dispatchers.IO) {
        val packet = payload()
        require(packet.length <= 96000) { TooLarge }
        val code =
            listOf("pptx.vendor.js", "powerpoint.js").joinToString("\n") {
                ctx.assets.open("research/$it").bufferedReader().use { file -> file.readText() }
            }
        val data =
            withContext(Dispatchers.Main.immediate) {
                val result = CompletableDeferred<String>()
                fun fail(msg: String = Failed) {
                    result.completeExceptionally(IllegalStateException(msg))
                }
                val view = WebView(ctx)
                var port: WebMessagePort? = null
                var loaded = false
                val chunks = StringBuilder()
                try {
                    view.settings.apply {
                        javaScriptEnabled = true
                        blockNetworkLoads = true
                        allowFileAccess = false
                        allowContentAccess = false
                        domStorageEnabled = false
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        javaScriptCanOpenWindowsAutomatically = false
                    }
                    view.webViewClient =
                        object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView,
                                request: WebResourceRequest,
                            ) =
                                WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    ByteArrayInputStream(byteArrayOf()),
                                )

                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ) = true

                            override fun onRenderProcessGone(
                                view: WebView,
                                detail: RenderProcessGoneDetail,
                            ): Boolean {
                                fail()
                                return true
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                if (loaded || !result.isActive) return
                                loaded = true
                                if (url != "$Origin/") return fail()
                                runCatching {
                                    view.evaluateJavascript(
                                        code + "\n;typeof PptxGenJS === 'function'",
                                    ) { ready ->
                                        if (!result.isActive) return@evaluateJavascript
                                        if (ready != "true") return@evaluateJavascript fail()
                                        runCatching {
                                            val channels = view.createWebMessageChannel()
                                            port = channels[0]
                                            channels[0].setWebMessageCallback(
                                                object : WebMessagePort.WebMessageCallback() {
                                                    override fun onMessage(
                                                        channel: WebMessagePort,
                                                        message: WebMessage,
                                                    ) {
                                                        if (!result.isActive) return
                                                        val payload = message.data
                                                        when {
                                                            payload == "limit" -> fail(TooLarge)
                                                            payload == "breaks" ->
                                                                fail("请减少标题中的换行，再导出。")
                                                            payload == "done" &&
                                                                chunks.isNotEmpty() ->
                                                                result.complete(chunks.toString())
                                                            payload.isNullOrEmpty() ||
                                                                payload == "error" ||
                                                                payload == "done" -> fail()
                                                            payload.length > 32768 ||
                                                                chunks.length + payload.length >
                                                                    MaxEncoded -> fail(TooLarge)
                                                            else -> chunks.append(payload)
                                                        }
                                                    }
                                                },
                                            )
                                            view.postWebMessage(
                                                WebMessage(packet, arrayOf(channels[1])),
                                                Uri.parse(Origin),
                                            )
                                        }
                                            .onFailure { fail() }
                                    }
                                }
                                    .onFailure { fail() }
                            }
                        }
                    view.loadDataWithBaseURL(
                        "$Origin/",
                        """<!DOCTYPE html><meta http-equiv="Content-Security-Policy" content="default-src 'none'">""",
                        "text/html",
                        "utf-8",
                        null,
                    )
                    withTimeoutOrNull(30000L) { result.await() } ?: error("生成超时，请分段导出。")
                } finally {
                    result.cancel()
                    runCatching { port?.close() }
                    view.destroy()
                }
            }
        Base64.decode(data, Base64.NO_WRAP).also { bytes ->
            check(
                bytes.size in 4096..(6 * 1024 * 1024) &&
                    bytes[0] == 80.toByte() &&
                    bytes[1] == 75.toByte(),
            ) {
                Failed
            }
        }
    }
