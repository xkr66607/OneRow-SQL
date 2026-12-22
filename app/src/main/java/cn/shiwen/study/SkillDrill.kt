package cn.shiwen.study

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.shiwen.core.*
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*

private suspend fun shortTake(
    ctx: Context,
    limit: Int,
    finish: AtomicBoolean,
    progress: (Int) -> Unit,
): ByteArray =
    withContext(Dispatchers.IO) {
        require(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
        check(!LectureService.state.value.busy)
        require(limit in 1..120)
        val minimum =
            AudioRecord.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        val buffer = ByteArray(3200)
        val out = ByteArrayOutputStream()
        val mic =
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum, 16000),
            )
        try {
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            while (isActive && !finish.get() && out.size() < limit * 32000) {
                val n = mic.read(buffer, 0, minOf(buffer.size, limit * 32000 - out.size()))
                check(n > 0)
                out.write(buffer, 0, n)
                withContext(Dispatchers.Main) { progress(out.size() / 32) }
            }
        } finally {
            runCatching { mic.stop() }
            mic.release()
        }
        ensureActive()
        require(out.size() >= 32)
        out.toByteArray()
    }

@Composable
fun VoiceOrigin(vm: StudyModel, s: Shelf, p: Project) {
    if (p.topic != "精听跟读") return
    val source =
        remember(s.films, p.id) {
            s.films
                .mapNotNull { f ->
                    val i = f.cues.indexOfFirst { it.shadow?.project == p.id }
                    if (i < 0) null else f to f.timeline().singleOrNull { it.first == i }?.second
                }
                .singleOrNull()
        }
    if (source == null) {
        Caption("原片或字幕关联不可用，仍可回听自己的录音。")
        return
    }
    val (f, c) = source
    Panel(bg = Bud) {
        Label("精听跟读")
        if (c == null || c.outdated) Caption("原句或时间待更新，请返回原片核对。")
        else {
            Caption(c.range.range)
            Body(c.body)
        }
        Caption("原片和字幕只在本机引用，不随个人作品分享。")
        Link("回到原声") {
            val from = vm.route.nonce
            vm.job {
                movie(f.id) { v ->
                    val current =
                        v.timeline().singleOrNull { it.second.shadow?.project == p.id }?.second
                    if (current == null) v
                    else
                        v.copy(
                            position = current.range.start,
                            window = current.range,
                            loop = false,
                            stop = true,
                        )
                }
                if (vm.route.nonce == from) vm.go(Place.FILM, f.id)
            }
        }
    }
}

@Composable
fun TakeRecorder(vm: StudyModel, p: Project) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val finish = remember { AtomicBoolean(false) }
    var open by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var elapsed by remember { mutableIntStateOf(0) }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    val limit = p.rehearsal?.takeIf { it.stage == "repeat" }?.duration ?: 120
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { finish.set(true) }
    DisposableEffect(Unit) { onDispose { finish.set(true) } }
    fun start() {
        if (!open || recording) return
        finish.set(false)
        elapsed = 0
        error = ""
        recording = true
        scope.launch {
            try {
                bytes = shortTake(ctx, limit, finish) { elapsed = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "没有录到声音，请检查权限或其他录音任务。仍能手写观察。"
            } finally {
                recording = false
            }
        }
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed && open) start() else error = "没有开启麦克风。仍能手写观察。"
        }
    if (p.draft.ref != null) return
    LightAction(
        when (p.rehearsal?.stage) {
            "repeat" -> "重录这一段"
            "whole" -> "脱稿录整段"
            else -> "录下这次尝试"
        },
    ) {
        open = true
    }
    if (!open) return
    fun cancel() {
        if (busy) return
        if (recording) finish.set(true)
        else {
            open = false
            bytes = null
            elapsed = 0
            error = ""
        }
    }
    AlertDialog(
        onDismissRequest = { if (!recording && bytes == null) cancel() },
        title = { Label("录下这次尝试") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Body("只录获准使用的内容。保留后存入本机资料库，删除项目不会删除录音。", 14)
                Label(stamp(elapsed.toLong()) + " / " + stamp(limit * 1000L))
                if (error.isNotBlank()) Caption(error, color = Ochre)
                if (bytes != null) Caption("片段已录好。保留后可回听，也可直接放弃。")
            }
        },
        confirmButton = {
            val data = bytes
            when {
                recording -> Action("结束录音") { finish.set(true) }
                data != null ->
                    Action("保留这条录音", enabled = !busy) {
                        busy = true
                        vm.job {
                            try {
                                attachTake(p.id, p.draft.id, data)
                                open = false
                                bytes = null
                            } finally {
                                busy = false
                            }
                        }
                    }
                else ->
                    Action("我已获准，开始录音") {
                        if (
                            ContextCompat.checkSelfPermission(
                                ctx,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                        )
                            start()
                        else permission.launch(Manifest.permission.RECORD_AUDIO)
                    }
            }
        },
        dismissButton = {
            if (!recording) Link(if (bytes == null) "取消，改用文字" else "放弃这次录音") { cancel() }
        },
    )
}

