package cn.shiwen.study

import android.content.Context
import android.net.Uri
import cn.shiwen.core.*
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
internal data class StatusBook(
    val revision: String = "",
    val rows: List<WatchedPaper> = emptyList(),
)

/**
 * Separate sealed, device-only records. No shelf links, original text, URL access tokens or session
 * credentials.
 */
internal class StatusVault(private val db: Vault, owner: String, project: String) {
    private val key =
        "private-doi/" +
            MessageDigest.getInstance("SHA-256")
                .digest((owner + "\n" + project).encodeToByteArray())
                .joinToString("") { "%02x".format(it) }

    private fun current(): StatusBook {
        val exists =
            db.readableDatabase
                .rawQuery("SELECT 1 FROM media WHERE id=? LIMIT 1", arrayOf(key))
                .use { it.moveToFirst() }
        return if (exists) codec.decodeFromString<StatusBook>(db.read(key).decodeToString())
        else StatusBook()
    }

    suspend fun read(): StatusBook =
        withContext(Dispatchers.IO) {
            var r = StatusBook()
            db.transaction { r = current() }
            r
        }

    suspend fun write(previous: StatusBook, rows: List<WatchedPaper>): StatusBook =
        withContext(Dispatchers.IO) {
            require(rows.size <= PaperStatus.MAX && rows.distinctBy { it.key }.size == rows.size)
            val next = StatusBook(if (rows.isEmpty()) "" else uid(), rows)
            val raw = codec.encodeToString(next).encodeToByteArray()
            val job = currentCoroutineContext()
            db.transaction {
                job.ensureActive()
                require(previous.revision == current().revision) { "本机记录已变更，请重新打开对照页。" }
                db.eraseMedia(key)
                if (rows.isNotEmpty()) db.store(key, raw)
                job.ensureActive()
            }
            next
        }
}

private fun InputStream.paperBytes(): ByteArray =
    try {
        limited(PaperStatus.LIMIT)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException(PaperStatus.SIZE)
    }

internal suspend fun importStatus(ctx: Context, uri: Uri, doi: String): PaperFacts =
    withContext(Dispatchers.IO) {
        require(uri.scheme == "content" && uri.authority != ctx.packageName + ".camera") {
            PaperStatus.FORMAT
        }
        val raw =
            ctx.contentResolver.openInputStream(uri)?.use { it.paperBytes() }
                ?: throw IllegalArgumentException(PaperStatus.FORMAT)
        PaperStatus.parse(raw, doi)
    }

private val soleLookup = Mutex()

/**
 * Avoid following endpoint redirects or arbitrary metadata links. Cancellation closes the active
 * connection.
 */
internal suspend fun onlinePaper(doi: String): PaperFacts = soleLookup.withLock {
    withTimeout(12000L) {
        val url = PaperStatus.url(doi)
        suspendCancellableCoroutine<PaperFacts> { pending ->
            val conn = URL(url).openConnection() as HttpsURLConnection
            pending.invokeOnCancellation {
                Dispatchers.IO.dispatch(
                    EmptyCoroutineContext,
                    Runnable { runCatching { conn.disconnect() } },
                )
            }
            Dispatchers.IO.dispatch(
                EmptyCoroutineContext,
                Runnable {
                    val result = runCatching {
                        try {
                            conn.instanceFollowRedirects = false
                            conn.useCaches = false
                            conn.connectTimeout = 6500
                            conn.readTimeout = 8500
                            conn.requestMethod = "GET"
                            conn.setRequestProperty("Accept", "application/json")
                            conn.setRequestProperty("Accept-Encoding", "identity")
                            conn.setRequestProperty(
                                "User-Agent",
                                "ShiwenStudy/1.0 (public DOI verification)",
                            )
                            if (!pending.isActive) throw CancellationException()
                            when (conn.responseCode) {
                                404 -> throw IllegalArgumentException(PaperStatus.MISSING)
                                429,
                                403 -> throw IllegalArgumentException(PaperStatus.RATE)
                                200 -> Unit
                                else -> throw IllegalArgumentException(PaperStatus.TIMEOUT)
                            }
                            require(
                                conn.url.toString() == url &&
                                    conn.contentType
                                        .orEmpty()
                                        .substringBefore(';')
                                        .trim()
                                        .equals("application/json", true),
                            ) {
                                PaperStatus.FORMAT
                            }
                            require(conn.contentLengthLong <= PaperStatus.LIMIT) {
                                PaperStatus.SIZE
                            }
                            val data = conn.inputStream.use { it.paperBytes() }
                            if (!pending.isActive) throw CancellationException()
                            PaperStatus.parse(data, doi)
                        } finally {
                            conn.disconnect()
                        }
                    }
                    if (pending.isActive) pending.resumeWith(result)
                },
            )
        }
    }
}
