package com.example.derfuchsgevaltmarsch.wear.presentation

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.wear.ambient.AmbientLifecycleObserver
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfileStorage
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.wear.service.LiveMetrics
import com.example.derfuchsgevaltmarsch.wear.service.RuckTrackingService
import com.example.derfuchsgevaltmarsch.wear.service.TrackingState
import com.example.derfuchsgevaltmarsch.wear.sync.WearProfileSyncClient
import com.example.derfuchsgevaltmarsch.wear.sync.WearWorkoutOutbox
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var trackingService by mutableStateOf<RuckTrackingService?>(null)
    private var isBound = false

    private var lastCompletedWorkout by mutableStateOf<Workout?>(null)

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var profileStorage: SettingsProfileStorage
    private var currentTrackingState: TrackingState = TrackingState.IDLE

    private var isAmbientMode by mutableStateOf(false)
    private var ambientUpdateTick by mutableIntStateOf(0)

    private val idleSleepRunnable = Runnable {
        if (currentTrackingState != TrackingState.ACQUIRING_GPS &&
            currentTrackingState != TrackingState.TRACKING &&
            currentTrackingState != TrackingState.PAUSED
        ) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            isAmbientMode = true
        }

        override fun onUpdateAmbient() {
            ambientUpdateTick++
        }

        override fun onExitAmbient() {
            isAmbientMode = false
        }
    }

    private lateinit var ambientObserver: AmbientLifecycleObserver

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(className: ComponentName, service: IBinder) {
            val binder = service as RuckTrackingService.LocalBinder
            trackingService = binder.getService()
            isBound = true
        }

        override fun onServiceDisconnected(arg0: ComponentName) {
            trackingService = null
            isBound = false
        }
    }

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Register Wear OS AmbientLifecycleObserver so the watch stays in the ruck app
        // during ambient/always-on mode instead of minimizing back to the watch face.
        ambientObserver = AmbientLifecycleObserver(this, ambientCallback)
        lifecycle.addObserver(ambientObserver)
        updateScreenAwakePolicy(TrackingState.IDLE)

        requestPermissions()

        val intent = Intent(this, RuckTrackingService::class.java)
        startService(intent)
        bindService(intent, connection, Context.BIND_AUTO_CREATE)

        profileStorage = SettingsProfileStorage(applicationContext)
        val initialProfileState = profileStorage.loadInitialState()

        setContent {
            val service = trackingService
            val state = service?.trackingState?.collectAsState()?.value ?: TrackingState.IDLE
            val metrics = service?.liveMetrics?.collectAsState()?.value ?: LiveMetrics()
            val pendingSyncCount by WearWorkoutOutbox.pendingCountFlow.collectAsState()

            var profileState by remember { mutableStateOf(initialProfileState) }

            LaunchedEffect(state) {
                currentTrackingState = state
                updateScreenAwakePolicy(state)
            }

            LaunchedEffect(service, profileState.disablePaceDriftVibration) {
                service?.setPaceDriftVibrationEnabled(profileState.isPaceDriftVibrationEnabled)
            }

            LaunchedEffect(service, profileState.disableAutoPause) {
                service?.setAutoPauseEnabled(profileState.isAutoPauseEnabled)
            }

            DisposableEffect(profileStorage) {
                val listener = profileStorage.registerChangeListener { updated ->
                    profileState = updated
                }
                onDispose {
                    profileStorage.unregisterChangeListener(listener)
                }
            }

            LaunchedEffect(profileStorage) {
                WearProfileSyncClient.pullLatestFromPhone(
                    context = applicationContext,
                    storage = profileStorage,
                ) { updated ->
                    profileState = updated
                }
            }

            val ambientActive = isAmbientMode && ambientUpdateTick >= 0
            WearApp(
                trackingState = state,
                liveMetrics = metrics,
                lastCompletedWorkout = lastCompletedWorkout,
                profileState = profileState,
                pendingSyncCount = pendingSyncCount,
                isAmbient = ambientActive,
                onRetryPendingSync = {
                    lifecycleScope.launch {
                        WearWorkoutOutbox.syncAllPending(applicationContext)
                    }
                },
                onSelectProfile = { profileId ->
                    val next = profileStorage.selectProfile(profileId)
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onSetDefaultProfile = { profileId ->
                    val next = profileStorage.setDefaultProfile(profileId)
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onUpdateProfileUnits = { profileId, transform ->
                    val next = profileStorage.updateProfileUnits(profileId, transform)
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onUpdateProfileBiometrics = { profileId, bodyWeightKg, heightCm ->
                    val next = profileStorage.updateProfileBiometrics(
                        profileId = profileId,
                        bodyWeightKg = bodyWeightKg,
                        heightCm = heightCm,
                    )
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onRenameProfile = { profileId, newName ->
                    val next = profileStorage.renameProfile(profileId, newName)
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onUpdatePackWeightPreset = { index, weightKg ->
                    val next = profileStorage.updatePackWeightPreset(index, weightKg)
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onResetPackWeightPresets = {
                    val next = profileStorage.resetPackWeightPresets()
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onUpdateNightMode = { nightMode ->
                    val next = profileStorage.updateNightMode(nightMode)
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onUpdateMapType = { mapType ->
                    val next = profileStorage.updateMapType(mapType)
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onUpdatePaceDriftVibrationEnabled = { enabled ->
                    val next = profileStorage.updatePaceDriftVibrationEnabled(enabled)
                    profileState = next
                    service?.setPaceDriftVibrationEnabled(enabled)
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onUpdateAutoPauseEnabled = { enabled ->
                    val next = profileStorage.updateAutoPauseEnabled(enabled)
                    profileState = next
                    service?.setAutoPauseEnabled(enabled)
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onCreateCustomProfile = { customName ->
                    val fallbackIndex = profileState.profiles.count { !it.isBuiltIn } + 1
                    val resolvedName = customName.trim().ifEmpty { "Profile $fallbackIndex" }
                    val active = profileState.activeProfile
                    val next = profileStorage.createProfile(
                        name = resolvedName,
                        units = active.units,
                        setAsDefault = false,
                        userBodyWeightKg = active.userBodyWeightKg,
                        userHeightCm = active.userHeightCm,
                    )
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onDeleteProfile = { profileId ->
                    val next = profileStorage.deleteProfile(profileId)
                    profileState = next
                    WearProfileSyncClient.syncToPhone(applicationContext, next, profileStorage)
                },
                onStartTracking = { packWeight, targetPace, terrain ->
                    val saved = profileStorage.updateLastRuckDefaults(
                        packWeightKg = packWeight,
                        targetPaceSecPerMile = targetPace,
                        terrain = terrain,
                    )
                    profileState = saved
                    WearProfileSyncClient.syncToPhone(applicationContext, saved, profileStorage)
                    val active = saved.activeProfile
                    service?.startTracking(
                        packWeight = packWeight,
                        bodyWeight = active.userBodyWeightKg,
                        targetPace = targetPace,
                        terrain = terrain,
                        userAge = active.effectiveAgeYears(),
                        userGender = active.gender,
                        restingHeartRate = active.restingHeartRateBpmOrNull(),
                        metCalibration = active.correctedMetCalibration(),
                        paceDriftVibrationEnabled = saved.isPaceDriftVibrationEnabled,
                        autoPauseEnabled = saved.isAutoPauseEnabled,
                    )
                },
                onForceStartTracking = { service?.forceStartTracking() },
                onCancelWarmup = { service?.cancelWarmup() },
                onPauseTracking = { service?.pauseTracking() },
                onResumeTracking = { service?.resumeTracking() },
                onStopTracking = {
                    service?.stopAndSaveWorkout { completedWorkout ->
                        lastCompletedWorkout = completedWorkout
                    }
                },
                onDismissSummary = {
                    lastCompletedWorkout = null
                },
            )
        }
    }

    private fun requestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.BODY_SENSORS,
            Manifest.permission.ACTIVITY_RECOGNITION,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        requestPermissionsLauncher.launch(permissions.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        updateScreenAwakePolicy(currentTrackingState)
        // Reconcile any confirmation ACKs from phone and retry unconfirmed workouts
        lifecycleScope.launch {
            WearWorkoutOutbox.syncAllPending(applicationContext)
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        // Reset post-stop/idle inactivity grace period on any touch interaction
        updateScreenAwakePolicy(currentTrackingState)
    }

    /**
     * Keeps the Wear OS screen awake continuously while a ruck is active or paused.
     * When stopped/idle, keeps the app open for [STOPPED_IDLE_KEEP_AWAKE_MS] (5 minutes)
     * of inactivity before releasing `FLAG_KEEP_SCREEN_ON` so the watch can sleep.
     */
    private fun updateScreenAwakePolicy(state: TrackingState) {
        mainHandler.removeCallbacks(idleSleepRunnable)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val isActiveRuck = state == TrackingState.ACQUIRING_GPS ||
            state == TrackingState.TRACKING ||
            state == TrackingState.PAUSED
        if (!isActiveRuck) {
            mainHandler.postDelayed(idleSleepRunnable, STOPPED_IDLE_KEEP_AWAKE_MS)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(idleSleepRunnable)
        if (isBound) {
            unbindService(connection)
            isBound = false
        }
    }

    companion object {
        // Keep the watch app open for 5 minutes after a ruck stops/ends (reset on interaction)
        private const val STOPPED_IDLE_KEEP_AWAKE_MS = 5 * 60 * 1000L
    }
}
