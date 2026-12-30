package org.jarvis.ans100.alpha.data

import org.junit.Assert.*
import org.junit.Test

class ANS100ControlledBenchmarkVerifierTest {
    private val item = ANS100ControlledBenchmarkVerifier.BenchmarkCase(
        "alpha-beta-positive",
        """Use only the supplied facts. Do not assume unstated relations.

Facts:
- alpha is connected to beta.

Question: What is the evidence status of 'connected' from alpha to beta? Answer exactly YES, NO, or UNKNOWN.""",
    )
    private fun verifier() = ANS100ControlledBenchmarkVerifier(listOf(item))

    @Test fun independentlyRewardsMatchingAnswer() {
        val verifier = verifier()
        val result = verifier.verify(ANS100TransferOutcomeAttribution.RawTaskOutcome(
            "task-benchmark-1", requireNotNull(verifier.evidenceRefFor(item.caseId)),
            1.0, " yes ",
        ))
        assertNotNull(result)
        assertEquals(1.0, requireNotNull(result).reward, 0.0)
        assertEquals("YES", verifier.expectedAnswerFor(item.caseId))
        assertEquals(ANS100ControlledBenchmarkVerifier.VERIFIER_ID, result?.verifierId)
    }

    @Test fun incorrectAnswerGetsVerifiedNegativeReward() {
        val verifier = verifier()
        val result = verifier.verify(ANS100TransferOutcomeAttribution.RawTaskOutcome(
            "task-benchmark-2", requireNotNull(verifier.evidenceRefFor(item.caseId)),
            -1.0, "NO",
        ))
        assertNotNull(result)
        assertEquals(-1.0, requireNotNull(result).reward, 0.0)
    }

    @Test fun rejectsRewardSpoofingUnknownCasesAndTamperedReferences() {
        val verifier = verifier()
        val goodRef = requireNotNull(verifier.evidenceRefFor(item.caseId))
        assertNull(verifier.verify(ANS100TransferOutcomeAttribution.RawTaskOutcome(
            "task-benchmark-3", goodRef, 1.0, "NO",
        )))
        assertNull(verifier.verify(ANS100TransferOutcomeAttribution.RawTaskOutcome(
            "task-benchmark-4", "benchmark:unknown:deadbeef", 1.0, "YES",
        )))
        assertNull(verifier.verify(ANS100TransferOutcomeAttribution.RawTaskOutcome(
            "task-benchmark-5", goodRef + "tampered", 1.0, "YES",
        )))
    }

    @Test fun verifiedBenchmarkOutcomeUpdatesOnlySameTaskBoundTrace() {
        val verifier = verifier()
        val evaluator = ANS100TransferApplicabilityEvaluator()
        val attribution = ANS100TransferOutcomeAttribution(evaluator)
        assertTrue(attribution.bindResponse("task-benchmark-6", listOf("rep-benchmark")))
        val accepted = attribution.recordVerifiedOutcome(
            ANS100TransferOutcomeAttribution.RawTaskOutcome(
                "task-benchmark-6", requireNotNull(verifier.evidenceRefFor(item.caseId)),
                1.0, "YES",
            ), verifier,
        )
        assertTrue(accepted)
        assertEquals(1, evaluator.outcomeCount("rep-benchmark"))
    }
}
