package org.jarvis.ans100.alpha

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jarvis.ans100.alpha.data.LocalConversationCoordinator
import org.jarvis.ans100.alpha.data.LocalConversationSignalRuntime
import org.jarvis.ans100.alpha.data.SharedPreferencesConversationSignalStorage
import org.jarvis.ans100.alpha.data.DialogueNeuralAnalysis
import org.jarvis.ans100.alpha.data.AndroidNeuronSpikeEvent
import org.jarvis.ans100.alpha.data.LocalConversationMessage
import org.jarvis.ans100.alpha.data.LocalConversationRepository
import org.jarvis.ans100.alpha.data.LocalWorkspaceMemory
import org.jarvis.ans100.alpha.data.LocalWorkspaceMemoryCache
import org.jarvis.ans100.alpha.data.ANS100NeuralResponseGenerator
import org.jarvis.ans100.alpha.data.ANS100TrainableLanguageModule
import org.jarvis.ans100.alpha.data.ANS100AdaptiveLearningCycle
import org.jarvis.ans100.alpha.data.ANS100TransferredRepresentationIndex
import org.jarvis.ans100.alpha.data.ANS100TransferApplicabilityEvaluator
import org.jarvis.ans100.alpha.data.ANS100TransferOutcomeAttribution
import org.jarvis.ans100.alpha.data.ANS100SequenceLanguageLearnerAdapter
import org.jarvis.ans100.alpha.data.ANS100NeuralAssociationLearnerAdapter
import org.jarvis.ans100.alpha.data.ANS100SequenceFeedbackTrainer
import org.jarvis.ans100.alpha.data.ANS100TrainableSequenceDecoder
import org.jarvis.ans100.alpha.data.FileANS100SequenceModelStorage
import org.jarvis.ans100.alpha.data.SharedPreferencesConversationStorage
import org.jarvis.ans100.alpha.data.PhoneFolderLocalWorkspaceMemoryStorage
import org.jarvis.ans100.alpha.data.PhoneFolderSemanticDialogueMemoryStorage
import org.jarvis.ans100.alpha.data.LocalMemoryBackupInfo
import org.jarvis.ans100.alpha.data.LocalWorkspaceMemoryCodec
import org.jarvis.ans100.alpha.data.LocalDraftException
import org.jarvis.ans100.alpha.data.LocalDraftRepository
import org.jarvis.ans100.alpha.data.LocalDraftState
import org.jarvis.ans100.alpha.data.LocalRuntimeBridgeClient
import org.jarvis.ans100.alpha.data.LocalSessionStatus
import org.jarvis.ans100.alpha.data.RuntimeBridgeSnapshot
import org.jarvis.ans100.alpha.data.RuntimeAccessTokenStore
import org.jarvis.ans100.alpha.data.RuntimeReasoningPreviewRequest
import org.jarvis.ans100.alpha.data.RuntimeReasoningPreviewResult
import org.jarvis.ans100.alpha.data.RuntimeTaskExecutionResult
import org.jarvis.ans100.alpha.data.PeerMemorySyncClient
import org.jarvis.ans100.alpha.data.RuntimeWorkspaceSnapshot
import org.jarvis.ans100.alpha.data.RuntimeWorkspaceMergePlan
import org.jarvis.ans100.alpha.data.SharedPreferencesDraftStorage
import org.jarvis.ans100.alpha.data.shouldUseTermuxSignal
import org.jarvis.ans100.alpha.data.AndroidWebSearchService
import org.jarvis.ans100.alpha.data.AndroidHybridTopologyV2
import org.jarvis.ans100.alpha.data.AndroidHybridEvidenceInputAdapter
import org.jarvis.ans100.alpha.data.TypedEvidenceEncoder
import org.jarvis.ans100.alpha.data.TypedEvidenceInput
import org.jarvis.ans100.alpha.data.ApprovedMemoryEvidence
import org.jarvis.ans100.alpha.data.ANS100HybridPopulationController
import org.jarvis.ans100.alpha.data.ANS100CandidateSlotContract
import org.jarvis.ans100.alpha.data.LocalUnderstandingPipeline
import org.jarvis.ans100.alpha.data.ANS100WorkspaceConceptInputBridge
import org.jarvis.ans100.alpha.data.ANS100NeuralAssociationDecoder
import org.jarvis.ans100.alpha.data.ANS100NeuralHypothesisEngine
import org.jarvis.ans100.alpha.data.ANS100NeuralHypothesisLedger
import org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine
import org.jarvis.ans100.alpha.data.ANS100HypothesisRevisionEngine
import org.jarvis.ans100.alpha.data.ANS100HypothesisRevisionLedger
import org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision
import org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewLedger
import org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewCoordinator
import org.jarvis.ans100.alpha.data.ANS100HypothesisEvidenceReviewPacketBuilder
import org.jarvis.ans100.alpha.data.ANS100HypothesisSearchEvidenceProvider
import org.jarvis.ans100.alpha.data.ANS100HypothesisPageVerifier
import org.jarvis.ans100.alpha.data.ANS100HypothesisPassageExtractor
import org.jarvis.ans100.alpha.data.ANS100HypothesisSourceAudit
import org.jarvis.ans100.alpha.data.ANS100HypothesisClaimPolarityAnalyzer
import org.jarvis.ans100.alpha.data.ANS100HypothesisMultiSourceReviewPacketBuilder
import org.jarvis.ans100.alpha.data.ANS100ConceptMemory
import org.jarvis.ans100.alpha.data.ANS100BenchmarkTraceAdapter
import org.jarvis.ans100.alpha.data.ANS100CanonicalReadoutContract
import org.jarvis.ans100.alpha.data.ANS100CanonicalReadoutDecoder
import org.jarvis.ans100.alpha.data.ANS100BenchmarkTraceStore
import org.jarvis.ans100.alpha.data.ANS100ControlledBenchmarkVerifier
import org.jarvis.ans100.alpha.data.ANS100ControlledBenchmarkRunner
import org.jarvis.ans100.alpha.data.ANS100ControlledBenchmarkCaseFactory
import org.jarvis.ans100.alpha.data.ANS100ControlledBenchmarkCurriculum
import org.jarvis.ans100.alpha.data.ANS100WeaknessAdaptiveCurriculum
import org.jarvis.ans100.alpha.data.ANS100ValidationRegressionTracker
import org.jarvis.ans100.alpha.data.LocalTaskOperation
import org.jarvis.ans100.alpha.data.LocalTaskExecutorKind
import org.jarvis.ans100.alpha.data.LocalTaskStrategyLearning
import org.jarvis.ans100.alpha.data.ANS100StructuredBenchmarkInputAdapter
import java.util.UUID
import java.security.MessageDigest
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.jarvis.ans100.alpha.data.AndroidWebSearchIntent
import org.jarvis.ans100.alpha.data.formatAndroidWebSearchReply
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

data class NeuralAssociationFeedbackUi(
    val candidateId: String,
    val firstLabel: String,
    val secondLabel: String,
)

data class CanonicalReadoutFeedbackUi(
    val predictedAnswer: String,
    val spikeCountsSummary: String,
)

data class JarvisTerminalEvent(val timestamp: Long, val stage: String, val detail: String, val level: String = "INFO")
data class JarvisNeuronTimelineSample(val timestampNs: Long, val impulseCount: Int)

data class LocalConversationUiState(
    val messages: List<LocalConversationMessage> = emptyList(),
    val isBusy: Boolean = false,
    val error: String? = null,
    val backendLabel: String = "ANS-100 · локальная нейронная генерация",
    val hybridNetworkSummary: String? = null,
    val hybridNetworkStats: org.jarvis.ans100.alpha.data.AndroidNeuronNetworkStats? = null,
    val hybridPopulationActivity: List<org.jarvis.ans100.alpha.data.AndroidNeuronPopulationActivity> = emptyList(),
    val hybridImpulseTraces: List<org.jarvis.ans100.alpha.data.AndroidNeuronImpulseTrace> = emptyList(),
    val hybridActivityTimeline: List<JarvisNeuronTimelineSample> = emptyList(),
    val hybridCanonicalReadoutSynapseCount: Int? = null,
    val hybridFeedbackAvailable: Boolean = false,
    val hybridFeedbackMessage: String? = null,
    val neuralAssociationFeedback: NeuralAssociationFeedbackUi? = null,
    val canonicalReadoutFeedback: CanonicalReadoutFeedbackUi? = null,
    val lastTurnDurationMs: Long = 0L,
    val streamingResponse: String = "",
    val lastTaskId: String? = null,
    val ans100ProcessedEvents: Int = 0,
    val ans100SpikeCount: Int = 0,
    val ans100ActiveNeuronCount: Int = 0,
    val ans100AttentionGateActive: Boolean = false,
    val understandingIntent: String? = null,
    val reasoningPlanSteps: Int = 0,
    val reasoningNeedsClarification: Boolean = false,
    val terminalEvents: List<JarvisTerminalEvent> = emptyList(),
)

data class RuntimeBridgeUiState(
    val isBusy: Boolean = false,
    val isConnected: Boolean = false,
    val snapshot: RuntimeBridgeSnapshot? = null,
    val error: String? = null,
    val message: String? = null,
    val reasoningPreview: RuntimeReasoningPreviewResult? = null,
    val taskExecutionResult: RuntimeTaskExecutionResult? = null,
    val hasAccessToken: Boolean = false,
    val extensionInstalled: Boolean = false,
    val signalEndpointAvailable: Boolean? = null,
)

data class RuntimeMemory(
    val id: String,
    val content: String,
    val category: String,
    val updatedAt: String,
)

data class LocalMemoryUiState(
    val records: List<LocalWorkspaceMemory> = emptyList(),
    val isLoaded: Boolean = false,
    val isBusy: Boolean = false,
    val error: String? = null,
    val lastAddedId: String? = null,
    val importPickerRequestId: Long = 0L,
    val backups: List<LocalMemoryBackupInfo> = emptyList(),
    val isLoadingBackups: Boolean = false,
    val backupListError: String? = null,
)

data class PeerMemorySyncUiState(
    val isBusy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val remoteRevision: Long? = null,
    val addedCount: Int = 0,
    val updatedCount: Int = 0,
    val conflictCount: Int = 0,
)

data class RuntimeWorkspaceImportPreview(
    val addedCount: Int,
    val identicalCount: Int,
    val conflictCount: Int,
)

data class RuntimeWorkspaceRestorePreview(
    val backupCreatedAt: String,
    val conversationCount: Int,
    val memoryCount: Int,
    val taskCount: Int,
    val settingCount: Int,
)

data class RuntimeWorkspaceUiState(
    val revision: Long = 0L,
    val memories: List<RuntimeMemory> = emptyList(),
    val isLoaded: Boolean = false,
    val isBusy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val importPreview: RuntimeWorkspaceImportPreview? = null,
    val backupRevision: Long? = null,
    val restoreBackupAcknowledged: Boolean = false,
    val restorePreview: RuntimeWorkspaceRestorePreview? = null,
)

data class ANS100BenchmarkBatchInput(
    val taskId: String,
    val inputText: String,
)

data class ANS100BenchmarkDevelopmentExample(
    val taskId: String,
    val inputText: String,
    val trainingLabel: String,
)

data class HypothesisReviewUiState(
    val requests: List<org.jarvis.ans100.alpha.data.ANS100HypothesisRevisionEngine.ReviewRequest> = emptyList(),
    val recentDecisions: List<org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewLedger.Entry> = emptyList(),
    val activeRequest: org.jarvis.ans100.alpha.data.ANS100HypothesisRevisionEngine.ReviewRequest? = null,
    val searchCandidates: List<ANS100HypothesisSearchEvidenceProvider.SearchCandidate> = emptyList(),
    val activePacket: ANS100HypothesisEvidenceReviewPacketBuilder.Packet? = null,
    val inspectedPages: List<ANS100HypothesisMultiSourceReviewPacketBuilder.InspectedPage> = emptyList(),
    val conceptLabels: Map<String, String> = emptyMap(),
    val isBusy: Boolean = false,
    val message: String? = null,
    val isLoaded: Boolean = false,
    val error: String? = null,
)

data class AnsSequenceTrainingUiState(
    val busy: Boolean = false,
    val status: String = "Проверка состояния нейронного декодера…",
    val message: String? = null,
)

