package com.example.derfuchsgevaltmarsch

import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.tracking.BleHrConnectionStatus
import com.example.derfuchsgevaltmarsch.tracking.BleHrUiState
import com.example.derfuchsgevaltmarsch.tracking.HeartRateMeasurementParser
import com.example.derfuchsgevaltmarsch.tracking.PhoneHrGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneRuckAndBleHrTest {

    @Test
    fun parseHeartRateBpm_uint8StandardPayload_returnsBpm() {
        val payload = byteArrayOf(0x00, 138.toByte())
        assertEquals(138, HeartRateMeasurementParser.parseHeartRateBpm(payload))
    }

    @Test
    fun parseHeartRateBpm_uint8WithContactAndRrFlags_returnsBpm() {
        // Bit 0 = 0 (UINT8), sensor contact bits & RR interval bits set
        val payload = byteArrayOf(0x16, 152.toByte(), 0x20, 0x03)
        assertEquals(152, HeartRateMeasurementParser.parseHeartRateBpm(payload))
    }

    @Test
    fun parseHeartRateBpm_uint16LittleEndianPayload_returnsBpm() {
        // Bit 0 = 1 (UINT16), value = 156 (0x009C)
        val payload = byteArrayOf(0x01, 0x9C.toByte(), 0x00)
        assertEquals(156, HeartRateMeasurementParser.parseHeartRateBpm(payload))
    }

    @Test
    fun parseHeartRateBpm_malformedOrOutOfRange_returnsNull() {
        assertNull(HeartRateMeasurementParser.parseHeartRateBpm(byteArrayOf()))
        assertNull(HeartRateMeasurementParser.parseHeartRateBpm(byteArrayOf(0x00)))
        assertNull(HeartRateMeasurementParser.parseHeartRateBpm(byteArrayOf(0x01, 0x80.toByte())))
        assertNull(HeartRateMeasurementParser.parseHeartRateBpm(byteArrayOf(0x00, 0x00)))
        assertNull(HeartRateMeasurementParser.parseHeartRateBpm(byteArrayOf(0x01, 0x2C, 0x01))) // 300 bpm
    }

    @Test
    fun bleHrUiState_isHrEnabled_trueOnlyWhenConnectedSynced() {
        assertFalse(BleHrUiState(status = BleHrConnectionStatus.DISCONNECTED).isHrEnabled)
        assertFalse(BleHrUiState(status = BleHrConnectionStatus.SCANNING).isHrEnabled)
        assertFalse(BleHrUiState(status = BleHrConnectionStatus.CONNECTING).isHrEnabled)
        assertTrue(BleHrUiState(status = BleHrConnectionStatus.CONNECTED_SYNCED).isHrEnabled)
    }

    @Test
    fun phoneHrGate_blocksAllHrCalculationsWhenNotSynced() {
        assertEquals(0, PhoneHrGate.effectiveHeartRate(isExternalHrSynced = false, rawBpm = 148))
        assertEquals(
            0.0,
            PhoneHrGate.computeHrTickCalories(
                isExternalHrSynced = false,
                heartRateBpm = 148,
                bodyWeightKg = 80.0,
            ),
            0.0001,
        )
        assertEquals(
            0.0,
            PhoneHrGate.computeVo2MaxIfHrSynced(
                isExternalHrSynced = false,
                avgMet = 7.8,
                avgHeartRate = 148,
                durationSeconds = 1800L,
                distanceMeters = 3200.0,
            ),
            0.0001,
        )
    }

    @Test
    fun phoneHrGate_enablesHrCalculationsWhenSyncedToExternalMonitor() {
        assertEquals(148, PhoneHrGate.effectiveHeartRate(isExternalHrSynced = true, rawBpm = 148))

        val hrTickKcal = PhoneHrGate.computeHrTickCalories(
            isExternalHrSynced = true,
            heartRateBpm = 148,
            bodyWeightKg = 80.0,
            durationSeconds = 1.0,
        )
        assertTrue("Expected positive HR calories when synced, got $hrTickKcal", hrTickKcal > 0.0)

        val vo2Max = PhoneHrGate.computeVo2MaxIfHrSynced(
            isExternalHrSynced = true,
            avgMet = 7.8,
            avgHeartRate = 148,
            durationSeconds = 1800L,
            distanceMeters = 3200.0,
        )
        assertTrue("Expected valid VO2 Max when synced, got $vo2Max", vo2Max > 20.0)
    }

    @Test
    fun phoneHrGate_hasHeartRateData_distinguishesNoHrAndExternalHrWorkouts() {
        val noHrWorkout = Workout(
            id = "phone-no-hr",
            startTimeEpochMillis = 1000L,
            endTimeEpochMillis = 61000L,
            durationSeconds = 60L,
            distanceMeters = 150.0,
            totalElevationGainMeters = 5.0,
            caloriesPandolf = 12.0,
            caloriesHeartRate = 0.0,
            packWeightKg = 14.0,
            bodyWeightKg = 80.0,
            avgPaceSecPerKm = 400.0,
            avgPaceSecPerMile = 643.0,
            avgHeartRate = 0,
            maxHeartRate = 0,
            sweatLossMl = 25.0,
            recoveryTimeHours = 1.0,
            estimatedVo2Max = 0.0,
            samples = listOf(
                RuckSample(
                    timestampEpochMillis = 1000L,
                    latitude = 37.77,
                    longitude = -122.41,
                    elevationMeters = 20.0,
                    heartRate = 0,
                    speedMetersPerSec = 1.6,
                    paceSecPerKm = 625.0,
                    paceSecPerMile = 1005.0,
                    gradePercent = 1.0,
                    distanceSoFarMeters = 150.0,
                    elevationGainSoFarMeters = 5.0,
                    caloriesPandolfSoFar = 12.0,
                    caloriesHeartRateSoFar = 0.0,
                ),
            ),
        )
        assertFalse(PhoneHrGate.hasHeartRateData(noHrWorkout))

        val withExternalHr = noHrWorkout.copy(
            id = "phone-ble-hr",
            avgHeartRate = 142,
            maxHeartRate = 158,
            samples = noHrWorkout.samples.map { it.copy(heartRate = 142) },
        )
        assertTrue(PhoneHrGate.hasHeartRateData(withExternalHr))
    }
}
