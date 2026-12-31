package com.zachery.omnidevient.face

/**
 * FACE TEXT — plain-word hierarchy for conversation bubbles
 * (visual bundle, 2026-12-13). Pure logic, headless-tested
 * (tests/FaceTextTest.kt).
 *
 * Deficit closed: dense text walls on the face — a long Omni
 * answer rendered as one accent-coloured block. Now every
 * bubble is headline state (first sentence, capped) + one-line
 * detail, with the full technical detail behind a tap. Short
 * messages pass through untouched: no toggle where no wall was.
 */
object FaceText {

    data class Split(val headline: String, val detail: String) {
        val hasDetail: Boolean get() = detail.isNotBlank()
    }

    /** Headlines longer than this are cut at a word boundary. */
    const val HEADLINE_MAX = 110

    fun split(text: String): Split {
        val clean = text.trim()
        if (clean.length <= HEADLINE_MAX) return Split(clean, "")
        // First sentence end within the cap wins.
        val window = clean.take(HEADLINE_MAX + 1)
        var cut = -1
        for (i in window.indices) {
            val c = window[i]
            if ((c == '.' || c == '!' || c == '?') &&
                (i + 1 >= clean.length || clean[i + 1] == ' ' || clean[i + 1] == '\n')
            ) { cut = i + 1; break }
            if (c == '\n' && i >= 10) { cut = i; break }
        }
        if (cut <= 0) {
            // No sentence break: cut at the last word inside the cap.
            val lastSpace = window.lastIndexOf(' ')
            cut = if (lastSpace >= 40) lastSpace else HEADLINE_MAX
            val headline = clean.take(cut).trimEnd() + "…"
            return Split(headline, clean.drop(cut).trim())
        }
        return Split(clean.take(cut).trim(), clean.drop(cut).trim())
    }
}
