package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FleetRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireOwner(expectedUserId: String): String {
        val currentUid = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to access fleet data.")
        check(currentUid == expectedUserId) { "Signed-in account changed. Please retry." }
        return currentUid
    }

    private fun driversCollection(userId: String) =
        db.collection("users").document(userId).collection("drivers")

    private fun deliveriesCollection(userId: String) =
        db.collection("users").document(userId).collection("deliveries")

    fun observeDrivers(userId: String): Flow<List<Driver>> {
        val path = "users/$userId/drivers"
        return driversCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(Driver::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.name.lowercase() }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == userId) {
                    handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                }
                throw error
            }
    }

    fun observeDeliveries(userId: String): Flow<List<Delivery>> {
        val path = "users/$userId/deliveries"
        return deliveriesCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(Delivery::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.assignedAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == userId) {
                    handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                }
                throw error
            }
    }

    suspend fun seedDefaultDriversIfEmpty(userId: String): Result<Unit> {
        val path = "users/$userId/drivers"
        return try {
            val uid = requireOwner(userId)
            val existing = driversCollection(uid).get().await()
            if (!existing.isEmpty) return Result.success(Unit)

            val batch = db.batch()
            val manojRef = driversCollection(uid).document("manoj")
            val aaryanRef = driversCollection(uid).document("aaryan")

            batch.set(
                manojRef,
                mapOf(
                    "userId" to uid,
                    "driverCode" to "manoj",
                    "name" to "Manoj",
                    "vehicleType" to VehicleType.AUTO.raw,
                    "phoneNote" to "GJ-01 Auto",
                    "latitude" to 23.0365,
                    "longitude" to 72.5611,
                    "speedKmh" to 0.0,
                    "batteryPct" to 100,
                    "trackingActive" to false,
                    "activeDeliveryStatus" to ActiveDeliveryStatus.IDLE.raw,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                aaryanRef,
                mapOf(
                    "userId" to uid,
                    "driverCode" to "aaryan",
                    "name" to "Aaryan",
                    "vehicleType" to VehicleType.TWO_WHEELER.raw,
                    "phoneNote" to "GJ-01 Bike",
                    "latitude" to 23.0258,
                    "longitude" to 72.5074,
                    "speedKmh" to 0.0,
                    "batteryPct" to 100,
                    "trackingActive" to false,
                    "activeDeliveryStatus" to ActiveDeliveryStatus.IDLE.raw,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun addDriver(
        userId: String,
        name: String,
        driverCodeInput: String,
        vehicleType: VehicleType,
        phoneNote: String
    ): Result<String> {
        val cleanName = name.trim()
        val cleanCode = sanitizeDriverCode(driverCodeInput.ifBlank { cleanName })
        val cleanNote = phoneNote.trim().take(40)
        var docPath = "users/$userId/drivers/$cleanCode"
        return try {
            val uid = requireOwner(userId)
            require(cleanName.length in 1..60) { "Driver name must be 1 to 60 characters." }
            require(cleanCode.length in 1..40 && codeRegex.matches(cleanCode)) {
                "Traccar ID must use letters, digits, _ or - (max 40 chars)."
            }
            val docId = "${cleanCode}_${System.currentTimeMillis() % 10000}"
            val docRef = driversCollection(uid).document(docId)
            docPath = docRef.path

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "driverCode" to cleanCode,
                "name" to cleanName,
                "vehicleType" to vehicleType.raw,
                "latitude" to AHMEDABAD_LAT,
                "longitude" to AHMEDABAD_LON,
                "speedKmh" to 0.0,
                "batteryPct" to 100,
                "trackingActive" to false,
                "activeDeliveryStatus" to ActiveDeliveryStatus.IDLE.raw,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanNote.isNotEmpty()) {
                payload["phoneNote"] = cleanNote
            }
            docRef.set(payload).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteDriver(userId: String, driverId: String): Result<Unit> {
        val docPath = "users/$userId/drivers/$driverId"
        return try {
            val uid = requireOwner(userId)
            require(driverId.isNotBlank()) { "Driver ID is required." }
            driversCollection(uid).document(driverId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun assignDelivery(
        userId: String,
        driver: Driver,
        partyName: String,
        area: String,
        challanNo: String
    ): Result<String> {
        val cleanParty = partyName.trim()
        val cleanArea = area.trim()
        val cleanChallan = challanNo.trim()
        var path = "users/$userId/deliveries"
        return try {
            val uid = requireOwner(userId)
            require(driver.id.isNotBlank()) { "Please select a valid driver." }
            require(cleanParty.length in 1..100) { "Party name must be 1 to 100 characters." }
            require(cleanArea.length in 1..100) { "Area must be 1 to 100 characters." }
            require(cleanChallan.length in 1..40) { "Challan/Bill No. must be 1 to 40 characters." }

            val deliveryRef = deliveriesCollection(uid).document()
            val driverRef = driversCollection(uid).document(driver.id)
            path = deliveryRef.path

            val batch = db.batch()
            batch.set(
                deliveryRef,
                mapOf(
                    "userId" to uid,
                    "driverId" to driver.id,
                    "driverName" to driver.name.take(60),
                    "partyName" to cleanParty,
                    "area" to cleanArea,
                    "challanNo" to cleanChallan,
                    "status" to DeliveryStatus.PENDING.raw,
                    "assignedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                driverRef,
                mapOf(
                    "activeDeliveryId" to deliveryRef.id,
                    "activePartyName" to cleanParty,
                    "activeArea" to cleanArea,
                    "activeChallanNo" to cleanChallan,
                    "activeDeliveryStatus" to ActiveDeliveryStatus.PENDING.raw,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(deliveryRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun markDelivered(userId: String, driver: Driver): Result<Unit> {
        val driverPath = "users/$userId/drivers/${driver.id}"
        return try {
            val uid = requireOwner(userId)
            require(driver.id.isNotBlank()) { "Driver ID is missing." }
            val batch = db.batch()
            val deliveryId = driver.activeDeliveryId
            if (!deliveryId.isNullOrBlank()) {
                val deliveryRef = deliveriesCollection(uid).document(deliveryId)
                batch.update(
                    deliveryRef,
                    mapOf(
                        "status" to DeliveryStatus.DELIVERED.raw,
                        "deliveredAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            val driverRef = driversCollection(uid).document(driver.id)
            batch.update(
                driverRef,
                mapOf(
                    "activeDeliveryStatus" to ActiveDeliveryStatus.DELIVERED.raw,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, driverPath)
            Result.failure(e)
        }
    }

    suspend fun updateDriverLocation(
        userId: String,
        driverId: String,
        latitude: Double,
        longitude: Double,
        speedKmh: Double,
        batteryPct: Int,
        trackingActive: Boolean
    ): Result<Unit> {
        val path = "users/$userId/drivers/$driverId"
        return try {
            val uid = requireOwner(userId)
            require(driverId.isNotBlank()) { "Driver ID must not be blank." }
            require(latitude in -90.0..90.0 && longitude in -180.0..180.0) {
                "Coordinates out of valid bounds."
            }
            val safeSpeed = speedKmh.coerceIn(0.0, 300.0)
            val safeBattery = batteryPct.coerceIn(0, 100)

            driversCollection(uid).document(driverId).update(
                mapOf(
                    "latitude" to latitude,
                    "longitude" to longitude,
                    "speedKmh" to safeSpeed,
                    "batteryPct" to safeBattery,
                    "trackingActive" to trackingActive,
                    "lastPingAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setDriverTrackingActive(
        userId: String,
        driverId: String,
        active: Boolean
    ): Result<Unit> {
        val path = "users/$userId/drivers/$driverId"
        return try {
            val uid = requireOwner(userId)
            driversCollection(uid).document(driverId).update(
                mapOf(
                    "trackingActive" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun applyTraccarPing(
        userId: String,
        drivers: List<Driver>,
        ping: TraccarPing
    ): Result<Driver> {
        val matched = drivers.firstOrNull {
            it.driverCode.equals(ping.driverCode, ignoreCase = true) ||
                it.id.equals(ping.driverCode, ignoreCase = true)
        } ?: return Result.failure(
            IllegalArgumentException("No driver found matching Traccar ID '${ping.driverCode}'. Add the driver first.")
        )

        return updateDriverLocation(
            userId = userId,
            driverId = matched.id,
            latitude = ping.latitude,
            longitude = ping.longitude,
            speedKmh = ping.speedKmh,
            batteryPct = ping.batteryPct,
            trackingActive = matched.trackingActive
        ).map { matched }
    }

    companion object {
        private val codeRegex = Regex("^[a-zA-Z0-9_-]+$")

        fun sanitizeDriverCode(input: String): String =
            input.trim().lowercase()
                .replace(Regex("[^a-z0-9_-]+"), "_")
                .trim('_')
                .take(40)
    }
}
