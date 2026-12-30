package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100TransferApplicabilityEvaluatorTest {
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
        val accepted = ANS100TransferApplicabilityEvaluator.assess(
            item, 0.8, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "question",
        )
        assertTrue(accepted.applicable)
        assertFalse(ANS100TransferApplicabilityEvaluator.assess(
            item, 0.8, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "action_request",
        ).applicable)
        assertFalse(ANS100TransferApplicabilityEvaluator.assess(
            item, 0.8, ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE, "question",
        ).applicable)
    }

    @Test
    fun rejectsWeakLexicalMatchEvenWhenExampleIsTrusted() {
        val result = ANS100TransferApplicabilityEvaluator.assess(
            candidate(), 0.2, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "explanation",
        )
        assertFalse(result.applicable)
        assertEquals("low_relevance", result.reason)
    }

    @Test
    fun generatedOrImplicitOutcomesCannotTrainReliability() {
        val item = candidate()
        assertFalse(ANS100TransferApplicabilityEvaluator.recordVerifiedOutcome(
            item.representationId, -1.0,
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            "generated:1",
        ))
        assertEquals(0, ANS100TransferApplicabilityEvaluator.outcomeCount(item.representationId))
    }

    @Test
    fun repeatedVerifiedFailuresLowerApplicability() {
        val item = candidate()
        repeat(3) { index ->
            assertTrue(ANS100TransferApplicabilityEvaluator.recordVerifiedOutcome(
                item.representationId, -1.0,
                ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
                "tool-result:$index",
            ))
        }
        val result = ANS100TransferApplicabilityEvaluator.assess(
            item, 0.9, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, "question",
        )
        assertFalse(result.applicable)
        assertEquals(0.0, result.outcomeReliability!!, 1e-9)
        assertEquals("poor_verified_outcomes", result.reason)
    }

    @Test
    fun verifiedOutcomeEvidenceIsDeduplicated() {
        val item = candidate()
        assertTrue(ANS100TransferApplicabilityEvaluator.recordVerifiedOutcome(
            item.representationId, 1.0,
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
            "tool-result:unique",
        ))
        assertFalse(ANS100TransferApplicabilityEvaluator.recordVerifiedOutcome(
            item.representationId, -1.0,
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
            "tool-result:unique",
        ))
        assertEquals(1, ANS100TransferApplicabilityEvaluator.outcomeCount(item.representationId))
    }
}
