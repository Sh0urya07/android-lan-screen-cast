package com.lancast.screenbroadcaster.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lancast.screenbroadcaster.model.AudioMode
import com.lancast.screenbroadcaster.model.BroadcastConfig
import com.lancast.screenbroadcaster.model.BroadcastState
import com.lancast.screenbroadcaster.model.StreamImageFormat
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    state: BroadcastState,
    config: BroadcastConfig,
    portText: String,
    remoteControlEnabled: Boolean,
    onPortTextChange: (String) -> Unit,
    onConfigChange: (BroadcastConfig) -> Unit,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onShareUrl: (String) -> Unit,
    onRefreshNetwork: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val activePort = if (state.isStreaming) state.port else config.sanitizedPort
    val displayUrls = state.lanAddresses.map { "http://$it:$activePort" }
    val primaryUrl = displayUrls.firstOrNull()
    val qrBitmap = remember(primaryUrl, state.isStreaming) {
        if (state.isStreaming && primaryUrl != null) {
            QrCodeGenerator.generate(primaryUrl, 360)
        } else {
            null
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "LAN Screen Cast",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Stream your screen to any browser on Wi-Fi",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefreshNetwork) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Wi-Fi IP")
                }
            }

            // Status & URL Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.isStreaming) Color(0xFF22C55E) else Color(0xFFF59E0B)
                                )
                        )
                        Text(
                            text = if (state.isStreaming) "Broadcasting Live" else "Ready to Broadcast",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (state.isStreaming && state.pinEnabled) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "PIN Protected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    if (primaryUrl != null) {
                        Text(
                            text = if (state.isStreaming) {
                                "Open this webpage on any device on your Wi-Fi:"
                            } else {
                                "Your webpage URL when started:"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = primaryUrl,
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onCopyUrl(primaryUrl) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy URL")
                            }
                            OutlinedButton(
                                onClick = { onShareUrl(primaryUrl) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share")
                            }
                        }

                        if (displayUrls.size > 1) {
                            Text(
                                text = "Other LAN interfaces: ${displayUrls.drop(1).joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Wifi,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "No Wi-Fi or Hotspot IP found. Connect to Wi-Fi or enable Hotspot, then tap Refresh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (state.isStreaming) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatPill("Viewers", state.viewerCount.toString())
                            StatPill(
                                "Resolution",
                                if (state.captureWidth > 0) "${state.captureWidth}×${state.captureHeight}" else "--"
                            )
                            StatPill("FPS", "${state.actualFps}")
                            StatPill("Audio", if (state.audioEnabled) state.audioMode.label else "Off")
                        }
                    }

                    if (qrBitmap != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(Modifier.height(4.dp))
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Scan QR to open broadcast webpage",
                                modifier = Modifier
                                    .size(180.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .padding(8.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Scan QR code to open viewer",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    state.errorMessage?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Start / Stop Button
            Button(
                onClick = if (state.isStreaming) onStopClick else onStartClick,
                colors = if (state.isStreaming) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Icon(
                    imageVector = if (state.isStreaming) Icons.Default.Stop else Icons.Default.Cast,
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.isStreaming) "Stop Broadcast" else "Start Broadcast",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Stream Settings Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Stream Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (state.isStreaming) {
                        Text(
                            text = "Stop the current broadcast to change stream settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text("Quality Preset", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = config.scalePercent == 100 && config.imageFormat == StreamImageFormat.JPEG && config.jpegQuality >= 95,
                            onClick = {
                                if (!state.isStreaming) {
                                    onConfigChange(
                                        config.copy(
                                            scalePercent = 100,
                                            jpegQuality = 98,
                                            targetFps = 30,
                                            imageFormat = StreamImageFormat.JPEG
                                        )
                                    )
                                }
                            },
                            enabled = !state.isStreaming,
                            label = { Text("Ultra Crisp") }
                        )
                        FilterChip(
                            selected = config.scalePercent == 100 && config.imageFormat == StreamImageFormat.PNG,
                            onClick = {
                                if (!state.isStreaming) {
                                    onConfigChange(
                                        config.copy(
                                            scalePercent = 100,
                                            targetFps = 15,
                                            imageFormat = StreamImageFormat.PNG
                                        )
                                    )
                                }
                            },
                            enabled = !state.isStreaming,
                            label = { Text("Lossless PNG") }
                        )
                        FilterChip(
                            selected = config.scalePercent == 75 && config.imageFormat == StreamImageFormat.JPEG,
                            onClick = {
                                if (!state.isStreaming) {
                                    onConfigChange(
                                        config.copy(
                                            scalePercent = 75,
                                            jpegQuality = 80,
                                            targetFps = 20,
                                            imageFormat = StreamImageFormat.JPEG
                                        )
                                    )
                                }
                            },
                            enabled = !state.isStreaming,
                            label = { Text("Balanced") }
                        )
                    }

                    Text("Audio Source", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioMode.entries.forEach { mode ->
                            FilterChip(
                                selected = config.audioMode == mode,
                                onClick = { if (!state.isStreaming) onConfigChange(config.copy(audioMode = mode)) },
                                enabled = !state.isStreaming,
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    Text("Resolution Scale", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(50 to "50% (Fast)", 75 to "75% (Balanced)", 100 to "100% (Native)").forEach { (pct, label) ->
                            FilterChip(
                                selected = config.scalePercent == pct,
                                onClick = { if (!state.isStreaming) onConfigChange(config.copy(scalePercent = pct)) },
                                enabled = !state.isStreaming,
                                label = { Text(label) }
                            )
                        }
                    }

                    Text("Image Encoding", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StreamImageFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = config.imageFormat == fmt,
                                onClick = { if (!state.isStreaming) onConfigChange(config.copy(imageFormat = fmt)) },
                                enabled = !state.isStreaming,
                                label = { Text(fmt.label) }
                            )
                        }
                    }

                    Text("Target Frame Rate", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 15, 20, 30).forEach { fps ->
                            FilterChip(
                                selected = config.targetFps == fps,
                                onClick = { if (!state.isStreaming) onConfigChange(config.copy(targetFps = fps)) },
                                enabled = !state.isStreaming,
                                label = { Text("$fps FPS") }
                            )
                        }
                    }

                    if (config.imageFormat == StreamImageFormat.JPEG) {
                        Column {
                            Text(
                                text = "JPEG Quality: ${config.jpegQuality}%",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = config.jpegQuality.toFloat(),
                                onValueChange = { value ->
                                    if (!state.isStreaming) {
                                        onConfigChange(config.copy(jpegQuality = value.roundToInt()))
                                    }
                                },
                                valueRange = 35f..100f,
                                enabled = !state.isStreaming
                            )
                        }
                    } else {
                        Text(
                            text = "Lossless PNG uses zero compression artifacts (higher Wi-Fi bandwidth).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { raw ->
                                if (!state.isStreaming) {
                                    val digits = raw.filter { it.isDigit() }.take(5)
                                    onPortTextChange(digits)
                                    digits.toIntOrNull()?.let { parsed ->
                                        onConfigChange(config.copy(port = parsed))
                                    }
                                }
                            },
                            enabled = !state.isStreaming,
                            label = { Text("HTTP Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )

                        OutlinedTextField(
                            value = config.pinCode,
                            onValueChange = { raw ->
                                if (!state.isStreaming) {
                                    onConfigChange(config.copy(pinCode = raw.take(8)))
                                }
                            },
                            enabled = !state.isStreaming,
                            label = { Text("Optional PIN") },
                            placeholder = { Text("None") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Remote Control Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (remoteControlEnabled) Color(0xFF22C55E) else Color(0xFF64748B)
                                )
                        )
                        Text(
                            text = if (remoteControlEnabled) {
                                "Remote Control: Active"
                            } else {
                                "Remote Control: Off"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Text(
                        text = if (remoteControlEnabled) {
                            "You can click, swipe, scroll, type, and use Back/Home directly from the laptop webpage."
                        } else {
                            "Enable \"LAN Screen Cast Remote Control\" in Accessibility Settings to control your phone from the browser. On Android 13+, if the toggle is grayed out, tap App Info → ⋮ (top right) → Allow restricted settings first."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenAccessibilitySettings,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (remoteControlEnabled) "Accessibility Settings" else "Enable Remote Control")
                        }
                        if (!remoteControlEnabled) {
                            OutlinedButton(
                                onClick = onOpenAppInfo
                            ) {
                                Text("App Info")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
