package cn.shiwen.core

data class PaperSource(val link: OriginLink, val references: Int, val measured: Boolean) {
    val roles
        get() = buildList {
            if (references > 0) addAll(listOf("梳理引用关系", "核对上游出处"))
            if (measured) add("整理实测数据")
            addAll(listOf("撰写研究段落", "复核段落局限"))
        }

    // Only an explicit role and counters are copied to the personal portfolio.
    fun credit(
        role: String,
        help: String,
        term: String = Portfolio.term(),
        at: Long = now(),
    ): Artifact {
        require(role in roles && help in Portfolio.levels && help != "仅观摩")
        val report =
            Statement(
                uid(),
                "研究写作",
                term,
                link.title,
                role,
                link.info + "。仅记录本人参与，不证明结论成立。",
                help,
                "本人",
                at,
                at,
            )
        return Artifact(report, link.ref)
    }
}

fun Project.researchLinks(s: Shelf): List<PaperSource> {
    if (archived || needsCheck || kind != ActivityKind.INQUIRY) return emptyList()
    val m = manuscript ?: return emptyList()
    val v = m.versions.lastOrNull() ?: return emptyList()
    val review = paperReview(s, v.draft)
    if (review.errors.isNotEmpty()) return emptyList()
    return review.paragraphs.mapNotNull { check ->
        if (check.issues.isNotEmpty() || (check.uses.isEmpty() && check.run == null))
            return@mapNotNull null
        // Only this paragraph can affect its credit. Editing another paragraph
        // or starting a new private draft must not retire this version.
        val part = check.part
        var first = m.versions.lastIndex
        while (
            first > 0 && m.versions[first - 1].draft.paragraphs.find { it.id == part.id } == part
        ) first--
        val old = m.versions[first]
        val number = old.draft.paragraphs.indexOfFirst { it.id == part.id } + 1
        val edition = first + 1
        PaperSource(
            OriginLink(
                Pointer("研究段", part.id, "$id/$edition/${old.at}"),
                "研究写作 · 第 $edition 版第 $number 段",
                id,
                "${check.uses.size} 项引用 · ${check.count} 个已标出处" +
                    if (check.run != null) " · 一组实测" else "",
            ),
            check.uses.size,
            check.run != null,
        )
    }
}
