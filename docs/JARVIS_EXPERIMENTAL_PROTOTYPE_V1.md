# JARVIS Experimental Integrated Prototype V1

**Branch:** `experiment/jarvis-integrated-prototype-v1`  
**Base:** `mobile-first-offline-v1` plus the sparse dialogue-neuron experiment  
**Status:** source-integrated prototype; the first GitHub Actions APK attempt reached Kotlin compilation and failed. A source-fix commit is in the branch and its follow-up build is running; no APK or device runtime is verified.

This branch is the first integrated experimental JARVIS client, not a standalone neuron demo. It reuses the existing Android application and Python local console. A sparse 10,000-feature dialogue classifier is connected to both the Python conversation path and the native Android Compose chat, using separate platform checkpoints and hash mappings.

## What is available in the prototype

### PC local console / PWA

Launch from the repository root:

```sh
python3 -m tools.jarvis_app --port 8765 --platform desktop
```

Open `http://127.0.0.1:8765/` in the same computer. The first launch prints a one-time local access token; enter it in the sign-in panel. Keep the process running while using the console. It binds only to loopback.

The PC console now starts in local offline mode. It uses a bounded deterministic fallback for basic social replies, `/help` and `/status`; for other messages it can display the Core's heuristic intent and clarification/plan notice, but it does not yet have a trainable text-sequence decoder. The same JARVIS Core still processes each turn through bounded approved-memory retrieval, the ANS-100 signal pre-pass, and the 10,000-feature sparse dialogue classifier.

Desktop/PWA's pretrained-model download/import path has been removed. The Python response path currently remains a bounded deterministic fallback; porting the trainable ANS sequence decoder to Python is a separate unfinished task.

### JARVIS Core understanding and pre-generation planning

Every ordinary conversation turn is first processed by JARVIS Core on both platforms, before the response engine is called. Android uses `LocalUnderstandingPipeline`; PC/PWA uses `tools.jarvis_app.understanding.analyze_text`. Both produce the bounded `JARVIS_UNDERSTANDING_V1` record: a heuristic intent, task type, key terms, possible entities, negation and context indicators, plus a short evidence list.

Core also creates a `JARVIS_REASONING_PLAN_V1` template plan with up to six focus terms extracted from the message and up to five intent-specific steps for question, explanation, comparison, action request, continuation, correction or basic social intents. Context-dependent messages request clarification when there is no recent user turn; when history exists, Core marks it as available to the response engine without claiming it has resolved the reference. The plan is advisory and explicitly has `execution_authorized=false`.

On Android, the original user message and bounded Core context are passed to `ANS100NeuralResponseGenerator`. If its separately trained recurrent decoder is ready and the output passes validation, it generates answer tokens sequentially. Otherwise Android uses conservative neuro-symbolic fallback paths. Desktop/PWA currently uses its deterministic local fallback and does not yet port the trainable sequence decoder.

On PC/PWA, non-ambiguous question/explanation/comparison/action-request plans are also converted by Core into bounded candidate DAGs and passed through `ReasoningEngineV01` for dependency validation. This graph is not executable, and Android native Kotlin has not yet received the same adapter. This is the beginning of independent JARVIS processing, not proof of deep semantic intelligence. The parser uses explicit rules and the plan uses templates; neither is a trained general-purpose reasoning model. A shared TSV fixture is read by both Android and Python test sources. Twelve Android understanding tests, fifteen Python contract/reasoning-integration tests and three Android Core integration tests are AUTHORED, NOT RUN. No cross-platform runtime parity or quality measurement is claimed.

The PC interface includes:
- local conversation history stored in the JPVR workspace;
- explicitly approved workspace memories and bounded lexical recall;
- ANS-100 ten-neuron signal preprocessing on conversation turns;
- a 10,000-addressable-feature sparse dialogue classifier, with explicit example labelling and a private numeric checkpoint;
- structured symbolic reasoning preview and plan review; PC Core now converts selected heuristic intent templates into candidate DAGs, still without execution;
- JPVR task/session lifecycle administration;
- visible, read-only research browser using a separate headed Chromium profile;
- encrypted JWS workspace merge and JWB backup/restore.

