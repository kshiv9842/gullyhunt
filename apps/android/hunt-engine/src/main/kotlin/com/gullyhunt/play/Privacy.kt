package com.gullyhunt.play

/**
 * Privacy helpers for the photo feed. Pure functions, so the rules are tested off-device.
 */
object Privacy {
    /** Faces are blurred with this much extra margin on each side (hair, ears, chin). */
    const val faceMargin = 0.35
    /** Longest side of a feed photo, in pixels. */
    const val feedMaxSide = 720
    /** JPEG budget for one feed photo (Firestore documents are capped at 1 MiB). */
    const val feedMaxBytes = 180_000

    private val PHONE = Regex("""(?:\+?\d[\d\s\-]{8,}\d)""")
    private val URL = Regex("""(?i)\b(?:https?://|www\.)\S+""")
    private val HANDLE = Regex("""(?<![\p{L}\p{N}])@[\p{L}\p{N}_.]{2,}""")
    private val EMAIL = Regex("""[\p{L}\p{N}._%+\-]+@[\p{L}\p{N}.\-]+\.[\p{L}]{2,}""")
    private val SPACES = Regex("""\s+""")

    /**
     * A caption safe to publish: no phone numbers, emails, links or @handles (a public feed
     * must not become a way to contact strangers), single-spaced, at most [Rewards.captionMaxChars].
     */
    fun cleanCaption(raw: String): String = raw
        .replace(EMAIL, "…")
        .replace(URL, "…")
        .replace(PHONE, "…")
        .replace(HANDLE, "…")
        .replace(SPACES, " ")
        .trim()
        .take(Rewards.captionMaxChars)

    /**
     * Feedback text for the team: no phone numbers, emails, links or @handles (players are
     * told not to share them; this removes them anyway), line breaks kept, at most `maxChars`.
     */
    fun cleanFeedback(raw: String, maxChars: Int = FeedbackRules.maxChars): String = raw
        .replace(EMAIL, "…")
        .replace(URL, "…")
        .replace(PHONE, "…")
        .replace(HANDLE, "…")
        .replace(Regex("[ \t]+"), " ")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
        .take(maxChars)

    /**
     * Box to blur for a detected face (left, top, width, height in pixels), grown by
     * [faceMargin] and clamped to the image. Returns null for an empty box.
     */
    fun blurBox(left: Int, top: Int, width: Int, height: Int, imageWidth: Int, imageHeight: Int): IntArray? {
        if (width <= 0 || height <= 0 || imageWidth <= 0 || imageHeight <= 0) return null
        val dx = (width * faceMargin).toInt()
        val dy = (height * faceMargin).toInt()
        val l = (left - dx).coerceIn(0, imageWidth)
        val t = (top - dy).coerceIn(0, imageHeight)
        val r = (left + width + dx).coerceIn(0, imageWidth)
        val b = (top + height + dy).coerceIn(0, imageHeight)
        if (r <= l || b <= t) return null
        return intArrayOf(l, t, r - l, b - t)
    }

    /** Pixelation block size for a blurred box: coarse enough that a face can't be recognised. */
    fun pixelBlock(boxWidth: Int, boxHeight: Int): Int = (minOf(boxWidth, boxHeight) / 6).coerceAtLeast(8)

    /** Scale factor so the longest side is at most [feedMaxSide]. */
    fun feedScale(width: Int, height: Int): Double {
        val longest = maxOf(width, height)
        return if (longest <= feedMaxSide || longest <= 0) 1.0 else feedMaxSide.toDouble() / longest
    }
}
