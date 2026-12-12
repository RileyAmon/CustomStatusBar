package com.custom.statusbar.dynamicisland.model

import android.graphics.Bitmap
import android.media.session.MediaController

enum class ActivityPriority(val rank: Int) {
    CALL(0),
    NAVIGATION(1),
    VOICE_RECORDING(2),
    BIOMETRIC(3),
    TIMER(4),
    STOPWATCH(5),
    MUSIC(6),
    BATTERY_CHARGING(7),
    BLUETOOTH_CONNECTION(8),
    FILE_TRANSFER(9),
    DOWNLOAD(10),
    QUICK_SHARE(11),
    SPORTS_SCORE(12),
    LIVE_NOTIFICATION(13)
}

enum class BiometricOutcome {
    IDLE,
    SCANNING,
    SUCCESS,
    FAILURE
}

sealed interface DynamicIslandActivity {
    val id: String
    val priority: ActivityPriority
    val isSimulated: Boolean

    data class IncomingCall(
        override val id: String = "call_active",
        val callerName: String,
        val statusText: String = "Incoming call",
        val avatar: Bitmap? = null,
        val isActiveCall: Boolean = false,
        val elapsedSeconds: Long = 0L,
        val isEnded: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.CALL,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class MusicPlayer(
        override val id: String = "music_active",
        val trackTitle: String,
        val artistName: String,
        val albumArt: Bitmap? = null,
        val isPlaying: Boolean = true,
        val progressFraction: Float = 0f,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val mediaController: MediaController? = null,
        override val priority: ActivityPriority = ActivityPriority.MUSIC,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class BatteryCharging(
        override val id: String = "battery_active",
        val percentage: Int,
        val isCharging: Boolean,
        val isFull: Boolean = percentage >= 100 && isCharging,
        val isDisconnected: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.BATTERY_CHARGING,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class CountdownTimer(
        override val id: String = "timer_active",
        val label: String = "Timer",
        val remainingMs: Long,
        val totalMs: Long,
        val isPaused: Boolean = false,
        val isCompleted: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.TIMER,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class Stopwatch(
        override val id: String = "stopwatch_active",
        val elapsedMs: Long,
        val isRunning: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.STOPWATCH,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class Navigation(
        override val id: String = "nav_active",
        val instruction: String,
        val distanceText: String,
        val etaText: String = "",
        val maneuverType: String = "turn",
        val hasArrived: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.NAVIGATION,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class BluetoothConnection(
        override val id: String = "bt_active",
        val deviceName: String,
        val isConnected: Boolean = true,
        val batteryPercent: Int? = null,
        override val priority: ActivityPriority = ActivityPriority.BLUETOOTH_CONNECTION,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class FileTransfer(
        override val id: String = "file_transfer_active",
        val fileName: String,
        val progressFraction: Float,
        val isCompleted: Boolean = false,
        val isFailed: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.FILE_TRANSFER,
        override val isSimulated: Boolean = true
    ) : DynamicIslandActivity

    data class Download(
        override val id: String = "download_active",
        val title: String,
        val progressFraction: Float,
        val isCompleted: Boolean = false,
        val isFailed: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.DOWNLOAD,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class FingerprintAuth(
        override val id: String = "biometric_active",
        val promptTitle: String = "Biometric authentication",
        val outcome: BiometricOutcome = BiometricOutcome.SCANNING,
        val statusMessage: String = "Touch sensor to authenticate",
        override val priority: ActivityPriority = ActivityPriority.BIOMETRIC,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class VoiceRecording(
        override val id: String = "voice_rec_active",
        val elapsedMs: Long,
        val amplitude: Float = 0.5f,
        val isPaused: Boolean = false,
        val isCompleted: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.VOICE_RECORDING,
        override val isSimulated: Boolean = true
    ) : DynamicIslandActivity

    data class LiveNotification(
        override val id: String,
        val appName: String,
        val title: String,
        val body: String,
        val icon: Bitmap? = null,
        val canReply: Boolean = false,
        val autoDismissMs: Long = 5000L,
        override val priority: ActivityPriority = ActivityPriority.LIVE_NOTIFICATION,
        override val isSimulated: Boolean = false
    ) : DynamicIslandActivity

    data class QuickShare(
        override val id: String = "quick_share_active",
        val targetName: String,
        val progressFraction: Float,
        val statusText: String = "Sharing",
        val isCompleted: Boolean = false,
        val isFailed: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.QUICK_SHARE,
        override val isSimulated: Boolean = true
    ) : DynamicIslandActivity

    data class SportsScore(
        override val id: String = "sports_active",
        val homeTeam: String,
        val awayTeam: String,
        val homeScore: Int,
        val awayScore: Int,
        val clockOrStatus: String = "LIVE",
        val goalCelebrationTeam: String? = null,
        val isMatchCompleted: Boolean = false,
        override val priority: ActivityPriority = ActivityPriority.SPORTS_SCORE,
        override val isSimulated: Boolean = true
    ) : DynamicIslandActivity
}
