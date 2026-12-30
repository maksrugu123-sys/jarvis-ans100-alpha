package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100AdaptiveLearningCycleTest {
    private fun experience(
        id: String = "exp-1",
        source: ANS100AdaptiveLearningCycle.EvidenceSource =
            ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION,
        domain: ANS100AdaptiveLearningCycle.TaskDomain =
            ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
    ) = ANS100AdaptiveLearningCycle.Experience(
        id = id,
        domain = domain,
        input = "Сколько будет два плюс два?",
        expectedOutcome = "Четыре",
        observedOutcome = "Пять",
        reward = -0.5,
        source = source,
    )

    @Test
    fun trustedCorrectionIsRoutedToMatchingDomainLearner() {
        var received: ANS100AdaptiveLearningCycle.Experience? = null
        val learner = object : ANS100AdaptiveLearningCycle.Learner {
            override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE
            override fun learn(experience: ANS100AdaptiveLearningCycle.Experience):
                ANS100AdaptiveLearningCycle.LearningResult {
                received = experience
                return ANS100AdaptiveLearningCycle.LearningResult(true, "weights updated")
            }
        }
        val cycle = ANS100AdaptiveLearningCycle(listOf(learner))

        val result = cycle.observe(experience())

        assertTrue(result.accepted)
        assertTrue(result.learnerInvoked)
        assertTrue(result.learningApplied)
        assertEquals("exp-1", received?.id)
    }

    @Test
    fun generatedAndImplicitOutcomesNeverTeachLearners() {
        var calls = 0
        val learner = object : ANS100AdaptiveLearningCycle.Learner {
            override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE
            override fun learn(experience: ANS100AdaptiveLearningCycle.Experience):
                ANS100AdaptiveLearningCycle.LearningResult {
                calls++
                return ANS100AdaptiveLearningCycle.LearningResult(true, "updated")
            }
        }
        val cycle = ANS100AdaptiveLearningCycle(listOf(learner))

        val generated = cycle.observe(experience(source =
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED))
        val implicit = cycle.observe(experience(
            id = "exp-2",
            source = ANS100AdaptiveLearningCycle.EvidenceSource.IMPLICIT_BEHAVIOR,
        ))

        assertFalse(generated.accepted)
        assertFalse(implicit.accepted)
        assertEquals(0, calls)
    }

    @Test
    fun duplicateExperienceIsNotAppliedTwiceWithinSession() {
        var calls = 0
        val learner = object : ANS100AdaptiveLearningCycle.Learner {
            override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE
            override fun learn(experience: ANS100AdaptiveLearningCycle.Experience):
                ANS100AdaptiveLearningCycle.LearningResult {
                calls++
                return ANS100AdaptiveLearningCycle.LearningResult(true, "updated")
            }
        }
        val cycle = ANS100AdaptiveLearningCycle(listOf(learner))

        assertTrue(cycle.observe(experience()).learningApplied)
        val duplicate = cycle.observe(experience())

        assertTrue(duplicate.duplicate)
        assertFalse(duplicate.learnerInvoked)
        assertEquals(1, calls)
    }

    @Test
    fun missingDomainAdapterDoesNotPretendToLearn() {
        val cycle = ANS100AdaptiveLearningCycle(emptyList())

        val result = cycle.observe(experience(domain =
            ANS100AdaptiveLearningCycle.TaskDomain.TOOL_USE))

        assertFalse(result.accepted)
        assertFalse(result.learnerInvoked)
        assertFalse(result.learningApplied)
    }

    @Test
    fun failedLearnerCallLeavesExperienceRetryable() {
        var calls = 0
        val learner = object : ANS100AdaptiveLearningCycle.Learner {
            override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE
            override fun learn(experience: ANS100AdaptiveLearningCycle.Experience):
                ANS100AdaptiveLearningCycle.LearningResult {
                calls++
                if (calls == 1) error("temporary persistence failure")
                return ANS100AdaptiveLearningCycle.LearningResult(true, "updated")
            }
        }
        val cycle = ANS100AdaptiveLearningCycle(listOf(learner))

        try {
            cycle.observe(experience())
            throw AssertionError("first attempt should fail")
        } catch (_: IllegalStateException) {
            // Expected: failed attempts must not consume the experience ID.
        }
        assertTrue(cycle.observe(experience()).learningApplied)
        assertEquals(2, calls)
    }
}

}

    @Test
    fun persistedExperienceIdsPreventRelearningAfterCycleRecreation() {
        val persistedIds = mutableListOf("exp-1")
        var calls = 0
        val learner = object : ANS100AdaptiveLearningCycle.Learner {
            override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE
            override fun learn(experience: ANS100AdaptiveLearningCycle.Experience):
                ANS100AdaptiveLearningCycle.LearningResult {
                calls++
                return ANS100AdaptiveLearningCycle.LearningResult(true, "updated")
            }
        }
        val firstCycle = ANS100AdaptiveLearningCycle(
            learners = listOf(learner),
            initialRememberedExperienceIds = persistedIds,
            onExperienceRemembered = { persistedIds += it },
        )

        assertTrue(firstCycle.observe(experience()).duplicate)
        assertTrue(firstCycle.observe(experience(id = "exp-2")).learningApplied)
        assertTrue("exp-2" in persistedIds)

        val restoredCycle = ANS100AdaptiveLearningCycle(
            learners = listOf(learner),
            initialRememberedExperienceIds = persistedIds,
        )
        assertTrue(restoredCycle.observe(experience(id = "exp-2")).duplicate)
        assertEquals(1, calls)
    }

