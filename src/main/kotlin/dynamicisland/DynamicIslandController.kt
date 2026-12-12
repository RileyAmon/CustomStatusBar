package com.custom.statusbar.dynamicisland

import com.custom.statusbar.Item
import com.custom.statusbar.Kind
import com.custom.statusbar.dynamicisland.model.DynamicIslandActivity
import com.custom.statusbar.dynamicisland.state.DynamicIslandUiState
import com.custom.statusbar.dynamicisland.state.IslandDimensions
import com.custom.statusbar.dynamicisland.state.IslandMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class DynamicIslandController(
    private val manager: DynamicIslandActivityManager = DynamicIslandActivityManager()
) {
    private val _uiState = MutableStateFlow(DynamicIslandUiState())
    val uiState: StateFlow<DynamicIslandUiState> = _uiState.asStateFlow()

    fun updateDimensions(dimensions: IslandDimensions) {
        _uiState.update { cur ->
            val mode = if (cur.primaryActivity == null && cur.sideNotification == null && !cur.isExpanded) {
                IslandMode.HIDDEN
            } else cur.mode
            cur.copy(dimensions = dimensions, mode = mode)
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (!enabled) {
            collapse()
            _uiState.update { it.copy(mode = IslandMode.HIDDEN) }
        } else {
            _uiState.update { cur ->
                cur.copy(
                    mode = when {
                        cur.isExpanded -> IslandMode.EXPANDED
                        cur.primaryActivity != null -> IslandMode.COMPACT
                        cur.sideNotification != null -> IslandMode.MINIMAL
                        else -> IslandMode.HIDDEN
                    }
                )
            }
        }
    }

    fun upsertActivity(activity: DynamicIslandActivity) {
        val pair = manager.upsert(activity)
        _uiState.update { cur ->
            val primary = pair.getOrNull(0)
            val secondary = pair.getOrNull(1)
            cur.copy(
                primaryActivity = primary,
                secondaryActivity = secondary,
                expandedActivity = if (cur.isExpanded) (cur.expandedActivity ?: primary) else null,
                mode = when {
                    cur.isExpanded -> IslandMode.EXPANDED
                    primary != null -> IslandMode.COMPACT
                    cur.sideNotification != null -> IslandMode.MINIMAL
                    else -> IslandMode.HIDDEN
                }
            )
        }
    }

    fun removeActivity(id: String) {
        val pair = manager.remove(id)
        _uiState.update { cur ->
            val primary = pair.getOrNull(0)
            val secondary = pair.getOrNull(1)
            val stillExpanded = cur.isExpanded && cur.expandedActivity?.id != id
            cur.copy(
                primaryActivity = primary,
                secondaryActivity = secondary,
                expandedActivity = if (stillExpanded) cur.expandedActivity else null,
                isExpanded = stillExpanded,
                mode = when {
                    stillExpanded -> IslandMode.EXPANDED
                    primary != null -> IslandMode.COMPACT
                    cur.sideNotification != null -> IslandMode.MINIMAL
                    else -> IslandMode.HIDDEN
                }
            )
        }
    }

    fun showSideNotification(notification: DynamicIslandActivity.LiveNotification?) {
        _uiState.update { cur ->
            val hasAny = cur.primaryActivity != null || notification != null || cur.isExpanded
            cur.copy(
                sideNotification = notification,
                mode = when {
                    cur.isExpanded -> IslandMode.EXPANDED
                    cur.primaryActivity != null -> IslandMode.COMPACT
                    hasAny -> IslandMode.MINIMAL
                    else -> IslandMode.HIDDEN
                }
            )
        }
    }

    fun expand(activity: DynamicIslandActivity? = null, fullNotification: Boolean = false) {
        _uiState.update { cur ->
            val target = activity ?: cur.sideNotification ?: cur.primaryActivity ?: return@update cur
            cur.copy(
                isExpanded = true,
                expandedActivity = target,
                mode = if (fullNotification) IslandMode.FULL_NOTIFICATION else IslandMode.EXPANDED
            )
        }
    }

    fun collapse() {
        _uiState.update { cur ->
            val nextMode = when {
                cur.primaryActivity != null -> IslandMode.COMPACT
                cur.sideNotification != null -> IslandMode.MINIMAL
                else -> IslandMode.HIDDEN
            }
            cur.copy(
                isExpanded = false,
                expandedActivity = null,
                mode = nextMode
            )
        }
    }

    fun swapPrimaryAndSecondary() {
        _uiState.update { cur ->
            val first = cur.primaryActivity
            val second = cur.secondaryActivity
            if (first == null || second == null) cur
            else cur.copy(primaryActivity = second, secondaryActivity = first)
        }
    }

    fun syncLiveItems(items: List<Item>) {
        val mapped = items.mapNotNull { it.toIslandActivity() }
        manager.clearAll()
        mapped.forEach { manager.upsert(it) }
        val pair = manager.topTwo()
        _uiState.update { cur ->
            val primary = pair.getOrNull(0)
            val secondary = pair.getOrNull(1)
            cur.copy(
                primaryActivity = primary,
                secondaryActivity = secondary,
                mode = when {
                    cur.isExpanded -> IslandMode.EXPANDED
                    primary != null -> IslandMode.COMPACT
                    cur.sideNotification != null -> IslandMode.MINIMAL
                    else -> IslandMode.HIDDEN
                }
            )
        }
    }

    fun postNotificationBanner(item: Item) {
        val notif = DynamicIslandActivity.LiveNotification(
            id = item.key,
            appName = item.label,
            title = item.title,
            body = item.text,
            icon = item.icon ?: item.art,
            canReply = item.reply != null
        )
        if (_uiState.value.primaryActivity != null && !_uiState.value.isExpanded) {
            showSideNotification(notif)
        } else {
            expand(notif, fullNotification = true)
        }
    }
}

fun Item.toIslandActivity(): DynamicIslandActivity? = when (kind) {
    Kind.CALL -> DynamicIslandActivity.IncomingCall(
        id = key,
        callerName = title.ifEmpty { label },
        statusText = text.ifEmpty { "Active call" },
        avatar = art ?: icon
    )
    Kind.MEDIA -> DynamicIslandActivity.MusicPlayer(
        id = key,
        trackTitle = title.ifEmpty { label },
        artistName = text,
        albumArt = art ?: icon,
        isPlaying = playing,
        progressFraction = progress.coerceIn(0f, 1f),
        mediaController = mc
    )
    Kind.TIMER -> DynamicIslandActivity.CountdownTimer(
        id = key,
        label = title.ifEmpty { label },
        remainingMs = if (countDown) (whenMs - System.currentTimeMillis()).coerceAtLeast(0L) else 0L,
        totalMs = 60_000L,
        isPaused = false
    )
    Kind.NAV -> DynamicIslandActivity.Navigation(
        id = key,
        instruction = title.ifEmpty { label },
        distanceText = text.ifEmpty { "Navigating" }
    )
    Kind.PROGRESS -> DynamicIslandActivity.Download(
        id = key,
        title = title.ifEmpty { label },
        progressFraction = progress.coerceIn(0f, 1f)
    )
    Kind.MSG -> DynamicIslandActivity.LiveNotification(
        id = key,
        appName = label,
        title = title,
        body = text,
        icon = icon ?: art,
        canReply = reply != null
    )
    Kind.RIDE, Kind.SYS -> DynamicIslandActivity.LiveNotification(
        id = key,
        appName = label,
        title = title.ifEmpty { label },
        body = text,
        icon = icon ?: art,
        canReply = false
    )
}
