package com.custom.statusbar

import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.*
import android.os.SystemClock
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

data class StatusState(
    val time: String = "",
    val level: Int = 100,
    val charging: Boolean = false,
    val powerSave: Boolean = false,
    val wifi: Boolean = false,
    val net: String = "",
    val sims: List<Int> = listOf(0),
    val dnd: Boolean = false,
    val ringer: Int = 2
)

class StatusBarView(ctx: Context, private val sp: SharedPreferences) : View(ctx) {
    private var phase = 0f
    private var plugAt = 0L
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedFraction; invalidate() }
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val green = 0xFF30D158.toInt()
    private val yellow = 0xFFFFD60A.toInt()
    private val red = 0xFFFF453A.toInt()

    var barHeightPx = 0f
    var iconColor = Color.WHITE
        set(v) { field = v; invalidate() }
    var state = StatusState()
        set(v) {
            if (v.charging && !field.charging) plugAt = SystemClock.uptimeMillis()
            field = v
            if (v.charging) { if (!anim.isStarted) anim.start() } else { anim.cancel(); phase = 0f }
            invalidate()
        }

    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    private fun a(c: Int, al: Int) = (c and 0x00FFFFFF) or (al.coerceIn(0, 255) shl 24)

    var islandRect: RectF? = null
        set(v) { field = v; invalidate() }
    private val rects = Array(5) { RectF() }
    private val known = BooleanArray(5)

    private fun alphaFor(i: Int, d: Float): Int {
        val ir = islandRect ?: return 255
        if (!known[i]) return 255
        val r = rects[i]
        val ov = minOf(r.right, ir.right + 6 * d) - maxOf(r.left, ir.left - 6 * d)
        if (ov <= 0f) return 255
        return (255f * (1f - ov / (14 * d))).coerceIn(0f, 255f).toInt()
    }

    private inline fun layer(i: Int, d: Float, c: Canvas, block: () -> Unit) {
        val al = alphaFor(i, d)
        val sc = if (al < 255) c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), al) else -1
        if (al < 255) {
            val ir = islandRect
            val dir = if (ir != null && rects[i].centerX() < ir.centerX()) -1f else 1f
            c.translate(dir * (255 - al) / 255f * 18f * d, 0f)
        }
        block()
        if (sc != -1) c.restoreToCount(sc)
    }

    private fun mark(i: Int, l: Float, r: Float, cy: Float, s: Float) {
        rects[i].set(l, cy - s, r, cy + s); known[i] = true
    }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val s = sp.getInt("size", 16) * d
        val gap = sp.getInt("gap", 7) * d
        val pad = sp.getInt("pad", 22) * d
        val cy = barHeightPx / 2f + sp.getInt("off", 0) * d
        val st = state
        // clock
        tp.style = Paint.Style.FILL
        tp.textAlign = Paint.Align.LEFT
        tp.textSize = s * 1.05f
        tp.typeface = Typeface.create(Typeface.DEFAULT, sp.getInt("weight", 600), false)
        var fm = tp.fontMetrics
        val cw = if (st.time.isEmpty()) 0f else tp.measureText(st.time)
        layer(0, d, c) {
            tp.color = iconColor
            c.drawText(st.time, pad, cy - (fm.ascent + fm.descent) / 2f, tp)
        }
        mark(0, pad, pad + cw, cy, s)
        // sound / mode icon, right after the clock
        val mx = pad + if (cw > 0f) cw + gap else 0f
        var mw = 0f
        layer(1, d, c) { mw = modeIcon(c, mx + s * 0.9f, cy, s) }
        if (mw > 0f) mark(1, mx, mx + mw, cy, s) else known[1] = false
        // right side, drawn right to left
        var x = width - pad
        var bwid = 0f
        layer(2, d, c) { bwid = battery(c, x, cy, s, d) }
        mark(2, x - bwid, x, cy, s)
        x -= bwid + gap
        if (st.wifi) {
            var ww = 0f
            layer(3, d, c) { ww = wifi(c, x, cy, s) }
            mark(3, x - ww, x, cy, s)
            x -= ww + gap
        } else if (st.net.isNotEmpty()) {
            tp.textSize = s * 0.8f
            tp.typeface = Typeface.create(Typeface.DEFAULT, 700, false)
            fm = tp.fontMetrics
            val w = tp.measureText(st.net)
            layer(3, d, c) {
                tp.color = iconColor
                c.drawText(st.net, x - w, cy - (fm.ascent + fm.descent) / 2f, tp)
            }
            mark(3, x - w, x, cy, s)
            x -= w + gap
        } else known[3] = false
        val sw = s * 0.2f * 4 + s * 0.12f * 3
        layer(4, d, c) { signal(c, x, cy, s) }
        mark(4, x - sw, x, cy, s)
    }

    private fun signal(c: Canvas, right: Float, cy: Float, s: Float) {
        val sims = state.sims.ifEmpty { listOf(0) }
        val bw = s * 0.2f
        val g = s * 0.12f
        val left = right - (bw * 4 + g * 3)
        p.style = Paint.Style.FILL
        if (sims.size < 2) {
            val bottom = cy + s * 0.45f
            for (i in 0..3) {
                val h = s * (0.3f + 0.2f * i)
                val x = left + i * (bw + g)
                p.color = if (i < sims[0]) iconColor else a(iconColor, 77)
                c.drawRoundRect(x, bottom - h, x + bw, bottom, bw / 2, bw / 2, p)
            }
        } else {
            // top row = SIM used for data (bars), bottom row = other SIM (dots)
            val top = cy - s * 0.51f
            val bottom = top + s * 0.72f
            for (i in 0..3) {
                val h = s * 0.8f * (0.3f + 0.2f * i)
                val x = left + i * (bw + g)
                p.color = if (i < sims[0]) iconColor else a(iconColor, 77)
                c.drawRoundRect(x, bottom - h, x + bw, bottom, bw / 2, bw / 2, p)
            }
            for (i in 0..3) {
                val x = left + i * (bw + g)
                p.color = if (i < sims[1]) iconColor else a(iconColor, 77)
                c.drawCircle(x + bw / 2, bottom + s * 0.2f, bw / 2, p)
            }
        }
    }

    private fun wifi(c: Canvas, right: Float, cy: Float, s: Float): Float {
        val w = s * 1.3f
        val ox = right - w / 2
        val oy = cy + s * 0.45f
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = s * 0.13f
        p.color = iconColor
        for (r in floatArrayOf(s * 0.35f, s * 0.62f, s * 0.9f)) {
            c.drawArc(RectF(ox - r, oy - r, ox + r, oy + r), 225f, 90f, false, p)
        }
        p.style = Paint.Style.FILL
        c.drawCircle(ox, oy - s * 0.02f, s * 0.08f, p)
        p.strokeCap = Paint.Cap.BUTT
        return w
    }

    private fun bolt(c: Canvas, cx: Float, cy: Float, h: Float) {
        val pts = floatArrayOf(0.15f, -0.5f, -0.25f, 0.08f, -0.02f, 0.08f, -0.12f, 0.5f, 0.27f, -0.12f, 0.03f, -0.12f)
        val path = Path()
        for (i in 0 until 6) {
            val px = cx + pts[i * 2] * h
            val py = cy + pts[i * 2 + 1] * h
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = h * 0.06f; p.color = a(Color.BLACK, 90)
        c.drawPath(path, p)
    }

    private fun modeIcon(c: Canvas, right: Float, cy: Float, s: Float): Float {
        val st = state
        val w = s * 0.9f
        val cx = right - w / 2
        p.color = iconColor
        p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        when {
            st.dnd -> { // crescent moon = a mode/Do Not Disturb is on
                val moon = Path().apply { addCircle(cx, cy, s * 0.42f, Path.Direction.CW) }
                val cut = Path().apply { addCircle(cx + s * 0.2f, cy - s * 0.12f, s * 0.36f, Path.Direction.CW) }
                moon.op(cut, Path.Op.DIFFERENCE)
                p.style = Paint.Style.FILL; c.drawPath(moon, p)
            }
            st.ringer == 0 -> { // silent / mute = crossed bell
                val b = Path()
                b.moveTo(cx - s * 0.36f, cy + s * 0.22f)
                b.quadTo(cx - s * 0.30f, cy + s * 0.05f, cx - s * 0.30f, cy - s * 0.10f)
                b.cubicTo(cx - s * 0.30f, cy - s * 0.40f, cx + s * 0.30f, cy - s * 0.40f, cx + s * 0.30f, cy - s * 0.10f)
                b.quadTo(cx + s * 0.30f, cy + s * 0.05f, cx + s * 0.36f, cy + s * 0.22f)
                b.close()
                p.style = Paint.Style.FILL; c.drawPath(b, p)
                c.drawCircle(cx, cy + s * 0.34f, s * 0.07f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.11f
                c.drawLine(cx - s * 0.42f, cy - s * 0.42f, cx + s * 0.42f, cy + s * 0.42f, p)
            }
            st.ringer == 1 -> { // vibrate = phone with side waves
                p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.11f
                c.drawRoundRect(RectF(cx - s * 0.17f, cy - s * 0.35f, cx + s * 0.17f, cy + s * 0.35f), s * 0.08f, s * 0.08f, p)
                for (r in floatArrayOf(s * 0.38f, s * 0.55f)) {
                    val rect = RectF(cx - r, cy - r, cx + r, cy + r)
                    c.drawArc(rect, 180f - 28f, 56f, false, p)
                    c.drawArc(rect, -28f, 56f, false, p)
                }
            }
            else -> return 0f
        }
        p.strokeCap = Paint.Cap.BUTT; p.strokeJoin = Paint.Join.MITER
        return w
    }

    private fun capDraw(c: Canvas, body: RectF, cy: Float, s: Float) {
        p.style = Paint.Style.FILL
        p.color = a(iconColor, 130)
        c.drawRoundRect(RectF(body.right + s * 0.04f, cy - s * 0.17f, body.right + s * 0.13f, cy + s * 0.17f), s * 0.05f, s * 0.05f, p)
    }

    private fun pctText(c: Canvas, body: RectF, lv: Float, fillCol: Int, s: Float) {
        val t = state.level.toString()
        tp.typeface = Typeface.create(Typeface.DEFAULT, 700, false)
        tp.textSize = s * 0.62f
        tp.textAlign = Paint.Align.CENTER
        val fm = tp.fontMetrics
        val y = body.centerY() - (fm.ascent + fm.descent) / 2f
        val x = body.centerX()
        val fx = body.left + body.width() * lv
        tp.color = if (Color.luminance(fillCol) > 0.5f) Color.BLACK else Color.WHITE
        c.drawText(t, x, y, tp)
        tp.textAlign = Paint.Align.LEFT
    }

    private fun battery(c: Canvas, right: Float, cy: Float, s: Float, d: Float): Float {
        val st = state
        val style = sp.getString("style", "glass") ?: "glass"
        val lv = st.level.coerceIn(0, 100) / 100f
        val ring = style == "ring"
        val bw = if (ring) s * 1.2f else s * 1.9f
        val bh = if (ring) bw else s * 0.95f
        val total = bw + if (ring) 0f else s * 0.14f
        val left = right - total
        val body = RectF(left, cy - bh / 2, left + bw, cy + bh / 2)
        val fillCol = when {
            st.charging -> green
            st.powerSave -> yellow
            st.level <= 20 -> red
            else -> iconColor
        }
        val showPct = sp.getBoolean("showPct", true)
        c.save()
        if (st.charging && sp.getBoolean("sPop", true)) {
            val e = SystemClock.uptimeMillis() - plugAt
            if (e < 1600) {
                val sc = 1f + 0.35f * sin(e / 1600f * PI.toFloat())
                c.scale(sc, sc, left + total / 2, cy)
            }
        }
        if (st.charging) {
            val r = if (ring) bw / 2 else bh * 0.42f
            if (sp.getBoolean("sPulse", true)) {
                val k = (sin(phase * 2 * PI.toFloat()) + 1) / 2
                p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.22f; p.color = a(green, (40 + 90 * k).toInt())
                val gr = RectF(body).apply { inset(-s * 0.08f, -s * 0.08f) }
                c.drawRoundRect(gr, r + s * 0.08f, r + s * 0.08f, p)
            }
            if (sp.getBoolean("sBurst", true) && st.level >= 100) {
                val g = s * 0.5f * phase
                p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.1f; p.color = a(green, (200 * (1 - phase)).toInt())
                c.drawRoundRect(RectF(body).apply { inset(-g, -g) }, r + g, r + g, p)
            }
        }
        when (style) {
            "seg" -> {
                val g = s * 0.07f
                val sw = (bw - g * 4) / 5f
                val r = s * 0.12f
                val pulse = 0.45f + 0.55f * (sin(phase * 2 * PI.toFloat()) + 1) / 2
                for (i in 0..4) {
                    val l = body.left + i * (sw + g)
                    val seg = RectF(l, body.top, l + sw, body.bottom)
                    p.style = Paint.Style.FILL
                    p.color = a(iconColor, 70); c.drawRoundRect(seg, r, r, p)
                    val f = (lv * 5 - i).coerceIn(0f, 1f)
                    if (f > 0f) {
                        p.color = fillCol
                        c.drawRoundRect(RectF(l, body.top, l + sw * f, body.bottom), r, r, p)
                    }
                    if (st.charging && f < 1f && i == floor(lv * 5).toInt()) {
                        p.color = a(fillCol, (255 * pulse).toInt()); c.drawRoundRect(seg, r, r, p)
                    }
                }
                capDraw(c, body, cy, s)
            }
            "ring" -> {
                val sw = s * 0.17f
                val rect = RectF(body).apply { inset(sw / 2, sw / 2) }
                p.style = Paint.Style.STROKE; p.strokeWidth = sw; p.strokeCap = Paint.Cap.ROUND
                p.color = a(iconColor, 70); c.drawOval(rect, p)
                p.color = fillCol; c.drawArc(rect, -90f, 360f * lv, false, p)
                p.strokeCap = Paint.Cap.BUTT
                if (st.charging) bolt(c, body.centerX(), cy, bw * 0.55f)
                else if (showPct) {
                    tp.color = iconColor; tp.textAlign = Paint.Align.CENTER
                    tp.typeface = Typeface.create(Typeface.DEFAULT, 700, false); tp.textSize = s * 0.46f
                    val fm = tp.fontMetrics
                    c.drawText(st.level.toString(), body.centerX(), cy - (fm.ascent + fm.descent) / 2f, tp)
                    tp.textAlign = Paint.Align.LEFT
                }
            }
            "slim" -> {
                val r = bh / 2
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = a(iconColor, 140)
                val h = p.strokeWidth / 2
                c.drawRoundRect(RectF(body).apply { inset(h, h) }, r, r, p)
                val ins = 2.2f * d
                val inner = RectF(body.left + ins, body.top + ins, body.left + ins + (bw - 2 * ins) * lv, body.bottom - ins)
                if (inner.width() > 0) {
                    p.style = Paint.Style.FILL; p.color = fillCol
                    c.drawRoundRect(inner, inner.height() / 2, inner.height() / 2, p)
                }
                capDraw(c, body, cy, s)
            }
            else -> { // glass
                val r = bh * 0.42f
                p.style = Paint.Style.FILL; p.color = a(iconColor, 60)
                c.drawRoundRect(body, r, r, p)
                val clip = Path().apply { addRoundRect(body, r, r, Path.Direction.CW) }
                c.save(); c.clipPath(clip)
                val fx = body.left + bw * lv
                p.color = fillCol
                c.drawRect(body.left, body.top, fx, body.bottom, p)
                if (st.charging) {
                    c.save(); c.clipRect(body.left, body.top, fx, body.bottom)
                    if (sp.getBoolean("sWave", true)) {
                        p.color = a(Color.WHITE, 70)
                        val bandW = s * 0.14f
                        val period = s * 0.45f
                        var xx = body.left - period * 2 + phase * period
                        while (xx < fx) {
                            val path = Path()
                            path.moveTo(xx, body.bottom); path.lineTo(xx + bandW, body.bottom)
                            path.lineTo(xx + bandW + s * 0.25f, body.top); path.lineTo(xx + s * 0.25f, body.top)
                            path.close(); c.drawPath(path, p)
                            xx += period
                        }
                    }
                    if (sp.getBoolean("sShim", true)) {
                        val sx = body.left - s * 0.8f + (bw + s * 1.6f) * phase
                        p.shader = LinearGradient(sx, 0f, sx + s * 0.8f, 0f,
                            intArrayOf(a(Color.WHITE, 0), a(Color.WHITE, 200), a(Color.WHITE, 0)), null, Shader.TileMode.CLAMP)
                        c.drawRect(sx, body.top, sx + s * 0.8f, body.bottom, p)
                        p.shader = null
                    }
                    c.restore()
                }
                p.shader = LinearGradient(0f, body.top, 0f, body.centerY(), a(Color.WHITE, 90), a(Color.WHITE, 0), Shader.TileMode.CLAMP)
                c.drawRect(body.left, body.top, body.right, body.centerY(), p)
                p.shader = null
                c.restore()
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.3f * d; p.color = a(iconColor, 130)
                val h = p.strokeWidth / 2
                c.drawRoundRect(RectF(body).apply { inset(h, h) }, r, r, p)
                capDraw(c, body, cy, s)
                if (st.charging) bolt(c, body.centerX(), cy, bh * 0.85f)
                else if (showPct) pctText(c, body, lv, fillCol, s)
            }
        }
        c.restore()
        return total
    }
}
