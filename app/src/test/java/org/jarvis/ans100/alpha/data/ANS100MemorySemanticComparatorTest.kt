package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100MemorySemanticComparatorTest {
    private val comparator = ANS100MemorySemanticComparator()

    private fun memory(
        subject: String = "Москва",
        predicate: String = "столица",
        objectValue: String = "Россия",
        polarity: ANS100MemorySemanticComparator.Polarity = ANS100MemorySemanticComparator.Polarity.AFFIRMED,
    ) = ANS100MemorySemanticComparator.Claim(
        subject, predicate, objectValue,
        ANS100MemorySemanticComparator.Source.APPROVED_MEMORY,
        "memory:1",
        polarity,
    )

    private fun request(
        subject: String = "москва",
        predicate: String = "СТОЛИЦА",
        objectValue: String = "Германия",
        polarity: ANS100MemorySemanticComparator.Polarity = ANS100MemorySemanticComparator.Polarity.AFFIRMED,
    ) = ANS100MemorySemanticComparator.Claim(
        subject, predicate, objectValue,
        ANS100MemorySemanticComparator.Source.CURRENT_USER_REQUEST,
        "turn:2",
        polarity,
    )

    @Test fun differentValuesConflictOnlyForExplicitlyExclusivePredicates() {
        assertFalse(comparator.compare(listOf(memory()), listOf(request())).hasConflict)
        val result = comparator.compare(listOf(memory()), listOf(request()), setOf("столица"))
        assertTrue(result.hasConflict)
        assertEquals(ANS100MemorySemanticComparator.ConflictKind.EXCLUSIVE_VALUE_MISMATCH, result.conflicts.single().kind)
    }

    @Test fun oppositePolarityForSameClaimIsAlwaysAConflict() {
        val result = comparator.compare(
            listOf(memory(objectValue = "включён")),
            listOf(request(objectValue = "включён", polarity = ANS100MemorySemanticComparator.Polarity.DENIED)),
        )
        assertEquals(ANS100MemorySemanticComparator.ConflictKind.OPPOSITE_POLARITY, result.conflicts.single().kind)
    }

    @Test fun unrelatedSubjectsAndPredicatesDoNotConflict() {
        val result = comparator.compare(
            listOf(memory()),
            listOf(request(subject = "Берлин", predicate = "столица")),
            setOf("столица"),
        )
        assertTrue(result.conflicts.isEmpty())
    }

    @Test fun nonUserRequestClaimsAreExcluded() {
        val untrusted = request().copy(source = ANS100MemorySemanticComparator.Source.VERIFIED_TOOL)
        val result = comparator.compare(listOf(memory()), listOf(untrusted), setOf("столица"))
        assertFalse(result.hasConflict)
        assertEquals(1, result.skippedUntrustedClaims)
        assertEquals(0, result.comparedRequestClaims)
    }

    @Test fun generatedResponseClaimsAreComparedAgainstApprovedMemory() {
        val generated = request().copy(
            source = ANS100MemorySemanticComparator.Source.GENERATED_RESPONSE,
        )
        val result = comparator.compare(listOf(memory()), listOf(generated), setOf("столица"))
        assertTrue(result.hasConflict)
        assertEquals(1, result.comparedRequestClaims)
    }

    @Test fun verifiedToolEvidenceCanBeComparedAsMemoryEvidence() {
        val toolClaim = memory().copy(source = ANS100MemorySemanticComparator.Source.VERIFIED_TOOL)
        assertTrue(comparator.compare(listOf(toolClaim), listOf(request()), setOf("столица")).hasConflict)
    }

    @Test(expected = IllegalArgumentException::class)
    fun claimCountIsBounded() {
        comparator.compare(
            List(ANS100MemorySemanticComparator.MAX_CLAIMS_PER_SIDE + 1) { memory() },
            emptyList(),
        )
    }

    @Test fun normalizationHandlesRussianYoAndWhitespace() {
        val result = comparator.compare(
            listOf(memory(subject = "Еж   живёт")),
            listOf(request(subject = "ёж живёт", objectValue = "Россия")),
        )
        assertTrue(result.conflicts.isEmpty())
    }
}
