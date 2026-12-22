package cn.shiwen.core

import java.net.URI
import java.text.Normalizer
import kotlinx.serialization.Serializable

@Serializable
data class SchoolLink(
    val id: String = uid(),
    val title: String = "",
    val scope: String = "",
    val book: String = "",
    val url: String = "",
    val stamp: String = day().date().toString(),
    val price: String = "校内许可",
    val language: String = "中文",
) {
    val valid
        get() =
            title.isNotBlank() &&
                scope.isNotBlank() &&
                title.length <= 100 &&
                scope.length <= 100 &&
                price in ResourceIndex.conditions &&
                language in listOf("中文", "英文", "其他") &&
                ResourceIndex.safeAddress(url)
}

@Serializable
data class LinkFlag(val id: String, val label: String, val date: String = day().date().toString())

data class ResourceFilter(
    val type: String = "全部",
    val chinese: Boolean = false,
    val exercise: Boolean = false,
    val save: Boolean = false,
    val quick: Boolean = false,
    val pins: Boolean = false,
)

data class ResourceRow(
    val id: String,
    val title: String,
    val scope: String,
    val source: String,
    val book: String,
    val lang: String,
    val price: String,
    val access: String,
    val date: String,
    val url: String = "",
    val text: String = "",
    val minutes: Int = 0,
    val unit: String = "",
    val personal: String = "",
)

private fun plain(v: String) =
    Normalizer.normalize(v, Normalizer.Form.NFKC).lowercase().filterNot { it.isWhitespace() }

data class SearchIntent(val labels: String, val topic: String, val effective: ResourceFilter)

fun searchIntent(raw: String, f: ResourceFilter = ResourceFilter()): SearchIntent {
    val ten = Regex("(?<![0-9一二三四五六七八九十百])(?:(?:十|10)分钟(?:以)?内|不超过(?:十|10)分钟)(?:的)?")
    val save = Regex("(?:可以|可|能够|能)下载(?:的)?")
    val chinese = Regex("中文(?!系|学|名|件|专业)(?:的)?")
    val text = plain(raw)
    val quick = ten.containsMatchIn(text)
    val downloadable = save.containsMatchIn(text)
    val language =
        chinese.containsMatchIn(text) &&
            (quick || downloadable || Regex("中文(?:的)?(?:材料|资料|讲义|$)").containsMatchIn(text))
    val labels =
        listOfNotNull(
                "中文".takeIf { language },
                "可下载".takeIf { downloadable },
                "十分钟内".takeIf { quick },
            )
            .joinToString(" · ")
    var topic = text
    if (labels.isNotBlank()) {
        topic = topic.replace(ten, "").replace(save, "")
        if (language) topic = topic.replace(chinese, "")
        topic =
            topic
                .replace(Regex("^(?:请)?(?:帮我)?(?:找一下|找找|找|搜一下|搜索|搜|查一下|查找)"), "")
                .replace(Regex("[、,。:，]"), "")
                .replace(Regex("(?:的)?(?:材料|资料|讲义|资源)$"), "")
    }
    return SearchIntent(
        labels,
        topic,
        f.copy(
            chinese = f.chinese || language,
            save = f.save || downloadable,
            quick = f.quick || quick,
        ),
    )
}

