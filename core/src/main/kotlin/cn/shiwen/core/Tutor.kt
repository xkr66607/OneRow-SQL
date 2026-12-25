package cn.shiwen.core

import java.net.URI
import kotlin.math.ln
import kotlinx.serialization.Serializable

enum class Teaching(val label: String, val code: String) {
    LEAD("只提示一步", "hint"),
    EXPLAIN("对照原文", "explain"),
    TRANSFER("换个情境", "transfer"),
    CARD("出张卡片", "card"),
    STEP("看我的思路", "diagnose"),
}

@Serializable data class Passage(val id: String, val text: String)

@Serializable
data class Request(
    val question: String,
    val mode: String,
    val sources: List<Passage>,
    val attempt: String? = null,
    val target: String? = null,
)

@Serializable
data class GatewayInfo(
    val provider: String,
    val model: String,
    val capabilities: List<String>,
    val remaining: Int? = null,
    val token: String = "",
) {
    val label
        get() = "$provider / $model"

    fun verify(pairing: Boolean): GatewayInfo {
        require(provider == "Ollama" || provider == "DeepSeek")
        require(model.matches(Regex("[a-zA-Z0-9_:./-]{1,54}")) && !model.startsWith("sk-", true))
        require(remaining == null || remaining >= 0)
        if (pairing) require(Tutor.validToken(token))
        return this
    }
}

@Serializable
data class Reply(
    val answer: String,
    val citations: List<String> = emptyList(),
    val provider: String = "",
    val next: String = "",
    val reference: String = "",
    val calculation: Calculation? = null,
)

object Tutor {
    fun validToken(token: String) =
        token.length in 24..256 &&
            token.all { it.code in 33..126 } &&
            !token.startsWith("sk-", true)

    private val cut = Regex("""(?<=[。！？；\n])""")
    private val words = Regex("""[a-z0-9_.%]+|[\u3400-\u9fff]""")
    private val filler =
        setOf(
            "在",
            "的",
            "是",
            "有",
            "了",
            "和",
            "去",
            "我",
            "么",
            "呢",
            "吗",
            "这",
            "那",
            "个",
            "要",
            "什",
            "为",
            "请",
            "讲",
            "如",
            "应",
        )

    private fun tokens(t: String): List<String> {
        val parts = words.findAll(t.lowercase()).map { it.value }.toList()
        return parts.filterNot { it in filler } + parts.zipWithNext { a, b -> a + b }
    }

    fun lines(e: Entry): List<Passage> {
        if (!e.accessible) return emptyList()
        return e.source
            .split(cut)
            .flatMap { it.trim().chunked(320) }
            .filter { it.isNotBlank() }
            .mapIndexed { i, s -> Passage("S" + (i + 1), s) }
    }

    /** Prefix IDs refer to the stored version of the current entry, never to a global index. */
    fun find(e: Entry, q: String): List<Passage> {
        val lines = lines(e)
        if (lines.isEmpty()) return emptyList()
        val all = lines.map { tokens(it.text).groupingBy { it }.eachCount() }
        val avg = all.map { it.values.sum() }.average().coerceAtLeast(1.0)
        val query = tokens(q.take(600)).distinct()
        val df = query.associateWith { k -> all.count { k in it } }
        return all.indices
            .map { i ->
                val freqs = all[i]
                val normalizer = 1.2 * (0.25 + 0.75 * freqs.values.sum() / avg)
                val score = query.sumOf { k ->
                    val freq = freqs[k] ?: return@sumOf 0.0
                    val weight = ln(1 + (all.size - df.getValue(k) + 0.5) / (df.getValue(k) + 0.5))
                    weight * (if (k.length > 1) 2.0 else 1.0) * freq * 2.2 / (freq + normalizer)
                }
                lines[i] to score
            }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .take(4)
            .map { it.first }
    }

