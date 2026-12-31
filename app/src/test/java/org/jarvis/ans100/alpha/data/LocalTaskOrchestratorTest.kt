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
