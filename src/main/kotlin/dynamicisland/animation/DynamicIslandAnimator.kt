package com.custom.statusbar.dynamicisland.animation

import androidx.compose.animation.core.KeyframesSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.keyframes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object DynamicIslandAnimator {
    fun sizeSpring(speed: Float = 1f, reducedMotion: Boolean = false): SpringSpec<Dp> {
        if (reducedMotion) {
            return SpringSpec(
                stiffness = Spring.StiffnessHigh,
                dampingRatio = Spring.DampingRatioNoBouncy
            )
        }
        return SpringSpec(
            dampingRatio = 0.85f,
            stiffness = 300f * speed.coerceIn(0.25f, 3f)
        )
    }

    fun floatSpring(speed: Float = 1f, reducedMotion: Boolean = false): SpringSpec<Float> {
        if (reducedMotion) {
            return SpringSpec(
                stiffness = Spring.StiffnessHigh,
                dampingRatio = Spring.DampingRatioNoBouncy
            )
        }
        return SpringSpec(
            dampingRatio = 0.85f,
            stiffness = 300f * speed.coerceIn(0.25f, 3f)
        )
    }

    fun expandTween(speed: Float = 1f, reducedMotion: Boolean = false): TweenSpec<Float> {
        val base = if (reducedMotion) 120 else 500
        val duration = (base / speed.coerceIn(0.25f, 3f)).toInt().coerceAtLeast(80)
        return TweenSpec(durationMillis = duration)
    }

    fun collapseTween(speed: Float = 1f, reducedMotion: Boolean = false): TweenSpec<Float> {
        val base = if (reducedMotion) 100 else 380
        val duration = (base / speed.coerceIn(0.25f, 3f)).toInt().coerceAtLeast(70)
        return TweenSpec(durationMillis = duration)
    }

    fun contentEntranceTween(speed: Float = 1f, reducedMotion: Boolean = false): TweenSpec<Float> {
        val base = if (reducedMotion) 80 else 200
        val duration = (base / speed.coerceIn(0.25f, 3f)).toInt().coerceAtLeast(60)
        return TweenSpec(durationMillis = duration)
    }

    fun overshootKeyframes(speed: Float = 1f): KeyframesSpec<Float> {
        val total = (420 / speed.coerceIn(0.25f, 3f)).toInt().coerceAtLeast(150)
        return keyframes {
            durationMillis = total
            1.0f at 0
            1.08f at (total * 0.45f).toInt()
            0.97f at (total * 0.75f).toInt()
            1.0f at total
        }
    }

    fun cornerRadiusForHeight(heightDp: Float): Dp =
        (heightDp / 2f).coerceAtMost(36f).dp
}