@Composable
private fun TakeWindow(
    vm: StudyModel,
    l: Lecture,
    label: String,
    from: Long,
    length: Long,
    target: String,
    slow: Boolean,
    round: RoundNote,
    tagBand: (Clip, Boolean) -> Unit,
    seek: (Long) -> Unit,
) {
    val max = (l.duration - length).coerceAtLeast(0)
    var moving by
        remember(l.id, from, length) { mutableFloatStateOf(from.coerceIn(0, max).toFloat()) }
    val start = moving.toLong().coerceIn(0, max)
    val clip = Clip(start, start + length)
    val noisy = round.hasNoise(clip)
    var pauses by remember(l.id, clip, target, slow, noisy) { mutableStateOf("") }
    Player(vm, l, clip, "回放" + label, slow)
    if (max > 0)
        Slider(
            value = moving,
            modifier = Modifier.semantics {
                contentDescription = label + "起点"
                stateDescription = stamp(start)
            },
            onValueChange = { moving = it },
            onValueChangeFinished = { seek(moving.toLong()) },
            valueRange = 0f..max.toFloat(),
        )
    if (noisy) Caption(if (round.uncertain) "本版已注明有噪声或缺失，不可评。" else "当前片段含噪声标记，不可评。")
    else if (round.noise.size < 12) Link("标记" + label + "这段有噪声") { tagBand(clip, false) }
    round.noise.forEach { b ->
        Link("撤销噪声标记 · " + stamp(b.start) + " – " + stamp(b.end)) { tagBand(b, true) }
    }
    if (target == "停顿" && !noisy && !slow) {
        Link("估算" + label + "的低音量间隔") {
            vm.job {
                val count =
                    withContext(Dispatchers.IO) { PracticeWindow.pauses(db.audio(l.id, clip)) }
                pauses = if (count == null) "声音太短或太弱，无法估计" else "低音量间隔约 $count 次"
            }
        }
        if (pauses.isNotBlank()) Caption(pauses)
    }
}

