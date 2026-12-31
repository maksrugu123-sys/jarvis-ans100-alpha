package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100TransferredRepresentationIndexTest {
    private val trusted = ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION

    private fun approvedCandidate(
        target: ANS100AdaptiveLearningCycle.TaskDomain = ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        text: String = "memory connects concepts across tasks",
        evidenceRef: String = "verified:user-correction-1",
    ): ANS100CrossTaskRepresentationBridge.TransferCandidate {
        val representation = ANS100SharedRepresentationEncoder.encode(
            text,
            ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
            trusted,
            evidenceRef,
        )
        val result = ANS100CrossTaskRepresentationBridge().propose(
            representation.toTransferRepresentation(),
            target,
            ANS100SharedRepresentationEncoder.SPACE_ID,
        )
        check(result.accepted)
        return requireNotNull(result.candidate)
    }

    @Test
    fun targetIndexActuallyStoresAndRetrievesApprovedVector() {
        val index = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        val candidate = approvedCandidate()
        assertTrue(index.accept(candidate))
        assertEquals(1, index.size())

        val query = ANS100SharedRepresentationEncoder.encode(
            "memory connects concepts across tasks",
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            "query:turn-1",
        )
        val matches = index.findNearest(query.values)

        assertEquals(1, matches.size)
        assertEquals(candidate.representationId, matches.single().candidate.representationId)
        assertEquals(1.0, matches.single().cosineSimilarity, 1e-9)
        assertEquals("verified:user-correction-1", matches.single().candidate.evidenceRef)
    }

    @Test
    fun duplicateTransferIsNotStoredTwice() {
        val index = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        val candidate = approvedCandidate()
        assertTrue(index.accept(candidate))
        assertFalse(index.accept(candidate))
        assertEquals(1, index.size())
    }

    @Test
    fun targetDomainAndSpaceAreEnforced() {
        val index = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        val wrongTarget = approvedCandidate(
            target = ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
        )
        try {
            index.accept(wrongTarget)
            throw AssertionError("wrong target domain must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }

        val wrongSpace = approvedCandidate().copy(spaceId = "other-space")
        try {
            index.accept(wrongSpace)
            throw AssertionError("wrong representation space must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
        assertEquals(0, index.size())
    }

    @Test
    fun queryReturnsBestMatchFirstAndHonorsThreshold() {
        val index = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        val related = approvedCandidate(text = "memory connects concepts across tasks", evidenceRef = "evidence:related")
        val unrelated = approvedCandidate(text = "ocean temperature weather forecast", evidenceRef = "evidence:other")
        assertTrue(index.accept(unrelated))
        assertTrue(index.accept(related))

        val query = ANS100SharedRepresentationEncoder.encode(
            "memory connects concepts across tasks",
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            "query:turn-2",
        )
        val matches = index.findNearest(query.values, minimumSimilarity = 0.1)

        assertEquals("evidence:related", matches.first().candidate.evidenceRef)
        assertTrue(matches.first().cosineSimilarity >= matches.last().cosineSimilarity)
        assertEquals("evidence:related", index.findNearest(query.values, minimumSimilarity = 0.99).first().candidate.evidenceRef)
    }


    @Test
    fun targetIndexRejectsForgedUntrustedAndSameDomainCandidates() {
        val index = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        val trusted = approvedCandidate()
        val untrusted = trusted.copy(
            source = ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
        )
        try {
            index.accept(untrusted)
            throw AssertionError("generated provenance must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }

        val sameDomain = trusted.copy(
            sourceDomain = ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        try {
            index.accept(sameDomain)
            throw AssertionError("same-domain candidate must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
        assertEquals(0, index.size())
    }

    @Test
    fun indexEvictsOldestEntryAtCapacity() {
        val index = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            maxEntries = 1,
        )
        val first = approvedCandidate(text = "first representation", evidenceRef = "evidence:first")
        val second = approvedCandidate(text = "second representation", evidenceRef = "evidence:second")
        assertTrue(index.accept(first))
        assertTrue(index.accept(second))
        assertEquals(1, index.size())
        assertFalse(index.findNearest(first.values).any {
            it.candidate.representationId == first.representationId
        })
    }
    @Test
    fun snapshotCanRestoreIndexAndSuppressDuplicatesAfterRecreation() {
        val candidate = approvedCandidate()
        val first = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        assertTrue(first.accept(candidate))

        val restored = ANS100TransferredRepresentationIndex(
            targetDomain = ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            initialCandidates = first.snapshot(),
        )
        assertEquals(1, restored.size())
        assertFalse(restored.accept(candidate))
        assertEquals(candidate.representationId, restored.snapshot().single().representationId)
    }

    @Test
    fun failedPersistenceCallbackRollsBackNewCandidate() {
        val index = ANS100TransferredRepresentationIndex(
            targetDomain = ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            onChanged = { throw IllegalStateException("disk full") },
        )
        try {
            index.accept(approvedCandidate())
            throw AssertionError("persistence failure must be propagated")
        } catch (_: IllegalStateException) {
            // Expected: in-memory state must remain unchanged.
        }
        assertEquals(0, index.size())
    }

    @Test
    fun restoredSnapshotRejectsForgedUntrustedProvenance() {
        val invalid = approvedCandidate().copy(
            source = ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            representationId = "invalid-source",
        )
        try {
            ANS100TransferredRepresentationIndex(
                targetDomain = ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
                initialCandidates = listOf(invalid),
            )
            throw AssertionError("restored generated examples must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: persisted data is treated as untrusted input.
        }
    }

}
