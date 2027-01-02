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
        val catFish = related.first { it.relatedConcept == "рыба" }

        assertEquals(6, trainedDocuments)
        assertTrue(learner.isTrained)
        assertTrue(learner.conceptCount >= 4)
        assertTrue(catFish.score > 0.0)
        assertEquals(2, catFish.support)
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

    @Test
    fun fullAssociationCorpusRejectsNewDocumentsWithoutThrowing() {
        val learner = ANS100ConceptAssociationLearner()
        learner.train(List(4_096) { index -> "concept$index shared" })
        val beforeDocuments = learner.documentCountForTest()
        val beforeAssociations = learner.associationCount

        val accepted = learner.addDocuments(listOf("newconcept correction"))

        assertEquals(0, accepted)
        assertEquals(beforeDocuments, learner.documentCountForTest())
        assertEquals(beforeAssociations, learner.associationCount)
    }

    @Test
    fun associationSnapshotRestoresLearnedLinksExactly() {
        val original = ANS100ConceptAssociationLearner()
        original.train(listOf(
            "кот рыба вода",
            "кот рыба",
            "кот дом",
            "пёс рыба",
            "пёс дом",
            "пёс дом",
        ))
        val restored = ANS100ConceptAssociationLearner()
        restored.restoreSnapshot(original.exportSnapshot())

        assertEquals(original.relatedConcepts("кот"), restored.relatedConcepts("кот"))
        assertEquals(original.conceptCount, restored.conceptCount)
        assertEquals(original.associationCount, restored.associationCount)
    }

}
