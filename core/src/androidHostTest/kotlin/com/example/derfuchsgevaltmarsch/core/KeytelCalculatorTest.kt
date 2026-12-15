package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.KeytelCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeytelCalculatorTest {

    @Test
    fun testMaleHeartRateCalories() {
        val kcalPerMin = KeytelCalculator.calculateEnergyExpenditureKcalPerMin(
            heartRate = 140,
            bodyWeightKg = 80.0,
            ageYears = 30,
            isMale = true
        )
        assertTrue("kcal/min should be positive", kcalPerMin > 5.0)

        val segmentCalories = KeytelCalculator.calculateSegmentCalories(
            heartRate = 140,
            bodyWeightKg = 80.0,
            ageYears = 30,
            isMale = true,
            durationSeconds = 60.0
        )
        assertEquals(kcalPerMin, segmentCalories, 0.01)
    }

    @Test
    fun testLowHeartRateReturnsZero() {
        val kcalPerMin = KeytelCalculator.calculateEnergyExpenditureKcalPerMin(
            heartRate = 35,
            bodyWeightKg = 80.0,
            ageYears = 30,
            isMale = true
        )
        assertEquals(0.0, kcalPerMin, 0.001)
    }
}
