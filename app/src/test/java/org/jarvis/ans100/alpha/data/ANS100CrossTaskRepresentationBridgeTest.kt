package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100CrossTaskRepresentationBridgeTest {
    private fun representation(
        source: ANS100AdaptiveLearningCycle.EvidenceSource =
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
        quality: Double = 0.9,
    ) = ANS100CrossTaskRepresentationBridge.Representation(
        id = "repr-1",
        sourceDomain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
        spaceId = "ans-shared-v1",
        values = listOf(0.1, -0.25, 0.8),
        content = "verified representation text",
        quality = quality,
        source = source,
        evidenceRef = "verified:task-17",
    )

    @Test
    fun verifiedRepresentationCanBeOfferedToCompatibleDifferentDomain() {
        val bridge = ANS100CrossTaskRepresentationBridge()

        val result = bridge.propose(
            representation(),
            ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
            targetSpaceId = "ans-shared-v1",
        )

        assertTrue(result.accepted)
        assertEquals(
            ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
            result.candidate?.targetDomain,
        )
        assertEquals(listOf(0.1, -0.25, 0.8), result.candidate?.values)
    }

    @Test
    fun generatedOrImplicitRepresentationsAreRejected() {
        val bridge = ANS100CrossTaskRepresentationBridge()
        for (source in listOf(
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            ANS100AdaptiveLearningCycle.EvidenceSource.IMPLICIT_BEHAVIOR,
            ANS100AdaptiveLearningCycle.EvidenceSource.CONTROLLED_BENCHMARK,
        )) {
            val result = bridge.propose(
                representation(source = source),
                ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
                "ans-shared-v1",
            )
            assertFalse(result.accepted)
            assertEquals(
                ANS100CrossTaskRepresentationBridge.Rejection.UNTRUSTED_PROVENANCE,
                result.rejection,
            )
        }
    }

    @Test
    fun incompatibleSpaceAndLowQualityAreRejected() {
        val bridge = ANS100CrossTaskRepresentationBridge()
        assertEquals(
            ANS100CrossTaskRepresentationBridge.Rejection.INCOMPATIBLE_REPRESENTATION_SPACE,
            bridge.propose(
                representation(),
                ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
                "another-space",
            ).rejection,
        )
        assertEquals(
            ANS100CrossTaskRepresentationBridge.Rejection.INSUFFICIENT_QUALITY,
            bridge.propose(
                representation(quality = 0.5),
                ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
                "ans-shared-v1",
            ).rejection,
        )
    }

    @Test
    fun sameDomainAndDuplicateTransfersAreRejected() {
        val bridge = ANS100CrossTaskRepresentationBridge()
        assertEquals(
            ANS100CrossTaskRepresentationBridge.Rejection.SAME_DOMAIN,
            bridge.propose(
                representation(),
                ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
                "ans-shared-v1",
            ).rejection,
        )

        assertTrue(
            bridge.propose(
                representation(),
                ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
                "ans-shared-v1",
            ).accepted,
        )
        assertEquals(
            ANS100CrossTaskRepresentationBridge.Rejection.DUPLICATE_TRANSFER,
            bridge.propose(
                representation(),
                ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
                "ans-shared-v1",
            ).rejection,
        )
    }

    @Test
    fun invalidVectorValuesAreRejected() {
        val bridge = ANS100CrossTaskRepresentationBridge()
        val invalid = representation().copy(values = listOf(Double.NaN))
        try {
            bridge.propose(
                invalid,
                ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
                "ans-shared-v1",
            )
            throw AssertionError("non-finite representation should be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
    }
}
