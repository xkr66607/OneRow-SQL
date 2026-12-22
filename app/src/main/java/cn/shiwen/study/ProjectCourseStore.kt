package cn.shiwen.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import cn.shiwen.core.*
import java.security.MessageDigest
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.serialization.*

@Serializable
internal data class ProjectShelf(
    val revision: String = "",
    val entries: Map<ProjectKind, ProjectCourse> = emptyMap(),
)

internal fun projectOwner(vm: StudyModel) =
    vm.studio?.let { it.client.endpoint + "\n" + it.me.user } ?: "device"

/** Independent of journal backups, studio uploads and media cleanup. Vault seals every part. */
internal class ProjectArchive(private val db: Vault, owner: String) {
    private val id =
        "private-projects/" +
            MessageDigest.getInstance("SHA-256").digest(owner.encodeToByteArray()).joinToString(
                "",
            ) {
                "%02x".format(it)
            }

    private fun current(): ProjectShelf {
        val present =
            db.readableDatabase
                .rawQuery("SELECT 1 FROM media WHERE id=? LIMIT 1", arrayOf(id))
                .use { it.moveToFirst() }
        return if (present) codec.decodeFromString<ProjectShelf>(db.read(id).decodeToString())
        else ProjectShelf()
    }

    suspend fun read(): ProjectShelf =
        withContext(Dispatchers.IO) {
            var book = ProjectShelf()
            db.transaction { book = current() }
            book
        }

    suspend fun update(
        previous: ProjectShelf,
        entries: Map<ProjectKind, ProjectCourse>,
        active: () -> Boolean,
    ): ProjectShelf =
        withContext(Dispatchers.IO) {
            val book = ProjectShelf(if (entries.isEmpty()) "" else uid(), entries)
            val bytes = codec.encodeToString(book).encodeToByteArray()
            require(bytes.size <= 8 * 1024 * 1024) { "作业超过 8 MB。请先另存成果并清理旧课。" }
            db.transaction {
                require(active() && current().revision == previous.revision) {
                    "作业已修改、删除或切换了账号。请退出课程重新打开。"
                }
                db.eraseMedia(id)
                if (entries.isNotEmpty()) db.store(id, bytes)
            }
            book
        }
}

internal fun projectCsv(ctx: Context, uri: Uri): String {
    require(uri.scheme == "content" && uri.authority != ctx.packageName + ".camera") {
        "请从文件选择器选表。"
    }
    val bytes =
        ctx.contentResolver.openInputStream(uri)?.use { it.limited(ProjectLedger.sheetLimit * 4) }
            ?: error("无法读取")
    return bytes.decodeToString(throwOnInvalidSequence = true).also { ProjectLedger.parse(it) }
}

internal fun projectFrame(ctx: Context, uri: Uri): ProjectFrame =
    projectFrame(ctx, Paper.import(ctx, uri))

internal fun projectFrame(ctx: Context, bytes: ByteArray): ProjectFrame {
    require(bytes.size <= 16 * 1024 * 1024 && !Paper.isPdf(bytes)) { "请选择 16 MB 以内的照片。" }
    val image = Paper.decode(ctx, bytes).bitmap
    val ratio = min(1.0, 1024.0 / max(image.width, image.height))
    val w = max(1, (image.width * ratio).roundToInt())
    val h = max(1, (image.height * ratio).roundToInt())
    val preview = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(preview).apply {
        drawColor(Color.WHITE)
        drawBitmap(
            image,
            null,
            android.graphics.Rect(0, 0, w, h),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
        )
    }
    val reduced = Bitmap.createScaledBitmap(preview, 24, 24, true)
    val luma =
        List(24 * 24) { i ->
            val v = reduced.getPixel(i % 24, i / 24)
            (299 * Color.red(v) + 587 * Color.green(v) + 114 * Color.blue(v) + 500) / 1000
        }
    val scale = min(1.0, 264.0 / max(w, h))
    val thumb =
        Bitmap.createScaledBitmap(
            preview,
            max(1, (w * scale).roundToInt()),
            max(1, (h * scale).roundToInt()),
            true,
        )
    return ProjectFrame(
        Base64.encodeToString(Paper.jpg(preview), Base64.NO_WRAP),
        luma,
        mini = Base64.encodeToString(Paper.jpg(thumb), Base64.NO_WRAP),
    )
}

@Composable
internal fun ProjectExport(
    vm: StudyModel,
    title: String,
    name: String,
    mime: String = "text/plain",
    sensitive: String? = null,
    get: () -> ByteArray,
) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val owner = projectOwner(vm)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
            if (uri != null)
                scope.launch {
                    try {
                        val bytes = get()
                        withContext(Dispatchers.IO) {
                            require(
                                uri.scheme == "content" &&
                                    uri.authority != ctx.packageName + ".camera" &&
                                    owner == projectOwner(vm),
                            )
                            checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
                                it.write(bytes)
                            }
                        }
                        vm.notice("副本已另存到所选位置。")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        vm.notice("未能保存。请检查所选位置与授权。")
                    }
                }
        }
    var check by remember(owner, title, name) { mutableStateOf(false) }
    Link(title) { if (sensitive == null) launcher.launch(name) else check = true }
    if (check && sensitive != null)
        Confirm(
            "另存未加密作品包？",
            "将包含本版学习记录和" + sensitive + "。仅供本人保存，请勿当作脱敏档案转发。",
            "继续另存",
            true,
            { check = false },
        ) {
            check = false
            if (projectOwner(vm) == owner) launcher.launch(name)
        }
}
