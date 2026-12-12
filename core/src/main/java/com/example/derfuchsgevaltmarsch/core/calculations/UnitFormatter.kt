package com.example.derfuchsgevaltmarsch.core.calculations

import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
import com.example.derfuchsgevaltmarsch.core.models.ElevationUnit
import com.example.derfuchsgevaltmarsch.core.models.EnergyUnit
import com.example.derfuchsgevaltmarsch.core.models.FluidUnit
import com.example.derfuchsgevaltmarsch.core.models.PaceUnit
import com.example.derfuchsgevaltmarsch.core.models.WeightUnit
import java.util.Locale
import kotlin.math.roundToInt

object UnitFormatter {

    const val METERS_PER_MILE = 1609.344
    const val METERS_PER_KM = 1000.0
    const val YARDS_PER_METER = 1.0936133
    const val FEET_PER_METER = 3.2808399
    const val LBS_PER_KG = 2.2046226
    const val KJ_PER_KCAL = 4.184
    const val ML_PER_FL_OZ = 29.5735296
    const val CM_PER_INCH = 2.54

    // Distance
    fun convertDistance(meters: Double, unit: DistanceUnit): Double = when (unit) {
        DistanceUnit.MILES -> meters / METERS_PER_MILE
        DistanceUnit.KILOMETERS -> meters / METERS_PER_KM
        DistanceUnit.METERS -> meters
        DistanceUnit.YARDS -> meters * YARDS_PER_METER
    }

    fun formatDistanceValue(meters: Double, unit: DistanceUnit): String = when (unit) {
        DistanceUnit.MILES, DistanceUnit.KILOMETERS ->
            String.format(Locale.US, "%.2f", convertDistance(meters, unit))
        DistanceUnit.METERS, DistanceUnit.YARDS ->
            convertDistance(meters, unit).roundToInt().toString()
    }

    fun formatDistance(meters: Double, unit: DistanceUnit): String =
        "${formatDistanceValue(meters, unit)} ${unit.shortLabel}"

    // Pace (canonical storage: seconds per mile)
    fun convertPaceSec(secPerMile: Double, unit: PaceUnit): Double {
        if (secPerMile <= 0.0) return 0.0
        return when (unit) {
            PaceUnit.MIN_PER_MILE -> secPerMile
            PaceUnit.MIN_PER_KM -> secPerMile * (METERS_PER_KM / METERS_PER_MILE)
        }
    }

    fun paceSecToCanonicalSecPerMile(paceSecInUnit: Double, unit: PaceUnit): Double {
        if (paceSecInUnit <= 0.0) return 0.0
        return when (unit) {
            PaceUnit.MIN_PER_MILE -> paceSecInUnit
            PaceUnit.MIN_PER_KM -> paceSecInUnit * (METERS_PER_MILE / METERS_PER_KM)
        }
    }

    fun formatPaceValue(secPerMile: Double, unit: PaceUnit): String {
        val convertedSec = convertPaceSec(secPerMile, unit)
        if (convertedSec <= 0.0) return "--:--"
        val totalSec = convertedSec.roundToInt()
        val mins = totalSec / 60
        val secs = totalSec % 60
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }

    fun formatPace(secPerMile: Double, unit: PaceUnit): String =
        "${formatPaceValue(secPerMile, unit)}${unit.shortLabel}"

    // Weight (canonical storage: kilograms)
    fun convertWeight(kg: Double, unit: WeightUnit): Double = when (unit) {
        WeightUnit.KILOGRAMS -> kg
        WeightUnit.POUNDS -> kg * LBS_PER_KG
    }

    fun weightToKg(value: Double, unit: WeightUnit): Double = when (unit) {
        WeightUnit.KILOGRAMS -> value
        WeightUnit.POUNDS -> value / LBS_PER_KG
    }

    fun formatWeightValue(kg: Double, unit: WeightUnit, decimals: Int = 0): String {
        val v = convertWeight(kg, unit)
        return if (decimals <= 0) {
            v.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.${decimals}f", v)
        }
    }

    fun formatWeight(kg: Double, unit: WeightUnit, decimals: Int = 0): String =
        "${formatWeightValue(kg, unit, decimals)} ${unit.shortLabel}"

    // Height (canonical storage: centimeters)
    fun cmToTotalInches(cm: Double): Double = cm / CM_PER_INCH

