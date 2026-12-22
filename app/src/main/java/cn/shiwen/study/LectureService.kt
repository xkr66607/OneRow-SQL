package cn.shiwen.study

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.*
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import cn.shiwen.core.*
import kotlin.math.abs
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Mic(
    val id: String = "",
    val paused: Boolean = false,
    val elapsed: Long = 0L,
    val volume: Float = 0f,
    val problem: String = "",
    val background: Boolean = false,
) {
    val busy
        get() = id.isNotBlank()
}

class LectureService : Service() {
    companion object {
        private val current = MutableStateFlow(Mic())
        val state = current.asStateFlow()
        @Volatile private var pauseRequest = false
        @Volatile private var end = false
        private const val CHANNEL = "class-audio"
        private const val STOP = "cn.shiwen.study.STOP_RECORDING"

        fun pause() {
            if (current.value.busy) pauseRequest = true
        }

        fun resume() {
            if (current.value.busy) pauseRequest = false
        }

        fun finishRecording() {
            end = true
        }

        @Volatile private var starting: Store? = null

        fun start(
            ctx: Context,
            title: String,
            locked: Boolean,
            owner: Store = Store.get(ctx),
        ): String {
            check(!current.value.busy)
            check(
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED,
            )
            val id = uid()
            pauseRequest = false
            end = false
            starting = owner
            current.value = Mic(id = id, background = locked)
            try {
                ContextCompat.startForegroundService(
                    ctx,
                    Intent(ctx, LectureService::class.java)
                        .putExtra("id", id)
                        .putExtra("name", title.take(72))
                        .putExtra("background", locked),
                )
            } catch (e: Exception) {
                starting = null
                current.value = Mic(problem = "当前设备不允许启动，请使用文字记疑。")
                throw e
            }
            return id
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running = false
    private val screenOff =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!state.value.background) pause()
            }
        }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(
            this,
            screenOff,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(paused: Boolean): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val resume =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("lecture", true),
                flags,
            )
        val stop =
            PendingIntent.getService(
                this,
                1,
                Intent(this, LectureService::class.java).setAction(STOP),
                flags,
            )
        return NotificationCompat.Builder(this, CHANNEL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentTitle(if (paused) "拾问 · 录音已暂停" else "拾问 · 正在录课")
            .setContentText("点击回到课堂，录音仅保存在这台设备。")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(resume)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .addAction(android.R.drawable.ic_media_pause, "结束并保存", stop)
            .build()
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            end = true
            if (!running) stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        val id = intent?.getStringExtra("id")
        val local = starting
        if (id == null || current.value.id != id || local == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        starting = null
        val manager = getSystemService(NotificationManager::class.java)
        try {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "课堂录音", NotificationManager.IMPORTANCE_LOW),
            )
            if (Build.VERSION.SDK_INT >= 30)
                startForeground(
                    201,
                    notification(false),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            else startForeground(201, notification(false))
        } catch (_: Exception) {
            current.value = Mic(problem = "录音未能启动，检查麦克风权限后可重试。")
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        scope.launch {
            var talk =
                Lecture(
                    id,
                    intent.getStringExtra("name")?.takeIf { it.isNotBlank() } ?: "课堂录音",
                    background = intent.getBooleanExtra("background", false),
                )
            var mic: AudioRecord? = null
            var saved = 0L
            var slot = 0
            val chunk = ByteArray(32000)
            var pending = 0
            var paused = false
            var error = ""
            var started = false
            var chunksAtLastSave = 0
            try {
                local.init()
                local.lecture(talk)
                val min =
                    AudioRecord.getMinBufferSize(
                        16000,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                    )
                check(min > 0)
                mic =
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        16000,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(min * 2, 64000),
                    )
                check(mic.state == AudioRecord.STATE_INITIALIZED)
                mic.startRecording()
                started = true
                check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                while (isActive && !end) {
                    if (
                        ContextCompat.checkSelfPermission(
                            this@LectureService,
                            Manifest.permission.RECORD_AUDIO,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        error = "权限已撤回，已停止录音。"
                        break
                    }
                    if (pauseRequest) {
                        if (!paused) {
                            paused = true
                            mic.stop()
                            val point = saved + pending / 32
                            talk = talk.copy(gaps = (talk.gaps + point).distinct())
                            local.lecture(talk)
                            current.value = current.value.copy(paused = true, volume = 0f)
                            manager.notify(201, notification(true))
                        }
                        delay(80)
                        continue
                    }
                    if (paused) {
                        mic.startRecording()
                        paused = false
                        manager.notify(201, notification(false))
                    }
                    if (
                        Build.VERSION.SDK_INT >= 29 &&
                            mic.activeRecordingConfiguration?.isClientSilenced == true
                    ) {
                        pauseRequest = true
                        current.value = current.value.copy(problem = "其他应用占用了麦克风，已暂停。")
                        continue
                    }
                    val n = mic.read(chunk, pending, minOf(3200, chunk.size - pending))
                    check(n > 0)
                    var peak = 0
                    for (i in pending + 1 until pending + n step 32) peak =
                        maxOf(peak, abs(chunk[i].toInt()))
                    pending += n
                    if (pending == chunk.size) {
                        local.db.part(id, slot++, chunk)
                        pending = 0
                        saved += 1000
                        talk = talk.copy(duration = saved)
                        if (slot - chunksAtLastSave >= 1) {
                            local.lecture(talk)
                            chunksAtLastSave = slot
                        }
                    }
                    current.value =
                        current.value.copy(
                            elapsed = saved + pending / 32,
                            volume = (peak / 110f).coerceIn(.05f, 1f),
                            paused = false,
                            problem = "",
                        )
                    if (saved >= 3 * 3600_000 || filesDir.usableSpace < 16 * 1024 * 1024L) {
                        error = "达到单次录制上限或存储空间不足，录课已结束。"
                        break
                    }
                }
            } catch (_: Exception) {
                error = "录音被中断，仅保留实际录到的内容。"
            } finally {
                runCatching { if (started) mic?.stop() }
                mic?.release()
                withContext(NonCancellable) {
                    runCatching {
                        if (pending >= 32) {
                            val n = pending / 32
                            local.db.part(id, slot, chunk.copyOf(n * 32))
                            saved += n
                        }
                        local.lecture(talk.copy(ended = true, duration = saved, problem = error))
                    }
                        .onFailure { error = "保存遇到问题，请检查可用空间和已保存的时长。" }
                    withContext(Dispatchers.Main) {
                        current.value = Mic(problem = error)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        running = false
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        end = true
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        end = true
        scope.cancel()
        super.onDestroy()
    }
}

suspend fun playClip(
    db: Vault,
    id: String,
    slot: Clip,
    slow: Boolean = false,
    onProgress: (Long) -> Unit,
) =
    withContext(Dispatchers.IO) {
        check(slot.length > 0)
        val min =
            AudioTrack.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        val track =
            AudioTrack.Builder()
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(16000)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(min, 16000))
                .build()
        try {
            if (slow)
                track.playbackParams = android.media.PlaybackParams().setSpeed(0.75f).setPitch(1f)
            track.play()
            var t = slot.start
            while (t < slot.end) {
                ensureActive()
                val stop = minOf(t + 5000, slot.end)
                val data = db.audio(id, Clip(t, stop))
                var i = 0
                while (i < data.size) {
                    ensureActive()
                    val n = track.write(data, i, minOf(6400, data.size - i))
                    check(n > 0)
                    i += n
                    onProgress(slot.start + track.playbackHeadPosition / 16)
                }
                t = stop
            }
            withTimeoutOrNull(3000) {
                while (track.playbackHeadPosition / 16 < slot.length) delay(30)
            }
        } finally {
            runCatching {
                track.pause()
                track.flush()
            }
            track.release()
        }
    }
