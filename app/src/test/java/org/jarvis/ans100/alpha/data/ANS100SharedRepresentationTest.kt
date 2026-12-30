package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100SharedRepresentationTest {
    private val trusted = ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION

    @Test
    fun languageAssociationAndDecisionDomainsUseTheSameVersionedFeatureSpace() {
        val text = "Neural memory connects concepts across tasks"
        val language = ANS100SharedRepresentationEncoder.encode(
            text, ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE, trusted, "correction:1",
        )
        val association = ANS100SharedRepresentationEncoder.encode(
            text, ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION, trusted, "correction:2",
        )
        val decision = ANS100SharedRepresentationEncoder.encode(
            text, ANS100AdaptiveLearningCycle.TaskDomain.DECISION, trusted, "correction:3",
        )

        assertEquals(ANS100SharedRepresentationEncoder.SPACE_ID, language.spaceId)
        assertEquals(ANS100SharedRepresentationEncoder.DIMENSIONS, language.values.size)
        assertEquals(language.values, association.values)
        assertEquals(language.values, decision.values)
        assertTrue(language.id != association.id)
        assertTrue(association.id != decision.id)
        assertTrue(language.values.all { it.isFinite() && it in -1.0..1.0 })
    }

    @Test
    fun compatibleTrustedRepresentationPassesExistingCrossTaskGate() {
        val representation = ANS100SharedRepresentationEncoder.encode(
            "User corrected the concept relation",
            ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
            trusted,
            "user-correction:turn-9",
        )

        val result = ANS100CrossTaskRepresentationBridge().propose(
            representation.toTransferRepresentation(),
            ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
            ANS100SharedRepresentationEncoder.SPACE_ID,
        )

        assertTrue(result.accepted)
        assertEquals(representation.values, result.candidate?.values)
        assertEquals(
            ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
            result.candidate?.sourceDomain,
        )
        assertEquals(
            ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
            result.candidate?.targetDomain,
        )
    }

    @Test
    fun generatedTextCannotBecomeTrustedCrossTaskTransfer() {
        val representation = ANS100SharedRepresentationEncoder.encode(
            "Generated response text",
            ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            "generated:turn-1",
        )

        val result = ANS100CrossTaskRepresentationBridge().propose(
            representation.toTransferRepresentation(),
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            ANS100SharedRepresentationEncoder.SPACE_ID,
        )

        assertFalse(result.accepted)
        assertEquals(
            ANS100CrossTaskRepresentationBridge.Rejection.UNTRUSTED_PROVENANCE,
            result.rejection,
        )
    }

    @Test
    fun normalizationMakesEquivalentUnicodeInputDeterministic() {
        val first = ANS100SharedRepresentationEncoder.encode(
            "CAFÉ memory", ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE, trusted, "ev-1",
        )
        val second = ANS100SharedRepresentationEncoder.encode(
            "cafe\u0301 MEMORY", ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE, trusted, "ev-1",
        )

        assertEquals(first.values, second.values)
        assertEquals(first.id, second.id)
    }

    @Test
    fun punctuationOnlyInputIsRejected() {
        try {
            ANS100SharedRepresentationEncoder.encode(
                "!?...", ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE, trusted, "ev-2",
            )
            throw AssertionError("punctuation-only text must not produce an empty representation")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
    }
}
