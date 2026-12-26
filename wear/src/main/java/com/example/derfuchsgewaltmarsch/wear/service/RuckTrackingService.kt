package com.example.derfuchsgewaltmarsch.wear.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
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
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.example.derfuchsgewaltmarsch.core.calculations.AutoPauseAction
import com.example.derfuchsgewaltmarsch.core.calculations.AutoPauseDetector
import com.example.derfuchsgewaltmarsch.core.calculations.AutoPauseReason
import com.example.derfuchsgewaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgewaltmarsch.core.calculations.ElevationTracker
import com.example.derfuchsgewaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgewaltmarsch.core.calculations.GradeEstimator
import com.example.derfuchsgewaltmarsch.core.calculations.KeytelCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.LivePowerSmoother
import com.example.derfuchsgewaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.RawGpsFix
import com.example.derfuchsgewaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.StepCadenceTracker
import com.example.derfuchsgewaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgewaltmarsch.core.models.MetricKeys
import com.example.derfuchsgewaltmarsch.core.models.ProfileGender
import com.example.derfuchsgewaltmarsch.core.models.RuckSample
import com.example.derfuchsgewaltmarsch.core.models.TerrainType
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.wear.presentation.MainActivity
import com.example.derfuchsgewaltmarsch.wear.sync.WearWorkoutOutbox
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class TrackingState {
    IDLE,
    ACQUIRING_GPS,
    TRACKING,
    PAUSED,
    FINISHED
}

data class TrackPoint(
    val latitude: Double,
    val longitude: Double,
    val isSegmentBreak: Boolean = false,
)

data class LiveMetrics(
    val durationSeconds: Long = 0L,
    val distanceMeters: Double = 0.0,
    val currentPaceSecPerMile: Double = 0.0,
    val currentPaceSecPerKm: Double = 0.0,
    val avgPaceSecPerMile: Double = 0.0,
    val avgPaceSecPerKm: Double = 0.0,
    val currentHeartRate: Int = 0,
    val elevationMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val caloriesPandolf: Double = 0.0,
    val caloriesHeartRate: Double = 0.0,
    val currentMet: Double = 0.0,
    val currentPowerWatts: Double = 0.0,
    val estimatedVo2Max: Double = 0.0,
    val totalSteps: Long = 0L,
    val currentCadenceSpm: Double = 0.0,
    val avgCadenceSpm: Double = 0.0,
    val avgStrideLengthMeters: Double = 0.0,
    val terrain: TerrainType = TerrainType.DEFAULT,
    val isPaceOffTarget: Boolean = false,
    val isAutoPaused: Boolean = false,
    val autoPauseReason: AutoPauseReason = AutoPauseReason.NONE,
    val trackPoints: List<TrackPoint> = emptyList(),
    val gpsAccuracyMeters: Float = 0f,
    val satellitesInUse: Int = 0,
    val warmupElapsedSeconds: Int = 0,
    val warmupMaxSeconds: Int = RuckTrackingService.WARMUP_AUTO_START_SECONDS,
    val isGpsLockConfirmed: Boolean = false,
)

class RuckTrackingService : Service(), SensorEventListener {

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private lateinit var sensorManager: SensorManager
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationManager: LocationManager
    private lateinit var powerManager: PowerManager
    private lateinit var vibrator: Vibrator

    private var wakeLock: PowerManager.WakeLock? = null
    private var gnssCallbackRegistered: Boolean = false

    private val _trackingState = MutableStateFlow(TrackingState.IDLE)
    val trackingState: StateFlow<TrackingState> = _trackingState.asStateFlow()

    private val _liveMetrics = MutableStateFlow(LiveMetrics())
    val liveMetrics: StateFlow<LiveMetrics> = _liveMetrics.asStateFlow()

    private var packWeightKg: Double = 14.0
    private var bodyWeightKg: Double = 80.0
    private var userAgeYears: Int = Vo2MaxCalculator.DEFAULT_AGE_YEARS
    private var userGender: ProfileGender = ProfileGender.UNSPECIFIED
    private var userRestingHeartRate: Int? = null
    private var metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD
    private var targetPaceSecPerMile: Double = 900.0 // 15 min/mile
    private var targetPaceToleranceSec: Double = 60.0
    private var terrain: TerrainType = TerrainType.DEFAULT
    @Volatile
    private var paceDriftVibrationEnabled: Boolean = true
    @Volatile
    private var autoPauseEnabled: Boolean = true

