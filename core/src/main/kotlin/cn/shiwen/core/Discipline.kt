package cn.shiwen.core

import java.text.Normalizer
import kotlinx.serialization.Serializable

@Serializable
data class DisciplineOffer(
    val id: String,
    val user: String,
    val note: String,
    val major: String,
    val skills: List<String>,
    val concept: String,
    val meaning: String,
    val boundary: String,
)

@Serializable data class DisciplinePair(val left: String, val right: String, val reason: String)

@Serializable
data class DisciplinePath(
    val id: String,
    val user: String,
    val left: String,
    val right: String,
    val style: String,
    val bridge: String,
    val limit: String,
)

@Serializable
data class DisciplineRole(val skill: String, val users: List<String>, val task: String)

@Serializable
data class DisciplineWorkshop(
    val topic: String,
    val question: String,
    val needs: List<String>,
    val people: List<DisciplineOffer>,
    val options: List<DisciplinePair>,
    val paths: List<DisciplinePath>,
    val roles: List<DisciplineRole>,
) {
    // Never show an earlier link after a permission check has lost either source.
    fun appliesTo(b: StudioRoom): Boolean {
        if (!b.writing || b.discussionOnly) return false
        if (topic.isEmpty())
            return question.isEmpty() &&
                needs.isEmpty() &&
                people.isEmpty() &&
                options.isEmpty() &&
                paths.isEmpty() &&
                roles.isEmpty()
        if (
            !identifier.matches(topic) ||
                !question.line(160) ||
                !needs.tags() ||
                people.size > 12 ||
                options.size > 66 ||
                paths.size > 24 ||
                roles.map { it.skill } != needs
        )
            return false
        val writers = b.members.filter { it.access != "read" }.map { it.user }.toSet()
        val ids = people.map { it.id }.toSet()
        val users = people.map { it.user }.toSet()
        return ids.size == people.size &&
            users.size == people.size &&
            people.all { p ->
                identifier.matches(p.id) &&
                    identifier.matches(p.user) &&
                    p.user in writers &&
                    b.notes.any { it.id == p.note && it.user == p.user && !it.alumni } &&
                    p.major.line(36) &&
                    p.concept.line(48) &&
                    p.meaning.line(180) &&
                    p.boundary.line(160) &&
                    p.skills.tags()
            } &&
            options.all {
                it.left != it.right && it.left in ids && it.right in ids && it.reason.line(330)
            } &&
            paths.all { p ->
                identifier.matches(p.id) &&
                    p.user in writers &&
                    p.style in setOf("compare", "check") &&
                    p.bridge.line(180) &&
                    p.limit.line(160) &&
                    options.any { it.left == p.left && it.right == p.right }
            } &&
            roles.all { r ->
                val selected =
                    people
                        .filter { p -> p.skills.any { it.normalized() == r.skill.normalized() } }
                        .map { it.user }
                r.users.size == selected.size &&
                    r.users.containsAll(selected) &&
                    (r.task.isEmpty() ||
                        b.tasks.any {
                            it.id == r.task &&
                                it.text.endsWith(r.skill) &&
                                prefix.matches(it.text.removeSuffix(r.skill))
                        })
            }
    }

    private fun String.normalized() =
        Normalizer.normalize(this, Normalizer.Form.NFKC).lowercase().replace(spaces, " ").trim()

    private fun String.line(n: Int) = isNotBlank() && length <= n

    private fun List<String>.tags() = size in 1..8 && all { it.line(24) }

    companion object {
        private val spaces = Regex("[\\s\\p{Z}\\uFEFF]+")
        private val prefix = Regex("^跨科核对 · (?:第 \\d+ 轮 · )?")
        private val identifier =
            Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
    }
}
