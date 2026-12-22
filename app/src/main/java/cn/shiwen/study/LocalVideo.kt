package cn.shiwen.study

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import cn.shiwen.core.CaptionLine
import cn.shiwen.core.Footage
import cn.shiwen.core.SectionTime
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Read only a URI granted via the Android document picker. No network URLs. */
object LocalVideo {
    suspend fun open(ctx: Context, uri: Uri, onBytes: (Long) -> Unit = {}): Footage =
        withContext(Dispatchers.IO) {
            require(uri.scheme == "content")
            val cr = ctx.contentResolver
            val title =
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            val md = MessageDigest.getInstance("SHA-256")
            val leaf = MessageDigest.getInstance("SHA-256")
            val bytes = ByteArray(2 * 1024 * 1024)
            var size = 0L
            checkNotNull(cr.openInputStream(uri)).buffered().use { stream ->
                while (true) {
                    ensureActive()
                    var count = 0
                    while (count < bytes.size) {
                        val n = stream.read(bytes, count, bytes.size - count)
                        if (n < 0) break
                        require(n > 0)
                        count += n
                    }
                    if (count == 0) break
                    size += count
                    require(size <= 4294967296L)
                    leaf.update(bytes, 0, count)
                    md.update(leaf.digest())
                    onBytes(size)
                }
            }
            val digest =
                md.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
            val r = MediaMetadataRetriever()
            val duration =
                try {
                    r.setDataSource(ctx, uri)
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                        ?: 0
                } finally {
                    r.release()
                }
            Footage(
                title.orEmpty().ifBlank { "本机课程" }.take(180),
                uri.toString(),
                digest,
                duration,
                size,
            )
        }

