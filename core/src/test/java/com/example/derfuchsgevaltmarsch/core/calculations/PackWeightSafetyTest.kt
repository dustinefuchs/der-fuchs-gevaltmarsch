package com.example.derfuchsgevaltmarsch.core.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackWeightSafetyTest {

    @Test
    fun packWeightBelowOneThirdIsSafe() {
        val assessment = PackWeightSafety.assess(
            packWeightKg = 20.0,
            bodyWeightKg = 90.0,
        )
        assertFalse(assessment.exceedsOneThirdBodyWeight)
        assertEquals(30.0, assessment.maxRecommendedPackWeightKg, 0.001)
        assertEquals(22.222, assessment.percentOfBodyWeight, 0.01)
    }

    @Test
    fun exactOneThirdBodyWeightInKgOrPoundsDoesNotFalseTrigger() {
        // Exact 30 kg / 90 kg
        assertFalse(PackWeightSafety.isExceedingOneThirdBodyWeight(packWeightKg = 30.0, bodyWeightKg = 90.0))

        // Exact 60 lb / 180 lb converted through lb<->kg floating-point arithmetic
        val body180LbInKg = 180.0 / UnitFormatter.LBS_PER_KG
        val pack60LbInKg = 60.0 / UnitFormatter.LBS_PER_KG
        assertFalse(PackWeightSafety.isExceedingOneThirdBodyWeight(packWeightKg = pack60LbInKg, bodyWeightKg = body180LbInKg))
    }

    @Test
    fun packWeightAboveOneThirdTriggersWarningWithAccurateNumbers() {
        val body180LbInKg = 180.0 / UnitFormatter.LBS_PER_KG
        val pack61LbInKg = 61.0 / UnitFormatter.LBS_PER_KG
        val assessment = PackWeightSafety.assess(
            packWeightKg = pack61LbInKg,
            bodyWeightKg = body180LbInKg,
        )
        assertTrue(assessment.exceedsOneThirdBodyWeight)
        assertEquals(60.0, UnitFormatter.convertWeight(assessment.maxRecommendedPackWeightKg, com.example.derfuchsgevaltmarsch.core.models.WeightUnit.POUNDS), 0.01)
        assertEquals(33.888, assessment.percentOfBodyWeight, 0.02)
    }

    @Test
    fun invalidOrZeroInputsFailSafeWithoutWarning() {
        assertFalse(PackWeightSafety.isExceedingOneThirdBodyWeight(packWeightKg = 25.0, bodyWeightKg = 0.0))
        assertFalse(PackWeightSafety.isExceedingOneThirdBodyWeight(packWeightKg = 25.0, bodyWeightKg = -70.0))
        assertFalse(PackWeightSafety.isExceedingOneThirdBodyWeight(packWeightKg = Double.NaN, bodyWeightKg = 80.0))
        assertFalse(PackWeightSafety.isExceedingOneThirdBodyWeight(packWeightKg = 25.0, bodyWeightKg = Double.NaN))
        assertFalse(PackWeightSafety.isExceedingOneThirdBodyWeight(packWeightKg = 0.0, bodyWeightKg = 80.0))
    }
}
