package com.custom.statusbar.dynamicisland.gestures

import kotlin.math.abs

class DynamicIslandGestureHandler(
    private val onTapIsland: () -> Unit,
    private val onTapOutside: () -> Unit,
    private val onLongPressIsland: () -> Unit,
    private val onSwipeUpDismiss: () -> Unit,
    private val onSwitchActivity: () -> Unit
) {
    fun handleTap(isExpanded: Boolean, insideIsland: Boolean) {
        if (isExpanded && !insideIsland) onTapOutside() else onTapIsland()
    }

    fun handleLongPress(insideIsland: Boolean) {
        if (insideIsland) onLongPressIsland()
    }

    fun handleSwipe(deltaX: Float, deltaY: Float, velocityY: Float) {
        if (deltaY < -48f || velocityY < -600f) onSwipeUpDismiss()
        else if (abs(deltaX) > 72f && abs(deltaX) > abs(deltaY)) onSwitchActivity()
    }
}
