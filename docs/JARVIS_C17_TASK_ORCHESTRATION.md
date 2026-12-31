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


## C17.1 — Request-driven candidate decomposition

`LocalTaskRequestDecomposer` now reads the original bounded user message (up to 2,000 characters) and extracts candidate objectives from explicit sequential markers, semicolons, and coordinated action verbs. It classifies common Russian/English verbs into a small operation taxonomy (search, explain, compare, create, fix, verify, plan, summarize, analyze, calculate, unknown), preserves source offsets, links sequential subtasks, and caps the plan at six items by default.

The resulting decomposition is attached to `LocalTaskRunReport.requestDecomposition` and included in the analysis context before answer generation. It is explicitly labelled as lexical analysis and not as completed work.

### Limits

- This is not a semantic task planner or a general natural-language parser.
- Only recognized verb forms and connectors are split reliably; other wording can remain a single `UNKNOWN` objective.
- Dependency links currently follow the order expressed in the request; they are not inferred from domain knowledge.
- These candidate steps are not executed by C17.1. The existing symbolic planner still runs its separate bounded Core workflow.
- No real-world facts, tool permissions, or task success are inferred from the extracted text.


## C17.2 — Dependency-aware approved-memory context

`LocalTaskMemoryContextBuilder` now performs bounded workspace-memory retrieval separately for each request-derived subtask. It uses the existing Core retrieval policy, so only user-approved active records are eligible; unapproved and superseded records are excluded. Each dependent subtask inherits the selected memory context of its declared prerequisites and adds its own matches, with a bounded per-step memory count.

The resulting context is attached to `LocalUnderstanding` and passed to the response engine. The response context includes each subtask's objective, prerequisite objectives, and selected memory snippets. The overall memory list supplied to engines that support workspace memory is expanded with these per-step matches.

### Limits

- This is lexical retrieval over approved memory, not semantic understanding or proof that a recalled statement is true.
- Dependency inheritance carries context and memory records, not generated outputs. No previous-step result exists yet, so the prompt explicitly says not to invent one.
- C17.2 does not execute arbitrary extracted search/fix/verify operations or call external tools.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.3 — Bounded subtask execution and verified result handoff

LocalTaskMemoryContextBuilder now runs a small operation dispatcher in decomposed order and records a result for each candidate step. Supported local operations are deliberately narrow:

- SEARCH: retrieve matching user-approved active workspace memories and verify their eligibility.
- ANALYZE: extract bounded lexical terms from the step's own objective.
- SUMMARIZE: combine verified dependency outputs with approved memory context.
- VERIFY: check that every declared prerequisite has a result and that each prerequisite passed its local check.

A step result records its status, bounded output, evidence memory IDs, dependency result IDs, and a verification note. Only locally verified results are handed to dependent steps. Unsupported operations such as arbitrary FIX, CREATE, EXPLAIN, COMPARE, and CALCULATE remain explicitly UNSUPPORTED; a dependent verification step fails closed instead of treating them as completed. Results and checks are included in the response-generation context.

### Limits

- COMPLETED_VERIFIED means the narrow local operation passed its stated structural/eligibility check. It does not prove that retrieved memory is true or that an external project/file/device was changed.
- ANALYZE is lexical token extraction, not semantic analysis. SUMMARIZE combines available text; it is not a fact-checking summarizer.
- VERIFY checks dependency result presence/status, not arbitrary real-world correctness.
- The system does not execute shell, browser, repository, or device actions from extracted natural language.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.4 — Capability-based executor routing

A deterministic LocalTaskExecutorRouter selects an explicitly available executor for each decomposed step and records that choice in the step result:

- SEARCH → approved workspace-memory retrieval.
- ANALYZE → telemetry context from the current request's already-completed neural pass when available; otherwise a bounded lexical analyzer. The neural path reuses parent-request telemetry and does not rerun the network for each subtask.
- CALCULATE → a bounded local arithmetic parser supporting parentheses and basic arithmetic; it has no eval, scripting, reflection, or process execution.
- SUMMARIZE → combines verified prerequisite outputs with approved active memory.
- VERIFY → checks dependency result presence and local verification status.
- Other operations → UNSUPPORTED until a dedicated safe executor is registered.

