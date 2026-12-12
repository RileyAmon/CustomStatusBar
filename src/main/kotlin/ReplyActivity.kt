package com.custom.statusbar

import android.app.Activity
import android.app.ActivityOptions
import android.app.RemoteInput
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout

// Small popup at the top of the screen used to type an inline reply to a notification
class ReplyActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val item = IslandBus.pendingReply
        val act = item?.reply
        if (item == null || act == null) { finish(); return }
        window.setGravity(Gravity.TOP)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        val d = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
        }
        val et = EditText(this).apply {
            hint = "Reply to ${item.title}"
            maxLines = 4
        }
        val send = Button(this).apply { text = "Send" }
        row.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(send)
        setContentView(row)
        send.setOnClickListener {
            val msg = et.text.toString().trim()
            if (msg.isNotEmpty()) {
                try {
                    val inputs = act.remoteInputs
                    val intent = Intent()
                    val res = Bundle()
                    for (ri in inputs) res.putCharSequence(ri.resultKey, msg)
                    RemoteInput.addResultsToIntent(inputs, intent, res)
                    val opts = ActivityOptions.makeBasic()
                    if (Build.VERSION.SDK_INT >= 34) opts.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    act.actionIntent.send(this, 0, intent, null, null, null, opts.toBundle())
                } catch (_: Exception) {}
            }
            IslandBus.pendingReply = null
            finish()
        }
        et.requestFocus()
    }
}
