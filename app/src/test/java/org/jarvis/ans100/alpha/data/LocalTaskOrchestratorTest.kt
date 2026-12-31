package org.jarvis.ans100.alpha.data

import org.junit.Assert.*
import org.junit.Test

class LocalTaskOrchestratorTest {
    @Test
    fun coreWorkflowIsOrchestratedBeforeResponseGeneration() {
        val parsed = LocalUnderstandingPipeline().analyze(
            "Почему нейрон использует адаптивный порог?",
            emptyList(),
        )

        val report = LocalTaskOrchestrator().runFor(parsed)

        assertEquals(LocalTaskRunStatus.SOLVED, report.taskStatus)
        assertTrue(report.verificationPassed)
        assertTrue(report.selectedKnowledgeActionIds.contains("preserve_constraints"))
        assertTrue(report.selectedKnowledgeActionIds.contains("prepare_response"))
        val decomposition = requireNotNull(report.requestDecomposition)
        assertEquals(1, decomposition.subtasks.size)
        assertEquals(LocalTaskOperation.EXPLAIN, decomposition.subtasks.single().operation)
    }

    @Test
    fun coreWorkflowIncludesUserDerivedMultiStepSubtasks() {
        val parsed = LocalUnderstandingPipeline().analyze(
            "Найди ошибки, исправь их и проверь результат",
            emptyList(),
        )

        val report = LocalTaskOrchestrator().runFor(parsed)
        val decomposition = requireNotNull(report.requestDecomposition)

        assertEquals(3, decomposition.subtasks.size)
        assertEquals(
            listOf(LocalTaskOperation.SEARCH, LocalTaskOperation.FIX, LocalTaskOperation.VERIFY),
            decomposition.subtasks.map { it.operation },
        )
    }


}
