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
        assertEquals(LocalTaskCompletionStatus.VERIFIED_COMPLETE, context.completionAudit.status)
        assertEquals(2, context.completionAudit.verifiedStepCount)
        assertTrue(context.toModelContext().contains("ПРОВЕРКА ЗАВЕРШЕНИЯ ПЛАНА"))
    }


    @Test
    fun noResultTriggersExactlyOneExpandedRecoveryAttempt() {
        val queries = mutableListOf<String>()
        val decomposition = LocalTaskDecomposition(
            source = "Суммируй доступный контекст",
            subtasks = listOf(
                LocalRequestSubtask(
                    id = "summary",
                    objective = "Суммируй доступный контекст",
                    operation = LocalTaskOperation.SUMMARIZE,
                    dependencyIds = emptyList(),
                    sourceStart = 0,
                    sourceEnd = 30,
                ),
            ),
            isMultiStep = false,
            truncated = false,
        )

        val context = LocalTaskMemoryContextBuilder().build(decomposition) { query ->
            queries += query
            emptyList()
        }

        val result = context.executionResults.single()
        assertEquals(LocalTaskStepExecutionStatus.NO_RESULT, result.status)
        assertEquals(1, result.retryCount)
        assertEquals(2, queries.size)
        assertTrue(queries.last().contains("сведения факты контекст примеры"))
        assertTrue(result.verificationNote.contains("пересмотр"))
    }

    @Test
    fun failureClassifierSelectsCauseSpecificBoundedRecovery() {
        fun result(
            status: LocalTaskStepExecutionStatus,
            note: String,
            conflict: Boolean = false,
            executor: LocalTaskExecutorKind = LocalTaskExecutorKind.LOCAL_SUMMARIZER,
            retries: Int = 0,
        ) = LocalTaskStepExecutionResult(
            subtaskId = "step",
            operation = LocalTaskOperation.SUMMARIZE,
            status = status,
            output = "",
            dependencyResultIds = emptyList(),
            evidenceMemoryIds = emptyList(),
            verificationNote = note,
            selectedExecutor = executor,
            selectedExecutors = listOf(executor),
            retryCount = retries,
            conflictDetected = conflict,
        )

        val insufficient = result(LocalTaskStepExecutionStatus.NO_RESULT, "Нет данных")
        assertEquals(LocalTaskFailureCause.INSUFFICIENT_EVIDENCE, insufficient.failureCause)
        assertEquals(LocalTaskRecoveryAction.EXPAND_RETRIEVAL_ONCE, insufficient.recoveryAction)
        val exhausted = result(LocalTaskStepExecutionStatus.NO_RESULT, "Нет данных", retries = 1)
        assertEquals(LocalTaskRecoveryAction.STOP_UNVERIFIED, exhausted.recoveryAction)

        val conflict = result(
            LocalTaskStepExecutionStatus.VERIFICATION_FAILED,
            "Противоположные утверждения",
            conflict = true,
        )
        assertEquals(LocalTaskFailureCause.EVIDENCE_CONFLICT, conflict.failureCause)
        assertEquals(LocalTaskRecoveryAction.REQUIRE_INDEPENDENT_EVIDENCE, conflict.recoveryAction)

        val unsupported = result(
            LocalTaskStepExecutionStatus.UNSUPPORTED,
            "Операция не поддерживается",
            executor = LocalTaskExecutorKind.UNSUPPORTED,
        )
        assertEquals(LocalTaskFailureCause.NO_CAPABILITY, unsupported.failureCause)
        assertEquals(LocalTaskRecoveryAction.STOP_MISSING_CAPABILITY, unsupported.recoveryAction)

        val executorFailure = result(
            LocalTaskStepExecutionStatus.VERIFICATION_FAILED,
            "Локальный исполнитель завершился ошибкой типа IllegalStateException",
        )
        assertEquals(LocalTaskFailureCause.EXECUTOR_FAILURE, executorFailure.failureCause)
        assertEquals(LocalTaskRecoveryAction.TRY_REGISTERED_FALLBACK, executorFailure.recoveryAction)

        val dependencyFailure = result(
            LocalTaskStepExecutionStatus.VERIFICATION_FAILED,
            "Шаг заблокирован: зависимость analysis не прошла локальную проверку.",
            executor = LocalTaskExecutorKind.UNSUPPORTED,
        )
        assertEquals(LocalTaskFailureCause.DEPENDENCY_BLOCKED, dependencyFailure.failureCause)
        assertEquals(LocalTaskRecoveryAction.REPLAN_UNRELATED_STEPS, dependencyFailure.recoveryAction)
    }

    @Test
    fun verifiedResultHasNoFailureAndContinuesNormally() {
        val result = LocalTaskStepExecutionResult(
            subtaskId = "step",
            operation = LocalTaskOperation.SUMMARIZE,
            status = LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
            output = "Готово",
            dependencyResultIds = emptyList(),
            evidenceMemoryIds = emptyList(),
            verificationNote = "Проверено",
            selectedExecutor = LocalTaskExecutorKind.LOCAL_SUMMARIZER,
        )
        assertEquals(LocalTaskFailureCause.NONE, result.failureCause)
        assertEquals(LocalTaskRecoveryAction.CONTINUE, result.recoveryAction)
    }

    @Test
    fun completionAuditRejectsMissingStepResults() {
        val decomposition = LocalTaskDecomposition(
            source = "Проанализируй данные и суммируй результат",
            subtasks = listOf(
                LocalRequestSubtask("analysis", "Проанализируй данные", LocalTaskOperation.ANALYZE,
                    emptyList(), 0, 20),
                LocalRequestSubtask("summary", "Суммируй результат", LocalTaskOperation.SUMMARIZE,
                    listOf("analysis"), 21, 42),
            ),
            isMultiStep = true,
            truncated = false,
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)

        val audit = LocalTaskCompletionAudit.evaluate(plan, emptyList())

        assertEquals(LocalTaskCompletionStatus.INCOMPLETE, audit.status)
        assertEquals(listOf("analysis", "summary"), audit.missingStepIds)
        assertFalse(audit.verifiedComplete)
    }

    @Test
    fun completionAuditDoesNotAcceptFailedOrUnverifiedDependencyHandoff() {
        val decomposition = LocalTaskDecomposition(
            source = "Проанализируй данные и суммируй результат",
            subtasks = listOf(
                LocalRequestSubtask("analysis", "Проанализируй данные", LocalTaskOperation.ANALYZE,
                    emptyList(), 0, 20),
                LocalRequestSubtask("summary", "Суммируй результат", LocalTaskOperation.SUMMARIZE,
                    listOf("analysis"), 21, 42),
            ),
            isMultiStep = true,
            truncated = false,
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)
        val failedDependency = LocalTaskStepExecutionResult(
            subtaskId = "analysis",
            operation = LocalTaskOperation.ANALYZE,
            status = LocalTaskStepExecutionStatus.VERIFICATION_FAILED,
            output = "Не подтверждено",
            dependencyResultIds = emptyList(),
            evidenceMemoryIds = emptyList(),
            verificationNote = "Недостаточно данных",
        )
        val dependent = LocalTaskStepExecutionResult(
            subtaskId = "summary",
            operation = LocalTaskOperation.SUMMARIZE,
            status = LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
            output = "Итог",
            dependencyResultIds = listOf("analysis"),
            evidenceMemoryIds = emptyList(),
            verificationNote = "Локальный вывод",
        )

        val audit = LocalTaskCompletionAudit.evaluate(plan, listOf(failedDependency, dependent))

        assertEquals(LocalTaskCompletionStatus.INCOMPLETE, audit.status)
        assertTrue(audit.failedStepIds.contains("analysis"))
        assertTrue(audit.missingDependencyHandoffs.contains("summary->analysis"))
    }

}
