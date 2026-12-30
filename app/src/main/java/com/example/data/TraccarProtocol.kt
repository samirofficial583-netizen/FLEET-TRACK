package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class TraccarPing(
    val driverCode: String,
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Double,
    val batteryPct: Int,
    val sourceFormat: String
)

object TraccarParser {
    private val validCodeRegex = Regex("^[a-zA-Z0-9_-]{1,40}$")

    /**
     * Parses any of the 3 Traccar Client formats:
     * 1. OsmAnd GET URL / query string: `?id=manoj&lat=23.03&lon=72.56&speed=12&batt=84` (speed in knots)
     * 2. POST form body: `id=aaryan&lat=...&lon=...&speed=...&batt=...`
     * 3. Modern Traccar Client JSON: `{"device_id":"manoj","location":{"coords":{"latitude":..,"longitude":..,"speed":..},"battery":{"level":0.85}}}` (speed m/s, battery 0..1)
     */
    fun parse(rawInput: String): Result<TraccarPing> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter an OsmAnd query string or Traccar JSON payload."))
        }
        return if (trimmed.startsWith("{")) {
            parseJson(trimmed)
        } else {
            parseQueryOrForm(trimmed)
        }
    }

    private fun parseJson(jsonText: String): Result<TraccarPing> = runCatching {
        val root = JSONObject(jsonText)
        val rawId = root.optString("device_id")
            .ifBlank { root.optString("id") }
            .trim()
        require(validCodeRegex.matches(rawId)) {
            "Invalid or missing device_id (use letters, digits, _ or -)."
        }

        val locationObj = root.optJSONObject("location") ?: root
        val coordsObj = locationObj.optJSONObject("coords") ?: locationObj

        val lat = when {
            coordsObj.has("latitude") -> coordsObj.getDouble("latitude")
            coordsObj.has("lat") -> coordsObj.getDouble("lat")
            else -> throw IllegalArgumentException("Missing latitude in JSON payload.")
        }
        val lon = when {
            coordsObj.has("longitude") -> coordsObj.getDouble("longitude")
            coordsObj.has("lon") -> coordsObj.getDouble("lon")
            else -> throw IllegalArgumentException("Missing longitude in JSON payload.")
        }
        require(lat in -90.0..90.0 && lon in -180.0..180.0) {
            "Coordinates out of range (-90..90, -180..180)."
        }

        // Modern Traccar JSON sends speed in m/s
        val rawSpeedMs = coordsObj.optDouble("speed", 0.0).let { if (it.isNaN() || it < 0) 0.0 else it }
        val speedKmh = (rawSpeedMs * 3.6).coerceIn(0.0, 300.0)

        // Modern Traccar JSON sends battery.level in 0.0..1.0; fallback to batt 0..100
        val batteryPct = when {
            locationObj.optJSONObject("battery")?.has("level") == true -> {
                val lvl = locationObj.getJSONObject("battery").optDouble("level", 1.0)
                if (lvl <= 1.0) (lvl * 100.0).roundToInt() else lvl.roundToInt()
            }
            locationObj.has("batt") -> locationObj.optDouble("batt", 100.0).roundToInt()
            root.has("batt") -> root.optDouble("batt", 100.0).roundToInt()
            else -> 100
        }.coerceIn(0, 100)

        TraccarPing(
            driverCode = rawId.lowercase(),
            latitude = lat,
            longitude = lon,
            speedKmh = (speedKmh * 10.0).roundToInt() / 10.0,
            batteryPct = batteryPct,
            sourceFormat = "Traccar JSON (m/s -> km/h)"
        )
    }

    private fun parseQueryOrForm(raw: String): Result<TraccarPing> = runCatching {
        val queryPart = when {
            raw.contains("?") -> raw.substringAfter("?")
            raw.startsWith("http", ignoreCase = true) -> URI(raw).rawQuery ?: ""
            else -> raw
        }
        val params = mutableMapOf<String, String>()
        queryPart.split("&").forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name()).lowercase()
                val value = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
                params[key] = value
            }
        }

        val rawId = (params["id"] ?: params["device_id"] ?: "").trim()
        require(validCodeRegex.matches(rawId)) {
            "Invalid or missing id parameter (example: id=manoj&lat=23.03&lon=72.56)."
        }

        val lat = (params["lat"] ?: params["latitude"])?.toDoubleOrNull()
            ?: throw IllegalArgumentException("Missing valid lat parameter.")
        val lon = (params["lon"] ?: params["longitude"])?.toDoubleOrNull()
            ?: throw IllegalArgumentException("Missing valid lon parameter.")
        require(lat in -90.0..90.0 && lon in -180.0..180.0) {
            "Coordinates out of range (-90..90, -180..180)."
        }

        // OsmAnd protocol sends speed in knots
        val rawSpeedKnots = params["speed"]?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val speedKmh = (rawSpeedKnots * 1.852).coerceIn(0.0, 300.0)
        val batteryPct = (params["batt"] ?: params["battery"])?.toDoubleOrNull()?.roundToInt()?.coerceIn(0, 100) ?: 100

        TraccarPing(
            driverCode = rawId.lowercase(),
            latitude = lat,
            longitude = lon,
            speedKmh = (speedKmh * 10.0).roundToInt() / 10.0,
            batteryPct = batteryPct,
            sourceFormat = "OsmAnd Query / Form (knots -> km/h)"
        )
    }
}

object TraccarForwarder {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun sendOsmAndPing(
        baseServerUrl: String,
        driverCode: String,
        latitude: Double,
        longitude: Double,
        speedKmh: Double,
        batteryPct: Int
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseServerUrl.trim().trimEnd('/')
            require(cleanBase.startsWith("http://") || cleanBase.startsWith("https://")) {
                "Server URL must start with http:// or https://"
            }
            val endpoint = if (cleanBase.endsWith("/api/traccar")) cleanBase else "$cleanBase/api/traccar"
            val speedKnots = speedKmh / 1.852
            val encodedId = URLEncoder.encode(driverCode, StandardCharsets.UTF_8.name())
            val url = "$endpoint?id=$encodedId&lat=$latitude&lon=$longitude&speed=${"%.2f".format(speedKnots)}&batt=$batteryPct"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Server responded HTTP ${response.code}")
                }
                response.code
            }
        }
    }
}
