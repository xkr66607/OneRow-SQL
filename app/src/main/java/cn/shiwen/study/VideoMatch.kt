package cn.shiwen.study

import cn.shiwen.core.CourseInfo
import java.text.Normalizer

internal data class VideoMatch(
    val course: String,
    val title: String,
    val lesson: String,
    val topic: String,
    val term: String,
    val elective: Boolean,
)

private val space = Regex("\\s")
private val broad =
    Regex(
        "基本|基础|模型|理论|计算|思考|说明|判断|方法|过程|问题|概念|定义|性质|分类|类型|原理|应用|区别|练习|例题|变化|分析|比较|案例|使用|复习|注意|选学|实践|实验|训练|步骤|条件|常用|表示|关系|一般|其他|起点|数据|意义|组成|表达|构造|概述|核心|材料|结构|特点|原文|积分|基本概念|基本性质|基本方法|基本原理|常见问题",
    )
private val negative =
    Regex("(?:不|未|非|排除|不讲|不要|不用|并非|不能用|不是|不含|没有|误写|不涉及|不讨论|无需|有误|说错了|是否|不考|跳过)[“「‘(]*$")
private val rejected = Regex("^[”」’)]*(?:有误|不适用|错误|不成立|不对|说错|不考)")
private val suffix = Regex("(?:积分法|定理|公式|原理|法)$")
private val header = Regex("^(?:$|[第(·/、:，,\\-]|\\d)")
private val splitTitle = Regex("[、:·，,()与和的或及]")
private val electiveTag = Regex("^选学\\s*·\\s*")
private val words = Regex("[a-z\\u4e00-\\u9fff]")

private fun String.foldTitle() =
    Normalizer.normalize(this, Normalizer.Form.NFKC).lowercase().replace(space, "")

private fun Char.latinOrDigit() = this in 'a'..'z' || this in '0'..'9'

private fun String.hasCue(term: String): Boolean {
    var from = 0
    while (true) {
        val start = indexOf(term, from)
        if (start < 0) return false
        val end = start + term.length
        val before = substring(maxOf(0, start - 12), start)
        val after = substring(end, minOf(length, end + 6))
        if (
            !negative.containsMatchIn(before) &&
                !rejected.containsMatchIn(after) &&
                !(term.first() in 'a'..'z' && before.lastOrNull()?.latinOrDigit() == true) &&
                !(term.last() in 'a'..'z' && after.firstOrNull()?.latinOrDigit() == true)
        )
            return true
        from = end
    }
}

// Match the current, checked text only. A title can narrow the search, never supply a cue.
internal fun videoMatches(
    catalog: List<CourseInfo>,
    course: String,
    confirmed: String,
): List<VideoMatch> {
    val source = confirmed.take(8100).foldTitle()
    if (source.isEmpty()) return emptyList()
    val heading = course.foldTitle()
    val names = catalog.map { c ->
        c to
            ((listOf(c.title) + c.aliases)
                .map { it.foldTitle() }
                .filter {
                    it.length >= 2 &&
                        heading.startsWith(it) &&
                        header.containsMatchIn(heading.drop(it.length))
                }
                .maxOfOrNull { it.length } ?: 0)
    }
    val width = names.maxOfOrNull { it.second } ?: return emptyList()
    val scopes = names.filter { it.second == width }
    val minSize = if (width > 0 && scopes.size == 1) 2 else 3
    val hits = mutableListOf<Pair<VideoMatch, Int>>()
    for ((c, _) in scopes) {
        for (chapter in c.chapters) {
            for (l in chapter.lessons) {
                val full = l.title.replace(electiveTag, "").foldTitle()
                val tokens = full.split(splitTitle)
                val found =
                    (listOf(full) + tokens + tokens.map { it.replace(suffix, "") })
                        .distinct()
                        .filter {
                            it.length >= minSize &&
                                words.containsMatchIn(it) &&
                                !broad.matches(it) &&
                                source.hasCue(it)
                        }
                val term = found.maxByOrNull { it.length } ?: continue
                val score =
                    term.length * 10 +
                        (if (full == term) 20 else 0) +
                        (if (full.startsWith(term)) 1 else 0) +
                        (if (found.any { it !in term }) 5 else 0)
                hits.add(VideoMatch(c.id, c.title, l.id, l.title, term, l.elective) to score)
            }
        }
    }
    val counts = hits.groupingBy { it.first.term }.eachCount()
    val ranked =
        hits
            .filter { counts.getValue(it.first.term) <= 3 }
            .sortedWith(
                compareByDescending<Pair<VideoMatch, Int>> { it.second }
                    .thenBy { it.first.elective }
                    .thenBy { it.first.course },
            )
    val cue = ranked.firstOrNull()?.first?.term ?: return emptyList()
    return ranked.filter { it.first.term == cue }.take(2).map { it.first }
}
