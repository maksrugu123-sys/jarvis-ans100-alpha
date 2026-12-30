package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100SequenceLanguageLearnerAdapterTest {
    private class MemoryStorage : ANS100SequenceModelStorage {
        var snapshot: String? = null
        override fun readSnapshot(): String? = snapshot
        override fun writeSnapshot(snapshot: String): Boolean {
            this.snapshot = snapshot
            return true
        }
        override fun clearSnapshot(): Boolean {
            snapshot = null
            return true
        }
    }

    @Test
    fun sharedCycleCanFineTuneThePersistedSequenceDecoderFromCorrection() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(8) { "кот" to "ест рыбу." }, epochs = 40)
        val cycle = ANS100AdaptiveLearningCycle(
            listOf(ANS100SequenceLanguageLearnerAdapter(module)),
        )

        val result = cycle.observe(
            ANS100AdaptiveLearningCycle.Experience(
                id = "language-fix-1",
                domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
                input = "кот",
                expectedOutcome = "ест рыбу.",
                observedOutcome = "ест мясо.",
                reward = -0.5,
                source = ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION,
            ),
        )

        assertTrue(result.accepted)
        assertTrue(result.learnerInvoked)
        assertTrue(result.learningApplied)
        assertTrue(storage.snapshot != null)
    }

    @Test
    fun adapterDoesNotAcceptControlledBenchmarkUntilDedicatedPolicyExists() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(8) { "кот" to "ест рыбу." }, epochs = 20)
        val cycle = ANS100AdaptiveLearningCycle(
            listOf(ANS100SequenceLanguageLearnerAdapter(module)),
        )

        val result = cycle.observe(
            ANS100AdaptiveLearningCycle.Experience(
                id = "benchmark-1",
                domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
                input = "кот",
                expectedOutcome = "ест рыбу.",
                observedOutcome = "ест мясо.",
                reward = 0.5,
                source = ANS100AdaptiveLearningCycle.EvidenceSource.CONTROLLED_BENCHMARK,
            ),
        )

        assertTrue(result.accepted)
        assertTrue(result.learnerInvoked)
        assertFalse(result.learningApplied)
        assertTrue(storage.snapshot != null)
    }
}