    fun offline(e: Entry, q: String, m: Teaching, catalog: Catalogue? = null): Turn {
        require(e.accessible && q.isNotBlank() && m != Teaching.STEP)
        val found = find(e, q)
        val cited = found.take(2)
        val lesson =
            if (e.isDemo || e.reviewSource || e.kind == Kind.CLOZE || e.kind == Kind.COVER) null
            else catalog?.match(q)
        val local =
            when {
                catalog?.isScope(q) == true -> "目前无法确认本班考试范围，请核对授课老师的通知。"
                lesson == null -> null
                m == Teaching.LEAD -> lesson.steps.first()
                m == Teaching.EXPLAIN && e.source.isBlank() -> lesson.steps.joinToString("\n")
                m == Teaching.TRANSFER ->
                    lesson.questions
                        .firstOrNull { it.type == "mixed" }
                        ?.let { it.prompt + "\n" + it.options.joinToString(" / ") }
                else -> null
            }
        val text =
            if (local != null) "本机短课 · " + (lesson?.title ?: "范围核对") + "\n" + local
            else
                when (m) {
                    Teaching.STEP -> error("这一步需要连接模型并确认原句。")
                    Teaching.LEAD -> Lessons.hint(e, 0)
                    Teaching.EXPLAIN ->
                        when {
                            cited.isNotEmpty() ->
                                "与问题相关的原文\n" +
                                    cited.joinToString("\n") { "〔${it.id}〕${it.text}" } +
                                    "\n\n这是按关键词找回的片段，不能据此确认因果。请对照问题中的条件。"
                            else -> "当前材料没有找到对应原句。可以先补充一段原文，或在图片上圈选后识别。"
                        }
                    Teaching.TRANSFER ->
                        if (e.isDemo) Lessons.material(e, 1) + "\n" + Lessons.prompt(e, 1)
                        else "试着只改动原文中的一个条件。原结论还能成立吗？请指出会变化的一步和保持不变的一步。"
                    Teaching.CARD -> "先遮住原文中的关键词，再用自己的话回答“$q”。可在下方选择具体词句制成挖空卡。"
                }
        return Turn(
            text,
            Role.COACH,
            attribution =
                if (local != null) "本机学习引导" else if (m == Teaching.EXPLAIN) "本机原文检索" else "本机学习引导",
            version = e.version,
            mode = m.code,
        )
    }

    fun request(
        e: Entry,
        q: String,
        mode: Teaching,
        attempt: String = "",
        selected: Int? = null,
        restrictToSelected: Boolean = false,
    ): Request {
        require(
            e.accessible && !e.protected && !e.reviewSource && q.isNotBlank() && q.length <= 600,
        )
        val step = mode == Teaching.STEP
        if (step) require(attempt.isNotBlank() && attempt.length <= 900 && !e.waitingForCheck)
        val pinned = selected?.takeIf { step || restrictToSelected }?.let { lines(e).getOrNull(it) }
        val ranked = if (restrictToSelected) emptyList() else find(e, q).ifEmpty { lines(e).take(3) }
        val refs = (listOfNotNull(pinned) + ranked).distinctBy { it.id }.take(4)
        require(refs.isNotEmpty()) { "请先补充可引用的文字" }
        return Request(q, mode.code, refs, if (step) attempt.trim() else null)
    }

    fun validate(request: Request, reply: Reply): Boolean {
        val ids = request.sources.map { it.id }.toSet()
        if (
            reply.calculation != null &&
                (request.mode != Teaching.STEP.code ||
                    reply.citations.isEmpty() ||
                    !reply.calculation.valid())
        )
            return false
        if (request.mode == Teaching.STEP.code) {
            if (request.attempt.isNullOrBlank() || request.attempt.length > 900) return false
            if (reply.citations.isEmpty()) {
                if (reply.next.isNotEmpty() || reply.reference.isNotEmpty()) return false
            } else if (
                reply.next.isBlank() ||
                    reply.reference.isBlank() ||
                    reply.next.trim() == request.question.trim() ||
                    reply.answer.contains(reply.reference) ||
                    reply.next.contains(reply.reference)
            )
                return false
        }
        return reply.answer.isNotBlank() &&
            reply.answer.length <= 1600 &&
            reply.next.length <= 500 &&
            reply.reference.length <= 500 &&
            reply.citations.distinct().size == reply.citations.size &&
            reply.citations.all { it in ids } &&
            (request.mode != "hint" || (reply.reference.isEmpty() && reply.next.isEmpty())) &&
            reply.provider.length <= 70
    }

    fun endpoint(text: String): String {
        val uri = URI(text.trim().trimEnd('/'))
        require(
            uri.rawUserInfo == null &&
                uri.rawQuery == null &&
                uri.rawFragment == null &&
                !uri.host.isNullOrBlank() &&
                uri.port <= 65535 &&
                uri.port != 0 &&
                (uri.scheme == "https" ||
                    (uri.scheme == "http" && uri.host in setOf("127.0.0.1", "localhost"))),
        )
        require(uri.path.isNullOrEmpty()) { "只填服务地址，不含路径" }
        return uri.toASCIIString()
    }
}
