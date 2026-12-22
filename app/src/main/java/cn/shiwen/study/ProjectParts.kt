package cn.shiwen.study

import cn.shiwen.core.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

// Project history grows independently of the editor. Only the small header and
// changed pages are rewritten. The Vault binds kind and row id as AES-GCM AAD.
@Serializable
internal data class ProjectIndex(
    val header: Project,
    val rounds: Int,
    val findings: Int,
    val trials: Int,
    val revisions: Int = 0,
    val ideas: Int = 0,
    val experiments: Int = 0,
    val speeches: Int = 0,
    val comparisons: Int = 0,
) {
    private val prefix
        get() = "project/${header.id}/"

    fun restore(pages: MutableMap<String, String>): Project =
        header.copy(
            rounds = read<RoundNote>(pages, "round", rounds),
            checks = read<Finding>(pages, "finding", findings),
            comparisons = read<ComparisonNote>(pages, "comparison", comparisons),
            manuscript =
                header.manuscript?.copy(
                    versions = read(pages, "author", revisions, 1),
                    ideas = read(pages, "idea", ideas),
                    runs = read(pages, "measurement", experiments, 6),
                    practice = read(pages, "speech", speeches),
                ),
            log = read<RecallTrial>(pages, "trial", trials).asReversed(),
        )

    private inline fun <reified T> read(
        pages: MutableMap<String, String>,
        kind: String,
        n: Int,
        per: Int = pageSize,
    ): List<T> {
        val result = mutableListOf<T>()
        for (index in 0 until count(n, per)) {
            val data = checkNotNull(pages.remove(prefix + kind + "/" + index)) { "项目记录缺页，停止加载" }
            val rows = codec.decodeFromString<List<T>>(data)
            check(rows.size == minOf(per, n - index * per)) { "项目分段数量不符" }
            result.addAll(rows)
        }
        return result
    }

    companion object {
        private const val pageSize = 16

        private fun count(n: Int, per: Int = pageSize) = (n + per - 1) / per

        fun split(
            p: Project,
            old: Project?,
            write: (String, String) -> Unit,
            remove: (String) -> Unit,
        ): ProjectIndex {
            val prefix = "project/${p.id}/"
            if (p.rounds !== old?.rounds)
                change(old?.rounds.orEmpty(), p.rounds, prefix + "round/", write, remove)
            if (p.checks !== old?.checks)
                change(old?.checks.orEmpty(), p.checks, prefix + "finding/", write, remove)
            if (p.comparisons !== old?.comparisons)
                change(
                    old?.comparisons.orEmpty(),
                    p.comparisons,
                    prefix + "comparison/",
                    write,
                    remove,
                )
            if (p.log !== old?.log)
                change(
                    old?.log.orEmpty().asReversed(),
                    p.log.asReversed(),
                    prefix + "trial/",
                    write,
                    remove,
                )
            val a = old?.manuscript
            val b = p.manuscript
            require(b != null || a == null)
            if (b != null) {
                require(
                    b.versions.size <= 40 &&
                        b.ideas.size <= 100 &&
                        b.runs.size <= 60 &&
                        b.practice.size <= 80 &&
                        b.draft.paragraphs.size <= 36,
                )
                if (b.versions !== a?.versions)
                    change(a?.versions.orEmpty(), b.versions, prefix + "author/", write, remove, 1)
                if (b.ideas !== a?.ideas)
                    change(a?.ideas.orEmpty(), b.ideas, prefix + "idea/", write, remove)
                if (b.runs !== a?.runs)
                    change(a?.runs.orEmpty(), b.runs, prefix + "measurement/", write, remove, 6)
                if (b.practice !== a?.practice)
                    change(a?.practice.orEmpty(), b.practice, prefix + "speech/", write, remove)
            }
            val header =
                b?.copy(
                    versions = emptyList(),
                    ideas = emptyList(),
                    runs = emptyList(),
                    practice = emptyList(),
                )
            return ProjectIndex(
                p.copy(
                    rounds = emptyList(),
                    checks = emptyList(),
                    comparisons = emptyList(),
                    log = emptyList(),
                    manuscript = header,
                ),
                p.rounds.size,
                p.checks.size,
                p.log.size,
                b?.versions?.size ?: 0,
                b?.ideas?.size ?: 0,
                b?.runs?.size ?: 0,
                b?.practice?.size ?: 0,
                p.comparisons.size,
            )
        }

        private inline fun <reified T> change(
            old: List<T>,
            items: List<T>,
            prefix: String,
            write: (String, String) -> Unit,
            remove: (String) -> Unit,
            per: Int = pageSize,
        ) {
            for (i in 0 until count(items.size, per)) {
                val start = i * per
                val chunk = items.subList(start, minOf(items.size, start + per))
                if (
                    start < old.size &&
                        old.subList(start, minOf(old.size, start + pageSize)) == chunk
                )
                    continue
                write(prefix + i, codec.encodeToString(chunk.toList()))
            }
            for (i in count(items.size, per) until count(old.size, per)) remove(prefix + i)
        }
    }
}
