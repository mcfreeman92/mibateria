package com.mibateria.app.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mibateria.app.R
import com.mibateria.app.ble.ConnectionState
import com.mibateria.app.ui.screens.CloudScreen
import com.mibateria.app.ui.screens.ControlScreen
import com.mibateria.app.ui.screens.DashboardScreen
import com.mibateria.app.ui.screens.DeviceListScreen
import com.mibateria.app.ui.screens.HistoryScreen
import com.mibateria.app.ui.screens.ParametersScreen
import com.mibateria.app.ui.screens.ReadOnlyScreen
import com.mibateria.app.ui.screens.SettingsActions
import com.mibateria.app.ui.screens.SettingsScreen
import com.mibateria.app.ui.screens.SettingsState

private enum class Tab(val label: Int, val icon: ImageVector) {
    History(R.string.nav_history, Icons.Filled.DateRange),
    Control(R.string.nav_control, Icons.Filled.Build),
    RealTime(R.string.nav_realtime, Icons.Filled.Home),
    Parameters(R.string.nav_parameters, Icons.Filled.Notifications),
    Settings(R.string.nav_settings, Icons.Filled.Settings),
}

private fun requiredPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }

private fun hasPermissions(context: Context) =
    requiredPermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

private fun bluetoothEnabled(context: Context) =
    (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled == true

@Composable
fun AppRoot(vm: BatteryViewModel, cloud: CloudViewModel) {
    val context = LocalContext.current
    val connection by vm.connection.collectAsStateWithLifecycle()
    val device by vm.device.collectAsStateWithLifecycle()
    val battery by vm.battery.collectAsStateWithLifecycle()
    val cells by vm.cells.collectAsStateWithLifecycle()
    val hardware by vm.hardwareVersion.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val devices by vm.scanResults.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val cloudBatteryId by vm.cloudBatteryId.collectAsStateWithLifecycle(null)
    val unit by vm.temperatureUnit.collectAsStateWithLifecycle()
    val refresh by vm.refreshSeconds.collectAsStateWithLifecycle()
    val isDemo by vm.isDemo.collectAsStateWithLifecycle()
    val isRemote by vm.isRemote.collectAsStateWithLifecycle()
    val recovering by cloud.recovering.collectAsStateWithLifecycle()
    val linkFailed by cloud.linkFailed.collectAsStateWithLifecycle()
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val backgroundMonitoring by vm.backgroundMonitoring.collectAsStateWithLifecycle()
    val showPower by vm.showPowerInNotification.collectAsStateWithLifecycle()
    val alertConfig by vm.alertConfig.collectAsStateWithLifecycle()
    val calibration by vm.calibration.collectAsStateWithLifecycle()

    var permissionsGranted by remember { mutableStateOf(hasPermissions(context)) }
    var btEnabled by remember { mutableStateOf(bluetoothEnabled(context)) }
    var showDevices by rememberSaveable { mutableStateOf(false) }
    var showCloud by rememberSaveable { mutableStateOf(false) }
    // A link from an account e-mail opens the account screen, where its outcome is shown.
    LaunchedEffect(recovering, linkFailed) { if (recovering || linkFailed) showCloud = true }
    var tab by rememberSaveable { mutableIntStateOf(Tab.RealTime.ordinal) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionsGranted = hasPermissions(context)
    }
    val enableBtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        btEnabled = bluetoothEnabled(context)
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // Notifications (the status bar and the alerts) need a runtime permission on Android 13+.
    val ensureNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.errors.collect { snackbar.showSnackbar(it) } }

    // Scan as soon as the list is visible and Bluetooth is usable.
    val onDeviceList = (device == null || showDevices)
    LaunchedEffect(onDeviceList, permissionsGranted, btEnabled, isDemo, isRemote) {
        if (onDeviceList && permissionsGranted && btEnabled && !isDemo && !isRemote) vm.startScan()
        if (!onDeviceList) vm.stopScan()
    }

    Box(Modifier.fillMaxSize()) {
        if (showCloud) {
            CloudScreen(
                vm = cloud,
                onBack = { showCloud = false },
                onWatching = {
                    showCloud = false
                    showDevices = false
                    tab = Tab.RealTime.ordinal
                },
                onRepeaterEnabled = ensureNotifications,
            )
        } else if (onDeviceList) {
            DeviceListScreen(
                devices = devices,
                scanning = scanning,
                connection = connection,
                connectedAddress = device?.address,
                lastDeviceName = vm.lastDeviceName,
                permissionsGranted = permissionsGranted,
                bluetoothEnabled = btEnabled,
                onBack = if (device != null) ({ showDevices = false }) else null,
                onScan = vm::startScan,
                onStopScan = vm::stopScan,
                onConnect = { vm.connect(it); showDevices = false },
                onConnectLast = { vm.connectLast(); showDevices = false },
                onDisconnect = { vm.disconnect(); showDevices = false },
                onGrantPermissions = { permissionLauncher.launch(requiredPermissions()) },
                onEnableBluetooth = { enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                onDemo = { vm.startDemo(); showDevices = false },
                onOpenCloud = { showCloud = true },
            )
        } else {
            val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            Scaffold(
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    Column {
                        if (isRemote) RemoteBanner(connection == ConnectionState.Connected, device?.name.orEmpty(), landscape)
                        if (!landscape) {
                            NavigationBar {
                                Tab.entries.forEach { t ->
                                    NavigationBarItem(
                                        selected = tab == t.ordinal,
                                        onClick = { tab = t.ordinal },
                                        icon = { Icon(t.icon, contentDescription = null) },
                                        label = { Text(stringResource(t.label), maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }
                },
            ) { padding ->
                val screen: @Composable (Modifier) -> Unit = { modifier ->
                    when (Tab.entries[tab]) {
                        Tab.History -> HistoryScreen(
                            recorded = history,
                            unit = unit,
                            onClear = vm::clearHistory,
                            cloudBatteryId = cloudBatteryId,
                            loadCloud = vm::loadCloudHistory,
                            modifier = modifier,
                        )
                        Tab.Control -> if (isRemote) ReadOnlyScreen(modifier) else ControlScreen(
                            battery = battery,
                            cells = cells,
                            calibration = calibration,
                            onSetMos = vm::setMos,
                            onCalibrate = vm::calibrate,
                            onDismissCalibration = vm::dismissCalibration,
                            modifier = modifier,
                        )
                        Tab.RealTime -> DashboardScreen(
                            battery = battery,
                            cells = cells,
                            device = device,
                            connected = connection == ConnectionState.Connected,
                            unit = unit,
                            onOpenDevices = { showDevices = true },
                            modifier = modifier,
                        )
                        Tab.Parameters -> ParametersScreen(
                            config = alertConfig,
                            battery = battery,
                            connected = connection == ConnectionState.Connected,
                            unit = unit,
                            backgroundMonitoring = backgroundMonitoring,
                            onMasterChange = { if (it) ensureNotifications(); vm.setAlertsEnabled(it) },
                            onRuleChange = vm::setAlertRule,
                            onEnableBackground = { ensureNotifications(); vm.setBackgroundMonitoring(true) },
                            onTest = { ensureNotifications(); vm.sendTestNotification() },
                            modifier = modifier,
                        )
                        Tab.Settings -> SettingsScreen(
                            state = SettingsState(
                                themeMode = themeMode,
                                unit = unit,
                                refreshSeconds = refresh,
                                backgroundMonitoring = backgroundMonitoring,
                                showPower = showPower,
                                isDemo = isDemo,
                                device = device,
                                battery = battery,
                                hardwareVersion = hardware,
                            ),
                            actions = SettingsActions(
                                onThemeMode = vm::setThemeMode,
                                onUnit = vm::setTemperatureUnit,
                                onRefresh = vm::setRefreshSeconds,
                                onBackgroundMonitoring = { if (it) ensureNotifications(); vm.setBackgroundMonitoring(it) },
                                onShowPower = vm::setShowPowerInNotification,
                                onDisconnect = vm::disconnect,
                                onOpenCloud = { showCloud = true },
                            ),
                            modifier = modifier,
                        )
                    }
                }
                if (landscape) {
                    // The blue background shows behind the status bar; the rail replaces the bottom bar so
                    // the short landscape screen keeps all of its height for content.
                    Row(Modifier.padding(padding).fillMaxSize().background(MaterialTheme.colorScheme.primary).statusBarsPadding()) {
                        NavigationRail {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Tab.entries.forEach { t ->
                                    NavigationRailItem(
                                        selected = tab == t.ordinal,
                                        onClick = { tab = t.ordinal },
                                        icon = { Icon(t.icon, contentDescription = stringResource(t.label)) },
                                        label = { Text(stringResource(t.label), maxLines = 1) },
                                        alwaysShowLabel = false,
                                    )
                                }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxSize()) { screen(Modifier) }
                    }
                } else {
                    screen(Modifier.padding(padding))
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 88.dp))
    }
}

/** Reminds the viewer that these readings come from far away, and whether they are still arriving. */
@Composable
private fun RemoteBanner(live: Boolean, name: String, landscape: Boolean) {
    Text(
        stringResource(if (live) R.string.remote_live else R.string.remote_waiting, name),
        modifier = Modifier
            .fillMaxWidth()
            .background(if (live) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer)
            .then(if (landscape) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        color = if (live) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
    )
}
