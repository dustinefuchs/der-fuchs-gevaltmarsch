package com.example.derfuchsgevaltmarsch.tracking

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.derfuchsgevaltmarsch.MainActivity
import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseAction
import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseDetector
import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseReason
import com.example.derfuchsgevaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgevaltmarsch.core.calculations.ElevationTracker
import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.calculations.GradeEstimator
import com.example.derfuchsgevaltmarsch.core.calculations.KeytelCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.LivePowerSmoother
import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.RawGpsFix
import com.example.derfuchsgevaltmarsch.core.calculations.SlopeSource
import com.example.derfuchsgevaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.StepCadenceTracker
import com.example.derfuchsgevaltmarsch.core.calculations.TerrainSlopeFusion
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.db.WorkoutDatabase
import com.example.derfuchsgevaltmarsch.db.toEntity
import com.example.derfuchsgevaltmarsch.sync.HealthConnectManager
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class PhoneTrackingState {
    IDLE,
    ACQUIRING_GPS,
    TRACKING,
    PAUSED,
    FINISHED,
}

data class LocationPowerSaveAssessment(
    val blocksScreenOffGps: Boolean = false,
    val warningMessage: String? = null,
)

object LocationPowerSaveClassifier {
    const val MODE_NO_CHANGE = 0
    const val MODE_GPS_DISABLED_WHEN_SCREEN_OFF = 1
    const val MODE_ALL_DISABLED_WHEN_SCREEN_OFF = 2
    const val MODE_FOREGROUND_ONLY = 3
    const val MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF = 4

    fun assess(
        isPowerSaveMode: Boolean,
        locationPowerSaveMode: Int,
    ): LocationPowerSaveAssessment {
        if (!isPowerSaveMode) {
            return LocationPowerSaveAssessment(blocksScreenOffGps = false, warningMessage = null)
        }
        return when (locationPowerSaveMode) {
            MODE_ALL_DISABLED_WHEN_SCREEN_OFF -> LocationPowerSaveAssessment(
                blocksScreenOffGps = true,
                warningMessage = "OS Power Saver disables ALL GPS when screen turns off — use Pocket Lock or disable Power Saver.",
            )
            MODE_GPS_DISABLED_WHEN_SCREEN_OFF -> LocationPowerSaveAssessment(
                blocksScreenOffGps = true,
                warningMessage = "OS Power Saver disables GPS when screen turns off — use Pocket Lock or disable Power Saver.",
            )
            MODE_FOREGROUND_ONLY -> LocationPowerSaveAssessment(
                blocksScreenOffGps = true,
                warningMessage = "OS Power Saver restricts GPS to foreground only — use Pocket Lock or disable Power Saver.",
            )
            MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF -> LocationPowerSaveAssessment(
                blocksScreenOffGps = true,
                warningMessage = "OS Power Saver throttles GPS when screen turns off — use Pocket Lock for continuous 1 Hz tracking.",
            )
            else -> LocationPowerSaveAssessment(
                blocksScreenOffGps = true,
                warningMessage = "Power Saving mode is ON — OS may pause GPS when screen locks. Use Pocket Lock to guarantee tracking.",
            )
        }
    }

    fun inspectSystem(powerManager: PowerManager): LocationPowerSaveAssessment {
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            powerManager.locationPowerSaveMode
        } else {
            MODE_NO_CHANGE
        }
        return assess(
            isPowerSaveMode = powerManager.isPowerSaveMode,
            locationPowerSaveMode = mode,
        )
    }
}

data class BackgroundTrackingStatus(
    val isBatteryUnrestricted: Boolean = false,
    val hasForegroundLocation: Boolean = false,
    val isPowerSaveMode: Boolean = false,
    val isOsBlockingScreenOffGps: Boolean = false,
    val locationPowerSaveWarning: String? = null,
) {
    val isFullyConfigured: Boolean
        get() = isBatteryUnrestricted && hasForegroundLocation
}

enum class PaceDriftStatus {
    ON_TARGET,
    TOO_SLOW, // Pace performance low / behind target -> Red
    TOO_FAST, // Pace performance high / ahead of target -> Yellow
}

object PaceDriftClassifier {
    fun classify(
        currentPaceSecPerMile: Double,
        targetPaceSecPerMile: Double,
        toleranceSecPerMile: Double = 60.0,
    ): PaceDriftStatus {
        if (currentPaceSecPerMile <= 0.0 || targetPaceSecPerMile <= 0.0) {
            return PaceDriftStatus.ON_TARGET
        }
        val minAcceptablePace = targetPaceSecPerMile - toleranceSecPerMile
        val maxAcceptablePace = targetPaceSecPerMile + toleranceSecPerMile
        return when {
            currentPaceSecPerMile > maxAcceptablePace -> PaceDriftStatus.TOO_SLOW
            currentPaceSecPerMile < minAcceptablePace -> PaceDriftStatus.TOO_FAST
            else -> PaceDriftStatus.ON_TARGET
        }
    }
}

data class PhoneLiveMetrics(
    val durationSeconds: Long = 0L,
    val distanceMeters: Double = 0.0,
    val currentPaceSecPerMile: Double = 0.0,
    val currentPaceSecPerKm: Double = 0.0,
    val avgPaceSecPerMile: Double = 0.0,
    val avgPaceSecPerKm: Double = 0.0,
    val elevationMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val caloriesPandolf: Double = 0.0,
    val currentMet: Double = 0.0,
    val currentPowerWatts: Double = 0.0,
    val currentGradePercent: Double = 0.0,
    val slopeSource: SlopeSource = SlopeSource.BAROMETER,
    val totalSteps: Long = 0L,
    val currentCadenceSpm: Double = 0.0,
    val avgCadenceSpm: Double = 0.0,
    val avgStrideLengthMeters: Double = 0.0,
    val terrain: TerrainType = TerrainType.DEFAULT,
    val packWeightKg: Double = 14.0,
    val targetPaceSecPerMile: Double = 900.0,
    val isPaceOffTarget: Boolean = false,
    val paceDriftStatus: PaceDriftStatus = PaceDriftStatus.ON_TARGET,
    val samples: List<RuckSample> = emptyList(),
    val gpsAccuracyMeters: Float = 0f,
    val satellitesInUse: Int = 0,
    val warmupElapsedSeconds: Int = 0,
    val warmupMaxSeconds: Int = PhoneRuckTrackingService.WARMUP_AUTO_START_SECONDS,
    val isGpsLockConfirmed: Boolean = false,
    val isAutoPaused: Boolean = false,
    val autoPauseReason: AutoPauseReason = AutoPauseReason.NONE,
    val isOsBlockingScreenOffGps: Boolean = false,
    val locationPowerSaveWarning: String? = null,
    // Strictly gated on external BLE HR monitor connection & sync:
    val isExternalHrSynced: Boolean = false,
    val hrDeviceName: String? = null,
    val currentHeartRate: Int = 0,
    val caloriesHeartRate: Double = 0.0,
    val estimatedVo2Max: Double = 0.0,
)

/**
 * Pure HR gating helper ensuring phone recordings never emit or compute HR-dependent
 * values (BPM, Keytel HR calories, or HR-based VO2 Max) unless an external BLE HR monitor
 * is actively connected and synced.
 */
object PhoneHrGate {

    fun effectiveHeartRate(isExternalHrSynced: Boolean, rawBpm: Int): Int {
        return if (isExternalHrSynced && rawBpm in 1..250) rawBpm else 0
    }

