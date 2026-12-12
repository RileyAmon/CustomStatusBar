package com.custom.statusbar

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.custom.statusbar.dynamicisland.DynamicIslandController
import com.custom.statusbar.dynamicisland.model.IslandDimensions
import com.custom.statusbar.dynamicisland.playground.DynamicIslandPlayground

class MainActivity : Activity() {
    private lateinit var sp: SharedPreferences
    private lateinit var status: TextView
    private val islandController by lazy {
        DynamicIslandController(
            initialDimensions = IslandDimensions(
                compactWidthDp = sp.getInt("islandW", 132).toFloat(),
                compactHeightAdjustDp = sp.getInt("islandHAdj", 0).toFloat(),
                expandedWidthDp = sp.getInt("islandExpW", 412).toFloat(),
                expandedGlassOpacity = sp.getInt("glass", 75) / 100f,
                hapticsEnabled = sp.getBoolean("islandHaptics", true)
            )
        )
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(t: String, size: Float, bold: Boolean) = TextView(this).apply {
        text = t; textSize = size
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(10), 0, dp(4))
    }

    private fun button(t: String, f: () -> Unit) = Button(this).apply {
        text = t; setOnClickListener { f() }
    }

    private fun slider(parent: LinearLayout, label: String, key: String, min: Int, max: Int, def: Int) {
        val curVal = sp.getInt(key, def).coerceIn(min, max)
        val tv = text("$label: $curVal", 14f, false)
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = curVal - min
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) {
                val v = p + min
                sp.edit().putInt(key, v).apply()
                tv.text = "$label: $v"
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        parent.addView(tv); parent.addView(sb)
    }

    private fun check(parent: LinearLayout, label: String, key: String, def: Boolean) {
        parent.addView(CheckBox(this).apply {
            text = label; isChecked = sp.getBoolean(key, def)
            setOnCheckedChangeListener { _, c -> sp.edit().putBoolean(key, c).apply() }
        })
    }

    private fun openPlaygroundDialog() {
        val dialog = Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)
        val composeView = ComposeView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setContent {
                DynamicIslandPlayground(controller = islandController)
            }
        }
        val hostOwner = object : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
            private val lifecycleRegistry = LifecycleRegistry(this).apply {
                currentState = Lifecycle.State.RESUMED
            }
            private val store = ViewModelStore()
            private val savedStateController = SavedStateRegistryController.create(this).apply {
                performAttach()
                performRestore(null)
            }
            override val lifecycle: Lifecycle get() = lifecycleRegistry
            override val viewModelStore: ViewModelStore get() = store
            override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
        }
        composeView.setViewTreeLifecycleOwner(hostOwner)
        composeView.setViewTreeViewModelStoreOwner(hostOwner)
        composeView.setViewTreeSavedStateRegistryOwner(hostOwner)
        dialog.setContentView(composeView)
        dialog.show()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        sp = getSharedPreferences("cfg", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(48), dp(20), dp(40))
        }
        setContentView(ScrollView(this).apply { addView(root) })
        root.addView(text("Custom Status Bar", 24f, true))
        status = text("", 14f, false); root.addView(status)
        root.addView(button("Open Dynamic Island Playground") { openPlaygroundDialog() })
        root.addView(button("1. Enable accessibility service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("2. Allow phone permission (SIM bars)") {
            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), 1)
        })
        root.addView(button("3. Enable notification access (island)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(button("4. Allow Bluetooth & Wi-Fi names") {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION), 2)
        })
        root.addView(text("Dynamic island", 18f, true))
        check(root, "Enable dynamic island", "island", true)
        check(root, "System events (charging, Bluetooth, Wi-Fi, low battery)", "islandSys", true)
        check(root, "Notification banners", "islandBanner", true)
        check(root, "Live activities (timer, music, maps, rides)", "islandLive", true)
        slider(root, "Glass opacity", "glass", 15, 100, 75)
        slider(root, "Banner seconds", "islandSecs", 2, 10, 4)
        check(root, "Haptic feedback", "islandHaptics", true)
        root.addView(text("Island size & position", 16f, true))
        slider(root, "Compact width", "islandW", 80, 260, 132)
        slider(root, "Compact height adjust", "islandHAdj", -60, 30, 0)
        slider(root, "Expanded width", "islandExpW", 260, 520, 412)
        slider(root, "X position", "islandX", -80, 80, 0)
        slider(root, "Y position", "islandY", -20, 40, 0)
        root.addView(button("Reset island sliders") {
            sp.edit()
                .putInt("glass", 75)
                .putInt("islandW", 132)
                .putInt("islandHAdj", 0)
                .putInt("islandExpW", 412)
                .putInt("islandX", 0)
                .putInt("islandY", 0)
                .apply()
            recreate()
        })
        root.addView(text("Layout", 18f, true))
        slider(root, "Icon size", "size", 10, 26, 16)
        slider(root, "Spacing", "gap", 2, 18, 7)
        slider(root, "Vertical offset", "off", 0, 20, 0)
        slider(root, "Side padding", "pad", 6, 48, 22)
        slider(root, "Clock weight", "weight", 400, 800, 600)
        check(root, "Show % inside battery", "showPct", true)
        check(root, "Hide clock on lock screen", "hideLock", true)
        check(root, "Hide in landscape", "hideLand", false)
        root.addView(text("Clock format", 18f, true))
        val cg = RadioGroup(this)
        val curC = sp.getString("clock", "system")
        for ((k, n) in listOf("system" to "System default", "12" to "12-hour", "24" to "24-hour")) {
            cg.addView(RadioButton(this).apply {
                text = n; id = ("clk_" + k).hashCode(); isChecked = k == curC
                setOnClickListener { sp.edit().putString("clock", k).apply() }
            })
        }
        root.addView(cg)
        root.addView(text("Battery style", 18f, true))
        val rg = RadioGroup(this)
        val styles = listOf("glass" to "Glass", "seg" to "Segments", "ring" to "Ring", "slim" to "Slim")
        val cur = sp.getString("style", "glass")
        for ((k, n) in styles) {
            rg.addView(RadioButton(this).apply {
                text = n; id = k.hashCode(); isChecked = k == cur
                setOnClickListener { sp.edit().putString("style", k).apply() }
            })
        }
        root.addView(rg)
        root.addView(text("Charging animations", 18f, true))
        check(root, "Liquid flow", "sWave", true)
        check(root, "Shimmer", "sShim", true)
        check(root, "Glow pulse", "sPulse", true)
        check(root, "Plug-in pop", "sPop", true)
        check(root, "Ring burst at 100%", "sBurst", true)
    }

    override fun onResume() {
        super.onResume()
        val en = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        status.text = if (en.contains(packageName)) "Service: ON" else "Service: OFF (do step 1)"
    }
}
