# C17 — Bounded task decomposition and verified execution

C17 adds a small orchestration layer over JARVIS' existing LocalReasoningEngine. JarvisCore invokes the bounded runFor workflow during normal turns and includes its report in the generation context. It does not duplicate the BFS planner or claim autonomous general problem solving.

## Execution cycle

1. On a normal Android Core turn, use bounded heuristic analysis to propose focus/context/intent hints; these remain untrusted. runFor converts only the available hints into a finite LocalReasoningProblem containing fact identifiers, goals, and declarative actions. The same orchestrator API also accepts explicitly supplied structured problems.
2. Use the existing breadth-first planner to find a shortest dependency-valid action sequence within the configured depth and state budgets.
3. Convert the selected sequence into explicit subtasks. Each subtask exposes required facts, produced facts, and dependencies on earlier subtasks.
4. Replay the declarative transitions in an isolated in-memory fact set. Every action's preconditions are checked before its transition is applied.
5. Verify that the final replayed state contains every requested goal and matches the planner's final state. A missing plan, exhausted search budget, or failed precondition is not reported as success.

The report also exposes the selected action IDs as the bounded knowledge/action selection for this task.

## Safety and scope

- This is symbolic execution of caller-supplied state transitions, not execution of shell commands, browser actions, or external tools.
- Input facts and action effects are assumptions supplied to the planner; replay consistency does not prove that they are true in the outside world.
- Text parsing, memory retrieval, and semantic task decomposition are not automatically converted into trusted facts.
- There is no arbitrary natural-language task compiler, semantic retrieval planner, or independent verifier for real-world outcomes in C17. The current Core workflow is a fixed bounded template over heuristic hints.
- Search, depth, and action bounds remain enforced by LocalReasoningEngine.

## Tests and verification

LocalTaskOrchestratorTest covers a four-step dependency chain, explicit prerequisite links, refusal when no plan exists, and search-budget exhaustion. Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or physical-device result is claimed.