    private var warmupStartTimeMillis: Long = 0L
    private var startTimeMillis: Long = 0L
    private var pausedAccumulatedMs: Long = 0L
    private var lastPauseTimeMs: Long = 0L

    private val samples = mutableListOf<RuckSample>()
    private val trackPoints = mutableListOf<TrackPoint>()
    private val gpsFilter = GpsLocationFilter()
    private var hasBackfilledInitialGps: Boolean = false
    private val elevationTracker = ElevationTracker()
    private val stepCadenceTracker = StepCadenceTracker()
    private val autoPauseDetector = AutoPauseDetector()
    private var isAutoPausedSession: Boolean = false
    @Volatile
    private var pendingSegmentBreak: Boolean = false
    @Volatile
    private var pendingTrackPointBreak: Boolean = false
    private var isLocationUpdatesActive: Boolean = false
    private var lastValidGpsTimestampMs: Long = 0L
    private var lastTrackLat: Double = Double.NaN
    private var lastTrackLon: Double = Double.NaN
    private var satellitesInUse: Int = 0

    private val gradeEstimator = GradeEstimator()
    private val livePowerSmoother = LivePowerSmoother()
    private var currentHeartRate: Int = 0

    private var totalDistanceMeters: Double = 0.0
    private var totalElevationGainMeters: Double = 0.0
    private var totalCaloriesPandolf: Double = 0.0
    private var totalCaloriesHeartRate: Double = 0.0
    private var heartRateSum: Long = 0L
    private var heartRateSampleCount: Int = 0

    private var timerJob: Job? = null
    private var lastVibrationTimeMs: Long = 0L

