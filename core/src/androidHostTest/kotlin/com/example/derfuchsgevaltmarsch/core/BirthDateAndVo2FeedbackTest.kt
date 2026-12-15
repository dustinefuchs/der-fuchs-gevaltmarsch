package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.models.BirthDateUtils
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class BirthDateAndVo2FeedbackTest {

    private fun epochMillisFor(year: Int, month1Based: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun parseAndNormalizeIsoDateHandlesValidAndLeapYearDates() {
        assertEquals(Triple(1988, 6, 15), BirthDateUtils.parseIsoDate("1988-06-15"))
        assertEquals("2000-02-29", BirthDateUtils.normalizeIsoDate("2000-2-29"))
        assertNull(BirthDateUtils.parseIsoDate("1999-02-29")) // non-leap year
        assertNull(BirthDateUtils.parseIsoDate("1988-13-01"))
        assertNull(BirthDateUtils.parseIsoDate("invalid"))
        assertNull(BirthDateUtils.parseIsoDate(""))
        assertEquals("Jun 15, 1988", BirthDateUtils.formatDisplayDate("1988-06-15"))
        assertEquals("Not set", BirthDateUtils.formatDisplayDate(null))
    }

    @Test
    fun calculateAgeYearsRespectsExactBirthdayBoundary() {
        val dayBeforeBirthday = epochMillisFor(2026, 6, 14)
        val onBirthday = epochMillisFor(2026, 6, 15)

        assertEquals(37, BirthDateUtils.calculateAgeYears("1988-06-15", dayBeforeBirthday))
        assertEquals(38, BirthDateUtils.calculateAgeYears("1988-06-15", onBirthday))
        assertNull(BirthDateUtils.calculateAgeYears("2022-01-01", onBirthday)) // under MIN_AGE_YEARS
        assertNull(BirthDateUtils.calculateAgeYears("2030-01-01", onBirthday)) // future date
    }

    @Test
    fun settingsProfileNormalizationPreservesValidBirthDateAndClearsMalformed() {
        val valid = SettingsProfile(name = "Test", birthDateIso = "1985-03-09").normalized()
        assertEquals("1985-03-09", valid.birthDateIso)
        assertEquals(41, valid.ageYearsOrNull(epochMillisFor(2026, 6, 1)))

        val malformed = SettingsProfile(name = "Bad", birthDateIso = "not-a-date").normalized()
        assertNull(malformed.birthDateIso)
        assertEquals(SettingsProfile.DEFAULT_AGE_YEARS, malformed.effectiveAgeYears(epochMillisFor(2026, 6, 1)))
    }

    @Test
    fun vo2MaxFeedbackAdaptsTiersAndSummaryToAgeDecade() {
        // Same 45.0 mL/kg/min VO2 max maps to progressively higher tiers across age decades
        assertEquals("Good", Vo2MaxCalculator.fitnessCategory(45.0, ageYears = 25))
        assertEquals("Good", Vo2MaxCalculator.fitnessCategory(45.0, ageYears = 35))
        assertEquals("Excellent", Vo2MaxCalculator.fitnessCategory(45.0, ageYears = 45))
        assertEquals("Excellent", Vo2MaxCalculator.fitnessCategory(45.0, ageYears = 55))
        assertEquals("Superior", Vo2MaxCalculator.fitnessCategory(45.0, ageYears = 62))

        val calibrated = Vo2MaxCalculator.buildFeedback(45.0, ageYears = 45)
        assertEquals("Excellent", calibrated.tier)
        assertEquals("Age 40–49", calibrated.bracket.label)
        assertEquals(177, calibrated.estimatedHrMax) // 208 - 0.7 * 45 = 176.5 -> 177
        assertTrue(calibrated.summary.contains("age 45"))
        assertNotNull(calibrated.nextTierHint)
        assertTrue(calibrated.nextTierHint!!.contains("Superior"))

        val uncalibrated = Vo2MaxCalculator.buildFeedback(45.0, ageYears = null)
        assertEquals("Good", uncalibrated.tier)
        assertTrue(uncalibrated.summary.contains("Birth Date"))
    }

    @Test
    fun heartRateZoneLabelReflectsAgeCalibratedHrMax() {
        // Age 50 -> HRmax = 208 - 35 = 173 bpm; 145 bpm = ~84% HRmax -> Zone 4 (Threshold)
        val zone = Vo2MaxCalculator.heartRateZoneLabel(avgHeartRate = 145, ageYears = 50)
        assertTrue("Expected Zone 4 for 145 bpm at age 50, got $zone", zone.startsWith("Zone 4"))
        assertEquals("--", Vo2MaxCalculator.heartRateZoneLabel(avgHeartRate = 0, ageYears = 50))
    }
}
