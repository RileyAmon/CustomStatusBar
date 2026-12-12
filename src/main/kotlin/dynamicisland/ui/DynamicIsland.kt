package com.custom.statusbar.dynamicisland.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.custom.statusbar.dynamicisland.DynamicIslandController
import com.custom.statusbar.dynamicisland.activities.DynamicIslandExpandedBody
import com.custom.statusbar.dynamicisland.animation.DynamicIslandAnimator
import com.custom.statusbar.dynamicisland.gestures.DynamicIslandGestureHandler
import com.custom.statusbar.dynamicisland.haptics.DynamicIslandHaptics
import com.custom.statusbar.dynamicisland.model.BiometricOutcome
import com.custom.statusbar.dynamicisland.model.DynamicIslandActivity
import com.custom.statusbar.dynamicisland.state.IslandMode
import kotlinx.coroutines.delay

@Composable
fun DynamicIsland(
    controller: DynamicIslandController,
    haptics: DynamicIslandHaptics,
    modifier: Modifier = Modifier
) {
    val state by controller.uiState.collectAsState()
    val dims = state.dimensions
    val view = LocalView.current
    val statusTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LaunchedEffect(state.isExpanded, state.expandedActivity, dims.autoCollapseMs) {
        if (state.isExpanded && dims.autoCollapseMs > 0L) {
            delay(dims.autoCollapseMs)
            controller.collapse()
        }
    }

    LaunchedEffect(state.sideNotification?.id, state.primaryActivity != null) {
        val side = state.sideNotification
        if (side != null && state.primaryActivity != null && !state.isExpanded) {
            delay(5000L)
            if (controller.uiState.value.sideNotification?.id == side.id) {
                controller.showSideNotification(null)
            }
        }
    }

    val gestureHandler = remember(controller, haptics, view) {
        DynamicIslandGestureHandler(
            onTapIsland = {
                haptics.tap(view)
                if (!controller.uiState.value.isExpanded) controller.expand()
            },
            onTapOutside = {
                haptics.tap(view)
                controller.collapse()
            },
            onLongPressIsland = {
                haptics.longPress(view)
                controller.expand()
            },
            onSwipeUpDismiss = {
                haptics.tick(view)
                controller.collapse()
            },
            onSwitchActivity = {
                haptics.tick(view)
                controller.swapPrimaryAndSecondary()
            }
        )
    }

    val targetWidth = when (state.mode) {
        IslandMode.HIDDEN -> 0.dp
        IslandMode.MINIMAL -> dims.minimalWidthDp.dp
        IslandMode.COMPACT -> dims.compactWidthDp.dp
        IslandMode.EXPANDED, IslandMode.FULL_NOTIFICATION -> dims.expandedWidthDp.dp
        IslandMode.TRANSITIONING -> if (state.isExpanded) dims.expandedWidthDp.dp else dims.compactWidthDp.dp
    }

    val targetHeight = when (state.mode) {
        IslandMode.HIDDEN -> 0.dp
        IslandMode.MINIMAL -> maxOf(10f, dims.minimalHeightDp + dims.compactHeightAdjustDp).dp
        IslandMode.COMPACT -> maxOf(10f, dims.compactHeightDp + dims.compactHeightAdjustDp).dp
        IslandMode.EXPANDED, IslandMode.FULL_NOTIFICATION -> dims.expandedHeightDp.dp
        IslandMode.TRANSITIONING -> if (state.isExpanded) dims.expandedHeightDp.dp
        else maxOf(10f, dims.compactHeightDp + dims.compactHeightAdjustDp).dp
    }

    val animW by animateDpAsState(
        targetWidth,
        DynamicIslandAnimator.sizeSpring(dims.animationSpeedMultiplier, dims.reducedMotion),
        label = "W"
    )
    val animH by animateDpAsState(
        targetHeight,
        DynamicIslandAnimator.sizeSpring(dims.animationSpeedMultiplier, dims.reducedMotion),
        label = "H"
    )
    val radius by animateDpAsState(
        DynamicIslandAnimator.cornerRadiusForHeight(animH.value),
        DynamicIslandAnimator.sizeSpring(dims.animationSpeedMultiplier, dims.reducedMotion),
        label = "R"
    )

    val targetBg = if (state.isExpanded) {
        Color(0xFF0A0A0E).copy(alpha = dims.expandedGlassOpacity.coerceIn(0.15f, 1.0f))
    } else {
        Color(0xFF000000)
    }
    val bgColor by animateColorAsState(
        targetBg,
        tween(if (dims.reducedMotion) 80 else 220),
        label = "Bg"
    )
    val alpha by animateFloatAsState(
        targetValue = if (state.mode == IslandMode.HIDDEN) 0f else 1f,
        animationSpec = if (state.isExpanded) {
            DynamicIslandAnimator.expandTween(dims.animationSpeedMultiplier, dims.reducedMotion)
        } else {
            DynamicIslandAnimator.collapseTween(dims.animationSpeedMultiplier, dims.reducedMotion)
        },
        label = "Alpha"
    )

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    AnimatedVisibility(
        visible = state.mode != IslandMode.HIDDEN,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(180)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.isExpanded) {
                    if (state.isExpanded) {
                        detectTapGestures(
                            onTap = { gestureHandler.handleTap(isExpanded = true, insideIsland = false) }
                        )
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = statusTopPadding + 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(animW)
                            .height(animH)
                            .clip(RoundedCornerShape(radius))
                            .background(bgColor)
                            .pointerInput(state.isExpanded) {
                                detectTapGestures(
                                    onTap = { gestureHandler.handleTap(state.isExpanded, insideIsland = true) },
                                    onLongPress = { gestureHandler.handleLongPress(insideIsland = true) }
                                )
                            }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { dragX = 0f; dragY = 0f },
                                    onDrag = { chg, amt -> chg.consume(); dragX += amt.x; dragY += amt.y },
                                    onDragEnd = { gestureHandler.handleSwipe(dragX, dragY, dragY * 12f) }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val active = if (state.isExpanded) {
                            state.expandedActivity ?: state.primaryActivity
                        } else {
                            state.primaryActivity
                        }
                        if (active != null) {
                            if (state.isExpanded) {
                                DynamicIslandExpandedBody(
                                    activity = active,
                                    onAcceptCall = { controller.removeActivity(active.id) },
                                    onDeclineCall = { controller.removeActivity(active.id) },
                                    onTogglePlayPause = {
                                        if (active is DynamicIslandActivity.MusicPlayer) {
                                            if (active.isPlaying) active.mediaController?.transportControls?.pause()
                                            else active.mediaController?.transportControls?.play()
                                            controller.upsertActivity(active.copy(isPlaying = !active.isPlaying))
                                        }
                                    },
                                    onToggleTimerPause = {
                                        if (active is DynamicIslandActivity.CountdownTimer) {
                                            controller.upsertActivity(active.copy(isPaused = !active.isPaused))
                                        }
                                    },
                                    onCancelTimer = { controller.removeActivity(active.id) },
                                    onToggleStopwatch = {
                                        if (active is DynamicIslandActivity.Stopwatch) {
                                            controller.upsertActivity(active.copy(isRunning = !active.isRunning))
                                        }
                                    },
                                    onResetStopwatch = {
                                        if (active is DynamicIslandActivity.Stopwatch) {
                                            controller.upsertActivity(active.copy(elapsedMs = 0L, isRunning = false))
                                        }
                                    },
                                    onToggleRecordingPause = {
                                        if (active is DynamicIslandActivity.VoiceRecording) {
                                            controller.upsertActivity(active.copy(isPaused = !active.isPaused))
                                        }
                                    }
                                )
                            } else {
                                CompactActivityChip(activity = active, alpha = alpha)
                            }
                        }
                    }

                    val sec = state.secondaryActivity
                    if (!state.isExpanded && sec != null) {
                        Box(
                            modifier = Modifier
                                .size(maxOf(24f, animH.value).dp)
                                .clip(CircleShape)
                                .background(Color(0xFF000000))
                                .clickable {
                                    haptics.tap(view)
                                    controller.expand(sec)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = sec.priority.name.take(1),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }

                    val side = state.sideNotification
                    if (!state.isExpanded && state.primaryActivity != null && side != null) {
                        Box(
                            modifier = Modifier
                                .height(maxOf(26f, animH.value).dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF000000))
                                .clickable {
                                    haptics.tap(view)
                                    controller.showSideNotification(null)
                                    controller.expand(side, fullNotification = true)
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = side.title.ifEmpty { side.appName },
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactActivityChip(activity: DynamicIslandActivity, alpha: Float) {
    val scale by animateFloatAsState(if (alpha > 0.1f) 1f else 0.85f, label = "ChipScale")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .scale(scale),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = when (activity) {
                is DynamicIslandActivity.IncomingCall -> activity.callerName
                is DynamicIslandActivity.MusicPlayer -> activity.trackTitle
                is DynamicIslandActivity.BatteryCharging -> "${activity.percentage}%"
                is DynamicIslandActivity.CountdownTimer -> "${(activity.remainingMs / 1000L).coerceAtLeast(0L)}s"
                is DynamicIslandActivity.Stopwatch -> "${(activity.elapsedMs / 1000L).coerceAtLeast(0L)}s"
                is DynamicIslandActivity.Navigation -> activity.distanceText
                is DynamicIslandActivity.BluetoothConnection -> activity.deviceName
                is DynamicIslandActivity.FileTransfer -> "${(activity.progressFraction * 100).toInt()}%"
                is DynamicIslandActivity.Download -> "${(activity.progressFraction * 100).toInt()}%"
                is DynamicIslandActivity.FingerprintAuth -> if (activity.outcome == BiometricOutcome.SUCCESS) "OK" else "ID"
                is DynamicIslandActivity.VoiceRecording -> "REC"
                is DynamicIslandActivity.LiveNotification -> activity.title
                is DynamicIslandActivity.QuickShare -> "${(activity.progressFraction * 100).toInt()}%"
                is DynamicIslandActivity.SportsScore -> "${activity.homeScore}-${activity.awayScore}"
            },
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
