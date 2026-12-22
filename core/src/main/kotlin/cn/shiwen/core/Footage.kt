package cn.shiwen.core

import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
data class SectionTime(val start: Long, val end: Long) {
    init {
        require(start >= 0 && end > start && end <= 86_400_000)
    }

    val length
        get() = end - start

    fun matches(ms: Long) = ms in start until end

    fun overlaps(x: SectionTime) = end > x.start && start < x.end

    val range
        get() = Footage.time(start) + " – " + Footage.time(end)
}

@Serializable data class MovieAnchor(val id: String, val digest: String, val range: SectionTime)

@Serializable
data class ShadowLink(val project: String, val span: SectionTime, val pending: Boolean = false)

@Serializable
data class CaptionLine(
    val range: SectionTime,
    val text: String,
    val source: String = "文件",
    val checked: Boolean = false,
    val translation: String = "",
    val shadow: ShadowLink? = null,
) {
    val body
        get() = if (translation.isBlank()) text else text + "\n" + translation

    val outdated
        get() = shadow != null && (shadow.pending || shadow.span != range)

    fun correct(source: String, second: String): CaptionLine {
        val changed = text != source.trim() || translation != second.trim()
        return copy(
            text = source.trim(),
            translation = second.trim(),
            checked = true,
            shadow = if (changed) shadow?.copy(pending = true) else shadow,
        )
    }

    init {
        require(text.isNotBlank() && text.length <= 1200 && translation.length <= 1200)
    }
}

@Serializable data class QuizCheck(val reply: String, val right: Boolean, val at: Long = now())

@Serializable
data class SegmentDraft(val note: String = "", val question: String = "", val answer: String = "") {
    val ready
        get() =
            question.isNotBlank() && answer.isNotBlank() ||
                note.isNotBlank() && question.isBlank() && answer.isBlank()
}

@Serializable
data class Bookmark(
    val span: SectionTime,
    val draft: SegmentDraft,
    val caption: String,
    val id: String = uid(),
    val tries: List<QuizCheck> = emptyList(),
) {
    fun mark(reply: String): Bookmark {
        require(
            reply.isNotBlank() &&
                draft.answer.isNotBlank() &&
                tries.size < 100 &&
                reply.length <= 1200,
        )
        fun normal(v: String) = Handbook.nfkc(v.trim()).replace(Regex("""\s+"""), " ")
        return copy(tries = tries + QuizCheck(reply, normal(reply) == normal(draft.answer)))
    }
}

@Serializable
data class Scene(val span: SectionTime, val name: String, val kind: String, val why: String)

@Serializable data class WatchList(val name: String, val rows: List<Scene>)

@Serializable
data class ComparisonTake(
    val other: String,
    val a: SectionTime,
    val b: SectionTime,
    val subject: String,
    val conditions: String,
    val observed: String,
    val next: String,
    val comparable: Boolean,
    val id: String = uid(),
    val at: Long = now(),
)