@Serializable
data class ResourceIndex(
    val links: List<SchoolLink> = emptyList(),
    val pins: Set<String> = emptySet(),
    val flags: List<LinkFlag> = emptyList(),
) {
    init {
        require(
            links.size <= 120 &&
                links.all { it.valid } &&
                links.distinctBy { it.id }.size == links.size &&
                links.distinctBy { it.url }.size == links.size,
        )
        require(pins.size <= 350 && flags.size <= 180 && flags.all { it.label in warnings })
    }

    fun add(x: SchoolLink): ResourceIndex {
        require(x.valid)
        val uri = URI(x.url)
        val url = "https://" + uri.host.lowercase() + uri.path.ifEmpty { "/" }
        return copy(
            links =
                listOf(x.copy(url = url, title = x.title.trim(), scope = x.scope.trim())) + links,
        )
    }

    fun flag(id: String, reason: String = ""): ResourceIndex {
        val others = flags.filterNot { it.id == id }
        return copy(flags = if (reason.isBlank()) others else listOf(LinkFlag(id, reason)) + others)
    }

    fun drop(id: String) = flag(id).copy(links = links.filterNot { it.id == id }, pins = pins - id)

    fun pin(id: String) = copy(pins = if (id in pins) pins - id else pins + id)

    fun find(
        catalog: Handbook,
        items: List<Entry>,
        q: String,
        f: ResourceFilter = ResourceFilter(),
        held: Set<String> = emptySet(),
    ): List<ResourceRow> {
        val (_, topic, effective) = searchIntent(q, f)
        val query = topic.replace(Regex("入门|资料|讲义|基础"), "").ifBlank { topic }
        val result = mutableListOf<ResourceRow>()
        fun add(row: ResourceRow) {
            if (
                f.type != "全部" && f.type != row.source ||
                    f.pins && row.id !in pins ||
                    effective.chinese && row.lang != "中文" ||
                    (effective.exercise || effective.save) && row.unit.isEmpty() ||
                    effective.save && row.id in held ||
                    effective.quick && row.minutes !in 1..10
            )
                return
            if (
                query.isNotEmpty() &&
                    listOf(row.title, row.scope, row.text).none { plain(it).contains(query) }
            )
                return
            result += row
        }
        catalog.subjects.forEach { b ->
            b.chapters.forEach { c ->
                val lines = c.lines().joinToString("")
                val minutes = maxOf(2, (lines.length + 179) / 180 + 1)
                add(
                    ResourceRow(
                        c.id,
                        c.topic,
                        b.name,
                        "自编",
                        b.id,
                        "中文",
                        "免费",
                        "本机全文 · 可存为 TXT · 附 3 道题",
                        "2026-12-19",
                        text = b.keywords + lines,
                        minutes = minutes,
                        unit = c.id,
                    ),
                )
            }
            b.ref.forEach { x ->
                add(
                    ResourceRow(
                        x.id,
                        x.title,
                        b.name,
                        "外部",
                        b.id,
                        x.lang,
                        x.price,
                        x.type + " · " + x.check,
                        x.date,
                        x.url,
                        b.keywords,
                    ),
                )
            }
        }
        links.forEach { x ->
            add(
                ResourceRow(
                    x.id,
                    x.title,
                    x.scope,
                    "校内",
                    x.book,
                    x.language,
                    x.price,
                    "只存入口 · 本人登记",
                    x.stamp,
                    x.url,
                ),
            )
        }
        if (q.isNotBlank() || f.type == "个人")
            items.filter(Recall::visible).forEach { e ->
                add(
                    ResourceRow(
                        "my-" + e.id,
                        e.question,
                        e.course,
                        "个人",
                        "",
                        "未标",
                        "本人资料",
                        "本机记录",
                        recallDate(e.created).toString(),
                        text = e.anchor.fileLabel + e.source + e.note,
                        personal = e.id,
                    ),
                )
            }
        return result.sortedWith(
            compareByDescending<ResourceRow> { it.id in pins }
                .thenByDescending { it.unit.isNotBlank() },
        )
    }

    companion object {
        val conditions = listOf("校内许可", "免费公开", "需订阅", "条件未知")
        val warnings = listOf("暂时打不开", "需登录", "发现付费", "仅有摘要", "内容已换版")
        val facets = listOf("全部", "自编", "外部", "校内", "个人")
        private val urlPattern =
            Regex(
                """https://[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,24}(?:/[a-z0-9_.~/-]*)?""",
                RegexOption.IGNORE_CASE,
            )

        fun safeAddress(url: String): Boolean {
            if (url.length > 380 || !urlPattern.matches(url)) return false
            val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return false
            return !host.endsWith(".local") &&
                !host.endsWith(".localhost") &&
                !host.startsWith("xn--") &&
                !host.contains(".xn--")
        }
    }
}

fun ReviewChapter.plainText() = buildString {
    appendLine("拾问 · 自编复习资料")
    appendLine(topic)
    appendLine(idea)
    appendLine("方法与条件　" + rule)
    appendLine("推演　" + example)
    appendLine("常见误区　" + trap)
    appendLine("练习")
    questions.forEachIndexed { i, q -> appendLine((i + 1).toString() + ". " + q.prompt) }
    appendLine("核对与解析")
    questions.forEachIndexed { i, q ->
        appendLine((i + 1).toString() + ". " + q.answer + "　" + q.why)
    }
}

fun Shelf.holdsChapter(id: String) = booklets.any { b ->
    !b.done && b.rows.any { it.question.id.substringBefore('-') == id }
}
