package com.example.derfuchsgevaltmarsch.core.calculations

/**
 * Result of evaluating whether a selected ruck pack weight exceeds the 1/3 body-weight
 * safety guideline.
 */
data class PackWeightSafetyAssessment(
    val exceedsOneThirdBodyWeight: Boolean,
    val packWeightKg: Double,
    val bodyWeightKg: Double,
    val maxRecommendedPackWeightKg: Double,
    val percentOfBodyWeight: Double,
)

/**
 * Shared safety guideline checker for both Phone and Wear OS ruck start flows.
 * Carrying a pack heavier than 1/3 (33.3%) of body weight is not recommended due to
 * elevated musculoskeletal and overuse injury risk.
 */
object PackWeightSafety {

    const val MAX_RECOMMENDED_BODY_WEIGHT_RATIO = 1.0 / 3.0

    // Small tolerance (0.1 g) so exact 1/3 loads after lb<->kg conversions do not false-trigger.
    private const val EPSILON_KG = 1e-4

    fun assess(
        packWeightKg: Double,
        bodyWeightKg: Double,
    ): PackWeightSafetyAssessment {
        val safePack = if (packWeightKg.isFinite() && packWeightKg > 0.0) packWeightKg else 0.0
        val safeBody = if (bodyWeightKg.isFinite() && bodyWeightKg > 0.0) bodyWeightKg else 0.0
        if (safeBody <= 0.0) {
            return PackWeightSafetyAssessment(
                exceedsOneThirdBodyWeight = false,
                packWeightKg = safePack,
                bodyWeightKg = 0.0,
                maxRecommendedPackWeightKg = 0.0,
                percentOfBodyWeight = 0.0,
            )
        }

        val maxRecommendedKg = safeBody * MAX_RECOMMENDED_BODY_WEIGHT_RATIO
        val percentOfBody = (safePack / safeBody) * 100.0
        val exceeds = safePack > maxRecommendedKg + EPSILON_KG

        return PackWeightSafetyAssessment(
            exceedsOneThirdBodyWeight = exceeds,
            packWeightKg = safePack,
            bodyWeightKg = safeBody,
            maxRecommendedPackWeightKg = maxRecommendedKg,
            percentOfBodyWeight = percentOfBody,
        )
    }

    fun isExceedingOneThirdBodyWeight(
        packWeightKg: Double,
        bodyWeightKg: Double,
    ): Boolean = assess(packWeightKg = packWeightKg, bodyWeightKg = bodyWeightKg).exceedsOneThirdBodyWeight
}
