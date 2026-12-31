package com.ras4ek.ras4code.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.Display
import android.view.WindowManager
import java.util.Locale

/**
 * NedoCode's refresh-rate helper: while the app is open it can ask Android to hold
 * the display on its highest available refresh rate (90, 120, 144 Hz and so on).
 */
object DisplayRefresh {
    fun display(context: Context): Display? = runCatching {
        val shown = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.display else null
        shown ?: run {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
        }
    }.getOrNull()

    /** All display modes the screen reports, best first. */
    fun modes(context: Context): List<Display.Mode> {
        val list = display(context)?.supportedModes?.toList() ?: return emptyList()
        return list.sortedWith(
            compareByDescending<Display.Mode> { it.refreshRate }
                .thenByDescending { it.physicalWidth.toLong() * it.physicalHeight.toLong() }
                .thenBy { it.modeId },
        )
    }

    /** The mode with the highest refresh rate; ties prefer the sharpest resolution. */
    fun bestMode(context: Context): Display.Mode? = modes(context).firstOrNull()

    /** Highest refresh rate the screen can do, in Hz. */
    fun maxRate(context: Context): Float =
        bestMode(context)?.refreshRate ?: display(context)?.refreshRate ?: 60f

    /** Current display refresh rate in Hz. */
    fun currentRate(context: Context): Float = display(context)?.refreshRate ?: 0f

    /** Example: 120.0 -> "120", 59.94 -> "59.9". */
    fun label(rate: Float): String {
        val text = String.format(Locale.US, "%.1f", rate)
        return if (text.endsWith(".0")) text.dropLast(2) else text
    }

    /**
     * Apply the preference to the activity window. Turning it off clears both hints,
     * so Android is free to use its power-saving refresh rate again.
     */
    fun apply(activity: Activity, highRefresh: Boolean) {
        runCatching {
            val window = activity.window
            val best = if (highRefresh) bestMode(activity) else null
            val attrs = window.attributes
            val modeId = best?.modeId ?: 0
            val rate = best?.refreshRate ?: 0f
            if (attrs.preferredDisplayModeId == modeId && attrs.preferredRefreshRate == rate) return
            attrs.preferredDisplayModeId = modeId
            attrs.preferredRefreshRate = rate
            window.attributes = attrs
        }
    }
}