### Run the integrated PWA from Termux on Android

The same Python console can run locally on an Android phone through Termux. This provides the integrated PWA interface and the Python 10,000-feature dialogue classifier without building or installing an APK. The native Compose app remains a separate no-Termux path.

From Termux, install Git/Python if they are not already present, then run:

```sh
pkg install git python
git clone -b experiment/jarvis-integrated-prototype-v1 https://github.com/maksrugu123-sys/jarvis-ans100-alpha.git
cd jarvis-ans100-alpha
python3 -m tools.jarvis_app --port 8765 --platform android
```

Open `http://127.0.0.1:8765/` in Chrome on the same phone and enter the one-time token printed by Termux. Keep the Termux process running while using the PWA. Stop it with Ctrl+C. This mode binds only to the phone's loopback interface; do not expose it to a LAN or public tunnel.

In this Android PWA mode, the deterministic fallback chat, local workspace, approved-memory panel, 10,000-feature Python dialogue classifier, task/session registry and symbolic reasoning preview are available at source level. The visible headed Chromium research browser is desktop-only and reports itself unavailable. The optional Termux bridge inside the native Compose app is still a separate integration; this guide's PWA is not the native Android APK.

### Dialogue-neuron experiment

The Python dialogue layer is a sparse feature classifier, not 10,000 simultaneously simulated LIF neurons and not a text generator. It hashes tokens and adjacent token pairs into a bank of 10,000 addressable feature units. Its first labels are greeting, question, thanks and farewell.

The classifier begins untrained. It does not silently learn from chat. To train it, enter a sample and choose the correct label in the **Экспериментальные диалоговые нейроны** panel, then explicitly press **Обучить на этом примере**. The local checkpoint is:

`~/.jarvis-ans100-alpha/dialog-neurons-v1.json`

The checkpoint stores numeric weights and a training counter, not the original text examples. A classification is only a heuristic text-pattern estimate; a missing or weak prediction is reported as no confident label. This is an experimental side signal and does not generate response text; Android's recurrent sequence decoder is a separate component.

### Android application

The existing Jetpack Compose client remains in `app/` (application ID `org.jarvis.ans100.alpha`). Its source includes:
- local chat and bounded chat history without Termux;
- an ANS-owned trainable recurrent sequence decoder with explicit prompt/answer training, a bounded subword vocabulary and an app-private numeric checkpoint; untrained/invalid outputs fall back to bounded neuro-symbolic responses;
- no external/pretrained model download, import, LiteRT dependency or model file;
- approved local memories;
- an in-process ten-neuron Kotlin ANS-100 signal pass;
- a separate 10,000-slot sparse dialogue-intent classifier with four labels, local numeric checkpoint, metrics display and explicit feedback buttons;
- an optional SQLite/JNVM sparse LIF-DT dialogue graph with 9,996 feature neurons and four terminal outputs, initialized by the user and fed at most 128 hashed feature events per ordinary turn; explicit feedback may apply bounded delayed numeric R-STDP when an eligibility trace exists. The graph is a separate numeric side channel, not the 10,000-slot classifier, does not independently choose a label and does not generate or control the recurrent decoder's reply;
- optional Termux extension for the authenticated loopback Python bridge, shared workspace, task/session administration, symbolic reasoning preview, and encrypted workspace transfer/backup.

#### Native ANS sequence decoder

The Android response path uses `ANS100TrainableLanguageModule` and `ANS100TrainableSequenceDecoder`, a compact ANS-owned recurrent network with a bounded subword tokenizer. It is trained locally from explicit prompt/answer examples and persists numeric weights in an app-private checkpoint. After training, the decoder predicts answer tokens sequentially. No model file is downloaded or imported, and no pretrained inference runtime is included.

