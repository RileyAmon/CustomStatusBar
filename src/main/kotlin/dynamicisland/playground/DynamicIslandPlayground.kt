package com.custom.statusbar.dynamicisland.playground

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.custom.statusbar.dynamicisland.DynamicIslandController
import com.custom.statusbar.dynamicisland.model.BiometricOutcome
import com.custom.statusbar.dynamicisland.model.DynamicIslandActivity

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DynamicIslandPlayground(
    controller: DynamicIslandController,
    modifier: Modifier = Modifier
) {
    val state by controller.uiState.collectAsState()
    val dims = state.dimensions

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Dynamic Island Animation Playground")

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { controller.expand() }) { Text("Expand") }
            Button(onClick = { controller.collapse() }) { Text("Collapse") }
            Button(onClick = { controller.swapPrimaryAndSecondary() }) { Text("Switch") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.MusicPlayer(
                        trackTitle = "After Dark",
                        artistName = "Mr.Kitty",
                        progressFraction = 0.45f
                    )
                )
                controller.upsertActivity(
                    DynamicIslandActivity.CountdownTimer(
                        remainingMs = 95_000L,
                        totalMs = 120_000L
                    )
                )
            }) { Text("Dual Activities") }
        }

        Text("Speed: ${String.format("%.2f", dims.animationSpeedMultiplier)}x")
        Slider(
            value = dims.animationSpeedMultiplier,
            onValueChange = { controller.updateDimensions(dims.copy(animationSpeedMultiplier = it)) },
            valueRange = 0.25f..2.5f,
            modifier = Modifier.fillMaxWidth()
        )

        Text("Expanded Glass Opacity: ${(dims.expandedGlassOpacity * 100).toInt()}%")
        Slider(
            value = dims.expandedGlassOpacity,
            onValueChange = { controller.updateDimensions(dims.copy(expandedGlassOpacity = it)) },
            valueRange = 0.15f..1.0f,
            modifier = Modifier.fillMaxWidth()
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = {
                controller.upsertActivity(DynamicIslandActivity.IncomingCall(callerName = "Priest"))
            }) { Text("Call") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.MusicPlayer(
                        trackTitle = "Telescope",
                        artistName = "Campus Mix",
                        progressFraction = 0.6f
                    )
                )
            }) { Text("Music") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.BatteryCharging(percentage = 84, isCharging = true)
                )
            }) { Text("Charging") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.CountdownTimer(remainingMs = 45_000L, totalMs = 60_000L)
                )
            }) { Text("Timer") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.Stopwatch(elapsedMs = 132_000L, isRunning = true)
                )
            }) { Text("Stopwatch") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.Navigation(
                        instruction = "Turn right onto Liberation Rd",
                        distanceText = "450 m",
                        etaText = "12 min"
                    )
                )
            }) { Text("Nav") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.BluetoothConnection(
                        deviceName = "ThinkPlus Buds",
                        isConnected = true,
                        batteryPercent = 92
                    )
                )
            }) { Text("Bluetooth") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.FileTransfer(
                        fileName = "report_2026.pdf",
                        progressFraction = 0.68f
                    )
                )
            }) { Text("File") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.Download(
                        title = "build_v2.apk",
                        progressFraction = 0.54f
                    )
                )
            }) { Text("Download") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.FingerprintAuth(outcome = BiometricOutcome.SCANNING)
                )
            }) { Text("Biometric") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.FingerprintAuth(
                        outcome = BiometricOutcome.SUCCESS,
                        statusMessage = "Authenticated"
                    )
                )
            }) { Text("Auth OK") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.FingerprintAuth(
                        outcome = BiometricOutcome.FAILURE,
                        statusMessage = "Failed"
                    )
                )
            }) { Text("Auth Fail") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.VoiceRecording(elapsedMs = 18_000L, amplitude = 0.8f)
                )
            }) { Text("Recording") }
            Button(onClick = {
                controller.showSideNotification(
                    DynamicIslandActivity.LiveNotification(
                        id = "n1",
                        appName = "Messages",
                        title = "New message",
                        body = "Side banner preview"
                    )
                )
            }) { Text("Side Notif") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.QuickShare(
                        targetName = "Galaxy Tab",
                        progressFraction = 0.75f
                    )
                )
            }) { Text("Quick Share") }
            Button(onClick = {
                controller.upsertActivity(
                    DynamicIslandActivity.SportsScore(
                        homeTeam = "Barcelona",
                        awayTeam = "Real Madrid",
                        homeScore = 3,
                        awayScore = 1,
                        clockOrStatus = "78'"
                    )
                )
            }) { Text("Sports") }
        }
    }
}
