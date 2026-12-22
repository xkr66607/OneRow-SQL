package cn.shiwen.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import cn.shiwen.core.*
import java.io.File
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

internal const val VIDEO_TIME = 120 * 60 * 1000L
internal const val VIDEO_RESERVE = 96 * 1024 * 1024L
internal const val VIDEO_RATE = 1_350_000
internal const val VIDEO_SEGMENT_BYTES = 24L * 1024 * 1024
private const val PIECE = 256 * 1024
private const val MANIFEST = "class-video/"
private const val FILM = "class-footage/"
private const val STILL = "class-still/"

@Serializable
data class VideoSegment(
    val id: String = uid(),
    val audio: Boolean,
    val duration: Long = 0,
    val bytes: Long = 0,
    val reason: String = "",
    val sealed: Boolean = false,
    val capturedMs: Long? = null,
) {
    // The camera, audio encoder and file rollover events can run on different clocks.
    val timingDifference: Long
        get() = kotlin.math.abs((capturedMs ?: duration) - duration)

    fun align(mark: VideoBookmark): VideoBookmark {
        val wall = capturedMs ?: return mark
        if (mark.part != id || wall <= 0 || duration <= 0 || mark.capturedAt != null) return mark
        // Preserve original timestamps. This is an estimate, not frame-accurate synchronization.
        val projected =
            if (timingDifference < 1000) mark.at
            else Math.round(mark.at.toDouble() / wall * duration)
        val play = projected.coerceIn(0L, duration - 1)
        return mark.copy(capturedAt = mark.at, at = play, frame = play)
    }
}

@Serializable
data class VideoBookmark(
    val part: String,
    val at: Long,
    val type: String,
    val page: Int,
    val note: String,
    val id: String = uid(),
    val frame: Long = at,
    val range: Clip? = null,
    val muted: Boolean = false,
    val board: String = "",
    val caption: String = "",
    val entries: List<String> = emptyList(),
    val capturedAt: Long? = null,
    val box: Box? = null,
) {
    fun window(duration: Long): Clip {
        val center = minOf(at, duration)
        val end = minOf(range?.end ?: (center + 30000), duration).coerceAtLeast(1)
        return Clip((range?.start ?: (center - 60000)).coerceIn(0, end - 1), end)
    }
}

@Serializable
data class VideoLecture(
    val title: String,
    val id: String = uid(),
    val created: Long = now(),
    val rev: Int = 0,
    val ended: Boolean = false,
    val parts: List<VideoSegment> = emptyList(),
    val marks: List<VideoBookmark> = emptyList(),
) {
    val duration: Long
        get() = parts.sumOf { it.duration }

    val capturedMs: Long
        get() = parts.sumOf { it.capturedMs ?: it.duration }

    val timingWarning: Boolean
        get() =
            kotlin.math.abs(duration - capturedMs) >= 1000 ||
                parts.any { it.timingDifference >= 1000 }

    fun offset(part: String) = parts.takeWhile { it.id != part }.sumOf { it.duration }

    fun time(b: VideoBookmark) = offset(b.part) + b.at

    fun withMark(b: VideoBookmark) =
        copy(
            marks = (marks.filterNot { it.id == b.id } + b).sortedBy { time(it) },
        )

    fun validate() {
        require(rev >= 0 && title.length in 1..60 && marks.size <= 500 && parts.size <= 500)
        require(
            parts.distinctBy { it.id }.size == parts.size &&
                marks.distinctBy { it.id }.size == marks.size,
        )
        require(parts.all { it.duration >= 0 && it.bytes >= 0 && (it.capturedMs ?: 0) >= 0 })
        require(
            marks.all { m ->
                parts.any { it.id == m.part } &&
                    m.at >= 0 &&
                    (m.capturedAt ?: 0) >= 0 &&
                    m.frame >= 0 &&
                    m.box?.valid() != false &&
                    m.page in 0..9999 &&
                    m.type in listOf("疑问", "重点", "作业", "画面变化", "补记") &&
                    m.note.length <= 600 &&
                    m.board.length <= 3000 &&
                    m.caption.length <= 5000 &&
                    m.entries.size <= 80
            },
        )
        (parts.map { it.id } + marks.map { it.id } + id).forEach {
            require(UUID.fromString(it).toString() == it)
        }
    }
}

