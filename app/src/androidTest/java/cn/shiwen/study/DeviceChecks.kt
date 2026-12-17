package cn.shiwen.study

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceChecks {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx = instrumentation.targetContext

    @Test
    fun deviceKeyAndAudioRoundTrip() {
        val db = Vault(ctx, "instrumented")
        val entry =
            Entry(
                question = "测试原文不应可见",
                source = "A",
                plans = listOf(Plan(Origin.STAR, "user", day())),
            )
        val wav = ByteArray(64000) { (it % 127).toByte() }
        db.transaction {
            db.put(entry)
            db.store(entry.id + "paper", ByteArray(900000) { 32 })
            db.part(entry.id, 0, wav.copyOfRange(0, 32000))
            db.part(entry.id, 1, wav.copyOfRange(32000, 64000))
        }
        db.close()
        Vault(ctx, "instrumented").use { reopened ->
            assertEquals(entry, reopened.snapshot().entry(entry.id))
            assertEquals(900000, reopened.read(entry.id + "paper").size)
            assertArrayEquals(
                wav.copyOfRange(16000, 48000),
                reopened.audio(entry.id, Clip(500, 1500)),
            )
            val stored =
                reopened.readableDatabase
                    .rawQuery("SELECT payload FROM content WHERE id=?", arrayOf(entry.id))
                    .use {
                        it.moveToFirst()
                        it.getBlob(0).decodeToString()
                    }
            assertFalse(stored.contains(entry.question))
            reopened.transaction {
                reopened.remove(entry.id)
                reopened.eraseMedia(entry.id + "paper")
                reopened.eraseMedia(entry.id)
            }
            assertNull(reopened.snapshot().entry(entry.id))
        }
    }

    @Test
    fun paperReturnsToTheSelectedPageAndOnlyItsRegions() {
        val pages = android.graphics.pdf.PdfDocument()
        for (index in 1..3) {
            val page =
                pages.startPage(
                    android.graphics.pdf.PdfDocument.PageInfo.Builder(600, 840, index).create(),
                )
            page.canvas.drawColor(listOf(Color.RED, Color.BLUE, Color.GREEN)[index - 1])
            pages.finishPage(page)
        }
        val bytes = java.io.ByteArrayOutputStream().also { pages.writeTo(it) }.toByteArray()
        pages.close()
        val selected = Paper.decode(ctx, bytes, 2)
        assertEquals(2, selected.number)
        assertEquals(3, selected.total)
        assertEquals(Color.BLUE, selected.bitmap.getPixel(100, 100))
        val origin =
            Entry(
                question = "遮挡纸面",
                kind = Kind.COVER,
                anchor =
                    Anchor(
                        page = 2,
                        pageCount = 3,
                        image = uid(),
                        document = uid(),
                        box = Box(.1f, .1f, .2f, .2f),
                        masks = listOf(Box(.2f, .4f, .12f, .3f)),
                    ),
            )
        Vault(ctx, "testPaper").use { db ->
            db.transaction {
                db.store(origin.anchor.image, Paper.jpg(selected.bitmap))
                db.store(origin.anchor.document, bytes)
                db.put(origin)
            }
            val e = db.snapshot().entry(origin.id)!!
            assertEquals(origin, e)
            val a = e.anchor
            val data = db.read(a.document)
            assertEquals(Color.GREEN, Paper.decode(ctx, data, 3).bitmap.getPixel(50, 50))
            assertEquals(Color.BLUE, Paper.decode(ctx, data, a.page).bitmap.getPixel(50, 50))
            assertTrue(a.masks.single().valid() && a.box!!.valid())
            db.transaction {
                db.remove(e.id)
                db.eraseMedia(a.document)
                db.eraseMedia(a.image)
            }
        }
        assertTrue(runCatching { ByteArray(25).inputStream().limited(24) }.isFailure)
    }

    @Test
    fun regionRecognition() {
        val bitmap = Bitmap.createBitmap(1400, 420, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            val p =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 82f
                }
            drawText("图书馆借阅记录 460", 55f, 150f, p)
            drawText("EXCLUDED 882", 55f, 360f, p)
        }
        val r = LocalMedia.readText(ctx, bitmap, Box(0f, 0f, 1f, .53f)).replace(" ", "")
        println("OCR result: $r")
        assertTrue(r, r.contains("460") && !r.contains("882") && r.contains("图书馆"))
    }

    @Test
    fun bundledSpeechModelAcceptsSilence() {
        assertEquals("", LocalMedia.transcribe(ctx, ByteArray(32000)))
    }

    @Test
    fun speechFixture() {
        Assume.assumeTrue(
            "Use tools/test-speech.ps1 to supply the fixture",
            InstrumentationRegistry.getArguments().getString("voiceFixture") == "true",
        )
        val fd =
            instrumentation.uiAutomation.executeShellCommand(
                "cat /data/local/tmp/shiwen-voice-16k.pcm",
            )
        val bytes =
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.limited(1000000) }
        val transcript = LocalMedia.transcribe(ctx, bytes)
        println("ASR result: $transcript")
        assertTrue(transcript, transcript.contains("今天") && transcript.contains("图书馆"))
    }

    @Test
    fun modelConnection() {
        val token = InstrumentationRegistry.getArguments().getString("localTestKey")
        Assume.assumeTrue("Use tools/test-local.mjs with a local model", !token.isNullOrBlank())
        val entry = Lessons.sample(Kind.RATIO)
        val profile = Profile(enabled = true, gateway = "http://127.0.0.1:18787", token = token!!)
        val payload = Tutor.request(entry, "环比与同比比较的时间范围有什么不同？", Teaching.EXPLAIN)
        val r = kotlinx.coroutines.runBlocking { Gateway.ask(profile, payload) }
        assertTrue(r.provider.startsWith("Ollama"))
        assertTrue(Tutor.validate(payload, r))
        println("OWNSERVER " + r.provider + " " + r.answer + " " + r.citations)
        assertTrue(r.answer.contains("月") && r.citations.isNotEmpty())
        if (InstrumentationRegistry.getArguments().getString("transferFixture") == "true") {
            val seed = Entry(question = "环比与同比的基期如何区别？", source = entry.source)
            val next =
                Tutor.request(
                    seed,
                    "请设计一道练习，区分环比的上月基数和同比的去年同月基数，模拟一个全新的日常场景，在 next 给出具体题目，reference 给出核对思路。",
                    Teaching.TRANSFER,
                )
            val x = kotlinx.coroutines.runBlocking { Gateway.ask(profile, next) }
            assertTrue(
                x.answer,
                x.next.isNotBlank() && x.reference.isNotBlank() && x.citations.isNotEmpty(),
            )
            val example = Practice.submit(seed, Work("相邻月"), 0)
            val saved =
                Practice.prepare(example, Transfer(x.next, x.reference, x.answer, seed.version))
            assertEquals(x.next, Lessons.prompt(saved, saved.nextVariant))
            assertEquals(
                Result.OPEN,
                Practice.submit(saved, Work("我先判断基期"), 1).attempts.last().original.result,
            )
        }
    }
}