    fun remember(ctx: Context, uri: Uri) = runCatching {
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
        .isSuccess

    fun release(ctx: Context, uri: Uri) {
        runCatching {
            ctx.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    private fun pcm(
        attach: MediaExtractor.() -> Unit,
        range: SectionTime,
        check: () -> Unit,
        report: (Int) -> Unit,
    ): ByteArray {
        require(range.length in 1..600000L)
        val samples = ByteArray(range.length.toInt() * 32)
        val ext = MediaExtractor()
        try {
            ext.attach()
            val audio =
                (0 until ext.trackCount).firstOrNull {
                    ext.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") ==
                        true
                } ?: error("未找到可用音轨")
            ext.selectTrack(audio)
            val fmt = ext.getTrackFormat(audio)
            val codec =
                MediaCodec.createDecoderByType(checkNotNull(fmt.getString(MediaFormat.KEY_MIME)))
            try {
                codec.configure(fmt, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                ext.seekTo(range.start * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                var ended = false
                var format = fmt
                var idle = 0
                var progress = 0
                while (true) {
                    check()
                    if (!ended) {
                        val i = codec.dequeueInputBuffer(10000)
                        if (i >= 0) {
                            val input = checkNotNull(codec.getInputBuffer(i))
                            input.clear()
                            val time = ext.sampleTime
                            val length =
                                if (time < 0 || time >= range.end * 1000) -1
                                else ext.readSampleData(input, 0)
                            if (length < 0) {
                                codec.queueInputBuffer(
                                    i,
                                    0,
                                    0,
                                    0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                ended = true
                            } else {
                                codec.queueInputBuffer(i, 0, length, time, 0)
                                ext.advance()
                                idle = 0
                            }
                        }
                    }
                    when (val index = codec.dequeueOutputBuffer(info, 10000)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> format = codec.outputFormat
                        MediaCodec.INFO_TRY_AGAIN_LATER -> require(++idle < 700)
                        else ->
                            if (index >= 0) {
                                idle = 0
                                try {
                                    if (info.size > 0) {
                                        val raw =
                                            checkNotNull(codec.getOutputBuffer(index))
                                                .order(ByteOrder.LITTLE_ENDIAN)
                                        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                        val channels =
                                            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                        val encoding =
                                            if (format.containsKey(MediaFormat.KEY_PCM_ENCODING))
                                                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                            else AudioFormat.ENCODING_PCM_16BIT
                                        require(
                                            encoding == AudioFormat.ENCODING_PCM_16BIT ||
                                                encoding == AudioFormat.ENCODING_PCM_FLOAT,
                                        )
                                        require(rate in 6000..384000 && channels in 1..32)
                                        val width =
                                            if (encoding == AudioFormat.ENCODING_PCM_16BIT) 2 else 4
                                        val frames = info.size / (channels * width)
                                        val zero =
                                            (info.presentationTimeUs - range.start * 1000) /
                                                1000000.0
                                        val first = maxOf(0, (zero * 16000).roundToInt())
                                        val last =
                                            minOf(
                                                samples.size / 2,
                                                ((zero + frames.toDouble() / rate) * 16000)
                                                    .roundToInt(),
                                            )
                                        if (frames > 0)
                                            for (n in first until last) {
                                                val value =
                                                    ((n / 16000.0 - zero) * rate)
                                                        .roundToInt()
                                                        .coerceIn(0, frames - 1)
                                                var sum = 0L
                                                for (channel in 0 until channels) {
                                                    val k =
                                                        info.offset +
                                                            (value * channels + channel) * width
                                                    sum +=
                                                        if (width == 2) raw.getShort(k).toInt()
                                                        else
                                                            (raw.getFloat(k).coerceIn(-1f, 1f) *
                                                                    32767)
                                                                .toInt()
                                                }
                                                val v = (sum / channels).toInt()
                                                samples[n * 2] = v.toByte()
                                                samples[n * 2 + 1] = (v shr 8).toByte()
                                            }
                                        val next = (last.toLong() * 60 / samples.size).toInt()
                                        if (next > progress) {
                                            progress = next
                                            report(next)
                                        }
                                    }
                                } finally {
                                    codec.releaseOutputBuffer(index, false)
                                }
                                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                            }
                    }
                }
            } finally {
                codec.release()
            }
        } finally {
            ext.release()
        }
        return samples
    }

    suspend fun captions(
        ctx: Context,
        uri: Uri,
        range: SectionTime,
        report: (Int) -> Unit = {},
    ): List<CaptionLine> {
        require(uri.scheme == "content")
        return recognizeTrack(ctx, range, report) { setDataSource(ctx, uri, null) }
    }

    internal suspend fun captions(
        ctx: Context,
        source: android.media.MediaDataSource,
        range: SectionTime,
        report: (Int) -> Unit = {},
    ): List<CaptionLine> = recognizeTrack(ctx, range, report) { setDataSource(source) }

    private suspend fun recognizeTrack(
        ctx: Context,
        range: SectionTime,
        report: (Int) -> Unit,
        attach: MediaExtractor.() -> Unit,
    ): List<CaptionLine> =
        withContext(Dispatchers.IO) {
            val data = pcm(attach, range, { ensureActive() }, report)
            val out = mutableListOf<CaptionLine>()
            val part = StringBuilder()
            var start = 0L
            var end = 0L
            var length = 0
            fun close() {
                if (part.isNotBlank() && end > start && start < range.end) {
                    out +=
                        CaptionLine(
                            SectionTime(start, minOf(end, range.end)),
                            part.toString(),
                            "转写",
                        )
                }
                length = 0
                part.clear()
            }
            fun parse(raw: String) {
                val words = JSONObject(raw).optJSONArray("result") ?: return
                for (i in 0 until words.length()) {
                    val w = words.getJSONObject(i)
                    val a =
                        maxOf(
                            range.start,
                            range.start + (w.getDouble("start") * 1000).roundToLong(),
                        )
                    val b = range.start + (w.getDouble("end") * 1000).roundToLong()
                    if (part.isNotEmpty() && (a - end >= 560 || b - start > 6800 || length >= 23))
                        close()
                    if (part.isEmpty()) start = a
                    end = b
                    part.append(w.getString("word"))
                    length++
                }
            }
            ensureActive()
            LocalMedia.withSpeech(ctx) { recognizer ->
                recognizer.setWords(true)
                var last = 30
                for (i in data.indices step 32000) {
                    ensureActive()
                    val item = data.copyOfRange(i, minOf(i + 32000, data.size))
                    if (recognizer.acceptWaveForm(item, item.size)) parse(recognizer.result)
                    val status = 30 + (i.toLong() * 68 / data.size).toInt()
                    if (status > last) {
                        report(status)
                        last = status
                    }
                }
                parse(recognizer.finalResult)
            }
            close()
            require(out.isNotEmpty())
            out
        }
}
