package com.twinai.app.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppNameMatcherTest {
    private val apps = listOf(
        AppNameMatcher.Candidate("Telegram", "org.telegram.messenger"),
        AppNameMatcher.Candidate("YouTube", "com.google.android.youtube"),
        AppNameMatcher.Candidate("WhatsApp", "com.whatsapp")
    )

    @Test fun resolvesExactAndRussianTransliteratedNames() {
        assertEquals("Telegram", AppNameMatcher.find("Telegram", apps)?.label)
        assertEquals("Telegram", AppNameMatcher.find("Телеграм", apps)?.label)
    }

    @Test fun toleratesSmallRecognitionMistakes() {
        assertEquals("Telegram", AppNameMatcher.find("Telegrm", apps)?.label)
        assertEquals("YouTube", AppNameMatcher.find("YouTbe", apps)?.label)
    }

    @Test fun refusesUnrelatedOrAmbiguousNames() {
        assertNull(AppNameMatcher.find("completely unknown app", apps))
        val ambiguous = listOf(
            AppNameMatcher.Candidate("Telegram", "org.telegram.messenger"),
            AppNameMatcher.Candidate("Telegrxm", "example.telegrx")
        )
        assertNull(AppNameMatcher.find("Telegrm", ambiguous))
    }

    @Test fun refusesVeryShortQueries() {
        assertNull(AppNameMatcher.find("t", apps))
    }
}
