package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.shiwen.core.*
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Local fixture. The temporary session never writes a credential to the profile. */
@RunWith(AndroidJUnit4::class)
class ModelRetryFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    private fun node(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        val nodes = app.onAllNodes(matcher)
        app.waitUntil(14000) { nodes.fetchSemanticsNodes().isNotEmpty() }
        return nodes.onFirst()
    }

    private fun hit(label: String) =
        app.tapVisible(node(hasText(label) and hasClickAction()), label)

    private fun toggle(id: String) =
        app.tapVisible(node(hasContentDescription(id) and hasClickAction()), id)

    private fun respond(server: ServerSocket, fail: Boolean): Request =
        server.accept().use { peer ->
            peer.soTimeout = 5000
            val input = DataInputStream(peer.getInputStream().buffered())
            val header = StringBuilder()
            while (!header.endsWith("\r\n\r\n")) {
                check(header.length < 8192)
                header.append(input.readUnsignedByte().toChar())
            }
            check(header.startsWith("POST /v1/help "))
            val n = Regex("(?i)content-length: *(\\d+)").find(header)!!.groupValues[1].toInt()
            require(n in 1..12000)
            val bytes = ByteArray(n)
            input.readFully(bytes)
            val request = codec.decodeFromString<Request>(bytes.decodeToString())
            val status = if (fail) "504 Gateway Timeout" else "200 OK"
            val body =
                if (fail) """{"error":"timeout"}"""
                else """{"provider":"模拟服务","answer":"请核对质量单位。","citations":["S1"]}"""
            val response = body.toByteArray()
            val out = peer.getOutputStream()
            out.write(
                ("HTTP/1.1 $status\r\nContent-Type: application/json\r\n" +
                        "Content-Length: " +
                        response.size +
                        "\r\nConnection: close\r\n\r\n")
                    .toByteArray(),
            )
            out.write(response)
            out.flush()
            request
        }

    @Test
    fun failedSelectionRemainsScopedUntilSuccess() {
        Assume.assumeTrue(Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"))
        val vm = app.runOnIdle { ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(14000) { vm.contentReady && vm.store.ready.value }
        val store = vm.store
        val original = store.shelf.value
        Assume.assumeTrue(
            vm.studio == null &&
                !original.profile.enabled &&
                original.profile.token.isEmpty() &&
                original.receipts.size <= 198 &&
                !LectureService.state.value.busy,
        )
        val entry =
            Entry(
                question = "这三次质量记录如何比较？",
                source = "甲的质量是 20 克。乙的质量是 23 克。丙的质量待核对。",
            )
        val address = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 2, address).use { server ->
            server.soTimeout = 30000
            val identity = StudioUser(uid(), "fixture", "测试学员", uid(), "", emptyList(), emptyList())
            val session =
                StudioSession(
                    StudioClient("http://127.0.0.1:" + server.localPort, HandoffLock.create()),
                    identity,
                )
            session.attachedModel = GatewayInfo("Ollama", "local-test", listOf("hint"))
            val worker = Executors.newSingleThreadExecutor()
            try {
                runBlocking { store.insert(entry) }
                app.runOnIdle {
                    vm.studio = session
                    vm.go(Place.TALK, entry.id)
                }
                hit("模型问答")
                hit("预览发送范围")
                toggle("S3")
                val calls =
                    worker.submit<List<Request>> {
                        listOf(respond(server, true), respond(server, false))
                    }
                hit("发送一次")
                node(hasText("重试前请核对选句", substring = true))
                assertTrue(store.shelf.value.entry(entry.id)!!.chat.isEmpty())
                hit("预览发送范围")
                node(hasText("重试时仅预选", substring = true))
                toggle("S1")
                toggle("S2")
                node(hasText("发送一次") and hasClickAction()).assertIsNotEnabled()
                toggle("S1")
                hit("发送一次")
                app.waitUntil(14000) { store.shelf.value.entry(entry.id)?.chat?.size == 2 }
                val (one, two) = calls.get(5, TimeUnit.SECONDS)
                assertEquals(entry.question, one.question)
                assertEquals(one.question, two.question)
                assertEquals(setOf("S1", "S2"), one.sources.map { it.id }.toSet())
                assertEquals(listOf("S1"), two.sources.map { it.id })
                assertEquals(2, store.shelf.value.receipts.count { it.entry == entry.id })
                val field = node(hasSetTextAction())
                field.performScrollTo().performTextReplacement("再比较这三次质量？")
                hit("预览发送范围")
                app.onAllNodes(hasText("重试时仅预选", substring = true)).assertCountEquals(0)
                toggle("S1")
                node(hasText("发送一次") and hasClickAction()).assertIsEnabled()
                hit("取消")
            } finally {
                server.close()
                worker.shutdownNow()
                app.runOnIdle {
                    vm.home()
                    if (vm.studio === session) vm.studio = null
                }
                runBlocking { store.delete(entry.id) }
                assertEquals(original.profile, store.shelf.value.profile)
                assertEquals(original.receipts, store.shelf.value.receipts)
            }
        }
    }
}
