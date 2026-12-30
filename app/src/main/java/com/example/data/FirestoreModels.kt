package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val AHMEDABAD_LAT = 23.0225
const val AHMEDABAD_LON = 72.5714

val AHMEDABAD_AREAS = listOf(
    "CG Road",
    "SG Highway",
    "Navrangpura",
    "Satellite",
    "Maninagar",
    "Bopal",
    "Ashram Road",
    "Vastrapur",
    "Naroda",
    "Vatva"
)

enum class VehicleType(val raw: String, val label: String) {
    AUTO("auto", "Auto Rickshaw"),
    TWO_WHEELER("two_wheeler", "Two-Wheeler"),
    VAN("van", "Cargo Van"),
    OTHER("other", "Other Vehicle");

    companion object {
        fun fromRaw(raw: String?): VehicleType =
            entries.firstOrNull { it.raw == raw } ?: OTHER
    }
}

enum class ActiveDeliveryStatus(val raw: String, val label: String) {
    IDLE("idle", "Idle"),
    PENDING("pending", "On Delivery"),
    DELIVERED("delivered", "Delivered");

    companion object {
        fun fromRaw(raw: String?): ActiveDeliveryStatus =
            entries.firstOrNull { it.raw == raw } ?: IDLE
    }
}

enum class DeliveryStatus(val raw: String, val label: String) {
    PENDING("pending", "Pending"),
    DELIVERED("delivered", "Delivered");

    companion object {
        fun fromRaw(raw: String?): DeliveryStatus =
            entries.firstOrNull { it.raw == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class Driver(
    @DocumentId val id: String = "",
    val userId: String = "",
    val driverCode: String = "",
    val name: String = "",
    val vehicleType: String = VehicleType.AUTO.raw,
    val phoneNote: String = "",
    val latitude: Double = AHMEDABAD_LAT,
    val longitude: Double = AHMEDABAD_LON,
    val speedKmh: Double = 0.0,
    val batteryPct: Int = 100,
    val trackingActive: Boolean = false,
    val activeDeliveryId: String? = null,
    val activePartyName: String? = null,
    val activeArea: String? = null,
    val activeChallanNo: String? = null,
    val activeDeliveryStatus: String = ActiveDeliveryStatus.IDLE.raw,
    @ServerTimestamp val lastPingAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedVehicleType: VehicleType
        get() = VehicleType.fromRaw(vehicleType)

    val parsedDeliveryStatus: ActiveDeliveryStatus
        get() = ActiveDeliveryStatus.fromRaw(activeDeliveryStatus)
}

@Keep
@IgnoreExtraProperties
data class Delivery(
    @DocumentId val id: String = "",
    val userId: String = "",
    val driverId: String = "",
    val driverName: String = "",
    val partyName: String = "",
    val area: String = "",
    val challanNo: String = "",
    val status: String = DeliveryStatus.PENDING.raw,
    @ServerTimestamp val assignedAt: Timestamp? = null,
    @ServerTimestamp val deliveredAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: DeliveryStatus
        get() = DeliveryStatus.fromRaw(status)
}
