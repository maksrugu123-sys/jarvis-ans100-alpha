# JARVIS Android In-Process ANS Conversation Runtime V0.2

**Status:** source-integrated; Android build, tests and device behavior NOT VERIFIED.  
**Target:** local text interaction on Android without Termux, a loopback server, internet access or pretrained model files.

## 1. Purpose

The Android chat response path is owned by JARVIS Core and uses the ANS-native trainable sequence decoder. There is no LiteRT-LM dependency, external model artifact, model download, or manual model import path.

## 2. Runtime boundary

The Compose screen calls `JarvisViewModel`; the ViewModel calls the local conversation coordinator. Core validates the turn, loads bounded history, runs `LocalUnderstandingPipeline`, retrieves eligible approved memories, and passes the original prompt plus bounded context to `ANS100NeuralResponseGenerator`. The learned decoder itself receives only the current prompt and bounded recent dialogue history; approved memories are used by deterministic evidence/fallback routes.

Main components:

- `ANS100NeuralResponseGenerator.kt`: response routing, conservative output validation, context packing and bounded fallback paths.
- `ANS100TrainableLanguageModule.kt`: owns the active decoder, persists candidate snapshots atomically and applies only eligible explicit feedback.
- `ANS100TrainableSequenceDecoder.kt`: compact recurrent Elman network with a bounded subword tokenizer and next-token generation.
- `FileANS100SequenceModelStorage.kt`: app-private numeric checkpoint storage.
- `LocalConversationRuntime.kt`: bounded conversation history, strict codec and response-engine contract.
- `SharedPreferencesConversationStorage.kt`: app-private history persistence.
- `JarvisViewModel.kt` and `MainActivity.kt`: asynchronous chat and training UI.

The path does not construct an HTTP client, open a socket, use Termux, call the Python loopback service or require an internet connection for local generation. The authenticated Termux bridge remains a separate optional feature for workspace, task/session administration and encrypted transfer.

## 3. Native neural response generation

The recurrent decoder is trained from explicit prompt/answer pairs. During training, the prompt and answer are tokenized into bounded subword pieces and the network learns next-token transitions. At inference it encodes the prompt, advances recurrent state and emits one token at a time until an end marker or generation bound is reached.

The response generator uses learned sequence output only when the decoder is trained and the output passes conservative checks: prompt tokens must be known, output must be non-empty and bounded, and token confidence/end conditions must be satisfied. Capability, correction and basic social paths remain bounded and inspectable. If learned output is unavailable or rejected, the generator falls back to local neuro-symbolic composition rather than claiming that an untrained decoder generated the text.

The recurrent decoder is distinct from the 10,000-slot sparse intent classifier and the 9,996-feature sparse LIF-DT dialogue graph. Those components produce numeric/readout evidence; they are not the free-form text generator. The recurrent decoder is ANS-owned and trainable, but it is a compact research RNN, not proof of general intelligence or fluent arbitrary Russian.

## 4. Training and persistence

Training is explicit and local. The user supplies prompt/answer examples through the ANS sequence-training interface. The bundled starter corpus contains 52 Russian prompt/answer pairs, including single-turn questions and bounded multi-turn dialogue examples; a separate 8-pair held-out file is provided for evaluation and must not be added to training. The decoder uses bounded corpus size, token count, vocabulary, epoch and weight limits. Candidate weights are written to the app-private snapshot before replacing the active in-memory decoder; a failed write leaves the previous active model intact.

The saved checkpoint contains numeric vocabulary/weights and decoder metadata, not an external pretrained artifact. Training quality must be assessed on a held-out set that is kept separate from training examples. Repeatedly training on the same small examples can overfit and does not demonstrate generalization.

## 5. Local history format and bounds

The Android-local history uses the version marker `JARVIS_ANDROID_CONVERSATION V1` and a strict Base64URL text codec.

- At most 120 messages (60 complete user/assistant exchanges).
- At most 4,000 UTF-16 Kotlin characters per message.
- At most 1 MiB encoded persisted state.
- Each published turn contains both the user message and the assistant reply; a failed storage commit does not report success.
- Message IDs must be unique; roles must alternate USER/ASSISTANT; timestamps must be positive and non-decreasing.
- Unknown, malformed, over-limit or incomplete snapshots are rejected rather than silently repaired.
- The repository stores one bounded snapshot per conversation update using a synchronous SharedPreferences commit on the ViewModel's background executor.

The store is app-private but is not separately encrypted by this feature. It is not the existing JPVR shared workspace. Android chat history is not included in `.jws` or `.jwb`, is not visible in the PC PWA and is not synchronized between devices.

## 6. Verification and limitations

Kotlin/JUnit tests cover the conversation repository/coordinator, response generator, sequence decoder, training/persistence and explicit correction paths. They are authored source tests; this branch's Android build and test suite have not yet been rerun after removing the external model integration.

No APK installation, emulator/device generation, held-out Russian-quality evaluation, long-session stability test, RAM/CPU/energy measurement or cross-device decoder parity is claimed. The decoder's ability to produce useful answers depends on training-corpus coverage and must be measured independently from the sparse LIF graph.
