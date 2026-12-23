package cn.shiwen.study

import androidx.compose.runtime.*
import cn.shiwen.core.Profile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ModelAllowance(profile: Profile) {
    val scope = rememberCoroutineScope()
    var waiting by remember(profile) { mutableStateOf(false) }
    var line by remember(profile) { mutableStateOf("") }
    Caption("网关按请求计次。取消或超时仍可能占用一次，再试会重新计次。次数不代表账户余额。")
    LightAction(if (waiting) "正在查询…" else "核对剩余次数", enabled = !waiting) {
        waiting = true
        line = ""
        scope.launch {
            try {
                val result = Gateway.connect(profile.gateway, profile.token)
                line =
                    if (profile.modelTarget.isNotBlank() && result.label != profile.modelTarget)
                        "模型已更换，请重新连接后再发送。"
                    else
                        result.label +
                            (result.remaining?.let { " · 查询时剩余 $it 次" } ?: " · 网关未设次数上限") +
                            if (result.remaining == 0) "。可以先用本机辅导，稍后再核对。" else ""
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                line = "暂时查不到余量，未向模型提交问题。"
            } finally {
                waiting = false
            }
        }
    }
    if (line.isNotEmpty()) Caption(line)
}
