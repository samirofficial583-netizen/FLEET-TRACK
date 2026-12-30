package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.FleetRepository
import com.example.data.TraccarForwarder
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class TrackingServiceState(
    val active: Boolean = false,
    val driverId: String? = null,
    val driverCode: String? = null,
    val driverName: String? = null,
    val lastLatitude: Double? = null,
    val lastLongitude: Double? = null,
    val lastSpeedKmh: Double = 0.0,
    val lastBatteryPct: Int = 100,
    val pingCount: Int = 0,
    val lastError: String? = null,
    val lastForwardStatus: String? = null
)

class LocationTrackingService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var repository: FleetRepository

    private var userId: String? = null
    private var driverId: String? = null
    private var driverCode: String? = null
    private var driverName: String? = null
    private var forwardUrl: String? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            handleLocationUpdate(location)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        repository = FleetRepository(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTrackingAndSelf()
            return START_NOT_STICKY
        }

        val uid = intent?.getStringExtra(EXTRA_USER_ID)
        val drvId = intent?.getStringExtra(EXTRA_DRIVER_ID)
        val drvCode = intent?.getStringExtra(EXTRA_DRIVER_CODE)
        val drvName = intent?.getStringExtra(EXTRA_DRIVER_NAME) ?: "Driver"
        val fwd = intent?.getStringExtra(EXTRA_FORWARD_URL)?.takeIf { it.isNotBlank() }

        if (uid.isNullOrBlank() || drvId.isNullOrBlank() || drvCode.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        userId = uid
        driverId = drvId
        driverCode = drvCode
        driverName = drvName
        forwardUrl = fwd

        val notification = buildNotification(drvName, "Starting live GPS sharing...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (!hasLocationPermission()) {
            _state.value = _state.value.copy(
                active = false,
                lastError = "Location permission missing. Grant location access to share live GPS."
            )
            stopSelf()
            return START_NOT_STICKY
        }

        _state.value = TrackingServiceState(
            active = true,
            driverId = drvId,
            driverCode = drvCode,
            driverName = drvName,
            lastBatteryPct = readBatteryPercentage()
        )

        serviceScope.launch {
            repository.setDriverTrackingActive(uid, drvId, true)
        }

        startLocationUpdates()
        return START_STICKY
    }

    private fun startLocationUpdates() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
            .setMinUpdateIntervalMillis(3_000L)
            .setWaitForAccurateLocation(false)
            .build()
        try {
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) handleLocationUpdate(loc)
            }
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission revoked", e)
            _state.value = _state.value.copy(active = false, lastError = "Location permission denied.")
            stopTrackingAndSelf()
        }
    }

    private fun handleLocationUpdate(location: Location) {
        val uid = userId ?: return
        val drvId = driverId ?: return
        val drvCode = driverCode ?: return
        val drvName = driverName ?: "Driver"

        val speedKmh = if (location.hasSpeed()) {
            ((location.speed * 3.6) * 10.0).roundToInt() / 10.0
        } else 0.0
        val batteryPct = readBatteryPercentage()

        val current = _state.value
        _state.value = current.copy(
            active = true,
            lastLatitude = location.latitude,
            lastLongitude = location.longitude,
            lastSpeedKmh = speedKmh,
            lastBatteryPct = batteryPct,
            pingCount = current.pingCount + 1,
            lastError = null
        )

        val notification = buildNotification(
            drvName,
            "Speed ${"%.0f".format(speedKmh)} km/h • Battery $batteryPct% • Ping #${current.pingCount + 1}"
        )
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, notification)

        serviceScope.launch {
            val res = repository.updateDriverLocation(
                userId = uid,
                driverId = drvId,
                latitude = location.latitude,
                longitude = location.longitude,
                speedKmh = speedKmh,
                batteryPct = batteryPct,
                trackingActive = true
            )
            if (res.isFailure) {
                _state.value = _state.value.copy(
                    lastError = res.exceptionOrNull()?.localizedMessage ?: "Failed to sync GPS ping"
                )
            }

            val url = forwardUrl
            if (!url.isNullOrBlank()) {
                val fwdResult = TraccarForwarder.sendOsmAndPing(
                    baseServerUrl = url,
                    driverCode = drvCode,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    speedKmh = speedKmh,
                    batteryPct = batteryPct
                )
                _state.value = _state.value.copy(
                    lastForwardStatus = if (fwdResult.isSuccess) {
                        "Forwarded HTTP ${fwdResult.getOrNull()}"
                    } else {
                        "Forward failed: ${fwdResult.exceptionOrNull()?.message}"
                    }
                )
            }
        }
    }

    private fun readBatteryPercentage(): Int {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
        } else 100
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    private fun stopTrackingAndSelf() {
        try {
            fusedClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {
        }
        val uid = userId
        val drvId = driverId
        if (!uid.isNullOrBlank() && !drvId.isNullOrBlank()) {
            serviceScope.launch {
                repository.setDriverTrackingActive(uid, drvId, false)
            }
        }
        _state.value = _state.value.copy(active = false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_tracking),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live GPS sharing status for active delivery drivers."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(driverName: String, text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LocationTrackingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("FleetTrack • $driverName")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    override fun onDestroy() {
        try {
            fusedClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "LocationTrackingSvc"
        private const val CHANNEL_ID = "fleettrack_gps_channel"
        private const val NOTIFICATION_ID = 2042
        private const val ACTION_STOP = "com.example.action.STOP_TRACKING"
        private const val EXTRA_USER_ID = "user_id"
        private const val EXTRA_DRIVER_ID = "driver_id"
        private const val EXTRA_DRIVER_CODE = "driver_code"
        private const val EXTRA_DRIVER_NAME = "driver_name"
        private const val EXTRA_FORWARD_URL = "forward_url"

        private val _state = MutableStateFlow(TrackingServiceState())
        val state: StateFlow<TrackingServiceState> = _state.asStateFlow()

        fun start(
            context: Context,
            userId: String,
            driverId: String,
            driverCode: String,
            driverName: String,
            forwardUrl: String
        ) {
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                putExtra(EXTRA_USER_ID, userId)
                putExtra(EXTRA_DRIVER_ID, driverId)
                putExtra(EXTRA_DRIVER_CODE, driverCode)
                putExtra(EXTRA_DRIVER_NAME, driverName)
                putExtra(EXTRA_FORWARD_URL, forwardUrl)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
