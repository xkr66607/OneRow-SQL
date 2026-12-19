package cn.shiwen.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import cn.shiwen.core.Box
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

data class Page(val bitmap: Bitmap, val number: Int = 1, val total: Int = 1)

fun InputStream.limited(limit: Int): ByteArray {
    val b = ByteArrayOutputStream()
    val part = ByteArray(16384)
    while (true) {
        val n = read(part)
        if (n < 0) break
        require(b.size() + n <= limit) { "文件超过可导入大小" }
        b.write(part, 0, n)
    }
    return b.toByteArray()
}

object Paper {
    fun import(ctx: Context, uri: Uri): ByteArray {
        require(uri.scheme == "content") { "请从系统文件选择器导入" }
        val own = ctx.packageName + ".camera"
        require(uri.authority != own) { "请重新拍摄" }
        return ctx.contentResolver.openInputStream(uri)?.use { it.limited(24 * 1024 * 1024) }
            ?: error("无法读取文件")
    }

    fun isPdf(bytes: ByteArray) =
        bytes.size >= 5 && String(bytes, 0, 5, Charsets.US_ASCII) == "%PDF-"

    fun decode(ctx: Context, bytes: ByteArray, number: Int = 1): Page {
        if (!isPdf(bytes)) {
            val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt)
            require(
                opt.outWidth > 0 &&
                    opt.outHeight > 0 &&
                    opt.outWidth <= 32000 &&
                    opt.outHeight <= 32000,
            )
            opt.inJustDecodeBounds = false
            opt.inSampleSize = 1
            while (maxOf(opt.outWidth, opt.outHeight) / opt.inSampleSize > 3100) opt.inSampleSize *=
                2
            val image = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt))
            val info = runCatching { ExifInterface(bytes.inputStream()) }.getOrNull()
            val mat =
                Matrix().apply {
                    if (info?.isFlipped == true) postScale(-1f, 1f)
                    postRotate(info?.rotationDegrees?.toFloat() ?: 0f)
                }
            return Page(Bitmap.createBitmap(image, 0, 0, image.width, image.height, mat, true))
        }
        val f = File.createTempFile("study-page-", ".pdf", ctx.cacheDir)
        try {
            f.writeBytes(bytes)
            val descriptor = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            // Keep only the already opened file descriptor while the renderer is reading.
            f.delete()
            descriptor.use { fd ->
                PdfRenderer(fd).use { doc ->
                    val index = number.coerceIn(1, doc.pageCount)
                    doc.openPage(index - 1).use { page ->
                        val factor = 2150f / maxOf(page.width, page.height)
                        val bm =
                            createBitmap(
                                (page.width * factor).toInt().coerceAtLeast(1),
                                (page.height * factor).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888,
                            )
                        Canvas(bm).drawColor(Color.WHITE)
                        page.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        return Page(bm, index, doc.pageCount)
                    }
                }
            }
        } finally {
            if (f.exists()) f.delete()
        }
    }

    fun jpg(bm: Bitmap): ByteArray =
        ByteArrayOutputStream().use {
            check(bm.compress(Bitmap.CompressFormat.JPEG, 91, it))
            it.toByteArray()
        }

    fun crop(bm: Bitmap, box: Box?): Bitmap {
        if (box == null) return bm
        require(box.valid())
        val x = (bm.width * box.x).toInt().coerceIn(0, bm.width - 1)
        val y = (bm.height * box.y).toInt().coerceIn(0, bm.height - 1)
        return Bitmap.createBitmap(
            bm,
            x,
            y,
            (bm.width * box.w).roundToInt().coerceIn(1, bm.width - x),
            (bm.height * box.h).roundToInt().coerceIn(1, bm.height - y),
        )
    }
}

/** The bundled models never require a network call. Only one native recognizer runs at a time. */
object LocalMedia {
    private val monitor = Any()
    private const val VOICE = "vosk-model-small-cn-0.22"

