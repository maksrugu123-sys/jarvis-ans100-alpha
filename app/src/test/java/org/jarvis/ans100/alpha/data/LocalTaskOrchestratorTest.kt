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


    @Test
    fun verifiedDependencyOutputIsHandedToTheNextSubtask() {
        val decomposition = LocalTaskDecomposition(
            source = "Проанализируй структуру нейронной сети и суммируй результат",
            subtasks = listOf(
                LocalRequestSubtask(
                    id = "analysis",
                    objective = "Проанализируй структуру нейронной сети",
                    operation = LocalTaskOperation.ANALYZE,
                    dependencyIds = emptyList(),
                    sourceStart = 0,
                    sourceEnd = 40,
                ),
                LocalRequestSubtask(
                    id = "summary",
                    objective = "Суммируй результат анализа",
                    operation = LocalTaskOperation.SUMMARIZE,
                    dependencyIds = listOf("analysis"),
                    sourceStart = 41,
                    sourceEnd = 72,
                ),
            ),
            isMultiStep = true,
            truncated = false,
        )

        val context = LocalTaskMemoryContextBuilder().build(decomposition) { emptyList() }
        val analysis = context.executionResults.single { it.subtaskId == "analysis" }
        val summary = context.executionResults.single { it.subtaskId == "summary" }
        val summaryContext = context.steps.single { it.subtaskId == "summary" }

        assertTrue(analysis.verified)
        assertTrue(summary.verified)
        assertEquals(listOf("analysis"), summary.dependencyResultIds)
        assertEquals(listOf("analysis"), summaryContext.dependencyResults.map { it.subtaskId })
        assertTrue(summary.output.contains(analysis.output))
        assertTrue(context.toModelContext().contains("ПЕРЕДАННЫЕ ПРОВЕРЕННЫЕ РЕЗУЛЬТАТЫ"))
    }

}