The selected executor is included in each result. The arithmetic parser rejects malformed expressions, division by zero, non-finite results, and values outside its numeric bound. No external tools, shell commands, browser actions, repository edits, or device mutations are triggered by natural-language task text.

### Limits

- Neural telemetry describes the original user request, not a fresh independent neural inference for every subtask.
- The lexical fallback is token extraction, not semantic reasoning.
- Local calculation is a deliberately small arithmetic capability, not a general code interpreter.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.

 
## C17.5 — Multi-executor composition, retry, and conflict flags

The task runner can now select more than one bounded executor for analysis. When neural telemetry is available, ANALYZE runs both the parent-request neural telemetry adapter and the lexical analyzer, then combines their outputs while preserving the executor identities. If the neural telemetry reports an exhausted processing budget, the lexical analyzer is used as a fallback and the failed attempt is counted.

Each task result now records the selected executor list, retry count, and a conflict flag. A small reconciler flags only explicit opposite binary markers (ДА/НЕТ, YES/NO, TRUE/FALSE, подтверждено/опровергнуто) across independent outputs. It does not claim to detect arbitrary semantic contradictions. Conflicted results are not passed as verified dependencies.

### Limits

- The neural adapter reuses telemetry from the original user request; it does not rerun the neural network per subtask.
- Neural telemetry and lexical token extraction are different evidence types, not two independent answers to the underlying factual question.
- Retry is currently implemented for exhausted neural-analysis telemetry, with lexical analysis as the alternate method.
- Conflict detection is intentionally narrow and catches only explicit binary polarity markers.
- Tests are authored, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.6 — Adaptive dependency planning and recovery

A new `LocalTaskAdaptivePlanner` converts the bounded lexical decomposition into a validated dependency graph (DAG), performs deterministic topological ordering, and groups independent information-gathering/calculation steps into logical parallel layers. Synthesis, comparison, and verification wait for prerequisite steps. Pronoun/reference cues conservatively restore dependencies on earlier steps. The planner validates the decomposer's incoming graph for cycles, self-dependencies, and unknown step IDs before refining its sequence-only edges.

`LocalTaskMemoryContextBuilder` now executes steps in the planner's order and carries only declared prerequisite context/results. It includes the plan revision, dependency groups, and rationale in the generation context. If a step fails, it produces a recovery plan: completed work is preserved, descendants that depend on failed work are blocked, and unrelated pending steps remain eligible.

### Limits

- This is a deterministic bounded heuristic planner, not a learned general-purpose planner or semantic theorem prover.
- The current executor processes the plan in deterministic order; parallel groups describe independent work but are not yet run concurrently.
- Recovery currently reports the safe remaining work graph; it does not autonomously invent a new operation or execute an external repair.
- All plan nodes originate from the user's decomposed request. The planner does not invent trusted facts or grant tools access.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.7 — Bounded parallel execution and result reconciliation

`LocalTaskParallelBatchRunner` now executes each dependency-ready plan layer on a fixed worker pool (default maximum: two concurrent subtasks; configurable hard range: one to four). Results are joined and published in deterministic input order before the next dependency layer starts. The executor records the observed peak concurrency and includes both the configured budget and observed value in the model context.

Workspace-memory retrieval is prepared before worker dispatch so the shared memory callback is not accessed concurrently. Only local subtask execution is parallelized. A step whose prerequisite did not pass local verification is blocked rather than dispatched. Exceptions are converted into failed step results and cannot become verified dependency evidence. The following layer receives only verified results from the completed prior layer. Existing bounded executor selection, output limits, explicit polarity-conflict checks, and recovery planning remain in force.

