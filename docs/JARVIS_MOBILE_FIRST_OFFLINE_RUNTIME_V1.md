# JARVIS Mobile-First Offline Runtime V1

**Status:** architecture decision / implementation contract  
**Date:** 2026-11-14  
**Target:** first usable JARVIS running on the user's Android phone  
**Default operating mode:** local-first and offline-capable

## 1. Decision

The first usable JARVIS is an Android application whose essential capabilities do not require a network connection or a separately running Termux process.

The app must be able to start, accept text, maintain local conversation state, retrieve saved memories, execute bounded local reasoning/task steps, and return a response while the device is in airplane mode. Voice is a later local capability and must not be presented as available until offline speech components are actually integrated and verified.

Network access is an optional extension for explicitly requested remote capabilities. It is not a dependency of the core conversation path.

## 2. Product boundary

The initial mobile product is not required to reproduce the capabilities of a large cloud language model. It must provide a dependable, measurable local assistant foundation.

The 64 MiB target applies only to a deliberately small/compact neural core profile, not to the entire Android app, recurrent decoder checkpoint, conversation history, indexes, or operating-system overhead. Total process memory must be measured on target devices and reported separately.

Do not claim full natural-language competence, human-like reasoning, continuous learning, or offline voice until the corresponding implementation and tests demonstrate those capabilities.

## 3. Runtime architecture

```text
Android UI (Jetpack Compose)
        |
        v
Conversation / Application Coordinator
        |
        +--> Local Inference Adapter (pluggable; offline model or bounded fallback)
        |
        +--> Reasoning & Task Engine (bounded steps, deadlines, cancellation)
        |
        +--> Memory API
        |       +--> Conversation Store
        |       +--> Durable User Memory
        |       +--> Search / Retrieval Index
        |
        +--> ANS-100 Neural Runtime
        |       +--> compact neuron/network state
        |       +--> bounded adaptation and checkpointing
        |
        +--> Safety / Permission Gate
        |
        +--> Local Storage & Diagnostics

Optional network adapter (disabled from core path by default)
Optional offline speech input/output (later phase)
```

### Ownership rules

- Android owns lifecycle, permissions, UI, foreground/background execution policy, and durable app storage.
- A single application coordinator owns request cancellation, time budgets, and routing between local components.
- Every engine exposes a narrow interface; UI code must not depend on Python reference modules.
- The Python implementation remains a research/reference and evaluation environment unless a specific Android embedding strategy is separately justified.
- Termux is an optional companion extension, never a runtime prerequisite. Android may discover the `com.termux` package and connect to its fixed loopback service only when the package is present and the user has stored its bearer token. Without the app, token, or live service, the in-process conversation and ANS-100 signal path continue.
- The local inference adapter must be replaceable without rewriting memory, safety, or UI layers.

## 4. Offline contract

The following must work with network access unavailable:

1. App launch and navigation.
2. Text conversation through the installed local response engine.
3. Saving and loading conversation history.
4. Explicit user memory creation, retrieval, correction, and deletion.
5. Bounded local reasoning and task planning.
6. ANS-100 runtime initialization, state persistence, and recovery from an interrupted checkpoint.
7. Safety checks for local actions and clear user confirmation for consequential operations.

The app must show a clear capability state when a feature is unavailable. It must never silently send private conversation or memory data to a remote service.

Optional remote features must be separately permissioned, visibly indicated, and fail without breaking local conversation or memory.

## 5. Android implementation sequence

### Phase A — Local runtime boundary

- Define Kotlin interfaces for conversation inference, memory, reasoning, neural runtime, and safety.
- Introduce a coordinator that routes requests to local implementations.
- Keep the normal conversation path on the in-process coordinator. ViewModels may call the authenticated Termux adapter only for clearly optional extension capabilities such as shared JPVR access, the task/session registry, symbolic preview, encrypted transfer, and an optional remote signal endpoint.
- Keep the bridge behind a developer/compatibility adapter, not as the primary runtime.

**Acceptance:** a local fake/stub engine can run an end-to-end conversation flow without a socket, server, or Termux process.

### Phase B — Durable local memory

**Implemented at source level:** Android retains recent conversation history in app-private SharedPreferences and now has a separate versioned app-private approved-memory store. The store retains up to 2,000 approved records (700 characters per content, 64 per category), validates a canonical Base64URL record format, commits candidate state before publishing it to JARVIS Core, and is available without Termux. Records imported from a connected shared JPVR workspace are merged into the same bounded local cache only when user_approved=true. JARVIS Core retrieves at most three lexical matches as untrusted model context. Removing the optional Termux token no longer removes local approved memories. Desktop/PWA retrieves from the portable JPVR workspace directly.

**Not yet complete:** this Android store is app-private SharedPreferences, not a native JPVR storage engine. Android-created device-local notes are not automatically uploaded to the shared workspace or included in JWS/JWB transfer, and automatic PC/Android synchronization remains unimplemented. Memory retrieval uses keyword overlap, not semantic search. The new local-memory tests are AUTHORED, NOT RUN; corruption and persistence failure are handled fail-closed in source but have not been runtime-verified.

