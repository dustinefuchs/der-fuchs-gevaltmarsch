package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.CorrectedMetCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.CorrectedMetConfig
import com.example.derfuchsgevaltmarsch.core.calculations.KeytelCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrectedMetAndGenderTest {

    @Test
    fun standardMetCalibration_matchesClassicPandolfExactly() {
        val calibration = CorrectedMetCalculator.calibrate(
            CorrectedMetConfig(
                enabled = false,
                gender = ProfileGender.FEMALE,
                ageYears = 45,
                bodyWeightKg = 68.0,
                heightCm = 165.0,
                bodyFatPercent = 28.0,
            ),
        )
        assertFalse(calibration.isCorrected)
        assertEquals(1.0, calibration.rmrKcalPerKgPerHr, 1e-6)
        assertEquals(3.5, calibration.rmrVo2MlKgMin, 1e-6)
        assertEquals(1.0, calibration.metMultiplierVsStandard, 1e-6)

        val stdWatts = PandolfCalculator.calculateMetabolicRateWatts(68.0, 12.0, 1.4, 4.0, TerrainType.DIRT_ROAD)
        val calWatts = PandolfCalculator.calculateMetabolicRateWatts(68.0, 12.0, 1.4, 4.0, TerrainType.DIRT_ROAD, calibration)
        assertEquals(stdWatts, calWatts, 1e-6)

        val stdMet = PandolfCalculator.calculateMet(68.0, 12.0, 1.4, 4.0, TerrainType.DIRT_ROAD)
        val calMet = PandolfCalculator.calculateMet(68.0, 12.0, 1.4, 4.0, TerrainType.DIRT_ROAD, calibration)
        assertEquals(stdMet, calMet, 1e-6)
    }

    @Test
    fun correctedMet_withoutBodyComp_usesMifflinStJeorForGenderAndAge() {
        val male30 = CorrectedMetCalculator.calibrate(
            CorrectedMetConfig(
                enabled = true,
                gender = ProfileGender.MALE,
                ageYears = 30,
                bodyWeightKg = 80.0,
                heightCm = 180.0,
            ),
        )
        val female30 = CorrectedMetCalculator.calibrate(
            CorrectedMetConfig(
                enabled = true,
                gender = ProfileGender.FEMALE,
                ageYears = 30,
                bodyWeightKg = 80.0,
                heightCm = 180.0,
            ),
        )
        val male55 = CorrectedMetCalculator.calibrate(
            CorrectedMetConfig(
                enabled = true,
                gender = ProfileGender.MALE,
                ageYears = 55,
                bodyWeightKg = 80.0,
                heightCm = 180.0,
            ),
        )

        assertTrue(male30.isCorrected)
        assertFalse(male30.usedBodyComposition)
        // Mifflin-St Jeor Male 80kg, 180cm, 30yo = 800 + 1125 - 150 + 5 = 1780 kcal/day
        assertEquals(1780.0, male30.bmrKcalPerDay, 0.5)
        // Mifflin-St Jeor Female 80kg, 180cm, 30yo = 800 + 1125 - 150 - 161 = 1614 kcal/day
        assertEquals(1614.0, female30.bmrKcalPerDay, 0.5)
        // Older age lowers BMR -> lower RMR -> higher Corrected MET multiplier
        assertTrue(male55.bmrKcalPerDay < male30.bmrKcalPerDay)
        assertTrue(male55.metMultiplierVsStandard > male30.metMultiplierVsStandard)
        assertTrue(female30.metMultiplierVsStandard > male30.metMultiplierVsStandard)
    }

    @Test
    fun correctedMet_withBodyFat_usesMullerBodyCompEquationAndRespondsToComposition() {
        val leanAthlete = CorrectedMetCalculator.calibrate(
            CorrectedMetConfig(
                enabled = true,
                gender = ProfileGender.MALE,
                ageYears = 40,
                bodyWeightKg = 80.0,
                heightCm = 180.0,
                bodyFatPercent = 12.0,
            ),
        )
        val higherBf = CorrectedMetCalculator.calibrate(
            CorrectedMetConfig(
                enabled = true,
                gender = ProfileGender.MALE,
                ageYears = 40,
                bodyWeightKg = 80.0,
                heightCm = 180.0,
                bodyFatPercent = 28.0,
            ),
        )

        assertTrue(leanAthlete.usedBodyComposition)
        assertTrue(higherBf.usedBodyComposition)
        assertTrue(leanAthlete.equationName.contains("Müller"))
        assertTrue(leanAthlete.bmrKcalPerDay > higherBf.bmrKcalPerDay)
        assertTrue(leanAthlete.rmrVo2MlKgMin > higherBf.rmrVo2MlKgMin)

        // Same external workout load yields higher Corrected MET for the individual with lower RMR
        val metLean = PandolfCalculator.calculateAverageMet(600.0, 80.0, 3600L, leanAthlete)
        val metHigherBf = PandolfCalculator.calculateAverageMet(600.0, 80.0, 3600L, higherBf)
        assertTrue(metHigherBf > metLean)
    }

    @Test
    fun keytelGenderOverload_computesMaleFemaleAndNeutralMidpoint() {
        val male = KeytelCalculator.calculateEnergyExpenditureKcalPerMin(150, 75.0, 38, ProfileGender.MALE)
        val female = KeytelCalculator.calculateEnergyExpenditureKcalPerMin(150, 75.0, 38, ProfileGender.FEMALE)
        val unspecified = KeytelCalculator.calculateEnergyExpenditureKcalPerMin(150, 75.0, 38, ProfileGender.UNSPECIFIED)
        assertEquals((male + female) / 2.0, unspecified, 1e-6)
        assertTrue(male > female)
    }

    @Test
    fun vo2MaxNorms_stratifyByGenderAndAge() {
        // 41.0 mL/kg/min for a 42-year-old: Excellent for Female (38+), Good for Male (39..43.9)
        val femaleFeedback = Vo2MaxCalculator.buildFeedback(41.0, ageYears = 42, gender = ProfileGender.FEMALE)
        val maleFeedback = Vo2MaxCalculator.buildFeedback(41.0, ageYears = 42, gender = ProfileGender.MALE)
        assertEquals("Excellent", femaleFeedback.tier)
        assertEquals("Female 40–49", femaleFeedback.bracket.label)
        assertEquals("Good", maleFeedback.tier)
        assertEquals("Male 40–49", maleFeedback.bracket.label)
    }

    @Test
    fun legacyProfileJsonWithoutGenderOrCorrectedMet_normalizesSafely() {
        val legacyJson = """{"id":"legacy","name":"Old Profile","userBodyWeightKg":82.0,"userHeightCm":179.0}"""
        val parsed = Gson().fromJson(legacyJson, SettingsProfile::class.java).normalized()
        assertEquals(ProfileGender.UNSPECIFIED, parsed.gender)
        assertFalse(parsed.useCorrectedMet)
        assertEquals(null, parsed.bodyFatPercent)
        assertEquals(null, parsed.muscleMassPercent)
    }
}
