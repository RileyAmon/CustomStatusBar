package com.custom.statusbar.dynamicisland.activities

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.custom.statusbar.dynamicisland.model.BiometricOutcome
import com.custom.statusbar.dynamicisland.model.DynamicIslandActivity

@Composable
fun DynamicIslandExpandedBody(
    activity: DynamicIslandActivity,
    onAcceptCall: () -> Unit = {},
    onDeclineCall: () -> Unit = {},
    onPrevTrack: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
    onNextTrack: () -> Unit = {},
    onToggleTimerPause: () -> Unit = {},
    onCancelTimer: () -> Unit = {},
    onToggleStopwatch: () -> Unit = {},
    onResetStopwatch: () -> Unit = {},
    onToggleRecordingPause: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (activity) {
            is DynamicIslandActivity.IncomingCall -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = activity.callerName,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                activity.isEnded -> "Call ended"
                                activity.isActiveCall -> "${activity.elapsedSeconds}s"
                                else -> activity.statusText
                            },
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onDeclineCall,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF453A)),
                            shape = CircleShape
                        ) { Text("Decline", color = Color.White) }
                        Button(
                            onClick = onAcceptCall,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF30D158)),
                            shape = CircleShape
                        ) { Text("Accept", color = Color.Black) }
                    }
                }
            }

            is DynamicIslandActivity.MusicPlayer -> {
                AnimatedContent(
                    targetState = activity.trackTitle + activity.artistName,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(160)) },
                    label = "TrackChange"
                ) { _ ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = activity.trackTitle,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activity.artistName,
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val prog by animateFloatAsState(activity.progressFraction.coerceIn(0f, 1f), label = "MusicProg")
                LinearProgressIndicator(
                    progress = { prog },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.22f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(onClick = onPrevTrack, shape = RoundedCornerShape(50)) { Text("Prev") }
                    Button(onClick = onTogglePlayPause, shape = RoundedCornerShape(50)) {
                        Text(if (activity.isPlaying) "Pause" else "Play")
                    }
                    Button(onClick = onNextTrack, shape = RoundedCornerShape(50)) { Text("Next") }
                }
            }

            is DynamicIslandActivity.BatteryCharging -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            activity.isDisconnected -> "Charger disconnected"
                            activity.isFull -> "Fully charged"
                            activity.isCharging -> "Charging"
                            else -> "Battery"
                        },
                        color = Color(0xFF30D158),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "${activity.percentage}%",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
                LinearProgressIndicator(
                    progress = { (activity.percentage / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = Color(0xFF30D158),
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
            }

            is DynamicIslandActivity.CountdownTimer -> {
                val sec = (activity.remainingMs / 1000L).coerceAtLeast(0L)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format("%02d:%02d:%02d", sec / 3600L, (sec % 3600L) / 60L, sec % 60L),
                        color = Color(0xFFFF9F0A),
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onToggleTimerPause, shape = RoundedCornerShape(50)) {
                            Text(if (activity.isPaused) "Resume" else "Pause")
                        }
                        Button(onClick = onCancelTimer, shape = RoundedCornerShape(50)) { Text("Cancel") }
                    }
                }
            }

            is DynamicIslandActivity.Stopwatch -> {
                val sec = (activity.elapsedMs / 1000L).coerceAtLeast(0L)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format("%02d:%02d", sec / 60L, sec % 60L),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onToggleStopwatch, shape = RoundedCornerShape(50)) {
                            Text(if (activity.isRunning) "Pause" else "Start")
                        }
                        Button(onClick = onResetStopwatch, shape = RoundedCornerShape(50)) { Text("Reset") }
                    }
                }
            }

            is DynamicIslandActivity.Navigation -> {
                Text(
                    text = activity.instruction,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (activity.hasArrived) "Arrived at destination" else "${activity.distanceText} • ${activity.etaText}",
                    color = Color(0xFF64D2FF),
                    fontSize = 13.sp
                )
            }

            is DynamicIslandActivity.BluetoothConnection -> {
                val bat = activity.batteryPercent?.let { " • $it%" } ?: ""
                Text(activity.deviceName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    text = (if (activity.isConnected) "Connected" else "Disconnected") + bat,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 13.sp
                )
            }

            is DynamicIslandActivity.FileTransfer -> {
                Text(
                    text = activity.fileName,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { activity.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = if (activity.isFailed) Color(0xFFFF453A) else Color(0xFF0A84FF),
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
            }

            is DynamicIslandActivity.Download -> {
                Text(
                    text = activity.title,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { activity.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = if (activity.isFailed) Color(0xFFFF453A) else Color(0xFF30D158),
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
            }

            is DynamicIslandActivity.FingerprintAuth -> {
                val col = when (activity.outcome) {
                    BiometricOutcome.SUCCESS -> Color(0xFF30D158)
                    BiometricOutcome.FAILURE -> Color(0xFFFF453A)
                    else -> Color(0xFF64D2FF)
                }
                Text(activity.promptTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(activity.statusMessage, color = col, fontSize = 13.sp)
            }

            is DynamicIslandActivity.VoiceRecording -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF453A))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = String.format("%02ds", (activity.elapsedMs / 1000L).coerceAtLeast(0L)),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(onClick = onToggleRecordingPause, shape = RoundedCornerShape(50)) {
                        Text(if (activity.isPaused) "Resume" else "Pause")
                    }
                }
            }

            is DynamicIslandActivity.LiveNotification -> {
                Text(
                    text = "${activity.appName} • ${activity.title}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = activity.body,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            is DynamicIslandActivity.QuickShare -> {
                Text(
                    text = "Quick Share → ${activity.targetName}",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { activity.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = if (activity.isFailed) Color(0xFFFF453A) else Color(0xFF0A84FF),
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
            }

            is DynamicIslandActivity.SportsScore -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${activity.homeTeam} ${activity.homeScore}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(activity.clockOrStatus, color = Color(0xFF30D158), fontSize = 12.sp)
                    Text(
                        text = "${activity.awayScore} ${activity.awayTeam}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}
