package com.zachery.omnidevient.editor

import android.content.Context

/** F4 probe door — the self-proof lives in EditorProbeImpl. */
object EditorProbe {
    fun run(context: Context): String = EditorProbeImpl.run(context)
}
