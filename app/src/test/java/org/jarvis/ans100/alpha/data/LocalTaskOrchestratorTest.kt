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

    @Test
    fun answerAuditFindsCoverageAcrossVerifiedStepOutputs() {
        val decomposition = LocalTaskDecomposition(
            source = "Проанализируй нейроны и суммируй импульсы",
            subtasks = listOf(
                LocalRequestSubtask("analysis", "Проанализируй нейроны", LocalTaskOperation.ANALYZE,
                    emptyList(), 0, 25),
                LocalRequestSubtask("summary", "Суммируй импульсы", LocalTaskOperation.SUMMARIZE,
                    emptyList(), 26, 50),
            ),
            isMultiStep = true,
            truncated = false,
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)
        val results = listOf(
            LocalTaskStepExecutionResult(
                "analysis", LocalTaskOperation.ANALYZE, LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
                "Нейроны обрабатывают сигналы и формируют ответ", emptyList(), emptyList(), "Проверено",
            ),
            LocalTaskStepExecutionResult(
                "summary", LocalTaskOperation.SUMMARIZE, LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
                "Импульсы передают сигналы между нейронами", emptyList(), emptyList(), "Проверено",
            ),
        )
        val context = LocalTaskMemoryContext(
            steps = emptyList(), executionResults = results, executionPlan = plan,
        )

        val audit = LocalTaskAnswerAudit.evaluate(
            "Нейроны обрабатывают сигналы и формируют ответ. Импульсы передают сигналы между нейронами.",
            context,
        )

        assertEquals(LocalTaskAnswerAuditStatus.SUPPORTED_BY_RESULTS, audit.status)
        assertEquals(1.0, audit.coverage, 0.0001)
        assertTrue(audit.unsupportedStepIds.isEmpty())
    }

    @Test
    fun answerAuditFlagsStepWhoseVerifiedOutputIsMissingFromAnswer() {
        val decomposition = LocalTaskDecomposition(
            source = "Проанализируй нейроны и суммируй импульсы",
            subtasks = listOf(
                LocalRequestSubtask("analysis", "Проанализируй нейроны", LocalTaskOperation.ANALYZE,
                    emptyList(), 0, 25),
                LocalRequestSubtask("summary", "Суммируй импульсы", LocalTaskOperation.SUMMARIZE,
                    emptyList(), 26, 50),
            ),
            isMultiStep = true,
            truncated = false,
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)
        val results = listOf(
            LocalTaskStepExecutionResult(
                "analysis", LocalTaskOperation.ANALYZE, LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
                "Нейроны обрабатывают сигналы", emptyList(), emptyList(), "Проверено",
            ),
            LocalTaskStepExecutionResult(
                "summary", LocalTaskOperation.SUMMARIZE, LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
                "Импульсы передают сигналы между нейронами", emptyList(), emptyList(), "Проверено",
            ),
        )
        val context = LocalTaskMemoryContext(
            steps = emptyList(), executionResults = results, executionPlan = plan,
        )

        val audit = LocalTaskAnswerAudit.evaluate("Нейроны обрабатывают сигналы.", context)

        assertEquals(LocalTaskAnswerAuditStatus.PARTIALLY_SUPPORTED, audit.status)
        assertTrue(audit.unsupportedStepIds.contains("summary"))
    }

    @Test
    fun answerAuditDoesNotUseUnverifiedOutputsAsEvidence() {
        val decomposition = LocalTaskDecomposition(
            source = "Проанализируй нейроны",
            subtasks = listOf(
                LocalRequestSubtask("analysis", "Проанализируй нейроны", LocalTaskOperation.ANALYZE,
                    emptyList(), 0, 25),
            ),
            isMultiStep = false,
            truncated = false,
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)
        val result = LocalTaskStepExecutionResult(
            "analysis", LocalTaskOperation.ANALYZE, LocalTaskStepExecutionStatus.VERIFICATION_FAILED,
            "Нейроны обрабатывают сигналы", emptyList(), emptyList(), "Не проверено",
        )
        val context = LocalTaskMemoryContext(
            steps = emptyList(), executionResults = listOf(result), executionPlan = plan,
        )

        val audit = LocalTaskAnswerAudit.evaluate("Нейроны обрабатывают сигналы.", context)

        assertEquals(LocalTaskAnswerAuditStatus.NO_VERIFIED_RESULTS, audit.status)
    }

    @Test
    fun answerAuditRejectsAnswerWithNoLexicalSupportFromVerifiedResults() {
        val decomposition = LocalTaskDecomposition(
            source = "Проанализируй нейроны",
            subtasks = listOf(
                LocalRequestSubtask("analysis", "Проанализируй нейроны", LocalTaskOperation.ANALYZE,
                    emptyList(), 0, 25),
            ),
            isMultiStep = false,
            truncated = false,
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)
        val result = LocalTaskStepExecutionResult(
            "analysis", LocalTaskOperation.ANALYZE, LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
            "Нейроны обрабатывают сигналы", emptyList(), emptyList(), "Проверено",
        )
        val context = LocalTaskMemoryContext(
            steps = emptyList(), executionResults = listOf(result), executionPlan = plan,
        )

        val audit = LocalTaskAnswerAudit.evaluate("Сегодня хорошая погода.", context)

        assertEquals(LocalTaskAnswerAuditStatus.UNSUPPORTED_BY_RESULTS, audit.status)
        assertEquals(0.0, audit.coverage, 0.0001)
    }

}
