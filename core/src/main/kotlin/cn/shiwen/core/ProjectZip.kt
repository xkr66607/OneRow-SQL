package cn.shiwen.core

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * One submission only. Never use a user-supplied name as a path or turn raw cells into formulas.
 */
fun ProjectHandin.projectZip(): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { zip ->
        fun put(name: String, data: ByteArray) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(data)
            zip.closeEntry()
        }
        put("学习记录.txt", written.encodeToByteArray())
        source?.let { put("交卷原表.txt", it.raw.encodeToByteArray()) }
        previews.forEachIndexed { i, v ->
            put("照片" + (i + 1) + ".jpg", Base64.getDecoder().decode(v))
        }
    }
    return bytes.toByteArray()
}
