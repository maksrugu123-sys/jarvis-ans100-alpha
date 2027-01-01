package org.jarvis.ans100.alpha.data

/**
 * Bounded request-plan builder. It refines lexical dependencies into a validated
 * DAG, then returns a deterministic topological execution order.
 *
 * It does not invent operations or trusted facts. All nodes originate in the
 * user's bounded request decomposition.
 */
data class LocalTaskExecutionPlan(
    val revision: Int,
    val orderedSubtasks: List<LocalRequestSubtask>,
    val dependencyGraph: Map<String, List<String>>,
    val parallelGroups: List<List<String>>,
    val blockedSubtaskIds: List<String>,
    val explanation: String,
    val repairApplied: Boolean = false,
    val repairNotes: List<String> = emptyList(),
    val structurallyRejected: Boolean = false,
) {
    val isValid: Boolean
        get() = !structurallyRejected && blockedSubtaskIds.isEmpty() &&
            orderedSubtasks.map { it.id }.toSet() == dependencyGraph.keys
}

class LocalTaskAdaptivePlanner(
    private val maxSteps: Int = 6,
) {
    init {
        require(maxSteps in 1..12)
    }

    fun createPlan(decomposition: LocalTaskDecomposition): LocalTaskExecutionPlan {
        val steps = decomposition.subtasks.take(maxSteps)
        val ids = steps.map { it.id }
        val duplicateIds = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        val invalidObjectives = steps.filter { it.objective.isBlank() }.map { it.id }
        if (steps.isEmpty() || duplicateIds.isNotEmpty() || invalidObjectives.isNotEmpty()) {
            val rejectedIds = (ids + duplicateIds + invalidObjectives).distinct()
            return LocalTaskExecutionPlan(
                revision = 1,
                orderedSubtasks = emptyList(),
                dependencyGraph = steps.associate { it.id to it.dependencyIds },
                parallelGroups = emptyList(),
                blockedSubtaskIds = rejectedIds.ifEmpty { listOf("empty_decomposition") },
                explanation = when {
                    steps.isEmpty() -> "План отклонён: декомпозиция не содержит шагов."
                    duplicateIds.isNotEmpty() -> "План отклонён: повторяются идентификаторы подзадач; безопасно различить их нельзя."
                    else -> "План отклонён: одна или несколько подзадач не имеют цели."
                },
                structurallyRejected = true,
            )
        }

        val idSet = ids.toSet()
        val declaredGraph = steps.associate { it.id to it.dependencyIds }
        val declaredOrder = topologicalOrder(steps, declaredGraph)
        val invalidDeclaredGraph = declaredOrder.size != steps.size || steps.any { step ->
            step.dependencyIds.any { it !in idSet || it == step.id }
        }
        // Keep source objectives unchanged. Only the dependency graph is reconstructed
        // from the original order and recognized operation types.
        val repairNotes = if (invalidDeclaredGraph) listOf(
            "Исходные зависимости содержали цикл, самоссылку или неизвестный шаг.",
            "Зависимости пересобраны по порядку исходных целей и типам операций; текст целей не изменён.",
        ) else emptyList()

        val graph = LinkedHashMap<String, List<String>>()
        val prior = mutableListOf<LocalRequestSubtask>()
        steps.forEach { step ->
            graph[step.id] = inferDependencies(step, prior)
                .distinct()
                .filter { it in idSet && it != step.id }
            prior += step
        }

        val ordered = topologicalOrder(steps, graph)
        val blocked = if (ordered.size == steps.size) emptyList()
            else steps.map { it.id } - ordered.map { it.id }.toSet()
        val groups = buildParallelGroups(steps, graph)
        val valid = blocked.isEmpty()
        val explanation = when {
            !valid -> "План отклонён: пересобранные зависимости всё ещё образуют неразрешимую структуру."
            invalidDeclaredGraph -> "Повреждённые зависимости исправлены и повторно проверены; шаги построены только из исходных целей."
            else -> "План построен из распознанных шагов; зависимости проверены, независимые шаги сгруппированы."
        }
        return LocalTaskExecutionPlan(
            revision = if (invalidDeclaredGraph) 2 else 1,
            orderedSubtasks = ordered,
            dependencyGraph = graph,
            parallelGroups = groups,
            blockedSubtaskIds = blocked,
            explanation = explanation,
            repairApplied = invalidDeclaredGraph && valid,
            repairNotes = repairNotes,
            structurallyRejected = !valid,
        )
    }

    /**
     * Independent information-gathering/calculation steps may run in the same
     * logical layer. Synthesis, comparison, and verification wait for prior work.
     * Pronouns/references conservatively restore dependency on all earlier steps.
     */
    private fun inferDependencies(
        step: LocalRequestSubtask,
        prior: List<LocalRequestSubtask>,
    ): List<String> {
        if (prior.isEmpty()) return emptyList()
        val referencesPrior = Regex(
            """(?iu)\b(его|её|их|этот|эту|эти|такой|результат|результаты|данные|предыдущий|предыдущие|it|them|this|that|those|result|results|above)\b"""
        ).containsMatchIn(step.objective)
        if (referencesPrior) return prior.map { it.id }

        return when (step.operation) {
            LocalTaskOperation.SEARCH,
            LocalTaskOperation.ANALYZE,
            LocalTaskOperation.CALCULATE -> emptyList()
            LocalTaskOperation.COMPARE,
            LocalTaskOperation.SUMMARIZE,
            LocalTaskOperation.VERIFY,
            LocalTaskOperation.CREATE,
            LocalTaskOperation.FIX,
            LocalTaskOperation.EXPLAIN,
            LocalTaskOperation.PLAN,
            LocalTaskOperation.UNKNOWN -> prior.map { it.id }
        }
    }

    private fun topologicalOrder(
        steps: List<LocalRequestSubtask>,
        graph: Map<String, List<String>>,
    ): List<LocalRequestSubtask> {
        val byId = steps.associateBy { it.id }
        val remaining = steps.map { it.id }.toMutableSet()
        val ordered = mutableListOf<LocalRequestSubtask>()
        while (remaining.isNotEmpty()) {
            val ready = steps.filter { step ->
                step.id in remaining &&
                    graph[step.id].orEmpty().all { dependency -> dependency !in remaining && dependency in byId }
            }
            if (ready.isEmpty()) break
            ready.forEach { step ->
                ordered += step.copy(dependencyIds = graph[step.id].orEmpty())
                remaining -= step.id
            }
        }
        return ordered
    }

    private fun buildParallelGroups(
        original: List<LocalRequestSubtask>,
        graph: Map<String, List<String>>,
    ): List<List<String>> {
        if (original.isEmpty()) return emptyList()
        val completed = mutableSetOf<String>()
        val pending = original.map { it.id }.toMutableSet()
        val groups = mutableListOf<List<String>>()
        while (pending.isNotEmpty()) {
            val ready = original.filter { it.id in pending && graph[it.id].orEmpty().all { dep -> dep in completed } }
                .map { it.id }
            if (ready.isEmpty()) break
            groups += ready
            completed += ready
            pending.removeAll(ready.toSet())
        }
        return groups
    }

    /**
     * Replans after a failed step: preserves completed results, blocks descendants
     * that require failed work, and leaves unrelated steps eligible to continue.
     * No failed operation is silently marked complete.
     */
    fun replanAfterFailure(
        plan: LocalTaskExecutionPlan,
        failedSubtaskIds: Set<String>,
        completedSubtaskIds: Set<String>,
    ): LocalTaskExecutionPlan {
        val known = plan.dependencyGraph.keys
        val failures = failedSubtaskIds intersect known
        val blocked = linkedSetOf<String>()
        var changed: Boolean
        do {
            changed = false
            plan.orderedSubtasks.forEach { step ->
                if (step.id !in completedSubtaskIds && step.id !in failures && step.id !in blocked &&
                    plan.dependencyGraph[step.id].orEmpty().any { it in failures || it in blocked }
                ) {
                    blocked += step.id
                    changed = true
                }
            }
        } while (changed)

        val runnable = plan.orderedSubtasks.filter {
            it.id !in failures && it.id !in blocked && it.id !in completedSubtaskIds
        }
        return plan.copy(
            revision = plan.revision + 1,
            orderedSubtasks = runnable,
            blockedSubtaskIds = (failures + blocked).toList(),
            explanation = "План пересобран после неудачи: завершённые шаги сохранены, зависимые от ошибки заблокированы, независимые шаги оставлены доступными.",
        )
    }
}
