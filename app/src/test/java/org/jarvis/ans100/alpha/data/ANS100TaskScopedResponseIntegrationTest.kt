package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100TaskScopedResponseIntegrationTest {
    private class Storage : ConversationStorage {
        var value: String? = null
        override fun read(): String? = value
        override fun write(value: String): Boolean {
            this.value = value
            return true
        }
    }

    private class TracedEngine(
        private val traceIds: List<String>,
    ) : LocalResponseEngine {
        override val backendLabel: String = "test-traced-engine"
        override fun respond(prompt: String, recentHistory: List<LocalConversationMessage>): String =
            "answer for $prompt"
        override fun lastUsedTransferRepresentationIds(): List<String> = traceIds
    }

    private fun verifier() = object : ANS100TransferOutcomeAttribution.IndependentVerifier {
        override fun verify(
            outcome: ANS100TransferOutcomeAttribution.RawTaskOutcome,
        ): ANS100TransferOutcomeAttribution.VerifiedTaskOutcome =
            ANS100TransferOutcomeAttribution.VerifiedTaskOutcome(
                taskId = outcome.taskId,
                evidenceRef = outcome.evidenceRef,
                reward = outcome.reward,
                verifierId = "controlled-test-verifier-v1",
            )
    }

    @Test
    fun taskScopedResponseBindsOnlyExactTraceIdsAndAcceptsSameTaskVerifiedOutcome() {
        val evaluator = ANS100TransferApplicabilityEvaluator()
        val attribution = ANS100TransferOutcomeAttribution(evaluator)
        val coordinator = LocalConversationCoordinator(
            repository = LocalConversationRepository(Storage()),
            responseEngine = TracedEngine(listOf("rep-used-a", "rep-used-b")),
            transferOutcomeAttribution = attribution,
        )

        val response = coordinator.sendForTask("task-42", "Explain the result")

        assertEquals("task-42", response.taskId)
        assertEquals(listOf("rep-used-a", "rep-used-b"), response.usedTransferRepresentationIds)
        assertTrue(response.attributionBound)
        assertEquals(1, attribution.pendingTaskCount())

        val accepted = coordinator.recordVerifiedTaskOutcome(
            ANS100TransferOutcomeAttribution.RawTaskOutcome(
                taskId = "task-42",
                evidenceRef = "independent-result:task-42",
                reward = 1.0,
            ),
            verifier(),
        )

        assertTrue(accepted)
        assertEquals(1, evaluator.outcomeCount("rep-used-a"))
        assertEquals(1, evaluator.outcomeCount("rep-used-b"))
        assertEquals(0, attribution.pendingTaskCount())
    }

    @Test
    fun mismatchedTaskCannotReceiveOutcomeForCapturedResponse() {
        val evaluator = ANS100TransferApplicabilityEvaluator()
        val attribution = ANS100TransferOutcomeAttribution(evaluator)
        val coordinator = LocalConversationCoordinator(
            repository = LocalConversationRepository(Storage()),
            responseEngine = TracedEngine(listOf("rep-used")),
            transferOutcomeAttribution = attribution,
        )
        coordinator.sendForTask("task-original", "Question")

        val accepted = coordinator.recordVerifiedTaskOutcome(
            ANS100TransferOutcomeAttribution.RawTaskOutcome(
                taskId = "different-task",
                evidenceRef = "independent-result:different-task",
                reward = -1.0,
            ),
            verifier(),
        )

        assertFalse(accepted)
        assertEquals(0, evaluator.outcomeCount("rep-used"))
        assertEquals(1, attribution.pendingTaskCount())
    }

    @Test
    fun commandTurnCannotReusePreviousResponseTrace() {
        val attribution = ANS100TransferOutcomeAttribution(ANS100TransferApplicabilityEvaluator())
        val coordinator = LocalConversationCoordinator(
            repository = LocalConversationRepository(Storage()),
            responseEngine = TracedEngine(listOf("stale-representation")),
            transferOutcomeAttribution = attribution,
        )

        val response = coordinator.sendForTask("task-command", "/help")

        assertTrue(response.usedTransferRepresentationIds.isEmpty())
        assertFalse(response.attributionBound)
        assertEquals(0, attribution.pendingTaskCount())
    }

    @Test
    fun responseWithoutTransferredExamplesDoesNotCreatePendingAttribution() {
        val attribution = ANS100TransferOutcomeAttribution(ANS100TransferApplicabilityEvaluator())
        val coordinator = LocalConversationCoordinator(
            repository = LocalConversationRepository(Storage()),
            responseEngine = TracedEngine(emptyList()),
            transferOutcomeAttribution = attribution,
        )

        val response = coordinator.sendForTask("task-no-examples", "Question")

        assertFalse(response.attributionBound)
        assertTrue(response.usedTransferRepresentationIds.isEmpty())
        assertEquals(0, attribution.pendingTaskCount())
    }
}
