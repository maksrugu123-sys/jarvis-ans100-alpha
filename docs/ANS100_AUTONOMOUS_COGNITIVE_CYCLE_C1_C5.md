# ANS-100 autonomous cognitive cycle — C1–C7

**Status:** C3 causal-candidate engine and integration authored on the experimental branch. Existing C1, C2, C4 and C5 components were audited and mapped into this cycle. New tests are authored, not run. No build, CI, APK or device benchmark was run.

This document distinguishes implemented mechanisms from capabilities that are still experimental. It does not claim general language understanding, causal discovery, or autonomous intelligence.

## C1 — activity-driven structural plasticity

Existing components:
- `ANS100ActivityDrivenStructuralPlasticity` observes concepts that actually fired and propagated through an association path.
- Repeated co-activation across distinct completed turns can propose a bounded shared association target.
- `AndroidSparseNeuronNetwork` persists the observation window and accepted grown synapses in SQLite.
- Growth limits constrain tracked pairs, total grown pairs, edges per concept and target fan-in.

**Current production setting:** `STRUCTURAL_PLASTICITY_AUTO_GROWTH_ENABLED = false` in `JarvisViewModel`. Do not enable globally until focused tests and an on-device growth/rollback experiment have been run. The code path is present but not active by default.

## C2 — persistent concept and association memory

Existing components:
- `ANS100WorkspaceConceptInputBridge` loads only user-approved concept, relation and relation-evidence records.
- Ambiguous relation endpoints and unsupported records are rejected.
- Concept IDs are assigned persistent neural input slots by the SQLite network resolver.
- Grown association synapses and their provenance are stored in the network database.
- Growth limits constrain tracked pairs, total grown pairs, edges per concept and target fan-in.
- Explicit concept-pair feedback can strengthen or weaken a complete grown pair. The SQLite feedback transaction verifies that both synapses belong to the same registered growth proposal and updates them together.
- The production feedback boundary accepts fixed `v4`, registered-grown `v5`, or mixed candidate traces. The SQLite store remains authoritative for verifying that each `v5` connection is registered and belongs to a valid two-edge pair.
- Neural hypothesis checkpoints are stored in a separate SQLite ledger.

The workspace bridge rebuilds a bounded in-memory typed graph from approved records per turn. This is durable user-approved memory, but it is not yet a self-organizing, open-ended semantic memory learner. Model-generated and inferred content are not accepted as facts.

## C3 — causal-chain hypothesis candidates

New component: `ANS100CausalHypothesisEngine`.

- Starts only from concepts activated in the current turn.
- Produces bounded candidates from two explicitly approved `CAUSES` or `ENABLES` relations.
- Does not compose `PREVENTS`, whose direction/composition semantics are not monotonic.
- The premise edges are not counted as confirmation.
- A candidate remains `UNRESOLVED` until separate direct evidence for the proposed A→C relation exists.
- Direct support, refutation and conflict are preserved separately.
- Candidates are never written back into concept memory as facts.

The workspace bridge includes these reports in the existing hypothesis comparison and ANS-owned local response path. Telemetry reports candidate counts by verification status. This is auditable graph-based hypothesis generation, not neural causal discovery.

## C4 — hypothesis generation and independent checking

Existing components:
- `ANS100NeuralAssociationDecoder` creates candidates only from actual shared association-target spikes and activated synapses.
- `ANS100NeuralHypothesisEngine` tracks reproduction/non-reproduction on later completed turns.
- `ANS100HypothesisCompetitionEngine` compares neural candidates with independently prepared memory hypotheses and preserves direction.
- The causal engine adds direct-evidence checks for composed causal candidates.

A reproduced co-activation is only a repeatable neural signal. It is not proof of semantic truth or causality. Explicit user feedback is a separate supervised signal: the SQLite learner can apply a bounded positive or negative update to the exact eligible association trace. This does not make a co-activation itself a verified fact, and no model-generated wording or implicit behavior is accepted as a reward.

