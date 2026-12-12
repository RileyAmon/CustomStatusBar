package com.custom.statusbar

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Region
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min

class IslandHost(
    private val ctx: Context,
    private val wm: WindowManager,
    private val sp: SharedPreferences,
    private val sink: (RectF?) -> Unit
) : IslandView.Cb {
    val view = IslandView(ctx, sp)
    private val h = Handler(Looper.getMainLooper())
    private var shown = false
    private var added = false
    private var winLeft = 0f
    private var holdMs = 4000L
    private val collapseR = Runnable { view.collapse() }
    private val sideExpireR = Runnable { view.clearSideBanner() }
    private val dn = ctx.resources.displayMetrics.density

    private fun params(): WindowManager.LayoutParams {
        val sw = wm.currentWindowMetrics.bounds.width()
        // Allow wider overlay window when expanded so side-by-side & wide expanded layouts have room
        val maxOverlayDp = if (view.isExpanded) 580f else 520f
        val ww = min(sw, (maxOverlayDp * dn).toInt())
        winLeft = (sw - ww) / 2f
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        if (!shown) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(
            ww, (280 * dn).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "CustomIsland"
        }
    }

    fun start() {
        view.cb = this
        view.visibility = View.INVISIBLE
        wm.addView(view, params())
        added = true
        IslandBus.onLive = { refresh() }
        IslandBus.onBanner = { show(it) }
        refresh()
    }

    fun stop() {
        h.removeCallbacksAndMessages(null)
        IslandBus.onLive = null
        IslandBus.onBanner = null
        if (added) try { wm.removeView(view) } catch (_: Exception) {}
        added = false
    }

    fun prefsChanged() { relayout(); view.reconfigure() }

    fun relayout() { if (added) try { wm.updateViewLayout(view, params()) } catch (_: Exception) {} }

    private fun refresh() {
        val ok = sp.getBoolean("island", true) && sp.getBoolean("islandLive", true)
        val sorted = if (ok) IslandBus.live.sortedBy { it.kind.ordinal } else emptyList()
        view.updateLive(sorted.getOrNull(0), sorted.getOrNull(1))
        if (sorted.isEmpty() && view.sideBanner != null) {
            h.removeCallbacks(sideExpireR)
            view.clearSideBanner()
        }
        view.banner?.let { b -> sorted.firstOrNull { it.key == b.key }?.let { view.swapBanner(it) } }
    }

    private fun schedule(ms: Long) { h.removeCallbacks(collapseR); h.postDelayed(collapseR, ms) }

    private fun show(i: Item) {
        if (!sp.getBoolean("island", true) || !sp.getBoolean("islandBanner", true)) return
        // If there is an active live activity and we're not currently expanded, show incoming notification beside the island for 5 seconds
        if (view.live != null && !view.isExpanded) {
            view.showSideBanner(i)
            h.removeCallbacks(sideExpireR)
            h.postDelayed(sideExpireR, 5000L)
            return
        }
        holdMs = sp.getInt("islandSecs", 4) * 1000L * (if (i.reply != null) 2 else 1)
        view.expand(i)
        schedule(holdMs)
    }

    private fun fire(pi: PendingIntent?) {
        if (pi == null) return
        try {
            val opts = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= 34) opts.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            pi.send(ctx, 0, null, null, null, null, opts.toBundle())
        } catch (_: Exception) {}
    }

    private fun openApp(i: Item) {
        if (i.open != null) { fire(i.open); return }
        if (i.pkg.isEmpty()) return
        ctx.packageManager.getLaunchIntentForPackage(i.pkg)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(it) } catch (_: Exception) {}
        }
    }

    // Blur source: downscaled screenshot of what's behind the island while idle
    fun capture(bmp: Bitmap) {
        if (!added || view.visibility == View.VISIBLE || view.width <= 0) return
        try {
            val x = winLeft.toInt().coerceAtLeast(0)
            val ww = min(view.width, bmp.width - x)
            val hh = min(view.height, bmp.height)
            if (ww < 32 || hh < 32) return
            var b = Bitmap.createBitmap(bmp, x, 0, ww, hh)
            var tw = ww; var th = hh
            while (tw > ww / 14 && tw > 8) {
                tw /= 2; th = max(1, th / 2)
                val nb = Bitmap.createScaledBitmap(b, tw, th, true)
                if (b !== bmp) b.recycle()
                b = nb
            }
            view.setBackdrop(b)
        } catch (_: Exception) {}
    }

    fun markStale() = view.markStale()

    // ---- IslandView.Cb ----
    override fun onTap() {
        if (view.isExpanded) schedule(holdMs)
        else view.live?.let { openApp(it) }
    }

    override fun onLong() {
        val b = view.banner
        if (view.isExpanded && b != null) {
            h.removeCallbacks(collapseR)
            openApp(b)
            view.collapse()
        } else {
            view.live?.let { h.removeCallbacks(collapseR); view.expand(it); holdMs = 6000L; schedule(holdMs) }
        }
    }

    override fun onDismiss() { h.removeCallbacks(collapseR); view.collapse() }

    override fun onTouch(down: Boolean) {
        if (down) h.removeCallbacks(collapseR) else if (view.isExpanded) schedule(holdMs)
    }

    override fun onOpen(i: Item) { openApp(i); h.removeCallbacks(collapseR); view.collapse() }

    override fun onReply(i: Item) {
        IslandBus.pendingReply = i
        h.removeCallbacks(collapseR)
        view.collapse()
        try {
            ctx.startActivity(Intent(ctx, ReplyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
    }

    override fun onMedia(i: Item, which: Int) {
        val t = i.mc?.transportControls ?: return
        when (which) {
            0 -> t.skipToPrevious()
            2 -> t.skipToNext()
            else -> if (i.mc?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) t.pause() else t.play()
        }
        schedule(holdMs)
    }

    override fun onAct(i: Item, idx: Int) {
        i.acts.getOrNull(idx)?.let { fire(it.pi) }
        h.removeCallbacks(collapseR)
        view.collapse()
    }

    override fun onSideBannerTap(i: Item) {
        h.removeCallbacks(sideExpireR)
        holdMs = sp.getInt("islandSecs", 4) * 1000L * (if (i.reply != null) 2 else 1)
        view.expand(i)
        schedule(holdMs)
    }

    override fun onSideBannerExpire() {
        h.removeCallbacks(sideExpireR)
    }

    override fun onShown(shown: Boolean) {
        this.shown = shown
        relayout()
    }

    override fun onRect(r: RectF?) {
        if (r == null) { sink(null); return }
        sink(RectF(r.left + winLeft, r.top, r.right + winLeft, r.bottom))
        if (Build.VERSION.SDK_INT >= 33) {
            // When expanded, allow full view touchable area so outside taps hit onTouchEvent and collapse
            val reg = if (view.isExpanded) {
                Region(0, 0, view.width, view.height)
            } else {
                Region(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
            }
            view.rootSurfaceControl?.setTouchableRegion(reg)
        }
    }
}
