package org.jarvis.ans100.alpha.data

/**
 * Bounded task orchestration over JARVIS' trusted, caller-supplied symbolic action space.
 *
 * The planner proposes a dependency-ordered decomposition. The executor then replays
 * each declarative state transition in an isolated fact set and checks every
 * precondition plus the final goal. It does not call tools, mutate the device,
 * establish external facts, or turn heuristic text extraction into trusted evidence.
 */
enum class LocalTaskRunStatus {
    SOLVED,
    NO_PLAN,
    DEPTH_LIMIT,
    SEARCH_LIMIT,
    EXECUTION_REJECTED,
    GOAL_NOT_VERIFIED,
}

data class LocalTaskSubtask(
    val actionId: String,
    val summary: String,
    val requiredFacts: Set<String>,
    val producedFacts: Set<String>,
    val dependsOn: List<String>,
)

data class LocalTaskStepResult(
    val index: Int,
    val actionId: String,
    val preconditionsSatisfied: Boolean,
    val factsAdded: Set<String>,
    val factsRemoved: Set<String>,
    val postState: Set<String>,
)

data class LocalTaskRunReport(
    val taskStatus: LocalTaskRunStatus,
    val subtasks: List<LocalTaskSubtask>,
    val steps: List<LocalTaskStepResult>,
    val selectedKnowledgeActionIds: List<String>,
    val initialFacts: Set<String>,
    val finalFacts: Set<String>,
    val missingGoalFacts: Set<String>,
    val exploredStates: Int,
    val verificationPassed: Boolean,
    val explanation: String,
) {
    val completedSubtaskCount: Int get() = steps.size
}

/**
 * Converts a bounded symbolic plan into explicit subtasks, executes the declared
 * transitions locally, and independently checks the resulting goal state.
 */
class LocalTaskOrchestrator(
    private val planner: LocalReasoningEngine = LocalReasoningEngine(),
) {
    fun run(problem: LocalReasoningProblem): LocalTaskRunReport {
        val plan = planner.plan(problem)
        if (plan.status != LocalReasoningStatus.SOLVED) {
            val status = when (plan.status) {
                LocalReasoningStatus.NO_PLAN -> LocalTaskRunStatus.NO_PLAN
                LocalReasoningStatus.DEPTH_LIMIT -> LocalTaskRunStatus.DEPTH_LIMIT
                LocalReasoningStatus.SEARCH_LIMIT -> LocalTaskRunStatus.SEARCH_LIMIT
                LocalReasoningStatus.SOLVED -> error("Unreachable")
            }
            return LocalTaskRunReport(
                taskStatus = status,
                subtasks = emptyList(),
                steps = emptyList(),
                selectedKnowledgeActionIds = emptyList(),
                initialFacts = problem.initialFacts.toSet(),
                finalFacts = plan.finalFacts,
                missingGoalFacts = problem.goalFacts - plan.finalFacts,
                exploredStates = plan.exploredStates,
                verificationPassed = false,
                explanation = "No executable plan was produced; no action was executed.",
            )
        }

        val actionsById = problem.actions.associateBy { it.actionId }
        val orderedActions = plan.actionIds.mapNotNull(actionsById::get)
        if (orderedActions.size != plan.actionIds.size) {
            return rejected(problem, plan, "The plan contains an unknown action.")
        }

        val subtasks = buildSubtasks(orderedActions)
        var facts = problem.initialFacts.toSet()
        val stepResults = ArrayList<LocalTaskStepResult>(orderedActions.size)

        orderedActions.forEachIndexed { index, action ->
            if (!facts.containsAll(action.preconditions)) {
                return rejected(
                    problem,
                    plan,
                    "Preconditions failed before action ${action.actionId}.",
                    subtasks,
                    stepResults,
                    facts,
                )
            }
            val before = facts
            facts = (facts - action.deleteFacts + action.addFacts).toSet()
            val expected = (before - action.deleteFacts + action.addFacts).toSet()
            if (facts != expected) {
                return rejected(
                    problem,
                    plan,
                    "State transition verification failed after action ${action.actionId}.",
                    subtasks,
                    stepResults,
                    facts,
                )
            }
            stepResults += LocalTaskStepResult(
                index = index + 1,
                actionId = action.actionId,
                preconditionsSatisfied = true,
                factsAdded = facts - before,
                factsRemoved = before - facts,
                postState = facts,
            )
        }

        val missing = problem.goalFacts - facts
        val verified = missing.isEmpty() && facts == plan.finalFacts
        return LocalTaskRunReport(
            taskStatus = if (verified) LocalTaskRunStatus.SOLVED else LocalTaskRunStatus.GOAL_NOT_VERIFIED,
            subtasks = subtasks,
            steps = stepResults,
            selectedKnowledgeActionIds = orderedActions.map { it.actionId },
            initialFacts = problem.initialFacts.toSet(),
            finalFacts = facts,
            missingGoalFacts = missing,
            exploredStates = plan.exploredStates,
            verificationPassed = verified,
            explanation = if (verified) {
                "All declared preconditions passed and the final goal state was independently replay-checked."
            } else {
                "The replayed state did not satisfy the complete goal or differed from the planner state."
            },
        )
    }

    private fun buildSubtasks(actions: List<LocalReasoningAction>): List<LocalTaskSubtask> {
        val producers = LinkedHashMap<String, String>()
        return actions.map { action ->
            val dependencies = action.preconditions.mapNotNull { producers[it] }.distinct()
            action.addFacts.forEach { fact -> producers[fact] = action.actionId }
            LocalTaskSubtask(
                actionId = action.actionId,
                summary = action.summary,
                requiredFacts = action.preconditions.toSet(),
                producedFacts = action.addFacts.toSet(),
                dependsOn = dependencies,
            )
        }
    }

    private fun rejected(
        problem: LocalReasoningProblem,
        plan: LocalReasoningResult,
        reason: String,
        subtasks: List<LocalTaskSubtask> = emptyList(),
        steps: List<LocalTaskStepResult> = emptyList(),
        facts: Set<String> = problem.initialFacts,
    ) = LocalTaskRunReport(
        taskStatus = LocalTaskRunStatus.EXECUTION_REJECTED,
        subtasks = subtasks,
        steps = steps,
        selectedKnowledgeActionIds = steps.map { it.actionId },
        initialFacts = problem.initialFacts.toSet(),
        finalFacts = facts,
        missingGoalFacts = problem.goalFacts - facts,
        exploredStates = plan.exploredStates,
        verificationPassed = false,
        explanation = reason,
    )
}
