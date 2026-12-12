package com.custom.statusbar

import android.app.Notification
import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.session.MediaController
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

// Order = priority for live activities (first wins the compact island, second gets the little bubble)
enum class Kind { CALL, NAV, TIMER, RIDE, MEDIA, PROGRESS, MSG, SYS }

class Act(val title: String, val pi: PendingIntent)

class Item(
    val key: String,
    val pkg: String,
    val label: String,
    val kind: Kind,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val art: Bitmap?,
    val progress: Float,
    val indeterminate: Boolean,
    val whenMs: Long,
    val countDown: Boolean,
    val chrono: Boolean,
    val playing: Boolean,
    val open: PendingIntent?,
    val color: Int,
    val mc: MediaController? = null,
    val reply: Notification.Action? = null,
    val acts: List<Act> = emptyList()
)

object IslandBus {
    private val main = Handler(Looper.getMainLooper())
    @Volatile var live: List<Item> = emptyList()
    var pendingReply: Item? = null
    var onLive: (() -> Unit)? = null
    var onBanner: ((Item) -> Unit)? = null

    val liveListeners = CopyOnWriteArrayList<(List<Item>) -> Unit>()
    val bannerListeners = CopyOnWriteArrayList<(Item) -> Unit>()

    fun updateLive(l: List<Item>) {
        live = l
        main.post {
            onLive?.invoke()
            for (listener in liveListeners) {
                listener(l)
            }
        }
    }

    fun banner(i: Item) {
        main.post {
            onBanner?.invoke(i)
            for (listener in bannerListeners) {
                listener(i)
            }
        }
    }
}
