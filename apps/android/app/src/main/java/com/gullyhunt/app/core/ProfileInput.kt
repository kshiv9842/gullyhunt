package com.gullyhunt.app.core

import com.gullyhunt.app.R

/**
 * Checks for the profile fields (onboarding and Profile), so a name or mobile number can't be
 * just anything (tester report, 30 Nov 2026). Pure: no Android, unit-tested.
 */
object ProfileInput {
    const val NAME_MIN = 2
    const val NAME_MAX = 40
    /** What the mobile field accepts while typing: "+91 98765 43210" fits. */
    const val PHONE_FIELD_MAX = 16

    enum class NameError(val res: Int) {
        TOO_SHORT(R.string.err_name_short),
        TOO_LONG(R.string.err_name_long),
        BAD_CHARS(R.string.err_name_chars),
    }

    enum class PhoneError(val res: Int) { INVALID(R.string.err_phone_invalid) }

    // Letters of any script (Hindi too) with their marks, plus space . ' -
    private val nameChars = Regex("^[\\p{L}\\p{M} .'-]+$")
    private val hasLetter = Regex("\\p{L}")

    /** Trimmed, inner runs of spaces collapsed. */
    fun cleanName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")

    fun nameError(raw: String): NameError? {
        val n = cleanName(raw)
        return when {
            n.length < NAME_MIN -> NameError.TOO_SHORT
            n.length > NAME_MAX -> NameError.TOO_LONG
            !nameChars.matches(n) || !hasLetter.containsMatchIn(n) -> NameError.BAD_CHARS
            else -> null
        }
    }

    /** Only what a phone number can contain while typing. */
    fun filterPhoneTyping(raw: String): String =
        raw.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(PHONE_FIELD_MAX)

    /** The 10 digits of an Indian mobile number, or "" when the field is empty / just "+91". */
    fun cleanPhone(raw: String): String {
        var d = raw.filter { it.isDigit() }
        if (raw.trim().startsWith("+91") || (d.length == 12 && d.startsWith("91"))) d = d.removePrefix("91")
        if (d.length == 11 && d.startsWith("0")) d = d.drop(1)
        return d
    }

    /** Optional field: empty is fine; otherwise a 10-digit Indian mobile starting 6–9. */
    fun phoneError(raw: String): PhoneError? {
        val d = cleanPhone(raw)
        if (d.isEmpty()) return null
        return if (Regex("^[6-9][0-9]{9}$").matches(d)) null else PhoneError.INVALID
    }

    /** What gets saved: "+91 XXXXXXXXXX", or "" when not given. */
    fun phoneToSave(raw: String): String = cleanPhone(raw).let { if (it.isEmpty()) "" else "+91 $it" }

    /**
     * The name as others see it (leaderboard, feed, crews): never a phone number or email, even
     * from an old profile saved before these checks. Runs of 5+ digits and anything with "@" go;
     * firestore.rules refuse them in public docs too.
     */
    fun publicName(raw: String): String {
        val words = cleanName(raw).split(' ').filterNot { '@' in it }
        val n = words.joinToString(" ").replace(Regex("[0-9][0-9 +-]{3,}[0-9]"), "").let(::cleanName)
        return n.take(NAME_MAX).ifBlank { "Explorer" }.padEnd(2, '.')
    }
}
