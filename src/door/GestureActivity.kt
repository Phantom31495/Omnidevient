package com.zachery.omnidevient.door

import android.app.Activity
import android.os.Bundle
import android.view.MotionEvent
import android.widget.TextView
import com.zachery.omnidevient.hands.GestureCompiler

/**
 * D6 — the gesture-activity channel's face, and H4's inbound
 * surface: touches on this surface are classified by geometry into
 * named intents (tap / longPress / swipes) and recorded into the
 * same inbound ring the D1 event stream feeds — the inbound
 * vocabulary is one vocabulary, whatever surface it arrives on.
 * Compiled outbound gestures dispatch through the broker input
 * lane (own display) or D1 (real display, gated by his word).
 */
class GestureActivity : Activity() {

    private val points = mutableListOf<Triple<Float, Float, Long>>()
    private lateinit var tv: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tv = TextView(this)
        tv.text = "Omnidevient — Gestures\n\nTouch this surface: your gesture is classified " +
            "(tap, long press, swipes) and named. Compiled plans are chunked to the AOSP caps " +
            "(≤20 strokes, ≤60 s) and every dispatch is verified, never assumed."
        tv.textSize = 16f
        tv.setPadding(48, 48, 48, 48)
        setContentView(tv)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                points.clear()
                points += Triple(event.x, event.y, event.eventTime)
            }
            MotionEvent.ACTION_MOVE -> points += Triple(event.x, event.y, event.eventTime)
            MotionEvent.ACTION_UP -> {
                points += Triple(event.x, event.y, event.eventTime)
                val named = GestureCompiler.classifyTouch(points)
                OmniAccessibilityService.recordInbound(named, packageName)
                tv.text = "Last gesture here: $named\n\nInbound counts so far: " +
                    OmniAccessibilityService.inboundCounts().entries.joinToString(", ") { "${it.key}=${it.value}" }
            }
        }
        return true
    }
}
