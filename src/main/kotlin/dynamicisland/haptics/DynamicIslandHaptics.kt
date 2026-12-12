package com.custom.statusbar.dynamicisland.haptics

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

class DynamicIslandHaptics(
    private val context: Context,
    private val enabledProvider: () -> Boolean
) {
    fun tap(view: View?) {
        if (!enabledProvider()) return
        view?.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.KEYBOARD_TAP
        )
    }

    fun longPress(view: View?) {
        if (!enabledProvider()) return
        view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun tick(view: View?) {
        if (!enabledProvider()) return
        view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun reject(view: View?) {
        if (!enabledProvider()) return
        view?.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT
            else HapticFeedbackConstants.VIRTUAL_KEY
        )
    }

    fun context(): Context = context
}
