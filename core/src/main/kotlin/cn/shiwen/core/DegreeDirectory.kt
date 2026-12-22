package cn.shiwen.core

import java.text.Normalizer
import kotlinx.serialization.Serializable

private val schoolCode = Regex("[0-9]{10}")
private val majorCode = Regex("[0-9]{4,7}[KT]*")
private val abbreviated = Regex("[一-鿿]{2,8}")
private val gaps = Regex("\\s+")

@Serializable
data class PriorCategories(
    val name: String,
    val edition: String,
    val link: String,
    val rows: List<List<String>>,
) {
    init {
        require(name.length in 1..60 && Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(edition))
        require(link.startsWith("https://www.moe.gov.cn/"))
        val four = Regex("[0-9]{4}")
        require(
            rows.size in 1..300 &&
                rows.all { r ->
                    r.size >= 3 &&
                        r[1].length in 1..45 &&
                        four.matches(r[0]) &&
                        r.drop(2).all(four::matches)
                },
        )
        require(rows.distinctBy { it.first() }.size == rows.size)
    }
}

@Serializable
data class DegreeSource(
    val id: String,
    val kind: String,
    val name: String,
    val edition: String,
    val link: String,
    val rows: List<List<String>>,
    val prior: PriorCategories? = null,
) {
    init {
        require(id.length in 1..40 && kind in setOf("school", "major") && name.length in 1..60)
        require(Regex("[0-9]{4}-[0-9]{2}(-[0-9]{2})?").matches(edition))
        require(
            link.startsWith("https://www.moe.gov.cn/") ||
                link.startsWith("https://xz.chsi.com.cn/"),
        )
        if (prior != null) {
            val active = rows.map { it.first() }.toSet()
            require(
                id == "grad" &&
                    kind == "major" &&
                    prior.rows.all { row ->
                        val targets = row.drop(2)
                        targets.all(active::contains) && targets.distinct().size == targets.size
                    },
            )
        }
        val code = if (kind == "school") schoolCode else majorCode
        require(
            rows.size in 1..8000 &&
                rows.all { row ->
                    row.size in 3..4 &&
                        row.all { it.length in 1..80 } &&
                        code.matches(row.first()) &&
                        (row.size < 4 || kind == "major" && majorCode.matches(row.last()))
                },
        )
    }
}

@Serializable
data class DegreeDirectory(val schema: Int, val groups: List<DegreeSource>) {
    init {
        val known = mutableSetOf<String>()
        require(
            schema == 1 && groups.size in 1..16 && groups.distinctBy { it.id }.size == groups.size,
        )
        require(groups.all { g -> g.rows.all { known.add(g.kind + it.first()) } })
    }

    fun lookup(kind: String, query: String, level: String = ""): List<DegreeCandidate> {
        val q = query.forDirectory()
        val partial = abbreviated.matches(q)
        return groups
            .filter { it.kind == kind }
            .flatMap { g ->
                val links =
                    g.prior
                        ?.rows
                        ?.filter { row -> q == row[0] || q == row[1].forDirectory() }
                        .orEmpty()
                g.rows.mapNotNull { row ->
                    val (code, name, tier) = row
                    if (level.isNotEmpty() && tier != level) return@mapNotNull null
                    val legacy = row.getOrElse(3) { "" }
                    val full = if (q.isEmpty()) "" else name.forDirectory()
                    val previous = links.firstOrNull { code in it.drop(2) }
                    val relation =
                        if (previous == null) ""
                        else "原 ${previous[0]} ${previous[1]} → $code $name"
                    val (score, reason) =
                        when {
                            q.isEmpty() -> 6 to "完整目录"
                            q == code -> 0 to if (kind == "school") "学校标识码相同" else "专业代码相同"
                            q == full -> 0 to "全称相同"
                            q == legacy -> 1 to "原专业代码相同"
                            previous != null -> 1 to "原目录对应 · 需本人核对"
                            code.startsWith(q) -> 2 to "代码前缀"
                            full.startsWith(q) -> 2 to "名称开头相同"
                            q in full -> 4 to "名称包含搜索词"
                            partial && full.inOrder(q) ->
                                (if (q.first() == full.first()) 3 else 5) to "可能的简称 · 逐字匹配"
                            else -> return@mapNotNull null
                        }
                    DegreeCandidate(
                        g,
                        code,
                        name,
                        tier,
                        legacy,
                        score,
                        if (previous == null) reason else "原目录对应 · 需本人核对",
                        relation,
                    )
                }
            }
            .sortedWith(
                compareBy({ it.score }, { if (q.isEmpty()) 0 else it.name.length }, { it.code }),
            )
    }
}

data class DegreeCandidate(
    val source: DegreeSource,
    val code: String,
    val name: String,
    val level: String,
    val legacy: String,
    val score: Int,
    val reason: String,
    val relation: String,
) {
    val title: String
        get() = if (source.kind == "school") name else "$name（$code · $level）"
}

private fun String.forDirectory() =
    Normalizer.normalize(this, Normalizer.Form.NFKC).replace(gaps, "").uppercase()

// Abbreviations are suggestions in the chooser, never links between existing plans.
private fun String.inOrder(q: String): Boolean {
    var pos = 0
    for (c in q) {
        val i = indexOf(c, pos)
        if (i < 0) return false
        pos = i + 1
    }
    return true
}
