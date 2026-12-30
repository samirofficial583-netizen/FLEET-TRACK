package com.example.ui.components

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ElectricRickshaw
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ActiveDeliveryStatus
import com.example.data.Driver
import com.example.data.FleetRepository
import com.example.data.VehicleType
import com.example.ui.theme.AutoAmber
import com.example.ui.theme.AutoAmberContainer
import com.example.ui.theme.DeliveredGreen
import com.example.ui.theme.DeliveredGreenContainer
import com.example.ui.theme.DeliveredGreenDark
import com.example.ui.theme.DispatchNavy
import com.example.ui.theme.RouteCyan
import com.example.ui.theme.RouteCyanContainer
import com.example.ui.theme.VanViolet
import com.example.ui.theme.VanVioletContainer
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

fun vehicleColor(type: VehicleType): Color = when (type) {
    VehicleType.AUTO -> AutoAmber
    VehicleType.TWO_WHEELER -> RouteCyan
    VehicleType.VAN -> VanViolet
    VehicleType.OTHER -> DispatchNavy
}

fun vehicleContainerColor(type: VehicleType): Color = when (type) {
    VehicleType.AUTO -> AutoAmberContainer
    VehicleType.TWO_WHEELER -> RouteCyanContainer
    VehicleType.VAN -> VanVioletContainer
    VehicleType.OTHER -> Color(0xFFE2E8F0)
}

fun vehicleIcon(type: VehicleType): ImageVector = when (type) {
    VehicleType.AUTO -> Icons.Rounded.ElectricRickshaw
    VehicleType.TWO_WHEELER -> Icons.Rounded.TwoWheeler
    VehicleType.VAN -> Icons.Rounded.LocalShipping
    VehicleType.OTHER -> Icons.Rounded.LocationOn
}

fun formatPingTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "No ping"
    val diffSec = ((System.currentTimeMillis() - timestamp.toDate().time) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 15 -> "Just now"
        diffSec < 60 -> "${diffSec}s ago"
        diffSec < 3600 -> "${diffSec / 60}m ago"
        else -> SimpleDateFormat("hh:mm a", Locale.getDefault()).format(timestamp.toDate())
    }
}

fun formatClockTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "—"
    return SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(timestamp.toDate())
}

@Composable
fun VehicleAvatar(type: VehicleType, trackingActive: Boolean, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(46.dp)) {
        Surface(
            shape = CircleShape,
            color = vehicleColor(type),
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = vehicleIcon(type),
                    contentDescription = type.label,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        if (trackingActive) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .align(Alignment.BottomEnd)
                    .background(Color.White, CircleShape)
                    .padding(2.dp)
                    .background(DeliveredGreen, CircleShape)
            )
        }
    }
}

@Composable
fun DeliveryStatusChip(status: ActiveDeliveryStatus) {
    val (bg, fg, label) = when (status) {
        ActiveDeliveryStatus.PENDING -> Triple(AutoAmberContainer, Color(0xFFB45309), "On Delivery")
        ActiveDeliveryStatus.DELIVERED -> Triple(DeliveredGreenContainer, DeliveredGreenDark, "Delivered")
        ActiveDeliveryStatus.IDLE -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "Idle")
    }
    Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DriverTelemetryRow(driver: Driver) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MiniMetric(
            icon = Icons.Rounded.Speed,
            value = "${"%.1f".format(driver.speedKmh)} km/h",
            modifier = Modifier.weight(1f)
        )
        MiniMetric(
            icon = Icons.Rounded.BatteryChargingFull,
            value = "${driver.batteryPct}%",
            modifier = Modifier.weight(1f)
        )
        MiniMetric(
            icon = Icons.Rounded.Schedule,
            value = formatPingTime(driver.lastPingAt),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MiniMetric(icon: ImageVector, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AddDriverDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onAdd: (name: String, driverCode: String, vehicleType: VehicleType, phoneNote: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var phoneNote by remember { mutableStateOf("") }
    var selectedVehicle by remember { mutableStateOf(VehicleType.TWO_WHEELER) }

    val previewCode = remember(name, code) {
        FleetRepository.sanitizeDriverCode(code.ifBlank { name })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Add Driver / Vehicle", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Driver Name") },
                    placeholder = { Text("e.g., Suresh") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_driver_name_input")
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { if (it.length <= 40) code = it },
                    label = { Text("Traccar Device ID (optional)") },
                    supportingText = {
                        Text(
                            if (previewCode.isNotEmpty()) "ID: $previewCode" else "Auto-generated from name",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_driver_code_input")
                )
                OutlinedTextField(
                    value = phoneNote,
                    onValueChange = { if (it.length <= 40) phoneNote = it },
                    label = { Text("Vehicle Plate / Note") },
                    placeholder = { Text("e.g., GJ-01 AB 1234") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_driver_note_input")
                )
                Text("Vehicle Type", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedVehicle == VehicleType.AUTO,
                        onClick = { selectedVehicle = VehicleType.AUTO },
                        label = { Text("Auto") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = selectedVehicle == VehicleType.TWO_WHEELER,
                        onClick = { selectedVehicle = VehicleType.TWO_WHEELER },
                        label = { Text("2-Whlr") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedVehicle == VehicleType.VAN,
                        onClick = { selectedVehicle = VehicleType.VAN },
                        label = { Text("Van") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = selectedVehicle == VehicleType.OTHER,
                        onClick = { selectedVehicle = VehicleType.OTHER },
                        label = { Text("Other") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(name, previewCode, selectedVehicle, phoneNote) },
                enabled = !isBusy && name.trim().isNotEmpty() && previewCode.isNotEmpty(),
                modifier = Modifier.height(48.dp).testTag("add_driver_confirm_button")
            ) {
                Text("Add Driver")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Cancel")
            }
        }
    )
}
