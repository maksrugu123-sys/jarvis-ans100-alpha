package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTaskAdaptivePlannerTest {
    @Test
    fun independentResearchStepsShareParallelGroupAndVerificationWaits() {
        val decomposition = LocalTaskRequestDecomposer().decompose(
            "Найди заметки, затем проанализируй текст, затем проверь результат",
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)

        assertTrue(plan.isValid)
        assertEquals(3, plan.orderedSubtasks.size)
        assertEquals(listOf("request_step_1", "request_step_2"), plan.parallelGroups.first())
        assertEquals(
            listOf("request_step_1", "request_step_2"),
            plan.dependencyGraph["request_step_3"],
        )
    }

    @Test
    fun pronounReferenceRestoresDependencyOnEarlierSteps() {
        val decomposition = LocalTaskRequestDecomposer().decompose(
            "Найди заметки, затем проанализируй их, затем проверь результат",
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)

        assertTrue(plan.isValid)
        assertEquals(
            listOf("request_step_1"),
            plan.dependencyGraph["request_step_2"],
        )
        assertEquals(
            listOf("request_step_1", "request_step_2"),
            plan.dependencyGraph["request_step_3"],
        )
    }

    @Test
    fun replanAfterFailureBlocksOnlyDependentSteps() {
        val decomposition = LocalTaskRequestDecomposer().decompose(
            "Найди заметки, затем проанализируй текст, затем проверь результат",
        )
        val planner = LocalTaskAdaptivePlanner()
        val plan = planner.createPlan(decomposition)
        val recovery = planner.replanAfterFailure(
            plan = plan,
            failedSubtaskIds = setOf("request_step_1"),
            completedSubtaskIds = emptySet(),
        )

        assertEquals(2, recovery.revision)
        assertEquals(listOf("request_step_2"), recovery.orderedSubtasks.map { it.id })
        assertEquals(listOf("request_step_1", "request_step_3"), recovery.blockedSubtaskIds)
    }

    @Test
    fun invalidDependencyGraphIsRejected() {
        val decomposition = LocalTaskDecomposition(
            source = "cycle",
            subtasks = listOf(
                LocalRequestSubtask("a", "Первый шаг", LocalTaskOperation.VERIFY, listOf("b"), 0, 1),
                LocalRequestSubtask("b", "Второй шаг", LocalTaskOperation.VERIFY, listOf("a"), 1, 2),
            ),
            isMultiStep = true,
            truncated = false,
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)

        assertFalse(plan.isValid)
        assertTrue(plan.blockedSubtaskIds.isNotEmpty())
    }

    @Test
    fun boundedPlannerNeverAddsStepsNotPresentInRequest() {
        val decomposition = LocalTaskRequestDecomposer().decompose(
            "Найди заметки, затем проанализируй текст, затем проверь результат",
        )
        val plan = LocalTaskAdaptivePlanner().createPlan(decomposition)

        assertEquals(decomposition.subtasks.map { it.id }.toSet(), plan.dependencyGraph.keys)
        assertEquals(decomposition.subtasks.size, plan.orderedSubtasks.size)
    }
}
