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
) {
    private val prefix
        get() = "project/${header.id}/"

    fun restore(pages: MutableMap<String, String>): Project =
        header.copy(
            rounds = read<RoundNote>(pages, "round", rounds),
            checks = read<Finding>(pages, "finding", findings),
            log = read<RecallTrial>(pages, "trial", trials).asReversed(),
        )

    private inline fun <reified T> read(
        pages: MutableMap<String, String>,
        kind: String,
        n: Int,
    ): List<T> {
        val result = mutableListOf<T>()
        for (index in 0 until count(n)) {
            val data = checkNotNull(pages.remove(prefix + kind + "/" + index)) { "项目记录缺页，停止加载" }
            val rows = codec.decodeFromString<List<T>>(data)
            check(rows.size == minOf(pageSize, n - index * pageSize)) { "项目分段数量不符" }
            result.addAll(rows)
        }
        return result
    }

    companion object {
        private const val pageSize = 16

        private fun count(n: Int) = (n + pageSize - 1) / pageSize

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
            if (p.log !== old?.log)
                change(
                    old?.log.orEmpty().asReversed(),
                    p.log.asReversed(),
                    prefix + "trial/",
                    write,
                    remove,
                )
            return ProjectIndex(
                p.copy(rounds = emptyList(), checks = emptyList(), log = emptyList()),
                p.rounds.size,
                p.checks.size,
                p.log.size,
            )
        }

        private inline fun <reified T> change(
            old: List<T>,
            items: List<T>,
            prefix: String,
            write: (String, String) -> Unit,
            remove: (String) -> Unit,
        ) {
            for (i in 0 until count(items.size)) {
                val start = i * pageSize
                val chunk = items.subList(start, minOf(items.size, start + pageSize))
                if (
                    start < old.size &&
                        old.subList(start, minOf(old.size, start + pageSize)) == chunk
                )
                    continue
                write(prefix + i, codec.encodeToString(chunk.toList()))
            }
            for (i in count(items.size) until count(old.size)) remove(prefix + i)
        }
    }
}
