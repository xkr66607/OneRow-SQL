package cn.shiwen.study

import android.os.Bundle
import android.util.Base64
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Test the same preview used by the importer without opening a system picker or any user files. */
@RunWith(AndroidJUnit4::class)
class CourseComparison {
    @get:Rule val app = createComposeRule()

    @Test
    fun sameQuestionTwoDevicesNotesAreOptionalPerLesson() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val json = Json { ignoreUnknownKeys = true }
        val book =
            instrumentation.targetContext.assets.open("linear.json").bufferedReader().use {
                json.decodeFromString<Book>(it.readText())
            }
        val index = Catalogue(listOf(book))
        val first = book.lessons.first()
        val second = book.lessons[1]
        val shared = "先消元，再看常数项。"
        val localNote = "手机记录，右边是 3。"
        val webNote = "网页记录，左边变成 0。"
        val phoneSecond = "先做右边的变换"
        val webSecond = "复查第二步"
        fun write(ending: String, other: String, choice: Int): Campus {
            val s =
                index.update(
                    index.update(Campus(), first) { it.copy(note = shared + "\n\n" + ending) },
                    second,
                ) {
                    it.copy(note = other)
                }
            val a =
                index.practice(s, first)!!.copy(answers = listOf(choice), reasons = listOf(ending))
            return index.finish(s.attach(a), a.id)
        }
        val phone = write(localNote, phoneSecond, 1)
        val fixture = InstrumentationRegistry.getArguments().getString("courseFixture")
        val pass = "两个设备·Study42"
        val source =
            if (fixture == null) CourseFiles.select(index, book, write(webNote, webSecond, 0), true)
            else CourseFiles.read(index, book, Base64.decode(fixture, Base64.NO_WRAP), pass)
        var selected by mutableStateOf(emptySet<String>())
        fun plan() = CourseFiles.merge(index, book, phone, source, selected = selected)
        assertEquals(2, plan().conflicts)
        app.setContent {
            Column(Modifier.width(290.dp).verticalScroll(rememberScrollState())) {
                CompareCourseNotes(book, plan(), false) { id, on ->
                    selected = if (on) selected + id else selected - id
                }
            }
        }
        app.onNodeWithText("对照两端笔记").assertExists()
        app.onNodeWithText(shared + "\n\n" + localNote).assertExists()
        app.onNodeWithText(shared + "\n\n" + webNote).assertExists()
        app.onNodeWithText(webNote).assertExists()
        val toggle = app.onNode(isToggleable() and hasText("追加到这节笔记末尾"))
        toggle.performScrollTo().assertIsOff().performClick()
        toggle.assertIsOn().performClick()
        app.runOnIdle { assertTrue(selected.isEmpty()) }
        toggle.performClick()
        app.onNode(hasText(second.title) and hasClickAction()).performScrollTo().performClick()
        app.onNodeWithText(webSecond).assertExists()
        app.onNodeWithText("准备追加 1 节 · 其余 1 节保留本机").performScrollTo().assertIsDisplayed()
        val result = app.runOnIdle { plan() }
        assertEquals(1, result.joined)
        assertEquals(1, result.conflicts)
        val state = result.next
        assertEquals(
            shared + "\n\n" + localNote + "\n\n" + webNote,
            index.journal(state, first).note,
        )
        assertEquals(phoneSecond, index.journal(state, second).note)
        assertEquals(2, state.records.size)
        assertEquals(1, state.records.map { it.question }.distinct().size)
        assertEquals(2, state.records.map { it.id }.distinct().size)
        val again = CourseFiles.merge(index, book, state, source, selected = setOf(first.id))
        assertEquals(0, again.joined)
        assertEquals(0, again.attempts)
        assertEquals(state, again.next)
        assertEquals(listOf(first), index.due(state, state.records.maxOf { it.day } + 1))
        if (fixture != null) {
            val output = CourseFiles.seal(CourseFiles.select(index, book, state, true), pass)
            val reply =
                Bundle().apply {
                    putString("courseReply", Base64.encodeToString(output, Base64.NO_WRAP))
                }
            instrumentation.sendStatus(2, reply)
        }
    }
}
