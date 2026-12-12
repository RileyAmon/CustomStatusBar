package com.custom.statusbar

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap

class NotifListener : NotificationListenerService() {
    private val live = LinkedHashMap<String, Item>()
    private val lastText = HashMap<String, String>()
    private val rides = setOf("ee.mtakso.client", "com.ubercab", "com.lyft.android", "com.olacabs.customer")

    override fun onListenerConnected() {
        live.clear()
        try { activeNotifications?.forEach { handle(it, false) } } catch (_: Exception) {}
        IslandBus.updateLive(live.values.toList())
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handle(sbn, true)
        IslandBus.updateLive(live.values.toList())
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        live.remove(sbn.key)
        lastText.remove(sbn.key)
        IslandBus.updateLive(live.values.toList())
    }

    private fun handle(sbn: StatusBarNotification, fresh: Boolean) {
        val n = sbn.notification ?: return
        val pkg = sbn.packageName
        if (pkg == packageName || pkg == "com.android.systemui") return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        val item = build(sbn, ongoing) ?: return
        if (item.kind == Kind.MEDIA && !item.playing) {
            live.remove(sbn.key)
            return
        }
        if (item.kind != Kind.MSG) {
            live[sbn.key] = item
            return
        }
        live.remove(sbn.key)
        if (!fresh || ongoing) return
        val sig = item.title + "|" + item.text
        if (lastText[sbn.key] == sig) return
        lastText[sbn.key] = sig
        val rk = Ranking()
        if (currentRanking.getRanking(sbn.key, rk) && rk.importance < NotificationManager.IMPORTANCE_DEFAULT) return
        IslandBus.banner(item)
    }

    private fun build(sbn: StatusBarNotification, ongoing: Boolean): Item? {
        val n = sbn.notification
        val ex = n.extras
        val pkg = sbn.packageName
        val pm = packageManager
        val label = try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
        val icon: Bitmap? = try {
            pm.getApplicationIcon(pkg).toBitmap(72, 72)
        } catch (_: Exception) {
            null
        }
        var title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var text = (ex.getCharSequence(Notification.EXTRA_TEXT) ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        val max = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val prog = if (max > 0) ex.getInt(Notification.EXTRA_PROGRESS, 0).toFloat() / max else -1f
        val indet = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        val chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        val cat = n.category
        @Suppress("DEPRECATION")
        val token = ex.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        val kind = when {
            cat == Notification.CATEGORY_CALL && ongoing -> Kind.CALL
            token != null -> Kind.MEDIA
            cat == "navigation" || (ongoing && pkg == "com.google.android.apps.maps") -> Kind.NAV
            ongoing && pkg in rides -> Kind.RIDE
            ongoing && (chrono || cat == "stopwatch" || pkg.contains("clockpackage")) -> Kind.TIMER
            ongoing && (max > 0 || indet) -> Kind.PROGRESS
            else -> Kind.MSG
        }
        var art: Bitmap? = try {
            n.getLargeIcon()?.loadDrawable(this)?.toBitmap(96, 96)
        } catch (_: Exception) {
            null
        }
        var playing = false
        var mcRef: MediaController? = null
        if (kind == Kind.MEDIA && token != null) {
            try {
                val mc = MediaController(this, token)
                mcRef = mc
                val md = mc.metadata
                md?.getString(MediaMetadata.METADATA_KEY_TITLE)?.let { title = it }
                md?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.let { text = it }
                val mArt = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                if (mArt != null) art = Bitmap.createScaledBitmap(mArt, 96, 96, true)
                playing = mc.playbackState?.state == PlaybackState.STATE_PLAYING
            } catch (_: Exception) {}
        }
        if (kind == Kind.MSG && getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            title = label
            text = "New notification"
            art = null
        }
        if (title.isEmpty() && text.isEmpty()) return null
        val col = if (n.color != 0) n.color else Color.WHITE
        val replyAct = if (kind == Kind.MSG) {
            n.actions?.firstOrNull { a -> a.remoteInputs?.isNotEmpty() == true && a.actionIntent != null }
        } else {
            null
        }
        val acts: List<Act> = if (kind != Kind.MSG && kind != Kind.MEDIA) {
            n.actions?.filter { a -> a.actionIntent != null && a.remoteInputs.isNullOrEmpty() }
                ?.take(2)
                ?.map { a -> Act(a.title?.toString().orEmpty(), a.actionIntent) }
                ?: emptyList()
        } else {
            emptyList()
        }
        return Item(
            sbn.key, pkg, label, kind, title, text, icon, art, prog, indet,
            n.`when`, ex.getBoolean("android.chronometerCountDown"), chrono, playing, n.contentIntent, col,
            mcRef, replyAct, acts
        )
    }
}
