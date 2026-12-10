package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PandolfCalculatorTest {

    @Test
    fun testStandingMetabolicRate() {
        val watts = PandolfCalculator.calculateMetabolicRateWatts(
            bodyWeightKg = 80.0,
            packWeightKg = 20.0,
            speedMetersPerSec = 0.0,
            gradePercent = 0.0
        )
        // M = 1.5*80 + 2.0*(80+20)*(20/80)^2 = 120 + 200 * 0.0625 = 120 + 12.5 = 132.5 Watts
        assertEquals(132.5, watts, 0.1)
    }

    @Test
    fun testWalkingFlatLevel() {
        val watts = PandolfCalculator.calculateMetabolicRateWatts(
            bodyWeightKg = 80.0,
            packWeightKg = 20.0,
            speedMetersPerSec = 1.34, // ~3 mph (4.8 km/h)
            gradePercent = 0.0
        )
        // Standing = 132.5 W. Movement = 1.0 * (100) * (1.5 * 1.34^2 + 0) = 100 * 2.6934 = 269.34 W. Total = ~401.84 W
        assertTrue(watts > 350.0)
        assertTrue(watts < 450.0)

        val caloriesFor1Hour = PandolfCalculator.wattsToCalories(watts, 3600.0)
        assertTrue(caloriesFor1Hour > 300.0)
        assertTrue(caloriesFor1Hour < 400.0)
    }

    @Test
    fun testUphillWalkingIncreasesCalories() {
        val flatWatts = PandolfCalculator.calculateMetabolicRateWatts(80.0, 20.0, 1.34, 0.0)
        val uphillWatts = PandolfCalculator.calculateMetabolicRateWatts(80.0, 20.0, 1.34, 5.0) // 5% grade

        assertTrue("Uphill watts should be greater than flat watts", uphillWatts > flatWatts)
    }
}
