package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100NeuralAssociationLearnerAdapterTest {
    private fun experience(
        source: ANS100AdaptiveLearningCycle.EvidenceSource =
            ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION,
        reward: Double = 1.0,
    ) = ANS100AdaptiveLearningCycle.Experience(
        id = "assoc-test-1",
        domain = ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
        input = "hybrid-turn-1",
        expectedOutcome = "neural-association:" + "a".repeat(32),
        observedOutcome = "na-feedback-1",
        reward = reward,
        source = source,
    )

    @Test
    fun explicitFeedbackReachesPersistentAssociationUpdateBoundary() {
        var received: List<Any>? = null
        val adapter = ANS100NeuralAssociationLearnerAdapter { turn, candidate, feedback, reward, source ->
            received = listOf(turn, candidate, feedback, reward, source)
            4
        }

        val result = adapter.learn(experience())

        assertTrue(result.applied)
        assertTrue(result.detail.contains("4"))
        assertEquals(
            listOf(
                "hybrid-turn-1",
                "neural-association:" + "a".repeat(32),
                "na-feedback-1",
                1.0,
                ANS100CandidateFeedbackLearner.FeedbackSource.EXPLICIT_USER,
            ),
            received,
        )
    }

    @Test
    fun negativeExplicitFeedbackPreservesNegativeReward() {
        var rewardSeen = 0.0
        val adapter = ANS100NeuralAssociationLearnerAdapter { _, _, _, reward, _ ->
            rewardSeen = reward
            2
        }

        assertTrue(adapter.learn(experience(reward = -1.0)).applied)
        assertEquals(-1.0, rewardSeen, 0.0)
    }

    @Test
    fun noEligibleSynapsesIsReportedWithoutClaimingLearningApplied() {
        val adapter = ANS100NeuralAssociationLearnerAdapter { _, _, _, _, _ -> 0 }

        val result = adapter.learn(experience())

        assertFalse(result.applied)
        assertTrue(result.detail.contains("нет"))
    }

    @Test
    fun controlledBenchmarkCannotTrainProductionAssociationNetwork() {
        var calls = 0
        val adapter = ANS100NeuralAssociationLearnerAdapter { _, _, _, _, _ ->
            calls++
            2
        }

        val result = adapter.learn(
            experience(source = ANS100AdaptiveLearningCycle.EvidenceSource.CONTROLLED_BENCHMARK),
        )

        assertFalse(result.applied)
        assertEquals(0, calls)
    }

    @Test
    fun sharedCycleRoutesAndDeduplicatesExplicitAssociationRating() {
        var calls = 0
        val adapter = ANS100NeuralAssociationLearnerAdapter { _, _, _, _, _ ->
            calls++
            3
        }
        val cycle = ANS100AdaptiveLearningCycle(learners = listOf(adapter))

        val first = cycle.observe(experience())
        val repeated = cycle.observe(experience())

        assertTrue(first.accepted)
        assertTrue(first.learningApplied)
        assertTrue(repeated.duplicate)
        assertEquals(1, calls)
    }

    @Test
    fun malformedCandidateIsRejectedBeforeNetworkCallback() {
        var calls = 0
        val adapter = ANS100NeuralAssociationLearnerAdapter { _, _, _, _, _ ->
            calls++
            2
        }

        val invalid = experience().copy(expectedOutcome = "not-a-candidate")
        try {
            adapter.learn(invalid)
            throw AssertionError("invalid candidate should be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
        assertEquals(0, calls)
    }
}
