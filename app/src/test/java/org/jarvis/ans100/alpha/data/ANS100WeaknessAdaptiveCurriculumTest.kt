package org.jarvis.ans100.alpha.data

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
            verified = mapOf(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE to 8, ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE to 8),
            exactMatches = mapOf(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE to 5, ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE to 5),
        )
        assertNull(ANS100WeaknessAdaptiveCurriculum.plan(tied).targetedFamily)

        val single = ANS100WeaknessAdaptiveCurriculum.restore(
            verified = mapOf(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE to 8),
            exactMatches = mapOf(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE to 1),
        )
        assertNull(ANS100WeaknessAdaptiveCurriculum.plan(single).targetedFamily)
    }

    @Test fun targetsLowestVerifiedAccuracyButKeepsBaselineForEveryFamily() {
        val snapshot = ANS100WeaknessAdaptiveCurriculum.restore(
            verified = mapOf(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE to 8, ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE to 8, ANS100ControlledBenchmarkCaseFactory.Family.UNKNOWN to 8),
            exactMatches = mapOf(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE to 7, ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE to 3, ANS100ControlledBenchmarkCaseFactory.Family.UNKNOWN to 8),
        )
        val plan = ANS100WeaknessAdaptiveCurriculum.plan(snapshot)
        assertEquals(ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE, plan.targetedFamily)
        assertEquals(6, plan.casesPerFamily[ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE])
        assertEquals(2, plan.casesPerFamily[ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE])
        assertEquals(2, plan.casesPerFamily[ANS100ControlledBenchmarkCaseFactory.Family.UNKNOWN])
        assertEquals(2, plan.casesPerFamily[ANS100ControlledBenchmarkCaseFactory.Family.CONFLICT])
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
        assertEquals(3, updated.stats.getValue(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE).verified)
        assertEquals(2, updated.stats.getValue(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE).exactMatches)
        assertEquals(2, updated.stats.getValue(ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE).verified)
        assertEquals(0, updated.stats.getValue(ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE).exactMatches)
    }

    @Test fun restoresCorruptOrExcessiveCountsIntoBoundedValidStatistics() {
        val snapshot = ANS100WeaknessAdaptiveCurriculum.restore(
            verified = mapOf(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE to Int.MAX_VALUE),
            exactMatches = mapOf(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE to Int.MAX_VALUE),
        )
        assertEquals(ANS100WeaknessAdaptiveCurriculum.MAX_RECORDED_PER_FAMILY, snapshot.stats.getValue(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE).verified)
        assertEquals(ANS100WeaknessAdaptiveCurriculum.MAX_RECORDED_PER_FAMILY, snapshot.stats.getValue(ANS100ControlledBenchmarkCaseFactory.Family.POSITIVE).exactMatches)
    }
}
