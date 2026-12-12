package com.custom.statusbar

import android.content.Context
import android.graphics.*

// Glyphs + Items for system events (charging, Bluetooth, Wi-Fi, low battery)
object Sys {
    const val BOLT = 0
    const val BT = 1
    const val WIFI = 2
    const val BATT = 3
    val GREEN = 0xFF30D158.toInt()
    val BLUE = 0xFF0A84FF.toInt()
    val RED = 0xFFFF453A.toInt()

    fun glyph(type: Int, bg: Int): Bitmap {
        val b = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = bg
        c.drawCircle(36f, 36f, 36f, p)
        p.color = Color.WHITE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        when (type) {
            BOLT -> {
                val pts = floatArrayOf(0.15f, -0.5f, -0.25f, 0.08f, -0.02f, 0.08f, -0.12f, 0.5f, 0.27f, -0.12f, 0.03f, -0.12f)
                val path = Path()
                for (i in 0 until 6) {
                    val x = 36f + pts[i * 2] * 40f
                    val y = 36f + pts[i * 2 + 1] * 40f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                p.style = Paint.Style.FILL
                c.drawPath(path, p)
            }
            BT -> {
                val pts = floatArrayOf(-0.22f, -0.2f, 0.2f, 0.2f, 0f, 0.38f, 0f, -0.38f, 0.2f, -0.2f, -0.22f, 0.2f)
                val path = Path()
                for (i in 0 until 6) {
                    val x = 36f + pts[i * 2] * 52f
                    val y = 36f + pts[i * 2 + 1] * 52f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f
                c.drawPath(path, p)
            }
            WIFI -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f
                for (r in floatArrayOf(10f, 19f, 28f)) {
                    c.drawArc(RectF(36f - r, 50f - r, 36f + r, 50f + r), 225f, 90f, false, p)
                }
                p.style = Paint.Style.FILL
                c.drawCircle(36f, 49f, 3.5f, p)
            }
            else -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 4.5f
                c.drawRoundRect(RectF(15f, 26f, 53f, 46f), 6f, 6f, p)
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(55f, 32f, 58f, 40f), 1.5f, 1.5f, p)
                c.drawRoundRect(RectF(19.5f, 30.5f, 28f, 41.5f), 3f, 3f, p)
            }
        }
        return b
    }

    fun item(type: Int, title: String, text: String, color: Int, progress: Float = -1f) = Item(
        key = "sys$type", pkg = "", label = "System", kind = Kind.SYS, title = title, text = text,
        icon = glyph(type, color), art = null, progress = progress, indeterminate = false,
        whenMs = 0L, countDown = false, chrono = false, playing = false, open = null, color = color
    )
}
