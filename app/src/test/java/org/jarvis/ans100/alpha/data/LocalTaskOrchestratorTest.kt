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
    fun subtaskMemoryRetrievalInheritsOnlyApprovedActiveDependencyContext() {
        val decomposition = LocalTaskRequestDecomposer().decompose(
            "Найди ошибки, исправь их и проверь результат",
        )
        val searchMemory = LocalWorkspaceMemory(
            id = "search-memory", content = "Подтверждённая заметка об ошибках",
            category = "project", updatedAt = "2026-01-01", userApproved = true,
        )
        val fixMemory = LocalWorkspaceMemory(
            id = "fix-memory", content = "Подтверждённый способ исправления",
            category = "project", updatedAt = "2026-01-02", userApproved = true,
        )
        val rejectedMemory = LocalWorkspaceMemory(
            id = "unapproved", content = "Неодобренная запись",
            category = "project", updatedAt = "2026-01-03", userApproved = false,
        )
        val supersededMemory = LocalWorkspaceMemory(
            id = "old", content = "Устаревшая запись",
            category = "project", updatedAt = "2026-01-04", userApproved = true,
            supersededById = "new",
        )

        val context = LocalTaskMemoryContextBuilder().build(decomposition) { query ->
            when {
                query.startsWith("Найди") -> listOf(searchMemory, rejectedMemory, supersededMemory)
                query.startsWith("исправь") -> listOf(fixMemory)
                else -> emptyList()
            }
        }

        assertEquals(3, context.steps.size)
        assertEquals(listOf("search-memory"), context.steps[0].memories.map { it.id })
        assertEquals(listOf("request_step_1"), context.steps[1].dependencyIds)
        assertEquals(listOf("Найди ошибки"), context.steps[1].dependencyObjectives)
        assertEquals(listOf("search-memory", "fix-memory"), context.steps[1].memories.map { it.id })
        assertEquals(listOf("search-memory", "fix-memory"), context.steps[2].memories.map { it.id })
        assertFalse(context.toModelContext().contains("Неодобренная запись"))
        assertTrue(context.toModelContext().contains("Выполнение:"))
    }


    @Test
    fun executesSupportedSubtasksAndPassesVerifiedResultsToNextStep() {
        val decomposition = LocalTaskRequestDecomposer().decompose(
            "Найди заметки, затем проанализируй текст, затем проверь результат",
        )
        val memory = LocalWorkspaceMemory(
            id = "approved-note",
            content = "Заметка о локальной памяти JARVIS",
            category = "project",
            updatedAt = "2026-12-31",
            userApproved = true,
        )

        val context = LocalTaskMemoryContextBuilder().build(decomposition) { listOf(memory) }

        assertEquals(
            listOf(LocalTaskOperation.SEARCH, LocalTaskOperation.ANALYZE, LocalTaskOperation.VERIFY),
            context.executionResults.map { it.operation },
        )
        assertEquals(
            listOf(
                LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
                LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
                LocalTaskStepExecutionStatus.COMPLETED_VERIFIED,
            ),
            context.executionResults.map { it.status },
        )
        assertTrue(context.executionResults[1].dependencyResultIds.isEmpty())
        assertEquals(listOf("request_step_1", "request_step_2"), context.executionResults[2].dependencyResultIds)
        assertTrue(context.executionResults[0].output.contains("Заметка о локальной памяти"))
        assertTrue(context.executionResults[1].output.contains("Ключевые токены"))
        assertTrue(context.executionResults[2].output.contains("2 результата(ов)"))
        assertTrue(context.toModelContext().contains("ПЛАН выполнения: revision=1; допустим=true"))
    }

    @Test
    fun executesIndependentPlanLayerAsOneParallelBatchAndJoinsBeforeVerification() {
        val decomposition = LocalTaskRequestDecomposer().decompose(
            "Найди заметки, затем проанализируй текст, затем проверь результат",
        )
        val memory = LocalWorkspaceMemory(
            id = "parallel-note",
            content = "Одобренная заметка для параллельного поиска",
            category = "project",
            updatedAt = "2026-12-31",
            userApproved = true,
        )

        val context = LocalTaskMemoryContextBuilder(maxConcurrentTasks = 2)
            .build(decomposition) { listOf(memory) }

        assertEquals(
            listOf(listOf("request_step_1", "request_step_2"), listOf("request_step_3")),
            context.executionPlan?.parallelGroups,
        )
        assertEquals(
            listOf(LocalTaskOperation.SEARCH, LocalTaskOperation.ANALYZE, LocalTaskOperation.VERIFY),
            context.executionResults.map { it.operation },
        )
        assertEquals(
            listOf("request_step_1", "request_step_2"),
            context.executionResults.last().dependencyResultIds,
        )
        assertTrue(context.executionResults.all { it.verified })
        assertTrue(context.maxObservedParallelism in 1..2)
        assertEquals(2, context.maxConcurrentTasks)
        assertTrue(context.toModelContext().contains("ПАРАЛЛЕЛЬНОЕ выполнение"))
    }

    @Test
    fun unsupportedSubtaskIsNeverReportedAsCompletedAndBlocksVerification() {
        val decomposition = LocalTaskRequestDecomposer().decompose(
            "Исправь проект, затем проверь результат",
        )

        val context = LocalTaskMemoryContextBuilder().build(decomposition) { emptyList() }

        assertEquals(LocalTaskStepExecutionStatus.UNSUPPORTED, context.executionResults[0].status)
        assertEquals(LocalTaskStepExecutionStatus.VERIFICATION_FAILED, context.executionResults[1].status)
        assertFalse(context.executionResults[0].verified)
        assertFalse(context.executionResults[1].verified)
    }


    @Test
    fun routesSubtasksToAvailableExecutors() {
        val router = LocalTaskExecutorRouter()
        assertEquals(LocalTaskExecutorKind.APPROVED_MEMORY,
            router.select(LocalTaskOperation.SEARCH, neuralSignalAvailable = false))
        assertEquals(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT,
            router.select(LocalTaskOperation.ANALYZE, neuralSignalAvailable = true))
        assertEquals(LocalTaskExecutorKind.LEXICAL_ANALYZER,
            router.select(LocalTaskOperation.ANALYZE, neuralSignalAvailable = false))
        assertEquals(LocalTaskExecutorKind.LOCAL_CALCULATOR,
            router.select(LocalTaskOperation.CALCULATE, neuralSignalAvailable = false))
        assertEquals(LocalTaskExecutorKind.DEPENDENCY_VERIFIER,
            router.select(LocalTaskOperation.VERIFY, neuralSignalAvailable = false))
        assertEquals(LocalTaskExecutorKind.UNSUPPORTED,
            router.select(LocalTaskOperation.FIX, neuralSignalAvailable = true))
    }

    @Test
    fun calculatorExecutesBoundedArithmeticWithoutExternalTools() {
        val decomposition = LocalTaskRequestDecomposer().decompose("Вычисли 2 + 3 * 4")
        val context = LocalTaskMemoryContextBuilder().build(decomposition) { emptyList() }
        val result = context.executionResults.single()

        assertEquals(LocalTaskExecutorKind.LOCAL_CALCULATOR, result.selectedExecutor)
        assertEquals(LocalTaskStepExecutionStatus.COMPLETED_VERIFIED, result.status)
        assertTrue(result.output.contains("14.0"))
    }


    @Test
    fun calculatorRejectsDivisionByZero() {
        val decomposition = LocalTaskRequestDecomposer().decompose("Вычисли 8 / 0")
        val context = LocalTaskMemoryContextBuilder().build(decomposition) { emptyList() }
        val result = context.executionResults.single()

        assertEquals(LocalTaskExecutorKind.LOCAL_CALCULATOR, result.selectedExecutor)
        assertEquals(LocalTaskStepExecutionStatus.NO_RESULT, result.status)
        assertFalse(result.verified)
    }

    @Test
    fun neuralExecutorUsesOnlyAvailableParentRequestTelemetry() {
        val decomposition = LocalTaskRequestDecomposer().decompose("Проанализируй текст")
        val context = LocalTaskMemoryContextBuilder().build(
            decomposition,
            retrieve = { emptyList() },
            neuralSignalSummary = "Нейронный анализ исходного запроса: активных признаков=4",
        )
        val result = context.executionResults.single()

        assertEquals(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, result.selectedExecutor)
        assertTrue(result.output.contains("активных признаков=4"))
        assertTrue(result.verificationNote.contains("отдельный повторный запуск сети"))
    }


    @Test
    fun analysisCombinesNeuralAndLexicalExecutors() {
        val router = LocalTaskExecutorRouter()
        assertEquals(
            listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, LocalTaskExecutorKind.LEXICAL_ANALYZER),
            router.selectCandidates(LocalTaskOperation.ANALYZE, neuralSignalAvailable = true),
        )
        val decomposition = LocalTaskRequestDecomposer().decompose("Проанализируй текст")
        val context = LocalTaskMemoryContextBuilder().build(
            decomposition,
            retrieve = { emptyList() },
            neuralSignalSummary = "Нейронный анализ исходного запроса: активных признаков=4",
        )
        val result = context.executionResults.single()

        assertEquals(
            listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, LocalTaskExecutorKind.LEXICAL_ANALYZER),
            result.selectedExecutors,
        )
        assertTrue(result.output.contains("активных признаков=4"))
        assertTrue(result.output.contains("Ключевые токены"))
        assertEquals(0, result.retryCount)
    }

    @Test
    fun failedNeuralAttemptRetriesWithLexicalExecutor() {
        val decomposition = LocalTaskRequestDecomposer().decompose("Проанализируй текст")
        val context = LocalTaskMemoryContextBuilder().build(
            decomposition,
            retrieve = { emptyList() },
            neuralSignalSummary = "Нейронный анализ: budgetExhausted=true",
        )
        val result = context.executionResults.single()

        assertEquals(LocalTaskStepExecutionStatus.COMPLETED_VERIFIED, result.status)
        assertEquals(listOf(LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT, LocalTaskExecutorKind.LEXICAL_ANALYZER), result.selectedExecutors)
        assertEquals(1, result.retryCount)
        assertEquals(false, result.executorOutcomes[LocalTaskExecutorKind.NEURAL_SIGNAL_CONTEXT])
        assertEquals(true, result.executorOutcomes[LocalTaskExecutorKind.LEXICAL_ANALYZER])
        assertTrue(result.verificationNote.contains("резервным способом"))
    }

    @Test
    fun explicitOppositeBinaryOutputsAreMarkedAsConflict() {
        assertTrue(LocalTaskResultReconciler.hasExplicitPolarityConflict(listOf("Результат: ДА", "Результат: НЕТ")))
        assertFalse(LocalTaskResultReconciler.hasExplicitPolarityConflict(listOf("Результат: ДА", "Результат: ДА")))
        assertFalse(LocalTaskResultReconciler.hasExplicitPolarityConflict(listOf("обычный текст", "другой текст")))
    }

    @Test
    fun decomposesExecutesAndVerifiesMultiStepGoal() {
        val problem = LocalReasoningProblem(
            initialFacts = setOf("request_received", "source_available"),
            goalFacts = setOf("answer_verified"),
            actions = listOf(
                LocalReasoningAction(
                    "inspect_source", "Inspect the supplied source",
                    setOf("source_available"), setOf("source_inspected"),
                ),
                LocalReasoningAction(
                    "extract_evidence", "Extract evidence from the inspected source",
                    setOf("source_inspected"), setOf("evidence_ready"),
                ),
                LocalReasoningAction(
                    "compose_answer", "Compose an answer from the evidence",
                    setOf("request_received", "evidence_ready"), setOf("answer_composed"),
                ),
                LocalReasoningAction(
                    "verify_answer", "Check the composed answer against the goal",
                    setOf("answer_composed"), setOf("answer_verified"),
                ),
            ),
            maxDepth = 6,
        )

        val report = LocalTaskOrchestrator().run(problem)

        assertEquals(LocalTaskRunStatus.SOLVED, report.taskStatus)
        assertTrue(report.verificationPassed)
        assertEquals(
            listOf("inspect_source", "extract_evidence", "compose_answer", "verify_answer"),
            report.selectedKnowledgeActionIds,
        )
        assertEquals(4, report.subtasks.size)
        assertEquals(listOf("inspect_source"), report.subtasks[1].dependsOn)
        assertEquals(listOf("extract_evidence"), report.subtasks[2].dependsOn)
        assertEquals(setOf("answer_verified"), report.finalFacts.intersect(problem.goalFacts))
        assertTrue(report.steps.all { it.preconditionsSatisfied })
    }

    @Test
    fun refusesToExecuteWhenNoPlanCanSatisfyGoal() {
        val report = LocalTaskOrchestrator().run(
            LocalReasoningProblem(
                initialFacts = setOf("request_received"),
                goalFacts = setOf("answer_verified"),
                actions = listOf(
                    LocalReasoningAction(
                        "blocked", "Needs unavailable evidence",
                        setOf("trusted_evidence"), setOf("answer_verified"),
                    ),
                ),
            ),
        )

        assertEquals(LocalTaskRunStatus.NO_PLAN, report.taskStatus)
        assertFalse(report.verificationPassed)
        assertTrue(report.steps.isEmpty())
        assertTrue(report.missingGoalFacts.contains("answer_verified"))
    }

    @Test
    fun doesNotClaimSuccessWhenSearchBudgetIsExhausted() {
        val report = LocalTaskOrchestrator(LocalReasoningEngine(maxExpandedStates = 1)).run(
            LocalReasoningProblem(
                initialFacts = setOf("start"),
                goalFacts = setOf("done"),
                actions = listOf(
                    LocalReasoningAction("first", "First", setOf("start"), setOf("middle")),
                    LocalReasoningAction("second", "Second", setOf("middle"), setOf("done")),
                ),
            ),
        )

        assertEquals(LocalTaskRunStatus.SEARCH_LIMIT, report.taskStatus)
        assertFalse(report.verificationPassed)
        assertTrue(report.steps.isEmpty())
    }

    @Test
    fun reportsDependencyOrderRatherThanOnlyFlatActionList() {
        val report = LocalTaskOrchestrator().run(
            LocalReasoningProblem(
                initialFacts = setOf("seed"),
                goalFacts = setOf("finished"),
                actions = listOf(
                    LocalReasoningAction("prepare", "Prepare", setOf("seed"), setOf("prepared")),
                    LocalReasoningAction("finish", "Finish", setOf("prepared"), setOf("finished")),
                ),
            ),
        )

        assertEquals(listOf(emptyList<String>(), listOf("prepare")), report.subtasks.map { it.dependsOn })
    }
}