    inner class LocalBinder : Binder() {
        fun getService(): RuckTrackingService = this@RuckTrackingService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        timerJob?.cancel()
        unregisterSensors()
        stopLocationUpdates()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    fun setPaceDriftVibrationEnabled(enabled: Boolean) {
        paceDriftVibrationEnabled = enabled
    }

    fun setAutoPauseEnabled(enabled: Boolean) {
        autoPauseEnabled = enabled
        if (!enabled) {
            autoPauseDetector.reset()
            if (_trackingState.value == TrackingState.PAUSED && isAutoPausedSession) {
                resumeTracking()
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
        paceDriftVibrationEnabled: Boolean = this.paceDriftVibrationEnabled,
        autoPauseEnabled: Boolean = this.autoPauseEnabled,
    ) {
        if (_trackingState.value == TrackingState.ACQUIRING_GPS ||
            _trackingState.value == TrackingState.TRACKING
        ) return

        this.packWeightKg = packWeight
        this.bodyWeightKg = bodyWeight
        this.userAgeYears = userAge.coerceIn(14, 90)
        this.userGender = userGender
        this.userRestingHeartRate = restingHeartRate?.takeIf { it in 35..110 }
        this.metCalibration = metCalibration
        this.targetPaceSecPerMile = targetPace
        this.terrain = terrain
        this.paceDriftVibrationEnabled = paceDriftVibrationEnabled
        this.autoPauseEnabled = autoPauseEnabled

        warmupStartTimeMillis = System.currentTimeMillis()
        startTimeMillis = warmupStartTimeMillis
        pausedAccumulatedMs = 0L
        lastPauseTimeMs = 0L
        synchronized(samples) {
            samples.clear()
        }
        synchronized(trackPoints) {
            trackPoints.clear()
        }
        gpsFilter.reset(warmupStartTimeMillis)
        elevationTracker.reset()
        stepCadenceTracker.reset()
        autoPauseDetector.reset()
        isAutoPausedSession = false
        pendingSegmentBreak = false
        pendingTrackPointBreak = false
        hasBackfilledInitialGps = false
        lastValidGpsTimestampMs = 0L
        lastTrackLat = Double.NaN
        lastTrackLon = Double.NaN
        satellitesInUse = 0

        gradeEstimator.reset()
        livePowerSmoother.reset()

        totalDistanceMeters = 0.0
        totalElevationGainMeters = 0.0
        totalCaloriesPandolf = 0.0
        totalCaloriesHeartRate = 0.0
        heartRateSum = 0L
        heartRateSampleCount = 0
        _liveMetrics.value = LiveMetrics(
            terrain = terrain,
            warmupElapsedSeconds = 0,
            warmupMaxSeconds = WARMUP_AUTO_START_SECONDS,
            isGpsLockConfirmed = false,
        )

        // Start in brief GPS lock warm-up (up to 10s) so cold-start outliers settle before point #1
        _trackingState.value = TrackingState.ACQUIRING_GPS
        acquireWakeLock()
        startForegroundServiceNotification("Acquiring GPS lock...")
        registerSensors()
        startLocationUpdates()
        startTimer()
    }

    /**
     * Immediately starts active recording without waiting for full GPS lock warm-up.
     */
    fun forceStartTracking() {
        beginActiveRecording()
    }

    /**
     * Cancels pre-start GPS warm-up cleanly, stopping all location & sensor listeners immediately.
     */
    fun cancelWarmup() {
        if (_trackingState.value != TrackingState.ACQUIRING_GPS) return
        _trackingState.value = TrackingState.IDLE
        timerJob?.cancel()
        unregisterSensors()
        stopLocationUpdates()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        _liveMetrics.value = LiveMetrics()
    }

    private fun processWarmupTick() {
        if (_trackingState.value != TrackingState.ACQUIRING_GPS) return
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

    @Synchronized
    private fun beginActiveRecording() {
        if (_trackingState.value != TrackingState.ACQUIRING_GPS) return
        val now = System.currentTimeMillis()
        startTimeMillis = now
        pausedAccumulatedMs = 0L
        lastPauseTimeMs = 0L
        gpsFilter.resetSessionFom()
        elevationTracker.markRebaselineOnNextReading()
        stepCadenceTracker.reset()
        autoPauseDetector.reset()
        isAutoPausedSession = false
        pendingSegmentBreak = false
        pendingTrackPointBreak = false
        gradeEstimator.reset()
        livePowerSmoother.reset()
        synchronized(samples) {
            samples.clear()
        }
        val initialPoints = synchronized(trackPoints) {
            trackPoints.clear()
            if (gpsFilter.hasValidFix) {
                lastTrackLat = gpsFilter.currentLatitude
                lastTrackLon = gpsFilter.currentLongitude
                trackPoints.add(TrackPoint(lastTrackLat, lastTrackLon))
            } else {
                lastTrackLat = Double.NaN
                lastTrackLon = Double.NaN
            }
            trackPoints.toList()
        }
        hasBackfilledInitialGps = gpsFilter.hasValidFix
        totalDistanceMeters = 0.0
        totalElevationGainMeters = 0.0
        totalCaloriesPandolf = 0.0
        totalCaloriesHeartRate = 0.0
        heartRateSum = 0L
        heartRateSampleCount = 0

        _trackingState.value = TrackingState.TRACKING
        val currentAcc = gpsFilter.currentAccuracyMeters.takeIf { it.isFinite() && it < 500f } ?: 0f
        _liveMetrics.value = _liveMetrics.value.copy(
            durationSeconds = 0L,
            distanceMeters = 0.0,
            trackPoints = initialPoints,
            gpsAccuracyMeters = currentAcc,
            satellitesInUse = satellitesInUse,
            isGpsLockConfirmed = gpsFilter.hasValidFix,
            isAutoPaused = false,
            autoPauseReason = AutoPauseReason.NONE,
        )
        updateForegroundNotification("Ruck Tracking Active")
        vibrateShortStartConfirmation()
    }

    fun pauseTracking() {
        val state = _trackingState.value
        if (state != TrackingState.TRACKING && !(state == TrackingState.PAUSED && isAutoPausedSession)) return
        val now = System.currentTimeMillis()
        if (state == TrackingState.TRACKING) {
            lastPauseTimeMs = now
        }
        isAutoPausedSession = false
        pendingSegmentBreak = true
        pendingTrackPointBreak = true
        lastTrackLat = Double.NaN
        lastTrackLon = Double.NaN
        autoPauseDetector.reset()
        gpsFilter.markPauseBoundary(now)
        elevationTracker.markRebaselineOnNextReading()
        stepCadenceTracker.markRebaselineOnNextReading()
        gradeEstimator.reset()
        livePowerSmoother.reset()
        _trackingState.value = TrackingState.PAUSED
        _liveMetrics.value = _liveMetrics.value.copy(
            isAutoPaused = false,
            autoPauseReason = AutoPauseReason.NONE,
            currentPaceSecPerMile = 0.0,
            currentPaceSecPerKm = 0.0,
            currentPowerWatts = 0.0,
            currentCadenceSpm = 0.0,
            isPaceOffTarget = false,
        )
        // Stop GPS updates while manually paused so zero pause data is recorded
        stopLocationUpdates()
        updateForegroundNotification("Ruck Paused")
    }

    fun resumeTracking() {
        if (_trackingState.value != TrackingState.PAUSED) return
        val now = System.currentTimeMillis()
        pausedAccumulatedMs += (now - lastPauseTimeMs)
        isAutoPausedSession = false
        pendingSegmentBreak = true
        pendingTrackPointBreak = true
        lastTrackLat = Double.NaN
        lastTrackLon = Double.NaN
        autoPauseDetector.onManualResume()
        _trackingState.value = TrackingState.TRACKING
        gpsFilter.markPauseBoundary(now)
        elevationTracker.markRebaselineOnNextReading()
        stepCadenceTracker.markRebaselineOnNextReading()
        gradeEstimator.reset()
        livePowerSmoother.reset()
        _liveMetrics.value = _liveMetrics.value.copy(
            isAutoPaused = false,
            autoPauseReason = AutoPauseReason.NONE,
        )
        startLocationUpdates()
        updateForegroundNotification("Ruck Tracking Active")
    }

    fun stopAndSaveWorkout(onComplete: (Workout) -> Unit) {
        if (_trackingState.value == TrackingState.IDLE) return

        if (_trackingState.value == TrackingState.PAUSED) {
            pausedAccumulatedMs += (System.currentTimeMillis() - lastPauseTimeMs)
        }

        _trackingState.value = TrackingState.FINISHED
        timerJob?.cancel()
        unregisterSensors()
        stopLocationUpdates()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)

        val endTime = System.currentTimeMillis()
        val durationSec = ((endTime - startTimeMillis - pausedAccumulatedMs) / 1000L).coerceAtLeast(1L)
        val avgPaceKm = if (totalDistanceMeters > 0) (durationSec.toDouble() / (totalDistanceMeters / 1000.0)) else 0.0
        val avgPaceMile = if (totalDistanceMeters > 0) (durationSec.toDouble() / (totalDistanceMeters / 1609.344)) else 0.0

        val recordedSamples = synchronized(samples) { samples.toList() }
        val hrs = recordedSamples.map { it.heartRate }.filter { it > 0 }
        val avgHr = if (hrs.isNotEmpty()) hrs.average().toInt() else 0
        val maxHr = if (hrs.isNotEmpty()) hrs.maxOrNull() ?: 0 else 0

        val effectiveRhr = userRestingHeartRate ?: Vo2MaxCalculator.DEFAULT_RESTING_HR
        val sweatLoss = PostWorkoutInsightsCalculator.estimateSweatLossMl(durationSec, totalCaloriesPandolf, packWeightKg)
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
        val estimatedVo2Max = Vo2MaxCalculator.estimateVo2Max(
            avgMet = avgMet,
            avgHeartRate = avgHr,
            ageYears = userAgeYears,
            restingHeartRate = effectiveRhr,
            durationSeconds = durationSec,
            distanceMeters = totalDistanceMeters,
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
            caloriesHeartRate = totalCaloriesHeartRate,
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

        sendWorkoutToPhoneDataLayer(workout)
        onComplete(workout)
        _trackingState.value = TrackingState.IDLE
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                when (_trackingState.value) {
                    TrackingState.ACQUIRING_GPS -> processWarmupTick()
                    TrackingState.TRACKING -> processTick()
                    TrackingState.PAUSED -> if (isAutoPausedSession) processAutoPausedTick()
                    else -> Unit
                }
            }
        }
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
                pendingTrackPointBreak = true
                lastTrackLat = Double.NaN
                lastTrackLon = Double.NaN
                lastPauseTimeMs = now
                gpsFilter.markPauseBoundary(now)
                elevationTracker.markRebaselineOnNextReading()
                stepCadenceTracker.markRebaselineOnNextReading()
                gradeEstimator.reset()
                livePowerSmoother.reset()
                _trackingState.value = TrackingState.PAUSED
                _liveMetrics.value = _liveMetrics.value.copy(
                    isAutoPaused = true,
                    autoPauseReason = autoPauseEval.reason,
                    currentPaceSecPerMile = 0.0,
                    currentPaceSecPerKm = 0.0,
                    currentPowerWatts = 0.0,
                    currentCadenceSpm = 0.0,
                    isPaceOffTarget = false,
                )
                updateForegroundNotification("Ruck Auto-Paused")
                return
            }
        }

        val resolvedElevation = elevationTracker.currentElevationMeters
        totalElevationGainMeters = elevationTracker.totalElevationGainMeters
        val fastSpeed = if (gpsFresh) {
            gpsFilter.currentFastSpeedMps.coerceAtLeast(0.0)
        } else {
            0.0
        }

        // Compute distance-based smoothed rolling grade (avoids 0% <-> hill cliff on slow climbs)
        val grade = gradeEstimator.update(
            timestampMs = now,
            totalDistanceMeters = totalDistanceMeters,
            elevationMeters = elevationTracker.relativeElevationMeters,
            currentSpeedMps = currentSpeed,
        )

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

        val calHrTick = if (currentHeartRate > 40) {
            KeytelCalculator.calculateSegmentCalories(
                heartRate = currentHeartRate,
                bodyWeightKg = bodyWeightKg,
                ageYears = userAgeYears,
                gender = userGender,
                durationSeconds = 1.0,
            )
        } else 0.0
        totalCaloriesHeartRate += calHrTick

        val paceMile = if (currentSpeed > 0.1) (1609.344 / currentSpeed) else 0.0
        val paceKm = if (currentSpeed > 0.1) (1000.0 / currentSpeed) else 0.0
        val avgPaceMile = if (totalDistanceMeters >= 10.0) (elapsedSec.toDouble() / (totalDistanceMeters / 1609.344)) else 0.0
        val avgPaceKm = if (totalDistanceMeters >= 10.0) (elapsedSec.toDouble() / (totalDistanceMeters / 1000.0)) else 0.0

        if (currentHeartRate > 0) {
            heartRateSum += currentHeartRate
            heartRateSampleCount++
        }
        val runningAvgHr = if (heartRateSampleCount > 0) (heartRateSum / heartRateSampleCount).toInt() else 0
        val runningAvgMet = PandolfCalculator.calculateAverageMet(
            totalCaloriesKcal = totalCaloriesPandolf,
            bodyWeightKg = bodyWeightKg,
            durationSeconds = elapsedSec,
            metCalibration = metCalibration,
        )
        val liveVo2Max = Vo2MaxCalculator.estimateVo2Max(
            avgMet = runningAvgMet,
            avgHeartRate = runningAvgHr,
            ageYears = userAgeYears,
            restingHeartRate = userRestingHeartRate ?: Vo2MaxCalculator.DEFAULT_RESTING_HR,
            durationSeconds = elapsedSec,
            distanceMeters = totalDistanceMeters,
            metCalibration = metCalibration,
        )

        val currentSteps = stepCadenceTracker.totalSteps
        val liveCadenceSpm = stepCadenceTracker.currentCadenceSpm(now)
        val avgCadenceSpm = stepCadenceTracker.averageCadenceSpm(elapsedSec)
        val avgStrideMeters = stepCadenceTracker.averageStrideLengthMeters(totalDistanceMeters)

        val sampleLat = if (gpsFilter.hasValidFix) gpsFilter.currentLatitude else 0.0
        val sampleLon = if (gpsFilter.hasValidFix) gpsFilter.currentLongitude else 0.0
        val hasValidCoord = GpsLocationFilter.isValidCoordinate(sampleLat, sampleLon)

        if (!(pendingSegmentBreak && !hasValidCoord)) {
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
                heartRate = currentHeartRate,
                speedMetersPerSec = currentSpeed,
                paceSecPerKm = paceKm,
                paceSecPerMile = paceMile,
                gradePercent = grade,
                distanceSoFarMeters = totalDistanceMeters,
                elevationGainSoFarMeters = totalElevationGainMeters,
                caloriesPandolfSoFar = totalCaloriesPandolf,
                caloriesHeartRateSoFar = totalCaloriesHeartRate,
                stepsSoFar = currentSteps,
                cadenceSpm = liveCadenceSpm,
                powerWatts = metabolicWatts,
                extraMetrics = sampleExtra,
            )
            synchronized(samples) {
                samples.add(sample)
            }
        }