**Evidence provenance is preserved end-to-end:** each support/refutation report now carries the originating `LearningSource`. Competition distinguishes `EXPLICIT_USER` assertions from `VERIFIED_TOOL` evidence; mixed-source evidence and unclassified evidence are not silently relabelled as user claims or verified facts. The workspace bridge currently imports its approved relation records as `EXPLICIT_USER`, so its support/refutation remains user assertion evidence unless a future trusted-tool ingestion path is explicitly added. `VERIFIED_TOOL` is an origin category, not a cryptographic attestation or proof of source independence; a real tool-ingestion path must bind it to trusted execution and auditable provenance. The trace exports source categories, never raw evidence references.

## C5 — integrated turn cycle

The existing `JarvisViewModel.runHybridDialoguePass` coordinates:
1. typed evidence encoding and local understanding;
2. user-approved concept activation and persistent slot resolution;
3. sparse neural execution and population telemetry;
4. neural association decoding and hypothesis lifecycle;
5. typed memory/causal candidate comparison;
6. bounded decision control and the ANS-owned local response generator;
7. trace persistence for later audits.

The current decision controller still receives typed Core-produced intent/task hints and candidate evidence. ANS-100 can constrain or force abstention in the current architecture, but the project has not yet demonstrated that the neural network independently understands arbitrary user language or owns every decision. The external-model verbalization handoff is not part of the target branch architecture. Core still supplies part of the structured input, and the ANS response generator has deterministic/neuro-symbolic paths when learned sequence output is not eligible.

## Newly authored tests

`ANS100CausalHypothesisEngineTest` covers:
- unresolved causal chain candidates do not become stored facts;
- independent direct support can support a candidate;
- direct refutation and conflicting evidence remain distinct;
- `PREVENTS` chains are not composed;
- active-start filtering and output bounds.

Additional provenance tests cover user assertions, verified-tool support/refutation, mixed-source evidence and trace export. `ANS100NeuralAssociationEligibilityContractTest` covers fixed `v4`, registered-grown `v5`, mixed candidate IDs, complete-pair bounds and rejection of unknown namespaces.

**Test state:** AUTHORED, NOT RUN.

## Required validation before activation

1. Run the new causal engine tests and existing workspace-bridge tests.
2. Run the focused ANS-100 JVM test set.
3. Run a debug compile.
4. Only after explicit approval, enable structural auto-growth in an isolated experiment and measure growth, duplicate suppression, capacity saturation, reset/restart persistence and memory use.
5. Compare held-out accuracy/coverage with and without structural growth; do not infer improvement from synapse count.

No Gradle task, test suite, CI workflow, APK/AAB build or Android device run was executed for this change package. The production structural-growth flag remains disabled.

## C6 — cross-task adaptive learning coordinator (new foundation)

New component: `ANS100AdaptiveLearningCycle`.

- Defines a shared experience contract across language, concept association, decisions, tool use, memory retrieval and future task domains.
- Routes an experience only to the learner adapter registered for that domain.
- Accepts only explicit user corrections, verified external outcomes or controlled benchmark labels. Model-generated output and implicit behavior are rejected as teaching signals.
- Validates bounded input/output sizes and finite non-zero rewards.
- Suppresses repeated experience IDs using a bounded 2,048-entry ledger restored from Android SharedPreferences; IDs are committed after the learner returns successfully. A storage failure after model-weight persistence can still leave a narrow duplicate-retry window because the model snapshot and ID ledger are separate stores.
- `ANS100SequenceLanguageLearnerAdapter` routes explicit corrections and verified outcomes into the existing persisted recurrent text decoder via its established feedback trainer. It does not accept controlled benchmark labels.
- `ANS100NeuralAssociationLearnerAdapter` routes explicit concept-pair ratings through the same cycle into the SQLite-backed association feedback transaction. The transaction remains authoritative for eligibility validation, feedback-event idempotency and bounded synaptic updates; ordinary co-activation is not treated as a teaching label.
- `ANS100CrossTaskRepresentationBridge` introduces a bounded, provenance-gated transfer-candidate contract. It requires a compatible shared representation-space ID, different source/target domains, finite bounded vectors, verified or explicit provenance and a minimum quality threshold. It rejects generated/implicit representations and duplicate proposals. It does not yet write target weights or memory; target-domain adapters and held-out transfer validation are still required.
- The Android ViewModel wires this adapter into the live ANS training screen's explicit correction action. The correction passes through the shared cycle; repeated prompt/correction pairs receive stable SHA-256 IDs. Ordinary chat messages and generated answers are not silently treated as labels.
- Does not itself create cross-domain transfer or merge model weights. Other domains still need their own adapters and durable storage.

