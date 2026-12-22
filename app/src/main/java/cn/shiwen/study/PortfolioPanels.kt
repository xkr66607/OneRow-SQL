package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*

@Composable
internal fun PublicPortfolioDialog(
    rows: List<Artifact>,
    links: List<OriginLink>,
    close: () -> Unit,
    save: (Map<String, String>) -> Unit,
) {
    var chosen by remember(rows) { mutableStateOf(emptyMap<String, String>()) }
    var agreed by remember(rows) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = close,
        title = { Head("公开版 · 只保留本人参与", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Body("可逐项选出愿意公开的分工。正文不带原题、署名、原文、标题、日期或手填说明。不会改写私人档案。")
                rows.forEachIndexed { i, w ->
                    val link = w.inspect(links).link
                    val options = publicRoles(link)
                    Label("作品 " + (i + 1) + " · " + (link?.ref?.kind ?: "线下证明") + " · " + w.report.help)
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (role in options) Choose(
                            role,
                            (chosen[w.id] ?: options.first()) == role,
                        ) {
                            chosen = chosen + (w.id to role)
                            agreed = false
                        }
                    }
                }
                HorizontalDivider(color = Mist)
                Body(publicPortfolio(rows, links, chosen))
                Toggle("已核对本人分工与公开范围", agreed, "文件下载后无法远程收回。") { agreed = it }
            }
        },
        confirmButton = {
            TextButton(enabled = agreed, onClick = { save(chosen) }) { Text("导出公开版文字") }
        },
        dismissButton = { TextButton(onClick = close) { Text("关闭") } },
    )
}

@Composable
internal fun NotifyWithdrawalDialog(work: Artifact, close: () -> Unit) {
    val code = remember(work) { work.withdrawalCode() }
    AlertDialog(
        onDismissRequest = close,
        title = { Head("向持有旧档案的人说明撤回", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Body("长按复制核对码，通过你们认识的联系方式转交。接收人需在对应的未核对导入记录选择“核对撤回”。这里只辅助比对，不会联系他人或收回已下载文件。")
                SelectionContainer { Text(code) }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("关闭") } },
    )
}

@Composable
internal fun RecallCopyDialog(vm: StudyModel, work: Artifact, close: () -> Unit) {
    var code by remember(work) { mutableStateOf("") }
    var agree by remember(work) { mutableStateOf(false) }
    var warning by remember(work) { mutableStateOf("") }
    var busy by remember(work) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Head("核对一条撤回请求", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Body(
                    work.report.term +
                        " · " +
                        work.report.title +
                        " · " +
                        work.report.by.ifEmpty { "未署名" },
                )
                Body("只处理本机这份未核对的导入副本。确认后将移除它，同编号旧文件不能再次导入。核对码只能匹配记录，无法证明发件人身份。")
                Field(
                    code,
                    {
                        code = it
                        agree = false
                        warning = ""
                    },
                    "原作者提供的撤回核对码",
                    max = 60,
                )
                Toggle("我已向原作者核实", agree, "同意移除本机这份导入副本。") { agree = it }
                if (warning.isNotEmpty()) Caption(warning, color = Ochre)
            }
        },
        confirmButton = {
            TextButton(
                enabled = agree && code.isNotBlank() && !busy,
                onClick = {
                    if (!work.matchesWithdrawal(code)) warning = "核对码与本条来源、署名或版本不符，已保留原记录。"
                    else {
                        busy = true
                        val checked = code
                        vm.job {
                            try {
                                journal { it.retireImported(work, checked, agree) }
                                close()
                                vm.notice("已移除该导入副本，旧文件不能将其恢复。")
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
            ) {
                Text("核对并移除这份副本")
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = close) { Text("取消") } },
    )
}