        val isOffTarget = checkTargetPaceAndAlert(paceMile, now)
        val snapshotPoints = synchronized(trackPoints) { trackPoints.toList() }

        _liveMetrics.value = LiveMetrics(
            durationSeconds = elapsedSec,
            distanceMeters = totalDistanceMeters,
            currentPaceSecPerMile = paceMile,
            currentPaceSecPerKm = paceKm,
            avgPaceSecPerMile = avgPaceMile,
            avgPaceSecPerKm = avgPaceKm,
            currentHeartRate = currentHeartRate,
            elevationMeters = resolvedElevation,
            elevationGainMeters = totalElevationGainMeters,
            caloriesPandolf = totalCaloriesPandolf,
            caloriesHeartRate = totalCaloriesHeartRate,
            currentMet = currentMet,
            currentPowerWatts = displayPowerWatts,
            estimatedVo2Max = liveVo2Max,
            totalSteps = currentSteps,
            currentCadenceSpm = liveCadenceSpm,
            avgCadenceSpm = avgCadenceSpm,
            avgStrideLengthMeters = avgStrideMeters,
            terrain = terrain,
            isPaceOffTarget = isOffTarget,
            isAutoPaused = false,
            autoPauseReason = AutoPauseReason.NONE,
            trackPoints = snapshotPoints,
            gpsAccuracyMeters = if (gpsFilter.hasValidFix) gpsFilter.currentAccuracyMeters else 0f,
            satellitesInUse = satellitesInUse,
        )
    }

    private fun processAutoPausedTick() {
        if (_trackingState.value != TrackingState.PAUSED || !isAutoPausedSession) return
        val now = System.currentTimeMillis()
        val gpsFresh = gpsFilter.hasValidFix && (now - lastValidGpsTimestampMs) <= 6_000L
        val currentSpeed = if (gpsFresh) {
            gpsFilter.currentSmoothedSpeedMps.coerceAtLeast(0.0)
        } else {
            0.0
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
            pendingTrackPointBreak = true
            lastTrackLat = Double.NaN
            lastTrackLon = Double.NaN
            gpsFilter.markPauseBoundary(now)
            elevationTracker.markRebaselineOnNextReading()
            stepCadenceTracker.markRebaselineOnNextReading()
            gradeEstimator.reset()
        livePowerSmoother.reset()
            _trackingState.value = TrackingState.TRACKING
            _liveMetrics.value = _liveMetrics.value.copy(
                isAutoPaused = false,
                autoPauseReason = AutoPauseReason.NONE,
            )
            updateForegroundNotification("Ruck Tracking Active")
        } else {
            _liveMetrics.value = _liveMetrics.value.copy(
                isAutoPaused = true,
                autoPauseReason = eval.reason,
                gpsAccuracyMeters = if (gpsFilter.hasValidFix) gpsFilter.currentAccuracyMeters else 0f,
                satellitesInUse = satellitesInUse,
            )
        }
    }

    private fun checkTargetPaceAndAlert(currentPaceSecPerMile: Double, nowMs: Long): Boolean {
        if (currentPaceSecPerMile <= 0.0 || targetPaceSecPerMile <= 0.0) return false

        val minAcceptablePace = targetPaceSecPerMile - targetPaceToleranceSec
        val maxAcceptablePace = targetPaceSecPerMile + targetPaceToleranceSec

        val isOff = currentPaceSecPerMile < minAcceptablePace || currentPaceSecPerMile > maxAcceptablePace

        if (paceDriftVibrationEnabled && isOff && (nowMs - lastVibrationTimeMs) > 30000L) {
            lastVibrationTimeMs = nowMs
            vibrateTargetPaceAlert()
        }

        return isOff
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
        val state = _trackingState.value
        if (state == TrackingState.IDLE || state == TrackingState.FINISHED) return

        val nowMs = System.currentTimeMillis()
        val rawFix = RawGpsFix(
            latitude = newLoc.latitude,
            longitude = newLoc.longitude,
            accuracyMeters = if (newLoc.hasAccuracy()) newLoc.accuracy else 100f,
            timestampMillis = if (newLoc.time > 0L) newLoc.time else nowMs,
            reportedSpeedMps = if (newLoc.hasSpeed()) newLoc.speed.toDouble() else null,
            isDirectGnss = isDirectGnss,
        )

        if (state == TrackingState.PAUSED) {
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
            if (state == TrackingState.ACQUIRING_GPS) {
                val candidateAcc = gpsFilter.warmupAccuracyMeters.takeIf { it.isFinite() && it < 500f } ?: 0f
                _liveMetrics.value = _liveMetrics.value.copy(
                    gpsAccuracyMeters = candidateAcc,
                    satellitesInUse = satellitesInUse,
                )
            }
            return
        }

        lastValidGpsTimestampMs = nowMs

        // If 2-fix consensus lock just completed during warm-up, start active recording immediately
        if (state == TrackingState.ACQUIRING_GPS && gpsFilter.hasValidFix) {
            beginActiveRecording()
            return
        }

        if (_trackingState.value == TrackingState.TRACKING && newLoc.hasAltitude()) {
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

        // Backfill any pre-fix (0.0, 0.0) samples so the track starts at the real initial GPS point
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

        if (_trackingState.value == TrackingState.TRACKING) {
            if (filtered.addedDistanceMeters > 0.0) {
                totalDistanceMeters += filtered.addedDistanceMeters
            }

            val shouldAddTrackPoint = pendingTrackPointBreak ||
                lastTrackLat.isNaN() || lastTrackLon.isNaN() ||
                GpsLocationFilter.haversineDistanceMeters(
                    lastTrackLat,
                    lastTrackLon,
                    filtered.latitude,
                    filtered.longitude,
                ) >= 2.0

            if (shouldAddTrackPoint) {
                val isBreak = pendingTrackPointBreak
                pendingTrackPointBreak = false
                lastTrackLat = filtered.latitude
                lastTrackLon = filtered.longitude
                val snapshot = synchronized(trackPoints) {
                    trackPoints.add(
                        TrackPoint(
                            latitude = filtered.latitude,
                            longitude = filtered.longitude,
                            isSegmentBreak = isBreak && trackPoints.isNotEmpty(),
                        ),
                    )
                    trackPoints.toList()
                }
                _liveMetrics.value = _liveMetrics.value.copy(
                    distanceMeters = totalDistanceMeters,
                    trackPoints = snapshot,
                    gpsAccuracyMeters = filtered.accuracyMeters,
                    satellitesInUse = satellitesInUse,
                )
            }
        }
    }

    /**
     * High-accuracy Fused Location callback (GNSS + Wi-Fi + cell tower triangulation).
     * Serves as hybrid positioning and seamless fallback whenever direct GNSS is shadowed.
     */
    private val fusedLocationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val fixes = result.locations.ifEmpty { listOfNotNull(result.lastLocation) }
            for (loc in fixes) {
                handleIncomingLocation(loc, isDirectGnss = false)
            }
        }
    }

    /**
     * Direct on-watch hardware GNSS listener (`LocationManager.GPS_PROVIDER`).
     * Actively engages the watch's native multi-constellation GNSS chipset
     * (GPS + GLONASS + Galileo + BeiDou + QZSS) instead of relying solely on
     * Bluetooth phone-proxied or coarse network fixes.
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

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (isLocationUpdatesActive) return
        // 1. High-accuracy Fused Location (combines GNSS + Wi-Fi + cell tower triangulation)
        // maxUpdateAgeMillis = 0 prevents Play Services from emitting stale cached pre-start fixes
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(1000L)
            .setMaxUpdateDelayMillis(1000L)
            .setMaxUpdateAgeMillis(0L)
            .setGranularity(Granularity.GRANULARITY_FINE)
            .setWaitForAccurateLocation(true)
            .build()
        try {
            fusedLocationClient.requestLocationUpdates(req, fusedLocationCallback, Looper.getMainLooper())
            isLocationUpdatesActive = true
        } catch (_: SecurityException) {
        }

        // 2. Direct hardware multi-constellation GNSS (GPS/GLONASS/Galileo/BeiDou/QZSS)
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    0f,
                    directGnssListener,
                    Looper.getMainLooper(),
                )
                isLocationUpdatesActive = true
            }
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }

        // 3. Multi-constellation GNSS satellite status telemetry
        try {
            if (!gnssCallbackRegistered) {
                locationManager.registerGnssStatusCallback(mainExecutor, gnssStatusCallback)
                gnssCallbackRegistered = true
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun stopLocationUpdates() {
        isLocationUpdatesActive = false
        try {
            fusedLocationClient.removeLocationUpdates(fusedLocationCallback)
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

    private fun registerSensors() {
        val pressureSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
        if (pressureSensor != null) {
            sensorManager.registerListener(this, pressureSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }

        val hrSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE)
        if (hrSensor != null) {
            sensorManager.registerListener(this, hrSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }

        val stepCounter = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepCounter != null) {
            runCatching {
                sensorManager.registerListener(this, stepCounter, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
        val stepDetector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        if (stepDetector != null) {
            runCatching {
                sensorManager.registerListener(this, stepDetector, SensorManager.SENSOR_DELAY_NORMAL)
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
                if (_trackingState.value == TrackingState.TRACKING) {
                    elevationTracker.recordBarometerPressure(
                        pressureHpa = event.values[0],
                        timestampMillis = System.currentTimeMillis(),
                    )
                }
            }
            Sensor.TYPE_HEART_RATE -> {
                val hr = event.values[0].toInt()
                if (hr > 0) {
                    currentHeartRate = hr
                }
            }
            Sensor.TYPE_STEP_COUNTER -> {
                if (_trackingState.value == TrackingState.TRACKING) {
                    stepCadenceTracker.recordHardwareStepCounter(
                        cumulativeSinceReboot = event.values[0].toDouble(),
                        timestampMillis = System.currentTimeMillis(),
                    )
                }
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                if (_trackingState.value == TrackingState.TRACKING) {
                    stepCadenceTracker.recordStepDetectorEvent(
                        timestampMillis = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "DerFuchsGewaltmarsch:WearRuckTracking",
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                // 12-hour safety cap prevents leaked wakelock while supporting endurance marches
                wakeLock?.acquire(12 * 60 * 60 * 1000L)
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

    private fun sendWorkoutToPhoneDataLayer(workout: Workout) {
        serviceScope.launch(Dispatchers.IO) {
            try {
                WearWorkoutOutbox.enqueueAndSync(applicationContext, workout)
            } catch (_: Exception) {
            }
        }
    }

    private fun buildTrackingNotification(statusText: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notificationBuilder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("Der Fuchs Ruck")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)

        // Bind a Wear OS Ongoing Activity so the system treats the ruck as an active fitness
        // session and keeps it accessible instead of minimizing to the watch face.
        try {
            val ongoingStatus = Status.Builder()
                .addTemplate(statusText)
                .build()
            val ongoingActivity = OngoingActivity.Builder(
                applicationContext,
                NOTIFICATION_ID,
                notificationBuilder,
            )
                .setStaticIcon(android.R.drawable.ic_menu_mylocation)
                .setTouchIntent(pendingIntent)
                .setStatus(ongoingStatus)
                .build()
            ongoingActivity.apply(applicationContext)
        } catch (_: Exception) {
        }

        return notificationBuilder.build()
    }

    private fun startForegroundServiceNotification(statusText: String = "Ruck Tracking Active") {
        createNotificationChannel()
        val notification = buildTrackingNotification(statusText)

        val foregroundServiceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        startForeground(NOTIFICATION_ID, notification, foregroundServiceType)
    }

    private fun updateForegroundNotification(statusText: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildTrackingNotification(statusText))
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "Ruck Tracking",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "ruck_tracking_channel"
        private const val NOTIFICATION_ID = 1001
        const val WARMUP_AUTO_START_SECONDS = 10
    }
}
