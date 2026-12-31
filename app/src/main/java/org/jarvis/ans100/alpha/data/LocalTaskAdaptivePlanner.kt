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
) {
    val isValid: Boolean
        get() = blockedSubtaskIds.isEmpty() &&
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
        val ids = steps.map { it.id }.toSet()
        val declaredGraph = steps.associate { it.id to it.dependencyIds }
        val declaredOrder = topologicalOrder(steps, declaredGraph)
        if (declaredOrder.size != steps.size || steps.any { step ->
                step.dependencyIds.any { it !in ids || it == step.id }
            }
        ) {
            val invalidGraph = steps.associate { it.id to it.dependencyIds }
            return LocalTaskExecutionPlan(
                revision = 1,
                orderedSubtasks = emptyList(),
                dependencyGraph = invalidGraph,
                parallelGroups = emptyList(),
                blockedSubtaskIds = steps.map { it.id },
                explanation = "План отклонён: исходные зависимости содержат цикл, самоссылку или неизвестный шаг.",
            )
        }
        val graph = LinkedHashMap<String, List<String>>()
        val prior = mutableListOf<LocalRequestSubtask>()

        steps.forEach { step ->
            // The decomposer's linear edges express text order only. The adaptive
            // planner replaces them with task-semantic dependencies so independent
            // retrieval, analysis, and calculation steps can share a plan layer.
            graph[step.id] = inferDependencies(step, prior).distinct().filter { it in ids && it != step.id }
            prior += step
        }

        val ordered = topologicalOrder(steps, graph)
        val blocked = if (ordered.size == steps.size) emptyList()
            else steps.map { it.id } - ordered.map { it.id }.toSet()
        val groups = buildParallelGroups(steps, graph)
        return LocalTaskExecutionPlan(
            revision = 1,
            orderedSubtasks = ordered,
            dependencyGraph = graph,
            parallelGroups = groups,
            blockedSubtaskIds = blocked,
            explanation = if (blocked.isEmpty()) {
                "План построен из распознанных шагов; зависимости проверены, независимые шаги сгруппированы."
            } else {
                "План отклонён: обнаружен цикл или неразрешимая зависимость."
            },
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
            """(?iu)\\b(его|её|их|этот|эту|эти|такой|результат|результаты|данные|предыдущий|предыдущие|it|them|this|that|those|result|results|above)\\b"""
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
        if (ordered.isEmpty()) return emptyList()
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