This is an orchestration foundation, not evidence that all task domains are already connected or that JARVIS adapts to arbitrary tasks. The Android UI now routes explicit language corrections and explicit neural concept-pair ratings through the shared cycle. Decision, tool-use and memory-retrieval domains still need adapters. Cross-task representation transfer currently stops at a validated proposal; no target learner consumes transferred vectors yet, and no positive transfer benefit has been demonstrated. The persisted ID ledger improves restart deduplication but is not a transactional exactly-once guarantee across the separate model and preference stores.

### C6 tests authored

`ANS100AdaptiveLearningCycleTest` covers trusted routing, rejection of self-generated/implicit feedback, duplicate suppression, restored-ID deduplication, missing adapters and retry after a learner failure. `ANS100SequenceLanguageLearnerAdapterTest` covers routing a user correction into persisted decoder fine-tuning and rejection of unsupported benchmark updates. `ANS100NeuralAssociationLearnerAdapterTest` covers explicit positive/negative ratings, no-op updates, rejection of production benchmark labels, candidate validation and shared-cycle deduplication. `ANS100CrossTaskRepresentationBridgeTest` covers provenance, representation-space compatibility, quality, domain separation, duplicate suppression and vector validation.

**Test state:** AUTHORED, NOT RUN. No Gradle build, JVM test suite, CI run, APK or device verification was performed for C6.


## C7 — shared cross-domain representation space (new foundation)

New component: `ANS100SharedRepresentation` and `ANS100SharedRepresentationEncoder`.

- Defines the versioned feature space `ans100.lexical-hash.v1.64`, with 64 normalized dimensions.
- Encodes normalized token unigrams, adjacent-token bigrams and character trigrams using deterministic signed feature hashing. Language text, neural association labels and decision summaries can therefore be represented in the same coordinate space.
- Provides domain adapters for `ANS100TrainableLanguageModule`, `ANS100NeuralAssociationDecoder.Candidate` and `ANS100Decision`. Each representation retains its source domain, evidence reference and evidence provenance.
- The representation ID is deterministic for the version, domain, evidence reference and normalized text. The vector itself is domain-independent for identical normalized text.
- The `quality` field currently indicates successful bounded feature encoding, not semantic correctness, confidence or probability.
- This is a shared lexical feature basis, not a trained semantic embedding. Hash collisions are possible, and similar meanings expressed with different words are not guaranteed to be close in this space.
- The domain adapters expose representation creation. The target-side index and its live Android dialogue integration are described in C8 below. The feature space remains lexical hashing rather than a trained semantic embedding; nearest-neighbour similarity is not semantic confidence or a verified fact.

### C7 tests authored

`ANS100SharedRepresentationTest` covers common-space dimensions and deterministic feature values across task domains, accepted trusted transfer proposals, rejection of generated provenance, Unicode normalization and empty-input rejection. `ANS100TransferredRepresentationIndexTest` covers actual target-side acceptance, retrieval, similarity ordering, duplicate suppression, domain/space validation and bounded eviction.

**Test state:** AUTHORED, NOT RUN. The new representation code and tests have not been compiled or executed. No measured improvement on held-out tasks is claimed.


## C8 — target-side representation consumption (new, experimental)

New component: `ANS100TransferredRepresentationIndex`.

