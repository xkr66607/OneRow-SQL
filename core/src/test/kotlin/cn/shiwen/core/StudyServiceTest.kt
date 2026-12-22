package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class StudyServiceTest {
    @Test
    fun exactSignInLinkAndRoot() {
        for (root in
            listOf(
                "https://learn.example.org",
                "https://campus.example.org:9487",
                "http://127.0.0.1:8789",
            )) {
            for (suffix in listOf("", "/", "/#/studio")) assertEquals(
                root,
                studyServiceAddress(" $root$suffix "),
            )
            assertTrue(runCatching { Tutor.endpoint("$root/#/studio") }.isFailure)
        }
    }

    @Test
    fun neverAcceptEmbeddedCredentialsOrInvite() {
        for (raw in
            listOf(
                "http://campus.example.org",
                "https://account:pass@campus.example.org",
                "https://campus.example.org/?invite=x",
                "https://campus.example.org/#/studio/room",
                "https://campus.example.org/path/#/studio",
                "http://127.1",
                "https://campus.example.org:0",
                "https://campus.example.org:66000",
                "https://campus.example.org//",
                "https://campus.example.org/#/studio?x",
                "https://campus.example.org:/#/studio",
                "https://learn.example.org/../",
                "not a link",
            )) assertNull(raw, studyServiceAddress(raw))
    }
}