    fun computeHrTickCalories(
        isExternalHrSynced: Boolean,
        heartRateBpm: Int,
        bodyWeightKg: Double,
        ageYears: Int = 30,
        isMale: Boolean = true,
        durationSeconds: Double = 1.0,
        gender: ProfileGender? = null,
    ): Double {
        if (!isExternalHrSynced || heartRateBpm <= 40) return 0.0
        return if (gender != null) {
            KeytelCalculator.calculateSegmentCalories(
                heartRate = heartRateBpm,
                bodyWeightKg = bodyWeightKg,
                ageYears = ageYears,
                gender = gender,
                durationSeconds = durationSeconds,
            )
        } else {
            KeytelCalculator.calculateSegmentCalories(
                heartRate = heartRateBpm,
                bodyWeightKg = bodyWeightKg,
                ageYears = ageYears,
                isMale = isMale,
                durationSeconds = durationSeconds,
            )
        }
    }

    fun computeVo2MaxIfHrSynced(
        isExternalHrSynced: Boolean,
        avgMet: Double,
        avgHeartRate: Int,
        durationSeconds: Long,
        distanceMeters: Double,
        ageYears: Int = Vo2MaxCalculator.DEFAULT_AGE_YEARS,
        restingHeartRate: Int = Vo2MaxCalculator.DEFAULT_RESTING_HR,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
    ): Double {
        if (!isExternalHrSynced || avgHeartRate <= 0) return 0.0
        return Vo2MaxCalculator.estimateVo2Max(
            avgMet = avgMet,
            avgHeartRate = avgHeartRate,
            ageYears = ageYears,
            restingHeartRate = restingHeartRate,
            durationSeconds = durationSeconds,
            distanceMeters = distanceMeters,
            metCalibration = metCalibration,
        )
    }

    fun hasHeartRateData(workout: Workout): Boolean {
        return workout.avgHeartRate > 0 || workout.samples.any { it.heartRate > 0 }
    }
}

class PhoneRuckTrackingService : Service(), SensorEventListener {

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val gson = Gson()

    private lateinit var sensorManager: SensorManager
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationManager: LocationManager
    private lateinit var powerManager: PowerManager
    private lateinit var vibrator: Vibrator
    private lateinit var bleHrManager: BleHeartRateMonitorManager

    private var wakeLock: PowerManager.WakeLock? = null
    private var pocketScreenWakeLock: PowerManager.WakeLock? = null
    private var isForegroundActive: Boolean = false
    private var isLocationUpdatesActive: Boolean = false
    private var gnssCallbackRegistered: Boolean = false
    private var powerReceiverRegistered: Boolean = false

    private lateinit var gnssThread: HandlerThread
    private lateinit var gnssHandler: Handler
    private var lastLocationRestartMs: Long = 0L
    private var lastNotificationUpdateMs: Long = 0L

    private val _trackingState = MutableStateFlow(PhoneTrackingState.IDLE)
    val trackingState: StateFlow<PhoneTrackingState> = _trackingState.asStateFlow()

    private val _liveMetrics = MutableStateFlow(PhoneLiveMetrics())
    val liveMetrics: StateFlow<PhoneLiveMetrics> = _liveMetrics.asStateFlow()

    val bleHrState: StateFlow<BleHrUiState>
        get() = bleHrManager.state

    private var packWeightKg: Double = 14.0
    private var bodyWeightKg: Double = 80.0
    private var userAgeYears: Int = Vo2MaxCalculator.DEFAULT_AGE_YEARS
    private var userGender: ProfileGender = ProfileGender.UNSPECIFIED
    private var userRestingHeartRate: Int? = null
    private var metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD
    private var targetPaceSecPerMile: Double = 900.0
    private var targetPaceToleranceSec: Double = 60.0
    private var terrain: TerrainType = TerrainType.DEFAULT

    private var warmupStartTimeMillis: Long = 0L
    private var startTimeMillis: Long = 0L
    private var pausedAccumulatedMs: Long = 0L
    private var lastPauseTimeMs: Long = 0L

    private val isLocationPermittedState: Boolean
        get() = _trackingState.value == PhoneTrackingState.ACQUIRING_GPS ||
            _trackingState.value == PhoneTrackingState.TRACKING ||
            (_trackingState.value == PhoneTrackingState.PAUSED && isAutoPausedSession)

    private val samples = mutableListOf<RuckSample>()
    private val gpsFilter = GpsLocationFilter()
    private val elevationTracker = ElevationTracker()
    private val stepCadenceTracker = StepCadenceTracker()
    private val autoPauseDetector = AutoPauseDetector()
    @Volatile
    private var autoPauseEnabled: Boolean = true
    @Volatile
    private var demTerrainSlopeEnabled: Boolean = false
    private var isAutoPausedSession: Boolean = false
    @Volatile
    private var pendingSegmentBreak: Boolean = false
    private var hasBackfilledInitialGps: Boolean = false
    private var lastValidGpsTimestampMs: Long = 0L
    private var lastAnyGpsCallbackMs: Long = 0L
    private var lastGpsBearingDegrees: Double? = null
    private var satellitesInUse: Int = 0
    private var hasBarometerSensor: Boolean = false
    private val gradeEstimator = GradeEstimator()
    private val terrainSlopeFusion = TerrainSlopeFusion()
    private val livePowerSmoother = LivePowerSmoother()
    private lateinit var demTileCache: TerrariumDemTileCache

    private var totalDistanceMeters: Double = 0.0
    private var totalElevationGainMeters: Double = 0.0
    private var totalCaloriesPandolf: Double = 0.0
    private var totalCaloriesHeartRate: Double = 0.0
    private var heartRateSum: Long = 0L
    private var heartRateSampleCount: Int = 0

    private var timerJob: Job? = null
    private var lastVibrationTimeMs: Long = 0L