- A target-domain index accepts only `TransferCandidate` values produced by the existing provenance/space/quality gate.
- It enforces its configured target domain, exact V1 feature-space ID, 64 dimensions, finite bounded values and a minimum quality of 0.75.
- It stores a bounded set of immutable vectors, rejects duplicate representation IDs and evicts the oldest entry at capacity.
- The Android ViewModel persists this index in a dedicated app-private SharedPreferences namespace (jarvis_transferred_decision_v1), separate from user memory exports/imports, conversation storage and model-weight checkpoints. Only bounded candidate fields are serialized; the index restores at most 256 newest rows and revalidates every row's domain, provenance, feature space, dimensions, values, content and quality. Malformed or invalid rows are skipped independently.
- A successful insertion is synchronously committed before accept returns. If the preference commit fails, the in-memory insertion is rolled back and the error propagates. Duplicate inserts do not trigger another write.
- A target task can query nearest transferred vectors using cosine similarity. The score is a lexical-feature similarity only; it is not semantic confidence, truth or proof that transfer improves a task.
- This establishes a concrete target-side consumer and retrieval API. The Android ViewModel shares one DECISION index between the correction coordinator and response generator. Only successfully applied explicit language corrections are encoded and offered through the provenance/space gate. On later question/explanation turns, the generator encodes the new prompt, retrieves up to two close examples and labels them as prior corrections rather than facts. The target index now survives Android process restarts on the same device. This is a local cache of approved correction examples, not user workspace memory, a cloud-synced store or a model-weight checkpoint; clearing app data removes it. It does not change decoder/neuron weights. No autonomous cross-task transfer is claimed.

### C8 tests authored

`ANS100TransferredRepresentationIndexTest` verifies that an approved candidate is stored and retrieved by the target index, that duplicates and incompatible target/space values are rejected, that nearest-match ordering works, and that capacity eviction is bounded. `ANS100CrossTaskLiveDialogueIntegrationTest` verifies the live correction-to-index-to-response path and confirms that unapplied corrections are not transferred.

**Test state:** AUTHORED, NOT RUN. Index tests now also cover snapshot restoration, duplicate suppression after recreation, trust revalidation and rollback on persistence failure. No Gradle compile, JVM test suite, CI workflow or device run was performed for C7/C8.


### Live dialogue integration details

- `LocalConversationCoordinator.learnExplicitLanguageCorrection` and `correctLatestAnswer` first submit explicit feedback to the LANGUAGE learner. Only a result with `learningApplied=true` is considered for transfer.
- The accepted source payload contains a bounded pair of original prompt and corrected continuation. The bridge validates provenance and the shared feature-space ID before the DECISION index accepts it.
- `ANS100NeuralResponseGenerator` queries that index on each normal prompt. For question/explanation replies, retrieved correction examples are shown as examples only; they are not promoted to approved workspace facts, training labels or action instructions.
- The transfer index is persisted locally in the dedicated app-private store described above. It remains separate from the user's exportable workspace memory and from neural model weights.


## C9 — transfer applicability and outcome evaluation (experimental)

New component: `ANS100TransferApplicabilityEvaluator`.

