package cn.shiwen.study

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.*
import cn.shiwen.core.now
import kotlin.math.abs
import kotlinx.coroutines.*

internal enum class CameraStage {
    IDLE,
    PREPARING,
    PREVIEW,
    STARTING,
    LIVE,
    SAVING,
    PAUSED,
    DONE,
}

internal fun videoRemaining(bytes: Long, elapsed: Long, sound: Boolean): Long {
    val bySpace =
        (bytes - VIDEO_RESERVE).coerceAtLeast(0) * 8000 / (VIDEO_RATE + if (sound) 64000 else 0)
    return minOf((VIDEO_TIME - elapsed).coerceAtLeast(0), bySpace)
}

internal fun boardPixels(bitmap: Bitmap): IntArray {
    val small = Bitmap.createScaledBitmap(bitmap, 40, 24, true)
    val result = IntArray(960)
    small.getPixels(result, 0, 40, 0, 0, 40, 24)
    for (i in result.indices) {
        val c = result[i]
        result[i] = ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10
    }
    if (bitmap !== small) small.recycle()
    return result
}

internal fun changedBoard(a: IntArray, b: IntArray) =
    a.isNotEmpty() &&
        a.size == b.size &&
        a.indices.count { abs(a[it] - b[it]) > 36 } >= .16 * a.size

internal fun enoughContrast(pixels: IntArray) =
    pixels.isNotEmpty() &&
        pixels.max() - pixels.min() >= 40 &&
        (1 until pixels.size).count { abs(pixels[it] - pixels[it - 1]) > 18 } > pixels.size * .015

/**
 * Foreground only. Camera2 + MediaRecorder share the same sensor stream. Each resume starts an
 * independent MP4 so playback never crosses a pause.
 */