**Acceptance:** Android must load, inspect, correct, delete, persist and retrieve user-approved memories without Termux; deletion and process/device restart must be covered by authorized tests.

### Phase C — Offline response engine

**Current source architecture:** all external/pretrained model adapters, model files, download/import controls, LiteRT dependencies and CLI model-path options have been removed. Android uses an ANS-owned trainable recurrent sequence decoder with a bounded subword vocabulary; it learns from explicit prompt/answer pairs and persists numeric weights in app-private storage. It emits tokens sequentially after training and falls back conservatively when untrained. The decoder is separate from the sparse LIF dialogue graph and does not establish general intelligence. Desktop/PWA currently uses a bounded deterministic fallback; porting the trainable sequence decoder to Python remains unfinished.

**Not yet verified or complete:**
- No actual model has been loaded and used for inference in this development cycle.
- Memory, cold/warm load, first-token latency, generation speed, battery/thermal impact and Russian response quality have not been measured on the target phone or desktop.
- Android checks only the expected filename and size; a trusted model-content digest is not yet checked.
- Generation is synchronous from the background/server execution path; cancellation and token streaming are not implemented.
- Android conversation, sequence-decoder and training tests are authored but have not been rerun after external-model removal. The Python desktop response path is still a deterministic fallback; no generative decoder tests exist there.

**Acceptance:** NOT YET MET. Airplane-mode text interaction must be demonstrated with the actual installed artifact on the target Android device, with measured memory/latency/thermal behavior and accurate backend reporting. Desktop browser and model runtime must be checked separately; passing one platform does not verify the other.

### Phase D — Reasoning and task loop

- Execute plans with explicit step limits, deadlines, cancellation, and bounded memory.
- Separate planning from execution.
- Require confirmation before external, destructive, financial, communication, or device-sensitive actions.
- Record outcomes and errors; do not infer success merely because an action was attempted.

**Acceptance:** deterministic task tests prove bounded execution, cancellation, safe failure, and truthful result reporting.

### Phase E — ANS-100 integration

**Implemented at source level:** Android now has an in-process Kotlin ten-neuron ALIF-DT request-shape signal pass with app-private checkpoint storage. It processes bounded transparent request-shape features and remains available when Termux is absent. Desktop/PWA uses the Python reference pass. Android may prefer the equivalent authenticated Termux signal endpoint while the optional extension is connected; if that endpoint fails, it is marked unavailable for the current connection and the in-process pass is used.

**Not yet implemented:** full cognitive integration, semantic processing, STDP/R-STDP learning from dialogue, autonomous neural planning, and proof of useful adaptation. The signal pass is a low-level numeric diagnostic, not language understanding or a complete neural assistant. A shared golden-vector fixture is now consumed by Python and Kotlin regression tests; those tests are AUTHORED, NOT RUN, so numerical parity is not yet verified. Checkpoint recovery under process interruption and target-device resource behavior remain unverified.

**Acceptance:** compare Kotlin and Python outputs on shared deterministic vectors; verify checkpoint corruption/interruption handling on Android; measure memory, latency, CPU and thermal behavior on the target phone. Keep the Termux endpoint optional throughout.

### Phase F — Offline voice

- Add on-device speech recognition and speech synthesis only after text interaction is stable.
- Download/install model assets explicitly and show their storage requirements.
- Keep push-to-talk as the initial interaction mode; do not require always-listening microphone access.
- Voice failure must not block text interaction.

**Acceptance:** speech input and output both work in airplane mode on the target device, with measured latency and memory.

## 6. Resource policy

The device is a constrained Android environment. Resource budgets must be measured, not guessed.

Record at minimum:

- cold-start and warm-start time;
- app and runtime peak resident memory;
- model and persistent-data disk usage;
- median and p95 response latency;
- CPU time and battery/thermal behavior for representative sessions;
- checkpoint save/restore duration and size.

Use configurable profiles:

- **COMPACT:** minimum memory and storage; reduced capability.
- **BALANCED:** default profile after device measurements.
- **REFERENCE:** diagnostic mode for correctness and comparison, not the default phone mode.

The 64 MiB neural-core objective is a separate profile target. It must not be reported as the complete app memory footprint.

## 7. Privacy and safety invariants

- Core conversation, memory retrieval, and local reasoning remain on-device.
- Network use is opt-in per capability and must be visible.
- App-private data is protected by Android storage sandboxing; sensitive keys/tokens use Android Keystore-backed storage where appropriate.
- Never log raw secrets, access tokens, or full private conversation content by default.
- All actions with meaningful external consequences require explicit authorization and a result check.
- Provide user controls to inspect and delete durable memories.
- On permission denial, timeout, corrupted data, or unavailable model, fail closed and explain the limitation.

## 8. Verification strategy

No build, emulator run, device run, or test execution is implied by this architecture document.

Before calling a phase complete, record:
- exact command or device procedure;
- environment/device details;
- pass/fail counts;
- skipped tests and reasons;
- measured resource values;
- known limitations and commit reference.

