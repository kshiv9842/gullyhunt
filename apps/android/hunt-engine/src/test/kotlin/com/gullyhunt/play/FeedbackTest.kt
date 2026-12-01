package com.gullyhunt.play

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedbackTest {
    private val day = 86_400_000L

    @Test
    fun feedbackLosesContactDetails_keepsLines() {
        val raw = "Bahut badhiya!\n\nCall me 98765 43210 or mail a.b@x.com, see https://x.io @me"
        val out = Privacy.cleanFeedback(raw)
        assertFalse("98765" in out); assertFalse("a.b@x.com" in out); assertFalse("https" in out); assertFalse("@me" in out)
        assertTrue(out.startsWith("Bahut badhiya!\n\n"))
        assertEquals(FeedbackRules.maxChars, Privacy.cleanFeedback("a".repeat(5000)).length)
        assertEquals("a\n\nb", Privacy.cleanFeedback("a\n\n\n\n\nb"))
    }

    @Test
    fun asksAfter2_5_10Hunts_atMostOnceIn30Days() {
        val now = 100 * day
        assertTrue(FeedbackRules.shouldAsk(2, 0, now))
        assertFalse(FeedbackRules.shouldAsk(3, 0, now))
        assertTrue(FeedbackRules.shouldAsk(5, now - 31 * day, now))
        assertFalse(FeedbackRules.shouldAsk(5, now - 10 * day, now))
        assertTrue(FeedbackRules.shouldAsk(10, now - 30 * day, now))
    }

    @Test
    fun ratingRange() {
        assertTrue(FeedbackRules.validRating(1)); assertTrue(FeedbackRules.validRating(5))
        assertFalse(FeedbackRules.validRating(0)); assertFalse(FeedbackRules.validRating(6))
    }
}
