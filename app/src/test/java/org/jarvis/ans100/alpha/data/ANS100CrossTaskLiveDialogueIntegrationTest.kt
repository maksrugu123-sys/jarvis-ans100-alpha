package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100CrossTaskLiveDialogueIntegrationTest {
    @Test
    fun explicitCorrectionIsTransferredAndRetrievedByLiveResponseGenerator() {
        val index = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        val learner = object : ANS100AdaptiveLearningCycle.Learner {
            override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE
            override fun learn(
                experience: ANS100AdaptiveLearningCycle.Experience,
            ) = ANS100AdaptiveLearningCycle.LearningResult(
                applied = true,
                detail = "explicit correction accepted",
            )
        }
        val cycle = ANS100AdaptiveLearningCycle(listOf(learner))
        val repository = LocalConversationRepository(object : ConversationStorage {
            private var value: String? = null
            override fun read(): String? = value
            override fun write(value: String): Boolean {
                this.value = value
                return true
            }
        })
        val generator = ANS100NeuralResponseGenerator(
            sequenceLanguageModule = null,
            transferredDecisionIndex = index,
        )
        val coordinator = LocalConversationCoordinator(
            repository = repository,
            responseEngine = generator,
            memoryCache = LocalWorkspaceMemoryCache(),
            sequenceLanguageModule = null,
            semanticMemoryStorage = null,
            adaptiveLearningCycle = cycle,
            transferredDecisionIndex = index,
        )

        val prompt = "Почему нейронная память помогает обучению?"
        val correction = "Она сохраняет проверенные связи и позволяет повторно использовать исправленный опыт."
        val learning = coordinator.learnExplicitLanguageCorrection(prompt, correction)

        assertTrue(learning.learningApplied)
        assertEquals(1, index.size())

        val reply = generator.respond(
            prompt,
            emptyList(),
            emptyList(),
            null,
            LocalUnderstandingPipeline().analyze(prompt),
            null,
        )

        assertTrue(reply.contains("Похожие примеры из ранее исправленных диалогов"))
        assertTrue(reply.contains(correction))
        assertEquals("cross_task_correction_examples_plus_core", generator.lastTrace.source)
        assertEquals(
            listOf(index.snapshot().single().representationId),
            generator.lastTrace.usedTransferRepresentationIds,
        )
    }

    @Test
    fun rejectedOrUnappliedCorrectionDoesNotEnterTargetIndex() {
        val index = ANS100TransferredRepresentationIndex(
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        )
        val learner = object : ANS100AdaptiveLearningCycle.Learner {
            override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE
            override fun learn(
                experience: ANS100AdaptiveLearningCycle.Experience,
            ) = ANS100AdaptiveLearningCycle.LearningResult(
                applied = false,
                detail = "decoder has not been trained",
            )
        }
        val cycle = ANS100AdaptiveLearningCycle(listOf(learner))
        val coordinator = LocalConversationCoordinator(
            repository = LocalConversationRepository(object : ConversationStorage {
                override fun read(): String? = null
                override fun write(value: String): Boolean = true
            }),
            responseEngine = ANS100NeuralResponseGenerator(null, index),
            memoryCache = LocalWorkspaceMemoryCache(),
            adaptiveLearningCycle = cycle,
            transferredDecisionIndex = index,
        )

        val result = coordinator.learnExplicitLanguageCorrection(
            "Explain neural memory",
            "A corrected explanation",
        )

        assertTrue(result.accepted)
        assertEquals(0, index.size())
    }
}