- Retrieval and use are now separate stages. The response generator may retrieve a wider candidate set, but transferred examples are inserted into the response context only for `question` and `explanation` intents.
- Each candidate is checked against the requested target domain, trusted provenance, supported task intent and a minimum lexical cosine similarity of 0.38.
- The applicability score combines lexical similarity (70%), encoding-quality metadata (20%) and provenance class (10%). It is a routing heuristic, not a probability that the example is true or that the resulting answer is correct.
- Only up to two candidates that pass the gate are included, and they remain explicitly labelled as prior corrected examples rather than facts, instructions or training labels.
- A bounded outcome ledger can accept feedback only from `VERIFIED_EXTERNAL_OUTCOME`, with finite reward in [-1, 1] and a unique evidence reference. Model-generated output and implicit behavior are rejected. After at least three verified outcomes, the observed average reliability can reduce or block future applicability; repeated evidence references are deduplicated.
- Outcome records are now restored from a dedicated app-private SharedPreferences journal (`jarvis_transfer_outcomes_v1`), bounded to 512 representation histories × 32 outcomes each. Each row is revalidated on restore; malformed rows are skipped. Writes are synchronous and transactional from the evaluator's perspective: if persistence fails, the in-memory update is rolled back. This journal is separate from transferred example vectors, user workspace memory and model weights.
- The response generator uses the persisted applicability evaluator. Verified outcome reliability changes whether a candidate example is admitted to the response context, which is a bounded strategy-selection adjustment; it does not automatically update neural weights. A nearest example remains supporting context only.
- Each completed response trace now records the exact transferred representation IDs whose example text was admitted to that response context. If the learned recurrent decoder returns early without using transferred examples, the trace records an empty ID list. This is provenance for later correlation, not evidence that the examples caused a correct result.
- `recordVerifiedOutcome` is a typed ingestion boundary requiring `VERIFIED_EXTERNAL_OUTCOME`, bounded reward and a unique evidence reference. The evaluator also supports atomic multi-example recording: all IDs from one response receive the same verified task evidence together, and persistence failure rolls back the complete batch.
- New component: `ANS100TransferOutcomeAttribution`. It can bind a task ID to the exact representation IDs from a response trace, reject empty/invalid/duplicate bindings, enforce same-task matching, require an injected `IndependentVerifier` to return a matching verified record, and pass the result to the evaluator as one atomic batch. Unverified results, mismatched task IDs, mismatched evidence/reward and duplicate evidence cannot update reliability. Pending bindings are bounded, held in memory only (not restored after process restart), and remain available if outcome persistence throws.
- **Partial Android correlation is now wired; independent verification is still NOT WIRED.** Every ordinary local response-engine turn is assigned a unique `conversation-...` task ID. `ANS100NeuralResponseGenerator` exposes the exact transferred representation IDs from its latest trace, `JarvisCore.sendForTask` captures them atomically with the generated exchange, and `LocalConversationCoordinator` binds those IDs to that same task ID in `ANS100TransferOutcomeAttribution`. The ViewModel retains the task ID only when a non-empty trace was actually bound and exposes a typed ingestion method that requires an injected `IndependentVerifier`. Command turns, learned-decoder turns that did not use transferred examples, and external-search replies do not inherit stale trace IDs. Pending bindings remain in-memory only and are bounded; they are lost on process restart.
- **Controlled benchmark verifier added; production task verifier is still NOT WIRED.** `ANS100ControlledBenchmarkVerifier` builds a bounded catalogue from explicitly supplied structured benchmark facts/queries, computes each reference answer with the separate rule-based `ANS100StructuredEvidenceVerifier`, and compares the submitted `RawTaskOutcome.observedAnswer` with that expected answer. It derives reward (+1 correct, -1 incorrect), rejects caller-selected reward mismatches, unknown/tampered case references and blank answers. The evidence reference includes a SHA-256 digest of the registered input. This is a finite benchmark oracle, not a verifier for arbitrary user tasks or real-world claims, and it is now connected to the isolated Android controlled benchmark runner described in C10; it is not used to verify ordinary chat or arbitrary real-world tasks.
- **There is still no production task `IndependentVerifier`.** The current Android Task Loop only exposes a read-only `memory.search` action. Its successful execution proves that the search action ran and returned a validated response; it does not establish whether a particular transferred correction improved the task. The repository also contains a separate Python `JARVISTaskLoop` with structured observed-fact snapshots and goal-verification logic, but that runtime is not connected to the Android response generator or its transfer trace IDs; it cannot safely serve as the missing verifier without an explicit cross-runtime task/trace/result contract. Therefore no runtime task outcomes are yet being automatically learned from. Do not treat raw tool status or a successful memory lookup as verified task quality.



### C9 controlled benchmark verification

- New component: `ANS100ControlledBenchmarkVerifier`. It accepts a bounded catalogue of explicitly registered structured benchmark cases; the parser validates each fact/query, and the separate deterministic `ANS100StructuredEvidenceVerifier` computes the expected answer without consulting the neural response.
- The verifier compares the actual submitted answer (`RawTaskOutcome.observedAnswer`) with the trusted expected answer. It derives +1 for a match and -1 for a mismatch, rejects reward spoofing, unregistered cases, modified evidence references and blank answers. Evidence references include a SHA-256 digest of the registered structured input.
- This verifies only exact answers to registered synthetic/controlled cases. It does not establish truth for arbitrary natural-language responses or real-world tasks. It is not automatically invoked for ordinary chat. It is now invoked by the fixed controlled benchmark UI described in C10.
- Tests authored for positive and negative outcomes, tampering, reward spoofing and same-task transfer attribution.

### C9 tests authored

`ANS100TransferApplicabilityEvaluatorTest` covers supported task gating, wrong target domain, low lexical relevance, rejection of generated feedback, reliability reduction after repeated verified failures and outcome-evidence deduplication.

