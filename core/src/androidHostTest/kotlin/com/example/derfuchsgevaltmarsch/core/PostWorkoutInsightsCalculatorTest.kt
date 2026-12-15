package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import org.junit.Assert.assertTrue
import org.junit.Test

class PostWorkoutInsightsCalculatorTest {

    @Test
    fun testSweatLossEstimation() {
        val sweatLossMl = PostWorkoutInsightsCalculator.estimateSweatLossMl(
            durationSeconds = 3600, // 1 hour
            totalCaloriesBurned = 500.0,
            packWeightKg = 15.0
        )
        assertTrue("Sweat loss should be positive for 1 hr workout", sweatLossMl > 300.0)

        val recommendation = PostWorkoutInsightsCalculator.getRehydrationRecommendation(sweatLossMl)
        assertTrue("Recommendation should contain fluid amount", recommendation.contains("L of water"))
    }

    @Test
    fun testRecoveryTimeEstimation() {
        val recoveryHours = PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(
            durationSeconds = 7200, // 2 hours
            bodyWeightKg = 80.0,
            packWeightKg = 20.0,
            avgHeartRate = 135,
            userAge = 30
        )
        assertTrue("Recovery hours should be between 4 and 72", recoveryHours in 4.0..72.0)
    }
}
