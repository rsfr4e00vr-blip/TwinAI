package com.twinai.app.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeGenerationValidatorTest {
    @Test
    fun acceptsNonBlankGeneratedText() {
        assertEquals("Готово", NativeGenerationValidator.requireComplete("Готово"))
    }

    @Test
    fun rejectsEmptyNativeOutput() {
        val error = runCatching { NativeGenerationValidator.requireComplete("  ") }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error?.message.orEmpty().contains("empty"))
    }

    @Test
    fun rejectsNativeDiagnosticSentinel() {
        val error = runCatching {
            NativeGenerationValidator.requireComplete("[TwinAI: ошибка обработки prompt]")
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertEquals("ошибка обработки prompt", error?.message)
    }
}
