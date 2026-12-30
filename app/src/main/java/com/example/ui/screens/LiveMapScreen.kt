package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.Driver
import com.example.ui.components.DeliveryStatusChip
import com.example.ui.components.DriverTelemetryRow
import com.example.ui.components.VehicleAvatar
import com.example.ui.components.formatPingTime
import com.example.ui.theme.DeliveredGreen
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

private class MapJsBridge(
    private val onMarkerClick: (String) -> Unit
) {
    @JavascriptInterface
    fun onDriverSelected(driverId: String) {
        onMarkerClick(driverId)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveMapScreen(
    drivers: List<Driver>,
    focusedDriverId: String?,
    onFocusConsumed: () -> Unit,
    onAddDriverClick: () -> Unit,
    onQuickDispatchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    var selectedDriverId by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    // 5-second freshness heartbeat for relative ping timestamps
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000L)
            refreshTick++
        }
    }

    val driversJson = remember(drivers, refreshTick) {
        JSONArray().apply {
            drivers.forEach { d ->
                put(
                    JSONObject().apply {
                        put("id", d.id)
                        put("name", d.name)
                        put("vehicleType", d.vehicleType)
                        put("lat", d.latitude)
                        put("lon", d.longitude)
                        put("speedKmh", d.speedKmh)
                        put("batteryPct", d.batteryPct)
                        put("trackingActive", d.trackingActive)
                        put("partyName", d.activePartyName.orEmpty())
                        put("area", d.activeArea.orEmpty())
                        put("challanNo", d.activeChallanNo.orEmpty())
                        put("status", d.activeDeliveryStatus)
                        put("lastPing", formatPingTime(d.lastPingAt))
                    }
                )
            }
        }.toString()
    }

    LaunchedEffect(mapReady, driversJson) {
        if (mapReady) {
            val escaped = JSONObject.quote(driversJson)
            webViewRef?.evaluateJavascript("window.updateDrivers($escaped);", null)
        }
    }

    LaunchedEffect(mapReady, focusedDriverId) {
        if (mapReady && !focusedDriverId.isNullOrBlank()) {
            selectedDriverId = focusedDriverId
            val escapedId = JSONObject.quote(focusedDriverId)
            webViewRef?.evaluateJavascript("window.focusDriver($escapedId);", null)
            onFocusConsumed()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize().testTag("live_map_webview"),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    webChromeClient = WebChromeClient()
                    addJavascriptInterface(
                        MapJsBridge { id ->
                            post { selectedDriverId = id }
                        },
                        "FleetBridge"
                    )
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            mapReady = true
                        }
                    }
                    loadUrl("file:///android_asset/ahmedabad_map.html")
                    webViewRef = this
                }
            }
        )

        // Top Live Status Pill
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = 12.dp, end = 76.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = DeliveredGreen,
                    modifier = Modifier.size(9.dp)
                ) {}
                val activeCount = drivers.count { it.trackingActive }
                Text(
                    text = "Ahmedabad • ${drivers.size} drivers • $activeCount GPS live",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Right-side Map Controls
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { webViewRef?.evaluateJavascript("window.fitAllDrivers();", null) },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp).testTag("map_fit_all_button")
            ) {
                Icon(Icons.Rounded.FitScreen, contentDescription = "Fit all drivers")
            }
            SmallFloatingActionButton(
                onClick = { webViewRef?.evaluateJavascript("window.resetAhmedabadView();", null) },
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp).testTag("map_center_ahmedabad_button")
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = "Center on Ahmedabad")
            }
            FloatingActionButton(
                onClick = onAddDriverClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(48.dp).testTag("map_add_driver_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add driver")
            }
        }

        // Bottom Driver Carousel
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            if (drivers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shadowElevation = 6.dp,
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("No drivers on map yet", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Add a driver or wait for Manoj & Aaryan to sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onAddDriverClick) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add driver")
                        }
                    }
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(drivers, key = { it.id }) { driver ->
                        val isSelected = selectedDriverId == driver.id
                        MapDriverCard(
                            driver = driver,
                            isSelected = isSelected,
                            onClick = {
                                selectedDriverId = driver.id
                                if (mapReady) {
                                    val escapedId = JSONObject.quote(driver.id)
                                    webViewRef?.evaluateJavascript("window.focusDriver($escapedId);", null)
                                }
                            },
                            onAssignClick = onQuickDispatchClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapDriverCard(
    driver: Driver,
    isSelected: Boolean,
    onClick: () -> Unit,
    onAssignClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        },
        border = androidx.compose.foundation.BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
        ),
        shadowElevation = if (isSelected) 10.dp else 4.dp,
        modifier = Modifier
            .width(276.dp)
            .clickable(onClick = onClick)
            .testTag("map_driver_card_${driver.driverCode}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                VehicleAvatar(type = driver.parsedVehicleType, trackingActive = driver.trackingActive)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = driver.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${driver.parsedVehicleType.label} • ID: ${driver.driverCode}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DeliveryStatusChip(status = driver.parsedDeliveryStatus)
            }

            Spacer(modifier = Modifier.height(8.dp))

            val party = driver.activePartyName
            val area = driver.activeArea
            val challan = driver.activeChallanNo
            if (!party.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$party • ${area.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!challan.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "#$challan",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            } else {
                Text(
                    text = "No active delivery • Tap Dispatch to assign",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onAssignClick)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            DriverTelemetryRow(driver = driver)
        }
    }
}
