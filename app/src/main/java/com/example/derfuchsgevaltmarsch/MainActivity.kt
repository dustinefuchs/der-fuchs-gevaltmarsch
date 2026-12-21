package com.example.derfuchsgevaltmarsch

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import com.example.derfuchsgevaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgevaltmarsch.core.calculations.OverlapCluster
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.calculations.WorkoutMergeOverride
import com.example.derfuchsgevaltmarsch.core.calculations.WorkoutUnionMerger
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.export.FullBackupExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.MileSplit
import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfileStorage
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.UserSettings
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import com.example.derfuchsgevaltmarsch.db.WorkoutDatabase
import com.example.derfuchsgevaltmarsch.db.toDomainModel
import com.example.derfuchsgevaltmarsch.db.toEntity
import com.example.derfuchsgevaltmarsch.sync.HealthConnectAvailability
import com.example.derfuchsgevaltmarsch.sync.HealthConnectConnectionState
import com.example.derfuchsgevaltmarsch.sync.HealthConnectManager
import com.example.derfuchsgevaltmarsch.sync.ProfileSyncSender
import com.example.derfuchsgevaltmarsch.sync.WearWorkoutSyncManager
import com.example.derfuchsgevaltmarsch.tracking.BackgroundTrackingStatus
import com.example.derfuchsgevaltmarsch.tracking.BleHrUiState
import com.example.derfuchsgevaltmarsch.tracking.LocationPowerSaveClassifier
import com.example.derfuchsgevaltmarsch.tracking.PhoneLiveMetrics
import com.example.derfuchsgevaltmarsch.tracking.PhoneRuckTrackingService
import com.example.derfuchsgevaltmarsch.tracking.PhoneTrackingState
import com.example.derfuchsgevaltmarsch.ui.AboutScreen
import com.example.derfuchsgevaltmarsch.ui.HealthConnectApprovalDialog
import com.example.derfuchsgevaltmarsch.core.models.LegalDocumentId
import com.example.derfuchsgevaltmarsch.ui.HistoryScreen
import com.example.derfuchsgevaltmarsch.ui.LegalAgreementGateScreen
import com.example.derfuchsgevaltmarsch.ui.LegalDocumentScreen
import com.example.derfuchsgevaltmarsch.ui.PhoneHomeScreen
import com.example.derfuchsgevaltmarsch.ui.PhoneRecordRuckScreen
import com.example.derfuchsgevaltmarsch.ui.ProgressionTimeframe
import com.example.derfuchsgevaltmarsch.ui.SettingsScreen
import com.example.derfuchsgevaltmarsch.ui.WorkoutDetailScreen
import com.example.derfuchsgevaltmarsch.ui.theme.DerFuchsGevaltmarschTheme
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

sealed interface AppScreen {
    data object Home : AppScreen
    data object History : AppScreen
    data object RecordRuck : AppScreen
    data class Detail(val workoutId: String) : AppScreen
    data object About : AppScreen
    data object Settings : AppScreen
    data class Legal(val initialDocument: LegalDocumentId = LegalDocumentId.SAFETY_DISCLAIMER) : AppScreen
}

private data class WorkoutsLoadState(
    val isLoaded: Boolean = false,
    val workouts: List<Workout> = emptyList(),
)

private data class PendingPhoneRuckStart(
    val packWeightKg: Double,
    val bodyWeightKg: Double,
    val targetPaceSecPerMile: Double,
    val terrain: TerrainType,
    val userAgeYears: Int,
    val userGender: ProfileGender,
    val restingHeartRate: Int?,
    val metCalibration: CorrectedMetCalibration,
    val autoPauseEnabled: Boolean,
    val demTerrainSlopeEnabled: Boolean,
)

class MainActivity : ComponentActivity() {

