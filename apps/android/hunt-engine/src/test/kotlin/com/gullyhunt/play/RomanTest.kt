package com.gullyhunt.play

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RomanTest {
    @Test
    fun placeNamesBecomeReadable() {
        assertEquals("Gita Kirana Stor", Roman.of("गीता किराना स्टोर"))
        assertEquals("Esdiyu Sports Graund", Roman.of("एसडीयू स्पोर्ट्स ग्राउंड"))
        assertEquals("Gauras Siddhartham", Roman.of("गौरस सिद्धार्थम"))
        assertEquals("Hanuman Mandir", Roman.of("हनुमान मंदिर"))
        assertEquals("Kamla Nagar", Roman.of("कमला नगर"))
    }

    @Test
    fun nasalBeforeLipSoundIsM() {
        assertEquals("Champa", Roman.of("चंपा"))
    }

    @Test
    fun nuktaLetters() {
        assertEquals("Sarak", Roman.of("सड़क"))
        assertEquals("Zila", Roman.of("ज़िला"))
    }

    @Test
    fun keepsPunctuationLatinAndDigits() {
        assertEquals("Which of these is closest to “Gita Kirana Stor”?", Roman.of("Which of these is closest to “गीता किराना स्टोर”?"))
        assertEquals("Gali 12", Roman.of("गली १२"))
        assertEquals("Shiv Mandir", Roman.of("Shiv Mandir"))
    }

    @Test
    fun detectsDevanagari() {
        assertTrue(Roman.hasDevanagari("बस stop"))
        assertFalse(Roman.hasDevanagari("Bus stop"))
    }
}
