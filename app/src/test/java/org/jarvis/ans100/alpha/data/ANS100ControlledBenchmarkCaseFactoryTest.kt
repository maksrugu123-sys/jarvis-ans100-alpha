package org.jarvis.ans100.alpha.data

import org.junit.Assert.*
import org.junit.Test

class ANS100ControlledBenchmarkCaseFactoryTest {
    @Test fun generationIsDeterministicForSameVersionSeedAndSize() {
        val first = ANS100ControlledBenchmarkCaseFactory.createTrainingCases(seed = 41, casesPerFamily = 5)
        val second = ANS100ControlledBenchmarkCaseFactory.createTrainingCases(seed = 41, casesPerFamily = 5)
        assertEquals(first, second)
    }

    @Test fun expandsFiveFamiliesWithoutDuplicateIdsOrInputs() {
        val cases = ANS100ControlledBenchmarkCaseFactory.createTrainingCases(seed = 9, casesPerFamily = 8)
        assertEquals(40, cases.size)
        assertEquals(40, cases.map { it.caseId }.distinct().size)
        assertEquals(40, cases.map { it.structuredInput }.distinct().size)
        assertTrue(cases.any { "- node9_0 is connected to node9_1." in it.structuredInput })
        assertTrue(cases.any { "- node9_0 is explicitly not connected to node9_1." in it.structuredInput })
    }

    @Test fun generatedCasesAreAcceptedByIndependentOracle() {
        val cases = ANS100ControlledBenchmarkCaseFactory.createTrainingCases(seed = 12, casesPerFamily = 4)
        val verifier = ANS100ControlledBenchmarkVerifier(cases)
        cases.forEach { item ->
            assertNotNull(verifier.evidenceRefFor(item.caseId))
            val expected = when {
                "- No evidence." in item.structuredInput -> "UNKNOWN"
                " is connected to " in item.structuredInput &&
                    " is explicitly not connected to " in item.structuredInput -> "CONFLICT"
                " is explicitly not connected to " in item.structuredInput -> "NO"
                "Directed link:" in item.structuredInput -> {
                    val index = Regex("""s12-(\\d+)$""").find(item.caseId)?.groupValues?.get(1)?.toInt() ?: 0
                    if (index % 3 == 2) "NO" else "YES"
                }
                else -> "YES"
            }
            assertEquals(expected, verifier.expectedAnswerFor(item.caseId))
        }
    }

    @Test fun pathFamilyIncludesDirectTwoHopAndDisconnectedGraphs() {
        val cases = ANS100ControlledBenchmarkCaseFactory.createTrainingCases(
            seed = 12,
            casesPerFamily = 3,
            families = setOf(ANS100ControlledBenchmarkCaseFactory.Family.PATH),
        )
        val verifier = ANS100ControlledBenchmarkVerifier(cases)
        assertEquals(listOf("YES", "YES", "NO"), cases.map { verifier.expectedAnswerFor(it.caseId) })
        assertTrue(cases.all {
            ANS100ControlledBenchmarkCaseFactory.familyFor(it.caseId) ==
                ANS100ControlledBenchmarkCaseFactory.Family.PATH
        })
    }

    @Test fun trainingCatalogueCannotOverlapFixedHeldOutEvaluationIdsOrInputs() {
        val training = ANS100ControlledBenchmarkCaseFactory.createTrainingCases(seed = 37)
        val evaluation = ANS100ControlledBenchmarkRunner.defaultCases()
        assertTrue(training.map { it.caseId }.toSet().intersect(evaluation.map { it.caseId }.toSet()).isEmpty())
        assertTrue(training.map { it.structuredInput }.toSet().intersect(evaluation.map { it.structuredInput }.toSet()).isEmpty())
        assertTrue(training.size + evaluation.size <= ANS100ControlledBenchmarkVerifier.MAX_CASES)
        ANS100ControlledBenchmarkVerifier(training + evaluation)
    }

    @Test fun canGenerateOnlyTheSelectedWeakFamily() {
        val cases = ANS100ControlledBenchmarkCaseFactory.createTrainingCases(
            seed = 21,
            casesPerFamily = 3,
            families = setOf(ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE),
        )
        assertEquals(3, cases.size)
        assertTrue(cases.all { ANS100ControlledBenchmarkCaseFactory.familyFor(it.caseId) ==
            ANS100ControlledBenchmarkCaseFactory.Family.NEGATIVE })
    }

    @Test fun rejectsInvalidSeedAndUnboundedFamilySize() {
        assertThrows(IllegalArgumentException::class.java) {
            ANS100ControlledBenchmarkCaseFactory.createTrainingCases(seed = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ANS100ControlledBenchmarkCaseFactory.createTrainingCases(casesPerFamily = 17)
        }
    }
}
