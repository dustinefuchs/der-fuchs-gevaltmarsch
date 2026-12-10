package com.example.derfuchsgevaltmarsch

import com.example.derfuchsgevaltmarsch.tracking.PaceDriftClassifier
import com.example.derfuchsgevaltmarsch.tracking.PaceDriftStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class PaceDriftStatusTest {

    @Test
    fun slowPaceBehindTargetIsClassifiedAsTooSlowForRedIndicator() {
        // Target 15:00/mi (900s), tolerance ±60s -> 16:30/mi (990s) is low / too slow -> Red
        val status = PaceDriftClassifier.classify(
            currentPaceSecPerMile = 990.0,
            targetPaceSecPerMile = 900.0,
            toleranceSecPerMile = 60.0,
        )
        assertEquals(PaceDriftStatus.TOO_SLOW, status)
    }

    @Test
    fun fastPaceAheadOfTargetIsClassifiedAsTooFastForYellowIndicator() {
        // Target 15:00/mi (900s), tolerance ±60s -> 13:30/mi (810s) is high / too fast -> Yellow
        val status = PaceDriftClassifier.classify(
            currentPaceSecPerMile = 810.0,
            targetPaceSecPerMile = 900.0,
            toleranceSecPerMile = 60.0,
        )
        assertEquals(PaceDriftStatus.TOO_FAST, status)
    }

    @Test
    fun paceWithinToleranceOrZeroIsOnTarget() {
        assertEquals(
            PaceDriftStatus.ON_TARGET,
            PaceDriftClassifier.classify(900.0, 900.0, 60.0),
        )
        assertEquals(
            PaceDriftStatus.ON_TARGET,
            PaceDriftClassifier.classify(840.0, 900.0, 60.0),
        )
        assertEquals(
            PaceDriftStatus.ON_TARGET,
            PaceDriftClassifier.classify(960.0, 900.0, 60.0),
        )
        assertEquals(
            PaceDriftStatus.ON_TARGET,
            PaceDriftClassifier.classify(0.0, 900.0, 60.0),
        )
        assertEquals(
            PaceDriftStatus.ON_TARGET,
            PaceDriftClassifier.classify(990.0, 0.0, 60.0),
        )
    }
}
