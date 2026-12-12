package com.custom.statusbar

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.*
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class IslandView(ctx: Context, private val sp: SharedPreferences) : View(ctx) {
    interface Cb {
        fun onTap()
        fun onLong()
        fun onDismiss()
        fun onShown(shown: Boolean)
        fun onRect(r: RectF?)
        fun onTouch(down: Boolean)
        fun onOpen(i: Item)
        fun onReply(i: Item)
        fun onMedia(i: Item, which: Int)
        fun onAct(i: Item, idx: Int)
        fun onSideBannerTap(i: Item)
        fun onSideBannerExpire()
    }

    private class Hit(val id: Int, val r: RectF, val run: () -> Unit)
    private class Geom(
        val title: StaticLayout, val body: StaticLayout?, val avatar: Boolean, val textX: Float,
        val progY: Float, val ctrlTop: Float, val total: Float, val mediaProg: Boolean
    )

    var cb: Cb? = null
    var live: Item? = null
        private set
    var banner: Item? = null
        private set
    var sideBanner: Item? = null
        private set
    private var bubbleItem: Item? = null
    private var expanded = false
    val isExpanded get() = expanded

    private val dn = resources.displayMetrics.density
    private fun dp(v: Float) = v * dn
    private fun pref(k: String, d: Int) = dp(sp.getInt(k, d).toFloat())

    private var w = 0f
    private var h = 0f
    private var alphaPill = 0f
    private var alphaTarget = 0f
    private var bubbleScale = 0f
    private var sideScale = 0f
    private var holeCy = 0f
    private var holeH = 0f
    private var backdrop: Bitmap? = null
    private var backAt = 0L
    private var stale = false
    private var phase = 0f
    private var looping = false
    private var bannerAt = 0L
    private var sideBannerStartAt = 0L
    private val sideBannerDurationMs = 5000L

    private var alphaAnim: ValueAnimator? = null
    private var bubbleAnim: ValueAnimator? = null
    private var sideAnim: ValueAnimator? = null
    private var glowAnim: ValueAnimator? = null

    private val hits = ArrayList<Hit>()
    private var lastIslandRect = RectF()
    private var lastSideRect: RectF? = null
    private var pressedId = 0
    private var touchX = 0f
    private var touchY = 0f
    private var touchGlow = 0f
    private var press = 0f
    private var dragY = 0f
    private var dragTotal = 0f
    private var dragging = false

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bp = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.65f) })
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.35f) })
    }
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val titleP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 700, false)
        textSize = dp(16.5f)
        color = Color.WHITE
    }
    private val bodyP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 400, false)
        textSize = dp(14f)
        color = Color.argb(220, 255, 255, 255)
    }
    private val pop = OvershootInterpolator(2.2f)

    // springs: size morph, press squish, drag rubber-band
    private val wH = FloatValueHolder(0f)
    private val hH = FloatValueHolder(0f)
    private val pressH = FloatValueHolder(0f)
    private val dragH = FloatValueHolder(0f)
    private val sprW = SpringAnimation(wH).setSpring(SpringForce(0f).setStiffness(330f).setDampingRatio(0.66f))
    private val sprH = SpringAnimation(hH).setSpring(SpringForce(0f).setStiffness(370f).setDampingRatio(0.74f))
    private val sprP = SpringAnimation(pressH).setSpring(SpringForce(0f).setStiffness(850f).setDampingRatio(0.5f))
    private val sprD = SpringAnimation(dragH).setSpring(SpringForce(0f).setStiffness(240f).setDampingRatio(0.55f))

    init {
        sprW.addUpdateListener { _, v, _ -> w = min(v, max(dp(60f), width - dp(2f))); emitRect(); invalidate() }
        sprH.addUpdateListener { _, v, _ -> h = max(0f, v); emitRect(); invalidate() }
        sprH.addEndListener { _, _, _, _ -> if (!expanded) banner = null; invalidate() }
        sprP.addUpdateListener { _, v, _ -> press = v; invalidate() }
        sprD.addUpdateListener { _, v, _ -> dragY = v; invalidate() }
    }

    private val loop = object : Runnable {
        override fun run() {
            if (visibility != VISIBLE) { looping = false; return }
            val now = SystemClock.uptimeMillis()
            phase = (now % 1200L) / 1200f

            // Auto-dismiss side notification after 5 seconds
            val sb = sideBanner
            if (sb != null && sideBannerStartAt > 0L) {
                val elapsed = now - sideBannerStartAt
                if (elapsed >= sideBannerDurationMs) {
                    clearSideBanner()
                    cb?.onSideBannerExpire()
                }
            }

            invalidate()
            postOnAnimation(this)
        }
    }

    private fun tick(kind: Int) {
        if (!sp.getBoolean("islandHaptics", true)) return
        performHapticFeedback(kind)
    }

    private fun confirmTick() =
        tick(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)

    private val gd = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            for (i in hits.indices.reversed()) {
                if (hits[i].r.contains(e.x, e.y)) {
                    confirmTick()
                    hits[i].run()
                    return true
                }
            }
            if (expanded && !lastIslandRect.contains(e.x, e.y)) {
                confirmTick()
                collapse()
                cb?.onDismiss()
                return true
            }
            cb?.onTap()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            if (expanded && !lastIslandRect.contains(e.x, e.y)) {
                collapse()
                cb?.onDismiss()
                return
            }
            tick(HapticFeedbackConstants.LONG_PRESS)
            cb?.onLong()
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (expanded && e1 != null && !lastIslandRect.contains(e1.x, e1.y)) return false
            val t = e2.y - (e1?.y ?: e2.y)
            dragTotal = t
            dragging = true
            sprP.animateToFinalPosition(0f)
            dragH.value = if (t < 0) t * 0.55f else dp(14f) * (1f - exp(-t / dp(70f)))
            dragY = dragH.value
            invalidate()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (expanded && e1 != null && !lastIslandRect.contains(e1.x, e1.y)) return false
            if (vy < -500f) cb?.onDismiss()
            return true
        }
    })

    // ---------- geometry ----------
    private fun cxPos() = width / 2f + pref("islandX", 0)

    // Allow much deeper negative height reduction via islandHAdj (down to -60dp+)
    private fun compSize(): Pair<Float, Float> {
        val adj = sp.getInt("islandHAdj", 0).coerceIn(-80, 40)
        val rawH = holeH + dp(10f) + dp(adj.toFloat())
        return Pair(
            max(dp(56f), pref("islandW", 132)),
            max(dp(10f), rawH)
        )
    }

    private fun topY() = max(0f, holeCy - compSize().second / 2f + pref("islandY", 0))

    // Wider expanded width support
    private fun expW(): Float {
        val configured = sp.getInt("islandExpW", 412)
        val clampedPref = dp(configured.coerceIn(220, 560).toFloat())
        return max(dp(220f), min(clampedPref, max(dp(220f), width - dp(4f))))
    }

    private fun hasControls(m: Item) = m.mc != null || m.reply != null || m.acts.isNotEmpty()

    private var gItem: Item? = null
    private var gEw = 0f
    private var gCh = 0f
    private var gVal: Geom? = null
    private fun geomFor(m: Item, ew: Float, ch: Float): Geom {
        val g = gVal
        if (g != null && gItem === m && gEw == ew && gCh == ch) return g
        val n = buildGeom(m, ew, ch)
        gItem = m; gEw = ew; gCh = ch; gVal = n
        return n
    }

    private fun buildGeom(m: Item, ew: Float, ch: Float): Geom {
        val padX = dp(18f)
        val avatar = m.art != null || m.icon != null || m.kind == Kind.SYS
        val av = if (avatar) dp(48f) else 0f
        val textX = padX + if (avatar) av + dp(12f) else 0f
        val reserve = if (m.kind == Kind.TIMER || m.kind == Kind.CALL) dp(104f) else 0f
        val textW = max(dp(60f), ew - textX - padX - reserve).toInt()
        val ttl = if (m.title.isEmpty()) m.label else m.title
        val title = StaticLayout.Builder.obtain(ttl, 0, ttl.length, titleP, textW)
            .setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).build()
        val body = if (m.text.isNotEmpty()) StaticLayout.Builder.obtain(m.text, 0, m.text.length, bodyP, textW)
            .setMaxLines(if (m.kind == Kind.MSG) 3 else 2).setEllipsize(TextUtils.TruncateAt.END).build() else null
        val lay = title.height + if (body != null) dp(3f) + body.height else 0f
        var y = max(ch, dp(24f)) + dp(6f) + max(av, lay)
        val mcx = m.mc
        val mediaProg = mcx != null && (mcx.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L) > 0L
        var progY = -1f
        if (m.progress >= 0f || mediaProg) {
            progY = y + dp(12f)
            y = progY + dp(4f) + if (mediaProg) dp(16f) else 0f
        }
        var ctrlTop = -1f
        if (hasControls(m)) {
            ctrlTop = y + dp(12f)
            y = ctrlTop + dp(38f)
        }
        return Geom(title, body, avatar, textX, progY, ctrlTop, y + dp(16f), mediaProg)
    }

    private fun expSize(): Pair<Float, Float> {
        val b = banner
        val ch = compSize().second
        val ew = expW()
        return Pair(ew, if (b == null) max(ch, dp(24f)) + dp(64f) else geomFor(b, ew, ch).total)
    }

    private fun readCutout() {
        val r = rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top <= 2 }
        if (r != null) { holeCy = r.exactCenterY(); holeH = r.height().toFloat() }
        else { holeCy = dp(16f); holeH = dp(22f) }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); readCutout() }
    override fun onSizeChanged(nw: Int, nh: Int, ow: Int, oh: Int) { super.onSizeChanged(nw, nh, ow, oh); readCutout() }
    override fun onDetachedFromWindow() {
        removeCallbacks(loop); looping = false
        sprW.cancel(); sprH.cancel(); sprP.cancel(); sprD.cancel()
        alphaAnim?.cancel(); bubbleAnim?.cancel(); sideAnim?.cancel(); glowAnim?.cancel()
        super.onDetachedFromWindow()
    }

    // ---------- state ----------
    private fun showWanted() = (expanded && banner != null) || live != null || sideBanner != null

    fun updateLive(a: Item?, b: Item?) {
        live = a
        if (b != null) bubbleItem = b
        bubbleTo(if (a != null && b != null) 1f else 0f)
        if (!expanded) apply() else invalidate()
    }

    fun showSideBanner(item: Item) {
        sideBanner = item
        sideBannerStartAt = SystemClock.uptimeMillis()
        sideTo(1f)
        apply()
    }

    fun clearSideBanner() {
        sideBanner = null
        sideBannerStartAt = 0L
        lastSideRect = null
        sideTo(0f)
        apply()
    }

    fun expand(item: Item) {
        banner = item
        expanded = true
        bannerAt = SystemClock.uptimeMillis()
        apply()
    }

    fun collapse() {
        expanded = false
        apply()
    }

    fun swapBanner(i: Item) {
        if (banner?.key == i.key) { banner = i; if (expanded) apply() else invalidate() }
        if (sideBanner?.key == i.key) { sideBanner = i; invalidate() }
    }

    fun reconfigure() { gVal = null; if (visibility == VISIBLE) apply(); invalidate() }

    fun setBackdrop(b: Bitmap?) {
        val old = backdrop
        backdrop = b; backAt = SystemClock.uptimeMillis(); stale = false
        if (old != null && old !== b) old.recycle()
    }

    fun markStale() { if (visibility == VISIBLE) stale = true }

    private fun apply() {
        val c0 = compSize()
        if (showWanted()) {
            if (visibility != VISIBLE) {
                w = if (live != null || expanded) c0.first * 0.5f else c0.first
                h = c0.second
                wH.value = w; hH.value = h
                visibility = VISIBLE
                cb?.onShown(true)
                if (!looping) { looping = true; postOnAnimation(loop) }
            }
            fadeTo(1f)
            val tgt = if (expanded && banner != null) expSize() else c0
            sprW.animateToFinalPosition(tgt.first)
            sprH.animateToFinalPosition(tgt.second)
            emitRect()
        } else {
            if (visibility != VISIBLE) return
            fadeTo(0f)
            sprW.animateToFinalPosition(c0.first * 0.5f)
            sprH.animateToFinalPosition(c0.second)
        }
    }

    private fun fadeTo(a: Float) {
        if (alphaTarget == a) return
        alphaTarget = a
        alphaAnim?.cancel()
        alphaAnim = ValueAnimator.ofFloat(alphaPill, a).apply {
            duration = if (a > alphaPill) 160L else 240L
            addUpdateListener { alphaPill = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(an: Animator) { cancelled = true }
                override fun onAnimationEnd(an: Animator) {
                    if (cancelled || alphaTarget != 0f || showWanted()) return
                    sprW.cancel(); sprH.cancel()
                    visibility = INVISIBLE
                    banner = null
                    lastSideRect = null
                    cb?.onRect(null)
                    cb?.onShown(false)
                }
            })
            start()
        }
    }

    private fun bubbleTo(t: Float) {
        bubbleAnim?.cancel()
        bubbleAnim = ValueAnimator.ofFloat(bubbleScale, t).apply {
            duration = 360L
            interpolator = OvershootInterpolator(1.4f)
            addUpdateListener { bubbleScale = max(0f, it.animatedValue as Float); emitRect(); invalidate() }
            start()
        }
    }

    private fun sideTo(t: Float) {
        sideAnim?.cancel()
        sideAnim = ValueAnimator.ofFloat(sideScale, t).apply {
            duration = if (t > sideScale) 280L else 200L
            interpolator = if (t > sideScale) OvershootInterpolator(1.25f) else OvershootInterpolator(0.8f)
            addUpdateListener { sideScale = max(0f, it.animatedValue as Float); emitRect(); invalidate() }
            start()
        }
    }

    private fun glowTo(t: Float) {
        glowAnim?.cancel()
        glowAnim = ValueAnimator.ofFloat(touchGlow, t).apply {
            duration = if (t > touchGlow) 120L else 320L
            addUpdateListener { touchGlow = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun emitRect() {
        if (visibility != VISIBLE) return
        // When expanded, allow full width so tapping outside anywhere on screen can collapse it cleanly
        if (expanded) {
            cb?.onRect(RectF(0f, 0f, width.toFloat(), height.toFloat()))
            return
        }
        val t = topY()
        val cx = cxPos()
        var left = cx - w / 2f
        var right = cx + w / 2f
        if (bubbleScale > 0.05f && bubbleItem != null) {
            right += dp(6f) + compSize().second * min(1f, bubbleScale)
        }
        lastSideRect?.let { sr ->
            left = min(left, sr.left)
            right = max(right, sr.right)
        }
        cb?.onRect(RectF(left, t, right, t + h))
    }

    // ---------- helpers ----------
    private fun stage(delay: Long, dur: Long = 340L): Float =
        ((SystemClock.uptimeMillis() - bannerAt - delay).toFloat() / dur).coerceIn(0f, 1f)
    private fun ease(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)

    private fun accent(i: Item) = if (Color.luminance(i.color) < 0.2f) Color.WHITE else i.color
    private fun playing(m: Item) = m.mc?.playbackState?.state?.let { it == PlaybackState.STATE_PLAYING } ?: m.playing

    private fun timerText(m: Item): String {
        if (!m.chrono) return m.text.take(9)
        val now = System.currentTimeMillis()
        val ms = if (m.countDown) max(0L, m.whenMs - now) else max(0L, now - m.whenMs)
        return fmt(ms, true)
    }

    private fun fmt(ms: Long, hours: Boolean): String {
        val t = ms / 1000
        val hh = t / 3600; val mm = (t % 3600) / 60; val ss = t % 60
        return if (hours && hh > 0) String.format("%d:%02d:%02d", hh, mm, ss) else String.format("%d:%02d", t / 60, ss)
    }

    private fun mediaPos(m: Item): Pair<Long, Long>? {
        val mc = m.mc ?: return null
        val dur = mc.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val st = mc.playbackState ?: return null
        if (dur <= 0L) return null
        var pos = st.position
        if (st.state == PlaybackState.STATE_PLAYING) pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
        return Pair(pos.coerceIn(0L, dur), dur)
    }

    // Bolder application icon renderer with subtle framing & contrast boost
    private fun drawBoldIcon(c: Canvas, bmp: Bitmap?, cx: Float, cy: Float, radius: Float, fallback: Int, circular: Boolean = true) {
        p.style = Paint.Style.FILL
        if (bmp == null) {
            p.color = fallback
            if (circular) c.drawCircle(cx, cy, radius, p)
            else c.drawRoundRect(RectF(cx - radius, cy - radius, cx + radius, cy + radius), radius * 0.35f, radius * 0.35f, p)
            return
        }
        val sc = (2f * radius) / min(bmp.width, bmp.height).toFloat()
        val m = Matrix()
        m.setScale(sc, sc)
        m.postTranslate(cx - bmp.width * sc / 2f, cy - bmp.height * sc / 2f)
        val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        sh.setLocalMatrix(m)
        iconPaint.shader = sh
        if (circular) {
            c.drawCircle(cx, cy, radius, iconPaint)
            // Subtle crisp ring so app icons pop boldly against dark/glass backgrounds
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1.2f)
            p.color = Color.argb(95, 255, 255, 255)
            c.drawCircle(cx, cy, radius - dp(0.6f), p)
            p.style = Paint.Style.FILL
        } else {
            val rr = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            c.drawRoundRect(rr, radius * 0.36f, radius * 0.36f, iconPaint)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1.2f)
            p.color = Color.argb(95, 255, 255, 255)
            c.drawRoundRect(rr, radius * 0.36f, radius * 0.36f, p)
            p.style = Paint.Style.FILL
        }
        iconPaint.shader = null
    }

    private fun circle(c: Canvas, bmp: Bitmap?, cx: Float, cy: Float, r: Float, fallback: Int) {
        drawBoldIcon(c, bmp, cx, cy, r, fallback, circular = true)
    }

    private fun roundImg(c: Canvas, bmp: Bitmap, r: RectF, rad: Float) {
        val sc = max(r.width() / bmp.width, r.height() / bmp.height)
        val m = Matrix()
        m.setScale(sc, sc)
        m.postTranslate(r.centerX() - bmp.width * sc / 2f, r.centerY() - bmp.height * sc / 2f)
        val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        sh.setLocalMatrix(m)
        p.style = Paint.Style.FILL
        p.shader = sh
        c.drawRoundRect(r, rad, rad, p)
        p.shader = null
    }

    private fun eq(c: Canvas, right: Float, cy: Float, on: Boolean, col: Int) {
        p.style = Paint.Style.FILL
        p.color = col
        val bw = dp(2.8f); val g = dp(2.2f)
        for (i in 0..3) {
            val hh = if (on) dp(4.5f) + dp(11.5f) * abs(sin(2f * Math.PI.toFloat() * phase * (i + 1) + i)) else dp(4.5f)
            val x = right - (4 - i) * (bw + g) + g
            c.drawRoundRect(x, cy - hh / 2f, x + bw, cy + hh / 2f, bw / 2f, bw / 2f, p)
        }
    }

    private fun ring(c: Canvas, cx: Float, cy: Float, r: Float, prog: Float, col: Int) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(2.5f)
        p.strokeCap = Paint.Cap.ROUND
        val rc = RectF(cx - r, cy - r, cx + r, cy + r)
        p.color = Color.argb(75, 255, 255, 255)
        c.drawOval(rc, p)
        p.color = col
        if (prog >= 0f) c.drawArc(rc, -90f, 360f * prog, false, p) else c.drawArc(rc, phase * 360f, 100f, false, p)
        p.strokeCap = Paint.Cap.BUTT
        p.style = Paint.Style.FILL
    }

    // ---------- drawing ----------
    private fun drawSolidCompact(c: Canvas, rect: RectF, r: Float) {
        p.style = Paint.Style.FILL
        p.color = Color.BLACK
        c.drawRoundRect(rect, r, r, p)
        // Subtle crisp dark edge without any pulsing animation
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(0.9f)
        p.color = Color.argb(45, 255, 255, 255)
        c.drawRoundRect(rect, r, r, p)
        p.style = Paint.Style.FILL
    }

    private fun drawGlass(c: Canvas, rect: RectF, r: Float, touch: Float = 0f, isExpandedGlass: Boolean = false) {
        p.style = Paint.Style.FILL
        for (i in 1..3) {
            p.color = Color.argb(14, 0, 0, 0)
            val g = dp(i * 3f)
            c.drawRoundRect(RectF(rect).apply { inset(-g, -g) }, r + g, r + g, p)
        }
        c.save()
        c.clipPath(Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) })
        val bd = backdrop
        if (bd != null && !stale && SystemClock.uptimeMillis() - backAt < 20000L) {
            c.drawBitmap(bd, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), bp)
        }
        // Glass opacity slider supports values beyond 90 (up to 100, and scaled for deep dark-glass opacity)
        val rawGlass = sp.getInt("glass", 55).coerceIn(0, 100)
        val effectivePct = if (isExpandedGlass) {
            if (rawGlass > 90) min(100f, rawGlass + (rawGlass - 90) * 1.2f) else rawGlass.toFloat()
        } else {
            rawGlass.toFloat()
        }
        p.color = Color.argb(((255f * effectivePct) / 100f).toInt().coerceIn(0, 255), 10, 10, 14)
        c.drawRect(rect, p)
        p.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            intArrayOf(Color.argb(65, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(50, 0, 0, 0)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRect(rect, p)
        p.shader = RadialGradient(
            rect.left + rect.width() * 0.28f, rect.top + rect.height() * 0.12f,
            max(1f, rect.width() * 0.45f), Color.argb(72, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
        )
        c.drawRect(rect, p)
        if (touch > 0.01f) {
            p.shader = RadialGradient(
                touchX, touchY, dp(120f), Color.argb((80 * touch).toInt(), 255, 255, 255),
                Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
            )
            c.drawRect(rect, p)
        }
        p.shader = null
        c.restore()

        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(1.1f)
        p.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(Color.argb(175, 255, 255, 255), Color.argb(24, 255, 255, 255), Color.argb(95, 255, 255, 255)),
            null, Shader.TileMode.CLAMP
        )
        c.drawRoundRect(rect, r, r, p)
        p.shader = null
        p.style = Paint.Style.FILL
    }

    override fun onDraw(c: Canvas) {
        hits.clear()
        lastSideRect = null
        if (alphaPill <= 0.01f || w <= 0f) return
        val cx = cxPos()
        val ch = compSize().second
        val top = topY()
        val rect = RectF(cx - w / 2f, top, cx + w / 2f, top + h)
        lastIslandRect.set(rect)
        val r = min(h / 2f, dp(34f))
        val expH = expSize().second
        val t = ((h - ch) / max(1f, expH - ch)).coerceIn(0f, 1f)
        val lv = live
        val bn = banner
        val sb = sideBanner

        c.save()
        c.translate(0f, dragY)
        val sc = 1f - 0.04f * press
        c.scale(sc, sc, cx, top + h / 2f)
        val outer = c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * alphaPill).toInt())

        // Opaque black when not expanded; glassmorphism when expanded
        if (t < 0.99f && !expanded) {
            drawSolidCompact(c, rect, r)
        }
        if (t > 0.02f || expanded) {
            val glassAlpha = if (expanded) max(t, 0.85f) else t
            val sGlass = c.saveLayerAlpha(rect.left - dp(12f), rect.top - dp(12f), rect.right + dp(12f), rect.bottom + dp(12f), (glassAlpha * 255f).toInt().coerceIn(0, 255))
            drawGlass(c, rect, r, touchGlow, isExpandedGlass = true)
            c.restoreToCount(sGlass)
        }

        if (lv != null && t < 0.99f) {
            val s = c.saveLayerAlpha(rect, ((1f - t) * 255).toInt())
            drawCompact(c, rect, lv, ch)
            c.restoreToCount(s)
        }
        if (bn != null && t > 0.05f) {
            val s = c.saveLayerAlpha(rect, (t * t * 255).toInt())
            drawExpanded(c, rect, bn, ch, t > 0.7f)
            c.restoreToCount(s)
        }

        // Second live activity = compact bubble next to the pill
        val bi = bubbleItem
        if (bi != null && bubbleScale > 0.01f && t < 0.9f) {
            val bd = max(dp(20f), ch * bubbleScale)
            val bx = rect.right + dp(6f) + bd / 2f
            val br = RectF(bx - bd / 2f, top + (ch - bd) / 2f, bx + bd / 2f, top + (ch + bd) / 2f)
            val s = c.saveLayerAlpha(br.left - dp(14f), br.top - dp(14f), br.right + dp(14f), br.bottom + dp(14f), ((1f - t) * 255).toInt())
            drawSolidCompact(c, br, bd / 2f)
            circle(c, bi.icon ?: bi.art, br.centerX(), br.centerY(), bd * 0.36f, accent(bi))
            if (bi.kind == Kind.PROGRESS || bi.kind == Kind.NAV || bi.kind == Kind.RIDE) {
                ring(c, br.centerX(), br.centerY(), bd * 0.44f, bi.progress, accent(bi))
            }
            c.restoreToCount(s)
            if (bubbleScale > 0.6f) hits.add(Hit(20, br) { cb?.onOpen(bi) })
        }

        // Incoming notification shown beside the island when there's a live activity (auto-hides after 5s)
        if (sb != null && sideScale > 0.01f && !expanded) {
            val sbH = max(dp(24f), ch)
            val sbW = min(dp(146f), max(dp(84f), (width - rect.right - dp(24f)) * min(1f, sideScale)))
            val baseRight = if (bi != null && bubbleScale > 0.05f) {
                rect.right + dp(6f) + max(dp(20f), ch * bubbleScale) + dp(6f) + sbW
            } else {
                rect.right + dp(6f) + sbW
            }
            val safeRight = min(width.toFloat() - dp(4f), baseRight)
            val left = safeRight - sbW
            val sRect = RectF(left, top + (ch - sbH) / 2f, safeRight, top + (ch + sbH) / 2f)
            lastSideRect = sRect

            val s = c.saveLayerAlpha(sRect.left - dp(8f), sRect.top - dp(8f), sRect.right + dp(8f), sRect.bottom + dp(8f), (min(1f, sideScale) * 255f).toInt())
            drawSolidCompact(c, sRect, sbH / 2f)

            val icR = min(dp(10f), sbH * 0.34f)
            val icCx = sRect.left + dp(8f) + icR
            circle(c, sb.icon ?: sb.art, icCx, sRect.centerY(), icR, accent(sb))

            val txtLeft = icCx + icR + dp(5f)
            val txtRight = sRect.right - dp(8f)
            if (txtRight > txtLeft + dp(16f)) {
                tp.textAlign = Paint.Align.LEFT
                tp.typeface = Typeface.create(Typeface.DEFAULT, 600, false)
                tp.textSize = dp(11f)
                tp.color = Color.WHITE
                val fm = tp.fontMetrics
                val label = if (sb.title.isNotEmpty()) sb.title else sb.label
                c.drawText(
                    TextUtils.ellipsize(label, tp, txtRight - txtLeft, TextUtils.TruncateAt.END).toString(),
                    txtLeft,
                    sRect.centerY() - (fm.ascent + fm.descent) / 2f,
                    tp
                )
            }
            c.restoreToCount(s)
            if (sideScale > 0.5f) {
                hits.add(Hit(30, sRect) {
                    clearSideBanner()
                    cb?.onSideBannerTap(sb)
                })
            }
        }

        c.restoreToCount(outer)
        c.restore()
    }

    private fun drawCompact(c: Canvas, rect: RectF, m: Item, ch: Float) {
        val cy = rect.top + ch / 2f
        val ic = min(dp(12.5f), max(dp(5f), ch * 0.38f))
        circle(c, m.icon ?: m.art, rect.left + dp(9f) + ic, cy, ic, accent(m))
        val rx = rect.right - dp(9f)
        when (m.kind) {
            Kind.TIMER, Kind.CALL -> {
                tp.typeface = Typeface.create(Typeface.DEFAULT, 700, false)
                tp.textSize = min(dp(12f), max(dp(9f), ch * 0.42f))
                tp.color = if (m.kind == Kind.CALL) 0xFF30D158.toInt() else 0xFFFF9F0A.toInt()
                tp.textAlign = Paint.Align.RIGHT
                val fm = tp.fontMetrics
                c.drawText(timerText(m), rx, cy - (fm.ascent + fm.descent) / 2f, tp)
            }
            Kind.MEDIA -> eq(c, rx, cy, playing(m), Color.WHITE)
            else -> ring(c, rx - min(dp(8f), max(dp(4f), ch * 0.28f)), cy, min(dp(8f), max(dp(4f), ch * 0.28f)), m.progress, accent(m))
        }
    }

    private fun drawExpanded(c: Canvas, rect: RectF, m: Item, ch: Float, active: Boolean) {
        val g = geomFor(m, expW(), ch)
        val padX = dp(18f)
        val cxp = rect.centerX()

        // Header row: bolder app icon + name on the left, "now" / equalizer on the right
        val sH = ease(stage(0L, 240L))
        if (sH > 0.01f && m.kind != Kind.SYS) {
            val hcy = rect.top + max(ch, dp(22f)) / 2f
            val ir = dp(10.5f)
            val lx = rect.left + padX
            val sv = c.saveLayerAlpha(rect, (255 * sH).toInt())
            circle(c, m.icon, lx + ir, hcy, ir, accent(m))
            val labX = lx + ir * 2f + dp(7f)
            val avail = cxp - dp(28f) - labX
            tp.textAlign = Paint.Align.LEFT
            tp.typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            tp.textSize = dp(11.5f)
            val fm = tp.fontMetrics
            if (avail > dp(24f)) {
                tp.color = Color.argb(215, 255, 255, 255)
                c.drawText(TextUtils.ellipsize(m.label, tp, avail, TextUtils.TruncateAt.END).toString(), labX, hcy - (fm.ascent + fm.descent) / 2f, tp)
            }
            if (m.kind == Kind.MEDIA) eq(c, rect.right - padX, hcy, playing(m), Color.WHITE)
            else if (m.kind == Kind.MSG) {
                tp.textAlign = Paint.Align.RIGHT
                tp.color = Color.argb(155, 255, 255, 255)
                c.drawText("now", rect.right - padX, hcy - (fm.ascent + fm.descent) / 2f, tp)
                tp.textAlign = Paint.Align.LEFT
            }
            c.restoreToCount(sv)
        }

        val ctop = rect.top + max(ch, dp(22f)) + dp(6f)
        if (g.avatar) {
            val av = dp(48f)
            val sA = stage(40L, 420L)
            val sc = 0.45f + 0.55f * pop.getInterpolation(sA)
            val ac = rect.left + padX + av / 2f
            val acy = ctop + av / 2f
            val sv = c.saveLayerAlpha(rect, (255 * ease(min(1f, sA * 2f))).toInt())
            c.save(); c.scale(sc, sc, ac, acy)
            val art = m.art ?: m.icon
            if (m.kind == Kind.MEDIA && art != null) roundImg(c, art, RectF(ac - av / 2f, acy - av / 2f, ac + av / 2f, acy + av / 2f), dp(12f))
            else circle(c, art, ac, acy, av / 2f, accent(m))
            c.restore()
            c.restoreToCount(sv)
        }
        val tx = rect.left + g.textX
        val sT = ease(stage(90L))
        c.save()
        c.translate(tx, ctop + (1f - sT) * dp(9f))
        titleP.alpha = (255 * sT).toInt()
        g.title.draw(c)
        c.restore()
        val body = g.body
        if (body != null) {
            val sB = ease(stage(150L))
            c.save()
            c.translate(tx, ctop + g.title.height + dp(3f) + (1f - sB) * dp(9f))
            bodyP.alpha = (220 * sB).toInt()
            body.draw(c)
            c.restore()
        }
        if (m.kind == Kind.TIMER || m.kind == Kind.CALL) {
            val sT2 = ease(stage(110L))
            tp.typeface = Typeface.create(Typeface.DEFAULT, 700, false)
            tp.textSize = dp(26f)
            tp.textAlign = Paint.Align.RIGHT
            val col = if (m.kind == Kind.CALL) 0xFF30D158.toInt() else 0xFFFF9F0A.toInt()
            tp.color = Color.argb((255 * sT2).toInt(), Color.red(col), Color.green(col), Color.blue(col))
            c.drawText(timerText(m), rect.right - padX, ctop + dp(24f) + (1f - sT2) * dp(8f), tp)
            tp.textAlign = Paint.Align.LEFT
        }

        // Progress / playback bar
        if (g.progY >= 0f) {
            val sP = ease(stage(170L))
            val y = rect.top + g.progY
            val l = rect.left + padX
            val rr = rect.right - padX
            val mp = if (g.mediaProg) mediaPos(m) else null
            val prog = if (mp != null) mp.first.toFloat() / mp.second else m.progress.coerceIn(0f, 1f)
            val sv = c.saveLayerAlpha(l - dp(4f), y - dp(8f), rr + dp(4f), y + dp(24f), (255 * sP).toInt())
            p.style = Paint.Style.FILL
            p.color = Color.argb(65, 255, 255, 255)
            c.drawRoundRect(l, y, rr, y + dp(4.5f), dp(2.25f), dp(2.25f), p)
            p.color = accent(m)
            c.drawRoundRect(l, y, l + (rr - l) * prog, y + dp(4.5f), dp(2.25f), dp(2.25f), p)
            if (mp != null) {
                p.color = Color.WHITE
                c.drawCircle(l + (rr - l) * prog, y + dp(2.25f), dp(5f), p)
                tp.typeface = Typeface.create(Typeface.DEFAULT, 400, false)
                tp.textSize = dp(10.5f)
                tp.color = Color.argb(165, 255, 255, 255)
                tp.textAlign = Paint.Align.LEFT
                c.drawText(fmt(mp.first, false), l, y + dp(16f), tp)
                tp.textAlign = Paint.Align.RIGHT
                c.drawText("-" + fmt(mp.second - mp.first, false), rr, y + dp(16f), tp)
                tp.textAlign = Paint.Align.LEFT
            }
            c.restoreToCount(sv)
        }
        if (g.ctrlTop >= 0f) drawControls(c, rect, m, g, active)
    }

    // Rounder, more premium music & action controls
    private fun drawControls(c: Canvas, rect: RectF, m: Item, g: Geom, active: Boolean) {
        val padX = dp(18f)
        val sC = ease(stage(210L))
        val rowTop = rect.top + g.ctrlTop + (1f - sC) * dp(10f)
        val rowH = dp(38f)
        val rowBot = rowTop + rowH
        val cy = (rowTop + rowBot) / 2f
        val sv = c.saveLayerAlpha(rect, (255 * sC).toInt())
        p.style = Paint.Style.FILL
        val mc = m.mc
        if (mc != null) {
            val cx = rect.centerX()
            val gap = dp(70f)
            val isPlay = playing(m)
            for (k in 0..2) {
                val x = cx + (k - 1) * gap
                val id = k + 1
                val pr = pressedId == id
                val isCenter = k == 1
                val btnR = if (isCenter) dp(19f) else dp(16.5f)
                val touchR = if (isCenter) dp(24f) else dp(22f)

                // Soft circular pill backing
                p.color = when {
                    isCenter && pr -> Color.argb(255, 255, 255, 255)
                    isCenter -> Color.argb(235, 255, 255, 255)
                    pr -> Color.argb(95, 255, 255, 255)
                    else -> Color.argb(46, 255, 255, 255)
                }
                c.save()
                val sc = if (pr) 0.90f else 1f
                c.scale(sc, sc, x, cy)
                c.drawCircle(x, cy, btnR, p)

                // Subtle rim on side transport buttons
                if (!isCenter) {
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = dp(1f)
                    p.color = Color.argb(65, 255, 255, 255)
                    c.drawCircle(x, cy, btnR, p)
                    p.style = Paint.Style.FILL
                }

                val iconCol = if (isCenter) Color.BLACK else Color.WHITE
                p.color = iconCol
                p.strokeCap = Paint.Cap.ROUND
                p.strokeJoin = Paint.Join.ROUND

                when (k) {
                    0 -> {
                        // Rounded previous track
                        val barX = x - dp(5.5f)
                        p.strokeWidth = dp(2.4f)
                        c.drawLine(barX, cy - dp(5.5f), barX, cy + dp(5.5f), p)
                        c.drawPath(Path().apply {
                            moveTo(x + dp(5.5f), cy - dp(5.5f))
                            lineTo(x - dp(1.5f), cy)
                            lineTo(x + dp(5.5f), cy + dp(5.5f))
                            close()
                        }, p)
                    }
                    1 -> if (isPlay) {
                        // Rounded pause bars
                        c.drawRoundRect(x - dp(5.5f), cy - dp(6.5f), x - dp(1.5f), cy + dp(6.5f), dp(2f), dp(2f), p)
                        c.drawRoundRect(x + dp(1.5f), cy - dp(6.5f), x + dp(5.5f), cy + dp(6.5f), dp(2f), dp(2f), p)
                    } else {
                        // Rounded play triangle
                        c.drawPath(Path().apply {
                            moveTo(x - dp(4f), cy - dp(7f))
                            lineTo(x + dp(6.5f), cy)
                            lineTo(x - dp(4f), cy + dp(7f))
                            close()
                        }, p)
                    }
                    else -> {
                        // Rounded next track
                        val barX = x + dp(5.5f)
                        p.strokeWidth = dp(2.4f)
                        c.drawLine(barX, cy - dp(5.5f), barX, cy + dp(5.5f), p)
                        c.drawPath(Path().apply {
                            moveTo(x - dp(5.5f), cy - dp(5.5f))
                            lineTo(x + dp(1.5f), cy)
                            lineTo(x - dp(5.5f), cy + dp(5.5f))
                            close()
                        }, p)
                    }
                }
                p.strokeCap = Paint.Cap.BUTT
                p.strokeJoin = Paint.Join.MITER
                c.restore()
                if (active) hits.add(Hit(id, RectF(x - touchR, rowTop, x + touchR, rowBot)) { cb?.onMedia(m, k) })
            }
        } else if (m.reply != null) {
            val pill = RectF(rect.left + padX, rowTop, rect.right - padX, rowBot)
            val pr = pressedId == 4
            p.color = Color.argb(if (pr) 95 else 48, 255, 255, 255)
            c.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, p)
            tp.typeface = Typeface.create(Typeface.DEFAULT, 400, false)
            tp.textSize = dp(13.5f); tp.textAlign = Paint.Align.LEFT
            tp.color = Color.argb(180, 255, 255, 255)
            val fm = tp.fontMetrics
            c.drawText("Reply\u2026", pill.left + dp(16f), pill.centerY() - (fm.ascent + fm.descent) / 2f, tp)
            val ax = pill.right - dp(19f)
            p.color = Color.argb(80, 255, 255, 255)
            c.drawCircle(ax, pill.centerY(), dp(12f), p)
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(1.8f); p.strokeCap = Paint.Cap.ROUND; p.color = Color.WHITE
            c.drawLine(ax, pill.centerY() + dp(4.5f), ax, pill.centerY() - dp(4.5f), p)
            c.drawLine(ax - dp(3.5f), pill.centerY() - dp(1f), ax, pill.centerY() - dp(4.5f), p)
            c.drawLine(ax + dp(3.5f), pill.centerY() - dp(1f), ax, pill.centerY() - dp(4.5f), p)
            p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
            if (active) hits.add(Hit(4, pill) { cb?.onReply(m) })
        } else if (m.acts.isNotEmpty()) {
            val n = min(2, m.acts.size)
            val gp = dp(8f)
            val bw = (rect.width() - padX * 2 - gp * (n - 1)) / n
            for (i in 0 until n) {
                val l = rect.left + padX + i * (bw + gp)
                val pill = RectF(l, rowTop, l + bw, rowBot)
                val title = m.acts[i].title
                val danger = Regex("end|hang|decline|reject|cancel|stop", RegexOption.IGNORE_CASE).containsMatchIn(title)
                val pr = pressedId == 10 + i
                p.color = if (danger) Color.argb(if (pr) 255 else 210, 255, 69, 58) else Color.argb(if (pr) 95 else 48, 255, 255, 255)
                c.save()
                if (pr) c.scale(0.96f, 0.96f, pill.centerX(), pill.centerY())
                c.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, p)
                tp.typeface = Typeface.create(Typeface.DEFAULT, 600, false)
                tp.textSize = dp(13.5f); tp.textAlign = Paint.Align.CENTER
                tp.color = Color.WHITE
                val fm = tp.fontMetrics
                c.drawText(
                    TextUtils.ellipsize(title, tp, bw - dp(12f), TextUtils.TruncateAt.END).toString(),
                    pill.centerX(), pill.centerY() - (fm.ascent + fm.descent) / 2f, tp
                )
                tp.textAlign = Paint.Align.LEFT
                c.restore()
                if (active) hits.add(Hit(10 + i, pill) { cb?.onAct(m, i) })
            }
        }
        c.restoreToCount(sv)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (visibility != VISIBLE) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchX = e.x; touchY = e.y; dragging = false; dragTotal = 0f
                val hit = hits.lastOrNull { it.r.contains(e.x, e.y) }
                if (hit != null) {
                    pressedId = hit.id
                    glowTo(1f)
                } else if (expanded && !lastIslandRect.contains(e.x, e.y)) {
                    pressedId = 0
                } else {
                    pressedId = 0
                    sprP.animateToFinalPosition(1f)
                    glowTo(1f)
                }
                sprD.cancel()
                tick(HapticFeedbackConstants.CLOCK_TICK)
                cb?.onTouch(true)
            }
            MotionEvent.ACTION_MOVE -> {
                touchX = e.x; touchY = e.y
                if (!expanded || lastIslandRect.contains(e.x, e.y)) invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressedId = 0
                sprP.animateToFinalPosition(0f)
                glowTo(0f)
                if (dragging) {
                    if (dragTotal < -dp(34f)) cb?.onDismiss()
                    sprD.animateToFinalPosition(0f)
                }
                dragging = false
                cb?.onTouch(false)
            }
        }
        return gd.onTouchEvent(e)
    }
}