A dedicated runner test uses a synchronization barrier to prove that two independent jobs overlap on separate workers, verifies stable result ordering, checks the concurrency cap, and covers an empty batch. An orchestration integration test checks that independent SEARCH/ANALYZE work forms one batch and VERIFY waits until both results are joined.

### Limits

- This is real bounded thread-level concurrency for the registered local executors, not parallel natural-language reasoning by independent neural models.
- Memory retrieval remains sequential; neural telemetry is reused from the parent request and is not recomputed per subtask.
- The configured worker cap is a coarse task-count budget, not CPU-time, memory, thermal, or battery-aware scheduling.
- Result reconciliation still detects only explicit opposite binary markers; it does not detect general semantic contradictions or establish external truth.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.8 — Executor quality telemetry and adaptive resource budget

LocalTaskExecutorPerformanceTracker records a bounded process-local profile per registered executor: attempt count, locally verified completion count, failure count, and exponentially smoothed execution latency. The router can rank available fallback candidates using a weighted heuristic (80% observed local success rate, 20% latency score). ANALYZE deliberately keeps all available evidence paths and combines them rather than selecting only the fastest one.

LocalTaskAdaptiveResourcePolicy starts with a conservative two-worker budget (or the configured maximum when lower), contracts immediately to one worker after a failed dependency-ready batch, then expands gradually after repeated fully successful batches. The configured maximum remains one to four. The context reports current budget and per-executor measurements. The tracker stores no task text, prompts, memory contents, or generated answers, and is recreated for each local context build.

### Limits

- Executor "success" means only that the registered local operation passed its existing local status checks. It is not a measure of factual accuracy or semantic answer quality.
- The score is a routing heuristic, not a calibrated probability. With the current narrow executor catalogue most operations have only one candidate; historical ranking mainly prepares the fallback mechanism for future alternatives.
- Performance history and adaptive budget are process-local and per task-context build; they are not persisted across app restarts or learned as neural weights.
- Resource allocation is based on task outcomes and latency only; it does not inspect CPU load, RAM, battery, thermal state, or Android lifecycle pressure.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.9 — Cross-turn executor strategy memory and failure recovery

The executor outcome tracker is now shared by task-context builders for the lifetime of the Android process, so later turns can reuse aggregate experience instead of starting with an empty profile on every message. It stores only bounded counters and smoothed latency per known executor; prompts, task text, memory contents, and generated outputs are never retained.

The strategy ranker also tracks consecutive local failures. Repeated failures temporarily demote that executor when alternatives exist; a subsequent locally successful run clears the failure streak while preserving the aggregate history. ANALYZE continues to combine all available evidence paths and is not reduced to a single fastest strategy.

### Limits

- This is process-lifetime heuristic strategy adaptation, not persistent learning across app restarts and not neural-weight training.
- A recorded success means only that the local executor passed its existing structural/status check; it does not establish factual correctness or user satisfaction.
- The current executor catalogue remains narrow and most operations still have only one candidate, so strategy selection changes only where alternatives are actually available.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.10 — Operation-aware strategy evaluation and rollback

Executor history is now partitioned by the task operation as well as executor identity. A successful ANALYZE attempt therefore does not inflate the SEARCH strategy score. Each operation/executor pair keeps a bounded recent outcome window and an earlier comparison window, alongside lifetime aggregate counts and smoothed latency.

The ranker compares recent success with the earlier window. When enough observations exist and recent outcomes are degrading, it temporarily falls back to the long-run score rather than promoting or demoting a strategy based on a short noisy streak. Otherwise, sufficiently populated recent results contribute to ranking. Repeated consecutive failures still apply an additional temporary penalty. Individual fallback attempts are attributed separately, so a failed primary executor is not credited with the backup executor's success.

The strategy report now includes operation, recent success rate, and trend (INSUFFICIENT_DATA, IMPROVING, DEGRADING, STABLE).

### Limits