@Suppress("DEPRECATION")
internal class ClassCamera(
    context: Context,
    private val archive: VideoArchive,
    initial: VideoLecture?,
    private val capacity: () -> Long = { context.applicationContext.filesDir.usableSpace },
    private val segmentBytes: Long = VIDEO_SEGMENT_BYTES,
) : TextureView.SurfaceTextureListener {
    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val power = ctx.getSystemService(PowerManager::class.java)
    private var generation = 0
    private var device: CameraDevice? = null
    private var recorder: MediaRecorder? = null
    private var session: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var view: TextureView? = null
    private var size = Size(1280, 720)
    private var sensorRotation = 90
    private var audio = false
    private var part = VideoSegment(audio = false)
    private var upcoming: VideoSegment? = null
    private var started = 0L
    private var baseTime = 0L
    private var scene: IntArray? = null
    private var compared = 0L
    private var lastAuto = -12000L
    private var disposed = false
    private var stoppedDuringStart = false
    private var lastWrite: Job? = null
    private var writeFailure = false
    private var waiting = 0
    private var cameraId = ""

    var stage by mutableStateOf(CameraStage.IDLE)
        private set

    var ratio by mutableFloatStateOf(9f / 16f)
        private set

    var lesson by mutableStateOf(initial)
        private set

    var elapsed by mutableLongStateOf(initial?.capturedMs ?: 0)
        private set

    var available by mutableLongStateOf(capacity())
        private set

    var page by mutableIntStateOf(initial?.marks?.lastOrNull()?.page ?: 0)
    var message by mutableStateOf("")
        private set

    val showing
        get() =
            stage in
                listOf(
                    CameraStage.PREPARING,
                    CameraStage.PREVIEW,
                    CameraStage.STARTING,
                    CameraStage.LIVE,
                )

    fun attach(texture: TextureView) {
        view = texture
        texture.surfaceTextureListener = this
        if (texture.isAvailable) texture.surfaceTexture?.let { open(it) }
    }

    private fun hot() =
        Build.VERSION.SDK_INT >= 29 &&
            power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

    fun preview(sound: Boolean) {
        if (disposed || stage !in listOf(CameraStage.IDLE, CameraStage.PAUSED)) return
        available = capacity()
        message =
            when {
                ctx.checkSelfPermission(Manifest.permission.CAMERA) !=
                    PackageManager.PERMISSION_GRANTED -> "相机未授权。未启动录音，可以只写笔记。"
                sound &&
                    ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                        PackageManager.PERMISSION_GRANTED -> "麦克风未授权。取消同时录音后可录无声视频。"
                hot() -> "设备温度过高，请稍后再试。"
                available < VIDEO_RESERVE -> "剩余空间不足 96 MiB，请先腾出空间或只记文字。"
                elapsed >= VIDEO_TIME || (lesson?.parts?.size ?: 0) >= 500 -> "本节已达录制上限，请另开一节。"
                else -> ""
            }
        if (message.isNotBlank()) return
        generation++
        audio = sound
        part = VideoSegment(audio = audio)
        upcoming = null
        stage = CameraStage.PREPARING
        val token = generation
        main.postDelayed(
            {
                if (token == generation && stage == CameraStage.PREPARING)
                    interrupt("无法完成取景，请检查设备后重试。")
            },
            12000,
        )
    }

    private fun rotation() = (view?.display?.rotation ?: Surface.ROTATION_0) * 90

    private fun orientation() = (sensorRotation - rotation() + 360) % 360

    private fun transform() {
        val texture = view ?: return
        val w = texture.width.toFloat()
        val h = texture.height.toFloat()
        if (w <= 0f || h <= 0f) return
        ratio =
            if (orientation() % 180 == 0) size.width.toFloat() / size.height
            else size.height.toFloat() / size.width
        val m = Matrix()
        val degrees = rotation()
        if (degrees % 180 != 0) m.setScale(h / w, w / h, w / 2, h / 2)
        m.postRotate(-degrees.toFloat(), w / 2, h / 2)
        texture.setTransform(m)
    }

    @SuppressLint("MissingPermission")
    private fun open(texture: SurfaceTexture) {
        if (stage != CameraStage.PREPARING || disposed || previewSurface != null) return
        val token = generation
        runCatching {
            val manager = ctx.getSystemService(CameraManager::class.java)
            cameraId =
                checkNotNull(
                    manager.cameraIdList.firstOrNull {
                        manager
                            .getCameraCharacteristics(it)
                            .get(CameraCharacteristics.LENS_FACING) ==
                            CameraCharacteristics.LENS_FACING_BACK
                    },
                )
            val details = manager.getCameraCharacteristics(cameraId)
            sensorRotation = details.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            val map =
                checkNotNull(details.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP))
            val previewSizes = map.getOutputSizes(SurfaceTexture::class.java).toSet()
            size =
                checkNotNull(
                    map.getOutputSizes(MediaRecorder::class.java)
                        .filter { it in previewSizes && it.width <= 1920 && it.height <= 1080 }
                        .minByOrNull { abs(it.width - 1280) + abs(it.height - 720) },
                )
            texture.setDefaultBufferSize(size.width, size.height)
            transform()
            previewSurface = Surface(texture)
            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (token != generation || disposed) {
                            camera.close()
                            return
                        }
                        device = camera
                        runCatching { prepare(camera, token) }
                            .onFailure { interrupt("设备无法准备录像。可尝试无声录像或改用文字。") }
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        if (token == generation) interrupt("相机断开")
                        camera.close()
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        if (token == generation) interrupt("相机被占用或设备暂不可用")
                        camera.close()
                    }
                },
                main,
            )
        }
            .onFailure { interrupt("后置相机不可用。可使用已有图片或文字笔记。") }
    }

    private fun prepare(camera: CameraDevice, token: Int) {
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        recorder = r
        if (audio) r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        r.setVideoSize(size.width, size.height)
        r.setVideoFrameRate(30)
        r.setVideoEncodingBitRate(VIDEO_RATE)
        if (audio) {
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(64000)
            r.setAudioChannels(1)
        }
        r.setOrientationHint(orientation())
        r.setOutputFile(archive.raw(part))
        r.setMaxFileSize(segmentBytes)
        r.setOnErrorListener { _, _, _ -> if (token == generation) interrupt("设备录制中断") }
        r.setOnInfoListener { rec, event, _ ->
            if (token == generation && stage == CameraStage.LIVE) {
                when (event) {
                    MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_APPROACHING -> {
                        val next = VideoSegment(audio = audio)
                        runCatching {
                            rec.setNextOutputFile(archive.raw(next))
                            upcoming = next
                        }
                            .onFailure { interrupt("无法写入下一段，已结束当前段") }
                    }
                    MediaRecorder.MEDIA_RECORDER_INFO_NEXT_OUTPUT_FILE_STARTED -> {
                        val next = upcoming
                        if (next == null) interrupt("分段中断")
                        else {
                            val duration = activeTime()
                            val old = part
                            part = next
                            upcoming = null
                            started = SystemClock.elapsedRealtime()
                            baseTime += duration
                            enqueue { v ->
                                val pieces =
                                    v.parts.map { p ->
                                        if (p.id == old.id)
                                            p.copy(
                                                duration = duration,
                                                capturedMs = duration,
                                                reason = "连续分段",
                                            )
                                        else p
                                    }
                                archive.update(v.copy(parts = pieces + next))
                            }
                        }
                    }
                    MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED ->
                        interrupt("设备已停止写入，检查已录部分")
                }
            }
        }
        if (audio && Build.VERSION.SDK_INT >= 29) {
            r.registerAudioRecordingCallback(
                ctx.mainExecutor,
                object : AudioManager.AudioRecordingCallback() {
                    override fun onRecordingConfigChanged(
                        configs: MutableList<AudioRecordingConfiguration>?,
                    ) {
                        if (token == generation && configs?.any { it.isClientSilenced } == true)
                            interrupt("麦克风被系统中断")
                    }
                },
            )
        }
        r.prepare()
        val surface = checkNotNull(previewSurface)
        camera.createCaptureSession(
            listOf(surface, r.surface),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    if (token != generation || disposed) {
                        s.close()
                        return
                    }
                    session = s
                    runCatching {
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                        request.addTarget(surface)
                        s.setRepeatingRequest(request.build(), null, main)
                        stage = CameraStage.PREVIEW
                    }
                        .onFailure { interrupt("无法启动实时预览") }
                }

                override fun onConfigureFailed(s: CameraCaptureSession) {
                    if (token == generation) interrupt("相机不支持当前录像配置")
                    s.close()
                }
            },
            main,
        )
    }

    private fun activeTime() = (SystemClock.elapsedRealtime() - started).coerceAtLeast(0)

    fun start(title: String) {
        if (stage != CameraStage.PREVIEW || disposed) return
        stage = CameraStage.STARTING
        stoppedDuringStart = false
        writeFailure = false
        scope.launch {
            try {
                val v =
                    lesson
                        ?: VideoLecture(
                            title.trim().take(60).ifBlank { formatTime(now(), "M月d日") + " 课堂录像" },
                        )
                val opened = archive.begin(v, part)
                lesson = opened
                if (stoppedDuringStart || disposed) error("interrupted")
                val request =
                    checkNotNull(device).createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                request.addTarget(checkNotNull(previewSurface))
                request.addTarget(checkNotNull(recorder).surface)
                checkNotNull(session).setRepeatingRequest(request.build(), null, main)
                checkNotNull(recorder).start()
                started = SystemClock.elapsedRealtime()
                baseTime = v.capturedMs
                stage = CameraStage.LIVE
                scene = null
                compared = -3000L
                lastAuto = -12000L
                message = ""
            } catch (_: Exception) {
                val opened = lesson?.takeIf { it.parts.lastOrNull()?.id == part.id }
                closePreview(remove = opened == null)
                if (opened != null)
                    lesson = runCatching { archive.finish(opened.id) }.getOrNull() ?: opened
                stage = if (lesson == null) CameraStage.IDLE else CameraStage.PAUSED
                message = "无法开始录像。请检查权限、设备和本机空间。"
                if (disposed) scope.cancel()
            }
        }
    }

    private fun enqueue(change: suspend (VideoLecture) -> VideoLecture) {
        val prior = lastWrite
        lastWrite = scope.launch {
            prior?.join()
            try {
                if (!writeFailure) lesson = change(checkNotNull(lesson))
            } catch (_: Exception) {
                writeFailure = true
                interrupt("写入中断，已停止。请检查本机空间。")
            }
        }
    }

    fun tick() {
        if (stage != CameraStage.LIVE) return
        val total = baseTime + activeTime()
        elapsed = total
        if (total >= VIDEO_TIME) {
            stop(true, "达到两小时上限")
            return
        }
        if (total - compared < 3000) return
        compared = total
        available = capacity()
        if (available < VIDEO_RESERVE) {
            interrupt("本机空间不足")
            return
        }
        if (hot()) {
            interrupt("设备温度过高")
            return
        }
        val small = runCatching { view?.getBitmap(40, 24) }.getOrNull() ?: return
        val pixels = boardPixels(small)
        small.recycle()
        val prior = scene
        if (
            prior != null &&
                total - lastAuto >= 12000 &&
                changedBoard(prior, pixels) &&
                (lesson?.marks?.size ?: 0) < 150
        ) {
            lastAuto = total
            mark("画面变化", "")
        }
        scene = pixels
    }

    fun mark(type: String, note: String): Boolean {
        val v = lesson ?: return false
        if (stage != CameraStage.LIVE || v.marks.size + waiting >= 500) return false
        val at = activeTime()
        val id = part.id
        val b = VideoBookmark(id, at, type, page, note.trim().take(600))
        val frame = runCatching {
            if (orientation() % 180 == 0) view?.getBitmap(size.width, size.height)
            else view?.getBitmap(size.height, size.width)
        }
            .getOrNull()
        waiting++
        enqueue { before ->
            try {
                val image = frame?.let {
                    withContext(Dispatchers.Default) {
                        try {
                            Paper.jpg(it)
                        } finally {
                            it.recycle()
                        }
                    }
                }
                val current = before.withMark(b)
                val next =
                    archive.update(
                        current.copy(
                            parts =
                                current.parts.map {
                                    if (it.id == id) it.copy(duration = maxOf(it.duration, at))
                                    else it
                                },
                        ),
                        image?.let { b.id to it },
                    )
                message = "已记下 " + stamp(next.time(b)) + if (image == null) "，课后请重选画面。" else " 的画面。"
                next
            } finally {
                waiting--
            }
        }
        return true
    }

    private fun detach() {
        generation++
        runCatching { session?.stopRepeating() }
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
        previewSurface?.release()
        previewSurface = null
        view = null
    }

    private fun closePreview(remove: Boolean = true) {
        detach()
        runCatching { recorder?.release() }
        recorder = null
        if (remove) runCatching { archive.raw(part).delete() }
    }

    fun interrupt(reason: String) {
        when (stage) {
            CameraStage.LIVE -> stop(false, reason)
            CameraStage.PREPARING,
            CameraStage.PREVIEW -> {
                closePreview()
                stage = if (lesson == null) CameraStage.IDLE else CameraStage.PAUSED
                message = reason
            }
            CameraStage.STARTING -> stoppedDuringStart = true
            else -> Unit
        }
    }

    fun stop(ended: Boolean, reason: String) {
        if (stage == CameraStage.PAUSED && ended) {
            val existing = lesson ?: return
            stage = CameraStage.SAVING
            scope.launch {
                runCatching { archive.update(existing.copy(ended = true)) }
                    .onSuccess {
                        lesson = it
                        stage = CameraStage.DONE
                    }
                    .onFailure {
                        message = "无法保存，请检查可用空间。"
                        stage = CameraStage.PAUSED
                    }
                if (disposed) scope.cancel()
            }
            return
        }
        if (stage != CameraStage.LIVE) return
        val duration = activeTime()
        elapsed = baseTime + duration
        stage = CameraStage.SAVING
        val finishing = recorder
        recorder = null
        val unused = upcoming
        upcoming = null
        val id = part.id
        detach()
        scope.launch {
            val closed =
                withContext(Dispatchers.IO) {
                    val ok = runCatching { checkNotNull(finishing).stop() }.isSuccess
                    runCatching { finishing?.release() }
                    if (unused != null) runCatching { archive.raw(unused).delete() }
                    ok
                }
            lastWrite?.join()
            val before = checkNotNull(lesson)
            runCatching {
                archive.update(
                    before.copy(
                        ended = ended && closed,
                        parts =
                            before.parts.map {
                                if (it.id == id)
                                    it.copy(
                                        duration = duration,
                                        capturedMs = if (closed) duration else null,
                                        reason = if (closed) reason else "录制意外中断",
                                    )
                                else it
                            },
                    ),
                )
            }
                .onFailure { writeFailure = true }
            val saved = runCatching { archive.finish(before.id) }.getOrNull()
            if (saved != null) {
                lesson = saved
                elapsed = saved.capturedMs
            }
            message =
                when {
                    saved == null || writeFailure -> "写入未完成，请回录像列表检查已保存的片段。"
                    !closed -> "录制中断，请检查末段画面。"
                    else -> reason
                }
            stage =
                if (ended && saved != null && !writeFailure) CameraStage.DONE
                else CameraStage.PAUSED
            if (disposed) scope.cancel()
        }
    }

    fun dispose() {
        disposed = true
        interrupt("离开课堂")
        if (stage != CameraStage.SAVING && stage != CameraStage.STARTING) scope.cancel()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) =
        open(texture)

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) =
        transform()

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        interrupt("画面中断")
        return true
    }
}
