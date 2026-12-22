package cn.shiwen.study

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val mathCourses =
    setOf(
        "calculus",
        "chemistry",
        "discrete",
        "economics",
        "linear-algebra",
        "physics-lab",
        "physics",
        "probability",
        "statistics",
    )
private val powerPattern =
    Regex("""\^(?:\([A-Za-z0-9.α-ω²₀−+×/|间隔数∫ \-]{1,27}\)|kᵢ|\|k\||\d+\.\d+|[α∞πξmn])""")

// Change glyph placement only. A selection keeps its exact source offsets, including the caret.
internal fun courseNotation(course: String, value: String): AnnotatedString {
    if (course !in mathCourses || '^' !in value) return AnnotatedString(value)
    val builder = AnnotatedString.Builder(value)
    for (match in powerPattern.findAll(value)) {
        val marker = match.range.first
        builder.addStyle(
            SpanStyle(color = Color.Transparent, fontSize = 0.01.em, letterSpacing = 0.em),
            marker,
            marker + 1,
        )
        builder.addStyle(
            SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = .79.em),
            marker + 1,
            match.range.last + 1,
        )
    }
    return builder.toAnnotatedString()
}

@Composable
internal fun CourseLine(
    course: String,
    value: String,
    size: Int = 15,
    color: Color = Ink,
    modifier: Modifier = Modifier,
    asHeading: Boolean = false,
    strong: Boolean = false,
) {
    Text(
        remember(course, value) { courseNotation(course, value) },
        if (asHeading) modifier.semantics { heading() } else modifier,
        fontSize = size.sp,
        lineHeight = (size * 1.56).sp,
        fontWeight =
            when {
                asHeading -> FontWeight.Bold
                strong -> FontWeight.SemiBold
                else -> null
            },
        fontFamily = if (asHeading) Display else null,
        color = color,
    )
}
