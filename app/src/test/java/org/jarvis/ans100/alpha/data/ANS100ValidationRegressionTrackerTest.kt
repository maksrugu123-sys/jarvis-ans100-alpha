package org.jarvis.ans100.alpha.data

import org.junit.Assert.*
import org.junit.Test

class ANS100ValidationRegressionTrackerTest {
    private val Family = ANS100ControlledBenchmarkCaseFactory.Family

    @Test fun validationSplitUsesDistinctIdsAndInputsFromTraining() {
        val training = ANS100ControlledBenchmarkCaseFactory.createTrainingCases(seed = 41)
        val validation = ANS100ControlledBenchmarkCaseFactory.createValidationCases(seed = 10_041)
        assertEquals(32, training.size)
        assertEquals(32, validation.size)
        assertTrue(training.map { it.caseId }.toSet().intersect(validation.map { it.caseId }.toSet()).isEmpty())
        assertTrue(training.map { it.structuredInput }.toSet().intersect(validation.map { it.structuredInput }.toSet()).isEmpty())
        assertTrue(validation.all { it.caseId.startsWith("validation-v2-") })
    }

    @Test fun reportsImprovementOnlyWithSufficientIndependentSamples() {
        val result = ANS100ValidationRegressionTracker.assess(
            before = mapOf("POSITIVE" to ANS100ControlledBenchmarkRunner.FamilyResult(8, 4)),
            after = mapOf("POSITIVE" to ANS100ControlledBenchmarkRunner.FamilyResult(8, 7)),
        ).getValue(Family.POSITIVE)
        assertTrue(result.conclusive)
        assertTrue(result.improved)
        assertFalse(result.regressed)
        assertEquals(0.375, result.delta!!, 0.00001)
    }

    @Test fun detectsRegressionAndLeavesOtherFamiliesInconclusive() {
        val assessment = ANS100ValidationRegressionTracker.assess(
            before = mapOf("NEGATIVE" to ANS100ControlledBenchmarkRunner.FamilyResult(8, 7)),
            after = mapOf("NEGATIVE" to ANS100ControlledBenchmarkRunner.FamilyResult(8, 5)),
        )
        assertTrue(assessment.getValue(Family.NEGATIVE).regressed)
        assertFalse(assessment.getValue(Family.UNKNOWN).conclusive)
        assertNull(assessment.getValue(Family.UNKNOWN).delta)
    }

    @Test fun incompleteValidationCannotAdvanceCurriculum() {
        val partial = mapOf(
            "POSITIVE" to ANS100ControlledBenchmarkRunner.FamilyResult(8, 8),
            "NEGATIVE" to ANS100ControlledBenchmarkRunner.FamilyResult(7, 7),
            "UNKNOWN" to ANS100ControlledBenchmarkRunner.FamilyResult(8, 8),
            "CONFLICT" to ANS100ControlledBenchmarkRunner.FamilyResult(8, 8),
        )
        assertFalse(ANS100ValidationRegressionTracker.isComplete(8, partial))
    }

    @Test fun completeValidationRequiresEveryFamilyAndExactVerifiedCount() {
        val complete = Family.entries.associate { it.name to ANS100ControlledBenchmarkRunner.FamilyResult(8, 3) }
        assertTrue(ANS100ValidationRegressionTracker.isComplete(8, complete))
    }
}
