package org.jarvis.ans100.alpha.data

import org.junit.Assert.*
import org.junit.Test

class LocalTaskRequestDecomposerTest {
    private val decomposer = LocalTaskRequestDecomposer()

    @Test
    fun splitsSequentialActionsFromUserWording() {
        val result = decomposer.decompose("Найди ошибки, исправь их и проверь результат")
        assertEquals(3, result.subtasks.size)
        assertEquals(listOf(LocalTaskOperation.SEARCH, LocalTaskOperation.FIX, LocalTaskOperation.VERIFY), result.subtasks.map { it.operation })
        assertEquals(emptyList<String>(), result.subtasks[0].dependencyIds)
        assertEquals(listOf("request_step_1"), result.subtasks[1].dependencyIds)
        assertEquals(listOf("request_step_2"), result.subtasks[2].dependencyIds)
        assertTrue(result.isMultiStep)
    }

    @Test
    fun keepsSingleObjectiveAsOneStep() {
        val result = decomposer.decompose("Объясни, почему нейрон использует адаптивный порог")
        assertEquals(1, result.subtasks.size)
        assertEquals(LocalTaskOperation.EXPLAIN, result.subtasks.single().operation)
    }

    @Test
    fun supportsExplicitSequentialMarkers() {
        val result = decomposer.decompose("Сначала проанализируй задачу, затем составь план, после этого проверь результат")
        assertEquals(3, result.subtasks.size)
        assertEquals(LocalTaskOperation.ANALYZE, result.subtasks[0].operation)
        assertEquals(LocalTaskOperation.CREATE, result.subtasks[1].operation)
        assertEquals(LocalTaskOperation.VERIFY, result.subtasks[2].operation)
    }

    @Test
    fun capsSubtaskCountAndPreservesSourceRanges() {
        val result = LocalTaskRequestDecomposer(maxSubtasks = 2).decompose("Найди файл; исправь ошибку; проверь сборку")
        assertEquals(2, result.subtasks.size)
        assertTrue(result.truncated)
        assertTrue(result.subtasks.all { it.sourceStart >= 0 && it.sourceEnd <= result.source.length })
    }

    @Test
    fun emptyInputProducesNoSteps() {
        assertTrue(decomposer.decompose("   ").subtasks.isEmpty())
    }
}