- This compares local executor completion outcomes, not factual correctness, semantic answer quality, or user satisfaction.
- Current task execution offers few genuine alternative executors; the ranking affects only operations where multiple alternatives are registered. ANALYZE continues combining its available evidence paths.
- Rollback means reverting to the long-run heuristic score when recent results degrade. It does not roll back neural weights, model parameters, or application data.
- History remains process-local and is lost when the Android process restarts.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.11 — Bounded strategy proposals and held-out experiments

JARVIS can now create metadata-only proposals for alternative strategies using the existing registered executor catalogue. A proposal names one operation and one already-registered executor; it does not generate executable code, create a new capability, or invoke an external tool.

The experiment evaluator compares baseline and candidate outcomes on the same held-out task IDs. Only distinct trials marked as independently verified count. A candidate is promoted for the current process only when it has at least the configured minimum number of verified paired trials and exceeds the baseline by the configured improvement margin. If a previously promoted candidate later underperforms the baseline, the preference is removed and routing falls back to the baseline. Insufficient or neutral evidence never promotes a candidate.

### Limits

- This is an experiment/evaluation primitive, not autonomous invention of new algorithms. Candidate executors must already exist in the fixed allowlist.
- The independent-verification flag is a trust boundary: production callers must set it only after an independent oracle has checked the exact paired task. This component does not itself supply that oracle.
- Promotion state is process-local and currently not connected to the normal executor router or persisted across restarts. It is not yet a live self-improving strategy loop.
- Results compare executor success on controlled task trials, not broad semantic quality or real-world correctness.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.12 — Persisted strategy preferences and live routing

The strategy experiment registry now accepts a persistence callback and restores previously promoted operation/executor preferences. Android stores only the bounded operation-to-registered-executor mapping in a dedicated SharedPreferences record; prompts, memory text, generated answers, and benchmark payloads are not stored there. A failed preference write rolls back the in-memory promotion rather than publishing an unpersisted choice.

The task executor router now applies a promoted preference only when that executor is already present in the operation's registered candidate list. Other candidates remain available as fallbacks. ANALYZE continues running its available evidence paths; preference ordering does not suppress the lexical/neural combination.

### Limits

- C17.12 connects persistence and routing, but does not yet autonomously launch paired candidate experiments from ordinary user tasks.
- The independent verifier remains mandatory. Existing controlled benchmark oracles verify the supported structured benchmark labels, but they do not independently score arbitrary SEARCH, SUMMARIZE, or other executor outputs.
- The executor catalogue still has few genuine alternatives. Promotion affects only operations with multiple registered candidates and a completed trusted experiment.
- Persisted preferences are not model weights or proof of general intelligence; they are small routing hints. Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.


## C17.13 — Oracle-gated paired strategy trial harness

LocalTaskStrategyExperimentHarness adds a bounded execution boundary around the C17.11/C17.12 experiment evaluator. For each held-out case it passes the same task ID and input to the baseline and candidate, then asks a separate oracle to score both outputs. Only pairs with two non-null oracle verdicts are submitted as independently verified trials. A valid oracle verdict can be either true or false: a false verdict is evidence that the executor failed the case, not missing evidence.

The harness rejects duplicate task IDs, blank inputs, oversized batches, and candidates that are not present in the supplied registered-executor allowlist. Execution or oracle exceptions and unscorable outputs are excluded from the paired evidence count. The existing evaluator still enforces the minimum evidence count and improvement margin before promotion, and the persisted router preference remains limited to already-registered executors.

### Limits

- This is a reusable paired-trial harness, not a fully autonomous experiment loop. A caller must still supply real baseline/candidate executor implementations, a held-out task set, and an independent oracle.
- The oracle callback is a trusted integration boundary; the harness cannot prove that a supplied callback is genuinely independent or correct.
- The current structured benchmark verifier checks only its finite registered answer catalogue. It is not used to score arbitrary SEARCH, SUMMARIZE, ANALYZE, or other local executor outputs.
- No new executor capability or algorithm is generated. The harness does not run automatically during ordinary user conversations.
- Tests are AUTHORED, NOT RUN. No Gradle build, CI, APK, or device verification is claimed.
