package cn.shiwen.core

import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

// This API accepts one user-approved public DOI, never a paragraph, title or query string.
object PaperStatus {
    const val DAY = 86400000L
    const val LIMIT = 1024 * 1024
    const val PROJECT = "@project"
    const val MAX = 8
    const val FORMAT = "元数据不完整、格式不符或无法核对，原记录保留。"
    const val MISSING = "Crossref 未找到该记录，无法判断是否有变化。"
    const val RATE = "来源限流或拒绝访问，请稍后再查。"
    const val TIMEOUT = "网络、超时或来源暂不可用，无法判断是否有变化。"
    const val SIZE = "元数据超过 1 MiB，未接收。"
    const val MISMATCH = "返回的 DOI 与预览不符，已拒绝整条记录。"
    const val FULL = "已保存 20 个不同版本，请先整理本机历史。"
    private val prefix = Regex("^(?:doi:\\s*|https://doi\\.org/)", RegexOption.IGNORE_CASE)
    private val pattern = Regex("10\\.[0-9]{4,9}/[A-Za-z0-9][A-Za-z0-9._():;/-]{0,179}")
    private val iso =
        Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,3})?Z")

    fun name(raw: String): String {
        val d = raw.trim().replaceFirst(prefix, "")
        return if (
            pattern.matches(d) && d.split('/').none { it.isBlank() || it == ".." || it == "." }
        )
            d.lowercase()
        else ""
    }

    fun url(raw: String): String {
        val d = name(raw)
        require(d.isNotEmpty()) { "请填写公开 DOI，例如 10.1021/am300292v。" }
        return "https://api.crossref.org/works/" + d
    }

    private fun JsonObject.word(key: String) =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    private fun date(x: JsonElement?): String {
        if (x == null || x is JsonNull) return ""
        val first =
            (x.jsonObject["date-parts"] as? JsonArray)?.firstOrNull() as? JsonArray ?: return ""
        if (first.size != 3) return ""
        val v = first.map {
            require(!it.jsonPrimitive.isString)
            it.jsonPrimitive.int
        }
        require(v.first() in 1..9999)
        return LocalDate.of(v[0], v[1], v[2]).toString()
    }

    fun safeIssue(error: Throwable) =
        error.message?.takeIf { it in setOf(FORMAT, MISSING, RATE, TIMEOUT, SIZE, MISMATCH, FULL) }
            ?: TIMEOUT

    fun parse(bytes: ByteArray, expected: String): PaperFacts {
        require(bytes.size <= LIMIT) { SIZE }
        try {
            val envelope =
                Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true))
                    .jsonObject
            require(envelope.word("status") == "ok" && envelope.word("message-type") == "work")
            val m = envelope.getValue("message").jsonObject
            val doi = name(expected)
            require(doi.isNotEmpty() && doi == name(m.word("DOI"))) { MISMATCH }
            val index = m["indexed"]?.jsonObject
            val indexed =
                if (index?.get("date-time") != null) {
                    val s = index.word("date-time")
                    require(
                        iso.matches(s) &&
                            s.substring(11, 13).toInt() < 24 &&
                            s.substring(17, 19).toInt() < 60,
                    )
                    Instant.parse(s).toEpochMilli()
                } else 0L
            val changes =
                listOf("updated-by", "update-to")
                    .flatMap { direction ->
                        val rows = m[direction]?.jsonArray ?: JsonArray(emptyList())
                        require(rows.size <= 32)
                        rows.map { obj ->
                            val item = obj.jsonObject
                            val other = name(item.word("DOI"))
                            val type = item.word("type")
                            require(other.isNotEmpty() && type.matches(Regex("[-_ A-Za-z]{1,50}")))
                            val source =
                                item.word("source").takeIf {
                                    it == "publisher" || it == "retraction-watch"
                                } ?: "unknown"
                            DoiChange(
                                direction,
                                other,
                                type.lowercase().replace(Regex("[ -]"), "_"),
                                source,
                                date(item["updated"]),
                            )
                        }
                    }
                    .distinct()
                    .sortedWith(
                        compareByDescending<DoiChange> { it.date }
                            .thenBy { it.direction }
                            .thenBy { it.doi }
                            .thenBy { it.type }
                            .thenBy { it.source },
                    )
            val title =
                ((m["title"] as? JsonArray)?.firstOrNull() as? JsonPrimitive)
                    ?.takeIf { it.isString }
                    ?.content
                    .orEmpty()
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(160)
            return PaperFacts(doi, title, date(m["published"]), indexed, changes)
        } catch (e: Exception) {
            throw IllegalArgumentException(if (e.message == MISMATCH) MISMATCH else FORMAT)
        }
    }
}

data class DoiOption(val row: String, val edition: String, val label: String)

