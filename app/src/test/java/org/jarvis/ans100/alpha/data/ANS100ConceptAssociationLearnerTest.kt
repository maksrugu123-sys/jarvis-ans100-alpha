package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100ConceptAssociationLearnerTest {
    @Test
    fun learnsPositiveAssociationsFromRepeatedCoOccurrence() {
        val learner = ANS100ConceptAssociationLearner()
        val trainedDocuments = learner.train(
            listOf(
                "кот рыба вода",
                "кот рыба",
                "кот дом",
                "пёс рыба",
                "пёс дом",
                "пёс дом",
            ),
        )

        val related = learner.relatedConcepts("КОТ")

        assertEquals(6, trainedDocuments)
        assertTrue(learner.isTrained)
        assertTrue(learner.conceptCount >= 4)
        assertEquals("рыба", related.first().relatedConcept)
        assertTrue(related.first().score > 0.0)
        assertEquals(2, related.first().support)
    }

    @Test
    fun associationLookupIsSymmetricAndUnknownConceptsReturnEmpty() {
        val learner = ANS100ConceptAssociationLearner()
        learner.train(
            listOf(
                "память данные",
                "память данные",
                "память процессор",
                "сеть данные",
                "сеть процессор",
            ),
        )

        val forward = learner.relatedConcepts("память")
            .first { it.relatedConcept == "данные" }
        val reverse = learner.relatedConcepts("данные")
            .first { it.relatedConcept == "память" }

        assertEquals(forward.support, reverse.support)
        assertEquals(forward.score, reverse.score, 0.000001)
        assertTrue(learner.relatedConcepts("неизвестное").isEmpty())
    }

    @Test
    fun rejectsEmptyAndOversizedTrainingRequests() {
        val learner = ANS100ConceptAssociationLearner()
        try {
            learner.train(emptyList())
            throw AssertionError("empty corpus must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
        try {
            learner.relatedConcepts("кот", 0)
            throw AssertionError("invalid result limit must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
