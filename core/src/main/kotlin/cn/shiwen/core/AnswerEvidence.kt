package cn.shiwen.core

import kotlinx.serialization.Serializable

@Serializable
data class InitialAnswer(
    val response: String = "",
    val reasoning: String = "",
    val dictated: Boolean = false,
    val pictured: Boolean = false,
)

fun Work.withAid(level: Aid): Work {
    val record =
        if (
            level != Aid.NONE &&
                help == Aid.NONE &&
                initialAnswer == null &&
                (response.isNotBlank() || reasoning.isNotBlank() || artwork.isNotBlank())
        )
            InitialAnswer(response, reasoning, dictated, artwork.isNotBlank())
        else initialAnswer
    return copy(help = help.plus(level), initialAnswer = record)
}

fun Work.inheritAid(saved: Work?): Work =
    if (saved == null || saved.help == Aid.NONE) this
    else copy(help = help.plus(saved.help), initialAnswer = saved.initialAnswer ?: initialAnswer)

fun Work.withoutAnswerPhoto() = if (artwork.isBlank()) this else copy(artwork = "", detached = true)
