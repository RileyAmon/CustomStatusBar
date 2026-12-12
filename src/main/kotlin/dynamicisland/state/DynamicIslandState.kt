package com.custom.statusbar.dynamicisland.state

import androidx.compose.runtime.Immutable
import com.custom.statusbar.dynamicisland.model.DynamicIslandActivity

enum class IslandMode {
    HIDDEN,
    COMPACT,
    MINIMAL,
    EXPANDED,
    FULL_NOTIFICATION,
    TRANSITIONING
}

@Immutable
data class IslandDimensions(
    val compactWidthDp: Float = 120f,
    val compactHeightDp: Float = 36f,
    val compactHeightAdjustDp: Float = 0f,
    val minimalWidthDp: Float = 80f,
    val minimalHeightDp: Float = 36f,
    val expandedWidthDp: Float = 340f,
    val expandedHeightDp: Float = 150f,
    val expandedGlassOpacity: Float = 0.85f,
    val autoCollapseMs: Long = 4500L,
    val animationSpeedMultiplier: Float = 1.0f,
    val reducedMotion: Boolean = false,
    val floatingOverlayEnabled: Boolean = false
)

@Immutable
data class DynamicIslandUiState(
    val mode: IslandMode = IslandMode.HIDDEN,
    val primaryActivity: DynamicIslandActivity? = null,
    val secondaryActivity: DynamicIslandActivity? = null,
    val expandedActivity: DynamicIslandActivity? = null,
    val sideNotification: DynamicIslandActivity.LiveNotification? = null,
    val isExpanded: Boolean = false,
    val dimensions: IslandDimensions = IslandDimensions()
)
