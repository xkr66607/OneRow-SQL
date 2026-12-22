package cn.shiwen.core

import java.net.URI

private val serviceLink =
    Regex("""https?://(?:[a-zA-Z0-9.-]+|\[[a-fA-F0-9:]+\])(?::\d{1,5})?(?:/(?:#/studio)?)?""")

/** Accept a team's root or the exact sign-in page printed by the study service. */
fun studyServiceAddress(raw: String): String? {
    val link = raw.trim()
    if (!serviceLink.matches(link)) return null
    val root = link.removeSuffix("/#/studio")
    return runCatching {
        val endpoint = Tutor.endpoint(root)
        val uri = URI(endpoint)
        val host = requireNotNull(uri.host).lowercase()
        require(
            !host.matches(Regex("""[0-9.]+""")) ||
                host.split(".").run {
                    size == 4 &&
                        all { part ->
                            part.toIntOrNull()?.let { it in 0..255 && it.toString() == part } ==
                                true
                        }
                },
        )
        endpoint
    }
        .getOrNull()
}
