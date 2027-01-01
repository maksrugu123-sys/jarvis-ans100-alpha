package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100MemoryEvidenceSelectorTest {
    private fun record(id: String) = TypedEvidenceRecord(
        recordId = "memory:$id",
        turnId = "memory-selector-test",
        feature = EvidenceFeature.APPROVED_MEMORY_REFERENCE,
        source = EvidenceSourceKind.APPROVED_MEMORY,
        status = EvidenceStatus.USER_APPROVED_REFERENCE,
        value = EvidenceValue.Reference(id),
        activation = 1.0,
        provenanceRef = "approved-memory:$id",
    )

    @Test
    fun selectsSeveralMemoriesOnlyWhenTheStrongestSignalIsUnique() {
        val strongest = record("strongest")
        val secondary = record("secondary")
        val result = ANS100MemoryEvidenceSelector().select(
            listOf(
                ANS100MemoryEvidenceSelector.Signal(strongest, setOf(1, 2, 3)),
                ANS100MemoryEvidenceSelector.Signal(secondary, setOf(4, 5)),
            ),
        )

        assertEquals(listOf(strongest, secondary), result.selected)
        assertEquals(listOf(3, 2), result.ranked.map { it.propagationScore })
        assertFalse(result.tiedAtTop)
    }

    @Test
    fun selectsNothingWhenTopPropagationScoresAreTied() {
        val first = record("first")
        val second = record("second")
        val result = ANS100MemoryEvidenceSelector().select(
            listOf(
                ANS100MemoryEvidenceSelector.Signal(first, setOf(1, 2)),
                ANS100MemoryEvidenceSelector.Signal(second, setOf(3, 4)),
            ),
        )

        assertTrue(result.selected.isEmpty())
        assertTrue(result.tiedAtTop)
    }

    @Test
    fun ignoresMemoriesWithoutObservedPropagation() {
        val unpropagated = record("unpropagated")
        val result = ANS100MemoryEvidenceSelector().select(
            listOf(ANS100MemoryEvidenceSelector.Signal(unpropagated, emptySet())),
        )

        assertTrue(result.ranked.isEmpty())
        assertTrue(result.selected.isEmpty())
        assertFalse(result.tiedAtTop)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonApprovedEvidence() {
        val invalid = record("invalid").copy(status = EvidenceStatus.HEURISTIC)
        ANS100MemoryEvidenceSelector().select(
            listOf(ANS100MemoryEvidenceSelector.Signal(invalid, setOf(1))),
        )
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsInactiveMemoryInputEvenWhenTargetsArePresent() {
        val inactive = record("inactive").copy(activation = 0.0)
        ANS100MemoryEvidenceSelector().select(
            listOf(ANS100MemoryEvidenceSelector.Signal(inactive, setOf(1))),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateReferencesWithDifferentRecordIds() {
        val first = record("same")
        val duplicate = first.copy(recordId = "memory:duplicate")
        ANS100MemoryEvidenceSelector().select(
            listOf(
                ANS100MemoryEvidenceSelector.Signal(first, setOf(1, 2)),
                ANS100MemoryEvidenceSelector.Signal(duplicate, setOf(3)),
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfRangePropagatedNeuronIds() {
        val memory = record("out-of-range")
        ANS100MemoryEvidenceSelector().select(
            listOf(
                ANS100MemoryEvidenceSelector.Signal(
                    memory,
                    setOf(AndroidHybridTopologyV2.NEURON_COUNT),
                ),
            ),
        )
    }

}