Required offline regression scenarios:
1. Airplane mode enabled before app launch.
2. App restart with network still disabled.
3. Process killed during memory/checkpoint write.
4. Missing or corrupted ANS decoder checkpoint.
5. Low-storage and low-memory conditions.
6. User cancels a long-running request.
7. Permission denied for microphone or a protected action.
8. Local response engine unavailable while history and memory remain accessible.

## 9. Immediate implementation priorities

1. **Completed at source level:** Android UI-to-conversation coordinator, replaceable response-engine boundary and in-process path independent of Termux/network.
2. **Current source state:** native ANS recurrent sequence decoder on Android; no pretrained model adapter or model-file import on Android or desktop. The Python generative decoder port remains outstanding.
3. **Next implementation batch:** make Android user-approved JPVR memory persistent and retrievable in-process without Termux; then connect Android conversation records to the portable workspace/JWS/JWB contract without removing local-only operation.
4. Port the bounded ANS-100 signal runtime into an in-process Kotlin/native adapter using shared deterministic fixtures. Keep the current Termux signal endpoint optional until the native path exists; do not claim full cognitive integration or enable dialogue learning.
5. Add targeted model-store, inference lifecycle, JPVR retrieval, ANS-100 bridge/runtime, failure, low-memory and conversation-persistence regression tests; keep them AUTHORED, NOT RUN until test execution is explicitly authorized.
5. Add bounded cancellation and streaming/progress reporting so long inference does not leave the user without control.
6. Obtain and validate a trusted model digest, then measure the actual model on the target phone and desktop: cold/warm load, peak RSS, first-token and total latency, token throughput, energy/thermal behavior and Russian quality. Do not infer phone performance from another device's benchmark.
7. Integrate bounded symbolic reasoning behind the local coordinator as a separate verifiable component, and compare Python reference and Android ANS-100 behavior using shared fixtures.
8. Add offline voice only after text interaction, cancellation and memory have been verified.

## 10. Definition of the first usable JARVIS

The first usable release is reached when the installed Android app can, with the phone offline:

- open normally;
- accept and answer text using a clearly identified local response backend;
- preserve and retrieve local conversation history and user-approved memories;
- complete a small set of bounded local tasks;
- recover safely after process termination;
- explain unavailable capabilities honestly;
- keep the core experience independent of Termux and remote servers.

This is a staged engineering target, not a claim that the current repository already satisfies it.


## 2026-11-14 — Built-in ANS-100 signal path with optional Termux acceleration

**Implemented at source level on `mobile-first-offline-v1`:**

- Added `LocalConversationSignalRuntime.kt`, an in-process Kotlin implementation of the bounded ten-neuron conversation signal pass. It stores its compact checkpoint in app-private SharedPreferences and does not open a socket or invoke Python.
- The Android ViewModel now runs the in-process signal pass for every ordinary conversation message, whether or not Termux is installed.
- When the authenticated Termux bridge is already connected, the ViewModel prefers its Python ANS-100 signal endpoint. If that endpoint fails, the Android-local signal pass is used for the same turn. A missing Termux installation, missing token, or unavailable bridge does not block the conversation path.
- Added focused Kotlin tests for feature extraction, event bounds, checkpoint persistence across runtime recreation, failed writes, corrupt checkpoints, and punctuation-only input.
- Added a checkpoint version field to the shared signal context. The JPVR memory/workspace administration and encrypted workspace transfer features remain optional Termux-backed extensions in this stage; they are not yet replaced by a native Android JPVR store.

**Important boundaries:**

- The built-in ANS-100 pass is a low-level numeric text-shape preprocessor, not semantic language understanding or a full reasoning engine. Dialogue learning remains disabled.
- The local conversation history and signal checkpoint are app-private. Android also now persists approved device-local memories in a versioned SharedPreferences store without Termux. Add/delete commits run on the conversation background executor; the panel clears input only after a successful save and reflects approved workspace import/restore. This is not native JPVR and device-local notes are not automatically exported or synchronized to PC.
- No pretrained model is separately installed or bundled. Android's trainable decoder uses its own locally learned checkpoint; its generation quality and runtime performance still require verification.

**Verification:** source-level edits and cross-file API inspection only. Kotlin tests, Gradle sync/build, APK/AAB, emulator/device execution, airplane-mode run, CI and GitHub Actions: **NOT RUN** by instruction. No runtime behavior is claimed as verified.


## 2026-11-14 update — app-private approved memories and shared ANS-100 vectors

Android now persists explicitly approved user memories in a bounded, versioned SharedPreferences store. It can add, search/filter in the UI, delete, restore after process recreation, and continue to expose approved memory context to JARVIS Core without Termux. Workspace refresh/import/restore merges approved workspace records into the local memory cache. The store is not a native JPVR engine; device-local notes are not automatically synchronized or exported through JWS/JWB.

A common fixture at app/src/test/resources/ans100/conversation-v2.tsv is consumed by the Python conversation-signal test and the Android Kotlin test. It covers a full six-feature route, a structure-only question mark and a neutral short input. This creates a shared numerical contract, but the tests remain AUTHORED, NOT RUN, so cross-language parity is not yet verified.

**Verification:** source-level changes and GitHub readback only. No Python/Kotlin tests, builds, APK/AAB, CI, device run or resource measurement were performed.
