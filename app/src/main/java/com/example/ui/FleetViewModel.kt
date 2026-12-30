package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Delivery
import com.example.data.Driver
import com.example.data.FleetRepository
import com.example.data.TraccarParser
import com.example.data.TraccarPing
import com.example.data.VehicleType
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class FleetTab(val label: String) {
    MAP("Live Map"),
    DISPATCH("Dispatch"),
    DRIVER("Driver"),
    TRACCAR("Traccar")
}

class FleetViewModel(
    private val repository: FleetRepository,
    val currentUserId: String
) : ViewModel() {

    val driversState: StateFlow<UiState<List<Driver>>> = repository.observeDrivers(currentUserId)
        .map<List<Driver>, UiState<List<Driver>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing drivers", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load drivers"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val deliveriesState: StateFlow<UiState<List<Delivery>>> = repository.observeDeliveries(currentUserId)
        .map<List<Delivery>, UiState<List<Delivery>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing deliveries", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load deliveries"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    private val _selectedTab = MutableStateFlow(FleetTab.MAP)
    val selectedTab: StateFlow<FleetTab> = _selectedTab.asStateFlow()

    private val _focusedDriverId = MutableStateFlow<String?>(null)
    val focusedDriverId: StateFlow<String?> = _focusedDriverId.asStateFlow()

    private val _activeDriverModeId = MutableStateFlow<String?>(null)
    val activeDriverModeId: StateFlow<String?> = _activeDriverModeId.asStateFlow()

    private val _companionForwardUrl = MutableStateFlow("")
    val companionForwardUrl: StateFlow<String> = _companionForwardUrl.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _lastParsedPing = MutableStateFlow<TraccarPing?>(null)
    val lastParsedPing: StateFlow<TraccarPing?> = _lastParsedPing.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            val seedResult = repository.seedDefaultDriversIfEmpty(currentUserId)
            if (seedResult.isFailure) {
                Log.w(TAG, "Seeding warning", seedResult.exceptionOrNull())
            }
        }
    }

    fun selectTab(tab: FleetTab) {
        _selectedTab.value = tab
    }

    fun focusDriverOnMap(driverId: String) {
        _focusedDriverId.value = driverId
        _selectedTab.value = FleetTab.MAP
    }

    fun clearFocusedDriver() {
        _focusedDriverId.value = null
    }

    fun selectDriverModeProfile(driverId: String) {
        _activeDriverModeId.value = driverId
    }

    fun updateCompanionForwardUrl(url: String) {
        _companionForwardUrl.value = url.trim()
    }

    fun addDriver(name: String, driverCode: String, vehicleType: VehicleType, phoneNote: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.addDriver(currentUserId, name, driverCode, vehicleType, phoneNote)
            _isBusy.value = false
            res.onSuccess {
                _messages.tryEmit("Added driver '$name' to fleet.")
                onDone()
            }.onFailure { err ->
                _messages.tryEmit(err.localizedMessage ?: "Could not add driver.")
            }
        }
    }

    fun deleteDriver(driver: Driver) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.deleteDriver(currentUserId, driver.id)
            _isBusy.value = false
            res.onSuccess {
                _messages.tryEmit("Removed ${driver.name} from fleet.")
            }.onFailure { err ->
                _messages.tryEmit(err.localizedMessage ?: "Failed to remove driver.")
            }
        }
    }

    fun assignDelivery(driver: Driver, partyName: String, area: String, challanNo: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.assignDelivery(currentUserId, driver, partyName, area, challanNo)
            _isBusy.value = false
            res.onSuccess {
                _messages.tryEmit("Assigned $challanNo to ${driver.name} ($area).")
                onSuccess()
            }.onFailure { err ->
                _messages.tryEmit(err.localizedMessage ?: "Failed to assign delivery.")
            }
        }
    }

    fun markDelivered(driver: Driver) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.markDelivered(currentUserId, driver)
            _isBusy.value = false
            res.onSuccess {
                _messages.tryEmit("Delivery marked Delivered for ${driver.name}!")
            }.onFailure { err ->
                _messages.tryEmit(err.localizedMessage ?: "Failed to update status.")
            }
        }
    }

    fun ingestTraccarPayload(rawInput: String) {
        val drivers = (driversState.value as? UiState.Success)?.data.orEmpty()
        val parsedResult = TraccarParser.parse(rawInput)
        if (parsedResult.isFailure) {
            _messages.tryEmit(parsedResult.exceptionOrNull()?.message ?: "Invalid Traccar payload.")
            return
        }
        val ping = parsedResult.getOrThrow()
        _lastParsedPing.value = ping
        viewModelScope.launch {
            _isBusy.value = true
            val applyResult = repository.applyTraccarPing(currentUserId, drivers, ping)
            _isBusy.value = false
            applyResult.onSuccess { matched ->
                _messages.tryEmit(
                    "Updated ${matched.name} (${"%.1f".format(ping.speedKmh)} km/h, ${ping.batteryPct}%)."
                )
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Failed to apply Traccar ping.")
            }
        }
    }

    fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    companion object {
        private const val TAG = "FleetViewModel"
        private const val STOP_TIMEOUT_MS = 5000L
    }
}
