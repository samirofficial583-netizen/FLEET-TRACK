package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.Driver
import com.example.data.TraccarPing

@Composable
fun TraccarSettingsScreen(
    userEmail: String?,
    drivers: List<Driver>,
    companionForwardUrl: String,
    lastParsedPing: TraccarPing?,
    isBusy: Boolean,
    onForwardUrlChange: (String) -> Unit,
    onIngestPayload: (String) -> Unit,
    onSignOutClick: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var rawPayload by remember {
        mutableStateOf("?id=manoj&lat=23.0396&lon=72.5660&speed=16&batt=84")
    }
    val windowsRunCommand = "python -m uvicorn main:app --host 0.0.0.0 --port 8000"

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Traccar & Companion Web",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )

        // Traccar Payload Parser / Receiver Tester
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                    Icon(Icons.Rounded.Http, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text("Traccar Payload Receiver", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    "Test OsmAnd query params (?id=...&lat=...&lon=...&speed=...&batt=...), form data, or modern Traccar Client JSON directly into your live map.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            rawPayload = "?id=manoj&lat=23.0396&lon=72.5660&speed=14.5&batt=78"
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Manoj OsmAnd", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            rawPayload = """{"device_id":"aaryan","location":{"coords":{"latitude":23.0125,"longitude":72.5108,"speed":9.2},"battery":{"level":0.64}}}"""
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Aaryan JSON", maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = rawPayload,
                    onValueChange = { rawPayload = it },
                    label = { Text("OsmAnd Query / Form / Traccar JSON") },
                    minLines = 3,
                    maxLines = 6,
                    textStyle = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.fillMaxWidth().testTag("traccar_payload_input")
                )

                Button(
                    onClick = { onIngestPayload(rawPayload) },
                    enabled = !isBusy && rawPayload.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("traccar_apply_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Parse & Update Live Map")
                }

                lastParsedPing?.let { ping ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                "Last parsed: ${ping.sourceFormat}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "id=${ping.driverCode}  lat=${"%.5f".format(ping.latitude)}  lon=${"%.5f".format(ping.longitude)}  ${"%.1f".format(ping.speedKmh)} km/h  ${ping.batteryPct}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        // Optional Companion Server Forwarding
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Optional Traccar Server Forwarding", style = MaterialTheme.typography.titleMedium)
                Text(
                    "When Driver GPS Mode is active, also mirror OsmAnd GET pings to your local Python server (/api/traccar).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = companionForwardUrl,
                    onValueChange = onForwardUrlChange,
                    label = { Text("Server URL (optional)") },
                    placeholder = { Text("http://192.168.1.25:8000") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("traccar_forward_url_input")
                )
            }
        }

        // Companion Python/FastAPI Windows Command
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                    Icon(Icons.Rounded.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Companion Web Server (Windows)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "The repo includes companion-web/main.py and companion-web/index.html (FastAPI + SQLite tracker.db). Install once with: pip install fastapi uvicorn",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = windowsRunCommand,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(windowsRunCommand))
                                onNotify("Copied Windows run command!")
                            }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy run command")
                        }
                    }
                }
                if (drivers.isNotEmpty()) {
                    Text("Configured Traccar Client Device IDs:", style = MaterialTheme.typography.labelMedium)
                    drivers.forEach { d ->
                        Text(
                            "• ${d.name} (${d.parsedVehicleType.label}): ID = ${d.driverCode}  |  Web page: /driver/${d.driverCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Account & Sign Out
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Signed-in Fleet Account", style = MaterialTheme.typography.titleSmall)
                    Text(
                        userEmail ?: "Google Account",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onSignOutClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp).testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sign Out")
                }
            }
        }
    }
}