/**
 * Only the active segment needs a seekable, private no-backup file for MediaRecorder. Closed MP4s
 * are sealed using the notebook's existing vault. No video enters notebook exports or expands to a
 * single large byte array.
 */
class VideoArchive(private val db: Vault, context: Context) {
    // Android's app sandbox may be exposed through /data/user/0 or its /data/data alias.
    private val root =
        File(
            context.applicationContext.noBackupFilesDir.canonicalFile,
            "class-video-v1" + db.fileScope,
        )

    companion object {
        private val guard = Mutex()
        private val active = mutableSetOf<String>()
    }

    internal fun raw(section: VideoSegment): File {
        require(UUID.fromString(section.id).toString() == section.id)
        check(root.isDirectory || root.mkdirs())
        val file = File(root, section.id + ".mp4")
        check(
            file.canonicalFile.parentFile == root.canonicalFile &&
                file.canonicalFile == file.absoluteFile,
        )
        return file
    }

    private fun keys() =
        db.readableDatabase
            .rawQuery(
                "SELECT id FROM media WHERE part=0 AND id LIKE ?",
                arrayOf(MANIFEST + "%"),
            )
            .use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0).removePrefix(MANIFEST)) }
            }

    private fun row(id: String): VideoLecture =
        codec.decodeFromString<VideoLecture>(db.read(MANIFEST + id).decodeToString()).also {
            check(it.id == id)
            it.validate()
        }

    private fun put(v: VideoLecture) {
        v.validate()
        db.eraseMedia(MANIFEST + v.id)
        db.store(MANIFEST + v.id, codec.encodeToString(v).encodeToByteArray())
    }

    private fun removeRaw(f: File) {
        check(f.canonicalFile == f.absoluteFile && f.canonicalFile.parentFile == root.canonicalFile)
        check(!f.exists() || f.delete())
    }

    private fun finalizeOne(before: VideoLecture, part: VideoSegment): VideoLecture {
        val file = raw(part)
        if (part.sealed) {
            if (file.exists()) removeRaw(file)
            return before
        }
        val duration = runCatching {
            val metadata = MediaMetadataRetriever()
            try {
                metadata.setDataSource(file.absolutePath)
                metadata
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
            } finally {
                metadata.release()
            }
        }
            .getOrNull()
        val length = file.length()
        val end =
            part.copy(
                bytes = length,
                sealed = true,
                duration = duration?.takeIf { it > 0 } ?: part.duration,
                reason =
                    when {
                        duration == null || duration <= 0 -> "末段不完整，请核对已存画面"
                        part.reason.isBlank() -> "意外中断，已找回"
                        else -> part.reason
                    },
            )
        val after =
            before.copy(
                rev = before.rev + 1,
                parts = before.parts.map { if (it.id == part.id) end else it },
                marks = before.marks.map { end.align(it) },
            )
        db.transaction {
            db.eraseMedia(FILM + part.id)
            if (length > 0)
                file.inputStream().buffered().use { stream ->
                    var index = 0
                    var total = 0L
                    while (total < length) {
                        val block = ByteArray(minOf(PIECE.toLong(), length - total).toInt())
                        var count = 0
                        while (count < block.size) {
                            val n = stream.read(block, count, block.size - count)
                            check(n > 0)
                            count += n
                        }
                        db.part(FILM + part.id, index++, block)
                        total += block.size
                    }
                }
            put(after)
        }
        removeRaw(file)
        return after
    }

    private suspend fun <T> lock(action: suspend () -> T) =
        withContext(Dispatchers.IO) { guard.withLock { action() } }

    suspend fun list(): List<VideoLecture> = lock {
        keys()
            .map { key ->
                var v = row(key)
                if (key !in active)
                    for (p in v.parts) {
                        if (!p.sealed || raw(p).exists()) v = finalizeOne(v, p)
                    }
                v
            }
            .sortedByDescending { it.created }
    }

    internal suspend fun begin(base: VideoLecture, part: VideoSegment): VideoLecture = lock {
        check(active.isEmpty())
        val pending = base.copy(ended = false, rev = base.rev + 1, parts = base.parts + part)
        db.transaction {
            if (base.rev > 0) check(row(base.id).rev == base.rev) else check(base.id !in keys())
            put(pending)
        }
        active.add(base.id)
        pending
    }

    internal suspend fun update(
        current: VideoLecture,
        frame: Pair<String, ByteArray>? = null,
        remove: String? = null,
    ): VideoLecture = lock {
        val next = current.copy(rev = current.rev + 1)
        db.transaction {
            val before = row(current.id)
            check(before.rev == current.rev)
            if (frame != null) {
                check(next.marks.any { it.id == frame.first })
                db.eraseMedia(STILL + frame.first)
                db.store(STILL + frame.first, frame.second)
            }
            if (remove != null) {
                check(before.marks.any { it.id == remove } && next.marks.none { it.id == remove })
                db.eraseMedia(STILL + remove)
            }
            put(next)
        }
        next
    }

    internal suspend fun finish(id: String): VideoLecture = lock {
        try {
            var v = row(id)
            for (part in v.parts) if (!part.sealed) v = finalizeOne(v, part)
            v
        } finally {
            active.remove(id)
        }
    }

    private suspend fun deleteRows(
        rows: List<VideoLecture>,
        all: Boolean = false,
        removeNotes: suspend () -> Unit = {},
    ) {
        check(active.isEmpty())
        // Validate every reviewed revision before deleting any derivative or temporary file.
        val reviewed = rows.map { it.id }.toSet()
        check(reviewed.size == rows.size && (!all || keys().toSet() == reviewed))
        val current = rows.map { v -> row(v.id).also { check(it.rev == v.rev) } }
        removeNotes()
        for (v in current) for (p in v.parts) removeRaw(raw(p))
        db.transaction {
            for (v in current) {
                db.eraseMedia(MANIFEST + v.id)
                for (p in v.parts) db.eraseMedia(FILM + p.id)
                for (m in v.marks) db.eraseMedia(STILL + m.id)
            }
        }
    }

    internal suspend fun deleteReviewed(
        rows: List<VideoLecture>,
        all: Boolean,
        removeNotes: suspend () -> Unit,
    ) = lock { deleteRows(rows, all, removeNotes) }

    suspend fun delete(video: VideoLecture) = lock { deleteRows(listOf(video)) }

    suspend fun deleteAll() = lock { deleteRows(keys().map(::row)) }

    internal suspend fun image(mark: VideoBookmark, small: Boolean = false): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = db.read(STILL + mark.id)
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply {
                        inSampleSize = if (small) 4 else 1
                    },
                )
            }
                .getOrNull()
        }

    internal fun source(part: VideoSegment): MediaDataSource {
        require(part.sealed && part.bytes > 0)
        return object : MediaDataSource() {
            private var index = -1
            private var cache = ByteArray(0)
            private var closed = false

            override fun getSize() = part.bytes

            @Synchronized
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                if (closed || position < 0 || position >= part.bytes) return -1
                val length = minOf(size.toLong(), part.bytes - position).toInt()
                var read = 0
                while (read < length) {
                    val at = position + read
                    val i = (at / PIECE).toInt()
                    if (i != index) {
                        cache.fill(0)
                        cache = db.read(FILM + part.id, i, i + 1)
                        index = i
                    }
                    val start = (at % PIECE).toInt()
                    val n = minOf(cache.size - start, length - read)
                    check(n > 0)
                    cache.copyInto(buffer, offset + read, start, start + n)
                    read += n
                }
                return length
            }

            @Synchronized
            override fun close() {
                closed = true
                cache.fill(0)
            }
        }
    }

    internal suspend fun retrieve(part: VideoSegment, at: Long): Bitmap =
        withContext(Dispatchers.IO) {
            source(part).use { data ->
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(data)
                    checkNotNull(
                        retriever.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST),
                    )
                } finally {
                    retriever.release()
                }
            }
        }

    internal suspend fun export(part: VideoSegment, stream: OutputStream) =
        withContext(Dispatchers.IO) {
            source(part).use { data ->
                val block = ByteArray(PIECE)
                var offset = 0L
                while (offset < part.bytes) {
                    val count = data.readAt(offset, block, 0, PIECE)
                    check(count > 0)
                    stream.write(block, 0, count)
                    offset += count
                }
                stream.flush()
            }
        }
}