Additional tests cover outcome restoration after evaluator recreation, malformed-row rejection, rollback when persistence fails, atomic multi-example outcome recording, same-task attribution, rejection of unverified/mismatched results and retry after persistence failure. `ANS100TaskScopedResponseIntegrationTest` additionally covers Android response-trace capture, same-task outcome binding, cross-task rejection, empty traces and stale command-trace isolation.

**Test state:** AUTHORED, NOT RUN. No Gradle compile, JVM test suite, CI workflow, Android build or device run was performed for C9.


## C10 — isolated Android controlled benchmark runner

New component: `ANS100ControlledBenchmarkRunner`.

- The Android Training screen now has a **«Запустить контрольные задачи»** action that runs six fixed, in-app structured cases: direct positive evidence, direct negative evidence, unknown evidence, conflicting evidence, a two-hop directed path and a missing path.
- Each case is sent to `LocalConversationCoordinator.generateIsolatedForTask`, which calls the same configured production `LocalResponseEngine` used by normal JARVIS dialogue. It does not insert benchmark exchanges into the user's conversation history or semantic memory, and it gives the generator an empty chat context so cases do not leak answers into later cases.
- The independent expected answer is calculated from the registered structured facts by `ANS100StructuredEvidenceVerifier`. The expected answer is never passed to the response generator. The generated output is accepted only if it is exactly one canonical label; verbose explanations are not heuristically reduced to a label and receive no credit.
- The runner checks that each prompt's SHA-256 reference exactly matches the corresponding verifier catalogue entry. A task ID is unique per run and case. A generation failure is reported for that case without aborting the rest of the batch.
- If the exact generation trace contains transferred correction examples and the attribution binding succeeds, the strict benchmark result (+1 or -1) is submitted through the same-task `ANS100TransferOutcomeAttribution` path. If no transferred example was used, no transfer feedback is recorded. No generated answer is treated as its own training label.
- **Scope limitation:** this first runner records verified reliability feedback for transferred examples; it does not directly train the recurrent language decoder or prove that a transfer caused the answer. The six cases test only a narrow structured evidence grammar, not general conversation ability or real-world truth.
- Added runner tests cover oracle/catalogue alignment, exact-output enforcement, failure isolation and the requirement for a bound transferred-example trace before feedback is recorded.

**Test state:** AUTHORED, NOT RUN. No Gradle compile, JVM tests, Android build or device run has been performed for C10.


## C11 — verified benchmark supervision with a held-out split

The controlled runner now separates two fixed catalogues:

- **Training split:** four registered cases with separate case IDs and evidence digests.
- **Held-out evaluation split:** the original six cases; these are not passed to the language learner during this run.

For each training case, JARVIS first generates an answer through the isolated production response engine. The independent structured verifier then checks the observed answer and derives the reward. Only a verifier-accepted outcome is allowed to call the adaptive learning cycle with the oracle's expected label and `VERIFIED_EXTERNAL_OUTCOME` provenance. The language adapter fine-tunes the persisted ANS sequence decoder; it never learns from its own output without oracle validation. Before fine-tuning, the structured input is reduced to a compact fact/query representation that fits the decoder's 64-token context budget. Unknown prompt pieces are mapped to the existing UNK input token, while target-label pieces must already exist in the trained vocabulary; unrepresentable targets are rejected. Stable evidence-derived experience IDs prevent the same fixed case from being applied repeatedly after app restarts.

The runner first measures a held-out baseline with transfer-feedback writes disabled, then runs the training split, then measures the same held-out catalogue again. It reports the before/after exact-match counts and delta. The held-out answers are not used as language training labels. Transfer reliability feedback remains separately gated by exact task/trace attribution. The baseline uses distinct task IDs and does not write transfer outcomes; its task-trace bindings are bounded by the existing pending-attribution capacity.

**Important limits:** the training split is small and fixed, so repeated runs are not evidence of broad generalization. The held-out split is also a narrow structured grammar, not natural-language understanding. The ANS sequence decoder is updated, but this does not guarantee that every response path uses its output or that overall JARVIS accuracy improves. The in-app before/after comparison is a small diagnostic of the combined adaptive response pipeline, not a causal measurement of decoder weights alone: verified training outcomes can also update transfer-example reliability used by later responses. It is not statistical proof; a real improvement claim still requires larger unseen sets, repeated controlled trials, an ablation that disables transfer retrieval, and checks for regression across other task families.