    private fun unpackOcr(ctx: Context): File {
        val home = File(ctx.noBackupFilesDir, "ocr-v1")
        val dir = File(home, "tessdata").apply { mkdirs() }
        for (name in listOf("chi_sim", "eng")) {
            val f = File(dir, "$name.traineddata")
            val expected = if (name == "eng") 4113088L else 2469156L
            if (f.length() != expected)
                ctx.assets.open("models/${f.name}").use { src ->
                    f.outputStream().use { out -> check(src.copyTo(out) == expected) }
                }
        }
        return home
    }

    fun readText(ctx: Context, bm: Bitmap, box: Box?): String =
        synchronized(monitor) {
            val home = unpackOcr(ctx)
            val part = Paper.crop(bm, box)
            val tess = TessBaseAPI()
            try {
                check(tess.init(home.absolutePath + File.separator, "chi_sim+eng"))
                tess.pageSegMode =
                    if (box != null) TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
                    else TessBaseAPI.PageSegMode.PSM_AUTO
                // Screenshots may have a transparent background. Composite onto white for OCR.
                // Handheld crops can contain oversized glyphs. Compare two scales using the
                // OCR engine's own confidence and prefer the original when confidence agrees.
                fun recognize(sample: Bitmap): Pair<String, Int> {
                    val image = createBitmap(sample.width + 36, sample.height + 36)
                    Canvas(image).apply {
                        drawColor(Color.WHITE)
                        drawBitmap(sample, 18f, 18f, null)
                    }
                    tess.setImage(image)
                    val text = tess.getUTF8Text().orEmpty().trim().take(10000)
                    val score = if (text.isBlank()) 0 else tess.meanConfidence()
                    return text to score
                }
                val initial = recognize(part)
                val alternative =
                    if (box != null && part.width >= 700 && part.height >= 80)
                        recognize(part.scale(part.width / 2, part.height / 2, true))
                    else null
                if (
                    alternative != null &&
                        alternative.second > initial.second &&
                        alternative.first.length >= initial.first.length * 0.7
                )
                    alternative.first
                else initial.first
            } finally {
                tess.recycle()
            }
        }

    private fun unpackAsr(ctx: Context): File {
        val root = ctx.noBackupFilesDir
        val folder = File(root, VOICE)
        val flag = File(folder, ".complete")
        if (flag.isFile) return folder
        val allowed = folder.canonicalPath + File.separator
        ZipInputStream(ctx.assets.open("models/$VOICE.zip").buffered()).use { zip ->
            var bytes = 0L
            while (true) {
                val e = zip.nextEntry ?: break
                val out = File(root, e.name)
                require(out.canonicalPath.startsWith(allowed) || (e.isDirectory && out == folder))
                if (e.isDirectory) out.mkdirs()
                else {
                    out.parentFile?.mkdirs()
                    out.outputStream().buffered().use { bytes += zip.copyTo(it) }
                    require(bytes <= 128 * 1024 * 1024)
                }
                zip.closeEntry()
            }
        }
        check(File(folder, "am/final.mdl").length() > 0)
        flag.writeText("1")
        return folder
    }

    internal fun <T> withSpeech(ctx: Context, call: (Recognizer) -> T): T =
        synchronized(monitor) {
            Model(unpackAsr(ctx).absolutePath).use { model ->
                Recognizer(model, 16000f).use { r -> call(r) }
            }
        }

    fun transcribe(ctx: Context, bytes: ByteArray): String =
        synchronized(monitor) {
            require(bytes.isNotEmpty() && bytes.size % 2 == 0)
            val modelDir = unpackAsr(ctx)
            val result = mutableListOf<String>()
            fun collect(raw: String) {
                val text = JSONObject(raw).optString("text", "").replace(" ", "").trim()
                if (text.isNotEmpty()) result += text
            }
            Model(modelDir.absolutePath).use { model ->
                Recognizer(model, 16000f).use { r ->
                    for (i in bytes.indices step 8000) {
                        val b = bytes.copyOfRange(i, minOf(i + 8000, bytes.size))
                        if (r.acceptWaveForm(b, b.size)) collect(r.result)
                    }
                    collect(r.finalResult)
                }
            }
            result.joinToString("。").take(10000)
        }
}
