package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.FleetRepository
import com.example.ui.FleetTab
import com.example.ui.FleetViewModel
import com.example.ui.UiState
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.components.AddDriverDialog
import com.example.ui.screens.DispatchScreen
import com.example.ui.screens.DriverModeScreen
import com.example.ui.screens.LiveMapScreen
import com.example.ui.screens.TraccarSettingsScreen
import com.example.ui.theme.FleetTrackTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FleetTrackTheme {
                AppNavigation()
            }
        }
    }
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
private fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            FleetAppShell(
                currentUserId = user.uid,
                userEmail = user.email
            )
        }
    }
}

private fun tabIcon(tab: FleetTab): ImageVector = when (tab) {
    FleetTab.MAP -> Icons.Rounded.Map
    FleetTab.DISPATCH -> Icons.Rounded.Assignment
    FleetTab.DRIVER -> Icons.Rounded.DirectionsBike
    FleetTab.TRACCAR -> Icons.Rounded.SettingsInputAntenna
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FleetAppShell(
    currentUserId: String,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: FleetViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                FleetViewModel(FleetRepository(db), currentUserId)
            }
        }
    )

    val driversState by viewModel.driversState.collectAsStateWithLifecycle()
    val deliveriesState by viewModel.deliveriesState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val focusedDriverId by viewModel.focusedDriverId.collectAsStateWithLifecycle()
    val activeDriverModeId by viewModel.activeDriverModeId.collectAsStateWithLifecycle()
    val companionForwardUrl by viewModel.companionForwardUrl.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val lastParsedPing by viewModel.lastParsedPing.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showAddDriverDialog by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Back handler on secondary tabs returns to Live Map
    BackHandler(enabled = selectedTab != FleetTab.MAP) {
        viewModel.selectTab(FleetTab.MAP)
    }

    val drivers = (driversState as? UiState.Success)?.data.orEmpty()
    val deliveries = (deliveriesState as? UiState.Success)?.data.orEmpty()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (selectedTab != FleetTab.MAP || isExpanded) {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Ahmedabad Dispatch • ${drivers.size} vehicles",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                }
            },
            bottomBar = {
                if (!isExpanded) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        FleetTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        FleetTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(tabIcon(tab), contentDescription = tab.label)
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (val ds = driversState) {
                        UiState.Loading -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(36.dp))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Connecting to live fleet...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is UiState.Error -> {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp)
                            ) {
                                Text(
                                    text = ds.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                        is UiState.Success -> {
                            Crossfade(targetState = selectedTab, label = "fleet_tab") { tab ->
                                when (tab) {
                                    FleetTab.MAP -> {
                                        if (isExpanded) {
                                            Row(modifier = Modifier.fillMaxSize()) {
                                                LiveMapScreen(
                                                    drivers = drivers,
                                                    focusedDriverId = focusedDriverId,
                                                    onFocusConsumed = viewModel::clearFocusedDriver,
                                                    onAddDriverClick = { showAddDriverDialog = true },
                                                    onQuickDispatchClick = { viewModel.selectTab(FleetTab.DISPATCH) },
                                                    modifier = Modifier.weight(1.35f).fillMaxHeight()
                                                )
                                                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                                DispatchScreen(
                                                    drivers = drivers,
                                                    deliveries = deliveries,
                                                    isBusy = isBusy,
                                                    onAssignDelivery = viewModel::assignDelivery,
                                                    onMarkDelivered = viewModel::markDelivered,
                                                    onLocateOnMap = viewModel::focusDriverOnMap,
                                                    onAddDriverClick = { showAddDriverDialog = true },
                                                    onDeleteDriver = viewModel::deleteDriver,
                                                    modifier = Modifier.width(380.dp).fillMaxHeight()
                                                )
                                            }
                                        } else {
                                            LiveMapScreen(
                                                drivers = drivers,
                                                focusedDriverId = focusedDriverId,
                                                onFocusConsumed = viewModel::clearFocusedDriver,
                                                onAddDriverClick = { showAddDriverDialog = true },
                                                onQuickDispatchClick = { viewModel.selectTab(FleetTab.DISPATCH) }
                                            )
                                        }
                                    }
                                    FleetTab.DISPATCH -> DispatchScreen(
                                        drivers = drivers,
                                        deliveries = deliveries,
                                        isBusy = isBusy,
                                        onAssignDelivery = viewModel::assignDelivery,
                                        onMarkDelivered = viewModel::markDelivered,
                                        onLocateOnMap = viewModel::focusDriverOnMap,
                                        onAddDriverClick = { showAddDriverDialog = true },
                                        onDeleteDriver = viewModel::deleteDriver
                                    )
                                    FleetTab.DRIVER -> DriverModeScreen(
                                        currentUserId = currentUserId,
                                        drivers = drivers,
                                        activeDriverId = activeDriverModeId,
                                        companionForwardUrl = companionForwardUrl,
                                        isBusy = isBusy,
                                        onSelectDriver = viewModel::selectDriverModeProfile,
                                        onMarkDelivered = viewModel::markDelivered,
                                        onNotify = viewModel::emitMessage
                                    )
                                    FleetTab.TRACCAR -> TraccarSettingsScreen(
                                        userEmail = userEmail,
                                        drivers = drivers,
                                        companionForwardUrl = companionForwardUrl,
                                        lastParsedPing = lastParsedPing,
                                        isBusy = isBusy,
                                        onForwardUrlChange = viewModel::updateCompanionForwardUrl,
                                        onIngestPayload = viewModel::ingestTraccarPayload,
                                        onSignOutClick = {
                                            signOut(credentialManager = credentialManager, scope = scope)
                                        },
                                        onNotify = viewModel::emitMessage
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDriverDialog) {
        AddDriverDialog(
            isBusy = isBusy,
            onDismiss = { showAddDriverDialog = false },
            onAdd = { name, code, type, note ->
                viewModel.addDriver(name, code, type, note) {
                    showAddDriverDialog = false
                }
            }
        )
    }
}