    private var trackingService by mutableStateOf<PhoneRuckTrackingService?>(null)
    private var isServiceBound = false
    private var pendingStart: PendingPhoneRuckStart? = null
    private var healthConnectState by mutableStateOf(HealthConnectConnectionState())
    private var healthConnectStatusMessage by mutableStateOf<String?>(null)
    private var healthConnectPermissionGrantedNonce by mutableIntStateOf(0)
    private var isWatchSyncing by mutableStateOf(false)
    private var backgroundTrackingStatus by mutableStateOf(BackgroundTrackingStatus())
    private var isPocketLockActive by mutableStateOf(false)
    private var pocketLockBrightness by mutableFloatStateOf(DEFAULT_POCKET_LOCK_BRIGHTNESS)
    private var restorePocketLockOnBind by mutableStateOf(false)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? PhoneRuckTrackingService.LocalBinder ?: return
            trackingService = binder.getService()
            isServiceBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            trackingService = null
            isServiceBound = false
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        refreshBackgroundTrackingStatus()
        val hasLocation = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val pending = pendingStart
        pendingStart = null
        if (hasLocation && pending != null) {
            launchPhoneTracking(pending)
        } else if (!hasLocation) {
            Toast.makeText(
                this,
                "Location permission is required to record a ruck on your phone.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private val foregroundLocationForBackgroundLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        refreshBackgroundTrackingStatus()
        val hasLocation = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (hasLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            backgroundLocationPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else if (!hasLocation) {
            Toast.makeText(
                this,
                "Grant location permission first before selecting 'Allow all the time'.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private val backgroundLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refreshBackgroundTrackingStatus()
        if (granted) {
            Toast.makeText(
                this,
                "Location set to 'Allow all the time' for active ruck recording.",
                Toast.LENGTH_SHORT,
            ).show()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        ) {
            // Android suppresses repeated prompts; take user straight to App Settings
            openAppDetailsSettings("Select Permissions → Location → Allow all the time")
        }
    }

    private val optionalTrackingPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        // Non-blocking: foreground tracking continues; granting ensures lock-screen notifications
        // on Android 13+ and live hardware step/cadence counting on Android 10+.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            grants[Manifest.permission.ACTIVITY_RECOGNITION] == true
        ) {
            trackingService?.refreshStepSensors()
        }
    }

    private val blePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val allGranted = grants.values.all { it }
        if (allGranted) {
            trackingService?.startHrScan()
        } else {
            Toast.makeText(
                this,
                "Bluetooth permission is required to connect an external HR monitor.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private val healthConnectPermissionLauncher = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        lifecycleScope.launch {
            val updated = HealthConnectManager.getConnectionState(applicationContext)
            healthConnectState = updated
            healthConnectStatusMessage = when {
                updated.isFullyConnected -> "Health Connect connected (${granted.size} permissions granted)."
                updated.isConnected -> "Health Connect partially connected (${granted.size} permissions granted)."
                else -> "Health Connect permissions were not granted."
            }
            if (updated.canReadBodyStats) {
                healthConnectPermissionGrantedNonce++
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        restorePocketLockOnBind = savedInstanceState?.getBoolean(KEY_POCKET_LOCK_ACTIVE, false) == true
        pocketLockBrightness = savedInstanceState
            ?.getFloat(KEY_POCKET_LOCK_BRIGHTNESS, DEFAULT_POCKET_LOCK_BRIGHTNESS)
            ?.coerceIn(MIN_POCKET_LOCK_BRIGHTNESS, 1.0f)
            ?: DEFAULT_POCKET_LOCK_BRIGHTNESS
        val serviceIntent = Intent(this, PhoneRuckTrackingService::class.java)
        bindService(serviceIntent, serviceConnection, BIND_AUTO_CREATE)
        refreshHealthConnectState()
        refreshBackgroundTrackingStatus()

        setContent {
            val profileStorage = remember { SettingsProfileStorage(applicationContext) }
            var profileState by remember { mutableStateOf(profileStorage.loadInitialState()) }

            DisposableEffect(profileStorage) {
                val listener = profileStorage.registerChangeListener { updated ->
                    profileState = updated
                }
                onDispose {
                    profileStorage.unregisterChangeListener(listener)
                }
            }

            LaunchedEffect(profileStorage) {
                ProfileSyncSender.pullLatestFromWear(
                    context = applicationContext,
                    storage = profileStorage,
                ) { updated ->
                    profileState = updated
                }
            }

            DerFuchsGevaltmarschTheme(nightMode = profileState.nightMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    if (!profileState.hasAcceptedCurrentLegalAgreement) {
                        LegalAgreementGateScreen(
                            onAccept = {
                                val accepted = profileStorage.acceptLegalAgreement()
                                profileState = accepted
                                ProfileSyncSender.syncToWear(applicationContext, accepted, profileStorage)
                            },
                        )
                    } else {
                        RuckAppContent(
                            profileStorage = profileStorage,
                            profileState = profileState,
                            onProfileStateChanged = { profileState = it },
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_POCKET_LOCK_ACTIVE, isPocketLockActive)
        outState.putFloat(KEY_POCKET_LOCK_BRIGHTNESS, pocketLockBrightness)
    }

    override fun onResume() {
        super.onResume()
        refreshHealthConnectState()
        refreshBackgroundTrackingStatus()
        if (isPocketLockActive) {
            applyPocketLock(true)
        }
        triggerWatchSync(showToast = false)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && isPocketLockActive) {
            applyPocketLock(true)
        }
    }

    private fun setShowWhenLockedCompat(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(enabled)
        } else {
            @Suppress("DEPRECATION")
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
        }
    }

    private fun applyPocketLock(active: Boolean, resetToHighBrightness: Boolean = false) {
        val wasActive = isPocketLockActive
        isPocketLockActive = active
        if (active && (resetToHighBrightness || !wasActive)) {
            if (resetToHighBrightness) {
                pocketLockBrightness = DEFAULT_POCKET_LOCK_BRIGHTNESS
            }
        }
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (active) {
            // Show directly over the Android lock screen if the display ever turns off, lock
            // orientation, hold keep-screen-on + bright wake lock, and pin manual window brightness
            // (> 0f overrides Android ambient/adaptive auto-brightness so pulling the phone out of
            // a dark pocket into daylight keeps the unlock bar clearly visible).
            setShowWhenLockedCompat(true)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.decorView.keepScreenOn = true
            window.attributes = window.attributes.apply {
                screenBrightness = pocketLockBrightness.coerceIn(MIN_POCKET_LOCK_BRIGHTNESS, 1.0f)
            }
            trackingService?.setPocketScreenWakeLock(true)
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.decorView.keepScreenOn = false
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            trackingService?.setPocketScreenWakeLock(false)
        }
    }

    private fun updatePocketLockBrightness(brightness: Float) {
        val clamped = brightness.coerceIn(MIN_POCKET_LOCK_BRIGHTNESS, 1.0f)
        pocketLockBrightness = clamped
        if (isPocketLockActive) {
            window.attributes = window.attributes.apply {
                screenBrightness = clamped
            }
        }
    }

    private fun isPowerSaveModeEnabled(): Boolean {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        return powerManager.isPowerSaveMode
    }

    private fun openPowerSaverSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }.onFailure {
                Toast.makeText(this, "Unable to open Power Saver settings.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun refreshBackgroundTrackingStatus() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        val isBatteryUnrestricted = powerManager.isIgnoringBatteryOptimizations(packageName)
        val hasForeground = hasLocationPermission()
        val hasBackground = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            hasForeground
        }
        val powerSaveAssessment = LocationPowerSaveClassifier.inspectSystem(powerManager)
        backgroundTrackingStatus = BackgroundTrackingStatus(
            isBatteryUnrestricted = isBatteryUnrestricted,
            hasForegroundLocation = hasForeground,
            hasBackgroundLocation = hasBackground,
            isPowerSaveMode = powerManager.isPowerSaveMode,
            isOsBlockingScreenOffGps = powerSaveAssessment.blocksScreenOffGps,
            locationPowerSaveWarning = powerSaveAssessment.warningMessage,
        )
    }

    @SuppressLint("BatteryLife")
    private fun requestUnrestrictedBattery() {
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = "package:$packageName".toUri()
        }
        runCatching {
            startActivity(directIntent)
        }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure {
                openAppDetailsSettings("Select Battery → Unrestricted")
            }
        }
    }

    private fun requestBackgroundLocationPermission() {
        if (!hasLocationPermission()) {
            foregroundLocationForBackgroundLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            backgroundLocationPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            refreshBackgroundTrackingStatus()
        }
    }

    private fun openAppDetailsSettings(guidanceToast: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
            Toast.makeText(this, guidanceToast, Toast.LENGTH_LONG).show()
        }.onFailure {
            Toast.makeText(this, "Unable to open App Settings.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun triggerWatchSync(showToast: Boolean) {
        if (isWatchSyncing) return
        lifecycleScope.launch {
            isWatchSyncing = true
            val report = WearWorkoutSyncManager.pullPendingWorkoutsFromWear(
                context = applicationContext,
                syncToHealthConnect = true,
            )
            isWatchSyncing = false
            if (showToast) {
                val message = when {
                    report.errorMessage != null -> "Watch sync error: ${report.errorMessage}"
                    report.newlyImportedCount > 0 ->
                        "Synced ${report.newlyImportedCount} new ruck(s) from watch."
                    report.connectedWatchNames.isEmpty() ->
                        "No paired watch connected. Open the watch app nearby and try again."
                    else ->
                        "Checked ${report.connectedWatchNames.joinToString(", ")} — all rucks up to date."
                }
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
            } else if (report.newlyImportedCount > 0) {
                Toast.makeText(
                    this@MainActivity,
                    "Synced ${report.newlyImportedCount} ruck(s) from watch.",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    override fun onDestroy() {
        applyPocketLock(false)
        setShowWhenLockedCompat(false)
        if (isServiceBound) {
            unbindService(serviceConnection)
            isServiceBound = false
        }
        super.onDestroy()
    }

    private fun refreshHealthConnectState() {
        lifecycleScope.launch {
            healthConnectState = HealthConnectManager.getConnectionState(applicationContext)
        }
    }

    private fun requestHealthConnectPermissions() {
        if (!HealthConnectManager.isAvailable(this)) {
            openHealthConnectSettings()
            return
        }
        val permissions = HealthConnectManager.getPermissionsToRequest(this)
        healthConnectPermissionLauncher.launch(permissions)
    }

    private fun openHealthConnectSettings() {
        runCatching {
            startActivity(HealthConnectManager.buildHealthConnectSettingsIntent(this))
        }.onFailure {
            Toast.makeText(this, "Unable to open Health Connect settings.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun requestStartPhoneRuck(
        packWeightKg: Double,
        bodyWeightKg: Double,
        targetPaceSecPerMile: Double,
        terrain: TerrainType,
        userAgeYears: Int,
        userGender: ProfileGender,
        restingHeartRate: Int?,
        metCalibration: CorrectedMetCalibration,
        autoPauseEnabled: Boolean,
        demTerrainSlopeEnabled: Boolean,
    ) {
        val request = PendingPhoneRuckStart(
            packWeightKg = packWeightKg,
            bodyWeightKg = bodyWeightKg,
            targetPaceSecPerMile = targetPaceSecPerMile,
            terrain = terrain,
            userAgeYears = userAgeYears,
            userGender = userGender,
            restingHeartRate = restingHeartRate,
            metCalibration = metCalibration,
            autoPauseEnabled = autoPauseEnabled,
            demTerrainSlopeEnabled = demTerrainSlopeEnabled,
        )
        if (hasLocationPermission()) {
            val optionalMissing = mutableListOf<String>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                optionalMissing.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                optionalMissing.add(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            if (optionalMissing.isNotEmpty()) {
                optionalTrackingPermissionsLauncher.launch(optionalMissing.toTypedArray())
            }
            launchPhoneTracking(request)
        } else {
            pendingStart = request
            val permissions = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                permissions.add(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            locationPermissionLauncher.launch(permissions.toTypedArray())
        }
    }

    private fun launchPhoneTracking(request: PendingPhoneRuckStart) {
        val serviceIntent = Intent(this, PhoneRuckTrackingService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)
        trackingService?.startTracking(
            packWeight = request.packWeightKg,
            bodyWeight = request.bodyWeightKg,
            targetPace = request.targetPaceSecPerMile,
            terrain = request.terrain,
            userAge = request.userAgeYears,
            userGender = request.userGender,
            restingHeartRate = request.restingHeartRate,
            metCalibration = request.metCalibration,
            autoPauseEnabled = request.autoPauseEnabled,
            demTerrainSlopeEnabled = request.demTerrainSlopeEnabled,
        )
    }

    private fun requestBleHrScan() {
        val service = trackingService ?: return
        if (service.hasBlePermissions()) {
            service.startHrScan()
        } else {
            val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                )
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            blePermissionLauncher.launch(permissions)
        }
    }

    @Composable
    private fun RuckAppContent(
        profileStorage: SettingsProfileStorage,
        profileState: ProfileStoreState,
        onProfileStateChanged: (ProfileStoreState) -> Unit,
    ) {
        val db = remember { WorkoutDatabase.getDatabase(applicationContext) }
        val gson = remember { Gson() }
        val scope = rememberCoroutineScope()

        // Parse workout JSON off the main thread so startup stays smooth and never flashes empty state
        val workoutsFlow = remember(db, gson) {
            val samplesType = object : TypeToken<List<RuckSample>>() {}.type
            val splitsType = object : TypeToken<List<MileSplit>>() {}.type
            db.workoutDao().getAllWorkouts().map { entities ->
                val mapped = entities.map { entity ->
                    val samples: List<RuckSample> = gson.fromJson(entity.samplesJson, samplesType) ?: emptyList()
                    val splits: List<MileSplit> = gson.fromJson(entity.splitsJson, splitsType) ?: emptyList()
                    entity.toDomainModel(samples, splits)
                }
                WorkoutsLoadState(isLoaded = true, workouts = mapped)
            }.flowOn(Dispatchers.Default)
        }
        val workoutsLoadState by workoutsFlow.collectAsState(initial = WorkoutsLoadState())
        val workouts = workoutsLoadState.workouts
        val isWorkoutsLoaded = workoutsLoadState.isLoaded

        val bodySamplesFlow = remember(db) {
            db.bodyCompositionDao().getAllSamples().map { entities ->
                entities.map { it.toDomainModel() }
            }.flowOn(Dispatchers.Default)
        }
        val bodyCompositionSamples by bodySamplesFlow.collectAsState(initial = emptyList())

        val testWorkoutCount = remember(workouts) {
            workouts.count { TestRuckDataGenerator.isTestWorkoutId(it.id) }
        }

        val service = trackingService
        val phoneTrackingState by service?.trackingState?.collectAsState()
            ?: remember { mutableStateOf(PhoneTrackingState.IDLE) }
        val phoneLiveMetrics by service?.liveMetrics?.collectAsState()
            ?: remember { mutableStateOf(PhoneLiveMetrics()) }
        val bleHrState by service?.bleHrState?.collectAsState()
            ?: remember { mutableStateOf(BleHrUiState()) }

        val isRecordingActive = phoneTrackingState == PhoneTrackingState.ACQUIRING_GPS ||
            phoneTrackingState == PhoneTrackingState.TRACKING ||
            phoneTrackingState == PhoneTrackingState.PAUSED

        var isHealthConnectSyncing by remember { mutableStateOf(false) }

        val loadTestData: () -> Unit = {
            scope.launch(Dispatchers.IO) {
                val sampleWorkouts = TestRuckDataGenerator.generateSampleWorkouts()
                val entities = sampleWorkouts.map { workout ->
                    workout.toEntity(
                        samplesJson = gson.toJson(workout.samples),
                        splitsJson = gson.toJson(workout.splits),
                    )
                }
                db.workoutDao().deleteWorkoutsByIdPrefix(TestRuckDataGenerator.TEST_WORKOUT_ID_PREFIX)
                db.workoutDao().insertWorkouts(entities)

                val sampleBodyStats = TestRuckDataGenerator.generateSampleBodyCompositionSamples()
                db.bodyCompositionDao().deleteSamplesByIdPrefix(TestRuckDataGenerator.TEST_BODY_COMP_ID_PREFIX)
                db.bodyCompositionDao().insertSamples(sampleBodyStats.map { it.toEntity() })
            }
        }

        val clearTestData: () -> Unit = {
            scope.launch(Dispatchers.IO) {
                db.workoutDao().deleteWorkoutsByIdPrefix(TestRuckDataGenerator.TEST_WORKOUT_ID_PREFIX)
                db.bodyCompositionDao().deleteSamplesByIdPrefix(TestRuckDataGenerator.TEST_BODY_COMP_ID_PREFIX)
            }
        }

        // Start and hold on the Main Screen (Home) until the user explicitly selects Data View / Record / Settings
        var currentScreen by remember { mutableStateOf<AppScreen>(AppScreen.Home) }
        var returnScreenFromSettings by remember { mutableStateOf<AppScreen>(AppScreen.Home) }
        var returnScreenFromRecord by remember { mutableStateOf<AppScreen>(AppScreen.Home) }
        var returnScreenFromLegal by remember { mutableStateOf<AppScreen>(AppScreen.Home) }
        var progressionTimeframe by remember { mutableStateOf(ProgressionTimeframe.WEEKLY) }
        var userSettings by remember {
            mutableStateOf(
                UserSettings(
                    bodyWeightKg = profileState.activeProfile.userBodyWeightKg,
                    restingHeartRate = profileState.activeProfile.effectiveRestingHeartRateBpm(),
                    packWeightPresetsKg = profileState.packWeightPresetsKg,
                ),
            )
        }

        val importHealthConnectBodyStats: () -> Unit = {
            scope.launch {
                isHealthConnectSyncing = true
                healthConnectStatusMessage = "Importing body stats & resting HR from Health Connect..."
                val result = withContext(Dispatchers.IO) {
                    HealthConnectManager.readBodyCompositionFromHealthConnect(
                        context = applicationContext,
                        fallbackWeightKg = profileState.activeProfile.userBodyWeightKg,
                    )
                }
                if (result.errorMessage != null) {
                    healthConnectStatusMessage = result.errorMessage
                } else {
                    if (result.samples.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            db.bodyCompositionDao().insertSamples(result.samples.map { it.toEntity() })
                        }
                    }
                    val hasBodyUpdates = result.latestWeightKg != null ||
                        result.latestHeightCm != null ||
                        result.latestBodyFatPercent != null ||
                        result.latestMuscleMassPercent != null
                    val hasRhrUpdate = result.latestRestingHeartRateBpm != null
                    if (hasBodyUpdates || hasRhrUpdate) {
                        val updatedProfile = profileStorage.updateProfileBiometrics(
                            profileId = profileState.activeProfile.id,
                            bodyWeightKg = result.latestWeightKg,
                            heightCm = result.latestHeightCm,
                            updateBodyComposition = hasBodyUpdates,
                            bodyFatPercent = result.latestBodyFatPercent,
                            muscleMassPercent = result.latestMuscleMassPercent,
                            updateRestingHeartRate = hasRhrUpdate,
                            restingHeartRateBpm = result.latestRestingHeartRateBpm,
                            restingHeartRateUpdatedAtEpochMillis = result.latestRestingHeartRateTimestampMillis,
                        )
                        onProfileStateChanged(updatedProfile)
                        userSettings = userSettings.copy(
                            bodyWeightKg = updatedProfile.activeProfile.userBodyWeightKg,
                            restingHeartRate = updatedProfile.activeProfile.effectiveRestingHeartRateBpm(),
                        )
                        ProfileSyncSender.syncToWear(applicationContext, updatedProfile, profileStorage)
                    }
                    val units = profileState.activeProfile.units
                    val summaryParts = buildList {
                        result.latestHeightCm?.let { add(UnitFormatter.formatHeight(it, units.elevationUnit)) }
                        result.latestWeightKg?.let {
                            add("${UnitFormatter.formatWeightValue(it, units.weightUnit, decimals = 1)} ${units.weightUnit.shortLabel}")
                        }
                        result.latestBodyFatPercent?.let { add("BF ${String.format(Locale.US, "%.1f%%", it)}") }
                        result.latestMuscleMassPercent?.let { add("Muscle ${String.format(Locale.US, "%.1f%%", it)}") }
                        result.latestRestingHeartRateBpm?.let { add("RHR $it bpm") }
                    }
                    healthConnectStatusMessage = if (result.samples.isEmpty() && !hasRhrUpdate) {
                        "No Height, Weight, Body Fat, Muscle Mass, or Resting HR records found in Health Connect."
                    } else {
                        val rangeNote = if (result.used30DayFallback) " (last 30d)" else ""
                        "Imported ${result.importedRecordCount} records (${result.samples.size} check-ins$rangeNote)" +
                            if (summaryParts.isNotEmpty()) ": ${summaryParts.joinToString(" • ")}" else "."
                    }
                }
                healthConnectState = HealthConnectManager.getConnectionState(applicationContext)
                isHealthConnectSyncing = false
            }
        }

        var pendingHcApprovalQueue by remember { mutableStateOf<List<OverlapCluster>>(emptyList()) }
        var isApprovingHcExport by remember { mutableStateOf(false) }

        val approveAndExportCluster: (OverlapCluster, WorkoutMergeOverride?) -> Unit = { cluster, override ->
            scope.launch {
                if (!healthConnectState.canWriteWorkouts) {
                    Toast.makeText(
                        this@MainActivity,
                        "Grant Health Connect workout permissions in Settings first.",
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    isApprovingHcExport = true
                    val active = profileState.activeProfile
                    val ok = withContext(Dispatchers.IO) {
                        HealthConnectManager.exportApprovedClusterToHealthConnect(
                            context = applicationContext,
                            cluster = cluster,
                            override = override,
                            metCalibration = active.correctedMetCalibration(),
                            restingHeartRateBpm = active.restingHeartRateBpmOrNull(),
                            userAgeYears = active.effectiveAgeYears(),
                        )
                    }
                    healthConnectState = HealthConnectManager.getConnectionState(applicationContext)
                    isApprovingHcExport = false
                    Toast.makeText(
                        this@MainActivity,
                        if (ok) {
                            if (cluster.isOverlappingGroup) {
                                "Merged ruck sent to Health Connect."
                            } else {
                                "Ruck sent to Health Connect."
                            }
                        } else {
                            "Could not send ruck to Health Connect."
                        },
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }

        val mergeLocalWorkouts: (Workout, Workout, WorkoutMergeOverride?) -> Unit = { first, second, override ->
            scope.launch {
                val active = profileState.activeProfile
                val result = withContext(Dispatchers.IO) {
                    val isTestMerge = TestRuckDataGenerator.isTestWorkoutId(first.id) ||
                        TestRuckDataGenerator.isTestWorkoutId(second.id)
                    val mergedId = if (isTestMerge) {
                        "${TestRuckDataGenerator.TEST_WORKOUT_ID_PREFIX}merged_${UUID.randomUUID().toString().take(8)}"
                    } else {
                        "merged_${UUID.randomUUID()}"
                    }
                    val groupKey = first.extraMetric(MetricKeys.MERGED_GROUP_KEY)?.takeIf { it > 0.0 }
                        ?: second.extraMetric(MetricKeys.MERGED_GROUP_KEY)?.takeIf { it > 0.0 }
                        ?: System.currentTimeMillis().toDouble()

                    val merged = WorkoutUnionMerger.mergeWorkouts(
                        workouts = listOf(first, second),
                        override = override,
                        outputId = mergedId,
                        metCalibration = active.correctedMetCalibration(),
                        userAgeYears = active.effectiveAgeYears(),
                        restingHeartRateBpm = active.restingHeartRateBpmOrNull(),
                    )
                    val linkedMergedWorkout = merged.mergedWorkout
                        .withExtraMetric(MetricKeys.MERGED_GROUP_KEY, groupKey)
                        .withExtraMetric(MetricKeys.IS_MERGED_UNION, 1.0)
                    val entity = linkedMergedWorkout.toEntity(
                        samplesJson = gson.toJson(linkedMergedWorkout.samples),
                        splitsJson = gson.toJson(linkedMergedWorkout.splits),
                    )
                    db.workoutDao().insertWorkout(entity)

                    // Tag both original recordings with the same MERGED_GROUP_KEY so the entire
                    // group stacks cleanly together in Workout History (while keeping originals intact).
                    for (orig in listOf(first, second)) {
                        val updatedExtras = orig.normalized().extraMetrics.toMutableMap().apply {
                            put(MetricKeys.MERGED_GROUP_KEY, groupKey)
                        }
                        db.workoutDao().updateExtraMetricsJson(orig.id, gson.toJson(updatedExtras))
                    }
                    merged
                }
                Toast.makeText(
                    this@MainActivity,
                    "Merged & stacked (originals kept) • ${result.gpsSelectionReason}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

        val exportWorkoutsToHealthConnect: () -> Unit = {
            scope.launch {
                isHealthConnectSyncing = true
                val realWorkouts = workouts.filter { !TestRuckDataGenerator.isTestWorkoutId(it.id) }
                healthConnectStatusMessage = "Checking ${realWorkouts.size} ruck workout(s) for Health Connect..."
                val active = profileState.activeProfile
                val result = withContext(Dispatchers.IO) {
                    HealthConnectManager.syncWorkoutsToHealthConnect(
                        context = applicationContext,
                        workouts = realWorkouts,
                        metCalibration = active.correctedMetCalibration(),
                        restingHeartRateBpm = active.restingHeartRateBpmOrNull(),
                        userAgeYears = active.effectiveAgeYears(),
                    )
                }
                if (result.errorMessage != null) {
                    healthConnectStatusMessage = result.errorMessage
                } else {
                    val details = buildList {
                        val mergedNote = if (result.mergedClusterCount > 0) {
                            " (${result.mergedClusterCount} merged)"
                        } else {
                            ""
                        }
                        add("Sent ${result.syncedCount} ruck(s)$mergedNote")
                        if (result.conflictClusters.isNotEmpty()) {
                            add("${result.conflictClusters.size} conflict(s) held")
                        }
                        if (result.heldShortClusters.isNotEmpty()) {
                            add("${result.heldShortClusters.size} short ruck(s) held")
                        }
                        if (result.failedCount > 0) {
                            add("${result.failedCount} failed")
                        }
                    }
                    healthConnectStatusMessage = details.joinToString(" • ") + "."
                }
                if (result.hasPendingApprovals) {
                    pendingHcApprovalQueue = result.conflictClusters + result.heldShortClusters
                }
                healthConnectState = HealthConnectManager.getConnectionState(applicationContext)
                isHealthConnectSyncing = false
            }
        }

        val syncHealthConnectBothWays: () -> Unit = {
            scope.launch {
                isHealthConnectSyncing = true
                healthConnectStatusMessage = "Syncing body stats, resting HR & workouts with Health Connect..."
                val bodyResult = if (healthConnectState.canReadBodyStats || healthConnectState.canReadRestingHeartRate) {
                    withContext(Dispatchers.IO) {
                        HealthConnectManager.readBodyCompositionFromHealthConnect(
                            context = applicationContext,
                            fallbackWeightKg = profileState.activeProfile.userBodyWeightKg,
                        )
                    }
                } else {
                    null
                }
                var latestProfile = profileState.activeProfile
                if (bodyResult != null && bodyResult.errorMessage == null) {
                    if (bodyResult.samples.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            db.bodyCompositionDao().insertSamples(bodyResult.samples.map { it.toEntity() })
                        }
                    }
                    val hasBodyUpdates = bodyResult.latestWeightKg != null ||
                        bodyResult.latestHeightCm != null ||
                        bodyResult.latestBodyFatPercent != null ||
                        bodyResult.latestMuscleMassPercent != null
                    val hasRhrUpdate = bodyResult.latestRestingHeartRateBpm != null
                    if (hasBodyUpdates || hasRhrUpdate) {
                        val updatedProfile = profileStorage.updateProfileBiometrics(
                            profileId = profileState.activeProfile.id,
                            bodyWeightKg = bodyResult.latestWeightKg,
                            heightCm = bodyResult.latestHeightCm,
                            updateBodyComposition = hasBodyUpdates,
                            bodyFatPercent = bodyResult.latestBodyFatPercent,
                            muscleMassPercent = bodyResult.latestMuscleMassPercent,
                            updateRestingHeartRate = hasRhrUpdate,
                            restingHeartRateBpm = bodyResult.latestRestingHeartRateBpm,
                            restingHeartRateUpdatedAtEpochMillis = bodyResult.latestRestingHeartRateTimestampMillis,
                        )
                        onProfileStateChanged(updatedProfile)
                        latestProfile = updatedProfile.activeProfile
                        userSettings = userSettings.copy(
                            bodyWeightKg = latestProfile.userBodyWeightKg,
                            restingHeartRate = latestProfile.effectiveRestingHeartRateBpm(),
                        )
                        ProfileSyncSender.syncToWear(applicationContext, updatedProfile, profileStorage)
                    }
                }
                val realWorkouts = workouts.filter { !TestRuckDataGenerator.isTestWorkoutId(it.id) }
                val workoutResult = if (healthConnectState.canWriteWorkouts && realWorkouts.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        HealthConnectManager.syncWorkoutsToHealthConnect(
                            context = applicationContext,
                            workouts = realWorkouts,
                            metCalibration = latestProfile.correctedMetCalibration(),
                            restingHeartRateBpm = latestProfile.restingHeartRateBpmOrNull(),
                            userAgeYears = latestProfile.effectiveAgeYears(),
                        )
                    }
                } else {
                    null
                }
                val parts = buildList {
                    if (bodyResult != null) {
                        if (bodyResult.errorMessage != null) {
                            add(bodyResult.errorMessage)
                        } else {
                            val rhrNote = bodyResult.latestRestingHeartRateBpm?.let { " • RHR $it bpm" } ?: ""
                            add("Imported ${bodyResult.samples.size} body check-in(s)$rhrNote")
                        }
                    }
                    if (workoutResult != null) {
                        if (workoutResult.errorMessage != null) {
                            add(workoutResult.errorMessage)
                        } else {
                            val mergedNote = if (workoutResult.mergedClusterCount > 0) {
                                " (${workoutResult.mergedClusterCount} merged)"
                            } else {
                                ""
                            }
                            add("Sent ${workoutResult.syncedCount} ruck(s)$mergedNote")
                            if (workoutResult.conflictClusters.isNotEmpty()) {
                                add("${workoutResult.conflictClusters.size} conflict(s) held")
                            }
                            if (workoutResult.heldShortClusters.isNotEmpty()) {
                                add("${workoutResult.heldShortClusters.size} short ruck(s) held")
                            }
                        }
                    }
                }
                if (workoutResult != null && workoutResult.hasPendingApprovals) {
                    pendingHcApprovalQueue = workoutResult.conflictClusters + workoutResult.heldShortClusters
                }
                healthConnectStatusMessage = parts.joinToString(" • ").ifBlank { "Health Connect sync complete." }
                healthConnectState = HealthConnectManager.getConnectionState(applicationContext)
                isHealthConnectSyncing = false
            }
        }

        // Auto-import body composition immediately after user grants Health Connect permissions
        LaunchedEffect(healthConnectPermissionGrantedNonce) {
            if (healthConnectPermissionGrantedNonce > 0) {
                importHealthConnectBodyStats()
            }
        }

        // Restore RecordRuck & Pocket Lock if Activity was recreated while tracking was active
        LaunchedEffect(service, phoneTrackingState, phoneLiveMetrics.isAutoPaused, restorePocketLockOnBind) {
            if (service != null && restorePocketLockOnBind) {
                restorePocketLockOnBind = false
                val canRestorePocket = phoneTrackingState == PhoneTrackingState.TRACKING ||
                    (phoneTrackingState == PhoneTrackingState.PAUSED && phoneLiveMetrics.isAutoPaused)
                if (canRestorePocket) {
                    currentScreen = AppScreen.RecordRuck
                    applyPocketLock(true)
                }
            }
        }

        // Keep bound phone tracking service synchronized with Auto-Pause & DEM Terrain Slope settings
        LaunchedEffect(service, profileState.disableAutoPause, profileState.disableDemTerrainSlope) {
            service?.setAutoPauseEnabled(profileState.isAutoPauseEnabled)
            service?.setDemTerrainSlopeEnabled(profileState.isDemTerrainSlopeEnabled)
        }

        // Automatically release OLED Pocket Lock whenever tracking stops, manually pauses, or leaves RecordRuck
        val allowPocketLock = phoneTrackingState == PhoneTrackingState.TRACKING ||
            (phoneTrackingState == PhoneTrackingState.PAUSED && phoneLiveMetrics.isAutoPaused)
        val isActiveRecordingOnScreen = currentScreen == AppScreen.RecordRuck && (
            phoneTrackingState == PhoneTrackingState.ACQUIRING_GPS || allowPocketLock
            )
        LaunchedEffect(service, allowPocketLock, currentScreen) {
            if (service != null &&
                isPocketLockActive &&
                (!allowPocketLock || currentScreen != AppScreen.RecordRuck)
            ) {
                applyPocketLock(false)
            }
        }
        // Keep MainActivity visible above the keyguard while recording on RecordRuck or in Pocket Lock
        // so waking the phone lands directly on Pocket Lock / live ruck metrics without a double-unlock.
        LaunchedEffect(isPocketLockActive, isActiveRecordingOnScreen) {
            setShowWhenLockedCompat(isPocketLockActive || isActiveRecordingOnScreen)
        }
        // Ensure service-level dim screen wake lock stays in sync across service binds
        LaunchedEffect(service, isPocketLockActive, allowPocketLock) {
            service?.setPocketScreenWakeLock(isPocketLockActive && allowPocketLock)
        }

        BackHandler(enabled = currentScreen != AppScreen.Home) {
            currentScreen = when (currentScreen) {
                is AppScreen.Detail -> AppScreen.History
                is AppScreen.History -> AppScreen.Home
                is AppScreen.RecordRuck -> returnScreenFromRecord
                is AppScreen.About -> AppScreen.Home
                is AppScreen.Settings -> returnScreenFromSettings
                is AppScreen.Legal -> returnScreenFromLegal
                is AppScreen.Home -> AppScreen.Home
            }
        }

        when (val screen = currentScreen) {
            is AppScreen.Home -> {
                PhoneHomeScreen(
                    workouts = workouts,
                    isWorkoutsLoaded = isWorkoutsLoaded,
                    activeProfile = profileState.activeProfile,
                    testWorkoutCount = testWorkoutCount,
                    isRecordingActive = isRecordingActive,
                    bodyCompositionSamples = bodyCompositionSamples,
                    progressionTimeframe = progressionTimeframe,
                    onProgressionTimeframeChange = { progressionTimeframe = it },
                    onOpenRecordRuck = {
                        returnScreenFromRecord = AppScreen.Home
                        currentScreen = AppScreen.RecordRuck
                    },
                    onOpenDataView = {
                        currentScreen = AppScreen.History
                    },
                    onOpenAbout = {
                        currentScreen = AppScreen.About
                    },
                    onOpenSettings = {
                        returnScreenFromSettings = AppScreen.Home
                        currentScreen = AppScreen.Settings
                    },
                    onLoadTestData = loadTestData,
                    onClearTestData = clearTestData,
                    isWatchSyncing = isWatchSyncing,
                    onSyncFromWatch = { triggerWatchSync(showToast = true) },
                )
            }
            is AppScreen.About -> {
                AboutScreen(
                    onOpenLegal = { docId ->
                        returnScreenFromLegal = AppScreen.About
                        currentScreen = AppScreen.Legal(docId)
                    },
                    onBack = { currentScreen = AppScreen.Home },
                )
            }
            is AppScreen.Legal -> {
                LegalDocumentScreen(
                    initialDocument = screen.initialDocument,
                    acceptedVersion = profileState.legalAgreementAcceptedVersion,
                    acceptedAtEpochMillis = profileState.legalAgreementAcceptedAtEpochMillis,
                    onBack = { currentScreen = returnScreenFromLegal },
                )
            }
            is AppScreen.History -> {
                HistoryScreen(
                    workouts = workouts,
                    activeProfile = profileState.activeProfile,
                    isWorkoutsLoaded = isWorkoutsLoaded,
                    testWorkoutCount = testWorkoutCount,
                    isRecordingActive = isRecordingActive,
                    bodyCompositionSamples = bodyCompositionSamples,
                    progressionTimeframe = progressionTimeframe,
                    onProgressionTimeframeChange = { progressionTimeframe = it },
                    onSelectWorkout = { workout ->
                        currentScreen = AppScreen.Detail(workout.id)
                    },
                    onDeleteWorkout = { workout ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                db.workoutDao().deleteWorkout(workout.id)
                            }
                            Toast.makeText(this@MainActivity, "Ruck deleted.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onMergeWorkouts = mergeLocalWorkouts,
                    onApproveHealthConnectExport = approveAndExportCluster,
                    isHealthConnectAvailable = healthConnectState.availability == HealthConnectAvailability.AVAILABLE,
                    onOpenRecordRuck = {
                        returnScreenFromRecord = AppScreen.History
                        currentScreen = AppScreen.RecordRuck
                    },
                    onOpenSettings = {
                        returnScreenFromSettings = AppScreen.History
                        currentScreen = AppScreen.Settings
                    },
                    onWorkoutImported = {
                        currentScreen = AppScreen.History
                    },
                    onLoadTestData = loadTestData,
                    onClearTestData = clearTestData,
                    onBack = { currentScreen = AppScreen.Home },
                )
            }
            is AppScreen.RecordRuck -> {
                PhoneRecordRuckScreen(
                    trackingState = phoneTrackingState,
                    liveMetrics = phoneLiveMetrics,
                    bleHrState = bleHrState,
                    profileState = profileState,
                    backgroundTrackingStatus = backgroundTrackingStatus,
                    isPowerSaveModeOn = { isPowerSaveModeEnabled() },
                    isPocketLockActive = isPocketLockActive,
                    pocketLockBrightness = pocketLockBrightness,
                    onPocketLockBrightnessChange = { brightness -> updatePocketLockBrightness(brightness) },
                    onTogglePocketLock = { enabled ->
                        applyPocketLock(enabled, resetToHighBrightness = enabled)
                    },
                    onOpenPowerSaverSettings = { openPowerSaverSettings() },
                    onRequestUnrestrictedBattery = { requestUnrestrictedBattery() },
                    onRequestBackgroundLocation = { requestBackgroundLocationPermission() },
                    onMapTypeChange = { mapType ->
                        val next = profileStorage.updateMapType(mapType)
                        onProfileStateChanged(next)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onOpenSettings = {
                        returnScreenFromSettings = AppScreen.RecordRuck
                        currentScreen = AppScreen.Settings
                    },
                    onStartHrScan = { requestBleHrScan() },
                    onStopHrScan = { trackingService?.stopHrScan() },
                    onConnectHrMonitor = { address, name ->
                        trackingService?.connectHrMonitor(address, name)
                    },
                    onDisconnectHrMonitor = {
                        trackingService?.disconnectHrMonitor()
                    },
                    onStartRuck = { packWeightKg, targetPaceSecPerMile, terrain ->
                        val savedState = profileStorage.updateLastRuckDefaults(
                            packWeightKg = packWeightKg,
                            targetPaceSecPerMile = targetPaceSecPerMile,
                            terrain = terrain,
                        )
                        onProfileStateChanged(savedState)
                        ProfileSyncSender.syncToWear(applicationContext, savedState, profileStorage)
                        val active = savedState.activeProfile
                        val latestBodyFat = bodyCompositionSamples
                            .sortedByDescending { it.timestampEpochMillis }
                            .firstNotNullOfOrNull { it.bodyFatPercent?.takeIf { bf -> bf in 3.0..65.0 } }
                            ?: active.bodyFatPercent
                        val latestMuscle = bodyCompositionSamples
                            .sortedByDescending { it.timestampEpochMillis }
                            .firstNotNullOfOrNull { it.effectiveMuscleMassPercent()?.takeIf { mm -> mm in 15.0..95.0 } }
                            ?: active.muscleMassPercent
                        val calibration = active.correctedMetCalibration(
                            bodyFatPercentOverride = latestBodyFat,
                            muscleMassPercentOverride = latestMuscle,
                        )
                        requestStartPhoneRuck(
                            packWeightKg = packWeightKg,
                            bodyWeightKg = active.userBodyWeightKg,
                            targetPaceSecPerMile = targetPaceSecPerMile,
                            terrain = terrain,
                            userAgeYears = active.effectiveAgeYears(),
                            userGender = active.gender,
                            restingHeartRate = active.restingHeartRateBpmOrNull(),
                            metCalibration = calibration,
                            autoPauseEnabled = savedState.isAutoPauseEnabled,
                            demTerrainSlopeEnabled = savedState.isDemTerrainSlopeEnabled,
                        )
                    },
                    onForceStartRuck = { trackingService?.forceStartTracking() },
                    onCancelWarmup = {
                        trackingService?.cancelWarmup()
                        stopService(Intent(this@MainActivity, PhoneRuckTrackingService::class.java))
                    },
                    onPauseRuck = { trackingService?.pauseTracking() },
                    onResumeRuck = { trackingService?.resumeTracking() },
                    onStopRuck = {
                        trackingService?.stopAndSaveWorkout(
                            healthConnectSyncEnabled = userSettings.healthConnectSyncEnabled,
                        ) { savedWorkout ->
                            stopService(Intent(this@MainActivity, PhoneRuckTrackingService::class.java))
                            currentScreen = AppScreen.Detail(savedWorkout.id)
                        }
                    },
                    onBack = { currentScreen = returnScreenFromRecord },
                )
            }
            is AppScreen.Detail -> {
                val selectedWorkout = workouts.find { it.id == screen.workoutId }
                if (selectedWorkout != null) {
                    WorkoutDetailScreen(
                        workout = selectedWorkout,
                        units = profileState.activeProfile.units,
                        birthDateIso = profileState.activeProfile.birthDateIso,
                        activeProfile = profileState.activeProfile,
                        bodyCompositionSamples = bodyCompositionSamples,
                        mapType = profileState.mapType,
                        csvExportThinningIntervalSec = userSettings.csvExportThinningIntervalSec,
                        onHealthConnectBadgeClick = {
                            val realWorkouts = workouts.filter { !TestRuckDataGenerator.isTestWorkoutId(it.id) }
                            val cluster = WorkoutUnionMerger.findClusterForWorkout(selectedWorkout, realWorkouts)
                            pendingHcApprovalQueue = listOf(cluster)
                        },
                        onMapTypeChange = { mapType ->
                            val next = profileStorage.updateMapType(mapType)
                            onProfileStateChanged(next)
                            ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                        },
                        onOpenSettings = {
                            returnScreenFromSettings = screen
                            currentScreen = AppScreen.Settings
                        },
                        onBack = { currentScreen = AppScreen.History },
                    )
                } else {
                    currentScreen = AppScreen.History
                }
            }
            is AppScreen.Settings -> {
                SettingsScreen(
                    currentSettings = userSettings,
                    profileState = profileState,
                    onSelectProfile = { profileId ->
                        val next = profileStorage.selectProfile(profileId)
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(
                            bodyWeightKg = next.activeProfile.userBodyWeightKg,
                            userAge = next.activeProfile.effectiveAgeYears(),
                            userSexIsMale = next.activeProfile.gender != ProfileGender.FEMALE,
                            restingHeartRate = next.activeProfile.effectiveRestingHeartRateBpm(),
                        )
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onSetDefaultProfile = { profileId ->
                        val next = profileStorage.setDefaultProfile(profileId)
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(
                            bodyWeightKg = next.activeProfile.userBodyWeightKg,
                            userAge = next.activeProfile.effectiveAgeYears(),
                            userSexIsMale = next.activeProfile.gender != ProfileGender.FEMALE,
                            restingHeartRate = next.activeProfile.effectiveRestingHeartRateBpm(),
                        )
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateProfileUnits = { profileId, transform ->
                        val next = profileStorage.updateProfileUnits(profileId, transform)
                        onProfileStateChanged(next)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateProfileBiometrics = { profileId, bodyWeightKg, heightCm ->
                        val next = profileStorage.updateProfileBiometrics(
                            profileId = profileId,
                            bodyWeightKg = bodyWeightKg,
                            heightCm = heightCm,
                        )
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(bodyWeightKg = next.activeProfile.userBodyWeightKg)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateProfileBirthDate = { profileId, birthDateIso ->
                        val next = profileStorage.updateProfileBiometrics(
                            profileId = profileId,
                            updateBirthDate = true,
                            birthDateIso = birthDateIso,
                        )
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(userAge = next.activeProfile.effectiveAgeYears())
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateProfileGender = { profileId, gender ->
                        val next = profileStorage.updateProfileBiometrics(
                            profileId = profileId,
                            gender = gender,
                        )
                        onProfileStateChanged(next)
                        if (gender == ProfileGender.MALE || gender == ProfileGender.FEMALE) {
                            userSettings = userSettings.copy(userSexIsMale = gender == ProfileGender.MALE)
                        }
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateProfileRestingHeartRate = { profileId, restingHeartRateBpm ->
                        val next = profileStorage.updateProfileBiometrics(
                            profileId = profileId,
                            updateRestingHeartRate = true,
                            restingHeartRateBpm = restingHeartRateBpm,
                            restingHeartRateUpdatedAtEpochMillis = restingHeartRateBpm?.let { System.currentTimeMillis() },
                        )
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(
                            restingHeartRate = next.activeProfile.effectiveRestingHeartRateBpm(),
                        )
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateProfileCorrectedMet = { profileId, enabled ->
                        val latestBodyFat = bodyCompositionSamples
                            .sortedByDescending { it.timestampEpochMillis }
                            .firstNotNullOfOrNull { it.bodyFatPercent?.takeIf { bf -> bf in 3.0..65.0 } }
                        val latestMuscle = bodyCompositionSamples
                            .sortedByDescending { it.timestampEpochMillis }
                            .firstNotNullOfOrNull { it.effectiveMuscleMassPercent()?.takeIf { mm -> mm in 15.0..95.0 } }
                        val next = profileStorage.updateProfileBiometrics(
                            profileId = profileId,
                            useCorrectedMet = enabled,
                            updateBodyComposition = latestBodyFat != null || latestMuscle != null,
                            bodyFatPercent = latestBodyFat,
                            muscleMassPercent = latestMuscle,
                        )
                        onProfileStateChanged(next)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onRenameProfile = { profileId, newName ->
                        val next = profileStorage.renameProfile(profileId, newName)
                        onProfileStateChanged(next)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onCreateProfile = { name, units, bodyWeightKg, heightCm, setAsDefault ->
                        val next = profileStorage.createProfile(
                            name = name,
                            units = units,
                            setAsDefault = setAsDefault,
                            userBodyWeightKg = bodyWeightKg,
                            userHeightCm = heightCm,
                        )
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(bodyWeightKg = next.activeProfile.userBodyWeightKg)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onDeleteProfile = { profileId ->
                        val next = profileStorage.deleteProfile(profileId)
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(bodyWeightKg = next.activeProfile.userBodyWeightKg)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdatePackWeightPreset = { index, weightKg ->
                        val next = profileStorage.updatePackWeightPreset(index, weightKg)
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(packWeightPresetsKg = next.packWeightPresetsKg)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onResetPackWeightPresets = {
                        val next = profileStorage.resetPackWeightPresets()
                        onProfileStateChanged(next)
                        userSettings = userSettings.copy(packWeightPresetsKg = next.packWeightPresetsKg)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateNightMode = { nightMode ->
                        val next = profileStorage.updateNightMode(nightMode)
                        onProfileStateChanged(next)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateMapType = { mapType ->
                        val next = profileStorage.updateMapType(mapType)
                        onProfileStateChanged(next)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateAutoPauseEnabled = { enabled ->
                        val next = profileStorage.updateAutoPauseEnabled(enabled)
                        onProfileStateChanged(next)
                        trackingService?.setAutoPauseEnabled(enabled)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    onUpdateDemTerrainSlopeEnabled = { enabled ->
                        val next = profileStorage.updateDemTerrainSlopeEnabled(enabled)
                        onProfileStateChanged(next)
                        trackingService?.setDemTerrainSlopeEnabled(enabled)
                        ProfileSyncSender.syncToWear(applicationContext, next, profileStorage)
                    },
                    totalWorkoutCount = workouts.size,
                    bodyCompositionSamples = bodyCompositionSamples,
                    healthConnectState = healthConnectState,
                    healthConnectStatusMessage = healthConnectStatusMessage,
                    isHealthConnectSyncing = isHealthConnectSyncing,
                    onRequestHealthConnectPermissions = { requestHealthConnectPermissions() },
                    onOpenHealthConnectSettings = { openHealthConnectSettings() },
                    onSyncHealthConnectBothWays = syncHealthConnectBothWays,
                    onImportHealthConnectBodyStats = importHealthConnectBodyStats,
                    onExportWorkoutsToHealthConnect = exportWorkoutsToHealthConnect,
                    onLogManualBodyStats = { heightCm, weightKg, bodyFatPct, musclePct, sendToHc ->
                        val effectiveWeightForLean = weightKg ?: profileState.activeProfile.userBodyWeightKg
                        val leanKg = if (musclePct != null && effectiveWeightForLean > 0.0) {
                            effectiveWeightForLean * (musclePct / 100.0)
                        } else {
                            null
                        }
                        val sample = BodyCompositionSample(
                            id = "manual_bc_${UUID.randomUUID()}",
                            timestampEpochMillis = System.currentTimeMillis(),
                            heightCm = heightCm,
                            weightKg = weightKg,
                            bodyFatPercent = bodyFatPct,
                            leanBodyMassKg = leanKg,
                            muscleMassPercent = musclePct,
                            source = BodyCompositionSample.SOURCE_MANUAL,
                        )
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                db.bodyCompositionDao().insertSample(sample.toEntity())
                            }
                            if (weightKg != null || heightCm != null || bodyFatPct != null || musclePct != null) {
                                val updatedProfile = profileStorage.updateProfileBiometrics(
                                    profileId = profileState.activeProfile.id,
                                    bodyWeightKg = weightKg,
                                    heightCm = heightCm,
                                    updateBodyComposition = bodyFatPct != null || musclePct != null,
                                    bodyFatPercent = bodyFatPct,
                                    muscleMassPercent = musclePct,
                                )
                                onProfileStateChanged(updatedProfile)
                                userSettings = userSettings.copy(
                                    bodyWeightKg = updatedProfile.activeProfile.userBodyWeightKg,
                                )
                                ProfileSyncSender.syncToWear(applicationContext, updatedProfile, profileStorage)
                            }
                            if (sendToHc) {
                                val wrote = withContext(Dispatchers.IO) {
                                    HealthConnectManager.writeBodyCompositionToHealthConnect(
                                        applicationContext,
                                        sample,
                                    )
                                }
                                healthConnectStatusMessage = if (wrote) {
                                    "Saved body stats & sent to Health Connect."
                                } else {
                                    "Saved body stats locally (Health Connect write skipped)."
                                }
                            } else {
                                healthConnectStatusMessage = "Saved body stats to Progression."
                            }
                        }
                    },
                    onBuildFullBackupJson = {
                        FullBackupExporterImporter.exportToJson(
                            workouts = workouts,
                            profileState = profileState,
                            userSettings = userSettings,
                            bodyCompositionSamples = bodyCompositionSamples,
                        )
                    },
                    onBuildAllWorkoutsCsv = {
                        CsvExporterImporter.exportAllWorkoutsToCsv(workouts)
                    },
                    onRestoreFullBackup = { archive ->
                        if (archive.workouts.isNotEmpty() || archive.bodyCompositionSamples.isNotEmpty()) {
                            scope.launch(Dispatchers.IO) {
                                if (archive.workouts.isNotEmpty()) {
                                    val entities = archive.workouts.map { workout ->
                                        workout.toEntity(
                                            samplesJson = gson.toJson(workout.samples),
                                            splitsJson = gson.toJson(workout.splits),
                                        )
                                    }
                                    db.workoutDao().insertWorkouts(entities)
                                }
                                if (archive.bodyCompositionSamples.isNotEmpty()) {
                                    db.bodyCompositionDao().insertSamples(
                                        archive.bodyCompositionSamples.map { it.toEntity() },
                                    )
                                }
                            }
                        }
                        archive.profileState?.let { restoredProfiles ->
                            val saved = profileStorage.saveState(
                                restoredProfiles.copy(updatedAtEpochMillis = System.currentTimeMillis()),
                            )
                            onProfileStateChanged(saved)
                            userSettings = (archive.userSettings ?: userSettings).copy(
                                bodyWeightKg = saved.activeProfile.userBodyWeightKg,
                                packWeightPresetsKg = saved.packWeightPresetsKg,
                            )
                            ProfileSyncSender.syncToWear(applicationContext, saved, profileStorage)
                        } ?: archive.userSettings?.let { restoredSettings ->
                            userSettings = restoredSettings
                        }
                    },
                    testWorkoutCount = testWorkoutCount,
                    onLoadTestData = loadTestData,
                    onClearTestData = clearTestData,
                    onOpenLegal = { docId ->
                        returnScreenFromLegal = AppScreen.Settings
                        currentScreen = AppScreen.Legal(docId)
                    },
                    onSaveSettings = { updated -> userSettings = updated },
                    onBack = { currentScreen = returnScreenFromSettings },
                )
            }
        }

        pendingHcApprovalQueue.firstOrNull()?.let { cluster ->
            HealthConnectApprovalDialog(
                cluster = cluster,
                units = profileState.activeProfile.units,
                isSending = isApprovingHcExport,
                onApproveAndSend = { override ->
                    approveAndExportCluster(cluster, override)
                    pendingHcApprovalQueue = pendingHcApprovalQueue.drop(1)
                },
                onDismiss = {
                    pendingHcApprovalQueue = pendingHcApprovalQueue.drop(1)
                },
            )
        }
    }

    companion object {
        private const val KEY_POCKET_LOCK_ACTIVE = "pocket_lock_active"
        private const val KEY_POCKET_LOCK_BRIGHTNESS = "pocket_lock_brightness"
        private const val DEFAULT_POCKET_LOCK_BRIGHTNESS = 0.95f
        private const val MIN_POCKET_LOCK_BRIGHTNESS = 0.05f
    }
}
