package com.zachery.omnidevient.face

import android.content.Context
import android.graphics.Color

/**
 * F3 — the theme system, and the project's design-token file
 * (house Visual Design Gate, Gate 2: tokens before screens, one
 * file, components consume tokens only). A palette is the whole
 * skin of the surface; switching is instant and persisted.
 *
 * v2.8.0 (Zachary's feedback round, 2026-12-02): every palette is
 * re-derived as ONE UI 9 LIQUID GLASS. The tokens below are the
 * whole language — an aurora backdrop (deep ground + two glow
 * tints), translucent glass fills at four depths (panel / raised /
 * control / field), a specular rim, and a top sheen. Glass.kt
 * turns the tokens into drawables; no screen invents its own
 * colour, alpha, or radius. Radii live in Glass (RADIUS_*), from
 * the same scale: panel 28, card 24, control 22, field 18, pill
 * full. Contrast pairs are recorded in design/tokens.md.
 */
data class Palette(
    val name: String,
    // ground — the aurora backdrop the glass floats on
    val bg: Int,
    val bgDeep: Int,
    val glowA: Int,
    val glowB: Int,
    // structure
    val surface: Int,
    val line: Int,
    // voice
    val text: Int,
    val muted: Int,
    // signal
    val accent: Int,
    val danger: Int,
    // glass — fill alphas per depth, specular rim, top sheen
    val panelAlpha: Int,
    val raisedAlpha: Int,
    val controlAlpha: Int,
    val fieldAlpha: Int,
    val rim: Int,
    val rimAlpha: Int,
    val sheenAlpha: Int,
    // sense radial ring tints (visual bundle 2026-12-13): token
    // colours per ring, derived from each palette's own hues —
    // the radial no longer hardcodes blue/teal/purple literals.
    val senseInner: Int,
    val senseMiddle: Int,
    val senseOuter: Int,
    val senseHighlight: Int
)

/**
 * Non-colour tokens (visual bundle 2026-12-13): motion durations
 * and the type steps the face/sense surfaces consume, from the
 * house scales (visual-design skill §3/§7, library motion.md).
 * Screens reference these; raw duration/size literals in new
 * code are the defect class this file exists to kill.
 */
object OmniTokens {
    // motion (ms): instant = press feedback, fast = small reveal,
    // med = state change / radial expand, slow = sheet/screen.
    // Exits run at ~70% of the matching entrance.
    const val DUR_INSTANT_MS = 100L
    const val DUR_FAST_MS = 160L
    const val DUR_MED_MS = 220L
    const val DUR_SLOW_MS = 300L
    const val DUR_EXIT_MS = 150L

    // type steps (sp)
    const val TYPE_DISPLAY = 24f
    const val TYPE_TITLE = 18f
    const val TYPE_BODY = 16f
    const val TYPE_BODY_SM = 14f
    const val TYPE_CAPTION = 13f
    const val TYPE_OVERLINE = 12f

    // touch + quiet-destructive geometry (dp): the shutoff keeps
    // a full 48dp target but wraps its width and carries no fill.
    const val TOUCH_MIN_DP = 48
}

object Themes {
    private const val PREFS = "omnidevient"
    private const val KEY = "theme"

    val ALL: List<Palette> = listOf(
        Palette(
            "Spaces",
            Color.rgb(18, 20, 32), Color.rgb(7, 8, 15),
            Color.rgb(74, 52, 128), Color.rgb(18, 66, 84),
            Color.rgb(36, 40, 58), Color.rgb(62, 68, 94),
            Color.rgb(233, 237, 250), Color.rgb(163, 171, 198),
            Color.rgb(124, 158, 255), Color.rgb(255, 122, 107),
            168, 198, 150, 128, Color.WHITE, 118, 56,
            Color.rgb(62, 96, 196), Color.rgb(24, 110, 116), Color.rgb(96, 64, 168), Color.rgb(245, 158, 11)
        ),
        Palette(
            "Midnight",
            Color.rgb(10, 10, 13), Color.rgb(0, 0, 0),
            Color.rgb(84, 56, 22), Color.rgb(34, 27, 54),
            Color.rgb(27, 27, 34), Color.rgb(56, 56, 66),
            Color.rgb(241, 241, 246), Color.rgb(156, 156, 166),
            Color.rgb(255, 176, 102), Color.rgb(255, 122, 107),
            172, 200, 152, 130, Color.WHITE, 100, 46,
            Color.rgb(150, 96, 44), Color.rgb(64, 96, 72), Color.rgb(84, 62, 120), Color.rgb(255, 176, 102)
        ),
        Palette(
            "Paper",
            Color.rgb(238, 240, 246), Color.rgb(208, 215, 232),
            Color.rgb(178, 198, 255), Color.rgb(255, 209, 178),
            Color.rgb(255, 255, 255), Color.rgb(192, 200, 218),
            Color.rgb(25, 27, 37), Color.rgb(92, 98, 118),
            Color.rgb(42, 122, 226), Color.rgb(198, 47, 59),
            188, 216, 168, 150, Color.WHITE, 210, 96,
            Color.rgb(42, 122, 226), Color.rgb(18, 130, 128), Color.rgb(110, 72, 190), Color.rgb(217, 119, 6)
        )
    )

    fun current(context: Context): Palette {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, ALL[0].name)
        return ALL.firstOrNull { it.name == name } ?: ALL[0]
    }

    fun set(context: Context, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, name).apply()
    }
}