@Serializable
data class DoiChange(
    val direction: String,
    val doi: String,
    val type: String,
    val source: String,
    val date: String,
) {
    val credit: String
        get() =
            when (source) {
                "publisher" -> "出版方"
                "retraction-watch" -> "Retraction Watch"
                else -> "提供方待查"
            }

    val kind: String
        get() =
            when (type) {
                "retraction" -> "撤稿"
                "partial_retraction" -> "部分撤稿"
                "withdrawal" -> "撤回"
                "correction",
                "corrigendum" -> "更正"
                "erratum" -> "勘误"
                "expression_of_concern" -> "关注声明"
                "clarification" -> "澄清"
                "addendum" -> "补遗"
                "new_version" -> "新版本"
                "new_edition" -> "新版"
                "removal" -> "移除"
                "reinstatement" -> "恢复声明"
                "update" -> "更新"
                else -> "其他更新（$type）"
            }

    val label: String
        get() = (if (direction == "updated-by") "本篇收到" else "本篇发出") + kind + "通知"
}

@Serializable
data class PaperFacts(
    val doi: String,
    val title: String,
    val published: String,
    val indexed: Long,
    val changes: List<DoiChange>,
) {
    val risk: Boolean
        get() = changes.any {
            it.direction == "updated-by" &&
                it.type in setOf("retraction", "withdrawal", "partial_retraction", "removal")
        }

    val label: String
        get() =
            when {
                risk -> "有撤稿或撤回相关记录，请暂停采信并核原文"
                changes.any { it.direction == "updated-by" } -> "有指向本篇的更新，需核对原文"
                changes.isNotEmpty() -> "本篇是更新通知，不能由此判定本篇被撤稿"
                else -> "本次元数据未列出更新关系，状态仍未知"
            }
}

@Serializable
data class StatusCopy(
    val facts: PaperFacts,
    val received: Long,
    val online: Boolean,
    val older: Boolean,
) {
    fun different(other: StatusCopy) =
        facts.title != other.facts.title ||
            facts.published != other.facts.published ||
            facts.changes != other.facts.changes
}

@Serializable
data class WatchedPaper(
    val doi: String,
    val row: String = PaperStatus.PROJECT,
    val edition: String = PaperStatus.PROJECT,
    val daily: Boolean = false,
    val attempt: Long = 0L,
    val success: Long = 0L,
    val issue: String = "",
    val copies: List<StatusCopy> = emptyList(),
    val chosen: Long = 0L,
    val decided: Long = 0L,
) {
    val key: String
        get() = row + "\n" + edition + "\n" + doi

    val baseline: StatusCopy?
        get() = copies.find { it.received == chosen }

    fun option(options: List<DoiOption>) = options.find { it.row == row && it.edition == edition }

    fun due(at: Long) = daily && at - attempt >= PaperStatus.DAY && copies.size < 20

    fun choose(stamp: Long, at: Long): WatchedPaper {
        require(copies.any { it.received == stamp })
        return copy(chosen = stamp, decided = at)
    }

    fun failed(message: String, at: Long) = copy(attempt = at, issue = message)

    fun received(facts: PaperFacts, online: Boolean, at: Long): WatchedPaper {
        require(doi.isNotBlank() && PaperStatus.name(doi) == doi && facts.doi == doi) {
            PaperStatus.MISMATCH
        }
        val latest = copies.firstOrNull()
        val stamp = maxOf(at, (latest?.received ?: 0L) + 1)
        val previous = copies.filter { it.online }.maxOfOrNull { it.facts.indexed } ?: 0L
        val next = StatusCopy(facts, stamp, online, previous > 0 && facts.indexed < previous)
        val list =
            if (
                latest != null &&
                    latest.online == online &&
                    latest.older == next.older &&
                    !latest.different(next)
            ) {
                listOf(
                    latest.copy(
                        facts =
                            latest.facts.copy(indexed = maxOf(latest.facts.indexed, facts.indexed)),
                    ),
                ) + copies.drop(1)
            } else {
                require(copies.size < 20) { PaperStatus.FULL }
                listOf(next) + copies
            }
        return if (online) copy(copies = list, attempt = at, success = at, issue = "")
        else copy(copies = list)
    }

    fun risks(at: Long) =
        buildList<String> {
            if (issue.isNotBlank()) add("上次核验失败 · $issue")
            if (success == 0L) add("尚无成功的在线核验")
            else if (success > at || at - success >= PaperStatus.DAY * 2) add("在线记录可能过期，请重新核验")
            val top = copies.firstOrNull() ?: return@buildList
            val events = top.facts.changes
            if (events.any { it.doi == doi }) add("本篇也列在关联记录中，请核对是否原位修订")
            if (
                events.any { x -> events.any { y -> x.doi == y.doi && x.direction != y.direction } }
            )
                add("同一标识出现在两个方向，关系需另查")
            if (!top.online) add("本机文件未经在线验证，仅供对照")
            if (top.older) add("索引日期倒退或缺失，可能是迟到的旧版")
            val comparison = baseline?.takeIf { it.received != top.received } ?: copies.getOrNull(1)
            if (comparison != null) {
                if (comparison.facts.changes.any { it !in events }) add("有关系不再出现，可能冲突，不代表撤销原通知")
                if (top.different(comparison) && top.facts.indexed == comparison.facts.indexed)
                    add("同一索引时间下的记录存在差异")
            }
            if (copies.any { it.facts.risk }) add("历史含撤稿或撤回相关记录，回退不能消除该提示")
            if (copies.size >= 20) add("已满 20 版，前台检查已暂停")
        }
}
