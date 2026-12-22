package cn.shiwen.core

import kotlinx.serialization.Serializable

/** Local navigation for a permitted, independently saved copy. No original words or image. */
@Serializable
data class InkReturn(
    val owner: String,
    val version: Int,
    val revision: Long,
    val step: String,
    val edit: Int,
) {
    fun resolve(child: Entry?, source: Entry?): InkBook? {
        if (
            child == null ||
                child.anchor.inkReturn != this ||
                child.id == owner ||
                !child.protected ||
                child.hidden ||
                child.waitingForCheck ||
                !child.accessible ||
                child.reviewSource
        )
            return null
        val book = source?.ink ?: return null
        if (
            source.id != owner ||
                source.hidden ||
                !source.accessible ||
                source.sample ||
                source.waitingForCheck ||
                source.protectsAnswer ||
                source.draft != null ||
                source.version != version ||
                source.privacyEpoch != revision ||
                book.paused ||
                (book.mode == "独立训练" && !book.handed)
        )
            return null
        val target = book.steps.firstOrNull { it.id == step } ?: return null
        if (
            !target.checked ||
                target.locked ||
                target.version != edit ||
                target.text != child.source
        )
            return null
        return book.copy(page = target.page, selected = target.id)
    }
}
