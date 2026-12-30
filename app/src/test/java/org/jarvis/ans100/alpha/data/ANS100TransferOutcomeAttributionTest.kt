package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100TransferOutcomeAttributionTest {
    private fun verifier(): ANS100TransferOutcomeAttribution.IndependentVerifier =
        object : ANS100TransferOutcomeAttribution.IndependentVerifier {
            override fun verify(
                outcome: ANS100TransferOutcomeAttribution.RawTaskOutcome,
            ): ANS100TransferOutcomeAttribution.VerifiedTaskOutcome? =
                ANS100TransferOutcomeAttribution.VerifiedTaskOutcome(
                    taskId = outcome.taskId,
                    evidenceRef = outcome.evidenceRef,
                    reward = outcome.reward,
                    verifierId = "test-independent-check-v1",
                )
        }

    @Test
    fun onlyExamplesBoundToSameTaskReceiveVerifiedOutcome() {
        val evaluator = ANS100TransferApplicabilityEvaluator()
        val attribution = ANS100TransferOutcomeAttribution(evaluator)
        assertTrue(attribution.bindResponse("task-1", listOf("rep-a", "rep-b")))

        val accepted = attribution.recordVerifiedOutcome(
            ANS100TransferOutcomeAttribution.RawTaskOutcome(
                taskId = "task-1",
                evidenceRef = "result:task-1:001",
                reward = 1.0,
            ),
            verifier(),
        )

        assertTrue(accepted)
        assertEquals(1, evaluator.outcomeCount("rep-a"))
        assertEquals(1, evaluator.outcomeCount("rep-b"))
        assertEquals(0, attribution.pendingTaskCount())
    }

    @Test
    fun outcomeForDifferentTaskCannotBeAttributed() {
        val evaluator = ANS100TransferApplicabilityEvaluator()
        val attribution = ANS100TransferOutcomeAttribution(evaluator)
        attribution.bindResponse("task-1", listOf("rep-a"))

        val accepted = attribution.recordVerifiedOutcome(
            ANS100TransferOutcomeAttribution.RawTaskOutcome(
                taskId = "task-2",
                evidenceRef = "result:task-2:001",
                reward = 1.0,
            ),
            verifier(),
        )

        assertFalse(accepted)
        assertEquals(0, evaluator.outcomeCount("rep-a"))
        assertEquals(1, attribution.pendingTaskCount())
    }

    @Test
    fun unverifiedResultCannotChangeApplicabilityHistory() {
        val evaluator = ANS100TransferApplicabilityEvaluator()
        val attribution = ANS100TransferOutcomeAttribution(evaluator)
        attribution.bindResponse("task-1", listOf("rep-a"))
        val rejectingVerifier = object : ANS100TransferOutcomeAttribution.IndependentVerifier {
            override fun verify(
                outcome: ANS100TransferOutcomeAttribution.RawTaskOutcome,
            ): ANS100TransferOutcomeAttribution.VerifiedTaskOutcome? = null
        }

        val accepted = attribution.recordVerifiedOutcome(
            ANS100TransferOutcomeAttribution.RawTaskOutcome(
                taskId = "task-1",
                evidenceRef = "result:task-1:002",
                reward = -1.0,
            ),
            rejectingVerifier,
        )

        assertFalse(accepted)
        assertEquals(0, evaluator.outcomeCount("rep-a"))
        assertEquals(1, attribution.pendingTaskCount())
    }

    @Test
    fun verifierCannotChangeTaskEvidenceOrReward() {
        val evaluator = ANS100TransferApplicabilityEvaluator()
        val attribution = ANS100TransferOutcomeAttribution(evaluator)
        attribution.bindResponse("task-1", listOf("rep-a"))
        val mismatchingVerifier = object : ANS100TransferOutcomeAttribution.IndependentVerifier {
            override fun verify(
                outcome: ANS100TransferOutcomeAttribution.RawTaskOutcome,
            ) = ANS100TransferOutcomeAttribution.VerifiedTaskOutcome(
                taskId = "other-task",
                evidenceRef = outcome.evidenceRef,
                reward = outcome.reward,
                verifierId = "test-independent-check-v1",
            )
        }

        val accepted = attribution.recordVerifiedOutcome(
            ANS100TransferOutcomeAttribution.RawTaskOutcome(
                taskId = "task-1",
                evidenceRef = "result:task-1:003",
                reward = 0.5,
            ),
            mismatchingVerifier,
        )

        assertFalse(accepted)
        assertEquals(0, evaluator.outcomeCount("rep-a"))
    }

    @Test
    fun duplicateTaskBindingAndInvalidTraceIdsAreRejected() {
        val attribution = ANS100TransferOutcomeAttribution(ANS100TransferApplicabilityEvaluator())
        assertFalse(attribution.bindResponse("task-1", emptyList()))
        assertFalse(attribution.bindResponse("task-1", listOf("bad id")))
        assertTrue(attribution.bindResponse("task-1", listOf("rep-a")))
        assertFalse(attribution.bindResponse("task-1", listOf("rep-b")))
    }

    @Test
    fun persistenceFailureKeepsBindingAvailableForSafeRetry() {
        var failWrites = true
        val evaluator = ANS100TransferApplicabilityEvaluator(
            onChanged = { if (failWrites) error("disk unavailable") },
        )
        val attribution = ANS100TransferOutcomeAttribution(evaluator)
        attribution.bindResponse("task-1", listOf("rep-a"))
        val raw = ANS100TransferOutcomeAttribution.RawTaskOutcome(
            taskId = "task-1",
            evidenceRef = "result:task-1:004",
            reward = 1.0,
        )

        runCatching { attribution.recordVerifiedOutcome(raw, verifier()) }
        assertEquals(0, evaluator.outcomeCount("rep-a"))
        assertEquals(1, attribution.pendingTaskCount())

        failWrites = false
        assertTrue(attribution.recordVerifiedOutcome(raw, verifier()))
        assertEquals(1, evaluator.outcomeCount("rep-a"))
    }
}
