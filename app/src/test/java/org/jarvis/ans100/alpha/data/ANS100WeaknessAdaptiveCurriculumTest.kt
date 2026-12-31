package org.jarvis.ans100.alpha.data

import org.jarvis.ans100.alpha.data.ANS100ControlledBenchmarkCaseFactory.Family
import org.junit.Assert.*
import org.junit.Test

class ANS100WeaknessAdaptiveCurriculumTest {
    @Test fun startsWithBalancedQuotasUntilEnoughVerifiedEvidenceExists() {
        val snapshot = ANS100WeaknessAdaptiveCurriculum.restore(emptyMap(), emptyMap())
        val plan = ANS100WeaknessAdaptiveCurriculum.plan(snapshot)
        assertNull(plan.targetedFamily)
        assertEquals(setOf(2), plan.casesPerFamily.values.toSet())
    }

    @Test fun doesNotInventWeaknessWhenMeasuredFamiliesAreTiedOrOnlyOneIsEligible() {
        val tied = ANS100WeaknessAdaptiveCurriculum.restore(
            verified = mapOf(Family.POSITIVE to 8, Family.NEGATIVE to 8),
            exactMatches = mapOf(Family.POSITIVE to 5, Family.NEGATIVE to 5),
        )
        assertNull(ANS100WeaknessAdaptiveCurriculum.plan(tied).targetedFamily)

        val single = ANS100WeaknessAdaptiveCurriculum.restore(
            verified = mapOf(Family.POSITIVE to 8),
            exactMatches = mapOf(Family.POSITIVE to 1),
        )
        assertNull(ANS100WeaknessAdaptiveCurriculum.plan(single).targetedFamily)
    }

    @Test fun targetsLowestVerifiedAccuracyButKeepsBaselineForEveryFamily() {
        val snapshot = ANS100WeaknessAdaptiveCurriculum.restore(
            verified = mapOf(Family.POSITIVE to 8, Family.NEGATIVE to 8, Family.UNKNOWN to 8),
            exactMatches = mapOf(Family.POSITIVE to 7, Family.NEGATIVE to 3, Family.UNKNOWN to 8),
        )
        val plan = ANS100WeaknessAdaptiveCurriculum.plan(snapshot)
        assertEquals(Family.NEGATIVE, plan.targetedFamily)
        assertEquals(6, plan.casesPerFamily[Family.NEGATIVE])
        assertEquals(2, plan.casesPerFamily[Family.POSITIVE])
        assertEquals(2, plan.casesPerFamily[Family.UNKNOWN])
        assertEquals(2, plan.casesPerFamily[Family.CONFLICT])
    }

    @Test fun verifiedBatchResultsAccumulateOnlyOracleConfirmedCounts() {
        val initial = ANS100WeaknessAdaptiveCurriculum.restore(emptyMap(), emptyMap())
        val updated = ANS100WeaknessAdaptiveCurriculum.recordVerified(
            initial,
            mapOf(
                "POSITIVE" to ANS100ControlledBenchmarkRunner.FamilyResult(3, 2),
                "NEGATIVE" to ANS100ControlledBenchmarkRunner.FamilyResult(2, 0),
            ),
        )
        assertEquals(3, updated.stats.getValue(Family.POSITIVE).verified)
        assertEquals(2, updated.stats.getValue(Family.POSITIVE).exactMatches)
        assertEquals(2, updated.stats.getValue(Family.NEGATIVE).verified)
        assertEquals(0, updated.stats.getValue(Family.NEGATIVE).exactMatches)
    }

    @Test fun restoresCorruptOrExcessiveCountsIntoBoundedValidStatistics() {
        val snapshot = ANS100WeaknessAdaptiveCurriculum.restore(
            verified = mapOf(Family.POSITIVE to Int.MAX_VALUE),
            exactMatches = mapOf(Family.POSITIVE to Int.MAX_VALUE),
        )
        assertEquals(ANS100WeaknessAdaptiveCurriculum.MAX_RECORDED_PER_FAMILY, snapshot.stats.getValue(Family.POSITIVE).verified)
        assertEquals(ANS100WeaknessAdaptiveCurriculum.MAX_RECORDED_PER_FAMILY, snapshot.stats.getValue(Family.POSITIVE).exactMatches)
    }
}
