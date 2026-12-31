package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalTaskStrategyExperimentTest {
    private val candidate = LocalTaskStrategyCandidate(
        id = "analyze_lexical_analyzer_v1",
        operation = LocalTaskOperation.ANALYZE,
        executor = LocalTaskExecutorKind.LEXICAL_ANALYZER,
        description = "registered lexical fallback",
    )

    @Test
    fun proposalContainsOnlyRegisteredSupportedExecutors() {
        val experiment = LocalTaskStrategyExperiment()
        val proposals = experiment.propose(
            LocalTaskOperation.ANALYZE,
            listOf(LocalTaskExecutorKind.LEXICAL_ANALYZER, LocalTaskExecutorKind.UNSUPPORTED),
        )
        assertEquals(listOf(LocalTaskExecutorKind.LEXICAL_ANALYZER), proposals.map { it.executor })
    }

    @Test
    fun promotionRequiresPairedIndependentHeldOutEvidence() {
        val experiment = LocalTaskStrategyExperiment(minimumVerifiedTrials = 4)
        val insufficient = (1..3).map {
            LocalTaskStrategyTrial("task-$it", false, true, true)
        }
        assertEquals(
            LocalTaskStrategyDecision.INSUFFICIENT_EVIDENCE,
            experiment.evaluate(candidate, insufficient).decision,
        )
        assertNull(experiment.preferredExecutor(LocalTaskOperation.ANALYZE))
        val verified = (1..4).map {
            LocalTaskStrategyTrial("heldout-$it", false, true, true)
        }
        assertEquals(
            LocalTaskStrategyDecision.PROMOTED,
            experiment.evaluate(candidate, verified).decision,
        )
        assertEquals(LocalTaskExecutorKind.LEXICAL_ANALYZER,
            experiment.preferredExecutor(LocalTaskOperation.ANALYZE))
    }

    @Test
    fun unverifiedOrDuplicateTrialsCannotInflateEvidence() {
        val experiment = LocalTaskStrategyExperiment(minimumVerifiedTrials = 4)
        val trials = (1..4).map {
            LocalTaskStrategyTrial("same-task", false, true, it == 1)
        }
        assertEquals(
            LocalTaskStrategyDecision.INSUFFICIENT_EVIDENCE,
            experiment.evaluate(candidate, trials).decision,
        )
    }

    @Test
    fun degradedPromotedStrategyIsRolledBack() {
        val experiment = LocalTaskStrategyExperiment(minimumVerifiedTrials = 4)
        experiment.evaluate(candidate, (1..4).map {
            LocalTaskStrategyTrial("good-$it", false, true, true)
        })
        val degraded = (1..4).map {
            LocalTaskStrategyTrial("bad-$it", true, false, true)
        }
        assertEquals(
            LocalTaskStrategyDecision.ROLLED_BACK,
            experiment.evaluate(candidate, degraded).decision,
        )
        assertNull(experiment.preferredExecutor(LocalTaskOperation.ANALYZE))
    }

    @Test
    fun smallOrNeutralImprovementKeepsBaseline() {
        val experiment = LocalTaskStrategyExperiment(minimumVerifiedTrials = 4, minimumImprovement = 0.25)
        val trials = listOf(
            LocalTaskStrategyTrial("a", false, true, true),
            LocalTaskStrategyTrial("b", false, false, true),
            LocalTaskStrategyTrial("c", true, false, true),
            LocalTaskStrategyTrial("d", true, true, true),
        )
        assertEquals(
            LocalTaskStrategyDecision.KEPT_BASELINE,
            experiment.evaluate(candidate, trials).decision,
        )
    }
    @Test
    fun promotedPreferenceOrdersOnlyRegisteredCandidatesAndCanBeRestored() {
        var persisted: Map<LocalTaskOperation, LocalTaskExecutorKind> = emptyMap()
        val experiment = LocalTaskStrategyExperiment(
            onPromotedChanged = { persisted = it },
        )
        val candidate = experiment.propose(
            LocalTaskOperation.ANALYZE,
            listOf(LocalTaskExecutorKind.LEXICAL_ANALYZER, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT),
        ).first { it.executor == LocalTaskExecutorKind.LEXICAL_ANALYZER }
        val trials = (1..4).map {
            LocalTaskStrategyTrial("promote-$it", false, true, true)
        }
        assertEquals(LocalTaskStrategyDecision.PROMOTED, experiment.evaluate(candidate, trials).decision)
        assertEquals(LocalTaskExecutorKind.LEXICAL_ANALYZER, persisted[LocalTaskOperation.ANALYZE])

        val restored = LocalTaskStrategyExperiment(initialPromoted = persisted)
        assertEquals(
            listOf(LocalTaskExecutorKind.LEXICAL_ANALYZER, LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT),
            restored.orderCandidates(
                LocalTaskOperation.ANALYZE,
                listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, LocalTaskExecutorKind.LEXICAL_ANALYZER),
            ),
        )
        assertEquals(
            listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT),
            restored.orderCandidates(
                LocalTaskOperation.ANALYZE,
                listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT),
            ),
        )
    }

    @Test
    fun failedPersistenceDoesNotPublishPromotion() {
        val experiment = LocalTaskStrategyExperiment(
            onPromotedChanged = { error("disk unavailable") },
        )
        val candidate = experiment.propose(
            LocalTaskOperation.ANALYZE,
            listOf(LocalTaskExecutorKind.LEXICAL_ANALYZER),
        ).single()
        val trials = (1..4).map { LocalTaskStrategyTrial("disk-$it", false, true, true) }
        kotlin.runCatching { experiment.evaluate(candidate, trials) }
        assertNull(experiment.preferredExecutor(LocalTaskOperation.ANALYZE))
    }

}
