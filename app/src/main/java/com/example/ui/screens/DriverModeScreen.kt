package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.ActiveDeliveryStatus
import com.example.data.Driver
import com.example.service.LocationTrackingService
import com.example.ui.components.DeliveryStatusChip
import com.example.ui.components.DriverTelemetryRow
import com.example.ui.components.VehicleAvatar
import com.example.ui.theme.DeliveredGreen
import com.example.ui.theme.DeliveredGreenContainer
import com.example.ui.theme.DeliveredGreenDark

@Composable
fun DriverModeScreen(
    currentUserId: String,
    drivers: List<Driver>,
    activeDriverId: String?,
    companionForwardUrl: String,
    isBusy: Boolean,
    onSelectDriver: (String) -> Unit,
    onMarkDelivered: (Driver) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val trackingState by LocationTrackingService.state.collectAsState()
    var permissionDeniedNote by remember { mutableStateOf(false) }

    val activeDriver = drivers.firstOrNull { it.id == activeDriverId } ?: drivers.firstOrNull()
    val isThisDriverTracking = trackingState.active && trackingState.driverId == activeDriver?.id

    val permissionsToRequest = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted && activeDriver != null) {
            permissionDeniedNote = false
            LocationTrackingService.start(
                context = context,
                userId = currentUserId,
                driverId = activeDriver.id,
                driverCode = activeDriver.driverCode,
                driverName = activeDriver.name,
                forwardUrl = companionForwardUrl
            )
            onNotify("Live GPS tracking started for ${activeDriver.name}.")
        } else {
            permissionDeniedNote = true
            onNotify("Location permission is required to share live GPS.")
        }
    }

    fun startTracking(driver: Driver) {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            permissionDeniedNote = false
            LocationTrackingService.start(
                context = context,
                userId = currentUserId,
                driverId = driver.id,
                driverCode = driver.driverCode,
                driverName = driver.name,
                forwardUrl = companionForwardUrl
            )
            onNotify("Live GPS tracking started for ${driver.name}.")
        } else {
            permissionLauncher.launch(permissionsToRequest)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Driver Mobile Mode",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "No calls needed while riding. Share live GPS and tap once when delivered.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (drivers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "No drivers available yet. Add a driver from the Dispatch or Map screen.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(20.dp),
                    textAlign = TextAlign.Center
                )
            }
            return@Column
        }

        // Driver Profile Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            drivers.forEach { d ->
                FilterChip(
                    selected = activeDriver?.id == d.id,
                    onClick = { onSelectDriver(d.id) },
                    label = { Text(d.name, fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.height(48.dp).testTag("driver_mode_chip_${d.driverCode}")
                )
            }
        }

        val driver = activeDriver ?: return@Column

        // Live GPS Control Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (isThisDriverTracking) DeliveredGreenContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = if (isThisDriverTracking) 2.dp else 1.dp,
                color = if (isThisDriverTracking) DeliveredGreen else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VehicleAvatar(type = driver.parsedVehicleType, trackingActive = isThisDriverTracking || driver.trackingActive)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(driver.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = if (isThisDriverTracking) {
                                "Sharing live GPS • Ping #${trackingState.pingCount}"
                            } else {
                                "GPS sharing paused • ID: ${driver.driverCode}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isThisDriverTracking) DeliveredGreenDark else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DeliveryStatusChip(status = driver.parsedDeliveryStatus)
                }

                DriverTelemetryRow(driver = driver)

                if (permissionDeniedNote) {
                    Text(
                        "Location permission denied. Enable location access in system settings to broadcast GPS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (!trackingState.lastError.isNullOrBlank()) {
                    Text(
                        trackingState.lastError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (!trackingState.lastForwardStatus.isNullOrBlank() && isThisDriverTracking) {
                    Text(
                        "Traccar Bridge: ${trackingState.lastForwardStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isThisDriverTracking) {
                    OutlinedButton(
                        onClick = {
                            LocationTrackingService.stop(context)
                            onNotify("Stopped GPS tracking for ${driver.name}.")
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("stop_gps_button")
                    ) {
                        Icon(Icons.Rounded.GpsOff, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.stop_gps_tracking))
                    }
                } else {
                    Button(
                        onClick = { startTracking(driver) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("start_gps_button")
                    ) {
                        Icon(Icons.Rounded.GpsFixed, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.start_gps_tracking))
                    }
                }
            }
        }

        // Current Assigned Delivery Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Current Delivery",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val hasAssignment = !driver.activePartyName.isNullOrBlank()
                if (!hasAssignment) {
                    Text(
                        text = "Waiting for next delivery assignment from admin.",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    BigAssignmentRow(
                        icon = Icons.Rounded.Storefront,
                        label = "PARTY NAME",
                        value = driver.activePartyName.orEmpty()
                    )
                    BigAssignmentRow(
                        icon = Icons.Rounded.LocationOn,
                        label = "AREA",
                        value = driver.activeArea.orEmpty()
                    )
                    BigAssignmentRow(
                        icon = Icons.Rounded.ReceiptLong,
                        label = "CHALLAN / BILL NO.",
                        value = driver.activeChallanNo.orEmpty()
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    if (driver.parsedDeliveryStatus == ActiveDeliveryStatus.DELIVERED) {
                        Surface(
                            color = DeliveredGreenContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = DeliveredGreenDark,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    "Delivered — Admin Notified",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DeliveredGreenDark,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = { onMarkDelivered(driver) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DeliveredGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                                .testTag("mark_delivered_button")
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.mark_delivered),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BigAssignmentRow(icon: ImageVector, label: String, value: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
