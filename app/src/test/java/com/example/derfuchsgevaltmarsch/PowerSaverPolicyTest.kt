package com.example.derfuchsgevaltmarsch

import com.example.derfuchsgevaltmarsch.tracking.LocationPowerSaveClassifier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerSaverPolicyTest {

    @Test
    fun powerSaveOff_neverBlocksScreenOffGps() {
        val modes = listOf(
            LocationPowerSaveClassifier.MODE_NO_CHANGE,
            LocationPowerSaveClassifier.MODE_GPS_DISABLED_WHEN_SCREEN_OFF,
            LocationPowerSaveClassifier.MODE_ALL_DISABLED_WHEN_SCREEN_OFF,
            LocationPowerSaveClassifier.MODE_FOREGROUND_ONLY,
            LocationPowerSaveClassifier.MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF,
        )
        modes.forEach { mode ->
            val result = LocationPowerSaveClassifier.assess(
                isPowerSaveMode = false,
                locationPowerSaveMode = mode,
            )
            assertFalse("Expected blocksScreenOffGps=false when power save is OFF (mode=$mode)", result.blocksScreenOffGps)
            assertNull("Expected no warning when power save is OFF (mode=$mode)", result.warningMessage)
        }
    }

    @Test
    fun powerSaveOn_allDisabledWhenScreenOff_flagsBlockAndMentionsAllGps() {
        val result = LocationPowerSaveClassifier.assess(
            isPowerSaveMode = true,
            locationPowerSaveMode = LocationPowerSaveClassifier.MODE_ALL_DISABLED_WHEN_SCREEN_OFF,
        )
        assertTrue(result.blocksScreenOffGps)
        val warning = result.warningMessage
        assertNotNull(warning)
        assertTrue(warning!!.contains("ALL GPS", ignoreCase = true))
        assertTrue(warning.contains("Pocket Lock", ignoreCase = true))
    }

    @Test
    fun powerSaveOn_gpsDisabledWhenScreenOff_flagsBlock() {
        val result = LocationPowerSaveClassifier.assess(
            isPowerSaveMode = true,
            locationPowerSaveMode = LocationPowerSaveClassifier.MODE_GPS_DISABLED_WHEN_SCREEN_OFF,
        )
        assertTrue(result.blocksScreenOffGps)
        assertNotNull(result.warningMessage)
        assertTrue(result.warningMessage!!.contains("disables GPS", ignoreCase = true))
    }

    @Test
    fun powerSaveOn_foregroundOnly_flagsBlock() {
        val result = LocationPowerSaveClassifier.assess(
            isPowerSaveMode = true,
            locationPowerSaveMode = LocationPowerSaveClassifier.MODE_FOREGROUND_ONLY,
        )
        assertTrue(result.blocksScreenOffGps)
        assertNotNull(result.warningMessage)
        assertTrue(result.warningMessage!!.contains("foreground", ignoreCase = true))
    }

    @Test
    fun powerSaveOn_throttledWhenScreenOff_flagsBlock() {
        val result = LocationPowerSaveClassifier.assess(
            isPowerSaveMode = true,
            locationPowerSaveMode = LocationPowerSaveClassifier.MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF,
        )
        assertTrue(result.blocksScreenOffGps)
        assertNotNull(result.warningMessage)
        assertTrue(result.warningMessage!!.contains("throttles", ignoreCase = true))
    }

    @Test
    fun powerSaveOn_noChangeOrUnknown_stillWarnsForOemPowerSaver() {
        val result = LocationPowerSaveClassifier.assess(
            isPowerSaveMode = true,
            locationPowerSaveMode = LocationPowerSaveClassifier.MODE_NO_CHANGE,
        )
        assertTrue(result.blocksScreenOffGps)
        assertNotNull(result.warningMessage)
        assertTrue(result.warningMessage!!.contains("Pocket Lock", ignoreCase = true))
    }
}