This decoder is distinct from the 10,000-slot sparse dialogue classifier and the 9,996-feature LIF-DT graph. Those components provide bounded signal/readout evidence; they do not generate free-form text. The recurrent decoder's fluency and generalization are not established, and held-out Russian quality plus target-device resource use still require measurement.
**Important platform boundary:** native Android has its own sparse 10,000-slot classifier in `LocalDialogFeatureClassifier.kt`. It maps up to 256 Unicode tokens and adjacent pairs into a sparse subset of the 10,000-slot bank, predicts four simple intent labels, and starts untrained. The Compose panel shows active-feature count and a heuristic label only when its score margin is large enough. The user must explicitly choose one of four feedback labels to update weights. The Android checkpoint contains numeric weights and a training counter, not raw utterances. The Python implementation uses BLAKE2-based hashing while Kotlin uses SHA-256, so their feature IDs and checkpoints are not interchangeable. This classifier is separate from the ten-neuron Kotlin ANS-100 signal pass and from the trainable recurrent sequence decoder; it does not generate text, perform semantic understanding or route actions.

No APK is included or claimed. The seven sparse-classifier tests, twelve Android understanding tests, fifteen Python contract/reasoning-integration tests and three Core handoff/history/fallback tests and four model-download validation tests are AUTHORED, NOT RUN. Android compilation, installation, actual download/resume and device inference remain unverified.

### Visible PC research browser

Optional dependencies:

```sh
python3 -m pip install -r requirements-browser.txt
python3 -m playwright install chromium
```

The browser opens a visible Chromium window and provides bounded search, open, read and ask-about-page actions. Only GET/HEAD navigation is allowed by the current controller. It is not a full network sandbox. Page contents are untrusted data. Do not use the dedicated research profile for personal-account sign-in or sensitive browsing.

## What is deliberately not enabled

- No shell or arbitrary Python command execution through chat.
- No file editing, application control, purchases, messages, form submissions, downloads or external side effects.
- A queued task is only a record; it is not running.
- A reasoning plan is a symbolic preview; it is not an approval or completed action.
- The reference Task Loop, safety gate, CQE and persistence components are not yet assembled into a trusted autonomous action service.
- The 10k sparse classifier does not provide general semantic understanding, text generation or human-like reasoning, and its Android/Python checkpoints are not cross-platform compatible.
- The trainable recurrent sequence decoder is separate from the sparse ANS-100 LIF graph; neither component alone establishes general semantic understanding.

## Data and safety

The local console binds to `127.0.0.1` only. Never expose it through `0.0.0.0`, LAN port forwarding or a public tunnel. The access token is local API access control, not a trusted identity or permission to perform external actions.

Approved workspace memories and conversation history are stored separately from task/session JPVR state, auth-token material and the dialogue-neuron numeric checkpoint. Encrypted JWS/JWB operations apply to the portable workspace only; they do not back up every runtime file or Android-private state.

## Verification status

The branch was assembled by source edits and GitHub read-back. The first authorized GitHub Actions build, run `43616668545` (#5), completed runner/JDK/Gradle/SDK setup but failed at `:app:compileDebugKotlin`; artifact upload was skipped, so no APK was produced. The source-fix commit `d14c58f45093e19cb7386cfda3dceaed9d99b59e` triggered run [#6](https://github.com/maksrugu123-sys/jarvis-ans100-alpha/actions/runs/43617428362), which was `in_progress` at the last check (14 November 2026, 16:46 UTC); no artifact was yet available. Python and Android tests remain **AUTHORED, NOT RUN**. No APK installation, Playwright launch, ANS decoder training/inference, or device/resource measurement has been performed. These results must not be inferred from a successful commit. The next gate is a successful `:app:assembleDebug` and artifact upload, followed by installation and device checks.