    fun inchesToCm(totalInches: Double): Double = totalInches * CM_PER_INCH

    fun feetInchesToCm(feet: Int, inches: Int): Double = ((feet * 12) + inches) * CM_PER_INCH

    fun cmToFeetAndInches(cm: Double): Pair<Int, Int> {
        val totalInches = cmToTotalInches(cm).roundToInt().coerceAtLeast(0)
        return (totalInches / 12) to (totalInches % 12)
    }

    fun formatHeight(heightCm: Double, elevationUnit: ElevationUnit): String = when (elevationUnit) {
        ElevationUnit.FEET -> {
            val (ft, inch) = cmToFeetAndInches(heightCm)
            "$ft'$inch\""
        }
        ElevationUnit.METERS -> "${heightCm.roundToInt()} cm"
    }

    // Elevation (canonical storage: meters)
    fun convertElevation(meters: Double, unit: ElevationUnit): Double = when (unit) {
        ElevationUnit.METERS -> meters
        ElevationUnit.FEET -> meters * FEET_PER_METER
    }

    fun formatElevation(meters: Double, unit: ElevationUnit): String =
        "${convertElevation(meters, unit).roundToInt()} ${unit.shortLabel}"

    // Energy (canonical storage: kilocalories)
    fun convertEnergy(kcal: Double, unit: EnergyUnit): Double = when (unit) {
        EnergyUnit.KILOCALORIES -> kcal
        EnergyUnit.KILOJOULES -> kcal * KJ_PER_KCAL
    }

    fun formatEnergy(kcal: Double, unit: EnergyUnit): String =
        "${convertEnergy(kcal, unit).roundToInt()} ${unit.shortLabel}"

    // Fluid / Sweat Loss (canonical storage: milliliters)
    fun convertFluid(ml: Double, unit: FluidUnit): Double = when (unit) {
        FluidUnit.MILLILITERS -> ml
        FluidUnit.LITERS -> ml / 1000.0
        FluidUnit.FLUID_OUNCES -> ml / ML_PER_FL_OZ
    }

    fun formatFluid(ml: Double, unit: FluidUnit): String = when (unit) {
        FluidUnit.MILLILITERS -> "${ml.roundToInt()} ${unit.shortLabel}"
        FluidUnit.LITERS -> String.format(Locale.US, "%.2f %s", convertFluid(ml, unit), unit.shortLabel)
        FluidUnit.FLUID_OUNCES -> String.format(Locale.US, "%.1f %s", convertFluid(ml, unit), unit.shortLabel)
    }

    fun formatRehydrationRecommendation(sweatLossMl: Double, unit: FluidUnit): String {
        val targetMl = sweatLossMl * 1.25
        val targetFormatted = when (unit) {
            FluidUnit.MILLILITERS -> "${targetMl.roundToInt()} ml"
            FluidUnit.LITERS -> String.format(Locale.US, "%.2f L", targetMl / 1000.0)
            FluidUnit.FLUID_OUNCES -> String.format(Locale.US, "%.1f fl oz", targetMl / ML_PER_FL_OZ)
        }
        return "Drink ~$targetFormatted of water + electrolytes to fully rehydrate."
    }

    // Steps, Cadence & Stride Length
    fun formatSteps(steps: Long): String {
        if (steps <= 0L) return "--"
        return String.format(Locale.US, "%,d", steps)
    }

    fun formatCompactSteps(steps: Long): String {
        if (steps <= 0L) return "--"
        return when {
            steps >= 100_000L -> String.format(Locale.US, "%.0fk", steps / 1_000.0)
            steps >= 10_000L -> String.format(Locale.US, "%.1fk", steps / 1_000.0)
            else -> String.format(Locale.US, "%,d", steps)
        }
    }

    fun formatCadence(cadenceSpm: Double): String {
        if (!cadenceSpm.isFinite() || cadenceSpm <= 0.0) return "--"
        return "${cadenceSpm.roundToInt()} spm"
    }

    fun formatStrideLength(strideMeters: Double, elevationUnit: ElevationUnit): String {
        if (!strideMeters.isFinite() || strideMeters <= 0.0) return "--"
        return when (elevationUnit) {
            ElevationUnit.METERS -> String.format(Locale.US, "%.2f m", strideMeters)
            ElevationUnit.FEET -> String.format(Locale.US, "%.2f ft", strideMeters * FEET_PER_METER)
        }
    }
}
