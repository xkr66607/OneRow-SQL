package cn.shiwen.study

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.random.Random

// Low-amplitude mono PCM. No recording permission, file, network or device volume changes.
private fun makeNoise(): AudioTrack {
    val rate = 16000
    val samples = ShortArray(rate * 3) { Random.nextInt(-850, 851).toShort() }
    val track =
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
    return try {
        check(track.write(samples, 0, samples.size) == samples.size)
        check(track.setLoopPoints(0, samples.size, -1) == AudioTrack.SUCCESS)
        track.play()
        track
    } catch (e: Exception) {
        track.release()
        throw e
    }
}

@Composable
private fun WhiteNoise() {
    val lifecycle = LocalLifecycleOwner.current
    var track by remember { mutableStateOf<AudioTrack?>(null) }
    var error by remember { mutableStateOf(false) }
    fun stop() {
        track?.release()
        track = null
    }
    DisposableEffect(lifecycle) {
        val listener = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) stop()
        }
        lifecycle.lifecycle.addObserver(listener)
        onDispose {
            lifecycle.lifecycle.removeObserver(listener)
            stop()
        }
    }
    Link(if (track == null) "播放轻白噪音" else "关闭白噪音") {
        error = false
        if (track != null) stop()
        else
            try {
                track = makeNoise()
            } catch (_: Exception) {
                error = true
            }
    }
    Caption(if (error) "当前无法播放白噪音，计时不受影响。" else "只在当前页面播放，暂停或离开即停。")
}

@Composable
internal fun FocusAids(vm: StudyModel, running: Boolean, finished: Boolean, remaining: Long) {
    val threshold = LocalComfort.current.reminder
    when {
        finished -> Notice("已到时间，结束前可以补记实际完成的内容。")
        running && threshold > 0 && remaining <= threshold * 60000L -> Notice("快到时间了，可以记下下一步。")
    }
    if (running && !finished) WhiteNoise()
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    Panel(pad = 12, gap = 8) {
        Link(if (open) "收起并清除查词" else "临时查词", Modifier.fillMaxWidth()) {
            query = ""
            open = !open
        }
        if (open) {
            Caption(
                "查询本机概念卡。" + (if (running) "计时继续，随时可以手动暂停。" else "保留当前计时状态。") + "不会保存搜索词或更改学习判断。",
            )
            Field(query, { query = it }, "临时查找概念", "中文、英文或学科", max = 80)
            if (query.isNotBlank()) {
                val matches =
                    remember(query) {
                        vm.lexicon.all
                            .filter { (it.name + it.en + it.subject).contains(query.trim(), true) }
                            .take(4)
                    }
                Caption(if (matches.isEmpty()) "没有匹配的本机概念卡。" else "最多显示四张本机概念卡")
                matches.forEach { term ->
                    Label(term.name + " · " + term.en)
                    Body(term.explain)
                    Caption(term.example)
                }
            }
        }
    }
}