    private val powerAndScreenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (!isLocationPermittedState) return
            when (action) {
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,
                Intent.ACTION_SCREEN_OFF,
                -> {
                    // Never pause on screen lock or power saver toggle — keep wake lock & diagnostics updated.
                    acquireWakeLock()
                    val assessment = LocationPowerSaveClassifier.inspectSystem(powerManager)
                    _liveMetrics.value = _liveMetrics.value.copy(
                        isOsBlockingScreenOffGps = assessment.blocksScreenOffGps,
                        locationPowerSaveWarning = assessment.warningMessage,
                    )
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT,
                -> {
                    acquireWakeLock()
                    val assessment = LocationPowerSaveClassifier.inspectSystem(powerManager)
                    _liveMetrics.value = _liveMetrics.value.copy(
                        isOsBlockingScreenOffGps = assessment.blocksScreenOffGps,
                        locationPowerSaveWarning = assessment.warningMessage,
                    )
                    // If the OS suspended GNSS while the screen was off, re-register immediately on wake
                    // instead of waiting for the 45s stall watchdog.
                    gnssHandler.post {
                        if (!isLocationPermittedState) return@post
                        val now = System.currentTimeMillis()
                        val lastActivityMs = maxOf(lastAnyGpsCallbackMs, lastLocationRestartMs, startTimeMillis)
                        if ((now - lastActivityMs) >= SCREEN_WAKE_GPS_KICK_MS) {
                            restartLocationUpdates()
                        }
                    }
                }
            }
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            when (_trackingState.value) {
                PhoneTrackingState.ACQUIRING_GPS -> {
                    processWarmupTick()
                    if (isLocationPermittedState) {
                        gnssHandler.postDelayed(this, 1000L)
                    }
                }
                PhoneTrackingState.TRACKING -> {
                    processTick()
                    if (isLocationPermittedState) {
                        gnssHandler.postDelayed(this, 1000L)
                    }
                }
                PhoneTrackingState.PAUSED -> {
                    if (isAutoPausedSession) {
                        processAutoPausedTick()
                        if (isLocationPermittedState) {
                            gnssHandler.postDelayed(this, 1000L)
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    inner class LocalBinder : Binder() {
        fun getService(): PhoneRuckTrackingService = this@PhoneRuckTrackingService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        hasBarometerSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE) != null
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        powerManager = getSystemService(POWER_SERVICE) as PowerManager
        bleHrManager = BleHeartRateMonitorManager(applicationContext)
        demTileCache = TerrariumDemTileCache(applicationContext, serviceScope)

        gnssThread = HandlerThread("PhoneRuckGnssThread").apply { start() }
        gnssHandler = Handler(gnssThread.looper)

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }

        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Ensure foreground promotion happens immediately whenever started via startForegroundService
        // so the OS never suspends or kills tracking when the phone screen locks.
        if (!isForegroundActive) {
            val statusText = when (_trackingState.value) {
                PhoneTrackingState.PAUSED -> "Ruck paused"
                else -> "Recording ruck on phone..."
            }
            startForegroundServiceNotification(statusText)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopTimer()
        unregisterPowerAndScreenReceiver()
        unregisterSensors()
        stopLocationUpdates()
        releasePocketScreenWakeLock()
        releaseWakeLock()
        isForegroundActive = false
        bleHrManager.release()
        gnssThread.quitSafely()
        serviceScope.cancel()
        super.onDestroy()
    }

    fun hasBlePermissions(): Boolean = bleHrManager.hasBlePermissions()

    fun startHrScan() {
        bleHrManager.startScan()
    }

    fun stopHrScan() {
        bleHrManager.stopScan()
    }

    fun connectHrMonitor(address: String, displayName: String? = null) {
        bleHrManager.connect(address, displayName)
    }

    fun disconnectHrMonitor() {
        bleHrManager.disconnect()
        // Immediately reflect disconnection in live metrics so HR UI disappears right away
        _liveMetrics.value = _liveMetrics.value.copy(
            isExternalHrSynced = false,
            hrDeviceName = null,
            currentHeartRate = 0,
            caloriesHeartRate = 0.0,
            estimatedVo2Max = 0.0,
        )
    }

    fun setAutoPauseEnabled(enabled: Boolean) {
        autoPauseEnabled = enabled
        if (!enabled) {
            autoPauseDetector.reset()
            if (_trackingState.value == PhoneTrackingState.PAUSED && isAutoPausedSession) {
                resumeTracking()
            }
        }
    }

    fun setDemTerrainSlopeEnabled(enabled: Boolean) {
        demTerrainSlopeEnabled = enabled
        if (enabled) {
            if (gpsFilter.hasValidFix) {
                demTileCache.prefetchAround(gpsFilter.currentLatitude, gpsFilter.currentLongitude)
            }
        } else {
            val fallbackSource = if (hasBarometerSensor) SlopeSource.BAROMETER else SlopeSource.GPS
            if (_liveMetrics.value.slopeSource == SlopeSource.DEM) {
                _liveMetrics.value = _liveMetrics.value.copy(slopeSource = fallbackSource)
            }
        }
    }

    fun startTracking(
        packWeight: Double,
        bodyWeight: Double,
        targetPace: Double,
        terrain: TerrainType = TerrainType.DEFAULT,
        userAge: Int = Vo2MaxCalculator.DEFAULT_AGE_YEARS,
        userGender: ProfileGender = ProfileGender.UNSPECIFIED,
        restingHeartRate: Int? = null,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
        autoPauseEnabled: Boolean = this.autoPauseEnabled,
        demTerrainSlopeEnabled: Boolean = this.demTerrainSlopeEnabled,
    ) {
        if (isLocationPermittedState) return

        this.packWeightKg = packWeight
        this.bodyWeightKg = bodyWeight
        this.userAgeYears = userAge.coerceIn(14, 90)
        this.userGender = userGender
        this.userRestingHeartRate = restingHeartRate?.takeIf { it in 35..110 }
        this.metCalibration = metCalibration
        this.targetPaceSecPerMile = targetPace
        this.terrain = terrain
        this.autoPauseEnabled = autoPauseEnabled
        this.demTerrainSlopeEnabled = demTerrainSlopeEnabled

        warmupStartTimeMillis = System.currentTimeMillis()
        startTimeMillis = warmupStartTimeMillis
        pausedAccumulatedMs = 0L
        lastPauseTimeMs = 0L
        synchronized(samples) {
            samples.clear()
        }
        gpsFilter.reset(warmupStartTimeMillis)
        elevationTracker.reset()
        stepCadenceTracker.reset()
        autoPauseDetector.reset()
        isAutoPausedSession = false
        pendingSegmentBreak = false
        hasBackfilledInitialGps = false
        lastValidGpsTimestampMs = 0L
        lastAnyGpsCallbackMs = 0L
        lastGpsBearingDegrees = null
        satellitesInUse = 0
        gradeEstimator.reset()
        terrainSlopeFusion.reset()
        livePowerSmoother.reset()
        totalDistanceMeters = 0.0
        totalElevationGainMeters = 0.0
        totalCaloriesPandolf = 0.0
        totalCaloriesHeartRate = 0.0
        heartRateSum = 0L
        heartRateSampleCount = 0

        val hrState = bleHrManager.state.value
        val powerAssessment = LocationPowerSaveClassifier.inspectSystem(powerManager)
        lastLocationRestartMs = warmupStartTimeMillis
        lastNotificationUpdateMs = warmupStartTimeMillis
        _liveMetrics.value = PhoneLiveMetrics(
            terrain = terrain,
            packWeightKg = packWeight,
            targetPaceSecPerMile = targetPace,
            warmupElapsedSeconds = 0,
            warmupMaxSeconds = WARMUP_AUTO_START_SECONDS,
            isGpsLockConfirmed = false,
            isOsBlockingScreenOffGps = powerAssessment.blocksScreenOffGps,
            locationPowerSaveWarning = powerAssessment.warningMessage,
            isExternalHrSynced = hrState.isHrEnabled,
            hrDeviceName = if (hrState.isHrEnabled) hrState.connectedDeviceName else null,
            currentHeartRate = PhoneHrGate.effectiveHeartRate(hrState.isHrEnabled, hrState.liveHeartRateBpm),
        )

        // Start in brief GPS lock warm-up so cold-start outliers settle before recording point #1
        _trackingState.value = PhoneTrackingState.ACQUIRING_GPS
        acquireWakeLock()
        startForegroundServiceNotification("Acquiring GPS lock...")
        registerPowerAndScreenReceiver()
        registerSensors()
        startLocationUpdates()
        startTimer()
    }

    /**
     * Immediately starts active recording without waiting for full GPS lock warm-up.
     */
    fun forceStartTracking() {
        gnssHandler.post {
            beginActiveRecording()
        }
    }

    /**
     * Cancels pre-start GPS warm-up cleanly, stopping all location & sensor listeners immediately.
     */
    fun cancelWarmup() {
        if (_trackingState.value != PhoneTrackingState.ACQUIRING_GPS) return
        _trackingState.value = PhoneTrackingState.IDLE
        stopTimer()
        unregisterPowerAndScreenReceiver()
        unregisterSensors()
        stopLocationUpdates()
        releasePocketScreenWakeLock()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        isForegroundActive = false
        _liveMetrics.value = PhoneLiveMetrics()
    }

    private fun processWarmupTick() {
        if (_trackingState.value != PhoneTrackingState.ACQUIRING_GPS) return
        val now = System.currentTimeMillis()
        val warmupSec = ((now - warmupStartTimeMillis) / 1000L).toInt().coerceAtLeast(0)

        if (gpsFilter.hasValidFix || warmupSec >= WARMUP_AUTO_START_SECONDS) {
            beginActiveRecording()
            return
        }

        val liveAcc = gpsFilter.warmupAccuracyMeters.takeIf { it.isFinite() && it < 500f } ?: 0f
        _liveMetrics.value = _liveMetrics.value.copy(
            warmupElapsedSeconds = warmupSec,
            warmupMaxSeconds = WARMUP_AUTO_START_SECONDS,
            gpsAccuracyMeters = liveAcc,
            satellitesInUse = satellitesInUse,
            isGpsLockConfirmed = false,
        )
    }

    private fun beginActiveRecording() {
        if (_trackingState.value != PhoneTrackingState.ACQUIRING_GPS) return
        val now = System.currentTimeMillis()
        startTimeMillis = now
        pausedAccumulatedMs = 0L
        lastPauseTimeMs = 0L
        lastLocationRestartMs = now
        lastNotificationUpdateMs = now
        gpsFilter.resetSessionFom()
        elevationTracker.markRebaselineOnNextReading()
        stepCadenceTracker.reset()
        autoPauseDetector.reset()
        isAutoPausedSession = false
        pendingSegmentBreak = false
        gradeEstimator.reset()
        terrainSlopeFusion.reset()
        livePowerSmoother.reset()
        synchronized(samples) {
            samples.clear()
        }
        hasBackfilledInitialGps = gpsFilter.hasValidFix
        totalDistanceMeters = 0.0
        totalElevationGainMeters = 0.0
        totalCaloriesPandolf = 0.0
        totalCaloriesHeartRate = 0.0
        heartRateSum = 0L
        heartRateSampleCount = 0

        _trackingState.value = PhoneTrackingState.TRACKING
        val currentAcc = gpsFilter.currentAccuracyMeters.takeIf { it.isFinite() && it < 500f } ?: 0f
        _liveMetrics.value = _liveMetrics.value.copy(
            durationSeconds = 0L,
            distanceMeters = 0.0,
            gpsAccuracyMeters = currentAcc,
            satellitesInUse = satellitesInUse,
            isGpsLockConfirmed = gpsFilter.hasValidFix,
            isAutoPaused = false,
            autoPauseReason = AutoPauseReason.NONE,
        )
        updateNotification("Recording ruck on phone...")
        vibrateShortStartConfirmation()
    }

    fun pauseTracking() {
        val state = _trackingState.value
        if (state != PhoneTrackingState.TRACKING && !(state == PhoneTrackingState.PAUSED && isAutoPausedSession)) return
        val now = System.currentTimeMillis()
        if (state == PhoneTrackingState.TRACKING) {
            lastPauseTimeMs = now
        }
        isAutoPausedSession = false
        pendingSegmentBreak = true
        autoPauseDetector.reset()
        gpsFilter.markPauseBoundary(now)
        elevationTracker.markRebaselineOnNextReading()
        stepCadenceTracker.markRebaselineOnNextReading()
        gradeEstimator.reset()
        terrainSlopeFusion.reset()
        livePowerSmoother.reset()
        lastGpsBearingDegrees = null
        _trackingState.value = PhoneTrackingState.PAUSED
        _liveMetrics.value = _liveMetrics.value.copy(
            isAutoPaused = false,
            autoPauseReason = AutoPauseReason.NONE,
            currentPaceSecPerMile = 0.0,
            currentPaceSecPerKm = 0.0,
            currentPowerWatts = 0.0,
            currentCadenceSpm = 0.0,
            isPaceOffTarget = false,
            paceDriftStatus = PaceDriftStatus.ON_TARGET,
        )
        stopTimer()
        releasePocketScreenWakeLock()
        // Never request location updates while manually paused or not actively recording
        stopLocationUpdates()
        updateNotification("Ruck paused")
    }

    fun resumeTracking() {
        if (_trackingState.value != PhoneTrackingState.PAUSED) return
        val now = System.currentTimeMillis()
        pausedAccumulatedMs += (now - lastPauseTimeMs)
        isAutoPausedSession = false
        pendingSegmentBreak = true
        autoPauseDetector.onManualResume()
        _trackingState.value = PhoneTrackingState.TRACKING
        gpsFilter.markPauseBoundary(now)
        elevationTracker.markRebaselineOnNextReading()
        stepCadenceTracker.markRebaselineOnNextReading()
        gradeEstimator.reset()
        terrainSlopeFusion.reset()
        livePowerSmoother.reset()
        lastGpsBearingDegrees = null
        acquireWakeLock()
        lastLocationRestartMs = now
        _liveMetrics.value = _liveMetrics.value.copy(
            isAutoPaused = false,
            autoPauseReason = AutoPauseReason.NONE,
        )
        startLocationUpdates()
        startTimer()
        updateNotification("Recording ruck on phone...")
    }

    fun stopAndSaveWorkout(
        healthConnectSyncEnabled: Boolean = false,
        onComplete: (Workout) -> Unit,
    ) {
        if (_trackingState.value == PhoneTrackingState.IDLE) return

        if (_trackingState.value == PhoneTrackingState.PAUSED) {
            pausedAccumulatedMs += (System.currentTimeMillis() - lastPauseTimeMs)
        }

        isAutoPausedSession = false
        autoPauseDetector.reset()
        _trackingState.value = PhoneTrackingState.FINISHED
        stopTimer()
        unregisterPowerAndScreenReceiver()
        unregisterSensors()
        stopLocationUpdates()
        releasePocketScreenWakeLock()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        isForegroundActive = false

        val endTime = System.currentTimeMillis()
        val durationSec = ((endTime - startTimeMillis - pausedAccumulatedMs) / 1000L).coerceAtLeast(1L)
        val avgPaceKm = if (totalDistanceMeters > 0) (durationSec.toDouble() / (totalDistanceMeters / 1000.0)) else 0.0
        val avgPaceMile = if (totalDistanceMeters > 0) (durationSec.toDouble() / (totalDistanceMeters / 1609.344)) else 0.0

        val recordedSamples = synchronized(samples) { samples.toList() }
        val hrs = recordedSamples.map { it.heartRate }.filter { it > 0 }
        val hasHrData = hrs.isNotEmpty()
        val avgHr = if (hasHrData) hrs.average().toInt() else 0
        val maxHr = if (hasHrData) hrs.maxOrNull() ?: 0 else 0
        val finalCaloriesHr = if (hasHrData) totalCaloriesHeartRate else 0.0

        val effectiveRhr = userRestingHeartRate ?: Vo2MaxCalculator.DEFAULT_RESTING_HR
        val sweatLoss = PostWorkoutInsightsCalculator.estimateSweatLossMl(
            durationSeconds = durationSec,
            totalCaloriesBurned = totalCaloriesPandolf,
            packWeightKg = packWeightKg,
        )
        val recoveryHours = PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(
            durationSeconds = durationSec,
            bodyWeightKg = bodyWeightKg,
            packWeightKg = packWeightKg,
            avgHeartRate = avgHr,
            userAge = userAgeYears,
            restingHeartRate = userRestingHeartRate,
        )
        val avgMet = PandolfCalculator.calculateAverageMet(
            totalCaloriesKcal = totalCaloriesPandolf,
            bodyWeightKg = bodyWeightKg,
            durationSeconds = durationSec,
            metCalibration = metCalibration,
        )
        val estimatedVo2Max = PhoneHrGate.computeVo2MaxIfHrSynced(
            isExternalHrSynced = hasHrData,
            avgMet = avgMet,
            avgHeartRate = avgHr,
            durationSeconds = durationSec,
            distanceMeters = totalDistanceMeters,
            ageYears = userAgeYears,
            restingHeartRate = effectiveRhr,
            metCalibration = metCalibration,
        )

        val finalSteps = stepCadenceTracker.totalSteps
        val avgCadenceSpm = stepCadenceTracker.averageCadenceSpm(durationSec)
        val avgStrideMeters = stepCadenceTracker.averageStrideLengthMeters(totalDistanceMeters)
        val energySplit = PandolfCalculator.splitActiveAndTotalCalories(
            totalCaloriesKcal = totalCaloriesPandolf,
            bodyWeightKg = bodyWeightKg,
            durationSeconds = durationSec,
            metCalibration = metCalibration,
        )
        val powerValues = recordedSamples.map { it.powerWatts }.filter { it > 0.0 }
        val extraMetrics = buildMap {
            put(MetricKeys.ACTIVE_CALORIES_KCAL, energySplit.activeKcal)
            put(MetricKeys.TOTAL_CALORIES_KCAL, energySplit.totalKcal)
            if (powerValues.isNotEmpty()) {
                put(MetricKeys.AVG_POWER_WATTS, powerValues.average())
                put(MetricKeys.MAX_POWER_WATTS, powerValues.max())
            }
            userRestingHeartRate?.let { put(MetricKeys.RESTING_HR_BPM, it.toDouble()) }
            gpsFilter.averageAcceptedAccuracyMeters?.let { put(MetricKeys.GPS_AVG_FOM_METERS, it) }
        }

        val splits = SplitCalculator.computeSplits(recordedSamples)

        val workout = Workout(
            id = UUID.randomUUID().toString(),
            startTimeEpochMillis = startTimeMillis,
            endTimeEpochMillis = endTime,
            durationSeconds = durationSec,
            distanceMeters = totalDistanceMeters,
            totalElevationGainMeters = totalElevationGainMeters,
            caloriesPandolf = totalCaloriesPandolf,
            caloriesHeartRate = finalCaloriesHr,
            packWeightKg = packWeightKg,
            bodyWeightKg = bodyWeightKg,
            avgPaceSecPerKm = avgPaceKm,
            avgPaceSecPerMile = avgPaceMile,
            avgHeartRate = avgHr,
            maxHeartRate = maxHr,
            sweatLossMl = sweatLoss,
            recoveryTimeHours = recoveryHours,
            estimatedVo2Max = estimatedVo2Max,
            terrain = terrain,
            samples = recordedSamples,
            splits = splits,
            totalSteps = finalSteps,
            avgCadenceSpm = avgCadenceSpm,
            avgStrideLengthMeters = avgStrideMeters,
            extraMetrics = extraMetrics,
        )

        serviceScope.launch(Dispatchers.IO) {
            try {
                val db = WorkoutDatabase.getDatabase(applicationContext)
                val entity = workout.toEntity(
                    samplesJson = gson.toJson(workout.samples),
                    splitsJson = gson.toJson(workout.splits),
                )
                db.workoutDao().insertWorkout(entity)

                if (healthConnectSyncEnabled && HealthConnectManager.isAvailable(applicationContext)) {
                    HealthConnectManager.autoExportWorkoutWithOverlapGuard(
                        context = applicationContext,
                        targetWorkout = workout,
                        metCalibration = metCalibration,
                        restingHeartRateBpm = userRestingHeartRate,
                        userAgeYears = userAgeYears,
                    )
                }
            } catch (_: Exception) {
            }

            withContext(Dispatchers.Main) {
                _trackingState.value = PhoneTrackingState.IDLE
                _liveMetrics.value = PhoneLiveMetrics()
                onComplete(workout)
            }
        }
    }

    private fun startTimer() {
        stopTimer()
        gnssHandler.postDelayed(tickRunnable, 1000L)
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
        gnssHandler.removeCallbacks(tickRunnable)
    }

    private fun registerPowerAndScreenReceiver() {
        if (powerReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            ContextCompat.registerReceiver(
                this,
                powerAndScreenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            powerReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterPowerAndScreenReceiver() {
        if (!powerReceiverRegistered) return
        try {
            unregisterReceiver(powerAndScreenReceiver)
        } catch (_: Exception) {
        }
        powerReceiverRegistered = false
    }

    private fun processTick() {
        val now = System.currentTimeMillis()
        val elapsedSec = ((now - startTimeMillis - pausedAccumulatedMs) / 1000L).coerceAtLeast(1L)

        val gpsFresh = gpsFilter.hasValidFix && (now - lastValidGpsTimestampMs) <= 6_000L
        val currentSpeed = if (gpsFresh) {
            gpsFilter.currentSmoothedSpeedMps.coerceAtLeast(0.0)
        } else {
            0.0
        }

        // Only auto-pause if enabled in Settings AND location stops or speed stays low for > 45s
        if (autoPauseEnabled) {
            val autoPauseEval = autoPauseDetector.evaluate(
                nowMillis = now,
                hasValidGpsFix = gpsFilter.hasValidFix,
                lastValidGpsTimestampMs = lastValidGpsTimestampMs,
                currentSpeedMps = currentSpeed,
                trackingStartedAtMs = startTimeMillis,
            )
            if (autoPauseEval.action == AutoPauseAction.AUTO_PAUSE) {
                isAutoPausedSession = true
                pendingSegmentBreak = true
                lastPauseTimeMs = now
                gpsFilter.markPauseBoundary(now)
                elevationTracker.markRebaselineOnNextReading()
                stepCadenceTracker.markRebaselineOnNextReading()
                gradeEstimator.reset()
                terrainSlopeFusion.reset()
                livePowerSmoother.reset()
                lastGpsBearingDegrees = null
                _trackingState.value = PhoneTrackingState.PAUSED
                _liveMetrics.value = _liveMetrics.value.copy(
                    isAutoPaused = true,
                    autoPauseReason = autoPauseEval.reason,
                    currentPaceSecPerMile = 0.0,
                    currentPaceSecPerKm = 0.0,
                    currentPowerWatts = 0.0,
                    currentCadenceSpm = 0.0,
                    isPaceOffTarget = false,
                    paceDriftStatus = PaceDriftStatus.ON_TARGET,
                )
                val reasonText = if (autoPauseEval.reason == AutoPauseReason.NO_LOCATION_DATA) {
                    "location signal lost"
                } else {
                    "stationary"
                }
                updateNotification("Ruck auto-paused ($reasonText) — will resume when moving")
                return
            }
        }

        totalElevationGainMeters = elevationTracker.totalElevationGainMeters
        val fastSpeed = if (gpsFresh) {
            gpsFilter.currentFastSpeedMps.coerceAtLeast(0.0)
        } else {
            0.0
        }

        // Feed pure unshifted relative elevation into GradeEstimator so DEM MSL calibration
        // never injects a step into physical-sensor grade estimation.
        val sensorGrade = gradeEstimator.update(
            timestampMs = now,
            totalDistanceMeters = totalDistanceMeters,
            elevationMeters = elevationTracker.relativeElevationMeters,
            currentSpeedMps = currentSpeed,
        )
        val liveLat = if (gpsFilter.hasValidFix) gpsFilter.currentLatitude else 0.0
        val liveLon = if (gpsFilter.hasValidFix) gpsFilter.currentLongitude else 0.0
        val fusedSlope = terrainSlopeFusion.update(
            timestampMs = now,
            latitude = liveLat,
            longitude = liveLon,
            currentSpeedMps = fastSpeed,
            sensorGradePercent = sensorGrade,
            sensorHasReliableSpan = gradeEstimator.hasReliableSpan,
            hasBarometer = hasBarometerSensor,
            demEnabled = demTerrainSlopeEnabled,
            tileLookup = demTileCache,
            gpsBearingDegrees = lastGpsBearingDegrees,
        )
        // Calibrate barometer ISA offset gently to DEM ground MSL whenever DEM is active
        // (skipped while bridge/overpass guard is suppressing DEM).
        val demElevMeters = fusedSlope.demElevationMeters
        if (fusedSlope.source == SlopeSource.DEM && demElevMeters != null) {
            val isFirstSample = synchronized(samples) { samples.isEmpty() }
            elevationTracker.calibrateBarometerToDem(
                demElevationMeters = demElevMeters,
                timestampMillis = now,
                allowInitialSnap = isFirstSample,
            )
        }
        val resolvedElevation = elevationTracker.currentElevationMeters
        val grade = fusedSlope.gradePercent

        val metabolicWatts = PandolfCalculator.calculateMetabolicRateWatts(
            bodyWeightKg = bodyWeightKg,
            packWeightKg = packWeightKg,
            speedMetersPerSec = currentSpeed,
            gradePercent = grade,
            terrain = terrain,
            metCalibration = metCalibration,
        )
        val responsiveGaugeWatts = PandolfCalculator.calculateMetabolicRateWatts(
            bodyWeightKg = bodyWeightKg,
            packWeightKg = packWeightKg,
            speedMetersPerSec = fastSpeed,
            gradePercent = grade,
            terrain = terrain,
            metCalibration = metCalibration,
        )
        val displayPowerWatts = livePowerSmoother.update(
            timestampMs = now,
            rawPowerWatts = responsiveGaugeWatts,
        )
        val calPandolfTick = PandolfCalculator.wattsToCalories(metabolicWatts, 1.0)
        val currentMet = PandolfCalculator.wattsToMet(metabolicWatts, bodyWeightKg, metCalibration)
        totalCaloriesPandolf += calPandolfTick

        // Strict external BLE HR monitor gating
        val hrState = bleHrManager.state.value
        val isHrSynced = hrState.isHrEnabled
        val effectiveHr = PhoneHrGate.effectiveHeartRate(isHrSynced, hrState.liveHeartRateBpm)
        val calHrTick = PhoneHrGate.computeHrTickCalories(
            isExternalHrSynced = isHrSynced,
            heartRateBpm = effectiveHr,
            bodyWeightKg = bodyWeightKg,
            ageYears = userAgeYears,
            durationSeconds = 1.0,
            gender = userGender,
        )
        totalCaloriesHeartRate += calHrTick

        if (isHrSynced && effectiveHr > 0) {
            heartRateSum += effectiveHr
            heartRateSampleCount++
        }

        val runningAvgHr = if (isHrSynced && heartRateSampleCount > 0) {
            (heartRateSum / heartRateSampleCount).toInt()
        } else {
            0
        }
        val runningAvgMet = PandolfCalculator.calculateAverageMet(
            totalCaloriesKcal = totalCaloriesPandolf,
            bodyWeightKg = bodyWeightKg,
            durationSeconds = elapsedSec,
            metCalibration = metCalibration,
        )
        val liveVo2Max = PhoneHrGate.computeVo2MaxIfHrSynced(
            isExternalHrSynced = isHrSynced,
            avgMet = runningAvgMet,
            avgHeartRate = runningAvgHr,
            durationSeconds = elapsedSec,
            distanceMeters = totalDistanceMeters,
            ageYears = userAgeYears,
            restingHeartRate = userRestingHeartRate ?: Vo2MaxCalculator.DEFAULT_RESTING_HR,
            metCalibration = metCalibration,
        )

        val currentSteps = stepCadenceTracker.totalSteps
        val liveCadenceSpm = stepCadenceTracker.currentCadenceSpm(now)
        val avgCadenceSpm = stepCadenceTracker.averageCadenceSpm(elapsedSec)
        val avgStrideMeters = stepCadenceTracker.averageStrideLengthMeters(totalDistanceMeters)

        val paceMile = if (currentSpeed > 0.1) (1609.344 / currentSpeed) else 0.0
        val paceKm = if (currentSpeed > 0.1) (1000.0 / currentSpeed) else 0.0
        val avgPaceMile = if (totalDistanceMeters >= 10.0) (elapsedSec.toDouble() / (totalDistanceMeters / 1609.344)) else 0.0
        val avgPaceKm = if (totalDistanceMeters >= 10.0) (elapsedSec.toDouble() / (totalDistanceMeters / 1000.0)) else 0.0

        val sampleLat = if (gpsFilter.hasValidFix) gpsFilter.currentLatitude else 0.0
        val sampleLon = if (gpsFilter.hasValidFix) gpsFilter.currentLongitude else 0.0
        val hasValidCoord = GpsLocationFilter.isValidCoordinate(sampleLat, sampleLon)

        val snapshotSamples = if (pendingSegmentBreak && !hasValidCoord) {
            // Wait 1-2s for post-resume GPS re-acquisition so we never inject Null Island mid-track
            synchronized(samples) { samples.toList() }
        } else {
            val sampleExtra = if (pendingSegmentBreak && hasValidCoord) {
                pendingSegmentBreak = false
                mapOf(MetricKeys.SEGMENT_BREAK to 1.0)
            } else {
                emptyMap()
            }
            val sample = RuckSample(
                timestampEpochMillis = now,
                latitude = sampleLat,
                longitude = sampleLon,
                elevationMeters = resolvedElevation,
                heartRate = effectiveHr,
                speedMetersPerSec = currentSpeed,
                paceSecPerKm = paceKm,
                paceSecPerMile = paceMile,
                gradePercent = grade,
                distanceSoFarMeters = totalDistanceMeters,
                elevationGainSoFarMeters = totalElevationGainMeters,
                caloriesPandolfSoFar = totalCaloriesPandolf,
                caloriesHeartRateSoFar = if (isHrSynced) totalCaloriesHeartRate else 0.0,
                stepsSoFar = currentSteps,
                cadenceSpm = liveCadenceSpm,
                powerWatts = metabolicWatts,
                extraMetrics = sampleExtra,
            )
            synchronized(samples) {
                samples.add(sample)
                samples.toList()
            }
        }

        val paceDriftStatus = checkTargetPaceAndAlert(paceMile, now)
        val isOffTarget = paceDriftStatus != PaceDriftStatus.ON_TARGET
        val powerAssessment = LocationPowerSaveClassifier.inspectSystem(powerManager)

        // GPS stall watchdog: only re-register listeners if ZERO raw GNSS/Fused callbacks have
        // arrived for >= 45s (avoids resetting an active GNSS receiver during weak pocket signal).
        val lastActivityMs = maxOf(lastAnyGpsCallbackMs, lastLocationRestartMs, startTimeMillis)
        if ((now - lastActivityMs) >= GPS_STALL_WATCHDOG_MS) {
            acquireWakeLock()
            restartLocationUpdates()
        }

        // Refresh lock-screen foreground notification every 10s so OS keeps active workout priority
        if ((now - lastNotificationUpdateMs) >= 10_000L) {
            lastNotificationUpdateMs = now
            val mins = elapsedSec / 60L
            val secs = elapsedSec % 60L
            val miles = totalDistanceMeters / 1609.344
            val baseText = String.format(java.util.Locale.US, "Active Ruck • %02d:%02d • %.2f mi", mins, secs, miles)
            val notifText = if (powerAssessment.blocksScreenOffGps) {
                "$baseText • Power Saver ON"
            } else {
                baseText
            }
            updateNotification(notifText)
        }

        _liveMetrics.value = PhoneLiveMetrics(
            durationSeconds = elapsedSec,
            distanceMeters = totalDistanceMeters,
            currentPaceSecPerMile = paceMile,
            currentPaceSecPerKm = paceKm,
            avgPaceSecPerMile = avgPaceMile,
            avgPaceSecPerKm = avgPaceKm,
            elevationMeters = resolvedElevation,
            elevationGainMeters = totalElevationGainMeters,
            caloriesPandolf = totalCaloriesPandolf,
            currentMet = currentMet,
            currentPowerWatts = displayPowerWatts,
            currentGradePercent = grade,
            slopeSource = fusedSlope.source,
            totalSteps = currentSteps,
            currentCadenceSpm = liveCadenceSpm,
            avgCadenceSpm = avgCadenceSpm,
            avgStrideLengthMeters = avgStrideMeters,
            terrain = terrain,
            packWeightKg = packWeightKg,
            targetPaceSecPerMile = targetPaceSecPerMile,
            isPaceOffTarget = isOffTarget,
            paceDriftStatus = paceDriftStatus,
            samples = snapshotSamples,
            gpsAccuracyMeters = if (gpsFilter.hasValidFix) gpsFilter.currentAccuracyMeters else 0f,
            satellitesInUse = satellitesInUse,
            isGpsLockConfirmed = gpsFilter.hasValidFix,
            isAutoPaused = false,
            autoPauseReason = AutoPauseReason.NONE,
            isOsBlockingScreenOffGps = powerAssessment.blocksScreenOffGps,
            locationPowerSaveWarning = powerAssessment.warningMessage,
            isExternalHrSynced = isHrSynced,
            hrDeviceName = if (isHrSynced) hrState.connectedDeviceName else null,
            currentHeartRate = effectiveHr,
            caloriesHeartRate = if (isHrSynced) totalCaloriesHeartRate else 0.0,
            estimatedVo2Max = liveVo2Max,
        )
    }

    private fun processAutoPausedTick() {
        if (_trackingState.value != PhoneTrackingState.PAUSED || !isAutoPausedSession) return
        val now = System.currentTimeMillis()
        val gpsFresh = gpsFilter.hasValidFix && (now - lastValidGpsTimestampMs) <= 6_000L
        val currentSpeed = if (gpsFresh) {
            gpsFilter.currentSmoothedSpeedMps.coerceAtLeast(0.0)
        } else {
            0.0
        }

        val lastActivityMs = maxOf(lastAnyGpsCallbackMs, lastLocationRestartMs, startTimeMillis)
        if ((now - lastActivityMs) >= GPS_STALL_WATCHDOG_MS) {
            acquireWakeLock()
            restartLocationUpdates()
        }

        val eval = autoPauseDetector.evaluate(
            nowMillis = now,
            hasValidGpsFix = gpsFilter.hasValidFix,
            lastValidGpsTimestampMs = lastValidGpsTimestampMs,
            currentSpeedMps = currentSpeed,
            trackingStartedAtMs = startTimeMillis,
        )
        if (eval.action == AutoPauseAction.AUTO_RESUME) {
            pausedAccumulatedMs += (now - lastPauseTimeMs)
            isAutoPausedSession = false
            pendingSegmentBreak = true
            gpsFilter.markPauseBoundary(now)
            elevationTracker.markRebaselineOnNextReading()
            stepCadenceTracker.markRebaselineOnNextReading()
            gradeEstimator.reset()
            terrainSlopeFusion.reset()
            livePowerSmoother.reset()
            lastGpsBearingDegrees = null
            _trackingState.value = PhoneTrackingState.TRACKING
            _liveMetrics.value = _liveMetrics.value.copy(
                isAutoPaused = false,
                autoPauseReason = AutoPauseReason.NONE,
            )
            updateNotification("Recording ruck on phone...")
            vibrateShortStartConfirmation()
        } else {
            _liveMetrics.value = _liveMetrics.value.copy(
                isAutoPaused = true,
                autoPauseReason = eval.reason,
                gpsAccuracyMeters = if (gpsFilter.hasValidFix) gpsFilter.currentAccuracyMeters else 0f,
                satellitesInUse = satellitesInUse,
            )
        }
    }

    private fun checkTargetPaceAndAlert(currentPaceSecPerMile: Double, nowMs: Long): PaceDriftStatus {
        val status = PaceDriftClassifier.classify(
            currentPaceSecPerMile = currentPaceSecPerMile,
            targetPaceSecPerMile = targetPaceSecPerMile,
            toleranceSecPerMile = targetPaceToleranceSec,
        )

        if (status != PaceDriftStatus.ON_TARGET && (nowMs - lastVibrationTimeMs) > 30_000L) {
            lastVibrationTimeMs = nowMs
            vibrateTargetPaceAlert()
        }
        return status
    }

    private fun vibrateTargetPaceAlert() {
        try {
            val timings = longArrayOf(0, 200, 100, 200)
            val amplitudes = intArrayOf(0, 255, 0, 255)
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        } catch (_: Exception) {
        }
    }

    private fun vibrateShortStartConfirmation() {
        try {
            vibrator.vibrate(VibrationEffect.createOneShot(120L, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
    }

    private fun handleIncomingLocation(newLoc: Location, isDirectGnss: Boolean) {
        // Strict invariant: never process or keep location active unless actively recording or warming up
        if (!isLocationPermittedState) {
            if (isLocationUpdatesActive) {
                stopLocationUpdates()
            }
            return
        }
        val nowMs = System.currentTimeMillis()
        lastAnyGpsCallbackMs = nowMs
        val rawFix = RawGpsFix(
            latitude = newLoc.latitude,
            longitude = newLoc.longitude,
            accuracyMeters = if (newLoc.hasAccuracy()) newLoc.accuracy else 100f,
            timestampMillis = if (newLoc.time > 0L) newLoc.time else nowMs,
            reportedSpeedMps = if (newLoc.hasSpeed()) newLoc.speed.toDouble() else null,
            isDirectGnss = isDirectGnss,
        )
        // While auto-paused, only estimate movement speed for auto-resume — NEVER add distance,
        // never pollute FOM, and never feed elevationTracker.
        if (_trackingState.value == PhoneTrackingState.PAUSED) {
            if (isAutoPausedSession) {
                val pausedUpdate = gpsFilter.processPausedFix(rawFix)
                if (pausedUpdate.accepted) {
                    lastValidGpsTimestampMs = nowMs
                }
            } else if (isLocationUpdatesActive) {
                stopLocationUpdates()
            }
            return
        }
        val filtered = gpsFilter.processFix(rawFix)
        if (!filtered.accepted) {
            if (_trackingState.value == PhoneTrackingState.ACQUIRING_GPS) {
                val candidateAcc = filtered.accuracyMeters.takeIf { it.isFinite() && it < 500f }
                    ?: _liveMetrics.value.gpsAccuracyMeters
                _liveMetrics.value = _liveMetrics.value.copy(
                    gpsAccuracyMeters = candidateAcc,
                    satellitesInUse = satellitesInUse,
                )
            }
            return
        }
        lastValidGpsTimestampMs = nowMs
        if (newLoc.hasBearing() && (!newLoc.hasSpeed() || newLoc.speed >= 0.35f)) {
            lastGpsBearingDegrees = newLoc.bearing.toDouble()
        }
        if (demTerrainSlopeEnabled && GpsLocationFilter.isValidCoordinate(filtered.latitude, filtered.longitude)) {
            demTileCache.prefetchAround(filtered.latitude, filtered.longitude)
        }

        if (newLoc.hasAltitude()) {
            val verticalAccuracy = if (newLoc.hasVerticalAccuracy()) {
                newLoc.verticalAccuracyMeters
            } else {
                null
            }
            elevationTracker.recordLocationAltitude(
                altitudeMeters = newLoc.altitude,
                isDirectGnss = isDirectGnss,
                timestampMillis = nowMs,
                verticalAccuracyMeters = verticalAccuracy,
                speedMps = gpsFilter.currentSmoothedSpeedMps.coerceAtLeast(0.0),
            )
        }

        // If consensus GPS lock completed during pre-start warm-up, transition directly to TRACKING
        if (_trackingState.value == PhoneTrackingState.ACQUIRING_GPS && gpsFilter.hasValidFix) {
            beginActiveRecording()
            return
        }

        if (!hasBackfilledInitialGps) {
            hasBackfilledInitialGps = true
            synchronized(samples) {
                for (i in samples.indices) {
                    val s = samples[i]
                    if (!GpsLocationFilter.isValidCoordinate(s.latitude, s.longitude)) {
                        samples[i] = s.copy(
                            latitude = filtered.latitude,
                            longitude = filtered.longitude,
                        )
                    }
                }
            }
        }

        if (_trackingState.value == PhoneTrackingState.TRACKING) {
            if (filtered.addedDistanceMeters > 0.0) {
                totalDistanceMeters += filtered.addedDistanceMeters
            }
            _liveMetrics.value = _liveMetrics.value.copy(
                distanceMeters = totalDistanceMeters,
                gpsAccuracyMeters = filtered.accuracyMeters,
                satellitesInUse = satellitesInUse,
                isGpsLockConfirmed = true,
            )
        }
    }

    /**
     * High-accuracy Fused Location callback (GNSS + Wi-Fi + cell tower triangulation).
     * Serves as hybrid positioning and seamless fallback whenever direct GNSS is shadowed,
     * while [GpsLocationFilter] prioritizes direct multi-constellation GNSS to prevent ping-ponging.
     */
    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val fixes = result.locations.ifEmpty { listOfNotNull(result.lastLocation) }
            for (newLoc in fixes) {
                handleIncomingLocation(
                    newLoc = newLoc,
                    isDirectGnss = false,
                )
            }
        }
    }

    /**
     * Direct hardware multi-constellation GNSS listener (`LocationManager.GPS_PROVIDER`).
     * Actively engages GPS + GLONASS + Galileo + BeiDou + QZSS alongside Fused Location +
     * PARTIAL_WAKE_LOCK for maximum positional accuracy and lock-screen continuity.
     */
    private val directGnssListener = LocationListener { location ->
        handleIncomingLocation(location, isDirectGnss = true)
    }

    private val gnssStatusCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) {
                    used++
                }
            }
            satellitesInUse = used
        }
    }

    private fun restartLocationUpdates() {
        if (!isLocationPermittedState) return
        lastLocationRestartMs = System.currentTimeMillis()
        stopLocationUpdates()
        startLocationUpdates()
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        // Strict invariant: only request location while actively recording or warming up for a ruck
        if (!isLocationPermittedState) return
        if (isLocationUpdatesActive) return
        val bgLooper = gnssThread.looper ?: Looper.getMainLooper()

        // 1. High-accuracy Fused Location on dedicated HandlerThread (GNSS + Wi-Fi + cell)
        // maxUpdateAgeMillis = 0 prevents Play Services from emitting stale cached pre-start fixes
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(1000L)
            .setMaxUpdateDelayMillis(1000L)
            .setMaxUpdateAgeMillis(0L)
            .setMinUpdateDistanceMeters(0f)
            .setGranularity(Granularity.GRANULARITY_FINE)
            .setWaitForAccurateLocation(false)
            .build()
        try {
            fusedLocationClient.requestLocationUpdates(req, locationCallback, bgLooper)
            isLocationUpdatesActive = true
        } catch (_: SecurityException) {
        }

        // 2. Direct hardware multi-constellation GNSS on dedicated HandlerThread
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    0f,
                    directGnssListener,
                    bgLooper,
                )
                isLocationUpdatesActive = true
            }
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }

        // 3. Multi-constellation GNSS satellite status telemetry (active only while recording)
        try {
            if (!gnssCallbackRegistered) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    locationManager.registerGnssStatusCallback(
                        { command -> gnssHandler.post(command) },
                        gnssStatusCallback,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    locationManager.registerGnssStatusCallback(
                        gnssStatusCallback,
                        gnssHandler,
                    )
                }
                gnssCallbackRegistered = true
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun stopLocationUpdates() {
        isLocationUpdatesActive = false
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {
        }
        try {
            locationManager.removeUpdates(directGnssListener)
        } catch (_: Exception) {
        }
        if (gnssCallbackRegistered) {
            try {
                locationManager.unregisterGnssStatusCallback(gnssStatusCallback)
            } catch (_: Exception) {
            }
            gnssCallbackRegistered = false
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "DerFuchsGevaltmarsch:PhoneRuckTracking",
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                // 12-hour safety cap keeps CPU & GNSS active while phone screen is locked
                wakeLock?.acquire(12 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Holds a service-level SCREEN_BRIGHT_WAKE_LOCK while OLED Pocket Lock is active so transient
     * system overlays or brief window focus changes cannot drop FLAG_KEEP_SCREEN_ON or dim the
     * user's chosen manual Pocket Lock brightness.
     */
    @Suppress("DEPRECATION")
    @SuppressLint("WakelockTimeout")
    fun setPocketScreenWakeLock(enabled: Boolean) {
        if (enabled && isLocationPermittedState) {
            try {
                if (pocketScreenWakeLock == null) {
                    pocketScreenWakeLock = powerManager.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
                        "DerFuchsGevaltmarsch:PocketLockScreen",
                    ).apply {
                        setReferenceCounted(false)
                    }
                }
                if (pocketScreenWakeLock?.isHeld == false) {
                    pocketScreenWakeLock?.acquire(12 * 60 * 60 * 1000L)
                }
            } catch (_: Exception) {
            }
        } else {
            releasePocketScreenWakeLock()
        }
    }

    private fun releasePocketScreenWakeLock() {
        try {
            if (pocketScreenWakeLock?.isHeld == true) {
                pocketScreenWakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun registerSensors() {
        // Barometer + Step Counter / Step Detector are used on phone (optional; GPS/Pandolf work without them).
        // Phone never reads built-in HR; HR requires a synced external BLE HR monitor.
        val pressureSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
        if (pressureSensor != null) {
            sensorManager.registerListener(
                this,
                pressureSensor,
                SensorManager.SENSOR_DELAY_NORMAL,
                gnssHandler,
            )
        }

        registerStepSensors()
    }

    /**
     * Re-attempts step counter / detector registration after the user grants
     * `ACTIVITY_RECOGNITION` during an active recording session.
     */
    fun refreshStepSensors() {
        if (!isLocationPermittedState) return
        gnssHandler.post {
            registerStepSensors()
        }
    }

    private fun registerStepSensors() {
        val stepCounter = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepCounter != null) {
            runCatching {
                sensorManager.registerListener(
                    this,
                    stepCounter,
                    SensorManager.SENSOR_DELAY_NORMAL,
                    gnssHandler,
                )
            }
        }
        val stepDetector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        if (stepDetector != null) {
            runCatching {
                sensorManager.registerListener(
                    this,
                    stepDetector,
                    SensorManager.SENSOR_DELAY_NORMAL,
                    gnssHandler,
                )
            }
        }
    }

    private fun unregisterSensors() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        when (event.sensor.type) {
            Sensor.TYPE_PRESSURE -> {
                val st = _trackingState.value
                if (st == PhoneTrackingState.ACQUIRING_GPS || st == PhoneTrackingState.TRACKING) {
                    elevationTracker.recordBarometerPressure(
                        pressureHpa = event.values[0],
                        timestampMillis = System.currentTimeMillis(),
                    )
                }
            }
            Sensor.TYPE_STEP_COUNTER -> {
                if (_trackingState.value == PhoneTrackingState.TRACKING) {
                    stepCadenceTracker.recordHardwareStepCounter(
                        cumulativeSinceReboot = event.values[0].toDouble(),
                        timestampMillis = System.currentTimeMillis(),
                    )
                }
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                if (_trackingState.value == PhoneTrackingState.TRACKING) {
                    stepCadenceTracker.recordStepDetectorEvent(
                        timestampMillis = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("Der Fuchs Ruck Tracking")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .build()
    }

    private fun startForegroundServiceNotification(contentText: String) {
        createNotificationChannel()
        val notification = buildNotification(contentText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isForegroundActive = true
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "Phone Ruck Tracking",
            NotificationManager.IMPORTANCE_LOW,
        )
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "phone_ruck_tracking_channel"
        private const val NOTIFICATION_ID = 2001
        private const val GPS_STALL_WATCHDOG_MS = 45_000L
        private const val SCREEN_WAKE_GPS_KICK_MS = 5_000L
        const val WARMUP_AUTO_START_SECONDS = 10
    }
}