@Serializable
data class Footage(
    val title: String,
    val uri: String,
    val digest: String,
    val duration: Long,
    val bytes: Long,
    val id: String = uid(),
    val updated: Long = now(),
    val position: Long = 0L,
    val speed: Float = 1f,
    val shift: Long = 0,
    val window: SectionTime = SectionTime(0, minOf(duration, 20000)),
    val loop: Boolean = false,
    val stop: Boolean = false,
    val cues: List<CaptionLine> = emptyList(),
    val notes: List<Bookmark> = emptyList(),
    val lists: List<WatchList> = emptyList(),
    val draft: SegmentDraft = SegmentDraft(),
    val comparisons: List<ComparisonTake> = emptyList(),
) {
    init {
        require(
            duration in 300..86400000 &&
                bytes > 0 &&
                window.end <= duration &&
                position in 0..duration &&
                shift in -120_000..120_000,
        )
        require(
            cues.size <= 4500 && notes.size <= 500 && lists.size <= 50 && comparisons.size <= 200,
        )
    }

    // No source text is copied into the learner's project. Removing a film removes the link.
    fun bindVoice(index: Int, expected: CaptionLine, projectId: String): Footage {
        val c = timeline().single { it.first == index }.second
        require(c == expected && c.checked && projectId.isNotBlank())
        require(cues.none { it.shadow?.project == projectId } || c.shadow?.project == projectId)
        return copy(
            cues =
                cues.mapIndexed { i, v ->
                    if (i == index) v.copy(shadow = ShadowLink(projectId, c.range)) else v
                },
            position = c.range.start,
            window = c.range,
            stop = true,
            loop = false,
        )
    }

    fun timeline(): List<Pair<Int, CaptionLine>> = cues.mapIndexedNotNull { i, x ->
        val start = maxOf(0, x.range.start + shift)
        val end = minOf(duration, x.range.end + shift)
        if (end <= start) null else i to x.copy(range = SectionTime(start, end))
    }

    fun chapters(): List<Scene> {
        val lines = timeline().map { it.second }
        if (lines.isEmpty())
            return (0L until duration step 300000L).mapIndexed { i, start ->
                Scene(
                    SectionTime(start, minOf(start + 300000, duration)),
                    "时间段 " + (i + 1),
                    "时间",
                    "按 5 分钟划分",
                )
            }
        val result = mutableListOf<Scene>()
        fun marker(start: Long, name: String, kind: String, why: String) {
            val previous = result.lastOrNull()
            if (previous != null) {
                if (previous.span.start == start) result.removeAt(result.lastIndex)
                else
                    result[result.lastIndex] =
                        previous.copy(span = SectionTime(previous.span.start, start))
            }
            result.add(Scene(SectionTime(start, duration), name.take(76), kind, why))
        }
        marker(0, "开头", "时间", "第一条字幕之前")
        lines.forEachIndexed { i, x ->
            val type = kind(x.text)
            val prev = result.last()
            val start = if (i == 0 && x.range.start < 2000) 0 else x.range.start
            if (
                type != "" ||
                    i == 0 ||
                    prev.kind == "时间" &&
                        (start - prev.span.start >= 300000 ||
                            x.range.start - lines[i - 1].range.end > 24000)
            ) {
                marker(
                    start,
                    x.text,
                    type.ifEmpty { "时间" },
                    if (type == "") "按时间或停顿拆分" else "字幕出现「" + x.text.take(8) + "」",
                )
            }
        }
        return result
    }

    fun vtt() =
        "WEBVTT\n\n" +
            timeline().joinToString("\n\n") { (_, c) ->
                time(c.range.start, true) +
                    " --> " +
                    time(c.range.end, true) +
                    "\n" +
                    c.body
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                        .replace(Regex("\n+"), "\n")
            } +
            "\n"

    fun report() = buildString {
        appendLine(title + "　" + time(duration))
        appendLine("本机学习记录。字幕和个人摘记请对照原片，未含媒体文件。")
        chapters().forEach { appendLine(it.span.range + "　" + it.name) }
        notes.forEach {
            appendLine("\n" + it.span.range + "\n" + it.caption + "\n" + it.draft.note)
            if (it.draft.question.isNotBlank()) {
                appendLine("插题　" + it.draft.question + "\n本人参考　" + it.draft.answer)
                it.tries.forEach { q -> appendLine(q.reply + if (q.right) " · 符合原词" else " · 不同") }
            }
        }
        comparisons.forEach { v ->
            appendLine(
                "\n本人练习　" +
                    v.subject +
                    "\n本次 " +
                    v.a.range +
                    " / 另一次 " +
                    v.b.range +
                    "\n条件　" +
                    v.conditions,
            )
            appendLine("自评　" + v.observed + "\n再练　" + v.next)
        }
    }

    companion object {
        fun time(ms: Long, full: Boolean = false): String {
            val t = ms / 1000
            return (if (t >= 3600 || full) "%02d:".format(Locale.ROOT, t / 3600) else "") +
                "%02d:%02d".format(Locale.ROOT, t / 60 % 60, t % 60) +
                (if (full) ".%03d".format(Locale.ROOT, ms % 1000) else "")
        }

        private val stamp = Regex("""(?:(\d{1,2}):)?([0-5]?\d):([0-5]\d)(?:[.,](\d{1,3}))?""")

        fun parseTime(s: String): Long? {
            val g = stamp.matchEntire(s.trim())?.groupValues ?: return null
            return (((g[1].toLongOrNull() ?: 0L) * 60 + g[2].toLong()) * 60 + g[3].toLong()) *
                1000 + g[4].padEnd(3, '0').toLong()
        }

        private val markup = Regex("""<[^<>\n]{1,90}>""")

        fun parse(raw: String, duration: Long): Pair<List<CaptionLine>, Int> {
            require(raw.length <= 2_000_000)
            var skipped = 0
            val rows = mutableListOf<CaptionLine>()
            raw.removePrefix("\uFEFF")
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .trim()
                .split(Regex("""\n[\t ]*\n+"""))
                .forEach { part ->
                    val lines = part.trim().lines()
                    val i = lines.indexOfFirst { "-->" in it }
                    if (i < 0) {
                        if (
                            !Regex("""^(WEBVTT|STYLE|NOTE|REGION)(?:$|\s)""")
                                .containsMatchIn(lines.first())
                        )
                            skipped++
                        return@forEach
                    }
                    val from = parseTime(lines[i].substringBefore("-->"))
                    val to =
                        parseTime(
                            lines[i].substringAfter("-->").trim().split(Regex("""\s""")).first(),
                        )
                    val text =
                        lines
                            .drop(i + 1)
                            .joinToString("\n")
                            .replace(markup, "")
                            .replace("&lt;", "<")
                            .replace("&gt;", ">")
                            .replace("&amp;", "&")
                            .trim()
                    if (
                        from == null ||
                            to == null ||
                            from >= duration ||
                            to <= from ||
                            text.isEmpty() ||
                            text.length > 1200
                    ) {
                        skipped++
                        return@forEach
                    }
                    rows.add(CaptionLine(SectionTime(from, minOf(to, duration)), text))
                }
            require(rows.size in 1..4500)
            return rows.sortedBy { it.range.start } to skipped
        }

        private val types =
            listOf(
                "例题" to Regex("^(例题|例[一二三四五六七八九十0-9]|举例|案例|练习题|课堂练习|接下来.{0,4}例题)"),
                "推导" to Regex("^(证明|推导|推论|证[:：]|第.{1,2}种证明|定理)"),
                "讲解" to Regex("^(定义|概念|预备知识|回顾|小结|总结|第.{1,4}[节章讲]|知识点)"),
            )

        fun kind(text: String): String {
            val body = text.replace(Regex("""\s"""), "")
            return types.firstOrNull { it.second.containsMatchIn(body) }?.first ?: ""
        }

        fun select(rows: List<Scene>, type: String, limit: Long): List<Int> {
            var left = limit
            return rows.indices.filter { i ->
                val x = rows[i]
                if (type != "全部" && type != x.kind || x.span.length > left) false
                else {
                    left -= x.span.length
                    true
                }
            }
        }
    }
}

@Serializable
data class MovieIndex(
    val header: Footage,
    val cues: Int,
    val lists: Int,
    val notes: Int,
    val pairs: Int,
) {
    private inline fun <reified T> parts(
        rows: MutableMap<String, String>,
        type: String,
        n: Int,
    ): List<T> =
        (0 until n).flatMap { i ->
            codec.decodeFromString<List<T>>(
                checkNotNull(rows.remove("film/" + header.id + "/" + type + "/" + i)),
            )
        }

    fun restore(rows: MutableMap<String, String>) =
        header.copy(
            cues = parts(rows, "cue", cues),
            notes = parts(rows, "note", notes),
            lists = parts(rows, "list", lists),
            comparisons = parts(rows, "pair", pairs),
        )
}
