package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AssignmentTurnedIn
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AHMEDABAD_AREAS
import com.example.data.ActiveDeliveryStatus
import com.example.data.Delivery
import com.example.data.DeliveryStatus
import com.example.data.Driver
import com.example.ui.components.DeliveryStatusChip
import com.example.ui.components.DriverTelemetryRow
import com.example.ui.components.VehicleAvatar
import com.example.ui.components.formatClockTime
import com.example.ui.theme.AutoAmberContainer
import com.example.ui.theme.DeliveredGreen
import com.example.ui.theme.DeliveredGreenContainer
import com.example.ui.theme.DeliveredGreenDark

@Composable
fun DispatchScreen(
    drivers: List<Driver>,
    deliveries: List<Delivery>,
    isBusy: Boolean,
    onAssignDelivery: (Driver, String, String, String, () -> Unit) -> Unit,
    onMarkDelivered: (Driver) -> Unit,
    onLocateOnMap: (String) -> Unit,
    onAddDriverClick: () -> Unit,
    onDeleteDriver: (Driver) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedDriverId by remember(drivers) {
        mutableStateOf(drivers.firstOrNull()?.id)
    }
    var partyName by remember { mutableStateOf("") }
    var area by remember { mutableStateOf("") }
    var challanNo by remember { mutableStateOf("") }
    var driverToDelete by remember { mutableStateOf<Driver?>(null) }

    val selectedDriver = drivers.firstOrNull { it.id == selectedDriverId } ?: drivers.firstOrNull()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Assign Delivery Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 2.dp,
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
                        Icon(
                            Icons.Rounded.Send,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Assign Delivery",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Text("Select Driver", style = MaterialTheme.typography.labelLarge)
                    if (drivers.isEmpty()) {
                        Text(
                            "Add a driver first before assigning deliveries.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            drivers.forEach { d ->
                                FilterChip(
                                    selected = selectedDriver?.id == d.id,
                                    onClick = { selectedDriverId = d.id },
                                    label = { Text("${d.name} (${d.parsedVehicleType.label.substringBefore(" ")})") },
                                    modifier = Modifier.height(48.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = partyName,
                        onValueChange = { if (it.length <= 100) partyName = it },
                        label = { Text("Party Name") },
                        placeholder = { Text("e.g., Shree Ganesh Traders") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dispatch_party_input")
                    )

                    OutlinedTextField(
                        value = area,
                        onValueChange = { if (it.length <= 100) area = it },
                        label = { Text("Ahmedabad Area") },
                        placeholder = { Text("e.g., Navrangpura / CG Road") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dispatch_area_input")
                    )

                    // Quick Ahmedabad Area Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AHMEDABAD_AREAS.forEach { preset ->
                            FilterChip(
                                selected = area.equals(preset, ignoreCase = true),
                                onClick = { area = preset },
                                label = { Text(preset, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = challanNo,
                        onValueChange = { if (it.length <= 40) challanNo = it },
                        label = { Text("Challan / Bill No.") },
                        placeholder = { Text("e.g., CH-1042") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dispatch_challan_input")
                    )

                    Button(
                        onClick = {
                            val drv = selectedDriver ?: return@Button
                            onAssignDelivery(drv, partyName, area, challanNo) {
                                partyName = ""
                                area = ""
                                challanNo = ""
                            }
                        },
                        enabled = !isBusy && selectedDriver != null &&
                            partyName.trim().isNotEmpty() &&
                            area.trim().isNotEmpty() &&
                            challanNo.trim().isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("dispatch_assign_button")
                    ) {
                        Icon(Icons.Rounded.AssignmentTurnedIn, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Assign to ${selectedDriver?.name ?: "Driver"}",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Live Driver Status Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Driver Status (${drivers.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                OutlinedButton(
                    onClick = onAddDriverClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp).testTag("dispatch_add_driver_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Driver")
                }
            }
        }

        items(drivers, key = { it.id }) { driver ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth().testTag("driver_status_card_${driver.driverCode}")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VehicleAvatar(type = driver.parsedVehicleType, trackingActive = driver.trackingActive)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(driver.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${driver.parsedVehicleType.label} • ${driver.phoneNote.ifBlank { "ID: ${driver.driverCode}" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DeliveryStatusChip(status = driver.parsedDeliveryStatus)
                        IconButton(onClick = { driverToDelete = driver }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove ${driver.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!driver.activePartyName.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    driver.activePartyName.orEmpty(),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "${driver.activeArea.orEmpty()} • Challan #${driver.activeChallanNo.orEmpty()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Text(
                            "Idle — no active delivery assigned.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DriverTelemetryRow(driver = driver)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onLocateOnMap(driver.id) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Show on Map")
                        }
                        if (driver.parsedDeliveryStatus == ActiveDeliveryStatus.PENDING) {
                            Button(
                                onClick = { onMarkDelivered(driver) },
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = DeliveredGreen),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Delivered")
                            }
                        }
                    }
                }
            }
        }

        // Delivery History Log
        if (deliveries.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Recent Deliveries (${deliveries.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(deliveries.take(20), key = { it.id }) { item ->
                val isDone = item.parsedStatus == DeliveryStatus.DELIVERED
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${item.partyName} • ${item.area}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${item.driverName} • #${item.challanNo} • ${formatClockTime(item.deliveredAt ?: item.assignedAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = if (isDone) DeliveredGreenContainer else AutoAmberContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = if (isDone) "Delivered" else "Pending",
                                color = if (isDone) DeliveredGreenDark else Color(0xFFB45309),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    driverToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { driverToDelete = null },
            title = { Text("Remove ${target.name}?") },
            text = { Text("This removes ${target.name} from your live map and fleet list.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDriver(target)
                        driverToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { driverToDelete = null }, modifier = Modifier.height(48.dp)) {
                    Text("Cancel")
                }
            }
        )
    }
}
