package com.zachery.omnidevient.dashboard

import android.content.Context

/** F2 probe door — the registry self-proof lives in TweakRegistry.runProbe. */
object DashboardProbe {
    fun run(context: Context): String = TweakRegistry.runProbe(context)
}
