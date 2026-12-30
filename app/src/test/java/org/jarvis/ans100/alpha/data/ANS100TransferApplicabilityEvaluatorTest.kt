package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100TransferApplicabilityEvaluatorTest {
    private val evaluator = ANS100TransferApplicabilityEvaluator()
    private val trusted = ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION

    private fun candidate() : ANS100CrossTaskRepresentationBridge.TransferCandidate {
        val representation = ANS100SharedRepresentationEncoder.encode(
            "neural memory supports learning across related tasks",
            ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
            trusted,
            "evidence:applicability",
        )
        return requireNotNull(ANS100CrossTaskRepresentationBridge().propose(
            representation.toTransferRepresentation(),
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            ANS100SharedRepresentationEncoder.SPACE_ID,
        ).candidate)
    }

    @Test
    fun acceptsRelevantExampleOnlyForSupportedQuestionLikeTasks() {
        val item = candidate()
        val accepted = evaluator.assess(
            item, 0.8, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "question",
        )
        assertTrue(accepted.applicable)
        assertFalse(evaluator.assess(
            item, 0.8, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "action_request",
        ).applicable)
        assertFalse(evaluator.assess(
            item, 0.8, ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE, "question",
        ).applicable)
    }

    @Test
    fun rejectsWeakLexicalMatchEvenWhenExampleIsTrusted() {
        val result = evaluator.assess(
            candidate(), 0.2, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "explanation",
        )
        assertFalse(result.applicable)
        assertEquals("low_relevance", result.reason)
    }

    @Test
    fun generatedOrImplicitOutcomesCannotTrainReliability() {
        val item = candidate()
        assertFalse(evaluator.recordVerifiedOutcome(
            item.representationId, -1.0,
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            "generated:1",
        ))
        assertEquals(0, evaluator.outcomeCount(item.representationId))
    }

    @Test
    fun repeatedVerifiedSuccessesPreserveApplicability() {
        val item = candidate()
        repeat(3) { index ->
            assertTrue(evaluator.recordVerifiedOutcome(
                item.representationId, 1.0,
                ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
                "verified-success:$index",
            ))
        }

        val result = evaluator.assess(
            item, 0.9, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "question",
        )
        assertTrue(result.applicable)
        assertEquals(1.0, result.outcomeReliability!!, 1e-9)
        assertEquals("relevant_and_supported", result.reason)
    }

    @Test
    fun repeatedVerifiedFailuresLowerApplicability() {
        val item = candidate()
        repeat(3) { index ->
            assertTrue(evaluator.recordVerifiedOutcome(
                item.representationId, -1.0,
                ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
                "tool-result:$index",
            ))
        }
        val result = evaluator.assess(
            item, 0.9, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "question",
        )
        assertFalse(result.applicable)
        assertEquals(0.0, result.outcomeReliability!!, 1e-9)
        assertEquals("poor_verified_outcomes", result.reason)
    }

    @Test
    fun verifiedOutcomeEvidenceIsDeduplicated() {
        val item = candidate()
        assertTrue(evaluator.recordVerifiedOutcome(
            item.representationId, 1.0,
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
            "tool-result:unique",
        ))
        assertFalse(evaluator.recordVerifiedOutcome(
            item.representationId, -1.0,
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
            "tool-result:unique",
        ))
        assertEquals(1, evaluator.outcomeCount(item.representationId))
    }

    @Test
    fun verifiedOutcomesSurviveEvaluatorRecreation() {
        val item = candidate()
        repeat(3) { index ->
            assertTrue(evaluator.recordVerifiedOutcome(
                item.representationId, -1.0,
                ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
                "persisted-result:$index",
            ))
        }
        val restored = ANS100TransferApplicabilityEvaluator(
            initialOutcomes = evaluator.snapshot(),
        )
        assertEquals(3, restored.outcomeCount(item.representationId))
        val assessment = restored.assess(
            item, 0.9, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "question",
        )
        assertFalse(assessment.applicable)
        assertEquals(0.0, assessment.outcomeReliability!!, 1e-9)
    }

    @Test
    fun failedPersistenceCallbackRollsBackOutcome() {
        val item = candidate()
        val failing = ANS100TransferApplicabilityEvaluator(
            onChanged = { error("disk unavailable") },
        )
        try {
            failing.recordVerifiedOutcome(
                item.representationId, 1.0,
                ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
                "persist-failure:1",
            )
            throw AssertionError("Expected persistence failure")
        } catch (_: IllegalStateException) {
            assertEquals(0, failing.outcomeCount(item.representationId))
        }
    }

    @Test
    fun invalidRestoredRecordsAreIgnored() {
        val restored = ANS100TransferApplicabilityEvaluator(
            initialOutcomes = listOf(
                ANS100TransferOutcomeRecord("bad id", 1.0, "evidence:1"),
                ANS100TransferOutcomeRecord("good-id", Double.NaN, "evidence:2"),
                ANS100TransferOutcomeRecord("good-id", 1.0, "evidence:3"),
            ),
        )
        assertEquals(1, restored.outcomeCount("good-id"))
        assertEquals(0, restored.outcomeCount("bad id"))
    }

    @Test
    fun multiExampleOutcomeIsDeduplicatedAndRecordedForEveryBoundExample() {
        val first = candidate().representationId
        val secondRepresentation = ANS100SharedRepresentationEncoder.encode(
            "verified example for a second related task",
            ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
            trusted,
            "evidence:second",
        )
        val second = requireNotNull(ANS100CrossTaskRepresentationBridge().propose(
            secondRepresentation.toTransferRepresentation(),
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            ANS100SharedRepresentationEncoder.SPACE_ID,
        ).candidate).representationId

        assertEquals(2, evaluator.recordVerifiedOutcomes(
            listOf(first, second, first), 1.0,
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
            "task-result:shared",
        ))
        assertEquals(1, evaluator.outcomeCount(first))
        assertEquals(1, evaluator.outcomeCount(second))
        assertEquals(0, evaluator.recordVerifiedOutcomes(
            listOf(first, second), -1.0,
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
            "task-result:shared",
        ))
        assertEquals(1, evaluator.outcomeCount(first))
        assertEquals(1, evaluator.outcomeCount(second))
    }

    @Test
    fun multiExamplePersistenceFailureRollsBackEveryCandidate() {
        val first = candidate().representationId
        val second = "second-representation"
        val failing = ANS100TransferApplicabilityEvaluator(
            onChanged = { error("disk unavailable") },
        )
        try {
            failing.recordVerifiedOutcomes(
                listOf(first, second), 1.0,
                ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
                "task-result:rollback",
            )
            throw AssertionError("Expected persistence failure")
        } catch (_: IllegalStateException) {
            assertEquals(0, failing.outcomeCount(first))
            assertEquals(0, failing.outcomeCount(second))
        }
    }

}