**Test state:** new C11 tests are AUTHORED, NOT RUN. No Gradle compile, JVM tests, Android build or device run has been performed.


## C12 — deterministic expansion of the controlled training catalogue

- Added `ANS100ControlledBenchmarkCaseFactory`, versioned as `v2`. It deterministically generates positive, negative, unknown and conflicting-evidence cases from a bounded seed and case count. Each generated case has a unique versioned ID and structured input; no user-supplied text can redefine the oracle.
- The Android controlled benchmark now uses the factory's default 32-case training set (eight cases per family) instead of the four hand-written training examples. The original six evaluation cases remain fixed and separate. The combined catalogue stays below the verifier's 256-case limit.
- The seed, generator version and size are explicit, so the exact training catalogue can be reproduced. This first expansion does not yet rotate/persist seeds between runs; repeated launches use the same generated catalogue, while evidence-derived experience IDs continue to prevent duplicate learning. A future curriculum stage should persist a bounded seed schedule and add a second, separately held-out evaluation catalogue before claiming broader generalization.
- Tests authored for deterministic generation, bounded size, unique IDs/inputs, oracle compatibility and no overlap with the held-out evaluation catalogue.

**Test state:** AUTHORED, NOT RUN. No Gradle compile, JVM tests, Android build or device run has been performed for C12.


## C13 — persisted curriculum cursor for new training batches

- Added `ANS100ControlledBenchmarkCurriculum`, a bounded deterministic cursor over seeds 38..9999. The cursor begins at seed 37. If that first C12 batch was already trained before this checkpoint existed, the adaptive cycle's persisted experience IDs deduplicate it; otherwise it is still available for its first training pass.
- Android stores only the next seed and completed-batch count in a dedicated app-private SharedPreferences namespace. This checkpoint is separate from user memory, transferred examples, adaptive experience IDs and model weights.
- A batch advances only when every generated case was independently verified by the registered structured oracle. If generation or verification fails for any case, the cursor remains on the same seed; already-applied experiences are still protected by the adaptive cycle's persisted deduplication IDs, so a retry does not intentionally train them twice.
- The checkpoint is written synchronously with `commit()`. If persistence fails, the run reports an error and the seed is not reported as advanced. When seed 9999 completes, the curriculum enters an explicit exhausted state instead of wrapping around and reusing old IDs.
- The six held-out evaluation cases remain fixed and separate from every generated training batch. This is a finite curriculum of up to 9,963 generated batches, not unbounded learning; a future generator version is required after exhaustion.
- Tests authored for successful advancement, retry on partial verification, wrong-seed rejection, exhaustion and malformed checkpoint recovery.

**Test state:** AUTHORED, NOT RUN. No Gradle compile, JVM tests, Android build or device run has been performed for C13.


## C14 — curriculum адаптации к измеренным слабым навыкам

- Генератор C12 теперь умеет создавать задачи отдельно по четырём семействам: POSITIVE, NEGATIVE, UNKNOWN и CONFLICT.
- Обучающий runner учитывает семейство только после проверки результата независимым benchmark oracle. Для каждого семейства сохраняются число подтверждённых попыток и число точных совпадений; сбои генерации и непроверенные результаты не считаются доказательством навыка.
- ANS100WeaknessAdaptiveCurriculum сохраняет минимальную квоту по два примера для каждого семейства. После минимум четырёх подтверждённых примеров выбирает семейство с самой низкой накопленной точностью и добавляет ему ещё четыре примера на следующий пакет.
- Статистика слабых сторон хранится в отдельном SharedPreferences вместе с курсором seed и записывается только при полном подтверждении пакета. Частичный пакет не двигает курсор и не меняет статистику.
- Выбор слабого семейства основан на проверенных точных совпадениях, а не на самооценке модели. Это измерение ограничено четырьмя синтетическими типами задач; оно не является универсальной диагностикой способностей или общим самосознанием.
- Тесты C14 добавлены, но пока не запускались. Gradle/JVM tests, Android build и device run не подтверждены.