@Composable
fun SkillDrill(
    vm: StudyModel,
    s: Shelf,
    p: Project,
    a: RoundNote,
    b: RoundNote,
    update: ProjectWriter,
) {
    val left = a.ref?.lookup(s)?.anchor ?: return
    val right = b.ref?.lookup(s)?.anchor ?: return
    val x = s.recording(left.recording)?.takeIf { it.ended && it.duration > 0 } ?: return
    val y = s.recording(right.recording)?.takeIf { it.ended && it.duration > 0 } ?: return
    val r =
        p.rehearsal?.takeIf { it.a == a.id && it.b == b.id }
            ?: PracticeWindow(
                a.id,
                b.id,
                left.markMs,
                right.markMs,
                p.rehearsal?.target ?: "停顿",
                p.rehearsal?.duration ?: 8,
            )
    val length = minOf(r.duration * 1000L, x.duration, y.duration)
    val targets = listOf("停顿", "语速", "节奏")
    val blocked = p.draft.ref != null || p.draft.body.isNotBlank() || p.draft.review.isNotBlank()
    // The preceding slider or playback choice can still be queued when the student taps record.
    fun current(q: Project) = q.rehearsal?.takeIf { it.a == a.id && it.b == b.id } ?: r
    fun change(op: (PracticeWindow) -> PracticeWindow) = update { q ->
        q.copy(rehearsal = op(current(q)))
    }
    fun retake(whole: Boolean) = update { q ->
        check(q.draft.ref == null && q.draft.body.isBlank() && q.draft.review.isBlank())
        val pair = current(q)
        check(q.rounds.any { it.id == pair.a } && q.rounds.any { it.id == pair.b })
        pair.next(q, whole)
    }
    fun mark(round: RoundNote, clip: Clip, remove: Boolean) = update { q ->
        val row = q.rounds.first { it.id == round.id }
        require(row.ref == round.ref)
        q.copy(
            rounds = q.rounds.map { if (it.id == round.id) it.flagNoise(clip, remove) else it },
            rehearsal = current(q),
        )
    }
    Panel(bg = Bud) {
        Label("刻意练习 · 只改一处")
        Caption("拖动进度分别对到同一句，轮流回放。较短时按两段都有的时长截取。")
        PracticeChoices(targets, targets.indexOf(r.target)) { i -> change { it.copy(target = targets[i]) } }
        var seconds by remember(r.duration) { mutableFloatStateOf(r.duration.toFloat()) }
        Caption("片段长度　" + seconds.toInt() + " 秒")
        Slider(
            value = seconds,
            modifier = Modifier.semantics {
                contentDescription = "片段长度"
                stateDescription = seconds.toInt().toString() + " 秒"
            },
            onValueChange = { seconds = it },
            valueRange = 1f..30f,
            steps = 28,
            onValueChangeFinished = { change { it.copy(duration = seconds.toInt()) } },
        )
        PracticeChoices(listOf("原速 1×", "慢练 0.75×"), if (r.slow) 1 else 0) { i ->
            change { it.copy(slow = i == 1) }
        }
        if (r.slow) Caption("只用于听清局部，不计原速表现。")
        TakeWindow(
            vm,
            x,
            "较早录音",
            r.fromA,
            length,
            r.target,
            r.slow,
            a,
            { clip, remove -> mark(a, clip, remove) },
        ) { v ->
            change { it.copy(fromA = v) }
        }
        TakeWindow(
            vm,
            y,
            "较晚录音",
            r.fromB,
            length,
            r.target,
            r.slow,
            b,
            { clip, remove -> mark(b, clip, remove) },
        ) { v ->
            change { it.copy(fromB = v) }
        }
        Caption(
            if (r.target == "停顿") "本机估算两个发声区间之间至少 0.3 秒的低音量间隔。噪声会干扰，不能据此判定进步。"
            else "只测实际片长，语速和节奏由本人回听自评。",
        )
        if (length < r.duration * 1000)
            Caption("共同回放不足 " + r.duration + " 秒。重录最长 " + r.duration + " 秒。")
        if (blocked) Caption("请先保存还没完成的尝试。")
        Caption("回到整段会恢复原速和初次录制条件，实际速度由本人核实。重录保留先前两版。")
        Action("只练这 " + r.duration + " 秒", enabled = !blocked) {
            retake(false)
            vm.notice("已沿用目标，回到上方重录这一段。")
        }
        LightAction("回整段脱稿完成", enabled = !blocked) {
            retake(true)
            vm.notice("已带回原条件，回到上方录整段。")
        }
        PracticeRecordView(vm, s, p, r, blocked) { change { it.copy(stage = "align") } }
    }
}