data class JarvisUiState(
    val sequenceTraining: AnsSequenceTrainingUiState = AnsSequenceTrainingUiState(),
    val data: LocalDraftState = LocalDraftState(),
    val selectedSessionId: String? = null,
    val notice: String? = null,
    val storageReady: Boolean = true,
    val runtime: RuntimeBridgeUiState = RuntimeBridgeUiState(),
    val workspace: RuntimeWorkspaceUiState = RuntimeWorkspaceUiState(),
    val localMemory: LocalMemoryUiState = LocalMemoryUiState(),
    val peerMemorySync: PeerMemorySyncUiState = PeerMemorySyncUiState(),
    val conversation: LocalConversationUiState = LocalConversationUiState(),
    val hypothesisReview: HypothesisReviewUiState = HypothesisReviewUiState(),
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {
    // Compose-owned benchmark UI state is held by the ViewModel, not the disposable tab.
    // This keeps selected JSONL inputs, progress and export hand-off alive across tab changes.
    val benchmarkDevelopmentRowsState = mutableStateOf<List<ANS100BenchmarkDevelopmentExample>>(emptyList())
    val benchmarkHeldOutRowsState = mutableStateOf<List<ANS100BenchmarkBatchInput>>(emptyList())
    val benchmarkStatusState = mutableStateOf("Выбери два JSONL-файла, подготовленных Python-адаптером.")
    val benchmarkBusyState = mutableStateOf(false)
    val neuronComputeBenchmarkStatusState = mutableStateOf("Сравнительный тест ещё не запускался.")
    val neuronComputeBenchmarkBusyState = mutableStateOf(false)
    val neuronComputeBenchmarkReportState = mutableStateOf<org.jarvis.ans100.alpha.data.AndroidNeuronKernelBenchmarkReport?>(null)
    val benchmarkPendingEncodingFilesState = mutableStateOf<ANS100BenchmarkJsonl.EncodingComparisonFiles?>(null)

    private val benchmarkPreferences = application.getSharedPreferences("jarvis_benchmark_checkpoint_v1", Application.MODE_PRIVATE)

    init {
        restoreBenchmarkCheckpoint()
    }

    /** Persist only validated task inputs and safe UI status; held-out labels are never stored. */
    fun saveBenchmarkDevelopmentRows(rows: List<ANS100BenchmarkDevelopmentExample>) {
        benchmarkDevelopmentRowsState.value = rows
        val json = JSONArray().apply {
            rows.forEach { row ->
                put(JSONObject().put("task_id", row.taskId).put("input_text", row.inputText)
                    .put("training_label", row.trainingLabel))
            }
        }
        benchmarkPreferences.edit().putString("development_rows", json.toString()).apply()
    }

    fun saveBenchmarkHeldOutRows(rows: List<ANS100BenchmarkBatchInput>) {
        benchmarkHeldOutRowsState.value = rows
        val json = JSONArray().apply {
            rows.forEach { row ->
                put(JSONObject().put("task_id", row.taskId).put("input_text", row.inputText))
            }
        }
        benchmarkPreferences.edit().putString("held_out_rows", json.toString()).apply()
    }

    private fun restoreBenchmarkCheckpoint() {
        runCatching {
            benchmarkPreferences.getString("development_rows", null)?.let { raw ->
                val json = JSONArray(raw)
                benchmarkDevelopmentRowsState.value = List(json.length()) { index ->
                    val row = json.getJSONObject(index)
                    ANS100BenchmarkDevelopmentExample(
                        row.getString("task_id"), row.getString("input_text"), row.getString("training_label"),
                    )
                }
            }
            benchmarkPreferences.getString("held_out_rows", null)?.let { raw ->
                val json = JSONArray(raw)
                benchmarkHeldOutRowsState.value = List(json.length()) { index ->
                    val row = json.getJSONObject(index)
                    ANS100BenchmarkBatchInput(row.getString("task_id"), row.getString("input_text"))
                }
            }
        }.onFailure {
            benchmarkDevelopmentRowsState.value = emptyList()
            benchmarkHeldOutRowsState.value = emptyList()
            benchmarkStatusState.value = "Не удалось восстановить контрольную точку эксперимента: ${it.message}"
        }
        if (benchmarkPreferences.getBoolean("was_running", false)) {
            benchmarkStatusState.value = "Приложение перезапускалось во время эксперимента. Входные наборы восстановлены; незавершённый запуск нужно начать заново."
            benchmarkPreferences.edit().putBoolean("was_running", false).apply()
        } else if (benchmarkDevelopmentRowsState.value.isNotEmpty() || benchmarkHeldOutRowsState.value.isNotEmpty()) {
            benchmarkStatusState.value = "Контрольная точка восстановлена: development ${benchmarkDevelopmentRowsState.value.size}, held-out ${benchmarkHeldOutRowsState.value.size}."
        }
    }

    fun markBenchmarkRunning(running: Boolean) {
        benchmarkBusyState.value = running
        benchmarkPreferences.edit().putBoolean("was_running", running).apply()
    }

    private val appContext = application.applicationContext
    private val repository = LocalDraftRepository(
        SharedPreferencesDraftStorage(application.applicationContext),
    )
    private val conversationExecutor = Executors.newSingleThreadExecutor()
    private val hybridNetworkExecutor = Executors.newSingleThreadExecutor()
    private val neuronComputeBenchmarkExecutor = Executors.newSingleThreadExecutor()
    private val sequenceTrainingExecutor = Executors.newSingleThreadExecutor()
    private var pairedBenchmarkSequence = 0L
    private val ans100BenchmarkRuntimeDelegate = lazy {
        org.jarvis.ans100.alpha.data.ANS100StandaloneBenchmarkRuntime(appContext)
    }
    private val ans100BenchmarkRuntime by ans100BenchmarkRuntimeDelegate
    /** Separate SQLite namespace; never shares or migrates the legacy dialogue graph. */
    private val hybridNeuronNetworkDelegate = lazy {
        val context = application.applicationContext
        val computeMode = org.jarvis.ans100.alpha.data.AndroidNeuronComputeModePreferences(context).load()
        val computeBackend = org.jarvis.ans100.alpha.data.AndroidNeuronComputeBackendFactory.create(
            context,
            computeMode,
        )
        AndroidHybridTopologyV2.open(context, computeBackend = computeBackend)
    }
    private val hybridNeuronNetwork by hybridNeuronNetworkDelegate
    @Volatile private var latestHybridFeedback: Pair<String, String>? = null
    /** One explicit rating may train the top neural association candidate from the same turn. */
    @Volatile private var latestNeuralAssociationFeedback: Triple<String, String, String>? = null
    @Volatile private var pendingNeuralAssociationFeedbackUi: NeuralAssociationFeedbackUi? = null
    /** One explicit class label may train only the latest isolated canonical readout trace. */
    @Volatile private var latestCanonicalReadoutFeedback: Pair<String, String>? = null
    @Volatile private var pendingCanonicalReadoutFeedbackUi: CanonicalReadoutFeedbackUi? = null
    @Volatile private var conversationGeneration: Long = 0L
    @Volatile private var lastTerminalTelemetryPublishedAtNs: Long = 0L
    private val androidWebSearch = AndroidWebSearchService()
    private val hypothesisReviewExecutor = Executors.newSingleThreadExecutor()
    private val hypothesisSearchProvider = ANS100HypothesisSearchEvidenceProvider { query ->
        androidWebSearch.search(query)
    }
    private val hypothesisPageVerifier = ANS100HypothesisPageVerifier()
    private val hypothesisPassageExtractor = ANS100HypothesisPassageExtractor()
    private val hypothesisSourceAudit = ANS100HypothesisSourceAudit()
    private val hypothesisPolarityAnalyzer = ANS100HypothesisClaimPolarityAnalyzer()
    private val hypothesisPacketBuilder = ANS100HypothesisEvidenceReviewPacketBuilder()
    private val hypothesisMultiSourcePacketBuilder = ANS100HypothesisMultiSourceReviewPacketBuilder(
        sourceAudit = hypothesisSourceAudit,
        pagePacketBuilder = hypothesisPacketBuilder,
    )
    // The app-local ANS-100 pass is always available; Termux may override it when connected.
    private val localSignalRuntime = LocalConversationSignalRuntime(
        SharedPreferencesConversationSignalStorage(application.applicationContext),
    )
    private val phoneMemoryStorage = PhoneFolderLocalWorkspaceMemoryStorage(application.applicationContext)
    private val phoneSemanticMemoryStorage = PhoneFolderSemanticDialogueMemoryStorage(application.applicationContext)
    private val workspaceMemoryCache = LocalWorkspaceMemoryCache(phoneMemoryStorage)
    @Volatile private var pendingLocalMemoryImport: List<LocalWorkspaceMemory>? = null
    private val workspaceConceptInputBridge = ANS100WorkspaceConceptInputBridge()
    private val neuralHypothesisLedger = ANS100NeuralHypothesisLedger(appContext)
    private val neuralHypothesisEngine = ANS100NeuralHypothesisEngine().apply {
        runCatching { neuralHypothesisLedger.load()?.let { restoreSnapshot(it) } }
    }
    private val structuredHypothesisRevisionLedger = ANS100HypothesisRevisionLedger(appContext)
    private val structuredHypothesisRevisionEngine = ANS100HypothesisRevisionEngine().apply {
        runCatching { structuredHypothesisRevisionLedger.load()?.let { restoreSnapshot(it) } }
    }
    private val manualHypothesisReviewDecision = ANS100HypothesisManualReviewDecision()
    private val manualHypothesisReviewLedger = ANS100HypothesisManualReviewLedger(
        appContext,
        decisionValidator = manualHypothesisReviewDecision,
    )
    private val manualHypothesisReviewCoordinator = ANS100HypothesisManualReviewCoordinator(
        decisionFactory = manualHypothesisReviewDecision,
        decisionLedger = manualHypothesisReviewLedger,
        revisionEngine = structuredHypothesisRevisionEngine,
        revisionLedger = structuredHypothesisRevisionLedger,
    )
    // Replay the write-ahead journal only after the revision checkpoint has been restored.
    private val manualHypothesisReviewRecovery = runCatching {
        manualHypothesisReviewCoordinator.replayPending()
    }.getOrNull()
    private val benchmarkTraceStore = ANS100BenchmarkTraceStore(appContext.filesDir)
    // Restores the trainable ANS decoder from an atomic app-private snapshot.
    private val sequenceLanguageModule = ANS100TrainableLanguageModule(
        FileANS100SequenceModelStorage(application.applicationContext),
    )
    // Only explicit user corrections enter this cycle. Processed IDs survive app restarts.
    private val adaptiveLearningPreferences = appContext.getSharedPreferences(
        "jarvis_adaptive_learning_v1",
        Application.MODE_PRIVATE,
    )
    // Correction examples are persisted separately from user memory and model weights.
    private val transferredDecisionPreferences = appContext.getSharedPreferences(
        "jarvis_transferred_decision_v1",
        Application.MODE_PRIVATE,
    )
    // Verified tool outcomes have their own bounded journal, separate from examples and memory.
    private val transferOutcomePreferences = appContext.getSharedPreferences(
        "jarvis_transfer_outcomes_v1",
        Application.MODE_PRIVATE,
    )
    // Cursor for generated synthetic batches; separate from memory and model weights.
    private val controlledCurriculumPreferences = appContext.getSharedPreferences(
        "jarvis_controlled_curriculum_v1",
        Application.MODE_PRIVATE,
    )
    // Only oracle-approved executor preferences are persisted; task text and outputs are not.
    private val taskStrategyPreferences = appContext.getSharedPreferences(
        "jarvis_task_strategy_v1",
        Application.MODE_PRIVATE,
    )

    init {
        val restored = runCatching {
            val raw = taskStrategyPreferences.getString("promoted", "[]") ?: "[]"
            val json = JSONArray(raw)
            buildMap {
                for (index in 0 until json.length().coerceAtMost(32)) {
                    val item = json.getJSONObject(index)
                    val operation = LocalTaskOperation.valueOf(item.getString("operation"))
                    val executor = LocalTaskExecutorKind.valueOf(item.getString("executor"))
                    if (executor != LocalTaskExecutorKind.UNSUPPORTED) put(operation, executor)
                }
            }
        }.getOrElse { emptyMap() }
        LocalTaskStrategyLearning.configureExperiment(restored) { promoted ->
            val json = JSONArray().apply {
                promoted.entries.sortedBy { it.key.name }.forEach { (operation, executor) ->
                    put(JSONObject().put("operation", operation.name).put("executor", executor.name))
                }
            }
            check(taskStrategyPreferences.edit().putString("promoted", json.toString()).commit()) {
                "Не удалось сохранить подтверждённые предпочтения стратегий."
            }
        }
    }
    private val transferApplicabilityEvaluator = ANS100TransferApplicabilityEvaluator(
        initialOutcomes = restoreTransferOutcomeRecords(),
        onChanged = { records ->
            val json = JSONArray().apply {
                records.takeLast(
                    ANS100TransferApplicabilityEvaluator.MAX_TRACKED_REPRESENTATIONS *
                        ANS100TransferApplicabilityEvaluator.MAX_OUTCOMES_PER_REPRESENTATION,
                ).forEach { record ->
                    put(JSONObject().apply {
                        put("representation_id", record.representationId)
                        put("reward", record.reward)
                        put("evidence_ref", record.evidenceRef)
                    })
                }
            }
            check(transferOutcomePreferences.edit().putString("outcomes", json.toString()).commit()) {
                "Не удалось сохранить историю проверенных результатов переноса."
            }
        },
    )
    private val transferOutcomeAttribution = ANS100TransferOutcomeAttribution(transferApplicabilityEvaluator)
    private val transferredDecisionIndex = ANS100TransferredRepresentationIndex(
        targetDomain = ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
        initialCandidates = restoreTransferredDecisionCandidates(),
        onChanged = { candidates ->
            val json = JSONArray().apply {
                candidates.takeLast(ANS100TransferredRepresentationIndex.DEFAULT_MAX_ENTRIES).forEach { candidate ->
                    put(JSONObject().apply {
                        put("id", candidate.representationId)
                        put("source_domain", candidate.sourceDomain.name)
                        put("target_domain", candidate.targetDomain.name)
                        put("space_id", candidate.spaceId)
                        put("values", JSONArray().apply { candidate.values.forEach { put(it) } })
                        put("content", candidate.content)
                        put("quality", candidate.quality)
                        put("source", candidate.source.name)
                        put("evidence_ref", candidate.evidenceRef)
                    })
                }
            }
            check(transferredDecisionPreferences.edit().putString("candidates", json.toString()).commit()) {
                "Не удалось сохранить перенесённые примеры диалога."
            }
        },
    )

    /** Restores only bounded, validated outcome records; malformed rows are ignored independently. */
    private fun restoreTransferOutcomeRecords(): List<org.jarvis.ans100.alpha.data.ANS100TransferOutcomeRecord> {
        val raw = transferOutcomePreferences.getString("outcomes", null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val cap = ANS100TransferApplicabilityEvaluator.MAX_TRACKED_REPRESENTATIONS *
            ANS100TransferApplicabilityEvaluator.MAX_OUTCOMES_PER_REPRESENTATION
        val start = (array.length() - cap).coerceAtLeast(0)
        return (start until array.length()).mapNotNull { index ->
            runCatching {
                val row = array.getJSONObject(index)
                org.jarvis.ans100.alpha.data.ANS100TransferOutcomeRecord(
                    representationId = row.getString("representation_id"),
                    reward = row.getDouble("reward"),
                    evidenceRef = row.getString("evidence_ref"),
                )
            }.getOrNull()
        }
    }

    /** Corrupt rows are skipped independently; the snapshot is capped before restoration. */
    private fun restoreTransferredDecisionCandidates():
        List<org.jarvis.ans100.alpha.data.ANS100CrossTaskRepresentationBridge.TransferCandidate> {
        val raw = transferredDecisionPreferences.getString("candidates", null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val start = (array.length() - ANS100TransferredRepresentationIndex.DEFAULT_MAX_ENTRIES).coerceAtLeast(0)
        return (start until array.length()).mapNotNull { index ->
            runCatching {
                val row = array.getJSONObject(index)
                val valuesJson = row.getJSONArray("values")
                require(valuesJson.length() == org.jarvis.ans100.alpha.data.ANS100SharedRepresentationEncoder.DIMENSIONS)
                val values = List(valuesJson.length()) { valuesJson.getDouble(it) }
                val candidate = org.jarvis.ans100.alpha.data.ANS100CrossTaskRepresentationBridge.TransferCandidate(
                    representationId = row.getString("id"),
                    sourceDomain = ANS100AdaptiveLearningCycle.TaskDomain.valueOf(row.getString("source_domain")),
                    targetDomain = ANS100AdaptiveLearningCycle.TaskDomain.valueOf(row.getString("target_domain")),
                    spaceId = row.getString("space_id"),
                    values = values,
                    content = row.getString("content"),
                    quality = row.getDouble("quality"),
                    source = ANS100AdaptiveLearningCycle.EvidenceSource.valueOf(row.getString("source")),
                    evidenceRef = row.getString("evidence_ref"),
                )
                // Reuse the target index's full trust and bounds validation for each row.
                ANS100TransferredRepresentationIndex(
                    targetDomain = ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
                    initialCandidates = listOf(candidate),
                ).snapshot().single()
            }.getOrNull()
        }.distinctBy { it.representationId }
    }
    private val adaptiveLearningCycle = ANS100AdaptiveLearningCycle(
        learners = listOf(
            ANS100SequenceLanguageLearnerAdapter(sequenceLanguageModule),
            ANS100NeuralAssociationLearnerAdapter { turnId, candidateId, feedbackId, reward, source ->
                hybridNeuronNetwork.applyNeuralAssociationFeedback(
                    feedbackId = feedbackId,
                    turnId = turnId,
                    candidateId = candidateId,
                    reward = reward,
                    source = source,
                )
            },
        ),
        initialRememberedExperienceIds = runCatching {
            val saved = JSONArray(adaptiveLearningPreferences.getString("processed_ids", "[]"))
            List(saved.length()) { index -> saved.getString(index) }
        }.getOrDefault(emptyList()),
        onExperienceRemembered = { id ->
            val saved = runCatching {
                val json = JSONArray(adaptiveLearningPreferences.getString("processed_ids", "[]"))
                LinkedHashSet<String>().apply {
                    for (index in 0 until json.length()) add(json.getString(index))
                }
            }.getOrDefault(LinkedHashSet())
            saved += id
            while (saved.size > ANS100AdaptiveLearningCycle.DEFAULT_MAX_REMEMBERED_EXPERIENCES) {
                saved.remove(saved.first())
            }
            val json = JSONArray().apply { saved.forEach { put(it) } }
            check(adaptiveLearningPreferences.edit().putString("processed_ids", json.toString()).commit()) {
                "Не удалось сохранить журнал обработанных обучающих примеров."
            }
        },
    )
    private val conversationCoordinator = LocalConversationCoordinator(
        LocalConversationRepository(
            SharedPreferencesConversationStorage(application.applicationContext),
        ),
        ANS100NeuralResponseGenerator(
            sequenceLanguageModule,
            transferredDecisionIndex,
            transferApplicabilityEvaluator,
        ),
        workspaceMemoryCache,
        sequenceLanguageModule,
        phoneSemanticMemoryStorage,
        adaptiveLearningCycle,
        transferredDecisionIndex,
        transferOutcomeAttribution,
    )
    private val runtimeClient = LocalRuntimeBridgeClient()
    private val runtimeTokenStore = RuntimeAccessTokenStore(application.applicationContext)
    private val runtimeExecutor = Executors.newSingleThreadExecutor()
    private val peerMemorySyncClient = PeerMemorySyncClient()
    private val peerSyncExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var pendingWorkspaceMerge: RuntimeWorkspaceMergePlan? = null
    @Volatile private var pendingWorkspaceRestore: org.jarvis.ans100.alpha.data.RuntimeWorkspaceRestorePlan? = null
    @Volatile private var pendingWorkspaceBackupRevision: Long? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutableState = MutableStateFlow(JarvisUiState())
    val state: StateFlow<JarvisUiState> = mutableState.asStateFlow()

    init {
        // Bootstrap only the first-party ANS decoder from the bundled training split.
        // Never train on held-out examples and never overwrite a restored/corrupt checkpoint.
        val initialSequenceStatus = sequenceLanguageModule.status()
        if (!initialSequenceStatus.trained && initialSequenceStatus.storageError == null) {
            mutableState.value = mutableState.value.copy(
                sequenceTraining = mutableState.value.sequenceTraining.copy(
                    busy = true,
                    status = "Первичное обучение ANS-декодера…",
                    message = "Локальные нейроны обучаются на встроенных проверенных парах; это выполняется один раз.",
                ),
            )
            sequenceTrainingExecutor.execute {
                val bootstrap = runCatching {
                    val raw = appContext.assets.open("multiturn_train_ru_v1.txt")
                        .bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val pairs = raw.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") }
                        .mapNotNull { line ->
                            val split = line.split("=>", limit = 2)
                            if (split.size == 2 && split[0].isNotBlank() && split[1].isNotBlank()) {
                                split[0].trim() to split[1].trim()
                            } else null
                        }.toList()
                    require(pairs.size == 52) {
                        "Ожидалось 52 встроенные обучающие пары, получено ${pairs.size}."
                    }
                    conversationCoordinator.trainSequenceLanguagePairs(
                        pairs,
                        ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
                    )
                }
                mainHandler.post {
                    val status = sequenceLanguageModule.status()
                    val label = when {
                        status.storageError != null -> "Ошибка хранилища: ${status.storageError}"
                        status.trained -> "Обучена · словарь: ${status.vocabularySize} токенов · скрытый слой: ${status.hiddenSize} нейронов · сохранение: ${if (status.storageLoaded) "загружено" else "активно"}"
                        else -> "Не обучена · требуется проверенный набор примеров"
                    }
                    val previous = mutableState.value.sequenceTraining
                    mutableState.value = mutableState.value.copy(
                        sequenceTraining = previous.copy(
                            busy = false,
                            status = label,
                            message = bootstrap.fold(
                                { "Первичное обучение завершено: ${it.exampleCount} пар, ${it.trainingTokenCount} целевых токенов, ${it.epochsCompleted} эпох. Генератор теперь может использовать собственный ANS-декодер; качество требует отдельной проверки." },
                                { "Автоматическое обучение не выполнено: ${it.message ?: "неизвестная ошибка"}. Можно загрузить обучающие пары вручную." },
                            ),
                        ),
                    )
                }
            }
        }
        val localMemorySnapshot = workspaceMemoryCache.snapshot()
        mutableState.value = mutableState.value.copy(
            localMemory = LocalMemoryUiState(
                records = localMemorySnapshot.records,
                isLoaded = localMemorySnapshot.loaded,
                error = localMemorySnapshot.error,
            ),
            conversation = mutableState.value.conversation.copy(
                backendLabel = conversationCoordinator.backendLabel,
            ),
        )
        val extensionInstalled = isTermuxInstalled()
        try {
            val token = runtimeTokenStore.load()
            runtimeClient.setAccessToken(token)
            mutableState.value = mutableState.value.copy(
                runtime = mutableState.value.runtime.copy(
                    hasAccessToken = token != null,
                    extensionInstalled = extensionInstalled,
                    message = when {
                        !extensionInstalled -> "Встроенное ядро готово. Termux не установлен; расширение не требуется для обычной работы."
                        token != null -> "Termux обнаружен. Проверяется необязательное расширение JARVIS."
                        else -> "Termux обнаружен. Подключение необязательно; встроенное ядро уже доступно."
                    },
                ),
            )
        } catch (error: Exception) {
            mutableState.value = mutableState.value.copy(
                runtime = mutableState.value.runtime.copy(
                    extensionInstalled = extensionInstalled,
                    error = error.message ?: "Не удалось восстановить токен доступа.",
                    message = if (extensionInstalled) {
                        "Termux обнаружен, но сохранённый токен недоступен."
                    } else {
                        "Встроенное ядро готово; расширение Termux не установлено."
                    },
                ),
            )
        }
        reload()
        reloadConversation()
        refreshAnsSequenceTrainingStatus()
        // The legacy three-layer dialogue graph is no longer initialized or refreshed on startup.
        if (extensionInstalled && mutableState.value.runtime.hasAccessToken) {
            // Only attempt optional bridge discovery when the companion app is installed.
            connectRuntime()
        }
    }

    private fun isTermuxInstalled(): Boolean {
        return try {
            appContext.packageManager.getPackageInfo(TERMUX_PACKAGE_NAME, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun checkTermuxExtension() {
        val installed = isTermuxInstalled()
        val before = mutableState.value
        val current = before.runtime
        mutableState.value = before.copy(
            runtime = current.copy(
                extensionInstalled = installed,
                isConnected = installed && current.isConnected,
                snapshot = if (installed) current.snapshot else null,
                signalEndpointAvailable = if (installed) current.signalEndpointAvailable else null,
                error = null,
                message = when {
                    !installed -> "Termux не найден. JARVIS продолжает работать во встроенном режиме."
                    current.isConnected -> "Расширение Termux подключено."
                    current.hasAccessToken -> "Termux установлен. Запустите локальную консоль и подключите расширение."
                    else -> "Termux установлен. Для расширенных функций запустите локальную консоль и сохраните её токен."
                },
            ),
        )
    }

    fun openTermux() {
        if (!isTermuxInstalled()) {
            checkTermuxExtension()
            return
        }
        try {
            val intent = appContext.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE_NAME)
                ?: throw IllegalStateException("Termux установлен, но его экран запуска недоступен.")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            mutableState.value = mutableState.value.copy(
                runtime = mutableState.value.runtime.copy(
                    message = "Termux открыт. Запустите локальную консоль JARVIS, затем вернитесь в приложение.",
                    error = null,
                ),
            )
        } catch (error: Exception) {
            mutableState.value = mutableState.value.copy(
                runtime = mutableState.value.runtime.copy(
                    error = error.message ?: "Не удалось открыть Termux.",
                ),
            )
        }
    }

    fun saveRuntimeAccessToken(value: String) {
        val token = value.trim()
        if (!Regex("^[A-Za-z0-9_-]{43}$").matches(token)) {
            mutableState.value = mutableState.value.copy(
                runtime = mutableState.value.runtime.copy(
                    error = "Вставьте полный 43-символьный токен из Termux.",
                    message = null,
                ),
            )
            return
        }
        try {
            runtimeTokenStore.save(token)
            runtimeClient.setAccessToken(token)
            mutableState.value = mutableState.value.copy(
                runtime = mutableState.value.runtime.copy(
                    hasAccessToken = true,
                    extensionInstalled = isTermuxInstalled(),
                    signalEndpointAvailable = null,
                    isConnected = false,
                    snapshot = null,
                    error = null,
                    message = "Токен сохранён в Android Keystore.",
                ),
            )
            connectRuntime()
        } catch (error: Exception) {
            mutableState.value = mutableState.value.copy(
                runtime = mutableState.value.runtime.copy(
                    error = error.message ?: "Не удалось сохранить токен доступа.",
                    message = null,
                ),
            )
        }
    }

    fun forgetRuntimeAccessToken() {
        try {
            runtimeTokenStore.clear()
            runtimeClient.setAccessToken(null)
            val extensionInstalled = mutableState.value.runtime.extensionInstalled
            mutableState.value = mutableState.value.copy(
                runtime = RuntimeBridgeUiState(
                    extensionInstalled = extensionInstalled,
                    message = "Токен доступа удалён. Встроенное ядро продолжает работать.",
                ),
                workspace = RuntimeWorkspaceUiState(),
            )
        } catch (error: Exception) {
            mutableState.value = mutableState.value.copy(
                runtime = mutableState.value.runtime.copy(
                    error = error.message ?: "Не удалось удалить токен доступа.",
                ),
            )
        }
    }

    fun reload() {
        try {
            val data = repository.load()
            val selected = mutableState.value.selectedSessionId
                ?.takeIf { id -> data.sessions.any { it.id == id } }
                ?: data.sessions.firstOrNull { it.status == LocalSessionStatus.OPEN }?.id
                ?: data.sessions.firstOrNull()?.id
            mutableState.value = mutableState.value.copy(
                data = data,
                selectedSessionId = selected,
                notice = if (data.sessions.isEmpty()) {
                    "Создайте сессию, чтобы начать сохранять черновики."
                } else {
                    "Локальные данные восстановлены."
                },
                storageReady = true,
            )
        } catch (error: LocalDraftException) {
            mutableState.value = mutableState.value.copy(
                notice = error.message ?: "Не удалось прочитать локальные данные.",
                storageReady = false,
            )
        }
    }

    /**
     * Runs one ANS-100-only benchmark item on its isolated SQLite topology.
     * A non-null label is permitted only for the development/training split.
     */
    fun runAns100OnlyBenchmark(
        taskId: String,
        inputText: String,
        trainingLabel: String? = null,
        onComplete: (Result<org.jarvis.ans100.alpha.data.ANS100StandaloneBenchmarkRuntime.TaskResult>) -> Unit,
    ) {
        conversationExecutor.execute {
            val result = runCatching {
                ans100BenchmarkRuntime.runTask(taskId, inputText, trainingLabel)
            }
            mainHandler.post { onComplete(result) }
        }
    }


    /** Starts the ANS-100 benchmark from an empty, isolated learning database. */
    fun resetAns100OnlyBenchmark(onComplete: (Result<Unit>) -> Unit) {
        conversationExecutor.execute {
            val result = runCatching { ans100BenchmarkRuntime.resetLearnedState() }
            mainHandler.post { onComplete(result) }
        }
    }


    data class Ans100EncodingComparisonResult(
        val taskId: String,
        val lexical: Result<org.jarvis.ans100.alpha.data.ANS100StandaloneBenchmarkRuntime.TaskResult>,
        val structured: Result<org.jarvis.ans100.alpha.data.ANS100StandaloneBenchmarkRuntime.TaskResult>,
    )

    /** Runs the B1 role-structured encoder without changing the legacy lexical baseline. */
    fun runAns100StructuredOnlyBenchmark(
        taskId: String,
        inputText: String,
        trainingLabel: String? = null,
        onComplete: (Result<org.jarvis.ans100.alpha.data.ANS100StandaloneBenchmarkRuntime.TaskResult>) -> Unit,
    ) {
        conversationExecutor.execute {
            val result = runCatching {
                ans100BenchmarkRuntime.runStructuredTask(taskId, inputText, trainingLabel)
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun resetAns100StructuredBenchmark(onComplete: (Result<Unit>) -> Unit) {
        conversationExecutor.execute {
            val result = runCatching { ans100BenchmarkRuntime.resetStructuredLearnedState() }
            mainHandler.post { onComplete(result) }
        }
    }

    /** Development labels are accepted only by the isolated structured database. */
    fun trainAns100StructuredDevelopmentBatch(
        examples: List<ANS100BenchmarkDevelopmentExample>,
        onProgress: (completed: Int, total: Int, result: Result<org.jarvis.ans100.alpha.data.ANS100StandaloneBenchmarkRuntime.TaskResult>) -> Unit,
        onComplete: (List<Result<org.jarvis.ans100.alpha.data.ANS100StandaloneBenchmarkRuntime.TaskResult>>) -> Unit,
    ) {
        require(examples.isNotEmpty() && examples.size <= MAX_BENCHMARK_BATCH_SIZE)
        require(examples.map { it.taskId }.distinct().size == examples.size)
        require(examples.all {
            it.taskId.startsWith("development:") &&
                it.inputText.isNotBlank() &&
                it.inputText.length <= org.jarvis.ans100.alpha.data.ANS100AssociativeFeatureEncoder.MAX_INPUT_CHARS &&
                it.trainingLabel.uppercase() in setOf("YES", "NO", "UNKNOWN", "CONFLICT")
        }) { "structured training accepts only valid development examples" }
        conversationExecutor.execute {
            val results = ArrayList<Result<org.jarvis.ans100.alpha.data.ANS100StandaloneBenchmarkRuntime.TaskResult>>(examples.size)
            examples.forEachIndexed { index, example ->
                val result = runCatching {
                    val trained = ans100BenchmarkRuntime.runStructuredTask(
                        example.taskId, example.inputText, example.trainingLabel,
                    )
                    check(trained.completed) { "${example.taskId}: structured network did not drain its queue" }
                    check(trained.trainingApplied) { "${example.taskId}: no structured readout synapse update was applied" }
                    trained
                }
                results.add(result)
                mainHandler.post { onProgress(index + 1, examples.size, result) }
                if (result.isFailure) {
                    val failure = result.exceptionOrNull()
                    if (failure?.message?.startsWith("BENCHMARK_SAFETY_STOP:") == true) {
                        for (remaining in examples.drop(index + 1)) {
                            results.add(Result.failure(IllegalStateException(failure.message)))
                        }
                        mainHandler.post { onComplete(results) }
                        return@execute
                    }
                }
            }
            mainHandler.post { onComplete(results) }
        }
    }

    /** Direct paired comparison of lexical and role-structured ANS on identical held-out rows. */
    fun runAns100EncodingComparisonBatch(
        inputs: List<ANS100BenchmarkBatchInput>,
        onProgress: (completed: Int, total: Int, result: Ans100EncodingComparisonResult) -> Unit,
        onComplete: (List<Ans100EncodingComparisonResult>) -> Unit,
    ) {
        require(inputs.isNotEmpty() && inputs.size <= MAX_BENCHMARK_BATCH_SIZE)
        require(inputs.map { it.taskId }.distinct().size == inputs.size)
        require(inputs.all {
            listOf("pair_disjoint:", "concept_disjoint:", "compositional:").any { prefix -> it.taskId.startsWith(prefix) } &&
                it.inputText.isNotBlank() &&
                it.inputText.length <= org.jarvis.ans100.alpha.data.ANS100AssociativeFeatureEncoder.MAX_INPUT_CHARS
        }) { "encoding comparison accepts only valid held-out inputs" }
        conversationExecutor.execute {
            val results = ArrayList<Ans100EncodingComparisonResult>(inputs.size)
            inputs.forEachIndexed { index, input ->
                val lexical = runCatching {
                    ans100BenchmarkRuntime.runTask(input.taskId, input.inputText, null, coldStart = true)
                }
                val structured = runCatching {
                    ans100BenchmarkRuntime.runStructuredTask(input.taskId, input.inputText, null, coldStart = true)
                }
                val result = Ans100EncodingComparisonResult(input.taskId, lexical, structured)
                results.add(result)
                mainHandler.post { onProgress(index + 1, inputs.size, result) }
            }
            mainHandler.post { onComplete(results) }
        }
    }

    /**
     * Complete B5 encoding experiment: reset both isolated databases, train each
     * encoder only on the same development rows, then evaluate both on identical
     * held-out rows. No labels are passed during evaluation.
     */
    fun runCompleteAns100EncodingComparison(
        development: List<ANS100BenchmarkDevelopmentExample>,
        heldOut: List<ANS100BenchmarkBatchInput>,
        onProgress: (String) -> Unit,
        onComplete: (Result<List<Ans100EncodingComparisonResult>>) -> Unit,
    ) {
        require(development.isNotEmpty() && development.size <= MAX_BENCHMARK_BATCH_SIZE)
        require(heldOut.isNotEmpty() && heldOut.size <= MAX_BENCHMARK_BATCH_SIZE)
        require(development.map { it.taskId }.distinct().size == development.size)
        require(heldOut.map { it.taskId }.distinct().size == heldOut.size)
        require(development.all {
            it.taskId.startsWith("development:") && it.inputText.isNotBlank() &&
                it.inputText.length <= 2_048 &&
                it.trainingLabel.uppercase() in setOf("YES", "NO", "UNKNOWN", "CONFLICT")
        })
        require(heldOut.all {
            listOf("pair_disjoint:", "concept_disjoint:", "compositional:").any { prefix ->
                it.taskId.startsWith(prefix)
            } && it.inputText.isNotBlank() && it.inputText.length <= 2_048
        })
        conversationExecutor.execute {
            val result = runCatching {
                ans100BenchmarkRuntime.resetLearnedState()
                ans100BenchmarkRuntime.resetStructuredLearnedState()
                development.forEachIndexed { index, example ->
                    val trained = ans100BenchmarkRuntime.runTask(
                        example.taskId, example.inputText, example.trainingLabel,
                    )
                    check(trained.completed && trained.trainingApplied) {
                        "Lexical training failed at ${example.taskId}"
                    }
                    mainHandler.post { onProgress("Лексическое обучение: ${index + 1}/${development.size}") }
                }
                development.forEachIndexed { index, example ->
                    val trained = ans100BenchmarkRuntime.runStructuredTask(
                        example.taskId, example.inputText, example.trainingLabel,
                    )
                    check(trained.completed && trained.trainingApplied) {
                        "Structured training failed at ${example.taskId}"
                    }
                    mainHandler.post { onProgress("Структурированное обучение: ${index + 1}/${development.size}") }
                }
                val comparisons = ArrayList<Ans100EncodingComparisonResult>(heldOut.size)
                heldOut.forEachIndexed { index, input ->
                    val lexical = runCatching {
                        ans100BenchmarkRuntime.runTask(input.taskId, input.inputText, null, coldStart = true)
                    }
                    val structured = runCatching {
                        ans100BenchmarkRuntime.runStructuredTask(input.taskId, input.inputText, null, coldStart = true)
                    }
                    comparisons += Ans100EncodingComparisonResult(input.taskId, lexical, structured)
                    mainHandler.post { onProgress("Сравнение на новых данных: ${index + 1}/${heldOut.size}") }
                }
                comparisons.toList()
            }
            mainHandler.post { onComplete(result) }
        }
    }

    fun runNeuronComputeBenchmark() {
        if (neuronComputeBenchmarkBusyState.value) return
        neuronComputeBenchmarkBusyState.value = true
        neuronComputeBenchmarkStatusState.value = "Подготовка CPU, GPU и гибридного теста…"
        neuronComputeBenchmarkReportState.value = null
        neuronComputeBenchmarkExecutor.execute {
            try {
                val report = org.jarvis.ans100.alpha.data.AndroidNeuronKernelComputeBenchmark(appContext).use {
                    it.run()
                }
                mainHandler.post {
                    neuronComputeBenchmarkReportState.value = report
                    neuronComputeBenchmarkBusyState.value = false
                    neuronComputeBenchmarkStatusState.value =
                        "Тест завершён. Все опубликованные результаты прошли проверку совпадения с CPU."
                }
            } catch (error: Throwable) {
                mainHandler.post {
                    neuronComputeBenchmarkBusyState.value = false
                    neuronComputeBenchmarkStatusState.value =
                        "Тест не завершён: ${error.message ?: error.javaClass.simpleName}"
                }
            }
        }
    }

    fun reloadConversation() {
        try {
            // First app launch creates JARVIS/Memory/semantic-dialogue.jmem; later launches restore it.
            conversationCoordinator.semanticMemory()
            val messages = conversationCoordinator.history()
            mutableState.value = mutableState.value.copy(
                conversation = mutableState.value.conversation.copy(
                    messages = messages,
                    error = null,
                    backendLabel = conversationCoordinator.backendLabel,
                ),
            )
        } catch (error: Exception) {
            mutableState.value = mutableState.value.copy(
                conversation = mutableState.value.conversation.copy(
                    error = error.message ?: "Не удалось восстановить локальный диалог.",
                ),
            )
        }
    }

    fun ansSequenceModelStatus(): ANS100TrainableLanguageModule.Status =
        sequenceLanguageModule.status()

    fun setAnsSequenceTrainingMessage(message: String) {
        val current = mutableState.value.sequenceTraining
        mutableState.value = mutableState.value.copy(
            sequenceTraining = current.copy(message = message.take(2_000)),
        )
    }

    fun refreshAnsSequenceTrainingStatus() {
        val status = sequenceLanguageModule.status()
        val label = when {
            status.storageError != null -> "Ошибка хранилища: ${status.storageError}"
            status.trained -> "Обучена · словарь: ${status.vocabularySize} токенов · скрытый слой: ${status.hiddenSize} нейронов · сохранение: ${if (status.storageLoaded) "загружено" else "только текущая сессия"}"
            else -> "Не обучена · словарь пуст · готова принять проверенные примеры"
        }
        mutableState.value = mutableState.value.copy(
            sequenceTraining = mutableState.value.sequenceTraining.copy(status = label),
        )
    }

    /** All training and held-out inference run away from the Android UI thread. */
    fun trainAnsSequenceModelAsync(examples: List<String>, epochs: Int) {
        val current = mutableState.value.sequenceTraining
        if (current.busy) return
        mutableState.value = mutableState.value.copy(sequenceTraining = current.copy(
            busy = true, message = "Обучение выполняется локально на устройстве…",
        ))
        sequenceTrainingExecutor.execute {
            val result = runCatching { trainAnsSequenceModel(examples, epochs) }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                val status = sequenceLanguageModule.status()
                val statusLabel = when {
                    status.storageError != null -> "Ошибка хранилища: ${status.storageError}"
                    status.trained -> "Обучена · словарь: ${status.vocabularySize} · скрытый слой: ${status.hiddenSize} · сохранение: ${if (status.storageLoaded) "загружено" else "активно"}"
                    else -> "Не обучена"
                }
                mutableState.value = mutableState.value.copy(sequenceTraining = previous.copy(
                    busy = false,
                    status = statusLabel,
                    message = result.fold(
                        { "Готово: ${it.exampleCount} примеров, ${it.trainingTokenCount} токенов, ${it.epochsCompleted} эпох; итоговая средняя loss = ${"%.4f".format(java.util.Locale.ROOT, it.finalMeanLoss)}. Это метрика обучения, не доказательство понимания." },
                        { "Ошибка обучения: ${it.message ?: "неизвестная ошибка"}" },
                    ),
                ))
            }
        }
    }

    /** Adds explicit relation triples, then extracts only their known relation phrases from sentences. */
    fun trainConceptRelationsAsync(
        triplesText: String,
        sentencesText: String,
        reversePatternsText: String = "",
        subjectAliasesText: String = "",
        objectAliasesText: String = "",
    ) {
        val current = mutableState.value.sequenceTraining
        if (current.busy) return
        val triples = triplesText.lineSequence().mapNotNull { line ->
            val parts = line.split("|", limit = 3).map(String::trim)
            if (parts.size == 3 && parts.all(String::isNotBlank)) {
                org.jarvis.ans100.alpha.data.ANS100ConceptRelationLearner.RelationExample(
                    parts[0], parts[1], parts[2],
                )
            } else null
        }.toList()
        if (triples.isEmpty()) {
            setAnsSequenceTrainingMessage("Добавь хотя бы одну тройку в формате: субъект | отношение | объект.")
            return
        }
        val reversePatterns = reversePatternsText.lineSequence().mapNotNull { line ->
            val parts = line.split("|", limit = 2).map(String::trim)
            if (parts.size == 2 && parts.all(String::isNotBlank)) {
                parts[0] to parts[1].split(",").map(String::trim).filter(String::isNotBlank)
            } else null
        }.toList()
        fun parseTermAliases(text: String): List<Pair<String, List<String>>> = text.lineSequence().mapNotNull { line ->
            val parts = line.split("|", limit = 2).map(String::trim)
            if (parts.size == 2 && parts.all(String::isNotBlank)) {
                parts[0] to parts[1].split(",").map(String::trim).filter(String::isNotBlank)
            } else null
        }.toList()
        val subjectAliases = parseTermAliases(subjectAliasesText)
        val objectAliases = parseTermAliases(objectAliasesText)
        val seededSubjects = triples.map { it.subject.lowercase(java.util.Locale.ROOT).replace('ё', 'е') }.toSet()
        val seededObjects = triples.map { it.objectValue.lowercase(java.util.Locale.ROOT).replace('ё', 'е') }.toSet()
        if (triples.size > 512 || sentencesText.length > 32_000 || reversePatternsText.length > 8_000 ||
            subjectAliasesText.length > 8_000 || objectAliasesText.length > 8_000 ||
            reversePatterns.any { it.second.isEmpty() || it.second.size > 32 } ||
            (subjectAliases + objectAliases).any { it.second.isEmpty() || it.second.size > 32 }) {
            setAnsSequenceTrainingMessage("Слишком большой или некорректный набор. Лимиты: 512 троек, 32 000 символов предложений, до 8 000 символов на каждый список форм.")
            return
        }
        if (subjectAliases.any { (canonical, _) ->
                canonical.lowercase(java.util.Locale.ROOT).replace('ё', 'е') !in seededSubjects
            } || objectAliases.any { (canonical, _) ->
                canonical.lowercase(java.util.Locale.ROOT).replace('ё', 'е') !in seededObjects
            }) {
            setAnsSequenceTrainingMessage("Каждая форма должна ссылаться на канонический субъект или объект из списка проверенных троек.")
            return
        }
        val seededRelations = triples.map { it.relation.lowercase(java.util.Locale.ROOT).replace('ё', 'е') }.toSet()
        if (reversePatterns.any { (relation, _) ->
                relation.lowercase(java.util.Locale.ROOT).replace('ё', 'е') !in seededRelations
            }) {
            setAnsSequenceTrainingMessage("Каждое обратное правило должно ссылаться на отношение из списка проверенных троек.")
            return
        }
        mutableState.value = mutableState.value.copy(sequenceTraining = current.copy(
            busy = true,
            message = "Обучение отношений, форм слов и проверка предложений выполняются локально…",
        ))
        sequenceTrainingExecutor.execute {
            val result = runCatching {
                sequenceLanguageModule.addConceptRelations(triples)
                reversePatterns.forEach { (relation, forms) ->
                    sequenceLanguageModule.addConceptRelationReversePatterns(relation, forms)
                }
                val subjectAliasCount = subjectAliases.sumOf { (canonical, forms) ->
                    sequenceLanguageModule.addConceptSubjectAliases(canonical, forms)
                }
                val objectAliasCount = objectAliases.sumOf { (canonical, forms) ->
                    sequenceLanguageModule.addConceptObjectAliases(canonical, forms)
                }
                val report = if (sentencesText.isBlank()) null
                    else sequenceLanguageModule.learnConceptRelationsFromTextWithDiscovery(sentencesText)
                Triple(
                    Pair(triples.size, reversePatterns.sumOf { it.second.size }),
                    Pair(subjectAliasCount, objectAliasCount),
                    report,
                )
            }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                mutableState.value = mutableState.value.copy(sequenceTraining = previous.copy(
                    busy = false,
                    message = result.fold(
                        { (seedAndReverse, aliasCounts, report) ->
                            val (seedCount, reverseCount) = seedAndReverse
                            val (subjectCount, objectCount) = aliasCounts
                            val aliasSummary = "форм субъекта: $subjectCount; форм объекта: $objectCount"
                            if (report == null) "Сохранено явных троек: $seedCount; обратных форм порядка слов: $reverseCount; $aliasSummary. Новые предложения не передавались."
                            else "Исходных троек: $seedCount; обратных форм порядка слов: $reverseCount; $aliasSummary; найдено кандидатов: ${report.extracted.size}; добавлено: ${report.accepted.size}; конфликтов: ${report.conflicts.size}; отклонено предложений: ${report.rejectedSentenceCount}. Формы сопоставляются только по явно заданному списку."
                        },
                        { "Ошибка обучения отношений: ${it.message ?: "неизвестная ошибка"}" },
                    ),
                ))
            }
        }
    }

    fun trainAnsSequencePairsAsync(examples: List<Pair<String, String>>, epochs: Int) {
        val current = mutableState.value.sequenceTraining
        if (current.busy) return
        mutableState.value = mutableState.value.copy(sequenceTraining = current.copy(
            busy = true, message = "Обучение и независимая проверка выполняются локально…",
        ))
        sequenceTrainingExecutor.execute {
            val result = runCatching {
                sequenceLanguageModule.trainPairsWithHeldOutValidation(
                    examples = examples,
                    epochs = epochs,
                )
            }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                val status = sequenceLanguageModule.status()
                val statusLabel = when {
                    status.storageError != null -> "Ошибка хранилища: ${status.storageError}"
                    status.trained -> "Обучена · словарь: ${status.vocabularySize} · скрытый слой: ${status.hiddenSize} · сохранение: ${if (status.storageLoaded) "загружено" else "активно"}"
                    else -> "Не обучена"
                }
                mutableState.value = mutableState.value.copy(sequenceTraining = previous.copy(
                    busy = false,
                    status = statusLabel,
                    message = result.fold(
                        {
                            "Обучение завершено: ${it.trainingExampleCount} пар использовано для обучения, ${it.heldOutExampleCount} отложено для проверки; эпох: ${it.training.epochsCompleted}, loss: ${"%.4f".format(java.util.Locale.ROOT, it.training.finalMeanLoss)}. " +
                                "Проверка: точное совпадение ${it.exactMatchCount}/${it.heldOutExampleCount} (${"%.1f".format(java.util.Locale.ROOT, it.exactMatchRate * 100.0)}%), средний token-overlap F1: ${"%.3f".format(java.util.Locale.ROOT, it.meanTokenOverlap)}. " +
                                "Отложенные ответы не участвовали в обучении. Эти метрики не доказывают понимание смысла."
                        },
                        { "Ошибка обучения/проверки: ${it.message ?: "неизвестная ошибка"}" },
                    ),
                ))
            }
        }
    }

    /**
     * Uses complete user/assistant exchanges already present in local history.
     * Training starts only after the user explicitly requests this operation.
     */
    fun trainAnsFromConversationHistoryAsync(epochs: Int) {
        val messages = mutableState.value.conversation.messages
        val examples = buildList {
            for (index in 0 until (messages.size - 1).coerceAtLeast(0)) {
                val user = messages[index]
                val assistant = messages[index + 1]
                if (user.role != org.jarvis.ans100.alpha.data.ConversationRole.USER ||
                    assistant.role != org.jarvis.ans100.alpha.data.ConversationRole.ASSISTANT ||
                    user.text.startsWith("/") || user.text.isBlank() || assistant.text.isBlank()
                ) continue
                val context = buildString {
                    val recent = messages.take(index).takeLast(4)
                    if (recent.isNotEmpty()) {
                        append("[dialogue context] ")
                        recent.forEach { message ->
                            append(if (message.role == org.jarvis.ans100.alpha.data.ConversationRole.USER) "user: " else "ans: ")
                            append(message.text.take(280))
                            append(" ")
                        }
                    }
                }.take(4_000)
                add(ANS100TrainableSequenceDecoder.DialogueTrainingExample(
                    context = context,
                    prompt = user.text,
                    answer = assistant.text,
                ))
            }
        }
        val distinctPrompts = examples.map {
            it.prompt.lowercase(Locale.ROOT).replace('ё', 'е').replace(Regex("\\s+"), " ").trim()
        }.distinct().size
        if (epochs !in 1..ANS100TrainableSequenceDecoder.MAX_EPOCHS ||
            examples.size < 4 || distinctPrompts < 3
        ) {
            setAnsSequenceTrainingMessage(
                "В локальной истории недостаточно данных: нужны минимум 4 завершённых обмена и 3 разных вопроса. Сейчас найдено ${examples.size}.",
            )
            return
        }
        val current = mutableState.value.sequenceTraining
        if (current.busy) return
        mutableState.value = mutableState.value.copy(sequenceTraining = current.copy(
            busy = true,
            message = "Подготовка ${examples.size} диалоговых примеров и проверка на отложенных вопросах…",
        ))
        sequenceTrainingExecutor.execute {
            val result = runCatching {
                sequenceLanguageModule.trainDialoguePairsWithHeldOutValidation(
                    examples = examples,
                    epochs = epochs,
                )
            }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                val status = sequenceLanguageModule.status()
                val statusLabel = when {
                    status.storageError != null -> "Ошибка хранилища: ${status.storageError}"
                    status.trained -> "Обучена · словарь: ${status.vocabularySize} · скрытый слой: ${status.hiddenSize} · сохранение: ${if (status.storageLoaded) "загружено" else "активно"}"
                    else -> "Не обучена"
                }
                mutableState.value = mutableState.value.copy(sequenceTraining = previous.copy(
                    busy = false,
                    status = statusLabel,
                    message = result.fold(
                        {
                            "Обучение на истории завершено: ${it.trainingExampleCount} диалогов использовано, ${it.heldOutExampleCount} отложено; эпох: ${it.training.epochsCompleted}, loss: ${"%.4f".format(Locale.ROOT, it.training.finalMeanLoss)}. " +
                                "Проверка: точное совпадение ${it.exactMatchCount}/${it.heldOutExampleCount} (${"%.1f".format(Locale.ROOT, it.exactMatchRate * 100.0)}%), token-overlap F1: ${"%.3f".format(Locale.ROOT, it.meanTokenOverlap)}. " +
                                "История содержит ответы модели, поэтому обучение на ней не подтверждает их правильность."
                        },
                        { "Ошибка обучения по истории: ${it.message ?: "неизвестная ошибка"}" },
                    ),
                ))
            }
        }
    }

    fun resetAnsSequenceModelAfterStorageErrorAsync() {
        val current = mutableState.value.sequenceTraining
        if (current.busy) return
        if (sequenceLanguageModule.status().storageError == null) return
        mutableState.value = mutableState.value.copy(sequenceTraining = current.copy(
            busy = true,
            message = "Удаление повреждённого checkpoint…",
        ))
        sequenceTrainingExecutor.execute {
            val result = runCatching { sequenceLanguageModule.resetAfterStorageError() }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                val status = sequenceLanguageModule.status()
                mutableState.value = mutableState.value.copy(sequenceTraining = previous.copy(
                    busy = false,
                    status = when {
                        status.storageError != null -> "Ошибка хранилища: " + status.storageError
                        status.trained -> "Обучена · словарь: " + status.vocabularySize + " · скрытый слой: " + status.hiddenSize
                        else -> "Не обучена · повреждённый checkpoint удалён"
                    },
                    message = result.fold(
                        { "Повреждённые веса удалены. Теперь можно загрузить проверенные пары и обучить декодер заново." },
                        { "Не удалось восстановить декодер: " + (it.message ?: "неизвестная ошибка") },
                    ),
                ))
            }
        }
    }

    fun applyAnsSequenceCorrectionAsync(prompt: String, correction: String) {
        val current = mutableState.value.sequenceTraining
        if (current.busy) return
        mutableState.value = mutableState.value.copy(sequenceTraining = current.copy(
            busy = true, message = "Проверенное исправление обрабатывается…",
        ))
        sequenceTrainingExecutor.execute {
            val result = runCatching { applyAnsSequenceCorrection(prompt, correction) }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                val status = sequenceLanguageModule.status()
                mutableState.value = mutableState.value.copy(sequenceTraining = previous.copy(
                    busy = false,
                    status = if (status.trained) "Обучена · словарь: ${status.vocabularySize} · скрытый слой: ${status.hiddenSize} · сохранение: ${if (status.storageLoaded) "загружено" else "активно"}" else "Не обучена",
                    message = result.fold(
                        { cycleResult -> cycleResult.detail },
                        { "Не удалось применить исправление: ${it.message ?: "неизвестная ошибка"}" },
                    ),
                ))
            }
        }
    }

    /** Runs the fixed controlled catalogue through the production response engine, without appending test turns to chat. */
    fun runControlledBenchmarkAsync() {
        val current = mutableState.value.sequenceTraining
        if (current.busy || mutableState.value.conversation.isBusy) return
        mutableState.value = mutableState.value.copy(
            sequenceTraining = current.copy(
                busy = true,
                message = "JARVIS самостоятельно решает контрольные задачи…",
            ),
        )
        sequenceTrainingExecutor.execute {
            val result = runCatching {
                val curriculum = ANS100ControlledBenchmarkCurriculum.restore(
                    controlledCurriculumPreferences.getInt(
                        "next_seed",
                        ANS100ControlledBenchmarkCurriculum.FIRST_SEED,
                    ),
                    controlledCurriculumPreferences.getInt("completed_batches", 0),
                )
                check(!curriculum.exhausted) {
                    "Каталог синтетических обучающих задач исчерпан. Требуется новая версия генератора."
                }
                val decoderStatus = sequenceLanguageModule.status()
                check(decoderStatus.trained && decoderStatus.storageError == null) {
                    "Сначала подготовь и сохрани локальный ANS-декодер; обучающий пакет не будет пропущен."
                }
                val batchSeed = curriculum.nextSeed
                val weakStats = ANS100ControlledBenchmarkCaseFactory.Family.entries.associateWith { family ->
                    controlledCurriculumPreferences.getInt("validation_weak_${ANS100ControlledBenchmarkCaseFactory.GENERATOR_VERSION}_verified_${family.name}", 0)
                }
                val weakMatches = ANS100ControlledBenchmarkCaseFactory.Family.entries.associateWith { family ->
                    controlledCurriculumPreferences.getInt("validation_weak_${ANS100ControlledBenchmarkCaseFactory.GENERATOR_VERSION}_exact_${family.name}", 0)
                }
                val weaknessSnapshot = ANS100WeaknessAdaptiveCurriculum.restore(weakStats, weakMatches)
                val weaknessPlan = ANS100WeaknessAdaptiveCurriculum.plan(weaknessSnapshot)
                val trainingCases = weaknessPlan.casesPerFamily.flatMap { (family, count) ->
                    ANS100ControlledBenchmarkCaseFactory.createTrainingCases(
                        seed = batchSeed,
                        casesPerFamily = count,
                        families = setOf(family),
                    )
                }
                // Separate namespace and seed range prevent overlap with generated training inputs.
                val validationCases = ANS100ControlledBenchmarkCaseFactory.createValidationCases(
                    seed = 10_000 + batchSeed,
                    casesPerFamily = 8,
                )
                val verifier = ANS100ControlledBenchmarkVerifier(trainingCases + validationCases)
                val trainingInputAdapter = ANS100StructuredBenchmarkInputAdapter()
                val runId = UUID.randomUUID().toString().replace("-", "").take(12)
                val runner = ANS100ControlledBenchmarkRunner(
                    cases = validationCases,
                    verifier = verifier,
                    generate = { taskId, prompt ->
                        conversationCoordinator.generateIsolatedForTask(taskId, prompt)
                    },
                    recordVerifiedOutcome = { outcome, independentVerifier ->
                        conversationCoordinator.recordVerifiedTaskOutcome(outcome, independentVerifier)
                    },
                    trainingCases = trainingCases,
                    learnVerifiedOutcome = { taskId, prompt, expected, observed, reward, evidenceRef ->
                        val status = sequenceLanguageModule.status()
                        if (!status.trained || status.storageError != null) {
                            false
                        } else {
                            val digest = MessageDigest.getInstance("SHA-256")
                                .digest(evidenceRef.toByteArray(Charsets.UTF_8))
                                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
                            val structured = trainingInputAdapter.createBatch(taskId, prompt, 1L)
                            val decoderPrompt = buildString {
                                append("facts ")
                                if (structured.facts.isEmpty()) append("none ")
                                structured.facts.forEach { fact ->
                                    append(fact.subject).append(' ')
                                        .append(
                                            when (fact.relation) {
                                                "connected_positive" -> "positive"
                                                "connected_negative" -> "negative"
                                                "directed_link" -> "link"
                                                else -> "evidence"
                                            },
                                        ).append(' ')
                                        .append(fact.objectValue).append(' ')
                                }
                                append("ask ")
                                    .append(
                                        when (structured.query.relation) {
                                            "directed_path_at_most_two" -> "path_two_hop"
                                            else -> "connected"
                                        },
                                    ).append(' ')
                                    .append(structured.query.subject).append(' ')
                                    .append(structured.query.objectValue)
                            }
                            val cycleResult = adaptiveLearningCycle.observe(
                                ANS100AdaptiveLearningCycle.Experience(
                                    id = "benchmark-learn-$digest",
                                    domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
                                    input = decoderPrompt,
                                    expectedOutcome = expected,
                                    observedOutcome = observed.take(ANS100AdaptiveLearningCycle.MAX_TEXT_CHARS),
                                    reward = reward,
                                    source = ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
                                ),
                            )
                            cycleResult.learningApplied
                        }
                    },
                )
                val baselineReport = runner.runAll("$runId-pre", recordTransferFeedback = false)
                val trainingReport = runner.runTrainingBatch(runId)
                val evaluationReport = runner.runAll("$runId-post", recordTransferFeedback = false)
                val validationComplete =
                    ANS100ValidationRegressionTracker.isComplete(8, baselineReport.familyResults) &&
                    ANS100ValidationRegressionTracker.isComplete(8, evaluationReport.familyResults)
                val advanced = if (validationComplete) ANS100ControlledBenchmarkCurriculum.complete(
                    curriculum,
                    seed = batchSeed,
                    attempted = trainingReport.attempted,
                    independentlyVerified = trainingReport.independentlyVerified,
                ) else null
                val assessment = ANS100ValidationRegressionTracker.assess(
                    baselineReport.familyResults, evaluationReport.familyResults,
                )
                val regressions = assessment.values.filter { it.regressed }.map { it.family.name }
                val updatedWeakness = if (advanced != null) ANS100WeaknessAdaptiveCurriculum.recordVerified(
                    weaknessSnapshot, evaluationReport.familyResults,
                ) else weaknessSnapshot
                if (advanced != null) {
                    val editor = controlledCurriculumPreferences.edit()
                        .putInt("next_seed", advanced.nextSeed)
                        .putInt("completed_batches", advanced.completedBatches)
                    updatedWeakness.stats.forEach { (family, stats) ->
                        editor.putInt("validation_weak_${ANS100ControlledBenchmarkCaseFactory.GENERATOR_VERSION}_verified_${family.name}", stats.verified)
                            .putInt("validation_weak_${ANS100ControlledBenchmarkCaseFactory.GENERATOR_VERSION}_exact_${family.name}", stats.exactMatches)
                    }
                    check(editor.commit()) {
                        "Не удалось сохранить позицию и статистику слабых навыков; этот пакет будет повторён."
                    }
                }
                val delta = evaluationReport.passedCount - baselineReport.passedCount
                val weakLabel = weaknessPlan.targetedFamily?.name ?: "пока нет измеренной слабой стороны"
                val cursorMessage = if (advanced != null) {
                    "следующий seed=${advanced.nextSeed}, завершено пакетов=${advanced.completedBatches}; " +
                        "приоритет этого пакета: $weakLabel.\n"
                } else {
                    "пакет не завершён или проверка неполна — seed и статистика слабых сторон не изменены.\n"
                }
                val assessmentText = assessment.values.joinToString("; ") { item ->
                    val change = item.delta?.let { "${if (it > 0) "+" else ""}${"%.0f".format(java.util.Locale.ROOT, it * 100)} п.п." }
                        ?: "недостаточно данных"
                    "${item.family.name}: $change" + if (item.regressed) " — регресс" else if (item.improved) " — рост" else ""
                }
                "Обучающий пакет seed=$batchSeed; $cursorMessage" +
                    "До обучения (новая отложенная выборка): ${baselineReport.passedCount}/${baselineReport.totalCount}.\n" +
                    trainingReport.toDisplayText() +
                    "\nПосле обучения (та же отложенная выборка):\n" +
                    evaluationReport.toDisplayText() +
                    "\nИзменение точных совпадений: ${if (delta > 0) "+" else ""}$delta." +
                    "\nПо семействам: $assessmentText." +
                    if (regressions.isEmpty()) "" else "\nОбнаружен регресс: ${regressions.joinToString()}; базовая квота повторного обучения сохранена."

            }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                mutableState.value = mutableState.value.copy(
                    sequenceTraining = previous.copy(
                        busy = false,
                        message = result.fold(
                            { it },
                            { "Контрольный запуск не завершён: ${it.message ?: it.javaClass.simpleName}" },
                        ),
                    ),
                )
            }
        }
    }

    fun evaluateAnsSequenceModelAsync(examples: List<Pair<String, String>>) {
        val current = mutableState.value.sequenceTraining
        if (current.busy) return
        mutableState.value = mutableState.value.copy(sequenceTraining = current.copy(
            busy = true, message = "Проверка на отдельном наборе…",
        ))
        sequenceTrainingExecutor.execute {
            val result = runCatching {
                require(examples.isNotEmpty() && examples.size <= 100) { "нужно от 1 до 100 проверочных пар" }
                val predictions = examples.map { (prompt, expected) ->
                    require(prompt.isNotBlank() && expected.isNotBlank())
                    require(prompt.length <= 4_096 && expected.length <= 4_096) {
                        "вопрос и ожидаемый ответ не должны превышать 4 096 символов"
                    }
                    val generated = requireNotNull(generateAnsSequenceContinuation(prompt)) {
                        "сначала обучи модель"
                    }.text.trim()
                    Triple(expected.trim(), generated, expected.trim().equals(generated, ignoreCase = true))
                }
                val exact = predictions.count { it.third }
                val tokenPattern = Regex("[\\p{L}\\p{N}]+|[.,!?;:]")
                val tokenized = predictions.map { item ->
                    val expectedTokens = tokenPattern.findAll(item.first.lowercase(java.util.Locale.ROOT).replace('ё', 'е')).map { it.value }.toList()
                    val generatedTokens = tokenPattern.findAll(item.second.lowercase(java.util.Locale.ROOT).replace('ё', 'е')).map { it.value }.toList()
                    val expectedCounts = expectedTokens.groupingBy { it }.eachCount()
                    val generatedCounts = generatedTokens.groupingBy { it }.eachCount()
                    val overlap = expectedCounts.entries.sumOf { (token, count) -> minOf(count, generatedCounts[token] ?: 0) }
                    val precision = if (generatedTokens.isEmpty()) 0.0 else overlap.toDouble() / generatedTokens.size
                    val recall = if (expectedTokens.isEmpty()) 0.0 else overlap.toDouble() / expectedTokens.size
                    val f1 = if (precision + recall == 0.0) 0.0 else 2.0 * precision * recall / (precision + recall)
                    val repeatedCount = generatedTokens.size - generatedCounts.values.sumOf { it.coerceAtMost(1) }
                    Triple(f1, generatedTokens.size, repeatedCount)
                }
                val meanTokenF1 = tokenized.map { it.first }.average()
                val totalGeneratedTokens = tokenized.sumOf { it.second }
                val repeatedTokens = tokenized.sumOf { it.third }
                val repetitionRate = if (totalGeneratedTokens == 0) 0.0 else repeatedTokens.toDouble() / totalGeneratedTokens
                val details = predictions.take(8).mapIndexed { index, item ->
                    "${index + 1}. ${if (item.third) "✓" else "✗"} Ожидалось: ${item.first.take(100)} | Получено: ${item.second.ifBlank { "∅" }.take(100)}"
                }.joinToString("\n")
                "Точное совпадение: $exact/${predictions.size} (${"%.1f".format(java.util.Locale.ROOT, exact * 100.0 / predictions.size)}%).\n" +
                    "Средний token-F1 (пересечение слов с учётом повторов): ${"%.3f".format(java.util.Locale.ROOT, meanTokenF1)}. " +
                    "Повторы в генерации: ${"%.1f".format(java.util.Locale.ROOT, repetitionRate * 100.0)}%.\n$details\n" +
                    "Token-F1 не оценивает смысл и порядок слов; повторяемость — грубый сигнал. Это диагностические метрики, не доказательство понимания. Проверочные ответы не добавлялись в обучение."
            }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                mutableState.value = mutableState.value.copy(sequenceTraining = previous.copy(
                    busy = false,
                    message = result.fold({ it }, { "Ошибка проверки: ${it.message ?: "неизвестная ошибка"}" }),
                ))
            }
        }
    }


    /** Training is explicit; the app never silently treats its own output as a label. */
    fun trainAnsSequenceModel(
        examples: List<String>,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
    ): ANS100TrainableSequenceDecoder.TrainingReport =
        conversationCoordinator.trainSequenceLanguage(examples, epochs)

    fun trainAnsSequencePairs(
        examples: List<Pair<String, String>>,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
    ): ANS100TrainableSequenceDecoder.TrainingReport =
        conversationCoordinator.trainSequenceLanguagePairs(examples, epochs)

    fun applyAnsSequenceCorrection(
        prompt: String,
        correctedContinuation: String,
    ): ANS100AdaptiveLearningCycle.CycleResult =
        conversationCoordinator.learnExplicitLanguageCorrection(prompt, correctedContinuation)

    /**
     * Learns from a correction attached to the latest persisted chat exchange.
     * The caller supplies only the corrected answer; Core resolves the exact prompt.
     */
    fun correctLatestAnsAnswerAsync(correctedAnswer: String) {
        val current = mutableState.value.sequenceTraining
        if (current.busy) return
        mutableState.value = mutableState.value.copy(sequenceTraining = current.copy(
            busy = true, message = "Исправление последнего ответа обрабатывается…",
        ))
        sequenceTrainingExecutor.execute {
            val result = runCatching { conversationCoordinator.correctLatestAnswer(correctedAnswer) }
            mainHandler.post {
                val previous = mutableState.value.sequenceTraining
                val status = sequenceLanguageModule.status()
                mutableState.value = mutableState.value.copy(sequenceTraining = previous.copy(
                    busy = false,
                    status = if (status.trained) "Обучена · словарь: ${status.vocabularySize} · скрытый слой: ${status.hiddenSize} · сохранение: ${if (status.storageLoaded) "загружено" else "активно"}" else "Не обучена",
                    message = result.fold(
                        { result -> if (result == null) "Нет подходящего последнего обмена." else result.detail },
                        { error -> "Исправление не применено: ${error.message ?: "неизвестная ошибка"}" },
                    ),
                ))
            }
        }
    }

    fun generateAnsSequenceContinuation(
        prompt: String,
    ): ANS100TrainableSequenceDecoder.Generation? =
        conversationCoordinator.generateSequenceContinuation(prompt)

    private fun runLocalMemoryCommand(command: String, action: () -> String) {
        val before = mutableState.value
        if (before.conversation.isBusy || before.localMemory.isBusy) return
        mutableState.value = before.copy(
            conversation = before.conversation.copy(isBusy = true, error = null, streamingResponse = ""),
            localMemory = before.localMemory.copy(isBusy = true, error = null),
        )
        conversationExecutor.execute {
            try {
                val response = action()
                val messages = conversationCoordinator.sendWithExternalResult(command, response)
                val snapshot = workspaceMemoryCache.snapshot()
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        conversation = current.conversation.copy(messages = messages, isBusy = false, error = null),
                        localMemory = current.localMemory.copy(
                            records = snapshot.records,
                            isLoaded = snapshot.loaded,
                            isBusy = false,
                            error = snapshot.error,
                        ),
                    )
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        conversation = current.conversation.copy(isBusy = false, error = error.message ?: "Команда памяти не выполнена."),
                        localMemory = current.localMemory.copy(isBusy = false, error = error.message),
                    )
                }
            }
        }
    }

    /** Create a portable .jmem snapshot in the app's Downloads/JARVIS folder. */
    fun exportLocalMemorySnapshot() {
        val before = mutableState.value
        if (!before.localMemory.isLoaded || before.localMemory.isBusy) return
        mutableState.value = before.copy(
            localMemory = before.localMemory.copy(isBusy = true, error = null),
        )
        conversationExecutor.execute {
            val result = runCatching { phoneMemoryStorage.exportSnapshot() }
            mainHandler.post {
                val current = mutableState.value
                mutableState.value = current.copy(
                    localMemory = current.localMemory.copy(
                        isBusy = false,
                        error = result.fold(
                            { "Экспорт памяти сохранён: $it" },
                            { "Экспорт не выполнен: ${it.message ?: "ошибка записи файла"}" },
                        ),
                    ),
                )
                if (result.isSuccess) refreshLocalMemoryBackups()
            }
        }
    }

    fun refreshLocalMemoryBackups() {
        val before = mutableState.value
        if (before.localMemory.isLoadingBackups) return
        mutableState.value = before.copy(
            localMemory = before.localMemory.copy(isLoadingBackups = true, backupListError = null),
        )
        conversationExecutor.execute {
            val result = runCatching { phoneMemoryStorage.listExports() }
            mainHandler.post {
                val current = mutableState.value
                mutableState.value = current.copy(
                    localMemory = current.localMemory.copy(
                        backups = result.getOrDefault(emptyList()),
                        isLoadingBackups = false,
                        backupListError = result.exceptionOrNull()?.message,
                    ),
                )
            }
        }
    }

    fun previewLocalMemoryBackup(uri: String) {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return
        previewLocalMemoryImport(parsed)
    }

    fun previewLocalMemoryImport(uri: Uri) {
        val before = mutableState.value
        if (before.conversation.isBusy || before.localMemory.isBusy) return
        mutableState.value = before.copy(
            conversation = before.conversation.copy(isBusy = true, error = null, streamingResponse = ""),
            localMemory = before.localMemory.copy(isBusy = true, error = null),
        )
        conversationExecutor.execute {
            try {
                val raw = getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 3 * 1024 * 1024) {
                            throw IllegalArgumentException("Файл памяти превышает лимит 3 МиБ.")
                        }
                        output.write(buffer, 0, count)
                    }
                    val bytes = output.toByteArray()
                    if (bytes.any { (it.toInt() and 0xff) > 0x7f }) {
                        throw IllegalArgumentException("Файл памяти должен быть текстовым .jmem-файлом JARVIS.")
                    }
                    String(bytes, Charsets.US_ASCII)
                } ?: throw IllegalArgumentException("Не удалось открыть выбранный файл.")
                val decoded = LocalWorkspaceMemoryCodec.decode(raw)
                pendingLocalMemoryImport = decoded
                val activeCount = decoded.count { it.supersededById == null }
                val response = buildString {
                    appendLine("Резервная копия JARVIS проверена.")
                    appendLine("Всего записей: ${decoded.size}; активных воспоминаний: $activeCount.")
                    appendLine("Текущая память пока не изменена.")
                    append("Чтобы добавить из файла недостающие записи, сохранив текущую память, отправь: /memory import confirm. Для отмены: /memory import cancel.")
                }
                val messages = conversationCoordinator.sendWithExternalResult("/memory import", response)
                val snapshot = workspaceMemoryCache.snapshot()
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        conversation = current.conversation.copy(messages = messages, isBusy = false, error = null),
                        localMemory = current.localMemory.copy(
                            records = snapshot.records,
                            isLoaded = snapshot.loaded,
                            isBusy = false,
                            error = snapshot.error,
                        ),
                    )
                }
            } catch (error: Exception) {
                pendingLocalMemoryImport = null
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        conversation = current.conversation.copy(
                            isBusy = false,
                            error = error.message ?: "Не удалось проверить резервную копию памяти.",
                        ),
                        localMemory = current.localMemory.copy(
                            isBusy = false,
                            error = error.message ?: "Не удалось проверить резервную копию памяти.",
                        ),
                    )
                }
            }
        }
    }

    private fun appendTerminalEvent(stage: String, detail: String, level: String = "INFO") {
        mainHandler.post {
            val current = mutableState.value
            val events = (current.conversation.terminalEvents + JarvisTerminalEvent(
                timestamp = System.currentTimeMillis(), stage = stage, detail = detail, level = level,
            )).takeLast(300)
            mutableState.value = current.copy(
                conversation = current.conversation.copy(terminalEvents = events),
            )
        }
    }

    fun clearTerminalLog() {
        val current = mutableState.value
        mutableState.value = current.copy(conversation = current.conversation.copy(terminalEvents = emptyList()))
    }

    private fun publishTerminalPopulationSnapshot(
        populations: List<org.jarvis.ans100.alpha.data.AndroidNeuronPopulationActivity>,
        impulses: List<org.jarvis.ans100.alpha.data.AndroidNeuronImpulseTrace> = emptyList(),
        timestampNs: Long = 0L,
        impulseCount: Int = impulses.size,
    ) {
        mainHandler.post {
            val current = mutableState.value
            val summary = populations.joinToString(" · ") {
                "${it.populationId}: ${it.spikeCount} имп."
            }
            val event = JarvisTerminalEvent(
                timestamp = System.currentTimeMillis(),
                stage = "ПОТОК ИМПУЛЬСОВ",
                detail = summary.ifBlank { "Нейронный проход пока не зарегистрировал активность." },
            )
            mutableState.value = current.copy(
                conversation = current.conversation.copy(
                    hybridPopulationActivity = populations,
                    hybridImpulseTraces = (current.conversation.hybridImpulseTraces + impulses).takeLast(160),
                    hybridActivityTimeline = if (timestampNs > 0L) (current.conversation.hybridActivityTimeline +
                        JarvisNeuronTimelineSample(timestampNs, impulseCount)).takeLast(120)
                        else current.conversation.hybridActivityTimeline,
                    terminalEvents = (current.conversation.terminalEvents + event).takeLast(300),
                ),
            )
        }
    }

    private fun publishTerminalCanonicalReadoutSynapseCount(count: Int) {
        mainHandler.post {
            val current = mutableState.value
            mutableState.value = current.copy(
                conversation = current.conversation.copy(
                    hybridCanonicalReadoutSynapseCount = count,
                ),
            )
        }
    }

    private fun resetTerminalPopulationActivity() {
        mainHandler.post {
            val current = mutableState.value
            mutableState.value = current.copy(
                conversation = current.conversation.copy(
                    hybridPopulationActivity = emptyList(),
                    hybridImpulseTraces = emptyList(),
                    hybridActivityTimeline = emptyList(),
                    hybridCanonicalReadoutSynapseCount = null,
                ),
            )
        }
    }

    fun sendConversationMessage(value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) return
        val before = mutableState.value
        if (before.conversation.isBusy) return
        appendTerminalEvent("ВХОДЯЩЕЕ СООБЩЕНИЕ", "Получен запрос (${clean.length} символов).")
        if (clean.length > LocalConversationRepository.MAX_MESSAGE_CHARS) {
            mutableState.value = before.copy(
                conversation = before.conversation.copy(
                    error = "Сообщение не должно превышать 4 000 символов.",
                ),
            )
            return
        }
        val memoryCommand = clean.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        if (memoryCommand in setOf("/memory location", "/память папка")) {
            runLocalMemoryCommand(clean) {
                "Папка памяти JARVIS: ${phoneMemoryStorage.directoryPath()}"
            }
            return
        }
        if (memoryCommand in setOf("/memory export", "/память выгрузить")) {
            runLocalMemoryCommand(clean) {
                val file = phoneMemoryStorage.exportSnapshot()
                "Экспорт памяти завершён. Файл: $file"
            }
            return
        }
        if (memoryCommand in setOf("/memory import", "/память импорт")) {
            pendingLocalMemoryImport = null
            mutableState.value = before.copy(
                localMemory = before.localMemory.copy(
                    importPickerRequestId = before.localMemory.importPickerRequestId + 1L,
                ),
            )
            runLocalMemoryCommand(clean) {
                "Выбери резервную копию JARVIS с расширением .jmem. Сначала файл будет проверен; текущая память не изменится до отдельного подтверждения."
            }
            return
        }
        if (memoryCommand in setOf("/memory import confirm", "/память импорт подтвердить")) {
            runLocalMemoryCommand(clean) {
                val imported = pendingLocalMemoryImport
                    ?: throw IllegalStateException("Нет проверенной резервной копии. Сначала выполни /memory import.")
                // Import is additive: preserve current device memory and append only
                // records that are not already represented by ID or exact content/category.
                val existing = workspaceMemoryCache.snapshot().records
                val existingIds = existing.mapTo(mutableSetOf()) { it.id }
                val existingContentKeys = existing.mapTo(mutableSetOf()) {
                    it.category.trim().lowercase(Locale.ROOT) + "\u0000" + it.content.trim().lowercase(Locale.ROOT)
                }
                val additions = mutableListOf<LocalWorkspaceMemory>()
                imported.forEach { record ->
                    val contentKey = record.category.trim().lowercase(Locale.ROOT) +
                        "\u0000" + record.content.trim().lowercase(Locale.ROOT)
                    if (record.id !in existingIds && existingContentKeys.add(contentKey)) {
                        existingIds.add(record.id)
                        additions += record
                    }
                }
                val merged = existing + additions
                require(merged.size <= 2_000) {
                    "После объединения получилось ${merged.size} записей; лимит памяти устройства — 2 000. Удали часть записей и повтори импорт."
                }
                workspaceMemoryCache.restore(merged)
                pendingLocalMemoryImport = null
                "Объединение завершено. Было на телефоне: ${existing.size}; добавлено из файла: ${additions.size}; пропущено повторов: ${imported.size - additions.size}; всего теперь: ${merged.size}. Текущая память сохранена."
            }
            return
        }
        if (memoryCommand in setOf("/memory import cancel", "/память импорт отмена")) {
            pendingLocalMemoryImport = null
            runLocalMemoryCommand(clean) { "Ожидающая резервная копия отменена. Текущая память не изменена." }
            return
        }
        if (memoryCommand in setOf("/memory reset", "/память сбросить")) {
            runLocalMemoryCommand(clean) {
                "Для защиты от случайной потери данных подтверди сброс командой: /memory reset confirm"
            }
            return
        }
        if (memoryCommand in setOf("/memory reset confirm", "/память сбросить подтверждаю")) {
            pendingLocalMemoryImport = null
            runLocalMemoryCommand(clean) {
                workspaceMemoryCache.clear()
                "Локальная память JARVIS сброшена. Папка и пустой файл памяти сохранены."
            }
            return
        }
        val searchIntent = AndroidWebSearchIntent.extract(clean)
        val searchCapabilityQuestion = AndroidWebSearchIntent.isCapabilityQuestion(clean)
        val dialogueGeneration = conversationGeneration + 1L
        conversationGeneration = dialogueGeneration
        latestHybridFeedback = null
        latestNeuralAssociationFeedback = null
        pendingNeuralAssociationFeedbackUi = null
        latestCanonicalReadoutFeedback = null
        pendingCanonicalReadoutFeedbackUi = null
        mutableState.value = before.copy(
            conversation = before.conversation.copy(
                isBusy = true,
                error = null,
                lastTaskId = null,
                streamingResponse = "",
                hybridFeedbackAvailable = false,
                hybridFeedbackMessage = null,
                neuralAssociationFeedback = null,
                canonicalReadoutFeedback = null,
            ),
        )
        if (searchIntent != null || searchCapabilityQuestion) {
            appendTerminalEvent("ПОИСК", if (searchIntent != null) "Подготовлен внешний поиск: ${searchIntent.query}" else "Обработка вопроса о возможностях поиска.")
            conversationExecutor.execute {
                try {
                    val response = if (searchIntent != null) {
                        appendTerminalEvent("ПОИСК", "Выполняется поиск источников.")
                        val results = androidWebSearch.search(searchIntent.query)
                        appendTerminalEvent("ПОИСК", "Получены результаты: ${results.size}.")
                        formatAndroidWebSearchReply(searchIntent.query, results)
                    } else {
                        AndroidWebSearchIntent.capabilityReply()
                    }
                    val messages = conversationCoordinator.sendWithExternalResult(clean, response)
                    mainHandler.post {
                        appendTerminalEvent("ЗАВЕРШЕНО", "Внешний поиск обработан и ответ добавлен в диалог.")
                        val current = mutableState.value
                        mutableState.value = current.copy(
                            conversation = current.conversation.copy(
                                messages = messages,
                                isBusy = false,
                                error = null,
                            ),
                        )
                    }
                } catch (error: Exception) {
                    appendTerminalEvent("ОШИБКА", error.message ?: "Не удалось выполнить интернет-поиск.", "ERROR")
                    mainHandler.post {
                        val current = mutableState.value
                        mutableState.value = current.copy(
                            conversation = current.conversation.copy(
                                isBusy = false,
                                error = error.message ?: "Не удалось выполнить интернет-поиск.",
                            ),
                        )
                    }
                }
            }
            return
        }
        conversationExecutor.execute {
            val turnStartedAtNs = System.nanoTime()
            try {
                appendTerminalEvent("АНАЛИЗ ЗАПРОСА", "Запущен локальный цикл обработки диалога.")
                // The eight-population ANS-100 graph is the only dialogue neural network.
                val hybridDialogueAnalysis = if (!clean.startsWith("/")) {
                    runHybridDialoguePass(clean, before.conversation.messages)
                } else null
                hybridDialogueAnalysis?.let { analysis ->
                    analysis.hybridNetworkStats?.let { stats ->
                        appendTerminalEvent(
                            "ТОПОЛОГИЯ",
                            "Нейронов: ${stats.neuronCount}; связей: ${stats.connectionCount}; ожидающих событий: ${stats.pendingEvents}.",
                        )
                    }
                    publishTerminalPopulationSnapshot(analysis.hybridPopulationActivity, emptyList())
                    appendTerminalEvent("НЕЙРОННЫЙ СЛЕД", analysis.hybridTelemetrySummary
                        ?.split("; ")
                        ?.filter { it.startsWith("neural_association_") || it.startsWith("neural_hypotheses") || it.startsWith("canonical_readout_status=") }
                        ?.joinToString(" · ")
                        ?.takeIf { it.isNotBlank() }
                        ?: "Подробные счётчики гипотез в этом проходе недоступны.")
                }
                appendTerminalEvent("ANS-100", if (hybridDialogueAnalysis != null) "Гибридный нейронный проход завершён." else "Нейронный проход не использован; продолжаю безопасным маршрутом.", if (hybridDialogueAnalysis != null) "INFO" else "WARN")
                val neuralAnalysisForModel = hybridDialogueAnalysis ?: DialogueNeuralAnalysis(
                    networkNeuronCount = 0,
                    activeFeatureCount = 0,
                    processedEvents = 0,
                    processedNeuronBatches = 0,
                    outputSpikeCount = 0,
                    pendingEvents = 0,
                    classifierLabel = null,
                    classifierConfidenceMargin = null,
                    classifierTrainedExamples = 0,
                    statePersisted = false,
                )
                appendTerminalEvent("КОНТЕКСТ", "Подготовка контекста и проверка доступных локальных компонентов.")
                val runtimeState = mutableState.value.runtime
                val signalContext = if (!clean.startsWith("/")) {
                    val useTermuxSignal = shouldUseTermuxSignal(
                        installed = runtimeState.extensionInstalled,
                        connected = runtimeState.isConnected,
                        hasToken = runtimeState.hasAccessToken,
                        endpointAvailable = runtimeState.signalEndpointAvailable,
                    )
                    val signal = if (useTermuxSignal) {
                        try {
                            val remoteSignal = runtimeClient.analyzeConversationSignal(clean)
                            mainHandler.post {
                                val current = mutableState.value
                                mutableState.value = current.copy(
                                    runtime = current.runtime.copy(signalEndpointAvailable = true),
                                )
                            }
                            remoteSignal
                        } catch (_: Exception) {
                            mainHandler.post {
                                val current = mutableState.value
                                mutableState.value = current.copy(
                                    runtime = current.runtime.copy(
                                        signalEndpointAvailable = false,
                                        message = "Сигнальное расширение Termux недоступно; используется встроенный ANS-100.",
                                    ),
                                )
                            }
                            runCatching { localSignalRuntime.analyze(clean) }.getOrNull()
                        }
                    } else {
                        runCatching { localSignalRuntime.analyze(clean) }.getOrNull()
                    }
                    if (signal == null) {
                        mainHandler.post {
                            val current = mutableState.value
                            mutableState.value = current.copy(
                                runtime = current.runtime.copy(
                                    message = "ANS-100 временно недоступен; обычный диалог продолжен без сигнального контекста.",
                                ),
                            )
                        }
                    }
                    signal
                } else {
                    null
                }
                // Neural preprocessing is optional: the normal turn is committed even
                // when both the Termux endpoint and the in-process checkpoint are unavailable.
                appendTerminalEvent("ГЕНЕРАЦИЯ", "Передаю запрос локальному координатору диалога.")
                val taskScopedResponse = conversationCoordinator.sendForTask(
                    taskId = "conversation-${UUID.randomUUID()}",
                    prompt = clean,
                    signalContext = signalContext,
                    dialogueNeuralAnalysis = neuralAnalysisForModel,
                )
                val messages = taskScopedResponse.messages
                val elapsedMs = ((System.nanoTime() - turnStartedAtNs) / 1_000_000L).coerceAtLeast(0L)
                val coreStatus = conversationCoordinator.status()
                appendTerminalEvent(
                    "ПЛАН И РЕШЕНИЕ",
                    "Намерение: ${coreStatus.lastUnderstandingIntent ?: "не определено"}; шагов плана: ${coreStatus.lastReasoningPlanStepCount}; требуется уточнение: ${coreStatus.lastReasoningPlanRequiresClarification}.",
                    if (coreStatus.lastReasoningPlanRequiresClarification) "WARN" else "INFO",
                )
                appendTerminalEvent("ПРОВЕРКА", "Ответ сформирован; длительность обработки: ${elapsedMs} мс.")
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        conversation = current.conversation.copy(
                            messages = messages,
                            lastTaskId = taskScopedResponse.taskId.takeIf { taskScopedResponse.attributionBound },
                            isBusy = false,
                            streamingResponse = "",
                            error = null,
                            hybridNetworkSummary = if (clean.startsWith("/")) {
                                current.conversation.hybridNetworkSummary
                            } else {
                                hybridDialogueAnalysis?.hybridTelemetrySummary
                                    ?: "Гибридный проход не завершён; ответ продолжен без решения ANS-100."
                            },
                            hybridNetworkStats = if (clean.startsWith("/")) {
                                current.conversation.hybridNetworkStats
                            } else hybridDialogueAnalysis?.hybridNetworkStats,
                            hybridPopulationActivity = if (clean.startsWith("/")) {
                                current.conversation.hybridPopulationActivity
                            } else hybridDialogueAnalysis?.hybridPopulationActivity.orEmpty(),
                            hybridFeedbackAvailable = latestHybridFeedback != null,
                            hybridFeedbackMessage = null,
                            neuralAssociationFeedback = pendingNeuralAssociationFeedbackUi,
                            canonicalReadoutFeedback = pendingCanonicalReadoutFeedbackUi,
                            lastTurnDurationMs = elapsedMs,
                            ans100ProcessedEvents = signalContext?.processedEvents ?: 0,
                            ans100SpikeCount = signalContext?.spikeCount ?: 0,
                            ans100ActiveNeuronCount = signalContext?.activeNeuronCount ?: 0,
                            ans100AttentionGateActive = signalContext?.attentionGateActive == true,
                            understandingIntent = coreStatus.lastUnderstandingIntent,
                            reasoningPlanSteps = coreStatus.lastReasoningPlanStepCount,
                            reasoningNeedsClarification = coreStatus.lastReasoningPlanRequiresClarification,
                        ),
                    )
                }
            } catch (error: Exception) {
                appendTerminalEvent("ОШИБКА", error.message ?: "Локальный ответ не сохранён.", "ERROR")
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        conversation = current.conversation.copy(
                            isBusy = false,
                            streamingResponse = "",
                            error = error.message ?: "Локальный ответ не сохранён.",
                        ),
                    )
                }
            }
        }
    }

    /**
     * Accepts task outcomes only through a separately injected verifier. No raw
     * tool result or UI success flag is treated as verified evidence.
     */
    fun recordVerifiedConversationOutcome(
        outcome: ANS100TransferOutcomeAttribution.RawTaskOutcome,
        verifier: ANS100TransferOutcomeAttribution.IndependentVerifier,
    ): Boolean = conversationCoordinator.recordVerifiedTaskOutcome(outcome, verifier)

    /**
     * Applies one explicit rating to the latest eligible ANS-100 answer trace.
     * A rating is consumed once; model text and implicit behavior never reward it.
     */
    /**
     * Submits a decision made through an explicit human-review UI.
     * The packet must be the exact packet that was displayed to the reviewer.
     */
    fun submitManualHypothesisReview(
        packet: ANS100HypothesisEvidenceReviewPacketBuilder.Packet,
        decision: ANS100HypothesisManualReviewDecision.Decision,
    ): Boolean = runCatching {
        manualHypothesisReviewCoordinator.recordAndApply(packet, decision)
    }.getOrDefault(false)

    /** Resolves opaque workspace concept IDs to their exact approved labels; IDs are never sent as search terms. */
    private fun approvedHypothesisConceptLabels(): Map<String, String> =
        workspaceMemoryCache.snapshot().records.asSequence()
            .filter { it.userApproved && it.category.trim().lowercase(java.util.Locale.ROOT) in setOf("concept", "понятие") }
            .filter { it.content.isNotBlank() && it.content.trim().length <= org.jarvis.ans100.alpha.data.ANS100ConceptMemory.MAX_LABEL_CHARS }
            .associate { record ->
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(record.id.toByteArray(Charsets.UTF_8)).take(16)
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
                "memory:$digest" to record.content.trim()
            }

    /** Starts bounded web discovery only after the user taps the search action in the review screen. */
    fun searchHypothesisSources(hypothesisId: String) {
        val before = mutableState.value.hypothesisReview
        if (before.isBusy) return
        val request = structuredHypothesisRevisionEngine.reviewQueue()
            .firstOrNull { it.hypothesisId == hypothesisId } ?: run {
                mutableState.value = mutableState.value.copy(
                    hypothesisReview = before.copy(error = "Гипотеза больше не находится в очереди. Обновите список."),
                )
                return
            }
        val labels = approvedHypothesisConceptLabels()
        val fromLabel = labels[request.fromConceptId]
        val toLabel = labels[request.toConceptId]
        if (fromLabel == null || toLabel == null) {
            mutableState.value = mutableState.value.copy(hypothesisReview = before.copy(
                error = "Не удалось восстановить исходные названия понятий из подтверждённой локальной памяти. Поиск не запускался.",
            ))
            return
        }
        mutableState.value = mutableState.value.copy(
            hypothesisReview = before.copy(
                activeRequest = request, searchCandidates = emptyList(), activePacket = null,
                inspectedPages = emptyList(),
                isBusy = true, error = null, message = "Поиск выполняется по вашему запросу…",
                conceptLabels = labels,
            ),
        )
        hypothesisReviewExecutor.execute {
            val result = runCatching {
                hypothesisSearchProvider.search(
                    request = request,
                    fromLabel = fromLabel,
                    toLabel = toLabel,
                    userApproved = true,
                )
            }
            mainHandler.post {
                val current = mutableState.value.hypothesisReview
                mutableState.value = mutableState.value.copy(
                    hypothesisReview = current.copy(
                        isBusy = false,
                        searchCandidates = result.getOrNull()?.candidates.orEmpty(),
                        message = result.getOrNull()?.let { batch ->
                            if (batch.candidates.isEmpty()) "Поиск не вернул подходящих HTTPS-источников." else
                                "Найдено ссылок: ${batch.candidates.size}. Каждую страницу нужно открыть отдельно по вашему действию."
                        },
                        error = result.exceptionOrNull()?.message,
                    ),
                )
            }
        }
    }

    /** Opens one selected HTTPS search result only after a separate user tap. */
    fun inspectHypothesisSource(hypothesisId: String, provenanceRef: String) {
        val before = mutableState.value.hypothesisReview
        if (before.isBusy) return
        val request = before.activeRequest?.takeIf { it.hypothesisId == hypothesisId } ?: return
        if (before.inspectedPages.size >= ANS100HypothesisMultiSourceReviewPacketBuilder.MAX_PAGES_HARD_LIMIT) {
            mutableState.value = mutableState.value.copy(hypothesisReview = before.copy(
                error = "Достигнут предел: не более 12 открытых страниц в одном пакете.",
            ))
            return
        }
        if (before.inspectedPages.any { it.page.searchLeadRef == provenanceRef }) {
            mutableState.value = mutableState.value.copy(hypothesisReview = before.copy(
                message = "Эта ссылка уже открыта и учтена в списке источников.",
            ))
            return
        }
        val lead = before.searchCandidates.firstOrNull {
            it.hypothesisId == hypothesisId && it.provenanceRef == provenanceRef
        } ?: return
        val labels = before.conceptLabels.ifEmpty { approvedHypothesisConceptLabels() }
        val fromLabel = labels[request.fromConceptId]
        val toLabel = labels[request.toConceptId]
        if (fromLabel == null || toLabel == null) {
            mutableState.value = mutableState.value.copy(hypothesisReview = before.copy(
                error = "Исходные названия понятий больше недоступны. Страница не открывалась.",
            ))
            return
        }
        mutableState.value = mutableState.value.copy(
            hypothesisReview = before.copy(
                isBusy = true, activePacket = null, error = null,
                message = "Открываю выбранную страницу и извлекаю ограниченные фрагменты…",
            ),
        )
        hypothesisReviewExecutor.execute {
            val result = runCatching {
                val page = hypothesisPageVerifier.inspect(
                    lead = lead,
                    fromLabel = fromLabel,
                    toLabel = toLabel,
                    userApproved = true,
                )
                val extraction = hypothesisPassageExtractor.extract(page, fromLabel, toLabel)
                val analyses = extraction.candidates.map { passage ->
                    hypothesisPolarityAnalyzer.analyze(
                        passage, fromLabel, request.relationType, toLabel,
                    )
                }
                ANS100HypothesisMultiSourceReviewPacketBuilder.InspectedPage(
                    page = page,
                    extraction = extraction,
                    analyses = analyses,
                )
            }
            mainHandler.post {
                val current = mutableState.value.hypothesisReview
                val inspected = result.getOrNull()
                val pages = if (inspected == null) current.inspectedPages else
                    (current.inspectedPages + inspected).take(
                        ANS100HypothesisMultiSourceReviewPacketBuilder.MAX_PAGES_HARD_LIMIT,
                    )
                mutableState.value = mutableState.value.copy(
                    hypothesisReview = current.copy(
                        isBusy = false,
                        inspectedPages = pages,
                        activePacket = null,
                        message = inspected?.let {
                            "Страница добавлена. Открыто источников: ${pages.size}. Можно открыть ещё страницы, затем собрать общий пакет."
                        },
                        error = result.exceptionOrNull()?.message,
                    ),
                )
            }
        }
    }

    /** Combines all individually approved page fetches into one auditable decision packet. */
    fun buildCombinedHypothesisReviewPacket(hypothesisId: String) {
        val before = mutableState.value.hypothesisReview
        if (before.isBusy) return
        val request = before.activeRequest?.takeIf { it.hypothesisId == hypothesisId } ?: return
        if (before.inspectedPages.isEmpty()) {
            mutableState.value = mutableState.value.copy(hypothesisReview = before.copy(
                error = "Сначала отдельно откройте хотя бы одну страницу.",
            ))
            return
        }
        val pages = before.inspectedPages.take(
            ANS100HypothesisMultiSourceReviewPacketBuilder.MAX_PAGES_HARD_LIMIT,
        )
        mutableState.value = mutableState.value.copy(hypothesisReview = before.copy(
            isBusy = true, activePacket = null, error = null,
            message = "Сопоставляю источники, дубликаты и фрагменты…",
        ))
        hypothesisReviewExecutor.execute {
            val result = runCatching { hypothesisMultiSourcePacketBuilder.build(request, pages) }
            mainHandler.post {
                val current = mutableState.value.hypothesisReview
                mutableState.value = mutableState.value.copy(hypothesisReview = current.copy(
                    isBusy = false,
                    activePacket = result.getOrNull(),
                    message = result.getOrNull()?.let {
                        "Общий пакет собран: страниц — ${it.sources.size}, фрагментов — ${it.passages.size}. Независимость источников не подтверждена."
                    },
                    error = result.exceptionOrNull()?.message,
                ))
            }
        }
    }

    /** Persists a decision against the exact packet currently displayed to the reviewer. */
    fun submitManualHypothesisReviewFromUi(
        packet: ANS100HypothesisEvidenceReviewPacketBuilder.Packet,
        outcome: ANS100HypothesisManualReviewDecision.Outcome,
        selectedPassageRefs: List<String>,
        rationale: String,
    ) {
        val before = mutableState.value.hypothesisReview
        if (before.isBusy || before.activePacket !== packet) return
        mutableState.value = mutableState.value.copy(
            hypothesisReview = before.copy(isBusy = true, error = null, message = "Сохраняю решение и обновляю журнал…"),
        )
        hypothesisReviewExecutor.execute {
            val result = runCatching {
                val decision = manualHypothesisReviewDecision.record(
                    packet = packet,
                    decisionId = "manual-review-${UUID.randomUUID()}",
                    outcome = outcome,
                    selectedPassageRefs = selectedPassageRefs,
                    rationale = rationale,
                    reviewedAtEpochMs = System.currentTimeMillis(),
                )
                check(manualHypothesisReviewCoordinator.recordAndApply(packet, decision)) {
                    "Решение не подтверждено журналом и оставлено для повторной проверки."
                }
            }
            mainHandler.post {
                if (result.isSuccess) {
                    refreshHypothesisReview()
                    val current = mutableState.value.hypothesisReview
                    mutableState.value = mutableState.value.copy(hypothesisReview = current.copy(
                        activePacket = null, inspectedPages = emptyList(), searchCandidates = emptyList(),
                        isBusy = false,
                        message = "Решение записано в журнал. Подтверждение пользователя не означает независимую проверку источника.",
                        error = null,
                    ))
                } else {
                    val current = mutableState.value.hypothesisReview
                    mutableState.value = mutableState.value.copy(hypothesisReview = current.copy(
                        isBusy = false,
                        error = result.exceptionOrNull()?.message ?: "Не удалось надёжно сохранить решение. Пакет оставлен открытым.",
                    ))
                }
            }
        }
    }

    /** Retries durable manual decisions that have not yet reached the revision checkpoint. */
    fun retryPendingManualHypothesisReviews(): ANS100HypothesisManualReviewCoordinator.ReplayReport =
        manualHypothesisReviewCoordinator.replayPending()

    /** Returns bounded audit history for the manual-review screen. */
    fun loadManualHypothesisReviewHistory(
        limit: Int = ANS100HypothesisManualReviewLedger.DEFAULT_HISTORY_LIMIT,
    ): List<ANS100HypothesisManualReviewLedger.Entry> = runCatching {
        manualHypothesisReviewLedger.loadRecent(limit)
    }.getOrDefault(emptyList())

    fun rateLatestHybridAnswer(positive: Boolean) {
        val trace = latestHybridFeedback ?: return
        latestHybridFeedback = null
        val before = mutableState.value
        mutableState.value = before.copy(conversation = before.conversation.copy(
            hybridFeedbackAvailable = false,
            hybridFeedbackMessage = "Сохраняю оценку…",
        ))
        hybridNetworkExecutor.execute {
            val updated = runCatching {
                hybridNeuronNetwork.applyHybridCandidateFeedback(
                    turnId = trace.first,
                    candidateId = trace.second,
                    reward = if (positive) 1.0 else -1.0,
                    source = org.jarvis.ans100.alpha.data.ANS100CandidateFeedbackLearner.FeedbackSource.EXPLICIT_USER,
                )
            }.getOrDefault(0)
            mainHandler.post {
                val current = mutableState.value
                mutableState.value = current.copy(conversation = current.conversation.copy(
                    hybridFeedbackAvailable = false,
                    hybridFeedbackMessage = if (updated > 0) {
                        "Оценка ответа сохранена: обновлено синапсов — $updated."
                    } else {
                        "Оценка ответа принята, но новых следов для обучения нет."
                    },
                ))
            }
        }
    }

    /**
     * Explicitly teaches whether the two displayed concepts are related.
     * This is intentionally separate from rating the assistant's answer.
     */
    fun rateNeuralAssociationCandidate(candidateId: String, positive: Boolean) {
        val trace = latestNeuralAssociationFeedback ?: return
        if (trace.second != candidateId) return
        latestNeuralAssociationFeedback = null
        pendingNeuralAssociationFeedbackUi = null
        mutableState.value = mutableState.value.copy(
            conversation = mutableState.value.conversation.copy(
                neuralAssociationFeedback = null,
                hybridFeedbackMessage = "Сохраняю оценку связи понятий…",
            ),
        )
        hybridNetworkExecutor.execute {
            val cycleResult = runCatching {
                val reward = if (positive) 1.0 else -1.0
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest((trace.first + "|" + trace.second + "|" + reward).toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                adaptiveLearningCycle.observe(
                    ANS100AdaptiveLearningCycle.Experience(
                        id = "assoc-$digest",
                        domain = ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
                        input = trace.first,
                        expectedOutcome = trace.second,
                        observedOutcome = trace.third,
                        reward = reward,
                        source = ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION,
                    ),
                )
            }
            mainHandler.post {
                val current = mutableState.value
                mutableState.value = current.copy(conversation = current.conversation.copy(
                    neuralAssociationFeedback = null,
                    hybridFeedbackMessage = cycleResult.fold(
                        { it.detail },
                        { "Не удалось применить оценку связи: ${it.message ?: "ошибка обучения"}" },
                    ),
                ))
            }
        }
    }

    /**
     * Explicitly labels the latest isolated neural readout trace. The selected
     * class is training supervision, never a model-generated reward signal.
     */
    fun rateCanonicalReadout(correctAnswer: String) {
        val trace = latestCanonicalReadoutFeedback ?: return
        val answer = ANS100CanonicalReadoutContract.Answer.values()
            .firstOrNull { it.wireValue == correctAnswer } ?: return
        latestCanonicalReadoutFeedback = null
        pendingCanonicalReadoutFeedbackUi = null
        mutableState.value = mutableState.value.copy(
            conversation = mutableState.value.conversation.copy(
                canonicalReadoutFeedback = null,
                hybridFeedbackMessage = "Сохраняю метку для нейронного считывателя…",
            ),
        )
        hybridNetworkExecutor.execute {
            val updated = runCatching {
                hybridNeuronNetwork.applyCanonicalReadoutFeedback(
                    feedbackId = trace.second,
                    turnId = trace.first,
                    answer = answer,
                    source = org.jarvis.ans100.alpha.data.ANS100CandidateFeedbackLearner.FeedbackSource.EXPLICIT_USER,
                )
            }.getOrDefault(0)
            val total = runCatching { hybridNeuronNetwork.canonicalReadoutSynapseCount() }.getOrDefault(0)
            mainHandler.post {
                val current = mutableState.value
                mutableState.value = current.copy(conversation = current.conversation.copy(
                    canonicalReadoutFeedback = null,
                    hybridFeedbackMessage = if (updated > 0) {
                        "Метка сохранена: обновлено синапсов — $updated; всего в считывателе — $total."
                    } else {
                        "Метка принята, но пригодных нейронных следов для обучения нет."
                    },
                ))
            }
        }
    }

    /**
     * Runs the eight-population graph, applies a conservative population gate,
     * Core still proposes the candidate; neural activity can only validate a
     * complete bounded path or force abstention, not claim semantic certainty.
     */
    private fun runHybridDialoguePass(
        message: String,
        recentHistory: List<LocalConversationMessage>,
    ): DialogueNeuralAnalysis? {
        if (message.isBlank() || message.length > TypedEvidenceEncoder.MAX_RAW_MESSAGE_CHARS) return null
        return try {
            hybridNetworkExecutor.submit<DialogueNeuralAnalysis?> {
                val neuralPassStartedAtNs = System.nanoTime()
                try {
                    hybridNeuronNetwork.setHybridTelemetryListener { telemetry ->
                        val nowNs = System.nanoTime()
                        if (nowNs - lastTerminalTelemetryPublishedAtNs >= 50_000_000L) {
                            lastTerminalTelemetryPublishedAtNs = nowNs
                            publishTerminalPopulationSnapshot(telemetry.populations, telemetry.impulses, telemetry.timestampNs, telemetry.impulseCount)
                        }
                    }
                    var prior = hybridNeuronNetwork.stats()
                    // Drain a legacy V4 queue before the V4->V5 migration. Queued
                    // legacy events may still target the range now reserved for
                    // canonical outputs; migrating first would contaminate them.
                    var drainPasses = 0
                    while (prior.pendingEvents > 0 && drainPasses < MAX_HYBRID_DIALOGUE_MAX_PASSES) {
                        hybridNeuronNetwork.run(
                            maxEvents = MAX_HYBRID_DIALOGUE_EVENTS_PER_PASS,
                            maxTimestamps = MAX_HYBRID_DIALOGUE_TIMESTAMPS_PER_PASS,
                        )
                        prior = hybridNeuronNetwork.stats()
                        drainPasses++
                    }
                    if (prior.pendingEvents > 0) return@submit null
                    hybridNeuronNetwork.initializeHybridTopologyV2()
                    prior = hybridNeuronNetwork.stats()
                    if (prior.currentTimeNs > Long.MAX_VALUE - HYBRID_DIALOGUE_INPUT_STEP_NS) {
                        return@submit null
                    }
                    val turnId = "hybrid-" + UUID.randomUUID()
                    val understanding = LocalUnderstandingPipeline().analyze(
                        message,
                        recentHistory.takeLast(8),
                    )
                    val approvedMemoryEvidence = workspaceMemoryCache.snapshot().records
                        .asSequence()
                        .filter { it.userApproved && it.supersededById == null && it.content.isNotBlank() }
                        .take(TypedEvidenceEncoder.MAX_APPROVED_MEMORY_REFERENCES)
                        .map { memory ->
                            ApprovedMemoryEvidence(
                                referenceId = memory.id,
                                category = memory.category,
                            )
                        }
                        .toList()
                    val evidence = TypedEvidenceEncoder().encode(
                        TypedEvidenceInput(
                            turnId = turnId,
                            rawUserMessage = message,
                            understanding = understanding,
                            approvedMemory = approvedMemoryEvidence,
                        ),
                    )
                    val evidenceBatch = AndroidHybridEvidenceInputAdapter.createBatch(
                        evidence,
                        prior.currentTimeNs + HYBRID_DIALOGUE_INPUT_STEP_NS,
                    )
                    // Only explicitly approved workspace entries in the dedicated
                    // concept category are eligible for lexical concept activation.
                    val conceptInput = workspaceConceptInputBridge.merge(
                        evidenceBatch = evidenceBatch,
                        rawUserMessage = message,
                        workspaceMemories = workspaceMemoryCache.snapshot().records,
                        neuralInputSlotResolver = hybridNeuronNetwork::resolveConceptInputSlots,
                    )
                    val batch = conceptInput.batch
                    if (!hybridNeuronNetwork.beginHybridTurn(batch)) return@submit null

                    var result = hybridNeuronNetwork.run(
                        maxEvents = MAX_HYBRID_DIALOGUE_EVENTS_PER_PASS,
                        maxTimestamps = MAX_HYBRID_DIALOGUE_TIMESTAMPS_PER_PASS,
                    )
                    var totalProcessedEvents = result.processedEvents
                    val emittedSpikeNeuronIds = LinkedHashSet<Int>().apply {
                        addAll(result.emittedSpikes.map { it.first })
                    }
                    val emittedSpikeEvents = ArrayList<AndroidNeuronSpikeEvent>(MAX_HYBRID_SPIKE_EVENTS_PER_TURN).apply {
                        addAll(result.emittedSpikeEvents.take(MAX_HYBRID_SPIKE_EVENTS_PER_TURN))
                    }
                    val coreTaintedNeuronIds = LinkedHashSet<Int>().apply {
                        addAll(result.coreTaintedNeuronIds)
                    }
                    val activatedConnectionIds = LinkedHashSet<String>().apply {
                        addAll(result.activatedConnectionIds)
                    }
                    var passes = 1
                    while (result.pendingEvents > 0 && passes < MAX_HYBRID_DIALOGUE_MAX_PASSES) {
                        result = hybridNeuronNetwork.run(
                            maxEvents = MAX_HYBRID_DIALOGUE_EVENTS_PER_PASS,
                            maxTimestamps = MAX_HYBRID_DIALOGUE_TIMESTAMPS_PER_PASS,
                        )
                        totalProcessedEvents += result.processedEvents
                        emittedSpikeNeuronIds.addAll(result.emittedSpikes.map { it.first })
                        val remainingSpikeCapacity = MAX_HYBRID_SPIKE_EVENTS_PER_TURN - emittedSpikeEvents.size
                        if (remainingSpikeCapacity > 0) emittedSpikeEvents.addAll(result.emittedSpikeEvents.take(remainingSpikeCapacity))
                        coreTaintedNeuronIds.addAll(result.coreTaintedNeuronIds)
                        activatedConnectionIds.addAll(result.activatedConnectionIds)
                        passes++
                    }
                    val telemetry = result.hybridTelemetry ?: return@submit null
                    // Read authoritative SQLite counters after the bounded run; do not infer activity from topology size.
                    val hybridNetworkStats = hybridNeuronNetwork.stats()
                    publishTerminalCanonicalReadoutSynapseCount(
                        hybridNeuronNetwork.canonicalReadoutSynapseCount(),
                    )
                    // Decode only associations supported by actual shared spikes
                    // in the general association population; no symbolic relation
                    // hypotheses are fed into this neural candidate path.
                    val learnedAssociationConnections =
                        hybridNeuronNetwork.structuralAssociationConnections(
                            batch.conceptTrace.map { it.neuronId },
                        )

                    // Structural growth is intentionally disabled by default.
                    // When enabled for a measured experiment, only concepts whose
                    // input neurons spiked and propagated an association edge are
                    // recorded, and incomplete/budget-exhausted turns are ignored.
                    if (STRUCTURAL_PLASTICITY_AUTO_GROWTH_ENABLED &&
                        !result.budgetExhausted && result.pendingEvents == 0
                    ) {
                        runCatching {
                            val propagatedConcepts = batch.conceptTrace.filter { trace ->
                                if (trace.neuronId !in emittedSpikeNeuronIds) return@filter false
                                val fixedPaths = AndroidHybridTopologyV2
                                    .conceptAssociationProjection(trace.neuronId).values
                                val grownPaths = learnedAssociationConnections
                                    .asSequence()
                                    .filter { it.sourceNeuronId == trace.neuronId }
                                    .map { it.connectionId }
                                (fixedPaths.asSequence() + grownPaths)
                                    .any { it in activatedConnectionIds }
                            }.map { trace ->
                                org.jarvis.ans100.alpha.data.ANS100ActivityDrivenStructuralPlasticity.ActiveConcept(
                                    conceptId = trace.conceptId,
                                    neuronId = trace.neuronId,
                                    label = trace.matchedAlias,
                                    provenanceRef = trace.provenanceRef,
                                )
                            }
                            val snapshots = hybridNeuronNetwork.recordStructuralPlasticityTurn(
                                turnId = turnId,
                                activeConcepts = propagatedConcepts,
                            )
                            val sourceIds = snapshots.flatMap { snapshot ->
                                snapshot.activeConcepts.map { it.neuronId }
                            }.distinct().sorted()
                            val graph = hybridNeuronNetwork.structuralPlasticityGraphSnapshot(sourceIds)
                            val learner = org.jarvis.ans100.alpha.data.ANS100ActivityDrivenStructuralPlasticity(
                                maxGrownPairs = org.jarvis.ans100.alpha.data.ANS100ActivityDrivenStructuralPlasticity.MAX_GROWN_PAIRS_HARD_LIMIT,
                                maxGrownEdgesPerConcept = org.jarvis.ans100.alpha.data.ANS100ActivityDrivenStructuralPlasticity.MAX_GROWN_EDGES_PER_CONCEPT_HARD_LIMIT,
                            )
                            learner.restoreGrownState(graph.grownConceptPairs, graph.grownEdgesByConcept)
                            val knownTargets = graph.existingTargetsByConceptNeuron
                                .mapValues { it.value.toMutableSet() }.toMutableMap()
                            val incomingLoads = graph.targetIncomingEdgeCounts.toMutableMap()
                            snapshots.forEach { snapshot ->
                                val observation = learner.observeTurn(
                                    turnId = snapshot.turnId,
                                    activeConcepts = snapshot.activeConcepts,
                                    existingTargetsByConceptNeuron = knownTargets,
                                    targetIncomingEdgeCounts = incomingLoads,
                                )
                                observation.emittedProposals.forEach { proposal ->
                                    val inserted = hybridNeuronNetwork.addStructuralGrowthProposal(proposal)
                                    if (inserted == 2) {
                                        proposal.connections.forEach { connection ->
                                            knownTargets.getOrPut(connection.sourceNeuronId) { LinkedHashSet() }
                                                .add(connection.targetNeuronId)
                                        }
                                        incomingLoads[proposal.targetNeuronId] =
                                            (incomingLoads[proposal.targetNeuronId] ?: 0) + 2
                                    }
                                }
                            }
                        }
                    }

                    val canonicalReadout = ANS100CanonicalReadoutDecoder().decode(
                        emittedSpikeNeuronIds,
                        coreTaintedNeuronIds,
                    )
                    latestCanonicalReadoutFeedback = null
                    pendingCanonicalReadoutFeedbackUi = null
                    val canonicalSourceSpikes = emittedSpikeNeuronIds
                        .filterNot(coreTaintedNeuronIds::contains)
                        .filter(ANS100CanonicalReadoutContract::isEligibleSourceNeuron)
                        .sorted()
                        .take(ANS100CanonicalReadoutContract.MAX_SOURCE_NEURONS_PER_TURN)
                    val canonicalTraceSaved = if (!result.budgetExhausted && result.pendingEvents == 0 &&
                        canonicalSourceSpikes.isNotEmpty()
                    ) runCatching {
                        hybridNeuronNetwork.recordCanonicalReadoutEligibility(turnId, canonicalSourceSpikes)
                    }.getOrDefault(0) else 0
                    if (canonicalTraceSaved > 0) {
                        latestCanonicalReadoutFeedback = turnId to "canonical-feedback-" + UUID.randomUUID()
                        val classCounts = canonicalReadout.spikeCounts.entries
                            .sortedBy { it.key.ordinal }
                            .joinToString(" · ") { "${it.key.wireValue}=${it.value}" }
                        pendingCanonicalReadoutFeedbackUi = CanonicalReadoutFeedbackUi(
                            predictedAnswer = canonicalReadout.answer?.wireValue ?: canonicalReadout.status.name,
                            spikeCountsSummary = classCounts,
                        )
                    }

                    val neuralAssociationResult = ANS100NeuralAssociationDecoder().decode(
                        conceptTrace = batch.conceptTrace,
                        emittedSpikeNeuronIds = emittedSpikeNeuronIds,
                        activatedConnectionIds = activatedConnectionIds,
                        grownConnections = learnedAssociationConnections,
                    )
                    val neuralHypotheses = neuralHypothesisEngine.observeTurn(
                        turnId = turnId,
                        activeConceptIds = neuralAssociationResult.observedConceptIds.toSet(),
                        candidates = neuralAssociationResult.candidates,
                        completed = !result.budgetExhausted && result.pendingEvents == 0,
                        pairScanComplete = neuralAssociationResult.pairScanComplete &&
                            neuralAssociationResult.candidateSetComplete,
                    )
                    // Revise symbolic causal-chain candidates only after a complete
                    // neural pass. Premise edges stay provenance; only exact direct
                    // relation observations can support or refute the proposed edge.
                    val structuredHypothesisRevisions = structuredHypothesisRevisionEngine.observeTurn(
                        turnId = turnId,
                        candidates = conceptInput.causalChainHypotheses.map { candidate ->
                            ANS100ConceptMemory.Hypothesis(
                                id = candidate.hypothesisId,
                                fromConceptId = candidate.fromConceptId,
                                type = candidate.relationType,
                                toConceptId = candidate.toConceptId,
                                premiseRelationIds = candidate.premiseRelationIds,
                                evidenceRefs = candidate.premiseEvidenceRefs,
                                estimatedStrength = candidate.estimatedStrength,
                            )
                        },
                        directEvidence = conceptInput.relationObservations,
                        completed = !result.budgetExhausted && result.pendingEvents == 0,
                    )
                    // A failed checkpoint must not fail the user-facing turn.
                    val structuredHypothesisStatePersisted = runCatching {
                        structuredHypothesisRevisionLedger.save(
                            structuredHypothesisRevisionEngine.exportSnapshot(),
                        )
                    }.getOrDefault(false)
                    val structuredHypothesisReviewQueue =
                        structuredHypothesisRevisionEngine.reviewQueue()
                    // A failed checkpoint must never fail the user-facing turn.
                    val neuralHypothesisStatePersisted = runCatching {
                        neuralHypothesisLedger.save(neuralHypothesisEngine.exportSnapshot())
                    }.getOrDefault(false)
                    val hypothesisComparisons = ANS100HypothesisCompetitionEngine().compare(
                        neuralCandidates = neuralAssociationResult.candidates,
                        memoryHypotheses = conceptInput.hypothesisReports,
                    )
                    val decision = ANS100HybridPopulationController().decide(
                        evidence = evidence,
                        understanding = understanding,
                        telemetry = telemetry,
                        emittedSpikeNeuronIds = emittedSpikeNeuronIds,
                        activatedConnectionIds = activatedConnectionIds,
                        processedEventCount = totalProcessedEvents,
                        pendingEvents = result.pendingEvents,
                        budgetExhausted = result.budgetExhausted,
                    )
                    // Capture the real Android pass. The trace adapter hashes the
                    // message and never writes raw text, expected answers or labels.
                    val benchmarkTraceStored = runCatching {
                        val trace = ANS100BenchmarkTraceAdapter.create(
                            taskId = null,
                            inputText = message,
                            evidence = evidence,
                            decision = decision,
                            telemetry = telemetry,
                            emittedSpikeNeuronIds = emittedSpikeNeuronIds,
                            activatedConnectionIds = activatedConnectionIds,
                            associationResult = neuralAssociationResult,
                            inferenceDurationNs = (System.nanoTime() - neuralPassStartedAtNs).coerceAtLeast(0L),
                            neuralHypotheses = neuralHypotheses,
                            memoryHypothesisReports = conceptInput.hypothesisReports,
                            hypothesisComparisons = hypothesisComparisons,
                            hypothesisStatePersisted = neuralHypothesisStatePersisted,
                            canonicalReadout = canonicalReadout,
                        )
                        benchmarkTraceStore.append(ANS100BenchmarkTraceAdapter.toJsonLine(trace))
                    }.getOrDefault(false)
                    // Persist eligibility only for the selected candidate and observed
                    // propagated events delivered to a target that itself spiked.
                    val selectedCandidateId = decision.selectedCandidateId
                    if (selectedCandidateId != null) {
                        val slot = ANS100CandidateSlotContract.slotForCandidateId(selectedCandidateId)
                        val laneMarker = slot?.name?.lowercase()?.let { "-$it-" }
                        val candidateConnections = if (laneMarker == null) emptyList() else {
                            activatedConnectionIds.filter { it.contains(laneMarker) &&
                                !it.startsWith("ans100-v4-candidate-input-") }.take(2_000)
                        }
                        if (candidateConnections.isNotEmpty()) {
                            val saved = hybridNeuronNetwork.recordHybridCandidateEligibility(
                                turnId = turnId,
                                candidateId = selectedCandidateId,
                                connectionIds = candidateConnections,
                                eligibility = 1.0,
                            )
                            if (saved > 0) latestHybridFeedback = turnId to selectedCandidateId
                        }
                    }
                    // Save one bounded neural-association trace for explicit concept-pair rating.
                    // The model's generated wording is never used as a teaching signal.
                    latestNeuralAssociationFeedback = null
                    pendingNeuralAssociationFeedbackUi = null
                    neuralAssociationResult.candidates.firstOrNull()?.let { candidate ->
                        val saved = hybridNeuronNetwork.recordNeuralAssociationEligibility(
                            turnId = turnId,
                            candidateId = candidate.candidateId,
                            connectionIds = candidate.activatedConnectionIds,
                            eligibility = candidate.activationHint,
                        )
                        if (saved == candidate.activatedConnectionIds.size) {
                            latestNeuralAssociationFeedback = Triple(
                                turnId, candidate.candidateId, "na-feedback-" + UUID.randomUUID(),
                            )
                            pendingNeuralAssociationFeedbackUi = NeuralAssociationFeedbackUi(
                                candidateId = candidate.candidateId,
                                firstLabel = candidate.firstLabel,
                                secondLabel = candidate.secondLabel,
                            )
                        }
                    }
                    val telemetrySummary = buildString {
                        append("topology=").append(telemetry.topologyId)
                        append(" v").append(telemetry.topologyVersion)
                        append("; neurons=").append(AndroidHybridTopologyV2.NEURON_COUNT)
                        append("; events=").append(totalProcessedEvents)
                        append("; passes=").append(passes)
                        append("; pending=").append(result.pendingEvents)
                        append("; approved_concepts=").append(conceptInput.eligibleConceptCount)
                        append("; active_concept_inputs=").append(conceptInput.activeConceptCount)
                        append("; skipped_approved_memory_entries=").append(conceptInput.skippedConceptCount)
                        append("; approved_relations=").append(conceptInput.eligibleRelationCount)
                        append("; learned_relations=").append(conceptInput.learnedRelationCount)
                        append("; active_relations=").append(conceptInput.activeRelationCount)
                        append("; relation_hypotheses=").append(conceptInput.hypotheses.size)
                        append("; unresolved_relation_hypotheses=").append(conceptInput.unresolvedHypothesisCount)
                        append("; causal_chain_candidates=").append(conceptInput.causalChainHypotheses.size)
                        append("; causal_chain_unresolved=").append(conceptInput.causalChainHypotheses.count { it.status == org.jarvis.ans100.alpha.data.ANS100CausalHypothesisEngine.Status.UNRESOLVED })
                        append("; causal_chain_supported_by_stored_records=").append(conceptInput.causalChainHypotheses.count { it.status == org.jarvis.ans100.alpha.data.ANS100CausalHypothesisEngine.Status.SUPPORTED_BY_STORED_RECORDS })
                        append("; causal_chain_refuted_by_stored_records=").append(conceptInput.causalChainHypotheses.count { it.status == org.jarvis.ans100.alpha.data.ANS100CausalHypothesisEngine.Status.REFUTED_BY_STORED_RECORDS })
                        append("; causal_chain_conflicting_records=").append(conceptInput.causalChainHypotheses.count { it.status == org.jarvis.ans100.alpha.data.ANS100CausalHypothesisEngine.Status.CONFLICTING_STORED_RECORDS })
                        append("; structured_hypothesis_revisions=").append(structuredHypothesisRevisions.size)
                        append("; structured_hypothesis_supported=").append(structuredHypothesisRevisions.count { it.status == ANS100HypothesisRevisionEngine.Status.SUPPORTED_BY_DIRECT_EVIDENCE })
                        append("; structured_hypothesis_refuted=").append(structuredHypothesisRevisions.count { it.status == ANS100HypothesisRevisionEngine.Status.REFUTED_BY_DIRECT_EVIDENCE })
                        append("; structured_hypothesis_conflicted=").append(structuredHypothesisRevisions.count { it.status == ANS100HypothesisRevisionEngine.Status.CONFLICTED_DIRECT_EVIDENCE })
                        append("; structured_hypothesis_review_requests=").append(structuredHypothesisReviewQueue.size)
                        append("; structured_hypothesis_state_persisted=").append(structuredHypothesisStatePersisted)
                        append("; explicit_relation_evidence=").append(conceptInput.relationEvidenceCount)
                        append("; supported_relation_hypotheses=").append(conceptInput.hypothesisVerifications.count { it.status == org.jarvis.ans100.alpha.data.ANS100ConceptMemory.VerificationStatus.SUPPORTED })
                        append("; refuted_relation_hypotheses=").append(conceptInput.hypothesisVerifications.count { it.status == org.jarvis.ans100.alpha.data.ANS100ConceptMemory.VerificationStatus.REFUTED })
                        append("; conflicting_relation_hypotheses=").append(conceptInput.hypothesisVerifications.count { it.status == org.jarvis.ans100.alpha.data.ANS100ConceptMemory.VerificationStatus.CONFLICTING })
                        append("; canonical_readout_status=").append(canonicalReadout.status)
                        append("; canonical_readout_answer=").append(canonicalReadout.answer?.wireValue ?: "ABSTAIN")
                        append("; canonical_readout_training_sources=").append(canonicalTraceSaved)
                        append("; canonical_readout_synapses=").append(runCatching { hybridNeuronNetwork.canonicalReadoutSynapseCount() }.getOrDefault(0))
                        append("; neural_association_active_concepts=").append(neuralAssociationResult.activeConceptCount)
                        append("; neural_association_spikes=").append(neuralAssociationResult.associationSpikeCount)
                        append("; neural_association_pairs_examined=").append(neuralAssociationResult.consideredPairCount)
                        append("; neural_association_candidates=").append(neuralAssociationResult.candidates.size)
                        append("; neural_hypotheses=").append(neuralHypotheses.size)
                        append("; neural_hypotheses_reproduced=").append(neuralHypotheses.count { it.status == org.jarvis.ans100.alpha.data.ANS100NeuralHypothesisEngine.Status.REPRODUCED_ON_INDEPENDENT_TURN })
                        append("; neural_hypotheses_mixed_signal=").append(neuralHypotheses.count { it.status == org.jarvis.ans100.alpha.data.ANS100NeuralHypothesisEngine.Status.MIXED_REPRODUCTION_SIGNAL })
                        append("; neural_hypotheses_not_reproduced=").append(neuralHypotheses.count { it.status == org.jarvis.ans100.alpha.data.ANS100NeuralHypothesisEngine.Status.NOT_REPRODUCED_ON_INDEPENDENT_TURN })
                        append("; neural_memory_comparisons=").append(hypothesisComparisons.size)
                        append("; neural_hypothesis_state_persisted=").append(neuralHypothesisStatePersisted)
                        append("; comparison_memory_unresolved=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.MEMORY_PATH_UNRESOLVED })
                        append("; comparison_user_support=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.USER_ASSERTIONS_SUPPORT })
                        append("; comparison_user_counter=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.USER_COUNTER_EVIDENCE })
                        append("; comparison_mixed_user_assertions=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.MIXED_USER_ASSERTIONS })
                        append("; comparison_verified_tool_support=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.VERIFIED_TOOL_SUPPORT })
                        append("; comparison_verified_tool_counter=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.VERIFIED_TOOL_COUNTER_EVIDENCE })
                        append("; comparison_mixed_source_support=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.MIXED_SOURCE_SUPPORT })
                        append("; comparison_mixed_source_counter=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.MIXED_SOURCE_COUNTER_EVIDENCE })
                        append("; comparison_unclassified_evidence=").append(hypothesisComparisons.count { it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.UNCLASSIFIED_SUPPORT || it.status == org.jarvis.ans100.alpha.data.ANS100HypothesisCompetitionEngine.Status.UNCLASSIFIED_COUNTER_EVIDENCE })
                        append("; benchmark_trace_saved=").append(benchmarkTraceStored)
                        append("; budgetExhausted=").append(result.budgetExhausted)
                        append("; populations=")
                        append(telemetry.populations.joinToString(" | ") { activity ->
                            activity.populationId + ":received=" + activity.receivedEventCount +
                                ",processed=" + activity.uniqueNeuronsProcessed +
                                ",spiked=" + activity.uniqueSpikingNeurons +
                                ",spikes=" + activity.spikeCount +
                                ",out=" + activity.outgoingEventCount
                        })
                        append("; decision=").append(decision.status)
                        append("; observed_eligible_synapses=").append(activatedConnectionIds.size)
                        decision.responseConstraints.firstOrNull { it.startsWith("Сравнение readout:") }?.let {
                            append("; ").append(it)
                        }
                        append("; producer=").append(decision.decisionProducer)
                    }
                    DialogueNeuralAnalysis(
                        // Legacy four-output fields deliberately remain zero: this
                        // object describes the hybrid graph, not the retired graph.
                        networkNeuronCount = 0,
                        activeFeatureCount = 0,
                        processedEvents = 0,
                        processedNeuronBatches = 0,
                        outputSpikeCount = 0,
                        pendingEvents = 0,
                        classifierLabel = null,
                        classifierConfidenceMargin = null,
                        classifierTrainedExamples = 0,
                        statePersisted = false,
                        hybridTelemetrySummary = telemetrySummary,
                        hybridNetworkStats = hybridNetworkStats,
                        hybridPopulationActivity = telemetry.populations,
                        hybridDecision = decision,
                        hybridSpikingNeuronIds = emittedSpikeNeuronIds.toSet(),
                        hybridSpikeEvents = emittedSpikeEvents.toList(),
                    )
                } catch (_: Exception) {
                    null
                }
            }.get()
        } catch (_: Exception) {
            null
        }
    }

    fun clearConversation() {
        latestHybridFeedback = null
        latestNeuralAssociationFeedback = null
        pendingNeuralAssociationFeedbackUi = null
        latestCanonicalReadoutFeedback = null
        pendingCanonicalReadoutFeedbackUi = null
        val before = mutableState.value
        if (before.conversation.isBusy || before.conversation.messages.isEmpty()) return
        mutableState.value = before.copy(
            conversation = before.conversation.copy(
                isBusy = true,
                error = null,
                canonicalReadoutFeedback = null,
                neuralAssociationFeedback = null,
                hybridFeedbackAvailable = false,
            ),
        )
        conversationExecutor.execute {
            try {
                conversationCoordinator.clear()
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        conversation = current.conversation.copy(
                            messages = emptyList(),
                            isBusy = false,
                            error = null,
                            hybridFeedbackAvailable = false,
                            hybridFeedbackMessage = null,
                            neuralAssociationFeedback = null,
                        ),
                    )
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        conversation = current.conversation.copy(
                            isBusy = false,
                            error = error.message ?: "Не удалось очистить историю диалога.",
                        ),
                    )
                }
            }
        }
    }

    fun connectRuntime() {
        val installed = isTermuxInstalled()
        val before = mutableState.value
        if (!installed) {
            mutableState.value = before.copy(
                runtime = before.runtime.copy(
                    extensionInstalled = false,
                    isConnected = false,
                    snapshot = null,
                    signalEndpointAvailable = null,
                    error = null,
                    message = "Termux не установлен. Встроенное ядро JARVIS работает независимо.",
                ),
            )
            return
        }
        if (!before.runtime.hasAccessToken) {
            mutableState.value = before.copy(
                runtime = before.runtime.copy(
                    extensionInstalled = true,
                    isConnected = false,
                    error = null,
                    message = "Termux найден. Сначала запустите локальную консоль и сохраните её токен.",
                ),
            )
            return
        }
        mutableState.value = before.copy(
            runtime = before.runtime.copy(extensionInstalled = true),
        )
        runtimeRequest(
            successMessage = "Необязательное расширение Termux подключено.",
            operation = { runtimeClient.connect() },
            onSuccess = {
                val current = mutableState.value
                mutableState.value = current.copy(
                    runtime = current.runtime.copy(signalEndpointAvailable = null),
                )
                refreshWorkspace()
            },
        )
    }

    fun refreshRuntime() {
        if (!mutableState.value.runtime.isConnected) {
            connectRuntime()
            return
        }
        runtimeRequest(
            successMessage = "Состояние расширения Termux обновлено.",
            operation = { runtimeClient.refresh() },
            onSuccess = {
                val current = mutableState.value
                mutableState.value = current.copy(
                    runtime = current.runtime.copy(signalEndpointAvailable = null),
                )
                refreshWorkspace()
            },
        )
    }

    /** Refreshes the bounded review queue and the durable human-decision journal. */
    fun refreshHypothesisReview() {
        val before = mutableState.value
        val refreshed = runCatching {
            before.hypothesisReview.copy(
                requests = structuredHypothesisRevisionEngine.reviewQueue(),
                recentDecisions = manualHypothesisReviewLedger.loadRecent(limit = 40),
                conceptLabels = approvedHypothesisConceptLabels(),
                isLoaded = true,
                error = null,
            )
        }.getOrElse { error ->
            before.hypothesisReview.copy(
                isLoaded = true,
                error = error.message ?: "Не удалось загрузить очередь проверки гипотез.",
            )
        }
        mutableState.value = mutableState.value.copy(hypothesisReview = refreshed)
    }

    fun addLocalMemory(content: String, category: String) {
        val before = mutableState.value
        if (before.localMemory.isBusy || before.peerMemorySync.isBusy || !before.localMemory.isLoaded) return
        mutableState.value = before.copy(
            localMemory = before.localMemory.copy(isBusy = true, error = null),
        )
        conversationExecutor.execute {
            try {
                val records = workspaceMemoryCache.add(content, category)
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        localMemory = LocalMemoryUiState(
                            records = records,
                            isLoaded = true,
                            isBusy = false,
                            lastAddedId = records.lastOrNull()?.id,
                        ),
                    )
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        localMemory = current.localMemory.copy(
                            isBusy = false,
                            error = error.message ?: "Не удалось сохранить локальное воспоминание.",
                        ),
                    )
                }
            }
        }
    }

    fun deleteLocalMemory(id: String) {
        val before = mutableState.value
        if (before.localMemory.isBusy || before.peerMemorySync.isBusy || !before.localMemory.isLoaded) return
        mutableState.value = before.copy(
            localMemory = before.localMemory.copy(isBusy = true, error = null),
        )
        conversationExecutor.execute {
            try {
                val records = workspaceMemoryCache.delete(id)
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        localMemory = LocalMemoryUiState(
                            records = records,
                            isLoaded = true,
                            isBusy = false,
                            lastAddedId = current.localMemory.lastAddedId,
                        ),
                    )
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        localMemory = current.localMemory.copy(
                            isBusy = false,
                            error = error.message ?: "Не удалось удалить локальное воспоминание.",
                        ),
                    )
                }
            }
        }
    }

    /**
     * Manually merges device-approved memories with the paired PC peer overlay.
     * Only the exact approved-memory record schema is transferred; chats, tokens
     * and model files are never sent. No deletes are propagated in this V1 client.
     */
    fun syncApprovedMemories(host: String, certificateFingerprint: String) {
        val before = mutableState.value
        if (before.peerMemorySync.isBusy || before.localMemory.isBusy || !before.localMemory.isLoaded) return
        mutableState.value = before.copy(
            peerMemorySync = PeerMemorySyncUiState(
                isBusy = true,
                message = "Соединение с ПК по закреплённому TLS-сертификату…",
            ),
        )
        peerSyncExecutor.execute {
            try {
                val token = runtimeTokenStore.load()
                    ?: throw IllegalStateException("Сначала сохраните токен локальной консоли Termux в панели расширения.")
                val localSnapshot = workspaceMemoryCache.snapshot()
                if (!localSnapshot.loaded || localSnapshot.error != null) {
                    throw IllegalStateException("Локальная память не загружена или повреждена; синхронизация остановлена.")
                }
                val result = peerMemorySyncClient.sync(
                    host = host,
                    certificateFingerprint = certificateFingerprint,
                    bearerToken = token,
                    localRecords = localSnapshot.records,
                )
                workspaceMemoryCache.replace(result.records)
                val merged = workspaceMemoryCache.snapshot()
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        localMemory = current.localMemory.copy(
                            records = merged.records,
                            isLoaded = merged.loaded,
                            isBusy = false,
                            error = merged.error,
                        ),
                        peerMemorySync = PeerMemorySyncUiState(
                            isBusy = false,
                            message = "Синхронизация завершена. Новых на ПК: ${result.addedCount}; обновлено: ${result.updatedCount}; конфликтов: ${result.conflictCount}. Удаления в этой версии не синхронизируются.",
                            remoteRevision = result.revision,
                            addedCount = result.addedCount,
                            updatedCount = result.updatedCount,
                            conflictCount = result.conflictCount,
                        ),
                    )
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        peerMemorySync = PeerMemorySyncUiState(
                            isBusy = false,
                            error = error.message ?: "Не удалось синхронизировать память с ПК.",
                        ),
                    )
                }
            }
        }
    }

    fun refreshWorkspace() {
        pendingWorkspaceMerge = null
        pendingWorkspaceRestore = null
        if (!mutableState.value.runtime.isConnected) {
            mutableState.value = mutableState.value.copy(
                workspace = mutableState.value.workspace.copy(
                    error = null,
                    message = "Общая JPVR-память доступна через необязательное расширение Termux. Локальный диалог работает отдельно.",
                ),
            )
            return
        }
        workspaceRequest("Общая JPVR-память загружена.") {
            runtimeClient.getWorkspace()
        }
    }

    fun addWorkspaceMemory(content: String, category: String) {
        pendingWorkspaceMerge = null
        pendingWorkspaceRestore = null
        val revision = mutableState.value.workspace.revision
        workspaceRequest("Воспоминание сохранено в локальной памяти.") {
            runtimeClient.createMemory(content, category, revision)
        }
    }

    fun exportWorkspace(passphrase: CharArray, onReady: (ByteArray) -> Unit) {
        pendingWorkspaceMerge = null
        val before = mutableState.value
        if (before.workspace.isBusy) {
            passphrase.fill('\u0000')
            return
        }
        if (!before.runtime.extensionInstalled || !before.runtime.isConnected ||
            !before.runtime.hasAccessToken
        ) {
            passphrase.fill('\u0000')
            mutableState.value = before.copy(
                workspace = before.workspace.copy(
                    error = null,
                    message = "Подключите необязательное расширение Termux, чтобы экспортировать общую JPVR-память.",
                ),
            )
            return
        }
        mutableState.value = before.copy(
            workspace = before.workspace.copy(
                isBusy = true, error = null, message = null, importPreview = null,
            ),
        )
        runtimeExecutor.execute {
            try {
                val bundle = runtimeClient.exportEncryptedWorkspace(passphrase)
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = null,
                            message = "Зашифрованный файл подготовлен. Выберите место сохранения.",
                        ),
                    )
                    onReady(bundle)
                }
            } catch (error: Exception) {
                passphrase.fill('\u0000')
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = error.message ?: "Экспорт памяти не выполнен.",
                            message = null,
                        ),
                    )
                }
            }
        }
    }


    fun exportWorkspaceBackup(
        passphrase: CharArray,
        onReady: (ByteArray, Long) -> Unit,
    ) {
        pendingWorkspaceMerge = null
        pendingWorkspaceRestore = null
        pendingWorkspaceBackupRevision = null
        val before = mutableState.value
        if (before.workspace.isBusy) {
            passphrase.fill('\u0000')
            return
        }
        if (!before.runtime.extensionInstalled || !before.runtime.isConnected ||
            !before.runtime.hasAccessToken || !before.workspace.isLoaded
        ) {
            passphrase.fill('\u0000')
            mutableState.value = before.copy(
                workspace = before.workspace.copy(
                    error = "Сначала подключите Termux и обновите локальную память.",
                    message = null,
                ),
            )
            return
        }
        mutableState.value = before.copy(
            workspace = before.workspace.copy(
                isBusy = true, error = null, message = null,
                importPreview = null, restorePreview = null,
            ),
        )
        runtimeExecutor.execute {
            try {
                val backup = runtimeClient.exportEncryptedWorkspaceBackup(passphrase)
                val memoryArray = backup.document.getJSONObject("records").getJSONArray("memories")
                val memories = (0 until memoryArray.length()).map { index ->
                    val item = memoryArray.getJSONObject(index)
                    RuntimeMemory(
                        id = item.getString("id"),
                        content = item.getString("content"),
                        category = item.getString("category"),
                        updatedAt = item.getString("updated_at"),
                    )
                }
                pendingWorkspaceBackupRevision = backup.revision
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            revision = backup.revision,
                            memories = memories,
                            isLoaded = true,
                            isBusy = false,
                            backupRevision = null,
                            restoreBackupAcknowledged = false,
                            restorePreview = null,
                            error = null,
                            message = "Резервная копия подготовлена. Выберите место сохранения .jwb.",
                        ),
                    )
                    onReady(backup.encryptedBytes, backup.revision)
                }
            } catch (error: Exception) {
                passphrase.fill('\u0000')
                pendingWorkspaceBackupRevision = null
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = error.message ?: "Экспорт резервной копии не выполнен.",
                            message = null,
                            backupRevision = null,
                            restoreBackupAcknowledged = false,
                        ),
                    )
                }
            }
        }
    }

    fun cancelWorkspaceBackupSave() {
        pendingWorkspaceBackupRevision = null
    }

    fun markWorkspaceBackupSaved(revision: Long) {
        val current = mutableState.value
        val pendingRevision = pendingWorkspaceBackupRevision
        pendingWorkspaceBackupRevision = null
        if (pendingRevision != revision || current.workspace.revision != revision) {
            mutableState.value = current.copy(
                workspace = current.workspace.copy(
                    backupRevision = null,
                    restoreBackupAcknowledged = false,
                    error = "Память изменилась во время сохранения backup. Обновите данные и создайте копию заново.",
                    message = null,
                ),
            )
            return
        }
        mutableState.value = current.copy(
            workspace = current.workspace.copy(
                backupRevision = revision,
                restoreBackupAcknowledged = false,
                error = null,
                message = "Backup .jwb сохранён для REV $revision. Подтвердите, что файл находится отдельно.",
            ),
        )
    }

    fun markWorkspaceBackupSaveFailed(message: String) {
        pendingWorkspaceBackupRevision = null
        val current = mutableState.value
        mutableState.value = current.copy(
            workspace = current.workspace.copy(
                backupRevision = null,
                restoreBackupAcknowledged = false,
                error = message,
                message = null,
            ),
        )
    }

    fun setRestoreBackupAcknowledged(checked: Boolean) {
        val current = mutableState.value.workspace
        val allowed = current.backupRevision != null &&
            current.backupRevision == current.revision &&
            current.isLoaded && !current.isBusy
        mutableState.value = mutableState.value.copy(
            workspace = current.copy(restoreBackupAcknowledged = checked && allowed),
        )
    }

    fun previewWorkspaceRestore(uri: Uri, passphrase: CharArray) {
        val before = mutableState.value
        val backupRevision = before.workspace.backupRevision
        if (before.workspace.isBusy) {
            passphrase.fill('\u0000')
            return
        }
        if (!before.runtime.extensionInstalled || !before.runtime.isConnected ||
            !before.runtime.hasAccessToken || !before.workspace.isLoaded ||
            backupRevision == null || backupRevision != before.workspace.revision ||
            !before.workspace.restoreBackupAcknowledged
        ) {
            passphrase.fill('\u0000')
            mutableState.value = before.copy(
                workspace = before.workspace.copy(
                    error = "Сначала сохраните отдельный backup текущей ревизии и подтвердите это.",
                    message = null,
                    restorePreview = null,
                ),
            )
            return
        }
        val expectedRevision = before.workspace.revision
        pendingWorkspaceMerge = null
        pendingWorkspaceRestore = null
        mutableState.value = before.copy(
            workspace = before.workspace.copy(
                isBusy = true, error = null, message = null, restorePreview = null,
            ),
        )
        runtimeExecutor.execute {
            try {
                val bytes = getApplication<Application>().contentResolver
                    .openInputStream(uri)?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > 24 * 1024 * 1024) {
                                throw IllegalArgumentException("Файл backup превышает лимит 24 МиБ.")
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: throw IllegalArgumentException("Не удалось открыть выбранный backup.")
                val backup = runtimeClient.decryptWorkspaceBackupBundle(bytes, passphrase)
                val plan = runtimeClient.prepareWorkspaceRestore(backup, expectedRevision)
                pendingWorkspaceRestore = plan
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = null,
                            message = "Backup расшифрован и проверен. Проверьте сводку и подтвердите замену.",
                            restorePreview = RuntimeWorkspaceRestorePreview(
                                plan.backupCreatedAt,
                                plan.conversationCount,
                                plan.memoryCount,
                                plan.taskCount,
                                plan.settingCount,
                            ),
                        ),
                    )
                }
            } catch (error: Exception) {
                passphrase.fill('\u0000')
                pendingWorkspaceRestore = null
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = error.message ?: "Проверка backup не выполнена.",
                            message = null,
                            restorePreview = null,
                        ),
                    )
                }
            }
        }
    }

    fun confirmWorkspaceRestore() {
        val plan = pendingWorkspaceRestore ?: return
        val before = mutableState.value
        if (before.workspace.isBusy || before.workspace.restorePreview == null ||
            before.workspace.backupRevision != plan.expectedRevision ||
            before.workspace.revision != plan.expectedRevision ||
            !before.workspace.restoreBackupAcknowledged
        ) {
            pendingWorkspaceRestore = null
            mutableState.value = before.copy(
                workspace = before.workspace.copy(
                    backupRevision = null,
                    restoreBackupAcknowledged = false,
                    restorePreview = null,
                    error = "Ревизия или подтверждение backup изменились. Повторите подготовку восстановления.",
                    message = null,
                ),
            )
            return
        }
        mutableState.value = before.copy(
            workspace = before.workspace.copy(isBusy = true, error = null, message = null),
        )
        runtimeExecutor.execute {
            try {
                val snapshot = runtimeClient.commitWorkspaceRestore(plan)
                val array = snapshot.document.getJSONObject("records").getJSONArray("memories")
                val memories = (0 until array.length()).map { index ->
                    val item = array.getJSONObject(index)
                    RuntimeMemory(
                        id = item.getString("id"),
                        content = item.getString("content"),
                        category = item.getString("category"),
                        updatedAt = item.getString("updated_at"),
                    )
                }
                val approvedMemories = (0 until array.length()).mapNotNull { index ->
                    val item = array.getJSONObject(index)
                    if (!item.optBoolean("user_approved", false)) return@mapNotNull null
                    LocalWorkspaceMemory(
                        id = item.getString("id"),
                        content = item.getString("content"),
                        category = item.getString("category"),
                        updatedAt = item.getString("updated_at"),
                        userApproved = true,
                    )
                }
                workspaceMemoryCache.replace(approvedMemories)
                val localMemorySnapshot = workspaceMemoryCache.snapshot()
                pendingWorkspaceRestore = null
                pendingWorkspaceBackupRevision = null
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        localMemory = current.localMemory.copy(
                            records = localMemorySnapshot.records,
                            isLoaded = localMemorySnapshot.loaded,
                            error = localMemorySnapshot.error,
                        ),
                        workspace = RuntimeWorkspaceUiState(
                            revision = snapshot.revision,
                            memories = memories,
                            isLoaded = true,
                            isBusy = false,
                            message = "Память восстановлена из .jwb. Проверьте содержимое; сохраните новую копию.",
                        ),
                    )
                }
            } catch (error: Exception) {
                pendingWorkspaceRestore = null
                pendingWorkspaceBackupRevision = null
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            backupRevision = null,
                            restoreBackupAcknowledged = false,
                            restorePreview = null,
                            error = (error.message ?: "Восстановление не выполнено.") +
                                " Обновите память перед следующей попыткой и не повторяйте запрос вслепую.",
                            message = null,
                        ),
                    )
                }
            }
        }
    }

    fun cancelWorkspaceRestore() {
        pendingWorkspaceRestore = null
        val current = mutableState.value.workspace
        mutableState.value = mutableState.value.copy(
            workspace = current.copy(
                restorePreview = null,
                error = null,
                message = "Восстановление отменено. Локальная память не изменена.",
            ),
        )
    }

    fun previewWorkspaceImport(uri: Uri, passphrase: CharArray) {
        pendingWorkspaceRestore = null
        val before = mutableState.value
        if (before.workspace.isBusy) {
            passphrase.fill('\u0000')
            return
        }
        if (!before.runtime.extensionInstalled || !before.runtime.isConnected ||
            !before.runtime.hasAccessToken || !before.workspace.isLoaded
        ) {
            passphrase.fill('\u0000')
            mutableState.value = before.copy(
                workspace = before.workspace.copy(
                    error = null,
                    message = "Для импорта общей JPVR-памяти подключите необязательное расширение Termux.",
                    importPreview = null,
                ),
            )
            return
        }
        val expectedRevision = before.workspace.revision
        pendingWorkspaceMerge = null
        mutableState.value = before.copy(
            workspace = before.workspace.copy(
                isBusy = true, error = null, message = null, importPreview = null,
            ),
        )
        runtimeExecutor.execute {
            try {
                val bytes = getApplication<Application>().contentResolver
                    .openInputStream(uri)?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > 24 * 1024 * 1024) {
                                throw IllegalArgumentException("Файл превышает лимит 24 МиБ.")
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: throw IllegalArgumentException("Не удалось открыть выбранный файл.")
                val imported = runtimeClient.decryptWorkspaceBundle(bytes, passphrase)
                val plan = runtimeClient.prepareWorkspaceMerge(imported, expectedRevision)
                pendingWorkspaceMerge = plan
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = null,
                            message = "Файл расшифрован. Проверьте сводку и подтвердите импорт.",
                            importPreview = RuntimeWorkspaceImportPreview(
                                plan.addedCount,
                                plan.identicalCount,
                                plan.conflictCount,
                            ),
                        ),
                    )
                }
            } catch (error: Exception) {
                passphrase.fill('\u0000')
                pendingWorkspaceMerge = null
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = error.message ?: "Предпросмотр импорта не выполнен.",
                            message = null,
                            importPreview = null,
                        ),
                    )
                }
            }
        }
    }

    fun confirmWorkspaceImport() {
        val plan = pendingWorkspaceMerge ?: return
        val before = mutableState.value
        if (before.workspace.isBusy || before.workspace.importPreview == null) return
        mutableState.value = before.copy(
            workspace = before.workspace.copy(isBusy = true, error = null, message = null),
        )
        runtimeExecutor.execute {
            try {
                val snapshot = runtimeClient.commitWorkspaceMerge(plan)
                val array = snapshot.document.getJSONObject("records").getJSONArray("memories")
                val memories = (0 until array.length()).map { index ->
                    val item = array.getJSONObject(index)
                    RuntimeMemory(
                        id = item.getString("id"),
                        content = item.getString("content"),
                        category = item.getString("category"),
                        updatedAt = item.getString("updated_at"),
                    )
                }
                val approvedMemories = (0 until array.length()).mapNotNull { index ->
                    val item = array.getJSONObject(index)
                    if (!item.optBoolean("user_approved", false)) return@mapNotNull null
                    LocalWorkspaceMemory(
                        id = item.getString("id"),
                        content = item.getString("content"),
                        category = item.getString("category"),
                        updatedAt = item.getString("updated_at"),
                        userApproved = true,
                    )
                }
                workspaceMemoryCache.replace(approvedMemories)
                val localMemorySnapshot = workspaceMemoryCache.snapshot()
                pendingWorkspaceMerge = null
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        localMemory = current.localMemory.copy(
                            records = localMemorySnapshot.records,
                            isLoaded = localMemorySnapshot.loaded,
                            error = localMemorySnapshot.error,
                        ),
                        workspace = RuntimeWorkspaceUiState(
                            revision = snapshot.revision,
                            memories = memories,
                            isLoaded = true,
                            isBusy = false,
                            message = "Импорт выполнен. Добавлено ${plan.addedCount}, совпадений ${plan.identicalCount}, конфликтов без перезаписи ${plan.conflictCount}.",
                        ),
                    )
                }
            } catch (error: Exception) {
                pendingWorkspaceMerge = null
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = error.message ?: "Подтверждение импорта не выполнено.",
                            message = null,
                            importPreview = null,
                        ),
                    )
                }
            }
        }
    }

    fun cancelWorkspaceImport() {
        pendingWorkspaceMerge = null
        val current = mutableState.value
        mutableState.value = current.copy(
            workspace = current.workspace.copy(
                error = null,
                message = "Импорт отменён. Локальная память не изменена.",
                importPreview = null,
            ),
        )
    }

    fun deleteWorkspaceMemory(memoryId: String) {
        pendingWorkspaceMerge = null
        pendingWorkspaceRestore = null
        val revision = mutableState.value.workspace.revision
        workspaceRequest("Воспоминание удалено из локальной памяти.") {
            runtimeClient.deleteMemory(memoryId, revision)
        }
    }

    fun createRuntimeSession(title: String) {
        runtimeRequest("Сессия создана и сохранена через JPVR.") {
            runtimeClient.createSession(title)
        }
    }

    fun createRuntimeTask(sessionId: String, title: String) {
        runtimeRequest("Задача создана в реестре JARVIS и сохранена через JPVR.") {
            runtimeClient.createTask(sessionId, title)
        }
    }

    fun setRuntimeSessionStatus(sessionId: String, status: String, revision: Int) {
        runtimeRequest("Статус сессии JARVIS изменён.") {
            runtimeClient.setSessionStatus(sessionId, status, revision)
        }
    }

    fun cancelRuntimeTask(taskId: String, revision: Int) {
        runtimeRequest("Ожидающая задача JARVIS отменена.") {
            runtimeClient.cancelQueuedTask(taskId, revision)
        }
    }

    /** Explicitly executes the one Android-supported read-only task: approved-memory search. */
    fun runRuntimeMemorySearch(taskId: String, revision: Int, query: String) {
        val before = mutableState.value.runtime
        if (before.isBusy) return
        if (!before.extensionInstalled || !before.isConnected || !before.hasAccessToken) {
            mutableState.value = mutableState.value.copy(
                runtime = before.copy(
                    error = null,
                    message = "Для запуска задачи подключите локальное расширение Termux.",
                ),
            )
            return
        }
        val queued = before.snapshot?.tasks?.firstOrNull { it.taskId == taskId }
        if (queued == null || queued.revision != revision || queued.status != "queued") {
            mutableState.value = mutableState.value.copy(
                runtime = before.copy(error = "Задача изменилась. Обновите состояние перед запуском."),
            )
            return
        }
        mutableState.value = mutableState.value.copy(
            runtime = before.copy(
                isBusy = true,
                error = null,
                message = "Выполняется только поиск по подтверждённой памяти…",
                taskExecutionResult = null,
            ),
        )
        runtimeExecutor.execute {
            try {
                val result = runtimeClient.runApprovedMemorySearch(taskId, revision, query)
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        runtime = current.runtime.copy(
                            isBusy = false,
                            isConnected = true,
                            snapshot = result.snapshot,
                            error = null,
                            message = result.notice,
                            taskExecutionResult = result,
                        ),
                    )
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        runtime = current.runtime.copy(
                            isBusy = false,
                            error = error.message ?: "Безопасная задача не выполнена.",
                        ),
                    )
                }
            }
        }
    }

    fun previewRuntimeReasoning(request: RuntimeReasoningPreviewRequest) {
        val before = mutableState.value.runtime
        if (before.isBusy) return
        if (!before.extensionInstalled || !before.isConnected || !before.hasAccessToken) {
            mutableState.value = mutableState.value.copy(
                runtime = before.copy(
                    error = null,
                    message = "Символьный Reasoning Engine preview доступен через подключённое расширение Termux; локальный диалог работает отдельно.",
                ),
            )
            return
        }
        mutableState.value = mutableState.value.copy(
            runtime = before.copy(
                isBusy = true,
                error = null,
                message = null,
                reasoningPreview = null,
            ),
        )
        runtimeExecutor.execute {
            try {
                val preview = runtimeClient.previewReasoning(request)
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        runtime = current.runtime.copy(
                            isBusy = false,
                            isConnected = true,
                            error = null,
                            message = preview.notice,
                            reasoningPreview = preview,
                        ),
                    )
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        runtime = current.runtime.copy(
                            isBusy = false,
                            isConnected = false,
                            error = error.message ?: "Символьный preview не выполнен.",
                            message = null,
                        ),
                    )
                }
            }
        }
    }

    fun selectSession(sessionId: String) {
        val exists = mutableState.value.data.sessions.any { it.id == sessionId }
        if (exists) mutableState.value = mutableState.value.copy(
            selectedSessionId = sessionId,
            notice = null,
        )
    }

    fun createSession(title: String) {
        mutate("Сессия сохранена на устройстве.") {
            val updated = repository.createSession(title)
            mutableState.value = mutableState.value.copy(
                data = updated,
                selectedSessionId = updated.sessions.lastOrNull()?.id,
                notice = "Сессия создана.",
                storageReady = true,
            )
            updated
        }
    }

    fun createTask(title: String) {
        val sessionId = mutableState.value.selectedSessionId ?: run {
            mutableState.value = mutableState.value.copy(
                notice = "Сначала создайте или выберите сессию.",
            )
            return
        }
        mutate("Черновик сохранён на устройстве.") {
            val updated = repository.createTask(sessionId, title)
            mutableState.value = mutableState.value.copy(
                data = updated,
                notice = "Черновик сохранён. Он ещё не отправлен в движок.",
                storageReady = true,
            )
            updated
        }
    }

    fun setSessionStatus(sessionId: String, status: LocalSessionStatus, expectedRevision: Int) {
        mutate("Статус сессии обновлён.") {
            val updated = repository.setSessionStatus(sessionId, status, expectedRevision)
            val currentSelection = mutableState.value.selectedSessionId
            val selected = if (
                currentSelection == sessionId && status == LocalSessionStatus.CLOSED
            ) {
                updated.sessions.firstOrNull { it.status == LocalSessionStatus.OPEN }?.id
                    ?: sessionId
            } else currentSelection
            mutableState.value = mutableState.value.copy(
                data = updated,
                selectedSessionId = selected,
                notice = "Статус сессии: ${statusLabel(status)}.",
                storageReady = true,
            )
            updated
        }
    }

    fun deleteTask(taskId: String) {
        mutate("Локальный черновик удалён.") {
            val updated = repository.deleteTask(taskId)
            mutableState.value = mutableState.value.copy(
                data = updated,
                notice = "Черновик удалён с устройства.",
                storageReady = true,
            )
            updated
        }
    }

    fun clearNotice() {
        mutableState.value = mutableState.value.copy(notice = null)
    }

    private fun workspaceRequest(
        successMessage: String,
        operation: () -> RuntimeWorkspaceSnapshot,
    ) {
        val before = mutableState.value
        if (before.workspace.isBusy) return
        if (!before.runtime.extensionInstalled || !before.runtime.isConnected ||
            !before.runtime.hasAccessToken
        ) {
            mutableState.value = before.copy(
                workspace = before.workspace.copy(
                    error = null,
                    message = "Для общей JPVR-памяти подключите необязательное расширение Termux. Локальный диалог доступен без него.",
                ),
            )
            return
        }
        mutableState.value = before.copy(
            workspace = before.workspace.copy(
                isBusy = true, error = null, message = null, importPreview = null,
            ),
        )
        runtimeExecutor.execute {
            try {
                val snapshot = operation()
                val records = snapshot.document.getJSONObject("records")
                val array = records.getJSONArray("memories")
                val memories = (0 until array.length()).map { index ->
                    val item = array.getJSONObject(index)
                    RuntimeMemory(
                        id = item.getString("id"),
                        content = item.getString("content"),
                        category = item.getString("category"),
                        updatedAt = item.getString("updated_at"),
                    )
                }
                val approvedMemories = (0 until array.length()).mapNotNull { index ->
                    val item = array.getJSONObject(index)
                    if (!item.optBoolean("user_approved", false)) return@mapNotNull null
                    LocalWorkspaceMemory(
                        id = item.getString("id"),
                        content = item.getString("content"),
                        category = item.getString("category"),
                        updatedAt = item.getString("updated_at"),
                        userApproved = true,
                    )
                }
                workspaceMemoryCache.replace(approvedMemories)
                val localMemorySnapshot = workspaceMemoryCache.snapshot()
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        localMemory = current.localMemory.copy(
                            records = localMemorySnapshot.records,
                            isLoaded = localMemorySnapshot.loaded,
                            error = localMemorySnapshot.error,
                        ),
                        workspace = RuntimeWorkspaceUiState(
                            revision = snapshot.revision,
                            memories = memories,
                            isLoaded = true,
                            isBusy = false,
                            message = successMessage,
                            backupRevision = current.workspace.backupRevision
                                ?.takeIf { it == snapshot.revision },
                            restoreBackupAcknowledged = current.workspace.restoreBackupAcknowledged &&
                                current.workspace.backupRevision == snapshot.revision,
                        ),
                    )
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        workspace = current.workspace.copy(
                            isBusy = false,
                            error = error.message ?: "Операция с общей памятью не выполнена.",
                            message = null,
                        ),
                    )
                }
            }
        }
    }

    private fun runtimeRequest(
        successMessage: String,
        onSuccess: () -> Unit = {},
        operation: () -> RuntimeBridgeSnapshot,
    ) {
        val before = mutableState.value.runtime
        if (before.isBusy) return
        if (!before.extensionInstalled) {
            mutableState.value = mutableState.value.copy(
                runtime = before.copy(
                    error = null,
                    message = "Расширение Termux не обнаружено. Встроенные функции JARVIS доступны без него.",
                ),
            )
            return
        }
        if (!before.hasAccessToken) {
            mutableState.value = mutableState.value.copy(
                runtime = before.copy(
                    error = null,
                    message = "Сначала сохраните токен из локальной консоли Termux.",
                ),
            )
            return
        }
        mutableState.value = mutableState.value.copy(
            runtime = before.copy(isBusy = true, error = null, message = null),
        )
        runtimeExecutor.execute {
            try {
                val snapshot = operation()
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        runtime = current.runtime.copy(
                            isBusy = false,
                            isConnected = true,
                            snapshot = snapshot,
                            error = null,
                            message = successMessage,
                        ),
                    )
                    onSuccess()
                }
            } catch (error: Exception) {
                mainHandler.post {
                    val current = mutableState.value
                    mutableState.value = current.copy(
                        runtime = current.runtime.copy(
                            isBusy = false,
                            isConnected = false,
                            snapshot = null,
                            error = error.message ?: "Расширение Termux пока недоступно.",
                            message = "Встроенное ядро JARVIS продолжает работать независимо от Termux.",
                        ),
                    )
                }
            }
        }
    }

    private inline fun mutate(
        successMessage: String,
        operation: () -> LocalDraftState,
    ) {
        try {
            val updated = operation()
            val current = mutableState.value
            val selected = current.selectedSessionId
                ?.takeIf { id -> updated.sessions.any { it.id == id } }
                ?: updated.sessions.firstOrNull { it.status == LocalSessionStatus.OPEN }?.id
                ?: updated.sessions.firstOrNull()?.id
            mutableState.value = current.copy(
                data = updated,
                selectedSessionId = selected,
                notice = if (current.notice == null) successMessage else current.notice,
                storageReady = true,
            )
        } catch (error: LocalDraftException) {
            mutableState.value = mutableState.value.copy(
                notice = error.message ?: "Локальная операция не выполнена.",
            )
        }
    }

    private fun statusLabel(status: LocalSessionStatus): String = when (status) {
        LocalSessionStatus.OPEN -> "открыта"
        LocalSessionStatus.PAUSED -> "на паузе"
        LocalSessionStatus.CLOSED -> "закрыта"
    }

    companion object {
        private const val MAX_HYBRID_SPIKE_EVENTS_PER_TURN = 4_096
        private const val MAX_BENCHMARK_BATCH_SIZE = 1000
        private const val TERMUX_PACKAGE_NAME = "com.termux"
        private const val HYBRID_DIALOGUE_INPUT_STEP_NS = 10_000_000L
        private const val MAX_HYBRID_DIALOGUE_EVENTS_PER_PASS = 4_096
        private const val MAX_HYBRID_DIALOGUE_TIMESTAMPS_PER_PASS = 128
        private const val MAX_HYBRID_DIALOGUE_MAX_PASSES = 4
        private const val STRUCTURAL_PLASTICITY_AUTO_GROWTH_ENABLED = false
    }

    override fun onCleared() {
        conversationExecutor.execute {
            if (ans100BenchmarkRuntimeDelegate.isInitialized()) {
                runCatching { ans100BenchmarkRuntime.close() }
            }
        }
        hybridNetworkExecutor.execute {
            if (hybridNeuronNetworkDelegate.isInitialized()) {
                runCatching { hybridNeuronNetwork.close() }
            }
        }
        conversationExecutor.shutdown()
        hybridNetworkExecutor.shutdown()
        neuronComputeBenchmarkExecutor.shutdownNow()
        sequenceTrainingExecutor.shutdownNow()
        runtimeExecutor.shutdownNow()
        peerSyncExecutor.shutdownNow()
        super.onCleared()
    }
}
