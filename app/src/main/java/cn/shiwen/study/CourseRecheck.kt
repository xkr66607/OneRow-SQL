package cn.shiwen.study

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import cn.shiwen.core.*

@Composable
fun CourseUpdates(vm: StudyModel, w: Workbook, c: Syllabus) {
    val list = remember(c, w) { c.changes(w) }
    if (list.isEmpty()) return
    var open by remember(c.id) { mutableStateOf(false) }
    var limit by remember(c.id) { mutableIntStateOf(5) }
    val n = list.count { it.restore }
    Link("新版与你有关的变化 · " + list.size + " 处" + if (n > 0) "，可恢复 " + n + " 题" else "") { open = !open }
    if (!open) return
    Caption("对照本机旧版答卷和打开过的段落。核对依据为「" + c.title + "」" + c.version + " 自编讲义，原答和自评都保留。")
    for (row in list.take(limit)) {
        Panel {
            Caption("第 " + row.lesson + " 节 · " + row.from + " → " + c.version)
            Head(row.heading, 17)
            val s = row.sheet
            val a = row.answer
            if (a != null) Body("我的原答　" + a.chosen)
            Caption("当时看到的内容")
            SelectionContainer { Body(row.before, 15) }
            Label("本版依据", 15, Pine)
            SelectionContainer { Body(row.after, 15) }
            Caption(row.reason)
            if (s != null && a != null) {
                if (row.restore || a.correction != null)
                    Action(if (row.restore) "确认恢复计分" else "撤销这次更正") {
                        val undo = a.correction != null
                        vm.job {
                            workbook { it.correct(c, s, a, undo) }
                            vm.notice(if (undo) "已恢复旧版判定。" else "已恢复计分。原有提示记录与自评不变。")
                        }
                    }
                Link("查原答卷") { vm.go(Place.MARKED, s.id) }
            }
        }
    }
    if (list.size > limit) Link("继续核对") { limit += 10 }
}
