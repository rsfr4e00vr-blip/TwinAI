package com.twinai.app.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LlamaSseResponseTest {
    @Test
    fun concatenatesTokensOnlyAfterDoneMarker() {
        val emitted = mutableListOf<String>()
        val answer = LlamaSseResponse.read(
            sequenceOf(
                "event: message",
                """data: {"choices":[{"delta":{"content":"Привет"}}]}""",
                """data: {"choices":[{"delta":{"content":" мир"}}]}""",
                "data: [DONE]"
            ),
            emitted::add
        )

        assertEquals("Привет мир", answer)
        assertEquals(listOf("Привет", " мир"), emitted)
    }

    @Test
    fun rejectsPartialTextWhenDoneMarkerIsMissing() {
        val error = runCatching {
            LlamaSseResponse.read(
                sequenceOf("""data: {"choices":[{"delta":{"content":"часть"}}]}"""),
                {}
            )
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("[DONE]"))
    }

    @Test
    fun rejectsEmptyCompletedStream() {
        val error = runCatching {
            LlamaSseResponse.read(sequenceOf("data: [DONE]"), {})
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("empty"))
    }

    @Test
    fun reportsServerErrorEvents() {
        val error = runCatching {
            LlamaSseResponse.read(
                sequenceOf("""data: {"error":{"message":"model is not loaded"}}"""),
                {}
            )
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("model is not loaded"))
    }

    @Test
    fun ignoresUsageEventsButStillRequiresDoneMarker() {
        val answer = LlamaSseResponse.read(
            sequenceOf(
                """data: {"choices":[{"delta":{"content":"OK"}}]}""",
                """data: {"usage":{"total_tokens":4}}""",
                "data: [DONE]"
            ),
            {}
        )

        assertEquals("OK", answer)
    }
}
