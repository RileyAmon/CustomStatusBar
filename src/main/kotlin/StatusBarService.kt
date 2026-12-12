package com.custom.statusbar

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.custom.statusbar.dynamicisland.DynamicIslandController
import com.custom.statusbar.dynamicisland.haptics.DynamicIslandHaptics
import com.custom.statusbar.dynamicisland.model.DynamicIslandActivity
import com.custom.statusbar.dynamicisland.model.IslandDimensions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StatusBarService : AccessibilityService() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var cm: ConnectivityManager
    private lateinit var sp: SharedPreferences
    private var v: StatusBarView? = null

    private var level = 100
    private var charging = false
    private var wifi = false
    private var cellular = false
    private val levels = HashMap<Int, Int>()
    private val types = HashMap<Int, String>()
    private val tms = HashMap<Int, TelephonyManager>()
    private val cbs = HashMap<Int, TelephonyCallback>()
    private var subIds = emptyList<Int>()

    private var screenOn = true
    private var locked = false
    private var inFlight = false
    private var island: IslandHost? = null
    private var ready = false
    private var lastLevel = -1
    private var light = true
    private var votes = 0

    lateinit var islandController: DynamicIslandController
        private set
    lateinit var islandHaptics: DynamicIslandHaptics
        private set

    private val busLiveL: (List<Item>) -> Unit = { items ->
        if (sp.getBoolean("islandLive", true) && sp.getBoolean("island", true)) {
            islandController.syncLiveItems(items)
        }
    }

    private val busBannerL: (Item) -> Unit = { item ->
        if (sp.getBoolean("islandBanner", true) && sp.getBoolean("island", true)) {
            islandController.postNotificationBanner(item)
        }
    }

    private val prefL = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        syncIslandDimensionsFromPrefs()
        relayout()
        push()
    }
    private val sampler = Runnable { sample() }

    private val netCb = object : ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) {
            val was = wifi
            wifi = c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            if (wifi && !was && ready) {
                val ssid = (c.transportInfo as? WifiInfo)?.ssid?.trim('"')?.takeIf { it.isNotEmpty() && !it.contains("unknown") }
                sysBanner(Sys.WIFI, "Wi-Fi connected", ssid ?: "", Sys.BLUE, -1f)
            }
            cellular = c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && !wifi
            push()
        }
        override fun onLost(n: Network) { wifi = false; cellular = false; push() }
    }

    private val subL = object : SubscriptionManager.OnSubscriptionsChangedListener() {
        override fun onSubscriptionsChanged() { refreshSims() }
    }

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val newLevel = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / sc
                    val newCharging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    if (ready) {
                        if (newCharging && !charging) sysBanner(Sys.BOLT, "Charging", "$newLevel%", Sys.GREEN, newLevel / 100f)
                        else if (newCharging && newLevel >= 100 && lastLevel in 0..99) sysBanner(Sys.BOLT, "Fully charged", "100%", Sys.GREEN, 1f)
                        if (!newCharging && newLevel <= 20 && lastLevel > 20) sysBanner(Sys.BATT, "Battery low", "$newLevel% remaining", Sys.RED, newLevel / 100f)
                        else if (!newCharging && newLevel <= 10 && lastLevel > 10) sysBanner(Sys.BATT, "Battery very low", "$newLevel% remaining", Sys.RED, newLevel / 100f)
                    }
                    if (::islandController.isInitialized && sp.getBoolean("islandSys", true) && sp.getBoolean("island", true)) {
                        if (newCharging || newLevel <= 20) {
                            islandController.upsertActivity(
                                DynamicIslandActivity.BatteryCharging(
                                    percentage = newLevel,
                                    isCharging = newCharging,
                                    isFull = newCharging && newLevel >= 100,
                                    isDisconnected = !newCharging && charging
                                )
                            )
                        } else if (!newCharging && charging) {
                            islandController.removeActivity("battery_charging")
                        }
                    }
                    lastLevel = newLevel
                    level = newLevel
                    charging = newCharging
                    push()
                }
                Intent.ACTION_SCREEN_ON -> { screenOn = true; checkLock(); sample() }
                Intent.ACTION_USER_PRESENT -> checkLock()
                BluetoothDevice.ACTION_ACL_CONNECTED -> btConnected(i)
                Intent.ACTION_SCREEN_OFF -> { screenOn = false; h.removeCallbacks(sampler) }
                Intent.ACTION_TIME_TICK -> { if (subIds.isEmpty()) refreshSims(); push() }
                else -> push()
            }
        }
    }

    inner class SimCb(private val id: Int) : TelephonyCallback(),
        TelephonyCallback.SignalStrengthsListener, TelephonyCallback.DisplayInfoListener {
        override fun onSignalStrengthsChanged(s: SignalStrength) { levels[id] = s.level; push() }
        override fun onDisplayInfoChanged(t: TelephonyDisplayInfo) { types[id] = label(t); push() }
    }

    private fun label(t: TelephonyDisplayInfo): String {
        if (t.overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA ||
            t.overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED) return "5G"
        return when (t.networkType) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
            TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_TD_SCDMA,
            TelephonyManager.NETWORK_TYPE_EVDO_0, TelephonyManager.NETWORK_TYPE_EVDO_A,
            TelephonyManager.NETWORK_TYPE_EVDO_B, TelephonyManager.NETWORK_TYPE_EHRPD -> "3G"
            TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT,
            TelephonyManager.NETWORK_TYPE_IDEN -> "E"
            else -> ""
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        sp = getSharedPreferences("cfg", MODE_PRIVATE)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        cm = getSystemService(ConnectivityManager::class.java)

        islandHaptics = DynamicIslandHaptics(this) {
            sp.getBoolean("islandHaptics", true)
        }
        islandController = DynamicIslandController(
            initialDimensions = currentIslandDimensions()
        )
        IslandBus.liveListeners.add(busLiveL)
        IslandBus.bannerListeners.add(busBannerL)

        v = StatusBarView(this, sp).also { wm.addView(it, params()) }
        sp.registerOnSharedPreferenceChangeListener(prefL)
        relayout()
        island = IslandHost(this, wm, sp) { r -> v?.islandRect = r }.also { it.start() }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        ContextCompat.registerReceiver(this, rx, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        cm.registerDefaultNetworkCallback(netCb, h)
        try {
            getSystemService(SubscriptionManager::class.java).addOnSubscriptionsChangedListener(mainExecutor, subL)
        } catch (_: SecurityException) {}
        refreshSims()
        push()
        sample()
        h.postDelayed({ ready = true }, 3000)
    }

    private fun currentIslandDimensions(): IslandDimensions {
        val secs = sp.getInt("islandSecs", 4).coerceIn(2, 10)
        return IslandDimensions(
            compactWidthDp = sp.getInt("islandW", 132).toFloat(),
            compactHeightAdjustDp = sp.getInt("islandHAdj", 0).toFloat(),
            expandedWidthDp = sp.getInt("islandExpW", 412).toFloat(),
            expandedGlassOpacity = sp.getInt("glass", 75) / 100f,
            autoCollapseMs = secs * 1000L,
            hapticsEnabled = sp.getBoolean("islandHaptics", true)
        )
    }

    private fun syncIslandDimensionsFromPrefs() {
        if (!::islandController.isInitialized) return
        if (!sp.getBoolean("island", true)) {
            islandController.hide()
            return
        }
        islandController.updateDimensions(currentIslandDimensions())
    }

    private fun sysBanner(type: Int, title: String, text: String, color: Int, prog: Float) {
        if (!sp.getBoolean("islandSys", true)) return
        IslandBus.banner(Sys.item(type, title, text, color, prog))
    }

    private fun btConnected(i: Intent) {
        if (!ready) return
        @Suppress("DEPRECATION")
        val dev = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        val name = try { dev?.name } catch (_: SecurityException) { null }
        val resolvedName = name ?: "Bluetooth device"
        sysBanner(Sys.BT, "Connected", resolvedName, Sys.BLUE, -1f)
        if (::islandController.isInitialized && sp.getBoolean("islandSys", true) && sp.getBoolean("island", true)) {
            islandController.upsertActivity(
                DynamicIslandActivity.BluetoothConnection(
                    deviceName = resolvedName,
                    isConnected = true
                )
            )
        }
    }

    private fun refreshSims() {
        tms.forEach { (id, tm) -> cbs[id]?.let { tm.unregisterTelephonyCallback(it) } }
        tms.clear(); cbs.clear()
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            subIds = emptyList(); push(); return
        }
        try {
            val subs = getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList ?: emptyList()
            subIds = subs.map { it.subscriptionId }
            val base = getSystemService(TelephonyManager::class.java)
            for (id in subIds) {
                val tm = base.createForSubscriptionId(id)
                val cb = SimCb(id)
                tm.registerTelephonyCallback(mainExecutor, cb)
                tms[id] = tm; cbs[id] = cb
            }
        } catch (_: SecurityException) { subIds = emptyList() }
        push()
    }

    private fun push() {
        val dataId = SubscriptionManager.getDefaultDataSubscriptionId()
        val order = subIds.sortedBy { if (it == dataId) 0 else 1 }
        val fmt = when (sp.getString("clock", "system")) {
            "24" -> "H:mm"
            "12" -> "h:mm"
            else -> if (DateFormat.is24HourFormat(this)) "H:mm" else "h:mm"
        }
        val hideClock = locked && sp.getBoolean("hideLock", true)
        val f = getSystemService(NotificationManager::class.java).currentInterruptionFilter
        val net = if (cellular && !wifi) (types[dataId] ?: types[order.firstOrNull() ?: -1] ?: "") else ""
        v?.state = StatusState(
            time = if (hideClock) "" else SimpleDateFormat(fmt, Locale.getDefault()).format(Date()),
            level = level,
            charging = charging,
            powerSave = getSystemService(PowerManager::class.java).isPowerSaveMode,
            wifi = wifi,
            net = net,
            sims = order.map { levels[it] ?: 0 }.ifEmpty { listOf(0) }.take(2),
            dnd = f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
            ringer = getSystemService(AudioManager::class.java).ringerMode
        )
    }

    private fun checkLock() {
        val l = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (l != locked) { locked = l; push() }
    }

    private fun sbHeight(): Int {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        var id = if (land) resources.getIdentifier("status_bar_height_landscape", "dimen", "android") else 0
        if (id <= 0) id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else (24 * resources.displayMetrics.density).toInt()
    }

    private fun params(): WindowManager.LayoutParams {
        val d = resources.displayMetrics.density
        val sbh = sbHeight()
        v?.barHeightPx = sbh.toFloat()
        val need = sbh / 2f + sp.getInt("off", 0) * d + sp.getInt("size", 16) * d * 0.75f
        val height = maxOf(sbh.toFloat(), need).toInt()
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "CustomStatusBar"
        }
    }

    private fun relayout() {
        v?.let { wm.updateViewLayout(it, params()); it.invalidate() }
        applyVisibility()
        island?.prefsChanged()
    }

    private fun applyVisibility() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        v?.visibility = if (land && sp.getBoolean("hideLand", false)) View.GONE else View.VISIBLE
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        relayout()
    }

    private fun sample() {
        if (inFlight) return
        h.removeCallbacks(sampler)
        if (!screenOn) return
        inFlight = true
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(r: ScreenshotResult) {
                    try {
                        val buf = r.hardwareBuffer
                        val hw = Bitmap.wrapHardwareBuffer(buf, r.colorSpace)
                        val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        hw?.recycle(); buf.close()
                        if (bmp != null) { decide(measure(bmp)); island?.capture(bmp); bmp.recycle() }
                    } catch (_: Exception) {}
                    inFlight = false
                    checkLock()
                    h.postDelayed(sampler, 400)
                }
                override fun onFailure(code: Int) {
                    inFlight = false
                    if (code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) { h.postDelayed(sampler, 150); return }
                    val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                    decide(if (night) 0.1f else 0.9f)
                    checkLock()
                    h.postDelayed(sampler, 2500)
                }
            })
        } catch (_: Exception) { inFlight = false; h.postDelayed(sampler, 3000) }
    }

    private fun measure(b: Bitmap): Float {
        val d = resources.displayMetrics.density
        val y1 = (3 * d).toInt().coerceIn(1, b.height)
        val skipL = (b.width * 0.42f).toInt()
        val skipR = (b.width * 0.58f).toInt()
        var sum = 0.0; var n = 0
        for (y in 0 until y1) {
            var x = 0
            while (x < b.width) {
                if (x < skipL || x > skipR) {
                    val px = b.getPixel(x, y)
                    sum += (0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)) / 255.0
                    n++
                }
                x += 6
            }
        }
        return if (n == 0) 0.5f else (sum / n).toFloat()
    }

    private fun decide(lum: Float) {
        val wantLight = when { lum > 0.6f -> false; lum < 0.4f -> true; else -> light }
        if (wantLight != light) {
            votes++
            val strong = lum > 0.75f || lum < 0.25f
            if (votes >= 2 || strong) { light = wantLight; votes = 0; fade() }
        } else votes = 0
    }

    private fun fade() {
        val view = v ?: return
        ValueAnimator.ofArgb(view.iconColor, if (light) Color.WHITE else 0xFF111111.toInt()).apply {
            duration = 180
            addUpdateListener { view.iconColor = it.animatedValue as Int }
            start()
        }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) island?.markStale()
        if (screenOn) sample()
    }
    override fun onInterrupt() {}

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        if (::busLiveL.isInitialized) IslandBus.liveListeners.remove(busLiveL)
        if (::busBannerL.isInitialized) IslandBus.bannerListeners.remove(busBannerL)
        try { unregisterReceiver(rx) } catch (_: Exception) {}
        try { cm.unregisterNetworkCallback(netCb) } catch (_: Exception) {}
        try { getSystemService(SubscriptionManager::class.java).removeOnSubscriptionsChangedListener(subL) } catch (_: Exception) {}
        tms.forEach { (id, tm) -> cbs[id]?.let { tm.unregisterTelephonyCallback(it) } }
        sp.unregisterOnSharedPreferenceChangeListener(prefL)
        island?.stop()
        v?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}
