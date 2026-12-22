package cn.shiwen.study

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

internal data class LearningComfort(
    val large: Boolean = false,
    val still: Boolean = false,
    val quiet: Boolean = false,
    val feedback: Boolean = true,
    val reminder: Int = 0,
)

internal val LocalComfort = compositionLocalOf { LearningComfort() }
private val LocalWriteComfort = compositionLocalOf<(LearningComfort?) -> Unit> { {} }

private val NoBuzz =
    object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
    }

@Composable
internal fun WithLearningComfort(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val store =
        remember(context) {
            context.getSharedPreferences("display-v1", Context.MODE_PRIVATE)
        }
    var settings by
        remember(store) {
            mutableStateOf(
                LearningComfort(
                    large = store.getBoolean("large", false),
                    still = store.getBoolean("still", false),
                    quiet = store.getBoolean("quiet", false),
                    feedback = store.getBoolean("feedback", true),
                    reminder =
                        store.getInt("reminder", 0).takeIf { it in listOf(1, 3, 5, 10) } ?: 0,
                ),
            )
        }
    val write =
        remember(store) {
            { next: LearningComfort? ->
                if (next == null) store.edit().clear().apply()
                else
                    store
                        .edit()
                        .putBoolean("large", next.large)
                        .putBoolean("still", next.still)
                        .putBoolean("quiet", next.quiet)
                        .putBoolean("feedback", next.feedback)
                        .putInt("reminder", next.reminder)
                        .apply()
                settings = next ?: LearningComfort()
            }
        }
    val density = LocalDensity.current
    // Keep a larger system font intact. Do not rescale dp or media coordinates.
    val adjusted =
        remember(density, settings.large) {
            if (settings.large) Density(density.density, maxOf(1.25f, density.fontScale))
            else density
        }
    CompositionLocalProvider(
        LocalComfort provides settings,
        LocalWriteComfort provides write,
        LocalDensity provides adjusted,
        LocalHapticFeedback provides
            (if (settings.feedback) LocalHapticFeedback.current else NoBuzz),
        content = content,
    )
}

@Composable
internal fun withPressFeedback(click: () -> Unit): () -> Unit {
    val feedback = LocalHapticFeedback.current
    return {
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        click()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FocusReminder() {
    val prefs = LocalComfort.current
    val write = LocalWriteComfort.current
    Label("收尾提醒")
    Caption("只在专注页面显示，可随时关闭。")
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(0, 1, 3, 5, 10).forEach { minutes ->
            Choose(if (minutes == 0) "关闭收尾提醒" else "还剩 $minutes 分钟时", minutes == prefs.reminder) {
                write(prefs.copy(reminder = minutes))
            }
        }
    }
}

@Composable
internal fun ComfortPanel() {
    val current = LocalComfort.current
    val write = LocalWriteComfort.current
    var open by rememberSaveable { mutableStateOf(false) }
    Panel(pad = 14, gap = 10) {
        Link(if (open) "收起显示与操作偏好" else "显示与操作偏好") { open = !open }
        if (open) {
            Toggle("大号文字", current.large, "保留更大的系统字号。") { write(current.copy(large = it)) }
            Toggle("减少动态效果", current.still, "关闭应用页面切换和自动滚动动画。") { write(current.copy(still = it)) }
            Toggle("网课默认静音", current.quiet, "导入字幕后，静音时仍可逐句阅读和校对。") {
                write(current.copy(quiet = it))
            }
            Toggle("按钮轻触反馈", current.feedback, "受设备与系统设置限制。") { write(current.copy(feedback = it)) }
            FocusReminder()
            Link("恢复默认并清除本机偏好") { write(null) }
            Caption("只保存在本机，不随学习记录同步。")
        }
    }
}
