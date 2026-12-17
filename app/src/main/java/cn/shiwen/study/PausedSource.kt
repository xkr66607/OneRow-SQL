package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun PausedSource(vm: StudyModel, s: Shelf, e: Entry) {
    var dialog by remember { mutableStateOf("") }
    val children = s.items.count { it.links.any { ref -> ref.ownerId == e.id } }
    FlowPage(vm, "材料已停用") {
        Head(formatTime(e.created))
        Notice("旧引用、搜索、复测、模型问答和导出已暂停。仍可查阅本人填写的回答和笔记。", "仅在本机限制使用", Sand)
        if (e.blockedBy.isEmpty()) {
            Action("恢复使用原材料", Modifier.fillMaxWidth()) { dialog = "on" }
        } else {
            Label("需要先恢复以下原件")
            e.blockedBy.forEach { id ->
                s.entry(id)?.let { src ->
                    Panel(pad = 12) {
                        LineItem(
                            "原材料 · " + formatTime(src.created),
                            Icons.Outlined.Lock,
                            src.kind.label,
                        ) {
                            vm.item(src.id)
                        }
                    }
                }
            }
        }
        if (e.note.isNotBlank())
            Panel {
                Label("个人笔记")
                Body(e.note)
            }
        e.attempts.asReversed().forEach { a ->
            Panel {
                Caption("我的作答 · " + formatTime(a.at))
                Body(a.submitted.response)
                listOf(
                        a.submitted.reasoning,
                        a.submitted.link,
                        a.submitted.limit,
                        a.follow,
                        a.takeaway,
                    )
                    .filter { it.isNotBlank() }
                    .forEach { Body(it, 14, Sub) }
            }
        }
        Link("彻底删除", color = Red) { dialog = "delete" }
    }
    if (dialog == "on")
        Confirm(
            "确认仍有使用权限？",
            "这是本机资料管理。恢复后，其他来源均可用的相关条目会重新出现，不会自动向外部发送。",
            "确认恢复",
            close = { dialog = "" },
        ) {
            vm.job {
                restrict(e.id, false)
                vm.item(e.id)
            }
        }
    if (dialog == "delete")
        Confirm(
            "彻底删除已停用的资料？",
            "将删除这份资料与关联的 $children 条记录，包括作答和全部个人笔记。已导出的文件仍然保留，操作无法撤销。",
            "彻底删除",
            true,
            { dialog = "" },
        ) {
            vm.job {
                delete(e.id, true)
                vm.home(Place.LIBRARY)
            }
        }
}
