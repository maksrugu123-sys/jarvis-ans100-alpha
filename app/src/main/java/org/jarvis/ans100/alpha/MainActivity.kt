package org.jarvis.ans100.alpha

import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.jarvis.ans100.alpha.data.ConversationRole
import org.jarvis.ans100.alpha.data.LocalSession
import org.jarvis.ans100.alpha.data.LocalSessionStatus
import org.jarvis.ans100.alpha.data.LocalTaskDraft
import org.jarvis.ans100.alpha.data.RuntimePlanningAction
import org.jarvis.ans100.alpha.data.OptionalTermuxExtensionStatus
import org.jarvis.ans100.alpha.data.resolveOptionalTermuxExtensionStatus
import org.jarvis.ans100.alpha.data.RuntimeReasoningPreviewRequest
import org.jarvis.ans100.alpha.data.RuntimeTaskSnapshot
import org.jarvis.ans100.alpha.data.AndroidHybridTopologyV2

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences(JarvisBackgroundService.PREFERENCES, Context.MODE_PRIVATE)
        if (preferences.getBoolean(JarvisBackgroundService.KEY_ENABLED, false)) {
            runCatching { startForegroundService(Intent(this, JarvisBackgroundService::class.java)) }
        }
        JarvisBackgroundService.resumeIfNeeded(this)
        setContent { JarvisApp() }
    }
}

private fun setJarvisBackgroundEnabled(context: Context, enabled: Boolean) {
    val preferences = context.getSharedPreferences(JarvisBackgroundService.PREFERENCES, Context.MODE_PRIVATE)
    preferences.edit().putBoolean(JarvisBackgroundService.KEY_ENABLED, enabled).apply()
    val intent = Intent(context, JarvisBackgroundService::class.java)
    if (enabled) {
        runCatching { context.startForegroundService(intent) }
    } else {
        context.stopService(intent)
    }
}

@Composable
private fun JarvisApp(viewModel: JarvisViewModel = viewModel()) {
    val ui by viewModel.state.collectAsState()
    var conversationInput by rememberSaveable { mutableStateOf("") }
    var pendingConversationSubmission by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingConversationBaselineLastId by rememberSaveable { mutableStateOf<String?>(null) }
    var sessionTitle by rememberSaveable { mutableStateOf("") }
    var taskTitle by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var selectedTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var sequenceTrainingExamples by rememberSaveable { mutableStateOf("") }
    var sequenceRelationTriples by rememberSaveable { mutableStateOf("") }
    var sequenceRelationSentences by rememberSaveable { mutableStateOf("") }
    var sequenceReverseRelationPatterns by rememberSaveable { mutableStateOf("") }
    var sequenceSubjectAliases by rememberSaveable { mutableStateOf("") }
    var sequenceObjectAliases by rememberSaveable { mutableStateOf("") }
    var sequenceEvaluationCases by rememberSaveable { mutableStateOf("") }
    var sequenceCorrectionPrompt by rememberSaveable { mutableStateOf("") }
    var sequenceCorrectionText by rememberSaveable { mutableStateOf("") }
    var sequenceEpochsText by rememberSaveable { mutableStateOf("30") }
    var transferPassphrase by remember { mutableStateOf("") }
    var pendingImportPassphrase by remember { mutableStateOf<CharArray?>(null) }
    var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingBackupExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingBackupExportRevision by remember { mutableStateOf<Long?>(null) }
    var pendingRestorePassphrase by remember { mutableStateOf<CharArray?>(null) }
    var selectedTab by rememberSaveable { mutableStateOf(4) }
    var settingsCategory by rememberSaveable { mutableStateOf("appearance") }
    val context = LocalContext.current
    val uiPreferences = remember(context) { context.getSharedPreferences("jarvis_ui_preferences_v1", android.content.Context.MODE_PRIVATE) }
    var autoSpeakEnabled by rememberSaveable {
        mutableStateOf(uiPreferences.getBoolean("auto_speak", false))
    }
    val speechController = remember(context) { JarvisSpeechController(context.applicationContext) }
    var conversationWasBusy by remember { mutableStateOf(false) }
    DisposableEffect(speechController) {
        onDispose { speechController.shutdown() }
    }
    LaunchedEffect(ui.conversation.isBusy, ui.conversation.messages.lastOrNull()?.id) {
        if (ui.conversation.isBusy) {
            conversationWasBusy = true
        } else if (conversationWasBusy) {
            conversationWasBusy = false
            val latest = ui.conversation.messages.lastOrNull()
            if (latest?.role == ConversationRole.ASSISTANT && autoSpeakEnabled) {
                speechController.speak(latest.text)
            }
        }
    }
    val neuronComputePreferences = remember(context) {
        org.jarvis.ans100.alpha.data.AndroidNeuronComputeModePreferences(context)
    }
    var ansNeuronComputeMode by remember(neuronComputePreferences) {
        mutableStateOf(neuronComputePreferences.load())
    }
    val neuronRamPreferences = remember(context) { org.jarvis.ans100.alpha.data.AndroidNeuronRamBudgetPreferences(context) }
    val neuronRamProfile = remember(context) {
        org.jarvis.ans100.alpha.data.AndroidNeuronRamBudgetPolicy.inspect(context)
    }
    var ansNeuronRamBudgetMb by remember(neuronRamPreferences, neuronRamProfile.maximumBudgetMb) {
        mutableStateOf(neuronRamPreferences.loadMegabytes())
    }
    var accentChoice by remember(uiPreferences) { mutableStateOf(uiPreferences.getString("accent", "blue") ?: "blue") }
    var glowEnabled by remember(uiPreferences) { mutableStateOf(uiPreferences.getBoolean("flowing_glow", true)) }
    var backgroundEnabled by remember(uiPreferences) { mutableStateOf(uiPreferences.getBoolean(JarvisBackgroundService.KEY_ENABLED, false)) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            backgroundEnabled = true
            setJarvisBackgroundEnabled(context, true)
        } else {
            backgroundEnabled = false
            context.getSharedPreferences(JarvisBackgroundService.PREFERENCES, Context.MODE_PRIVATE)
                .edit().putBoolean(JarvisBackgroundService.KEY_ENABLED, false).apply()
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.jarvis.workspace+json"),
    ) { uri: Uri? ->
        val bytes = pendingExportBytes
        if (uri != null && bytes != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            } finally {
                bytes.fill(0)
                pendingExportBytes = null
            }
        } else {
            bytes?.fill(0)
            pendingExportBytes = null
        }
    }
    val backupExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.jarvis.workspace-backup+json"),
    ) { uri: Uri? ->
        val bytes = pendingBackupExportBytes
        val revision = pendingBackupExportRevision
        pendingBackupExportBytes = null
        pendingBackupExportRevision = null
        if (uri != null && bytes != null && revision != null) {
            try {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Не удалось открыть файл backup для записи.")
                output.use { it.write(bytes) }
                viewModel.markWorkspaceBackupSaved(revision)
            } catch (error: Exception) {
                viewModel.markWorkspaceBackupSaveFailed(
                    error.message ?: "Не удалось сохранить файл backup.",
                )
            } finally {
                bytes.fill(0)
            }
        } else {
            bytes?.fill(0)
            viewModel.cancelWorkspaceBackupSave()
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val passphrase = pendingRestorePassphrase
        pendingRestorePassphrase = null
        if (uri != null && passphrase != null) {
            viewModel.previewWorkspaceRestore(uri, passphrase)
        } else {
            passphrase?.fill('\u0000')
        }
    }
    val localMemoryImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.previewLocalMemoryImport(uri)
    }

    val sequenceExamplesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 512 * 1024) { "Файл превышает 512 КБ." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: error("Не удалось открыть файл.")
                val imported = String(bytes, Charsets.UTF_8)
                require(imported.isNotBlank()) { "Файл пуст." }
                require(imported.length <= 32_000) { "Текст файла превышает лимит 32 000 символов." }
                val rows = imported.lineSequence().map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
                require(rows.isNotEmpty()) { "В файле нет строк с примерами." }
                require(rows.size <= 256) { "В файле больше 256 примеров." }
                require(rows.all { it.length <= 4_096 }) { "Одна из строк длиннее 4 096 символов." }
                sequenceTrainingExamples = rows.joinToString("\n")
            }.onFailure {
                viewModel.setAnsSequenceTrainingMessage(
                    "Импорт не выполнен: ${it.message ?: "не удалось прочитать TXT-файл."}",
                )
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val passphrase = pendingImportPassphrase
        pendingImportPassphrase = null
        if (uri != null && passphrase != null) {
            viewModel.previewWorkspaceImport(uri, passphrase)
        } else {
            passphrase?.fill('\u0000')
        }
    }

    LaunchedEffect(ui.localMemory.importPickerRequestId) {
        if (ui.localMemory.importPickerRequestId > 0L) {
            localMemoryImportLauncher.launch(arrayOf("*/*"))
        }
    }

    val selectedSession = ui.data.sessions.firstOrNull {
        it.id == ui.selectedSessionId
    }
    val sessionTasks = ui.data.tasks.filter { it.sessionId == selectedSession?.id }
    val visibleTasks = sessionTasks.filter {
        search.isBlank() || it.title.contains(search.trim(), ignoreCase = true)
    }
    val selectedTask = ui.data.tasks.firstOrNull { it.id == selectedTaskId }

    // Keep the submitted draft until its complete user/assistant exchange is persisted.
    LaunchedEffect(ui.conversation.isBusy, ui.conversation.messages.lastOrNull()?.id) {
        val submitted = pendingConversationSubmission ?: return@LaunchedEffect
        if (ui.conversation.isBusy) return@LaunchedEffect
        val latestPair = ui.conversation.messages.takeLast(2)
        val baselineId = pendingConversationBaselineLastId
        val committed = latestPair.size == 2 &&
            latestPair[0].role == ConversationRole.USER &&
            latestPair[0].text == submitted &&
            latestPair[1].role == ConversationRole.ASSISTANT &&
            latestPair[1].id != baselineId
        if (committed) {
            if (conversationInput.trim() == submitted) conversationInput = ""
            pendingConversationSubmission = null
            pendingConversationBaselineLastId = null
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 1) viewModel.refreshLocalMemoryBackups()
        if (selectedTab == 5) viewModel.refreshHypothesisReview()
        if (selectedTab == 6) viewModel.refreshAnsSequenceTrainingStatus()
    }

    val selectedAccentColor = when (accentChoice) { "violet" -> Color(0xFFB18CFF); "mint" -> Color(0xFF52D6B4); else -> Color(0xFF4DA3FF) }
    val jarvisColors = darkColorScheme(
        primary = selectedAccentColor,
        onPrimary = Color(0xFF001B35),
        secondary = selectedAccentColor.copy(alpha = 0.86f),
        tertiary = selectedAccentColor.copy(alpha = 0.72f),
        background = Color(0xFF07111F),
        surface = Color(0xFF0C1B2D),
        surfaceVariant = Color(0xFF122943),
        onSurface = Color(0xFFE7F2FF),
        onSurfaceVariant = Color(0xFFA9C4E2),
        outline = Color(0xFF315579),
    )

    MaterialTheme(colorScheme = jarvisColors) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                bottomBar = {
                    Column(modifier = Modifier.imePadding()) {
                        if (selectedTab == 0) {
                            ConversationComposer(
                                input = conversationInput,
                                onInputChange = { conversationInput = it.take(4_000) },
                                onSend = { message ->
                                    pendingConversationSubmission = message.trim()
                                    pendingConversationBaselineLastId =
                                        ui.conversation.messages.lastOrNull()?.id
                                    viewModel.sendConversationMessage(message)
                                },
                                isBusy = ui.conversation.isBusy,
                                glowEnabled = glowEnabled,
                            )
                        }
                        NavigationBar(
                            containerColor = Color(0xFF081625),
                            contentColor = Color(0xFFDCEEFF),
                            tonalElevation = 0.dp,
                        ) {
                            NavigationBarItem(
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color(0xFF62CFFF),
                                    selectedTextColor = Color(0xFFBDEBFF),
                                    indicatorColor = Color(0xFF12344D),
                                    unselectedIconColor = Color(0xFF7595AE),
                                    unselectedTextColor = Color(0xFF7595AE),
                                ),
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Text("◉") },
                                label = { Text("Чат") },
                            )
                            NavigationBarItem(
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color(0xFF62CFFF),
                                    selectedTextColor = Color(0xFFBDEBFF),
                                    indicatorColor = Color(0xFF12344D),
                                    unselectedIconColor = Color(0xFF7595AE),
                                    unselectedTextColor = Color(0xFF7595AE),
                                ),
                                selected = selectedTab == 7,
                                onClick = { selectedTab = 7 },
                                icon = { Text("▣") },
                                label = { Text("Терминал") },
                            )
                            NavigationBarItem(
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color(0xFF62CFFF),
                                    selectedTextColor = Color(0xFFBDEBFF),
                                    indicatorColor = Color(0xFF12344D),
                                    unselectedIconColor = Color(0xFF7595AE),
                                    unselectedTextColor = Color(0xFF7595AE),
                                ),
                                selected = selectedTab == 8,
                                onClick = { selectedTab = 8 },
                                icon = { Text("▤") },
                                label = { Text("Статистика") },
                            )
                            NavigationBarItem(
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color(0xFF62CFFF),
                                    selectedTextColor = Color(0xFFBDEBFF),
                                    indicatorColor = Color(0xFF12344D),
                                    unselectedIconColor = Color(0xFF7595AE),
                                    unselectedTextColor = Color(0xFF7595AE),
                                ),
                                selected = selectedTab == 4,
                                onClick = { selectedTab = 4 },
                                icon = { Text("☰") },
                                label = { Text("Меню") },
                            )
                        }
                    }
                },
            ) { contentPadding ->
                Column(
                    modifier = Modifier.fillMaxSize()
                        .padding(contentPadding)
                        .then(if (selectedTab == 0 || selectedTab == 7 || selectedTab == 8) Modifier else Modifier.verticalScroll(rememberScrollState()))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (selectedTab != 0) Header(
                        isBusy = ui.conversation.isBusy,
                        isSettingsOpen = selectedTab == 3,
                        onSettingsClick = { selectedTab = if (selectedTab == 3) 0 else 3 },
                    )
                    when (selectedTab) {
                        4 -> DashboardScreen(
                            backendLabel = ui.conversation.backendLabel,
                            isBusy = ui.conversation.isBusy,
                            signalActiveNeurons = ui.conversation.ans100ActiveNeuronCount,
                            signalSpikeCount = ui.conversation.ans100SpikeCount,
                            signalEvents = ui.conversation.ans100ProcessedEvents,
                            attentionGateActive = ui.conversation.ans100AttentionGateActive,
                            storageReady = ui.storageReady,
                            sessionCount = ui.data.sessions.size,
                            draftCount = ui.data.tasks.size,
                            memoryCount = ui.localMemory.records.size,
                            onOpenChat = { selectedTab = 0 },
                            onOpenMemory = { selectedTab = 1 },
                            onOpenTasks = { selectedTab = 2 },
                            onOpenSettings = { selectedTab = 3; settingsCategory = "model" },
                            onOpenNeural = { selectedTab = 3; settingsCategory = "neural" },
                        )
                        8 -> SystemStatisticsScreen(
                            context = context,
                            modifier = Modifier.fillMaxSize(),
                        )
                        7 -> JarvisTerminalScreen(
                            events = ui.conversation.terminalEvents,
                            populations = ui.conversation.hybridPopulationActivity,
                            impulseTraces = ui.conversation.hybridImpulseTraces,
                            activityTimeline = ui.conversation.hybridActivityTimeline,
                            canonicalReadoutSynapseCount = ui.conversation.hybridCanonicalReadoutSynapseCount,
                            isBusy = ui.conversation.isBusy,
                            backendLabel = ui.conversation.backendLabel,
                            processedEvents = ui.conversation.ans100ProcessedEvents,
                            spikeCount = ui.conversation.ans100SpikeCount,
                            activeNeurons = ui.conversation.ans100ActiveNeuronCount,
                            lastDurationMs = ui.conversation.lastTurnDurationMs,
                            onClear = viewModel::clearTerminalLog,
                            modifier = Modifier.fillMaxSize(),
                        )
0 -> ConversationPanel(
                                state = ui.conversation,
                                onClear = viewModel::clearConversation,
                                onSpeak = { speechController.speak(it) },
                                autoSpeak = autoSpeakEnabled,
                                onAutoSpeakChange = {
                                    autoSpeakEnabled = it
                                    uiPreferences.edit().putBoolean("auto_speak", it).apply()
                                    if (!it) speechController.stop()
                                },
                                onRateLatestAnswer = viewModel::rateLatestHybridAnswer,
                                onRateNeuralAssociation = viewModel::rateNeuralAssociationCandidate,
                                onRateCanonicalReadout = viewModel::rateCanonicalReadout,
                                onOpenSettings = { selectedTab = 3 },
                                feedbackAvailable = ui.conversation.hybridFeedbackAvailable,
                                feedbackMessage = ui.conversation.hybridFeedbackMessage,
                                glowEnabled = glowEnabled,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        1 -> {
                        LocalMemoryPanel(
                            state = ui.localMemory,
                            peerSync = ui.peerMemorySync,
                            onAdd = viewModel::addLocalMemory,
                            onDelete = viewModel::deleteLocalMemory,
                            onPeerSync = viewModel::syncApprovedMemories,
                            onExport = viewModel::exportLocalMemorySnapshot,
                            onImport = {
                                localMemoryImportLauncher.launch(arrayOf(
                                    "application/vnd.jarvis.workspace-memory+json",
                                    "application/json",
                                    "text/plain",
                                    "*/*",
                                ))
                            },
                        )
                        LocalMemoryBackupsPanel(
                            state = ui.localMemory,
                            onRefresh = viewModel::refreshLocalMemoryBackups,
                            onRestore = viewModel::previewLocalMemoryBackup,
                        )
                        WorkspaceMemoryPanel(
                            state = ui.workspace,
                            onRefresh = viewModel::refreshWorkspace,
                            onAdd = viewModel::addWorkspaceMemory,
                            onDelete = viewModel::deleteWorkspaceMemory,
                            transferPassphrase = transferPassphrase,
                            onPassphraseChange = { transferPassphrase = it.take(256) },
                            onExport = { phrase ->
                                transferPassphrase = ""
                                viewModel.exportWorkspace(phrase.toCharArray()) { bytes ->
                                    pendingExportBytes = bytes
                                    exportLauncher.launch("jarvis-workspace-" +
                                        java.time.LocalDate.now().toString() + ".jws")
                                }
                            },
                            onChooseImport = {
                                if (transferPassphrase.length >= 12) {
                                    pendingImportPassphrase = transferPassphrase.toCharArray()
                                    transferPassphrase = ""
                                    importLauncher.launch(arrayOf(
                                        "application/vnd.jarvis.workspace+json",
                                        "application/json",
                                        "application/octet-stream",
                                        "*/*",
                                    ))
                                }
                            },
                            onConfirmImport = viewModel::confirmWorkspaceImport,
                            onCancelImport = viewModel::cancelWorkspaceImport,
                            onExportBackup = { phrase ->
                                transferPassphrase = ""
                                viewModel.exportWorkspaceBackup(phrase.toCharArray()) { bytes, revision ->
                                    pendingBackupExportBytes = bytes
                                    pendingBackupExportRevision = revision
                                    backupExportLauncher.launch(
                                        "jarvis-workspace-backup-" +
                                            java.time.LocalDate.now().toString() + ".jwb",
                                    )
                                }
                            },
                            onChooseRestore = { phrase ->
                                if (phrase.length >= 12 &&
                                    ui.workspace.backupRevision == ui.workspace.revision &&
                                    ui.workspace.restoreBackupAcknowledged
                                ) {
                                    pendingRestorePassphrase = phrase.toCharArray()
                                    transferPassphrase = ""
                                    restoreLauncher.launch(arrayOf(
                                        "application/vnd.jarvis.workspace-backup+json",
                                        "application/json",
                                        "application/octet-stream",
                                        "*/*",
                                    ))
                                }
                            },
                            onBackupAcknowledgement = viewModel::setRestoreBackupAcknowledged,
                            onConfirmRestore = viewModel::confirmWorkspaceRestore,
                            onCancelRestore = viewModel::cancelWorkspaceRestore,
                        )
                        }
                        5 -> HypothesisReviewPanel(
                            state = ui.hypothesisReview,
                            onRefresh = viewModel::refreshHypothesisReview,
                            onSearch = viewModel::searchHypothesisSources,
                            onInspect = viewModel::inspectHypothesisSource,
                            onBuildPacket = viewModel::buildCombinedHypothesisReviewPacket,
                            onSubmit = viewModel::submitManualHypothesisReviewFromUi,
                        )
                        6 -> AnsSequenceTrainingPanel(
                            state = ui.sequenceTraining,
                            trainingExamples = sequenceTrainingExamples,
                            onTrainingExamplesChange = { sequenceTrainingExamples = it.take(32_000) },
                            relationTriples = sequenceRelationTriples,
                            onRelationTriplesChange = { sequenceRelationTriples = it.take(16_000) },
                            relationSentences = sequenceRelationSentences,
                            onRelationSentencesChange = { sequenceRelationSentences = it.take(32_000) },
                            reverseRelationPatterns = sequenceReverseRelationPatterns,
                            onReverseRelationPatternsChange = { sequenceReverseRelationPatterns = it.take(8_000) },
                            subjectAliases = sequenceSubjectAliases,
                            onSubjectAliasesChange = { sequenceSubjectAliases = it.take(8_000) },
                            objectAliases = sequenceObjectAliases,
                            onObjectAliasesChange = { sequenceObjectAliases = it.take(8_000) },
                            onTrainRelations = { viewModel.trainConceptRelationsAsync(sequenceRelationTriples, sequenceRelationSentences, sequenceReverseRelationPatterns, sequenceSubjectAliases, sequenceObjectAliases) },
                            evaluationCases = sequenceEvaluationCases,
                            onEvaluationCasesChange = { sequenceEvaluationCases = it.take(16_000) },
                            correctionPrompt = sequenceCorrectionPrompt,
                            onCorrectionPromptChange = { sequenceCorrectionPrompt = it.take(4_000) },
                            correctionText = sequenceCorrectionText,
                            onCorrectionTextChange = { sequenceCorrectionText = it.take(4_000) },
                            epochsText = sequenceEpochsText,
                            onEpochsChange = { sequenceEpochsText = it.filter(Char::isDigit).take(4) },
                            onImport = { sequenceExamplesLauncher.launch(arrayOf("text/plain", "text/*")) },
                            onLoadTraining = {
                                runCatching {
                                    context.assets.open("multiturn_train_ru_v1.txt")
                                        .bufferedReader(Charsets.UTF_8).use { it.readText() }
                                }.onSuccess {
                                    sequenceTrainingExamples = it
                                    viewModel.setAnsSequenceTrainingMessage(
                                        "Загружен встроенный набор: 52 обучающие пары, включая одиночные вопросы и контекстные диалоги. Проверочные примеры сюда не включены.",
                                    )
                                }.onFailure {
                                    viewModel.setAnsSequenceTrainingMessage("Не удалось загрузить учебный набор: ${it.message}")
                                }
                            },
                            onLoadEvaluation = {
                                runCatching {
                                    context.assets.open("multiturn_heldout_ru_v1.txt")
                                        .bufferedReader(Charsets.UTF_8).use { it.readText() }
                                }.onSuccess {
                                    sequenceEvaluationCases = it
                                    viewModel.setAnsSequenceTrainingMessage(
                                        "Загружен отдельный набор из 8 проверочных диалогов. Не обучай модель на этих ответах.",
                                    )
                                }.onFailure {
                                    viewModel.setAnsSequenceTrainingMessage("Не удалось загрузить проверочный набор: ${it.message}")
                                }
                            },
                            onTrain = {
                                val examples = sequenceTrainingExamples.lineSequence()
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                                    .mapNotNull { line ->
                                        val split = line.split("=>", limit = 2)
                                        if (split.size == 2 && split[0].isNotBlank() && split[1].isNotBlank()) {
                                            split[0].trim() to split[1].trim()
                                        } else null
                                    }.toList()
                                viewModel.trainAnsSequencePairsAsync(examples, sequenceEpochsText.toIntOrNull() ?: 0)
                            },
                            onTrainHistory = {
                                viewModel.trainAnsFromConversationHistoryAsync(sequenceEpochsText.toIntOrNull() ?: 0)
                            },
                            onCorrect = {
                                viewModel.applyAnsSequenceCorrectionAsync(sequenceCorrectionPrompt, sequenceCorrectionText)
                            },
                            onResetCorruptCheckpoint = viewModel::resetAnsSequenceModelAfterStorageErrorAsync,
                            onRunControlledBenchmark = viewModel::runControlledBenchmarkAsync,
                            onEvaluate = {
                                val cases = sequenceEvaluationCases.lineSequence().mapNotNull { line ->
                                    val split = line.split("=>", limit = 2)
                                    if (split.size == 2 && split[0].isNotBlank() && split[1].isNotBlank()) {
                                        split[0].trim() to split[1].trim()
                                    } else null
                                }.toList()
                                viewModel.evaluateAnsSequenceModelAsync(cases)
                            },
                        )
                        2 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MetricCard(
                                title = "СЕССИИ",
                                value = ui.data.sessions.size.toString(),
                                modifier = Modifier.weight(1f),
                            )
                            MetricCard(
                                title = "ЧЕРНОВИКИ",
                                value = ui.data.tasks.size.toString(),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                SectionHeading("Сессии", "локальный контекст")
                                if (ui.data.sessions.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(ui.data.sessions, key = { it.id }) { session ->
                                            FilterChip(
                                                selected = session.id == ui.selectedSessionId,
                                                onClick = { viewModel.selectSession(session.id) },
                                                label = {
                                                    Text(
                                                        session.title + when (session.status) {
                                                            LocalSessionStatus.OPEN -> ""
                                                            LocalSessionStatus.PAUSED -> " · пауза"
                                                            LocalSessionStatus.CLOSED -> " · закрыта"
                                                        }
                                                    )
                                                },
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        "Создайте первую сессию. В ней будут храниться ваши локальные черновики.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                OutlinedTextField(
                                    value = sessionTitle,
                                    onValueChange = { sessionTitle = it.take(240) },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Название новой сессии") },
                                    singleLine = true,
                                    enabled = ui.storageReady,
                                )
                                Button(
                                    onClick = {
                                        viewModel.createSession(sessionTitle)
                                        sessionTitle = ""
                                    },
                                    enabled = ui.storageReady && sessionTitle.isNotBlank() &&
                                        ui.data.sessions.size < 32,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Создать сессию")
                                }

                                if (selectedSession != null) {
                                    SessionControls(
                                        session = selectedSession,
                                        onStatus = { status ->
                                            viewModel.setSessionStatus(
                                                selectedSession.id, status, selectedSession.revision,
                                            )
                                        },
                                        enabled = ui.storageReady,
                                    )
                                }
                            }
                        }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SectionHeading("Новая задача", "пока только черновик")
                                OutlinedTextField(
                                    value = taskTitle,
                                    onValueChange = { taskTitle = it.take(240) },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Что нужно сделать?") },
                                    placeholder = { Text("Например: составить план проекта") },
                                    minLines = 2,
                                    maxLines = 3,
                                    enabled = ui.storageReady &&
                                        selectedSession?.status == LocalSessionStatus.OPEN,
                                )
                                Button(
                                    onClick = {
                                        viewModel.createTask(taskTitle)
                                        taskTitle = ""
                                    },
                                    enabled = ui.storageReady && taskTitle.isNotBlank() &&
                                        selectedSession?.status == LocalSessionStatus.OPEN &&
                                        ui.data.tasks.size < 500,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Сохранить черновик")
                                }
                                if (selectedSession == null) {
                                    Text(
                                        "Сначала создайте сессию.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else if (selectedSession.status != LocalSessionStatus.OPEN) {
                                    Text(
                                        "Сессия не открыта. Возобновите её, чтобы добавлять задачи.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Мои задачи", style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold)
                            Text(
                                "${visibleTasks.size}/${sessionTasks.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it.take(120) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Поиск в выбранной сессии") },
                            singleLine = true,
                        )

                        if (visibleTasks.isEmpty()) {
                            Text(
                                if (sessionTasks.isEmpty()) {
                                    "В этой сессии пока нет черновиков."
                                } else {
                                    "Поиск ничего не нашёл."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(visibleTasks.reversed(), key = { it.id }) { task ->
                                    DraftTaskCard(task = task, onDetails = { selectedTaskId = task.id })
                                }
                            }
                        }

                        Text(
                            "Локальный режим · ничего не отправляется в Python-движок и не исполняется.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        }
                        else -> {
                            SettingsPanel(
                                selectedCategory = settingsCategory,
                                onCategoryChange = { settingsCategory = it },
                                accentChoice = accentChoice,
                                onAccentChange = { accentChoice = it; uiPreferences.edit().putString("accent", it).apply() },
                                glowEnabled = glowEnabled,
                                onGlowChange = { glowEnabled = it; uiPreferences.edit().putBoolean("flowing_glow", it).apply() },
                                backgroundEnabled = backgroundEnabled,
                                onBackgroundChange = { enabled ->
                                    if (
                                        enabled &&
                                        android.os.Build.VERSION.SDK_INT >= 33 &&
                                        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        backgroundEnabled = enabled
                                        setJarvisBackgroundEnabled(context, enabled)
                                    }
                                },
                                conversation = ui.conversation,
                                benchmarkViewModel = viewModel,
                                ansNeuronComputeMode = ansNeuronComputeMode,
                                onAnsNeuronComputeModeChange = { mode ->
                                    ansNeuronComputeMode = mode
                                    neuronComputePreferences.save(mode)
                                },
                                ansNeuronRamBudgetMb = ansNeuronRamBudgetMb,
                                ansNeuronRamBudgetMaxMb = org.jarvis.ans100.alpha.data.AndroidNeuronRamBudgetPreferences.ALLOWED_BUDGETS_MB.maxOrNull() ?: 2_048,
                                ansNeuronRamDeviceSummary = neuronRamProfile.summary,
                                onAnsNeuronRamBudgetChange = { mb ->
                                    if (mb in org.jarvis.ans100.alpha.data.AndroidNeuronRamBudgetPreferences.ALLOWED_BUDGETS_MB) {
                                        neuronRamPreferences.saveMegabytes(mb)
                                        ansNeuronRamBudgetMb = mb
                                    }
                                },
                                storageReady = ui.storageReady, notice = ui.notice, runtime = ui.runtime,
                                onConnect = viewModel::connectRuntime, onRefresh = viewModel::refreshRuntime,
                                onCreateSession = viewModel::createRuntimeSession, onCreateTask = viewModel::createRuntimeTask,
                                onSetSessionStatus = viewModel::setRuntimeSessionStatus, onCancelTask = viewModel::cancelRuntimeTask,
                                onRunMemorySearch = viewModel::runRuntimeMemorySearch, onPreviewReasoning = viewModel::previewRuntimeReasoning,
                                onSaveAccessToken = viewModel::saveRuntimeAccessToken, onForgetAccessToken = viewModel::forgetRuntimeAccessToken,
                                onCheckExtension = viewModel::checkTermuxExtension, onOpenTermux = viewModel::openTermux,
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectedTask != null) {
        TaskDetailsDialog(
            task = selectedTask,
            onDismiss = { selectedTaskId = null },
            onDelete = {
                viewModel.deleteTask(selectedTask.id)
                selectedTaskId = null
            },
        )
    }
}

@Composable
private fun LocalMemoryPanel(
    state: LocalMemoryUiState,
    peerSync: PeerMemorySyncUiState,
    onAdd: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onPeerSync: (String, String) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    var peerHost by rememberSaveable { mutableStateOf("") }
    var peerFingerprint by rememberSaveable { mutableStateOf("") }
    var content by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("general") }
    var search by rememberSaveable { mutableStateOf("") }
    var lastHandledAddedId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.lastAddedId) {
        val savedId = state.lastAddedId
        if (savedId != null && savedId != lastHandledAddedId) {
            content = ""
            lastHandledAddedId = savedId
        }
    }
    val query = search.trim()
    val visible = state.records.asReversed().filter { memory ->
        query.isBlank() ||
            memory.content.contains(query, ignoreCase = true) ||
            memory.category.contains(query, ignoreCase = true)
    }.take(30)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, Color(0x443D789F)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1C2B)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionHeading(
                    "Память устройства",
                    "сохраняется в Android · работает без Termux",
                )
                Text(
                    "${state.records.size} / 2 000",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "Эти заметки хранятся только на этом устройстве и доступны JARVIS после перезапуска. Они пока не включены в перенос рабочего пространства на ПК.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Для активации понятия укажите категорию «понятие» и короткое название (до 96 символов). Связь задаётся отдельной записью категории «связь»: «Собака | IS_A | Млекопитающее». Оба названия должны совпадать с сохранёнными понятиями. Обычные заметки не используются как факты.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = content,
                onValueChange = { content = it.take(700) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Новое воспоминание") },
                placeholder = { Text("Что JARVIS должен помнить?") },
                minLines = 2,
                maxLines = 4,
                enabled = state.isLoaded && !state.isBusy && !peerSync.isBusy,
            )
            OutlinedTextField(
                value = category,
                onValueChange = { category = it.take(64) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Категория") },
                singleLine = true,
                enabled = state.isLoaded && !state.isBusy && !peerSync.isBusy,
            )
            Button(
                onClick = { onAdd(content, category) },
                modifier = Modifier.fillMaxWidth(),
                enabled = state.isLoaded && !state.isBusy && !peerSync.isBusy &&
                    content.isNotBlank() && category.isNotBlank(),
            ) {
                Text(if (state.isBusy) "Сохраняем…" else "Сохранить на устройстве")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onExport,
                    modifier = Modifier.weight(1f),
                    enabled = state.isLoaded && !state.isBusy && !peerSync.isBusy,
                ) { Text("Выгрузить .jmem") }
                OutlinedButton(
                    onClick = onImport,
                    modifier = Modifier.weight(1f),
                    enabled = state.isLoaded && !state.isBusy && !peerSync.isBusy,
                ) { Text("Загрузить файл") }
            }
            Text(
                "Экспорт создаёт переносимую копию в Downloads/JARVIS. Импорт сначала проверяет файл и показывает подтверждение; текущая память не меняется до подтверждения.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.error?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error)
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    SectionHeading("Синхронизация с ПК", "HTTPS · сертификат закреплён вручную")
                    Text(
                        "Введите приватный IPv4 компьютера и SHA-256 отпечаток TLS-сертификата с ПК. Используется уже сохранённый токен Termux. Передаются только одобренные заметки; история чата, ключи и модель не отправляются.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = peerHost,
                        onValueChange = { peerHost = it.take(15) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("IP компьютера в локальной сети") },
                        placeholder = { Text("192.168.1.20") },
                        singleLine = true,
                        enabled = !peerSync.isBusy,
                    )
                    OutlinedTextField(
                        value = peerFingerprint,
                        onValueChange = { peerFingerprint = it.take(95) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("SHA-256 отпечаток сертификата") },
                        placeholder = { Text("64 шестнадцатеричных символа") },
                        singleLine = true,
                        enabled = !peerSync.isBusy,
                    )
                    Button(
                        onClick = { onPeerSync(peerHost, peerFingerprint) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.isLoaded && !state.isBusy && !peerSync.isBusy &&
                            peerHost.isNotBlank() && peerFingerprint.isNotBlank(),
                    ) {
                        Text(if (peerSync.isBusy) "Синхронизация…" else "Синхронизировать одобренные заметки")
                    }
                    if (peerSync.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    peerSync.error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    peerSync.message?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    if (peerSync.remoteRevision != null) {
                        Text(
                            "Ревизия памяти ПК: ${peerSync.remoteRevision}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it.take(128) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Поиск по локальным воспоминаниям") },
                singleLine = true,
            )
            Text(
                "Показано ${visible.size} из ${state.records.size}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (visible.isEmpty()) {
                Text(
                    if (state.isLoaded) "Локальных воспоминаний пока нет." else "Локальная память недоступна.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                visible.forEach { memory ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    memory.category,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                TextButton(onClick = { onDelete(memory.id) }, enabled = !state.isBusy && !peerSync.isBusy) {
                                    Text("Удалить")
                                }
                            }
                            Text(memory.content, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                memory.updatedAt,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalMemoryBackupsPanel(
    state: LocalMemoryUiState,
    onRefresh: () -> Unit,
    onRestore: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, Color(0x443D789F)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1C2B)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionHeading("Резервные копии", "Downloads/JARVIS · .jmem")
                TextButton(onClick = onRefresh, enabled = !state.isLoadingBackups) {
                    Text(if (state.isLoadingBackups) "Обновляем…" else "Обновить")
                }
            }
            Text(
                "Здесь показаны дата, размер и количество записей. Перед заменой памяти каждый файл проверяется повторно.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.isLoadingBackups) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            state.backupListError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (!state.isLoadingBackups && state.backups.isEmpty()) {
                Text(
                    "Резервных копий пока нет. Создай её командой /memory export.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.backups.forEach { backup ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(backup.displayName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text("Дата: ${formatMemoryBackupDate(backup.modifiedAtMillis)}", style = MaterialTheme.typography.bodySmall)
                        Text("Размер: ${formatMemoryBackupSize(backup.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                        if (backup.recordCount != null) {
                            Text(
                                "Записей: ${backup.recordCount} · активных: ${backup.activeRecordCount ?: 0}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(
                                onClick = { onRestore(backup.uri) },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isBusy && !state.isLoadingBackups,
                            ) { Text("Проверить и восстановить") }
                        } else {
                            Text(
                                "Нельзя восстановить: ${backup.validationError ?: "неизвестная ошибка формата"}",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatMemoryBackupDate(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return "дата неизвестна"
    return runCatching {
        java.time.Instant.ofEpochMilli(timestampMillis)
            .atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
    }.getOrDefault("дата неизвестна")
}

private fun formatMemoryBackupSize(sizeBytes: Long): String = when {
    sizeBytes < 1024L -> "$sizeBytes Б"
    sizeBytes < 1024L * 1024L -> String.format(java.util.Locale.ROOT, "%.1f КиБ", sizeBytes / 1024.0)
    else -> String.format(java.util.Locale.ROOT, "%.2f МиБ", sizeBytes / (1024.0 * 1024.0))
}
@Composable
private fun WorkspaceMemoryPanel(
    state: RuntimeWorkspaceUiState,
    onRefresh: () -> Unit,
    onAdd: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    transferPassphrase: String,
    onPassphraseChange: (String) -> Unit,
    onExport: (String) -> Unit,
    onChooseImport: () -> Unit,
    onConfirmImport: () -> Unit,
    onCancelImport: () -> Unit,
    onExportBackup: (String) -> Unit,
    onChooseRestore: (String) -> Unit,
    onBackupAcknowledgement: (Boolean) -> Unit,
    onConfirmRestore: () -> Unit,
    onCancelRestore: () -> Unit,
) {
    var confirmRestore by remember(state.restorePreview) { mutableStateOf(false) }
    var content by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("general") }
    var search by rememberSaveable { mutableStateOf("") }
    var approved by rememberSaveable { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<RuntimeMemory?>(null) }
    val visible = state.memories.filter {
        search.isBlank() ||
            it.content.contains(search.trim(), ignoreCase = true) ||
            it.category.contains(search.trim(), ignoreCase = true)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, Color(0x443D789F)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1C2B)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionHeading("Память JARVIS", "локальная JPVR · единый формат PC/Android")
                Text(
                    if (state.isLoaded) "REV ${state.revision}" else "НЕ ЗАГРУЖЕНА",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = content,
                onValueChange = { content = it.take(10_000) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Новое воспоминание") },
                placeholder = { Text("Что JARVIS должен помнить?") },
                minLines = 2,
                maxLines = 4,
                enabled = !state.isBusy && state.isLoaded &&
                    state.importPreview == null && state.restorePreview == null,
            )
            OutlinedTextField(
                value = category,
                onValueChange = { category = it.take(64) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Категория") },
                singleLine = true,
                enabled = !state.isBusy && state.isLoaded && state.restorePreview == null,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = approved,
                    onCheckedChange = { approved = it },
                    enabled = !state.isBusy && state.importPreview == null &&
                        state.restorePreview == null,
                )
                Text(
                    "Я подтверждаю сохранение этого воспоминания",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(
                onClick = {
                    onAdd(content.trim(), category.trim())
                    content = ""
                    approved = false
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = state.isLoaded && !state.isBusy && state.importPreview == null &&
                    state.restorePreview == null && approved &&
                    content.isNotBlank() && category.isNotBlank(),
            ) {
                Text(if (state.isBusy) "Сохранение…" else "Сохранить воспоминание")
            }
            Text(
                "Зашифрованный перенос между устройствами",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = transferPassphrase,
                onValueChange = onPassphraseChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Парольная фраза · минимум 12 символов") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !state.isBusy,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onExport(transferPassphrase) },
                    modifier = Modifier.weight(1f),
                    enabled = state.isLoaded && !state.isBusy && state.importPreview == null &&
                        state.restorePreview == null && transferPassphrase.length >= 12,
                ) { Text("Экспорт .jws") }
                OutlinedButton(
                    onClick = onChooseImport,
                    modifier = Modifier.weight(1f),
                    enabled = state.isLoaded && !state.isBusy && state.restorePreview == null &&
                        transferPassphrase.length >= 12,
                ) { Text("Импорт .jws") }
            }
            Text(
                "Импорт .jws объединяет записи по ID и не перезаписывает локальные версии. Пароль не сохраняется.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Резервная копия .jwb",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onExportBackup(transferPassphrase) },
                    modifier = Modifier.weight(1f),
                    enabled = state.isLoaded && !state.isBusy && state.restorePreview == null &&
                        transferPassphrase.length >= 12,
                ) { Text("Сохранить .jwb") }
                OutlinedButton(
                    onClick = { onChooseRestore(transferPassphrase) },
                    modifier = Modifier.weight(1f),
                    enabled = state.isLoaded && !state.isBusy && state.importPreview == null &&
                        state.restorePreview == null && transferPassphrase.length >= 12 &&
                        state.backupRevision == state.revision &&
                        state.restoreBackupAcknowledged,
                ) { Text("Выбрать backup") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = state.restoreBackupAcknowledged,
                    onCheckedChange = onBackupAcknowledgement,
                    enabled = !state.isBusy && state.backupRevision != null &&
                        state.backupRevision == state.revision,
                )
                Text(
                    "Я сохранил отдельный backup текущей ревизии и понимаю, что восстановление заменит всю общую память.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.backupRevision == state.revision && state.backupRevision != null) {
                Text(
                    "Отдельная копия подтверждена для REV ${state.backupRevision}. Любое изменение памяти аннулирует подтверждение.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                "В .jwb входит только общая память. Задачи/сессии JPVR, черновики Android, ключи, токены и нейронные checkpoint не включены.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.restorePreview?.let { preview ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "Предпросмотр восстановления — ЗАМЕНА",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text("Дата backup: ${preview.backupCreatedAt}")
                        Text("Диалоги: ${preview.conversationCount}")
                        Text("Воспоминания: ${preview.memoryCount}")
                        Text("Сводки задач: ${preview.taskCount}")
                        Text("Настройки: ${preview.settingCount}")
                        Text(
                            "Все четыре коллекции текущей памяти будут заменены выбранной копией. Перед продолжением сохраните и подтвердите отдельный backup текущей ревизии.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { confirmRestore = true },
                                modifier = Modifier.weight(1f),
                                enabled = !state.isBusy &&
                                    state.backupRevision == state.revision &&
                                    state.restoreBackupAcknowledged,
                            ) { Text("Заменить память") }
                            OutlinedButton(
                                onClick = onCancelRestore,
                                modifier = Modifier.weight(1f),
                                enabled = !state.isBusy,
                            ) { Text("Отмена") }
                        }
                    }
                }
            }
            state.importPreview?.let { preview ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "Предпросмотр импорта",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text("Новых записей: ${preview.addedCount}")
                        Text("Уже совпадают: ${preview.identicalCount}")
                        Text("Конфликтов без перезаписи: ${preview.conflictCount}")
                        Text(
                            "Локальные версии конфликтующих записей сохранятся.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onConfirmImport,
                                modifier = Modifier.weight(1f),
                                enabled = !state.isBusy && state.restorePreview == null &&
                                    preview.addedCount > 0,
                            ) { Text("Подтвердить импорт") }
                            OutlinedButton(
                                onClick = onCancelImport,
                                modifier = Modifier.weight(1f),
                                enabled = !state.isBusy,
                            ) { Text("Отмена") }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it.take(120) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Поиск в памяти") },
                singleLine = true,
                enabled = state.isLoaded,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (state.isLoaded) "${visible.size} из ${state.memories.size} воспоминаний"
                    else "Нужно подключить локальный сервис",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onRefresh, enabled = !state.isBusy) {
                    Text("Обновить")
                }
            }
            if (!state.error.isNullOrBlank()) {
                Text(
                    state.error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else if (!state.message.isNullOrBlank()) {
                Text(
                    state.message,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (!state.isLoaded) {
                Text(
                    "После подключения к Termux нажмите «Обновить», чтобы загрузить общую память.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (visible.isEmpty()) {
                Text(
                    if (state.memories.isEmpty()) "Воспоминаний пока нет."
                    else "Поиск ничего не нашёл.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    items(visible.asReversed(), key = { it.id }) { memory ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(11.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    memory.category,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(memory.content, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    memory.updatedAt,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(
                                    onClick = { deleteTarget = memory },
                                    enabled = !state.isBusy && state.importPreview == null &&
                                        state.restorePreview == null,
                                ) { Text("Удалить") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmRestore && state.restorePreview != null) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Заменить всю общую память?") },
            text = {
                Text(
                    "Текущие диалоги, воспоминания, сводки задач и настройки будут заменены данными из .jwb. Отдельный backup текущей ревизии подтверждён.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmRestore = false
                    onConfirmRestore()
                }) { Text("Подтвердить замену") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text("Назад") }
            },
        )
    }

    val target = deleteTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Удалить воспоминание?") },
            text = { Text("Запись будет удалена из общей памяти JARVIS. Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target.id)
                    deleteTarget = null
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun HypothesisReviewPanel(
    state: HypothesisReviewUiState,
    onRefresh: () -> Unit,
    onSearch: (String) -> Unit,
    onInspect: (String, String) -> Unit,
    onBuildPacket: (String) -> Unit,
    onSubmit: (
        org.jarvis.ans100.alpha.data.ANS100HypothesisEvidenceReviewPacketBuilder.Packet,
        org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome,
        List<String>,
        String,
    ) -> Unit,
) {
    val packet = state.activePacket
    val packetSelectionKey = packet?.sources?.joinToString("|") { it.pageContentSha256 + it.canonicalUrl }
    var selectedPassageRefs by rememberSaveable(packetSelectionKey) {
        mutableStateOf(emptySet<String>())
    }
    var selectedOutcome by rememberSaveable(packetSelectionKey) {
        mutableStateOf("INSUFFICIENT_EVIDENCE")
    }
    var rationale by rememberSaveable(packetSelectionKey) { mutableStateOf("") }
    val outcomes = org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome.values()
    var expandedReviewId by rememberSaveable { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionHeading("Проверка гипотез", "доказательства · ревизия · аудит")
                Text(
                    "Поиск начинается только после нажатия кнопки. Каждая страница открывается отдельным действием. " +
                        "Поисковые результаты и извлечённые фрагменты не считаются подтверждёнными фактами.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onRefresh, modifier = Modifier.fillMaxWidth(), enabled = !state.isBusy) {
                    Text("Обновить очередь")
                }
                if (state.isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!state.isLoaded) {
                    Text("Очередь ещё не загружена.")
                } else if (state.requests.isEmpty()) {
                    Text(
                        "Сейчас нет гипотез, ожидающих ручной проверки. Новые элементы появятся после " +
                            "обработки завершённых диалоговых ходов, если ANS сформирует структурированные кандидаты.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        "Ожидают проверки: ${state.requests.size}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    state.requests.forEach { request ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    "${state.conceptLabels[request.fromConceptId] ?: request.fromConceptId} — ${request.relationType.name} → ${state.conceptLabels[request.toConceptId] ?: request.toConceptId}",
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text("Состояние: ${request.currentStatus.name}")
                                Text("Следующий шаг: ${request.action.name}")
                                Text("Свободных мест для доказательств: ${request.additionalEvidenceCapacity}")
                                Text(
                                    "Допустимые источники: " + request.permittedSources.joinToString { it.name },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "Исключённые ссылки: " + request.excludedEvidenceRefs.size,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(
                                    onClick = { onSearch(request.hypothesisId) },
                                    enabled = !state.isBusy && request.additionalEvidenceCapacity > 0 &&
                                        request.action != org.jarvis.ans100.alpha.data.ANS100HypothesisRevisionEngine.ReviewAction.MANUAL_CONFLICT_REVIEW,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Найти источники для этой гипотезы")
                                }
                                state.searchCandidates.filter { it.hypothesisId == request.hypothesisId }.forEach { lead ->
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(lead.title, fontWeight = FontWeight.Medium)
                                        if (lead.snippet.isNotBlank()) {
                                            Text(lead.snippet, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Text(
                                            lead.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        OutlinedButton(
                                            onClick = { onInspect(request.hypothesisId, lead.provenanceRef) },
                                            enabled = !state.isBusy,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("Открыть и проверить эту страницу") }
                                    }
                                }

                                val inspectedForRequest = state.inspectedPages.filter {
                                    it.page.hypothesisId == request.hypothesisId
                                }
                                if (inspectedForRequest.isNotEmpty()) {
                                    Text(
                                        "Открытые страницы: ${inspectedForRequest.size}/12",
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    inspectedForRequest.forEach { inspected ->
                                        Text(
                                            inspected.page.pageTitle.ifBlank { inspected.page.finalUrl },
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            "${inspected.page.finalUrl} · ${inspected.page.relevance.name} · фрагментов: ${inspected.extraction.candidates.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onBuildPacket(request.hypothesisId) },
                                        enabled = !state.isBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Собрать общий пакет из открытых страниц") }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (packet != null) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    SectionHeading("Пакет доказательств", "требуется ручная проверка")
                    Text(
                        "${state.conceptLabels[packet.fromConceptId] ?: packet.fromConceptId} — ${packet.relationType.name} → ${state.conceptLabels[packet.toConceptId] ?: packet.toConceptId}",
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(packet.pageTitle.ifBlank { "Страница без заголовка" })
                    Text("Страниц в пакете: ${packet.sources.size} · фрагментов: ${packet.passages.size}", fontWeight = FontWeight.SemiBold)
                    Text("Основная страница: ${packet.pageUrl}", style = MaterialTheme.typography.labelSmall)
                    Text("Основная страница: ${packet.pageStatus} · SHA-256: ${packet.pageContentSha256.take(16)}…")
                    Text(
                        "Источник не аутентифицирован. Разные домены не доказывают независимость публикаций.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (packet.warnings.isNotEmpty()) {
                        Text(
                            "Предупреждения: " + packet.warnings.joinToString { it.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text("Источники и происхождение", fontWeight = FontWeight.SemiBold)
                    packet.sources.forEach { source ->
                        Text(
                            "${source.host} · ${source.assessment.name} · независимость подтверждена: ${source.independenceConfirmed}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(source.canonicalUrl, style = MaterialTheme.typography.labelSmall)
                    }
                    val possibleSupportCount = packet.passages.count {
                        it.polarity == org.jarvis.ans100.alpha.data.ANS100HypothesisClaimPolarityAnalyzer.PolarityCandidate.POSSIBLE_SUPPORT
                    }
                    val possibleContradictionCount = packet.passages.count {
                        it.polarity == org.jarvis.ans100.alpha.data.ANS100HypothesisClaimPolarityAnalyzer.PolarityCandidate.POSSIBLE_CONTRADICTION
                    }
                    val ambiguousCount = packet.passages.count {
                        it.polarity == org.jarvis.ans100.alpha.data.ANS100HypothesisClaimPolarityAnalyzer.PolarityCandidate.AMBIGUOUS
                    }
                    val duplicateContentCount = packet.sources.count {
                        it.assessment == org.jarvis.ans100.alpha.data.ANS100HypothesisSourceAudit.Assessment.DUPLICATE_PAGE_CONTENT
                    }
                    val sameHostCount = packet.sources.count {
                        it.assessment == org.jarvis.ans100.alpha.data.ANS100HypothesisSourceAudit.Assessment.SAME_HOST_AS_EARLIER_SOURCE
                    }
                    Text(
                        "Сопоставление (эвристические кандидаты, не факты): возможная поддержка — $possibleSupportCount; " +
                            "возможное противоречие — $possibleContradictionCount; неоднозначные — $ambiguousCount.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Аудит: повтор содержимого — $duplicateContentCount; дополнительные страницы того же домена — $sameHostCount; " +
                            "разных доменов — ${packet.sources.map { it.host }.distinct().size}. Независимость издателей не установлена.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Фрагменты со всех открытых страниц", fontWeight = FontWeight.SemiBold)
                    if (packet.passages.isEmpty()) {
                        Text(
                            "Подходящих фрагментов с обоими понятиями не найдено. Нельзя подтвердить или опровергнуть гипотезу по этому пакету.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    packet.passages.forEach { passage ->
                        Row(verticalAlignment = Alignment.Top) {
                            Checkbox(
                                checked = passage.passageRef in selectedPassageRefs,
                                onCheckedChange = { checked ->
                                    selectedPassageRefs = if (checked) {
                                        selectedPassageRefs + passage.passageRef
                                    } else {
                                        selectedPassageRefs - passage.passageRef
                                    }
                                },
                            )
                            Column(
                                modifier = Modifier.weight(1f).padding(top = 11.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(passage.excerpt)
                                Text(
                                    "Кандидат: ${passage.polarity.name} · ${passage.polarityReason.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val passageSource = state.inspectedPages.firstOrNull { inspected ->
                                    inspected.extraction.candidates.any { it.passageRef == passage.passageRef }
                                }?.page
                                Text(
                                    "Страница: ${passageSource?.let { it.pageTitle.ifBlank { it.finalUrl } } ?: "источник не сопоставлен"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "Аудит: ${passage.sourceAssessment.name} · ссылка фрагмента: ${passage.passageRef}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Text("Решение человека", fontWeight = FontWeight.SemiBold)
                    outcomes.forEach { outcome ->
                        FilterChip(
                            selected = selectedOutcome == outcome.name,
                            onClick = { selectedOutcome = outcome.name },
                            label = {
                                Text(
                                    when (outcome) {
                                        org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome.CONFIRM_SUPPORT -> "Подтверждаю"
                                        org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome.CONFIRM_CONTRADICTION -> "Противоречие"
                                        org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome.INSUFFICIENT_EVIDENCE -> "Недостаточно данных"
                                        org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome.SOURCE_UNTRUSTED -> "Источник ненадёжен"
                                        org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome.CONFLICT_REQUIRES_REVIEW -> "Нужен разбор конфликта"
                                    },
                                )
                            },
                        )
                    }
                    OutlinedTextField(
                        value = rationale,
                        onValueChange = { rationale = it.take(1_000) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Почему принято это решение") },
                        minLines = 2,
                    )
                    val chosenOutcome = outcomes.first { it.name == selectedOutcome }
                    val needsPassage = chosenOutcome ==
                        org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome.CONFIRM_SUPPORT ||
                        chosenOutcome ==
                        org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewDecision.Outcome.CONFIRM_CONTRADICTION
                    Button(
                        onClick = { onSubmit(packet, chosenOutcome, selectedPassageRefs.toList(), rationale) },
                        enabled = !state.isBusy && rationale.isNotBlank() &&
                            (!needsPassage || selectedPassageRefs.isNotEmpty()),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Сохранить решение в журнал") }
                    Text(
                        "Только явное подтверждение/противоречие создаёт пользовательское свидетельство. Это не доказывает объективную истинность и не запускает автоматическое обучение нейронов.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionHeading("Журнал решений", "локальная история ручной проверки")
                if (state.recentDecisions.isEmpty()) {
                    Text(
                        "Сохранённых решений пока нет. Решения без достаточных доказательств также будут видны здесь, " +
                            "но не превращаются в подтверждение и не запускают обучение.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.recentDecisions.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "${entry.decision.outcome.name} · ${entry.state.name}",
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "${entry.decision.fromConceptId} — ${entry.decision.relationType.name} → ${entry.decision.toConceptId}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                entry.decision.rationale,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "Время: ${entry.decision.reviewedAtEpochMs} · ID: ${entry.decision.decisionId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "Отпечаток пакета: ${entry.decision.packetFingerprint.take(16)}… · " +
                                    "выбрано фрагментов: ${entry.decision.selectedPassageRefs.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            entry.evidence?.let { evidence ->
                                Text(
                                    "Свидетельство: ${evidence.source.name} · " +
                                        "${if (evidence.supports) "поддержка" else "противоречие"} · " +
                                        evidence.evidenceRef,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val previousReview = state.recentDecisions
                                .asSequence()
                                .filter { previous ->
                                    previous.decision.hypothesisId == entry.decision.hypothesisId &&
                                        (previous.decision.reviewedAtEpochMs < entry.decision.reviewedAtEpochMs ||
                                            (previous.decision.reviewedAtEpochMs == entry.decision.reviewedAtEpochMs &&
                                                previous.decision.decisionId < entry.decision.decisionId))
                                }
                                .maxWithOrNull(compareBy<org.jarvis.ans100.alpha.data.ANS100HypothesisManualReviewLedger.Entry> {
                                    it.decision.reviewedAtEpochMs
                                }.thenBy { it.decision.decisionId })
                            val historyDiff = previousReview?.let { previous ->
                                org.jarvis.ans100.alpha.data.ANS100HypothesisReviewHistoryComparator.compare(previous, entry)
                            }
                            historyDiff?.let { diff ->
                                Text(
                                    "Сравнение с ${diff.previousDecisionId}: " +
                                        "${if (diff.outcomeChanged) "вывод изменился" else "вывод прежний"} · " +
                                        "${if (diff.packetChanged) "состав проверки изменился" else "отпечаток проверки прежний"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "Источники: +${diff.addedSourceUrls.size} / −${diff.removedSourceUrls.size} / " +
                                        "изменено ${diff.changedSourceUrls.size}; фрагменты: " +
                                        "+${diff.addedPassageRefs.size} / −${diff.removedPassageRefs.size} / " +
                                        "изменено ${diff.changedPassageRefs.size}; выбранные: " +
                                        "+${diff.addedSelectedPassageRefs.size} / −${diff.removedSelectedPassageRefs.size}" +
                                        if (diff.snapshotsComparable) "" else " · снимки не сопоставимы",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (diff.addedSourceUrls.isNotEmpty() || diff.removedSourceUrls.isNotEmpty()) {
                                    Text(
                                        "Новые источники: ${diff.addedSourceUrls.take(2).joinToString()} · " +
                                            "убраны: ${diff.removedSourceUrls.take(2).joinToString()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (diff.addedPassageRefs.isNotEmpty() || diff.removedPassageRefs.isNotEmpty()) {
                                    Text(
                                        "Новые фрагменты: ${diff.addedPassageRefs.take(3).joinToString()} · " +
                                            "убраны: ${diff.removedPassageRefs.take(3).joinToString()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (diff.changedSourceUrls.isNotEmpty()) {
                                    Text(
                                        "Обновлены источники: ${diff.changedSourceUrls.take(2).joinToString()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (diff.changedPassageRefs.isNotEmpty()) {
                                    Text(
                                        "Изменены фрагменты: ${diff.changedPassageRefs.take(3).joinToString()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (diff.addedSelectedPassageRefs.isNotEmpty() || diff.removedSelectedPassageRefs.isNotEmpty()) {
                                    Text(
                                        "В выборе добавлены: ${diff.addedSelectedPassageRefs.take(3).joinToString()} · " +
                                            "убраны: ${diff.removedSelectedPassageRefs.take(3).joinToString()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (diff.addedWarnings.isNotEmpty() || diff.removedWarnings.isNotEmpty()) {
                                    Text(
                                        "Предупреждения +: ${diff.addedWarnings.joinToString()} · " +
                                            "−: ${diff.removedWarnings.joinToString()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        expandedReviewId = if (expandedReviewId == entry.decision.decisionId) null
                                        else entry.decision.decisionId
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(if (expandedReviewId == entry.decision.decisionId) "Скрыть материалы" else "Материалы проверки")
                                }
                                if (state.requests.any { it.hypothesisId == entry.decision.hypothesisId }) {
                                    Button(
                                        onClick = { onSearch(entry.decision.hypothesisId) },
                                        enabled = !state.isBusy,
                                        modifier = Modifier.weight(1f),
                                    ) { Text("Проверить снова") }
                                }
                            }
                            if (expandedReviewId == entry.decision.decisionId) {
                                val snapshot = entry.snapshot
                                if (snapshot == null) {
                                    Text(
                                        "Для этой старой записи подробный снимок источников не сохранялся.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    Text(
                                        "Снимок на момент решения: ${snapshot.pageTitle.ifBlank { snapshot.pageUrl }}",
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "URL: ${snapshot.pageUrl} · SHA-256: ${snapshot.pageContentSha256.take(16)}…",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    Text(
                                        "Источников: ${snapshot.sources.size} · фрагментов: ${snapshot.passages.size} · время: ${snapshot.fetchedAtEpochMs}",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    snapshot.sources.forEach { source ->
                                        Text(
                                            "Источник: ${source.host} · ${source.assessment} · ${source.canonicalUrl}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    snapshot.passages.forEach { passage ->
                                        Text(
                                            "• ${passage.polarity} / ${passage.polarityReason}: ${passage.excerpt}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text(
                                            "Источник фрагмента: ${passage.sourceUrl} · SHA-256: ${passage.pageContentSha256.take(12)}…",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (snapshot.warnings.isNotEmpty()) {
                                        Text(
                                            "Предупреждения: ${snapshot.warnings.joinToString()}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        "Это сохранённый снимок прежней проверки, а не повторная загрузка страницы и не подтверждение достоверности источников.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (entry != state.recentDecisions.last()) {
                            androidx.compose.material3.HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardScreen(
    backendLabel: String,
    isBusy: Boolean,
    signalActiveNeurons: Int,
    signalSpikeCount: Int,
    signalEvents: Int,
    attentionGateActive: Boolean,
    storageReady: Boolean,
    sessionCount: Int,
    draftCount: Int,
    memoryCount: Int,
    onOpenChat: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNeural: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "ans-core-pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ans-core-scale",
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            border = BorderStroke(1.dp, Color(0x66428FBE)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF091827)),
            elevation = CardDefaults.cardElevation(defaultElevation = 9.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().background(
                    Brush.linearGradient(
                        listOf(Color(0xFF12314B), Color(0xFF091A2A), Color(0xFF121A31)),
                        start = Offset.Zero,
                        end = Offset(1000f, 900f),
                    ),
                ).padding(20.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(0x222CBAFF),
                            border = BorderStroke(1.dp, Color(0x5549BFFF)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Box(Modifier.size(6.dp).background(
                                    if (isBusy) Color(0xFFFFC66D) else Color(0xFF62D9B5),
                                    CircleShape,
                                ))
                                Text(
                                    "NEURAL SYSTEM  /  ANS-100",
                                    color = Color(0xFF9AD9FF),
                                    style = MaterialTheme.typography.labelSmall,
                                    letterSpacing = 1.1.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Text("v0.6", color = Color(0xFF7194B2),
                            style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Text(
                                "JARVIS",
                                color = Color(0xFFF1F8FF),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.4.sp,
                            )
                            Text(
                                "Локальный интеллект.\nСвоя архитектура мышления.",
                                color = Color(0xFFB6CDE0),
                                style = MaterialTheme.typography.bodyMedium,
                                lineHeight = 22.sp,
                            )
                            Text(
                                if (isBusy) "СИСТЕМА ОБРАБАТЫВАЕТ ЗАПРОС" else "СИСТЕМА ГОТОВА К РАБОТЕ",
                                color = if (isBusy) Color(0xFFFFD18B) else Color(0xFF78DFC5),
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 0.8.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        NeuralCoreVisual(
                            pulse = pulse,
                            activeNeurons = signalActiveNeurons,
                            spikeCount = signalSpikeCount,
                            attentionGateActive = attentionGateActive,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onOpenChat,
                            modifier = Modifier.weight(1f).height(50.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) { Text("Открыть JARVIS", fontWeight = FontWeight.SemiBold) }
                        OutlinedButton(
                            onClick = onOpenNeural,
                            modifier = Modifier.height(50.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, Color(0xFF397BA7)),
                        ) { Text("Ядро ANS") }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "СИСТЕМНЫЙ МОНИТОР",
                    modifier = Modifier.weight(1f),
                    color = Color(0xFF82BDE5),
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.7.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (storageReady) "LOCAL STORAGE READY" else "STORAGE CHECK",
                    color = if (storageReady) Color(0xFF69D8B7) else Color(0xFFFFC66D),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, Color(0x443D7399)),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1C2C)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Диалоговый движок", color = Color(0xFF9CB9D0),
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.weight(1f))
                        Text(
                            if (isBusy) "PROCESSING" else "STANDBY",
                            color = if (isBusy) Color(0xFFFFC66D) else Color(0xFF75DCC0),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                        )
                    }
                    Text(backendLabel, color = Color(0xFFE5F3FF),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Box(Modifier.fillMaxWidth().height(4.dp)
                        .background(Color(0xFF18334A), RoundedCornerShape(50))) {
                        Box(
                            Modifier.fillMaxWidth(if (isBusy) 0.72f else 1f).height(4.dp)
                                .background(
                                    Brush.horizontalGradient(listOf(Color(0xFF328DCE), Color(0xFF5DD6E8))),
                                    RoundedCornerShape(50),
                                ),
                        )
                    }
                    Text(
                        "Сигнальный контур: $signalActiveNeurons активных нейронов · $signalSpikeCount импульсов · $signalEvents событий. Подсветка ядра отражает эти измерения, а не условную загрузку всей сети.",
                        color = Color(0xFF7898B2),
                        style = MaterialTheme.typography.labelSmall,
                        lineHeight = 16.sp,
                    )
                    Text(
                        "Attention gate: ${if (attentionGateActive) "активен" else "не активен"}. Это отдельный низкоуровневый контур, не полный мониторинг гибридной сети из 10 000 нейронов.",
                        color = Color(0xFF7898B2),
                        style = MaterialTheme.typography.labelSmall,
                        lineHeight = 16.sp,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("ЛОКАЛЬНАЯ СРЕДА", color = Color(0xFF82BDE5),
                style = MaterialTheme.typography.labelSmall, letterSpacing = 1.7.sp,
                fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                DashboardMetric("СЕССИИ", sessionCount.toString(), Modifier.weight(1f))
                DashboardMetric("ЗАДАЧИ", draftCount.toString(), Modifier.weight(1f))
                DashboardMetric("ПАМЯТЬ", memoryCount.toString(), Modifier.weight(1f))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("МОДУЛИ JARVIS", color = Color(0xFF82BDE5),
                style = MaterialTheme.typography.labelSmall, letterSpacing = 1.7.sp,
                fontWeight = FontWeight.SemiBold)
            DashboardAction("Нейронное ядро ANS-100", "Архитектура, обучение и эксперименты", "✧", onOpenNeural)
            DashboardAction("Память системы", "Локальные знания и сохранённые данные", "◈", onOpenMemory)
            DashboardAction("Рабочее пространство", "Сессии и активные задачи", "⌘", onOpenTasks)
            DashboardAction("Конфигурация", "Модель, внешний вид и параметры", "⚙", onOpenSettings)
        }
        Text(
            "JARVIS ANS-100  •  PRIVATE NEURAL ENVIRONMENT",
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF587A96),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            letterSpacing = 1.1.sp,
        )
    }
}

@Composable
private fun NeuralCoreVisual(
    pulse: Float,
    activeNeurons: Int = 0,
    spikeCount: Int = 0,
    attentionGateActive: Boolean = false,
) {
    Canvas(modifier = Modifier.size(148.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val outer = size.minDimension * 0.43f
        val middle = size.minDimension * 0.30f
        val inner = size.minDimension * 0.14f
        val nodes = listOf(
            Offset(center.x, center.y - outer),
            Offset(center.x + outer * 0.86f, center.y - outer * 0.5f),
            Offset(center.x + outer * 0.86f, center.y + outer * 0.5f),
            Offset(center.x, center.y + outer),
            Offset(center.x - outer * 0.86f, center.y + outer * 0.5f),
            Offset(center.x - outer * 0.86f, center.y - outer * 0.5f),
        )
        // These six points visualize the measured lightweight signal contour,
        // not all 10,000 neurons in the hybrid network.
        val litNodes = minOf(nodes.size, activeNeurons.coerceAtLeast(0))
        nodes.forEachIndexed { index, node ->
            val active = index < litNodes
            val alpha = if (active) 0.92f else 0.30f
            val radius = if (active) 4.0.dp.toPx() else 2.6.dp.toPx()
            drawLine(
                Color(0xFF59C9FF).copy(alpha = if (active) 0.72f else 0.18f),
                center,
                node,
                strokeWidth = if (active) 1.8.dp.toPx() else 1.0.dp.toPx(),
            )
            drawCircle(
                Color(0xFF58C8FF).copy(alpha = alpha),
                radius = radius,
                center = node,
            )
        }
        val signalGlow = if (spikeCount > 0 || attentionGateActive) 0.34f else 0.12f
        drawCircle(
            Color(0xFF3CBFFF).copy(alpha = signalGlow),
            radius = outer * pulse,
            center = center,
        )
        drawCircle(
            Color(0x6655C9FF).copy(alpha = if (attentionGateActive) 0.85f else 0.40f),
            radius = middle,
            center = center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = if (attentionGateActive) 2.4.dp.toPx() else 1.2.dp.toPx(),
            ),
        )
        drawCircle(Color(0xFF0B2943), radius = inner * 1.8f, center = center)
        drawCircle(
            if (attentionGateActive) Color(0xFF8BE7FF) else Color(0xFF66D5FF),
            radius = inner * pulse,
            center = center,
        )
    }
}

@Composable
private fun DashboardMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0x553A7198)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0D2033)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF83A9C5))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = Color(0xFFEAF6FF), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DashboardAction(title: String, subtitle: String, symbol: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        border = BorderStroke(1.dp, Color(0x553D7195)),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF102D46),
                border = BorderStroke(1.dp, Color(0x553C8BB9)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(symbol, color = Color(0xFF69C9FF), fontWeight = FontWeight.Bold)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = Color(0xFFE7F3FC), fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Color(0xFF91AEC4), style = MaterialTheme.typography.labelSmall)
            }
            Text("›", color = Color(0xFF6DC8FF), style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun Header(
    isBusy: Boolean,
    isSettingsOpen: Boolean,
    onSettingsClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.size(46.dp),
            shape = RoundedCornerShape(15.dp),
            color = Color(0xFF071A2B),
            border = BorderStroke(1.dp, Color(0xFF24577D)),
            shadowElevation = 8.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    "J",
                    color = Color(0xFF55C5FF),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "JARVIS",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFEAF6FF),
                letterSpacing = 2.sp,
            )
            Text(
                "ANS-100  /  NEURAL INTELLIGENCE",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF72A9CC),
                letterSpacing = 1.1.sp,
            )
        }
        ActivityStatusPill(isBusy = isBusy)
        IconButton(onClick = onSettingsClick) {
            Text(
                if (isSettingsOpen) "×" else "⚙",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActivityStatusPill(isBusy: Boolean) {
    val pulseScale by animateFloatAsState(
        targetValue = if (isBusy) 1.35f else 1f,
        animationSpec = if (isBusy) {
            infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse,
            )
        } else {
            tween(durationMillis = 180)
        },
        label = "jarvis-activity-pulse",
    )
    val accent = if (isBusy) Color(0xFF73D7FF) else Color(0xFF62B5FF)
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xFF0A2038),
        border = BorderStroke(1.dp, Color(0x9952AFFF)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .scale(pulseScale)
                    .background(accent, CircleShape),
            )
            Text(
                if (isBusy) "ОБРАБОТКА" else "ГОТОВ",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
    }
}

@Composable
private fun SystemStatusCard(storageReady: Boolean, notice: String?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0x8851AFFF)),
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Локальное хранилище", fontWeight = FontWeight.SemiBold)
            Text(
                if (storageReady) "Доступно · сохранение включено" else "Ошибка чтения данных",
                color = if (storageReady) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Встроенный диалог и локальная память работают без Termux. Подключение Termux — необязательное расширение для общих задач и JPVR.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!notice.isNullOrBlank()) {
                Text(notice, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(16.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SessionControls(
    session: LocalSession,
    onStatus: (LocalSessionStatus) -> Unit,
    enabled: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when (session.status) {
                LocalSessionStatus.OPEN -> "Открыта"
                LocalSessionStatus.PAUSED -> "На паузе"
                LocalSessionStatus.CLOSED -> "Закрыта"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        when (session.status) {
            LocalSessionStatus.OPEN -> {
                OutlinedButton(
                    enabled = enabled,
                    onClick = { onStatus(LocalSessionStatus.PAUSED) },
                ) { Text("Пауза") }
                TextButton(
                    enabled = enabled,
                    onClick = { onStatus(LocalSessionStatus.CLOSED) },
                ) { Text("Закрыть") }
            }
            LocalSessionStatus.PAUSED -> {
                Button(
                    enabled = enabled,
                    onClick = { onStatus(LocalSessionStatus.OPEN) },
                ) { Text("Продолжить") }
                TextButton(
                    enabled = enabled,
                    onClick = { onStatus(LocalSessionStatus.CLOSED) },
                ) { Text("Закрыть") }
            }
            LocalSessionStatus.CLOSED -> {
                Text("Только просмотр", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun DraftTaskCard(task: LocalTaskDraft, onDetails: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(task.title, fontWeight = FontWeight.Medium)
                Text(
                    "ЧЕРНОВИК · НЕ ОТПРАВЛЕНА",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(onClick = onDetails) { Text("Детали") }
        }
    }
}

@Composable
private fun TaskDetailsDialog(
    task: LocalTaskDraft,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Черновик задачи") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(task.title, style = MaterialTheme.typography.bodyLarge)
                Text("ID: ${task.id}", style = MaterialTheme.typography.labelSmall)
                Text("Сессия: ${task.sessionId}", style = MaterialTheme.typography.labelSmall)
                Text(
                    "Статус: локальный черновик. Движок не запускал эту задачу.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDelete) { Text("Удалить черновик") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        },
    )
}


@Composable
private fun RuntimeBridgePanel(
    state: RuntimeBridgeUiState,
    onConnect: () -> Unit,
    onRefresh: () -> Unit,
    onCreateSession: (String) -> Unit,
    onCreateTask: (String, String) -> Unit,
    onSetSessionStatus: (String, String, Int) -> Unit,
    onCancelTask: (String, Int) -> Unit,
    onRunMemorySearch: (String, Int, String) -> Unit,
    onPreviewReasoning: (RuntimeReasoningPreviewRequest) -> Unit,
    onSaveAccessToken: (String) -> Unit,
    onForgetAccessToken: () -> Unit,
    onCheckExtension: () -> Unit,
    onOpenTermux: () -> Unit,
) {
    var accessTokenInput by remember { mutableStateOf("") }
    var showTermuxGuide by rememberSaveable { mutableStateOf(true) }
    var sessionTitle by rememberSaveable { mutableStateOf("") }
    var taskTitle by rememberSaveable { mutableStateOf("") }
    var selectedSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var previewTaskId by rememberSaveable { mutableStateOf("android-preview") }
    var previewGoalDescription by rememberSaveable { mutableStateOf("Подготовить систему к работе") }
    var previewInitialFacts by rememberSaveable { mutableStateOf("battery_ok") }
    var previewGoalFacts by rememberSaveable { mutableStateOf("ready") }
    var previewActionsText by rememberSaveable {
        mutableStateOf(
            "power_on | Включить питание | battery_ok | powered_on\n" +
                "boot | Запустить систему | powered_on | ready"
        )
    }
    var previewInputError by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingMemorySearchTask by remember { mutableStateOf<RuntimeTaskSnapshot?>(null) }
    val snapshot = state.snapshot
    val selectedSession = snapshot?.sessions?.firstOrNull {
        it.sessionId == selectedSessionId
    } ?: snapshot?.sessions?.firstOrNull { it.status == "open" }

    val uriHandler = LocalUriHandler.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0x8851AFFF)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            SectionHeading("Необязательное расширение Termux", "встроенное ядро JARVIS работает самостоятельно")
            Text(
                when (resolveOptionalTermuxExtensionStatus(
                    installed = state.extensionInstalled,
                    hasToken = state.hasAccessToken,
                    connected = state.isConnected,
                )) {
                    OptionalTermuxExtensionStatus.NOT_INSTALLED ->
                        "Termux не установлен. Диалог и встроенная обработка ANS-100 продолжают работать прямо в приложении."
                    OptionalTermuxExtensionStatus.NEEDS_TOKEN ->
                        "Termux обнаружен. Для дополнительных возможностей запустите локальную консоль и сохраните выданный ею токен."
                    OptionalTermuxExtensionStatus.READY_TO_CONNECT ->
                        "Termux установлен и токен сохранён. Запустите локальную консоль JARVIS в Termux, затем подключите расширение."
                    OptionalTermuxExtensionStatus.CONNECTED ->
                        "Расширение подключено: доступны общая JPVR-память, реестр задач/сессий и ограниченный символьный preview."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0x6656B9FF)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Как подключить Termux", fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary)
                        TextButton(onClick = { showTermuxGuide = !showTermuxGuide }) {
                            Text(if (showTermuxGuide) "Свернуть" else "Показать")
                        }
                    }
                    if (showTermuxGuide) {
                        Text(
                            "Шаг 1. Скачайте F-Droid только с официального сайта. Не используйте рекламные APK-сайты, случайные зеркала и ссылки из комментариев.",
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedButton(
                            onClick = { uriHandler.openUri("https://f-droid.org/") },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Открыть официальный сайт F-Droid") }
                        Text(
                            "На сайте нажмите Download F-Droid, скачайте APK и откройте его. Android может попросить временно разрешить браузеру установку неизвестных приложений. Разрешите установку только для этого браузера, установите F-Droid, а затем при желании отключите это разрешение обратно.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Шаг 2. Запустите F-Droid и дождитесь первой загрузки каталога. Если список приложений пустой, подождите окончания обновления репозитория или откройте вкладку «Обновления» и потяните её вниз.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Шаг 3. Найдите именно приложение «Termux» (пакет com.termux) в официальном каталоге F-Droid. Не путайте его с Termux:API, Termux:Widget и другими дополнениями.",
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedButton(
                            onClick = { uriHandler.openUri("https://f-droid.org/packages/com.termux/") },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Открыть страницу оригинального Termux") }
                        Text(
                            "Нажмите «Установить» и дождитесь завершения. Это будет последняя версия Termux, которую F-Droid уже опубликовал в своём каталоге. Она не обязательно совпадает с самым новым релизом GitHub в тот же день: публикация F-Droid иногда задерживается на несколько дней или дольше.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Важно: не смешивайте источники Termux и его дополнений. Если Termux установлен из F-Droid, все его дополнения тоже устанавливайте из F-Droid. APK из F-Droid и GitHub имеют разные подписи и могут не обновлять друг друга. Если Termux уже установлен из другого источника, сначала сделайте резервную копию его данных; удаление Termux без копии может стереть файлы и настройки.",
                            color = MaterialTheme.colorScheme.tertiary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text("Шаг 4. Откройте Termux. При первом запуске он подготовит базовую среду — дождитесь окончания, не закрывайте приложение. Затем выполните команды по одной или вставьте весь блок:")
                        Text(
                            "pkg update\npkg upgrade -y\npkg install -y python git gh",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "Если обновление репозитория завершается ошибкой, выполните termux-change-repo, выберите Main repository и доступное зеркало, затем повторите pkg update.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Шаг 5. Репозиторий JARVIS сейчас закрытый, поэтому обычный git clone без авторизации не сработает. Установленный GitHub CLI запросит вход через официальный сайт GitHub. Используйте аккаунт, которому открыт доступ к этому репозиторию:",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "gh auth login --hostname github.com --git-protocol https --web\ngh auth setup-git",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "Termux покажет одноразовый код. Откройте официальный github.com, введите его и подтвердите вход. GitHub CLI может сохранить данные входа в своём файле конфигурации, если в Termux нет системного хранилища учётных данных. Защитите телефон блокировкой экрана, не передавайте папку конфигурации gh и резервные копии Termux. Не отправляйте код, пароль или токены в чат. Если позже вам больше не понадобится получать обновления закрытого репозитория, можно удалить сохранённый вход командой gh auth logout --hostname github.com.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text("Шаг 6. Скачайте именно рабочую экспериментальную ветку JARVIS (не main):")
                        Text(
                            "git clone --branch experiment/jarvis-integrated-prototype-v1 --single-branch https://github.com/maksrugu123-sys/jarvis-ans100-alpha.git\ncd jarvis-ans100-alpha",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text("Шаг 7. Запустите локальное расширение:")
                        Text(
                            "python3 -m tools.jarvis_app --port 8765 --platform android",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "При первом запуске в Termux появится одноразовый ANDROID / PWA ACCESS TOKEN. Скопируйте его сразу, вернитесь в JARVIS → Система, вставьте токен, нажмите «Сохранить токен», затем «Подключить расширение». Токен нельзя публиковать или пересылать.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Если токен потерян: остановите сервер сочетанием Ctrl+C и запустите заново команду python3 -m tools.jarvis_app --port 8765 --platform android --rotate-token. Старый токен перестанет работать.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Чтобы обновить исходный код позже, остановите сервер, откройте папку проекта и выполните: cd ~/jarvis-ans100-alpha && git pull --ff-only origin experiment/jarvis-integrated-prototype-v1. Затем снова запустите команду из шага 7.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Пока расширение нужно, Termux и процесс JARVIS должны оставаться запущенными. Чтобы остановить сервер, нажмите Ctrl+C. Основной чат, локальная память и обработка сообщений в Android-приложении продолжают работать без Termux.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = onCheckExtension,
                    modifier = Modifier.weight(1f),
                ) { Text("Проверить Termux") }
                if (state.extensionInstalled) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = onOpenTermux,
                        modifier = Modifier.weight(1f),
                    ) { Text("Открыть Termux") }
                }
            }
            if (state.extensionInstalled && !state.isConnected) {
                Text(
                    "В корне репозитория в Termux запустите: python3 -m tools.jarvis_app --port 8765 --platform android",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.extensionInstalled || state.hasAccessToken) {
                OutlinedTextField(
                    value = accessTokenInput,
                    onValueChange = { accessTokenInput = it.take(64) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Токен доступа из Termux") },
                    placeholder = { Text("43 символа Base64URL") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !state.isBusy,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            onSaveAccessToken(accessTokenInput.trim())
                            accessTokenInput = ""
                        },
                        enabled = !state.isBusy && accessTokenInput.trim().length == 43,
                        modifier = Modifier.weight(1f),
                    ) { Text("Сохранить токен") }
                    if (state.hasAccessToken) {
                        OutlinedButton(
                            enabled = !state.isBusy,
                            onClick = onForgetAccessToken,
                        ) { Text("Удалить токен") }
                    }
                }
                if (state.hasAccessToken) {
                    Text(
                        "Токен зашифрован Android Keystore и используется только для локального соединения с расширением.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                when {
                    state.isBusy -> "Проверяется локальное расширение…"
                    state.isConnected && snapshot != null ->
                        "Подключено · JPVR checkpoint ${snapshot.checkpointVersion}"
                    state.extensionInstalled -> "Termux установлен · сервис можно подключить отдельно"
                    else -> "Автономный режим · Termux не требуется"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.isConnected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                enabled = !state.isBusy && state.extensionInstalled && state.hasAccessToken,
                onClick = if (state.isConnected) onRefresh else onConnect,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        state.isBusy -> "Подключение…"
                        state.isConnected -> "Обновить состояние расширения"
                        !state.extensionInstalled -> "Встроенное ядро активно"
                        else -> "Подключить расширение"
                    }
                )
            }
            if (!state.error.isNullOrBlank()) {
                Text(
                    state.error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (!state.message.isNullOrBlank()) {
                Text(state.message, style = MaterialTheme.typography.labelSmall)
            }

            if (state.isConnected && snapshot != null) {
                Text(
                    "Manager: ${snapshot.managerId} · Событий: ${snapshot.eventCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Инструменты: отключены · Внешние действия: отключены · Удалённый доступ: отключён",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = sessionTitle,
                    onValueChange = { sessionTitle = it.take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Новая сессия JARVIS") },
                    singleLine = true,
                    enabled = !state.isBusy,
                )
                Button(
                    onClick = {
                        onCreateSession(sessionTitle.trim())
                        sessionTitle = ""
                    },
                    enabled = !state.isBusy && sessionTitle.isNotBlank() &&
                        snapshot.sessions.size < 128,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Создать сессию в JPVR") }

                if (snapshot.sessions.isNotEmpty()) {
                    Text("Сессии ядра", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(snapshot.sessions, key = { it.sessionId }) { session ->
                            FilterChip(
                                selected = session.sessionId == selectedSession?.sessionId,
                                onClick = { selectedSessionId = session.sessionId },
                                enabled = !state.isBusy,
                                label = {
                                    Text("${session.title} · ${runtimeStatusLabel(session.status)}")
                                },
                            )
                        }
                    }
                } else {
                    Text(
                        "В реестре пока нет сессий.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                if (selectedSession != null) {
                    Text(
                        "Выбрана: ${selectedSession.title} · revision ${selectedSession.revision}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (selectedSession.status) {
                            "open" -> {
                                OutlinedButton(
                                    enabled = !state.isBusy,
                                    onClick = {
                                        onSetSessionStatus(
                                            selectedSession.sessionId, "paused", selectedSession.revision,
                                        )
                                    },
                                ) { Text("Пауза") }
                                TextButton(
                                    enabled = !state.isBusy,
                                    onClick = {
                                        onSetSessionStatus(
                                            selectedSession.sessionId, "closed", selectedSession.revision,
                                        )
                                    },
                                ) { Text("Закрыть") }
                            }
                            "paused" -> {
                                Button(
                                    enabled = !state.isBusy,
                                    onClick = {
                                        onSetSessionStatus(
                                            selectedSession.sessionId, "open", selectedSession.revision,
                                        )
                                    },
                                ) { Text("Продолжить") }
                                TextButton(
                                    enabled = !state.isBusy,
                                    onClick = {
                                        onSetSessionStatus(
                                            selectedSession.sessionId, "closed", selectedSession.revision,
                                        )
                                    },
                                ) { Text("Закрыть") }
                            }
                            else -> Text(
                                "Сессия закрыта · только просмотр",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = taskTitle,
                        onValueChange = { taskTitle = it.take(512) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Новая задача ядра") },
                        placeholder = { Text("Задача попадёт в очередь, но не будет исполнена") },
                        minLines = 2,
                        maxLines = 3,
                        enabled = !state.isBusy && selectedSession.status == "open",
                    )
                    Button(
                        onClick = {
                            onCreateTask(selectedSession.sessionId, taskTitle.trim())
                            taskTitle = ""
                        },
                        enabled = !state.isBusy && selectedSession.status == "open" &&
                            taskTitle.isNotBlank() && snapshot.tasks.size < 1024,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Создать задачу в JARVIS") }
                }

                Text("Задачи реестра", style = MaterialTheme.typography.labelMedium)
                if (snapshot.tasks.isEmpty()) {
                    Text("Задач пока нет.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        items(snapshot.tasks.asReversed(), key = { it.taskId }) { task ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(task.title, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${runtimeStatusLabel(task.status)} · revision ${task.revision}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (!task.failureCode.isNullOrBlank()) {
                                            Text(
                                                "Ошибка: ${task.failureCode}",
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                    if (task.status == "queued") {
                                        Column(horizontalAlignment = Alignment.End) {
                                            val owningSessionOpen = snapshot.sessions.any {
                                                it.sessionId == task.sessionId && it.status == "open"
                                            }
                                            TextButton(
                                                enabled = !state.isBusy && owningSessionOpen &&
                                                    task.title.isNotBlank() && task.title.length <= 240,
                                                onClick = { pendingMemorySearchTask = task },
                                            ) { Text("Запустить поиск") }
                                            TextButton(
                                                enabled = !state.isBusy,
                                                onClick = { onCancelTask(task.taskId, task.revision) },
                                            ) { Text("Отменить") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                state.taskExecutionResult?.let { result ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Результат безопасной задачи", fontWeight = FontWeight.SemiBold)
                            Text("Статус: ${runtimeStatusLabel(result.status)}")
                            Text("Поиск по запросу: «${result.query}»", style = MaterialTheme.typography.bodySmall)
                            if (result.matches.isEmpty()) {
                                Text("В подтверждённой памяти совпадений не найдено.")
                            } else {
                                result.matches.forEach { match ->
                                    Text(match.category, fontWeight = FontWeight.Medium)
                                    Text(match.excerpt, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text(
                                "Использовались только воспоминания с явным подтверждением пользователя. Никаких внешних изменений не выполнялось.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                pendingMemorySearchTask?.let { task ->
                    AlertDialog(
                        onDismissRequest = { pendingMemorySearchTask = null },
                        title = { Text("Подтвердить запуск задачи?") },
                        text = {
                            Text(
                                "JARVIS выполнит только read-only memory.search по одобренным воспоминаниям. Запрос: «${task.title}». Браузер, команды оболочки и запись файлов не используются.",
                            )
                        },
                        confirmButton = {
                            Button(
                                enabled = !state.isBusy,
                                onClick = {
                                    onRunMemorySearch(task.taskId, task.revision, task.title)
                                    pendingMemorySearchTask = null
                                },
                            ) { Text("Запустить безопасный поиск") }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingMemorySearchTask = null }) {
                                Text("Не запускать")
                            }
                        },
                    )
                }

                SectionHeading("Предварительное планирование", "Reasoning Engine V0.1 · без исполнения")
                Text(
                    "Задайте факты и простые переходы. Это отдельный символьный анализ: он не запускает очередь задач и не меняет JPVR.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = previewTaskId,
                    onValueChange = { previewTaskId = it.take(128) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("ID анализа") },
                    singleLine = true,
                    enabled = !state.isBusy,
                )
                OutlinedTextField(
                    value = previewGoalDescription,
                    onValueChange = { previewGoalDescription = it.take(512) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Что нужно получить") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = !state.isBusy,
                )
                OutlinedTextField(
                    value = previewInitialFacts,
                    onValueChange = { previewInitialFacts = it.take(2048) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Начальные факты через запятую") },
                    placeholder = { Text("battery_ok, network_ready") },
                    singleLine = true,
                    enabled = !state.isBusy,
                )
                OutlinedTextField(
                    value = previewGoalFacts,
                    onValueChange = { previewGoalFacts = it.take(2048) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Целевые факты через запятую") },
                    placeholder = { Text("ready") },
                    singleLine = true,
                    enabled = !state.isBusy,
                )
                OutlinedTextField(
                    value = previewActionsText,
                    onValueChange = { previewActionsText = it.take(12_000) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Действия — по одному на строку") },
                    placeholder = {
                        Text("id | описание | нужны факты | добавить факты | удалить факты (необязательно)")
                    },
                    minLines = 3,
                    maxLines = 7,
                    enabled = !state.isBusy,
                )
                Text(
                    "Формат строки: id | описание | предусловия | добавить | удалить (последнее поле можно пропустить). " +
                        "Факты — идентификаторы через запятую. Максимум 16 действий и 32 факта в каждом списке.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!previewInputError.isNullOrBlank()) {
                    Text(
                        previewInputError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Button(
                    onClick = {
                        try {
                            val request = buildRuntimeReasoningPreview(
                                taskId = previewTaskId,
                                goalDescription = previewGoalDescription,
                                initialFactsText = previewInitialFacts,
                                goalFactsText = previewGoalFacts,
                                actionsText = previewActionsText,
                            )
                            previewInputError = null
                            onPreviewReasoning(request)
                        } catch (error: IllegalArgumentException) {
                            previewInputError = error.message ?: "Проверьте поля символьного плана."
                        }
                    },
                    enabled = !state.isBusy && state.isConnected && snapshot != null &&
                        previewTaskId.isNotBlank() && previewGoalDescription.isNotBlank() &&
                        previewGoalFacts.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (state.isBusy) "Расчёт…" else "Рассчитать план без запуска") }

                state.reasoningPreview?.let { preview ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Результат символьного планирования", fontWeight = FontWeight.SemiBold)
                            Text(
                                reasoningStatusLabel(preview.status),
                                color = if (preview.status == "solved") MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "ID: ${preview.taskId} · раскрыто состояний: ${preview.expandedStates}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (preview.status == "solved" && preview.plan.isEmpty()) {
                                Text("Цель уже выполняется по начальным фактам; дополнительные действия не нужны.")
                            }
                            preview.plan.forEach { step ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${step.index}. ${step.summary}", fontWeight = FontWeight.Medium)
                                    Text(
                                        "Действие: ${step.actionId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (step.requiredFacts.isNotEmpty()) {
                                        Text(
                                            "Требует: ${step.requiredFacts.joinToString()}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    if (step.addedFacts.isNotEmpty() || step.deletedFacts.isNotEmpty()) {
                                        Text(
                                            "Изменения: +${step.addedFacts.joinToString()} −${step.deletedFacts.joinToString()}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                            if (preview.status != "solved") {
                                Text(
                                    "Цель не была доказана в заданной модели. Измените факты или действия и повторите preview.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Text(
                                "Прогнозируемые факты: ${preview.predictedFinalFacts.joinToString().ifBlank { "—" }}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "Важно: действия не исполнялись. Это не запуск задачи и не разрешение на выполнение.",
                                fontWeight = FontWeight.Medium,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            } else {
                Text(
                    "В Termux запустите: python3 -m tools.jarvis_app --port 8765. " +
                        "После запуска нажмите «Подключить JARVIS».",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun buildRuntimeReasoningPreview(
    taskId: String,
    goalDescription: String,
    initialFactsText: String,
    goalFactsText: String,
    actionsText: String,
): RuntimeReasoningPreviewRequest {
    val id = taskId.trim()
    val description = goalDescription.trim()
    require(FACT_ID_PATTERN.matches(id)) { "ID анализа должен быть от 1 до 128 символов и содержать только буквы, цифры, точку, дефис, подчёркивание или двоеточие." }
    require(description.isNotEmpty() && description.length <= 512) {
        "Описание цели должно содержать от 1 до 512 символов."
    }
    val initialFacts = parseRuntimeFacts(initialFactsText, "Начальные факты")
    val goalFacts = parseRuntimeFacts(goalFactsText, "Целевые факты")
    require(goalFacts.isNotEmpty()) { "Добавьте хотя бы один целевой факт." }

    val lines = actionsText.lineSequence()
        .mapIndexed { index, value -> (index + 1) to value.trim() }
        .filter { it.second.isNotEmpty() }
        .toList()
    require(lines.size <= 16) { "Допускается не более 16 действий." }
    val seenActionIds = HashSet<String>()
    val actions = lines.map { (lineNumber, line) ->
        val fields = line.split('|').map(String::trim)
        require(fields.size == 4 || fields.size == 5) {
            "Строка $lineNumber: нужно 4 или 5 полей, разделённых символом |."
        }
        val actionId = fields[0]
        val summary = fields[1]
        require(FACT_ID_PATTERN.matches(actionId)) {
            "Строка $lineNumber: некорректный ID действия."
        }
        require(seenActionIds.add(actionId)) {
            "Строка $lineNumber: ID действия повторяется."
        }
        require(summary.isNotEmpty() && summary.length <= 256) {
            "Строка $lineNumber: описание действия должно быть от 1 до 256 символов."
        }
        val preconditions = parseRuntimeFacts(fields[2], "Предусловия в строке $lineNumber")
        val addFacts = parseRuntimeFacts(fields[3], "Добавляемые факты в строке $lineNumber")
        val deleteFacts = parseRuntimeFacts(fields.getOrElse(4) { "" }, "Удаляемые факты в строке $lineNumber")
        require(addFacts.isNotEmpty() || deleteFacts.isNotEmpty()) {
            "Строка $lineNumber: действие должно добавлять или удалять хотя бы один факт."
        }
        require(addFacts.intersect(deleteFacts.toSet()).isEmpty()) {
            "Строка $lineNumber: один факт нельзя одновременно добавлять и удалять."
        }
        RuntimePlanningAction(
            actionId = actionId,
            summary = summary,
            preconditions = preconditions,
            addFacts = addFacts,
            deleteFacts = deleteFacts,
        )
    }
    return RuntimeReasoningPreviewRequest(
        taskId = id,
        goalDescription = description,
        initialFacts = initialFacts,
        goalFacts = goalFacts,
        actions = actions,
    )
}

private fun parseRuntimeFacts(raw: String, label: String): List<String> {
    if (raw.isBlank()) return emptyList()
    val facts = raw.split(',').map(String::trim)
    require(facts.size <= 32 && facts.all { it.isNotEmpty() && FACT_ID_PATTERN.matches(it) }) {
        "$label: используйте до 32 непустых идентификаторов через запятую."
    }
    require(facts.distinct().size == facts.size) { "$label: повторяющиеся факты запрещены." }
    return facts
}

private val FACT_ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")

private fun reasoningStatusLabel(status: String): String = when (status) {
    "solved" -> "План найден"
    "no_plan" -> "План не найден"
    "depth_limit" -> "Достигнут лимит глубины"
    "search_limit" -> "Достигнут лимит поиска"
    else -> status
}

private fun runtimeStatusLabel(status: String): String = when (status) {
    "open" -> "открыта"
    "paused" -> "пауза"
    "closed" -> "закрыта"
    "queued" -> "в очереди"
    "running" -> "в работе"
    "waiting" -> "ожидает"
    "completed" -> "завершена"
    "failed" -> "ошибка"
    "cancelled" -> "отменена"
    else -> status
}


private val JARVIS_HTTP_URL_PATTERN = Regex("""https?://[^\s<>"]+""")
private const val JARVIS_URL_ANNOTATION = "jarvis-source-url"

@Composable
private fun MessageBodyText(message: String) {
    val uriHandler = LocalUriHandler.current
    val annotatedMessage = remember(message) {
        buildAnnotatedString {
            var cursor = 0
            JARVIS_HTTP_URL_PATTERN.findAll(message).forEach { match ->
                if (match.range.first < cursor) return@forEach
                val cleanUrl = match.value.trimEnd('.', ',', ';', ':', '!', '?', ']', '}')
                if (cleanUrl.isNotEmpty()) {
                    val urlEnd = match.range.first + cleanUrl.length
                    append(message.substring(cursor, match.range.first))
                    pushStringAnnotation(
                        tag = JARVIS_URL_ANNOTATION,
                        annotation = cleanUrl,
                    )
                    withStyle(
                        SpanStyle(
                            color = Color(0xFF83C8FF),
                            textDecoration = TextDecoration.Underline,
                        ),
                    ) {
                        append(cleanUrl)
                    }
                    pop()
                    append(message.substring(urlEnd, match.range.last + 1))
                    cursor = match.range.last + 1
                }
            }
            append(message.substring(cursor))
        }
    }

    ClickableText(
        text = annotatedMessage,
        style = MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSurface,
        ),
        onClick = { offset ->
            annotatedMessage.getStringAnnotations(
                tag = JARVIS_URL_ANNOTATION,
                start = offset,
                end = offset,
            ).firstOrNull()?.item?.let { url ->
                runCatching { uriHandler.openUri(url) }
            }
        },
    )
}

@Composable
private fun ConversationComposer(
    input: String,
    onInputChange: (String) -> Unit,
    onSend: (String) -> Unit,
    isBusy: Boolean,
    glowEnabled: Boolean = true,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().then(rememberGlowBorder(glowEnabled, 22.dp)),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Сообщение JARVIS…") },
                minLines = 1,
                maxLines = 4,
                enabled = !isBusy,
            )
            Button(
                onClick = { onSend(input) },
                enabled = input.isNotBlank() && !isBusy,
                modifier = Modifier.heightIn(min = 56.dp),
            ) {
                Text("Отправить")
            }
        }
    }
}

private data class TerminalPopulationEdge(
    val sourcePopulation: String,
    val targetPopulation: String,
    val impulseCount: Int,
    val averageStrength: Double,
    val latestTrace: org.jarvis.ans100.alpha.data.AndroidNeuronImpulseTrace,
)

private val terminalPopulationRanges = listOf(
    Triple("evidence_input", 0, 1_200),
    Triple("association", 1_200, 4_000),
    Triple("working_state", 4_000, 5_800),
    Triple("candidate", 5_800, 7_300),
    Triple("critic_uncertainty", 7_300, 8_500),
    Triple("goal_planning", 8_500, 8_800),
    Triple("canonical_readout", 8_800, 9_400),
    Triple("decision_readout", 9_400, 10_000),
)

private fun terminalPopulationForNeuron(neuronId: Int): String =
    terminalPopulationRanges.firstOrNull { neuronId >= it.second && neuronId < it.third }?.first
        ?: "external"

@Composable
private fun JarvisTerminalScreen(
    events: List<JarvisTerminalEvent>,
    populations: List<org.jarvis.ans100.alpha.data.AndroidNeuronPopulationActivity>,
    impulseTraces: List<org.jarvis.ans100.alpha.data.AndroidNeuronImpulseTrace>,
    activityTimeline: List<JarvisNeuronTimelineSample>,
    canonicalReadoutSynapseCount: Int?,
    isBusy: Boolean,
    backendLabel: String,
    processedEvents: Int,
    spikeCount: Int,
    activeNeurons: Int,
    lastDurationMs: Long,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedPopulationId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedEdgeKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTimelineIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var showOnlyProblems by rememberSaveable { mutableStateOf(false) }
    val problemEvents = events.filter { it.level == "WARN" || it.level == "ERROR" }
    val visibleEvents = if (showOnlyProblems) problemEvents else events
    val populationEdges = remember(impulseTraces) {
        impulseTraces.filter { trace ->
            terminalPopulationForNeuron(trace.sourceNeuronId) != "external" &&
                terminalPopulationForNeuron(trace.targetNeuronId) != "external"
        }.groupBy { trace ->
            terminalPopulationForNeuron(trace.sourceNeuronId) to
                terminalPopulationForNeuron(trace.targetNeuronId)
        }.map { (pair, traces) ->
            TerminalPopulationEdge(
                sourcePopulation = pair.first,
                targetPopulation = pair.second,
                impulseCount = traces.size,
                averageStrength = traces.map { it.strength }.average(),
                latestTrace = traces.last(),
            )
        }.sortedWith(compareByDescending<TerminalPopulationEdge> { it.impulseCount }
            .thenBy { it.sourcePopulation }.thenBy { it.targetPopulation })
    }
    val selectedEdge = populationEdges.firstOrNull {
        "${it.sourcePopulation}->${it.targetPopulation}" == selectedEdgeKey
    } ?: populationEdges.firstOrNull()
    val selectedPopulation = populations.firstOrNull { it.populationId == selectedPopulationId }
        ?: populations.firstOrNull()
    val maxSpikes = populations.maxOfOrNull { it.spikeCount }?.coerceAtLeast(1) ?: 1
    val connectivityAudit = remember { AndroidHybridTopologyV2.connectivityAudit() }
    val totalIsolatedNeurons = connectivityAudit.sumOf { it.isolatedNeuronCount }
    val totalFixedConnections = connectivityAudit.sumOf { it.outgoingConnectionCount }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Text("JARVIS · SYSTEM TERMINAL", color = Color(0xFF79D7FF),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (isBusy) "ВЫПОЛНЕНИЕ ЗАДАЧИ" else "ОЖИДАНИЕ",
                    color = if (isBusy) Color(0xFF6BE3B0) else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = onClear, enabled = events.isNotEmpty()) { Text("Очистить") }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1B2A)),
            border = BorderStroke(1.dp, Color(0xFF245477))) {
            Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(backendLabel, color = Color(0xFFB5D7EE), style = MaterialTheme.typography.labelSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TerminalMetric("События", processedEvents.toString())
                    TerminalMetric("Импульсы", spikeCount.toString())
                    TerminalMetric("Активные", activeNeurons.toString())
                }
                Text("Последний цикл: ${lastDurationMs} мс",
                    color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("НАЙДЕННЫЕ ПРОБЛЕМЫ", color = Color(0xFFFFC46B),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Предупреждений: ${problemEvents.count { it.level == "WARN" }} · ошибок: ${problemEvents.count { it.level == "ERROR" }}",
                    color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall,
                )
            }
            FilterChip(
                selected = showOnlyProblems,
                onClick = { showOnlyProblems = !showOnlyProblems },
                label = { Text(if (showOnlyProblems) "Только проблемы" else "Все события") },
            )
        }

        Text("АКТИВНОСТЬ НЕЙРОННЫХ ПОПУЛЯЦИЙ",
            color = Color(0xFF79D7FF), style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold)
        if (populations.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1A29))) {
                Text("Данные появятся после завершения первого нейронного прохода.",
                    Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(populations, key = { it.populationId }) { population ->
                    val selected = population.populationId == (selectedPopulation?.populationId)
                    Card(
                        modifier = Modifier.width(142.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) Color(0xFF12334A) else Color(0xFF0A1A29),
                        ),
                        border = BorderStroke(1.dp,
                            if (selected) Color(0xFF55C7F5) else Color(0x332D6388)),
                        onClick = { selectedPopulationId = population.populationId },
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(population.populationId, color = Color(0xFFBDEBFF),
                                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                                maxLines = 1)
                            Text("${population.spikeCount} имп.", color = Color(0xFF73D4FF),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(
                                progress = population.spikeCount.toFloat() / maxSpikes.toFloat(),
                                modifier = Modifier.fillMaxWidth(),
                                color = Color(0xFF42BFEF),
                                trackColor = Color(0xFF20384A),
                            )
                            Text("${population.uniqueSpikingNeurons} активных нейронов",
                                color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            selectedPopulation?.let { population ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2031)),
                    border = BorderStroke(1.dp, Color(0xFF245477))) {
                    Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("ПОПУЛЯЦИЯ · ${population.populationId}",
                            color = Color(0xFF79D7FF), fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TerminalMetric("Получено", population.receivedEventCount.toString())
                            TerminalMetric("Обработано", population.uniqueNeuronsProcessed.toString())
                            TerminalMetric("Сработало", population.uniqueSpikingNeurons.toString())
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TerminalMetric("Импульсы", population.spikeCount.toString())
                            TerminalMetric("На выходе", population.outgoingEventCount.toString())
                        }
                    }
                }
            }

            Text("СТРУКТУРНАЯ СВЯЗНОСТЬ · БАЗОВАЯ ТОПОЛОГИЯ",
                color = Color(0xFF79D7FF), style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold)
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1A29)),
                border = BorderStroke(1.dp, Color(0xFF245477))) {
                Column(Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("${totalFixedConnections} фиксированных связей · изолированных нейронов: ${totalIsolatedNeurons}",
                        color = if (totalIsolatedNeurons == 0) Color(0xFF6BE3B0) else Color(0xFFFFC46B),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold)
                    Text(
                        canonicalReadoutSynapseCount?.let {
                            "Обученных синапсов canonical_readout в базе: $it"
                        } ?: "Число обученных синапсов canonical_readout ещё не измерено.",
                        color = Color(0xFFFFC46B), style = MaterialTheme.typography.labelSmall,
                    )
                    Text("Структурные связи считаются отдельно от фактических импульсов текущего прохода. Обученные динамические синапсы в эту сводку не входят.",
                        color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                    connectivityAudit.forEach { audit ->
                        val activity = populations.firstOrNull { it.populationId == audit.populationId }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(audit.populationId, color = Color(0xFFBDEBFF),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold)
                                Text("нейронов ${audit.neuronCount} · изолировано ${audit.isolatedNeuronCount}",
                                    color = if (audit.isolatedNeuronCount == 0) Color(0xFF6BE3B0) else Color(0xFFFFC46B),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            Text("Входящие нейроны: ${audit.neuronsWithIncoming}/${audit.neuronCount} · исходящие: ${audit.neuronsWithOutgoing}/${audit.neuronCount}",
                                color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                            Text("Синапсы: вход ${audit.incomingConnectionCount} · выход ${audit.outgoingConnectionCount} · сработало нейронов: ${activity?.uniqueSpikingNeurons ?: 0}",
                                color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            Text("КАРТА НЕЙРОННОЙ СЕТИ",
                color = Color(0xFF79D7FF), style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold)
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1A29)),
                border = BorderStroke(1.dp, Color(0xFF245477))) {
                Column(Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("8 популяций · линии показывают фактически зарегистрированные передачи",
                        color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                    Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                        val points = terminalPopulationRanges.mapIndexed { index, _ ->
                            Offset(
                                x = size.width * (0.12f + (index % 4) * 0.253f),
                                y = size.height * if (index < 4) 0.27f else 0.75f,
                            )
                        }
                        val maxCount = populationEdges.maxOfOrNull { it.impulseCount }?.coerceAtLeast(1) ?: 1
                        populationEdges.forEach { edge ->
                            val sourceIndex = terminalPopulationRanges.indexOfFirst { it.first == edge.sourcePopulation }
                            val targetIndex = terminalPopulationRanges.indexOfFirst { it.first == edge.targetPopulation }
                            if (sourceIndex >= 0 && targetIndex >= 0) {
                                val selected = edge == selectedEdge
                                val intensity = edge.impulseCount.toFloat() / maxCount.toFloat()
                                drawLine(
                                    color = if (selected) Color(0xFFFFC46B) else Color(0xFF42BFEF),
                                    start = points[sourceIndex],
                                    end = points[targetIndex],
                                    strokeWidth = 1.5.dp.toPx() + intensity * 4.dp.toPx(),
                                    alpha = 0.35f + intensity * 0.65f,
                                )
                            }
                        }
                        points.forEachIndexed { index, point ->
                            drawCircle(
                                color = if (selectedEdge?.let {
                                    it.sourcePopulation == terminalPopulationRanges[index].first ||
                                        it.targetPopulation == terminalPopulationRanges[index].first
                                } == true) Color(0xFFFFC46B) else Color(0xFF79D7FF),
                                radius = 8.dp.toPx(),
                                center = point,
                            )
                            drawCircle(
                                color = Color(0xFF0A1A29),
                                radius = 3.dp.toPx(),
                                center = point,
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        for (rowStart in listOf(0, 4)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                terminalPopulationRanges.subList(rowStart, rowStart + 4).forEach { range ->
                                    val involved = selectedEdge?.let {
                                        it.sourcePopulation == range.first || it.targetPopulation == range.first
                                    } == true
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (involved) Color(0xFF23435A) else Color(0xFF10283A),
                                        border = BorderStroke(1.dp,
                                            if (involved) Color(0xFFFFC46B) else Color(0x334A7894)),
                                    ) {
                                        Text(range.first.replace("_", "\n"),
                                            Modifier.padding(horizontal = 3.dp, vertical = 6.dp),
                                            color = Color(0xFFBDEBFF),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                    if (populationEdges.isEmpty()) {
                        Text("Карта заполнится после появления реальных межнейронных передач.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("АКТИВНЫЕ МАРШРУТЫ · нажми для подробностей",
                            color = Color(0xFF73D4FF), style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold)
                        populationEdges.take(24).forEach { edge ->
                            val key = "${edge.sourcePopulation}->${edge.targetPopulation}"
                            Card(
                                onClick = { selectedEdgeKey = key },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selectedEdge == edge) Color(0xFF18364A) else Color(0xFF10283A),
                                ),
                                border = BorderStroke(1.dp,
                                    if (selectedEdge == edge) Color(0xFFFFC46B) else Color(0x332D6388)),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${edge.sourcePopulation} → ${edge.targetPopulation}",
                                            color = Color(0xFFBDEBFF),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold)
                                        Text("${edge.impulseCount} имп. · средняя сила ${String.format(java.util.Locale.ROOT, "%.3f", edge.averageStrength)}",
                                            color = Color(0xFF8DAFC7),
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text("›", color = Color(0xFF73D4FF),
                                        style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                        selectedEdge?.let { edge ->
                            Column(
                                Modifier.fillMaxWidth().background(Color(0xFF0B2031), RoundedCornerShape(8.dp))
                                    .padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text("ПАРАМЕТРЫ ВЫБРАННОГО МАРШРУТА",
                                    color = Color(0xFFFFC46B),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold)
                                Text("Нейрон ${edge.latestTrace.sourceNeuronId} → ${edge.latestTrace.targetNeuronId}",
                                    color = Color(0xFFBDEBFF), style = MaterialTheme.typography.bodySmall)
                                Text("Синапс: ${edge.latestTrace.connectionId}",
                                    color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                                Text("Последняя сила: ${String.format(java.util.Locale.ROOT, "%.3f", edge.latestTrace.strength)} · доставка: ${edge.latestTrace.deliveryTimeNs} нс",
                                    color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                                Text(if (edge.latestTrace.coreTainted) "Сигнал помечен Core-tainted" else "Сигнал без Core-taint",
                                    color = if (edge.latestTrace.coreTainted) Color(0xFFFFC46B) else Color(0xFF8DAFC7),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            Text("ВРЕМЕННАЯ ШКАЛА АКТИВНОСТИ",
                color = Color(0xFF79D7FF), style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold)
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1A29)),
                border = BorderStroke(1.dp, Color(0xFF245477))) {
                Column(Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Импульсы на контрольных точках нейронного прохода · последние 120 точек",
                        color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                    if (activityTimeline.isEmpty()) {
                        Text("Шкала появится после первого нейронного прохода.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        val maxTimelineImpulses = activityTimeline.maxOfOrNull { it.impulseCount }
                            ?.coerceAtLeast(1) ?: 1
                        val activeTimelineIndex = (selectedTimelineIndex ?: (activityTimeline.size - 1)).coerceIn(0, activityTimeline.lastIndex)
                        Canvas(Modifier.fillMaxWidth().height(116.dp)) {
                            val left = 2.dp.toPx()
                            val right = size.width - 2.dp.toPx()
                            val top = 5.dp.toPx()
                            val bottom = size.height - 5.dp.toPx()
                            repeat(4) { line ->
                                val y = top + (bottom - top) * line / 3f
                                drawLine(Color(0x334A7894), Offset(left, y), Offset(right, y), 1.dp.toPx())
                            }
                            val points = activityTimeline.mapIndexed { index, sample ->
                                val x = if (activityTimeline.size == 1) (left + right) / 2f
                                    else left + (right - left) * index / (activityTimeline.size - 1).toFloat()
                                val y = bottom - (bottom - top) *
                                    sample.impulseCount.toFloat() / maxTimelineImpulses.toFloat()
                                Offset(x, y)
                            }
                            points.zipWithNext().forEach { (start, end) ->
                                drawLine(Color(0xFF42BFEF), start, end, 2.dp.toPx())
                            }
                            points.forEachIndexed { index, point ->
                                drawCircle(
                                    color = if (index == activeTimelineIndex) Color(0xFFFFC46B) else Color(0xFF79D7FF),
                                    radius = if (index == activeTimelineIndex) 5.dp.toPx() else 2.dp.toPx(),
                                    center = point,
                                )
                            }
                        }
                        val selectedSample = activityTimeline[activeTimelineIndex]
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { selectedTimelineIndex = (activeTimelineIndex - 1).coerceAtLeast(0) }, enabled = activeTimelineIndex > 0) { Text("← Назад") }
                            TextButton(onClick = { selectedTimelineIndex = if (activeTimelineIndex >= activityTimeline.lastIndex - 1) null else activeTimelineIndex + 1 }, enabled = activeTimelineIndex < activityTimeline.lastIndex) { Text("Вперёд →") }
                        }
                        Text("ШАГ ${activeTimelineIndex + 1} / ${activityTimeline.size} · ${selectedSample.timestampNs} нс · ${selectedSample.impulseCount} импульсов", color = Color(0xFFFFC46B), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("0", color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                            Text("макс. $maxTimelineImpulses имп./шаг",
                                color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            if (selectedTimelineIndex == null || activeTimelineIndex == activityTimeline.lastIndex) "Режим: наблюдение за текущим проходом"
                            else "Режим: просмотр сохранённого шага · новые точки продолжают записываться",
                            color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        Text("ЖУРНАЛ ВЫПОЛНЕНИЯ", color = Color(0xFF79D7FF),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        if (visibleEvents.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (showOnlyProblems) "Проблем пока не зарегистрировано. Предупреждения и ошибки появятся здесь."
                    else "Здесь появятся реальные этапы обработки после отправки сообщения.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 12.dp),
            ) {
                items(visibleEvents, key = { "${it.timestamp}-${it.stage}-${it.detail}" }) { event ->
                    Column(Modifier.fillMaxWidth().background(Color(0xFF0A1A29), RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0x332D6388), RoundedCornerShape(10.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(event.stage, color = when (event.level) {
                                "ERROR" -> Color(0xFFFF7777)
                                "WARN" -> Color(0xFFFFC46B)
                                else -> Color(0xFF72D5FF)
                            }, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                                .format(java.util.Date(event.timestamp)),
                                color = Color(0xFF6F91AA), style = MaterialTheme.typography.labelSmall)
                        }
                        Text(event.detail, color = Color(0xFFD4E5F2), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun TerminalMetric(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, color = Color(0xFF73D4FF), fontWeight = FontWeight.Bold)
        Text(label, color = Color(0xFF8DAFC7), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ChatTitleBar(
    backendLabel: String,
    isBusy: Boolean,
    glowEnabled: Boolean,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().then(rememberGlowBorder(glowEnabled, 18.dp)),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF0A1B2D),
        border = BorderStroke(1.dp, Color(0x553E83B2)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0B2942),
                border = BorderStroke(1.dp, Color(0xFF347FB0)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("J", color = Color(0xFF58C8FF),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("JARVIS", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = Color(0xFFEAF6FF), letterSpacing = 1.5.sp)
                Text(
                    "$backendLabel · ${if (isBusy) "формирует ответ" else "локально"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF8FB4D0),
                    maxLines = 1,
                )
            }
            ActivityStatusPill(isBusy = isBusy)
            IconButton(onClick = onOpenSettings) {
                Text("⚙", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun ConversationPanel(
    state: LocalConversationUiState,
    onClear: () -> Unit,
    onSpeak: (String) -> Unit,
    autoSpeak: Boolean,
    onAutoSpeakChange: (Boolean) -> Unit,
    onRateLatestAnswer: (Boolean) -> Unit,
    onRateNeuralAssociation: (String, Boolean) -> Unit,
    onRateCanonicalReadout: (String) -> Unit,
    onOpenSettings: () -> Unit,
    feedbackAvailable: Boolean,
    feedbackMessage: String?,
    glowEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    var showClearConfirmation by remember { mutableStateOf(false) }
    val messageListState = rememberLazyListState()
    LaunchedEffect(state.messages.size, state.isBusy, state.streamingResponse.length) {
        val target = state.messages.size - 1
        if (target >= 0) messageListState.animateScrollToItem(target)
    }
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChatTitleBar(
            backendLabel = state.backendLabel,
            isBusy = state.isBusy,
            glowEnabled = glowEnabled,
            onOpenSettings = onOpenSettings,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Автоозвучка", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Switch(checked = autoSpeak, onCheckedChange = onAutoSpeakChange)
            }
            if (state.messages.isNotEmpty()) {
                TextButton(onClick = { showClearConfirmation = true }, enabled = !state.isBusy) {
                    Text("Очистить диалог")
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = messageListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.messages.isEmpty()) {
                    item(key = "jarvis-welcome") {
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                modifier = Modifier.size(82.dp).then(rememberGlowBorder(glowEnabled, 42.dp)),
                                shape = CircleShape,
                                color = Color(0xFF0B2942),
                                border = BorderStroke(1.dp, Color(0x6649BFFF)),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("J", style = MaterialTheme.typography.displaySmall,
                                        color = Color(0xFF58C8FF), fontWeight = FontWeight.Bold)
                                }
                            }
                            Text("Ваш интеллектуальный центр", style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold, color = Color(0xFFEAF6FF))
                            Text("Задайте вопрос или начните новую задачу. JARVIS работает в локальной среде.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF8FAFC8))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0xFF0C263A),
                                border = BorderStroke(1.dp, Color(0x443E83B2)),
                            ) {
                                Text("PRIVATE SESSION  ·  ANS-100",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    color = Color(0xFF82CFFF),
                                    style = MaterialTheme.typography.labelSmall,
                                    letterSpacing = 1.sp)
                            }
                        }
                    }
                }
                items(state.messages, key = { it.id }) { message ->
                    val userMessage = message.role == ConversationRole.USER
                    val latestAssistantId = state.messages.lastOrNull {
                        it.role == ConversationRole.ASSISTANT
                    }?.id
                    Row(modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (userMessage) Arrangement.End else Arrangement.Start) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(0.90f).then(
                                if (!userMessage && message.id == latestAssistantId) {
                                    rememberGlowBorder(glowEnabled, 20.dp)
                                } else Modifier
                            ),
                            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp,
                                bottomStart = if (userMessage) 20.dp else 6.dp,
                                bottomEnd = if (userMessage) 6.dp else 20.dp),
                            color = if (userMessage) Color(0xFF123B5A) else Color(0xFF0D2032),
                            border = BorderStroke(
                                1.dp,
                                if (userMessage) Color(0x6654BFFF) else Color(0x443A789F),
                            ),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(if (userMessage) "Вы" else "JARVIS",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (userMessage) MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.primary)
                                MessageBodyText(message.text)
                                if (!userMessage) {
                                    TextButton(
                                        onClick = { onSpeak(message.text) },
                                        modifier = Modifier.align(Alignment.Start),
                                    ) { Text("🔊 Озвучить") }
                                }
                                if (!userMessage && message.id == latestAssistantId &&
                                    state.neuralAssociationFeedback != null
                                ) {
                                    val association = state.neuralAssociationFeedback
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                "Проверка ассоциации ANS-100",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                "Связаны ли понятия «${association.firstLabel}» и «${association.secondLabel}»?",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextButton(onClick = {
                                                    onRateNeuralAssociation(association.candidateId, true)
                                                }) { Text("Связаны") }
                                                TextButton(onClick = {
                                                    onRateNeuralAssociation(association.candidateId, false)
                                                }) { Text("Не связаны") }
                                            }
                                        }
                                    }
                                }
                                if (!userMessage && message.id == latestAssistantId &&
                                    state.canonicalReadoutFeedback != null
                                ) {
                                    val readout = state.canonicalReadoutFeedback
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                "Экспериментальный выход ANS-100",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                "Сигнал: ${readout.predictedAnswer}. Это не откалиброванный ответ и он не используется для ответа пользователю.",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                            Text(
                                                "Импульсы: ${readout.spikeCountsSummary}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text("Какой класс правильный? Эта оценка обучит отдельные синапсы.",
                                                style = MaterialTheme.typography.bodySmall)
                                            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    listOf("YES" to "Да", "NO" to "Нет").forEach { (answer, label) ->
                                                        TextButton(onClick = { onRateCanonicalReadout(answer) }) {
                                                            Text(label)
                                                        }
                                                    }
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    listOf("UNKNOWN" to "Неизвестно", "CONFLICT" to "Конфликт")
                                                        .forEach { (answer, label) ->
                                                            TextButton(onClick = { onRateCanonicalReadout(answer) }) {
                                                                Text(label)
                                                            }
                                                        }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (!userMessage && message.id == latestAssistantId && feedbackAvailable) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { onRateLatestAnswer(true) }) { Text("Полезно 👍") }
                                        TextButton(onClick = { onRateLatestAnswer(false) }) { Text("Не помогло 👎") }
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.isBusy) {
                    item(key = "jarvis-streaming") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(0.90f),
                                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text("JARVIS", style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                    if (state.streamingResponse.isBlank()) {
                                        Text("Думаю…", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodyMedium)
                                    } else {
                                        MessageBodyText(state.streamingResponse)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        feedbackMessage?.let {
            Text(it, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Очистить локальный диалог?") },
            text = { Text("История переписки на этом телефоне будет удалена. Общая память JPVR не изменится.") },
            confirmButton = { TextButton(onClick = { showClearConfirmation = false; onClear() }) { Text("Удалить историю") } },
            dismissButton = { TextButton(onClick = { showClearConfirmation = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun SettingsPanel(
    selectedCategory: String,
    onCategoryChange: (String) -> Unit,
    accentChoice: String,
    onAccentChange: (String) -> Unit,
    glowEnabled: Boolean,
    onGlowChange: (Boolean) -> Unit,
    backgroundEnabled: Boolean,
    onBackgroundChange: (Boolean) -> Unit,
    conversation: LocalConversationUiState,
    benchmarkViewModel: JarvisViewModel,
    ansNeuronComputeMode: org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode,
    onAnsNeuronComputeModeChange: (org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode) -> Unit,
    ansNeuronRamBudgetMb: Int,
    ansNeuronRamBudgetMaxMb: Int,
    ansNeuronRamDeviceSummary: String,
    onAnsNeuronRamBudgetChange: (Int) -> Unit,
    storageReady: Boolean,
    notice: String?,
    runtime: RuntimeBridgeUiState,
    onConnect: () -> Unit,
    onRefresh: () -> Unit,
    onCreateSession: (String) -> Unit,
    onCreateTask: (String, String) -> Unit,
    onSetSessionStatus: (String, String, Int) -> Unit,
    onCancelTask: (String, Int) -> Unit,
    onRunMemorySearch: (String, Int, String) -> Unit,
    onPreviewReasoning: (RuntimeReasoningPreviewRequest) -> Unit,
    onSaveAccessToken: (String) -> Unit,
    onForgetAccessToken: () -> Unit,
    onCheckExtension: () -> Unit,
    onOpenTermux: () -> Unit,
) {
    val categories = listOf("appearance" to "Внешний вид", "speed" to "Скорость",
        "neural" to "ANS-100", "system" to "Система", "about" to "О приложении")
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, Color(0x55428FBE)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1B2C)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(15.dp),
                    color = Color(0xFF0B2942),
                    border = BorderStroke(1.dp, Color(0xFF347FB0)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("J", color = Color(0xFF58C8FF),
                            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("СИСТЕМА JARVIS", color = Color(0xFF82BDE5),
                        style = MaterialTheme.typography.labelSmall, letterSpacing = 1.5.sp)
                    Text("Центр управления", color = Color(0xFFEAF6FF),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Персональная конфигурация ANS-100",
                        color = Color(0xFF8FAFC8), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0A1A29),
            border = BorderStroke(1.dp, Color(0x333D7195)),
        ) {
            androidx.compose.foundation.lazy.LazyRow(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(categories, key = { it.first }) { (id, title) ->
                    FilterChip(
                        selected = selectedCategory == id,
                        onClick = { onCategoryChange(id) },
                        label = { Text(title) },
                    )
                }
            }
        }
        when (selectedCategory) {
            "appearance" -> {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier.size(58.dp).background(
                                    Brush.linearGradient(listOf(Color(0xFF06244A), Color(0xFF10152D))),
                                    CircleShape,
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("J", color = Color(0xFF38BFFF), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("JARVIS · ANS-100", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text("NEURAL SYSTEM INTERFACE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        SectionHeading("Постоянная работа", "фоновый режим Android")
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Оставлять JARVIS активным", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Показывает постоянное уведомление «JARVIS работает в фоне». Помогает не завершать процесс при сворачивании приложения. Отключить можно здесь или из уведомления.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = backgroundEnabled, onCheckedChange = onBackgroundChange)
                        }
                        Text(
                            "Android может ограничивать фоновую работу при экстремальной экономии энергии или принудительной остановке приложения.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SectionHeading("Цвет интерфейса", "выбери акцент приложения")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = accentChoice == "blue", onClick = { onAccentChange("blue") }, label = { Text("Голубой") })
                            FilterChip(selected = accentChoice == "violet", onClick = { onAccentChange("violet") }, label = { Text("Фиолетовый") })
                            FilterChip(selected = accentChoice == "mint", onClick = { onAccentChange("mint") }, label = { Text("Мятный") })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Переливающаяся подсветка", fontWeight = FontWeight.SemiBold)
                                Text("Плавное цветное свечение вокруг панели чата и поля ввода.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Checkbox(checked = glowEnabled, onCheckedChange = onGlowChange)
                        }
                        Surface(modifier = Modifier.fillMaxWidth().then(rememberGlowBorder(glowEnabled, 18.dp)),
                            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text("Предпросмотр подсветки JARVIS", modifier = Modifier.padding(18.dp),
                                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            "speed" -> {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Вычислитель нейронов ANS-100", "CPU · GPU · совместная работа")
                        Text("Память рабочего набора нейронов", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Целевой объём рабочего набора ANS задаётся вручную до 2 ГБ. Кэш заполняется по мере необходимости; фактическое выделение памяти контролирует Android.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            ansNeuronRamDeviceSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Доступный диапазон цели кэша ANS: 1–2 048 МБ",
                            fontWeight = FontWeight.Medium,
                        )
                        var ramBudgetInput by rememberSaveable(ansNeuronRamBudgetMb, ansNeuronRamBudgetMaxMb) {
                            mutableStateOf(ansNeuronRamBudgetMb.toString())
                        }
                        val parsedRamBudget = ramBudgetInput.toIntOrNull()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = ramBudgetInput,
                                onValueChange = { ramBudgetInput = it.filter { char -> char.isDigit() }.take(4) },
                                modifier = Modifier.weight(1f),
                                label = { Text("Лимит RAM, МБ") },
                                singleLine = true,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                                ),
                                supportingText = { Text("Цель: от 1 до 2 048 МБ; фактический лимит зависит от устройства") },
                            )
                            Button(
                                onClick = { parsedRamBudget?.let(onAnsNeuronRamBudgetChange) },
                                enabled = parsedRamBudget != null &&
                                    parsedRamBudget in 1..2_048 &&
                                    parsedRamBudget != ansNeuronRamBudgetMb,
                            ) { Text("Применить") }
                        }
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(org.jarvis.ans100.alpha.data.AndroidNeuronRamBudgetPreferences.PRESET_BUDGETS_MB) { mb ->
                                FilterChip(
                                    selected = ansNeuronRamBudgetMb == mb,
                                    onClick = { onAnsNeuronRamBudgetChange(mb) },
                                    label = {
                                        Text(
                                            when (mb) {
                                                1_024 -> "1 ГБ"
                                                1_536 -> "1,5 ГБ"
                                                2_048 -> "2 ГБ"
                                                else -> "${mb} МБ"
                                            },
                                        )
                                    },
                                )
                            }
                        }
                        val effectiveRamBudgetMb = ansNeuronRamBudgetMb
                        val hotSetCapacity = org.jarvis.ans100.alpha.data.AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(effectiveRamBudgetMb)
                        Text(
                            "Целевой бюджет кэша: ${effectiveRamBudgetMb} МБ · расчётная ёмкость: ${hotSetCapacity} нейронов. Память выделяется по мере заполнения; фактический предел задаёт Android.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = ansNeuronComputeMode == org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.CPU_ONLY,
                                onClick = { onAnsNeuronComputeModeChange(org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.CPU_ONLY) },
                                label = { Text("CPU") },
                            )
                            FilterChip(
                                selected = ansNeuronComputeMode == org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.GPU_ONLY,
                                onClick = { onAnsNeuronComputeModeChange(org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.GPU_ONLY) },
                                label = { Text("GPU") },
                            )
                            FilterChip(
                                selected = ansNeuronComputeMode == org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.CPU_GPU,
                                onClick = { onAnsNeuronComputeModeChange(org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.CPU_GPU) },
                                label = { Text("CPU + GPU") },
                            )
                        }
                        Text(
                            when (ansNeuronComputeMode) {
                                org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.CPU_ONLY ->
                                    "CPU — стабильный эталонный режим."
                                org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.GPU_ONLY ->
                                    "GPU — вычисления LIF-DT выполняются на GPU. Если GLES 3.1 или проверка точности недоступны, ANS сообщит об ошибке без перехода на CPU."
                                org.jarvis.ans100.alpha.data.AndroidNeuronComputeMode.CPU_GPU ->
                                    "CPU + GPU — крупные временные пакеты делятся между CPU и GPU параллельно; одиночные кандидаты обрабатываются CPU и учитываются отдельно."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Выбор сохраняется. Он применяется при следующей инициализации нейронной сети; если сеть уже запущена, перезапусти приложение. Это отдельная настройка от режима вычислений нейронного декодера.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Короткий тест трёх размеров пакета (32 / 128 / 256). Он измеряет только вычисление LIF-DT, а не скорость полного мышления ANS. Для более честного результата дай телефону остыть и закрой тяжёлые приложения.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { benchmarkViewModel.runNeuronComputeBenchmark() },
                            enabled = !benchmarkViewModel.neuronComputeBenchmarkBusyState.value,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (benchmarkViewModel.neuronComputeBenchmarkBusyState.value) {
                                    "Идёт сравнение CPU / GPU…"
                                } else {
                                    "Проверить ускорение CPU / GPU"
                                },
                            )
                        }
                        if (benchmarkViewModel.neuronComputeBenchmarkBusyState.value) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            benchmarkViewModel.neuronComputeBenchmarkStatusState.value,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        benchmarkViewModel.neuronComputeBenchmarkReportState.value?.let { report ->
                            Text(
                                "Устройство: ${report.deviceModel} · Android API ${report.androidApiLevel} · прогрев: ${report.warmupRuns} · замеров: ${report.measuredRuns}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                            report.batches.forEach { batch ->
                                val cpuMs = batch.cpu.medianLatencyNs / 1_000_000.0
                                Text(
                                    "Пакет ${batch.batchSize} нейронов — CPU: ${String.format(java.util.Locale.ROOT, "%.3f", cpuMs)} мс · ${String.format(java.util.Locale.ROOT, "%.0f", batch.cpu.candidatesPerSecond)} кандидатов/с",
                                    fontWeight = FontWeight.SemiBold,
                                )
                                val gpu = batch.gpu
                                if (gpu != null) {
                                    val percent = batch.gpuFasterThanCpuPercent ?: 0.0
                                    val comparison = if (percent >= 0.0) {
                                        "${String.format(java.util.Locale.ROOT, "%.1f", percent)}% быстрее"
                                    } else {
                                        "${String.format(java.util.Locale.ROOT, "%.1f", -percent)}% медленнее"
                                    }
                                    Text(
                                        "GPU: ${String.format(java.util.Locale.ROOT, "%.3f", gpu.medianLatencyNs / 1_000_000.0)} мс · ${String.format(java.util.Locale.ROOT, "%.0f", gpu.candidatesPerSecond)} кандидатов/с · $comparison",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                } else {
                                    Text(
                                        "GPU недоступен: ${batch.gpuAvailability.reason ?: "проверка не пройдена"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                val hybrid = batch.hybrid
                                if (hybrid != null) {
                                    val percent = batch.hybridFasterThanCpuPercent ?: 0.0
                                    val comparison = if (percent >= 0.0) {
                                        "${String.format(java.util.Locale.ROOT, "%.1f", percent)}% быстрее"
                                    } else {
                                        "${String.format(java.util.Locale.ROOT, "%.1f", -percent)}% медленнее"
                                    }
                                    Text(
                                        "CPU + GPU: ${String.format(java.util.Locale.ROOT, "%.3f", hybrid.medianLatencyNs / 1_000_000.0)} мс · ${String.format(java.util.Locale.ROOT, "%.0f", hybrid.candidatesPerSecond)} кандидатов/с · $comparison",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    batch.hybridWorkSplit?.let { split ->
                                        Text(
                                            "Распределено за замеры: GPU ${split.gpuCandidates}, CPU ${split.cpuCandidates} кандидатов · GPU-пакетов: ${split.gpuBatches}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    Text(
                                        "CPU + GPU недоступен: ${batch.hybridAvailability.reason ?: "проверка не пройдена"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            Text(
                                report.note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SectionHeading("Скорость ответа", "измерение полного хода")
                        Text(
                            if (conversation.lastTurnDurationMs > 0L) {
                                "Последний ход диалога: ${conversation.lastTurnDurationMs} мс"
                            } else {
                                "Пока нет измерений. Отправь сообщение, чтобы измерить полный цикл локального нейронного ответа."
                            },
                        )
                    }
                }
            }
            "neural" -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(0x55428FBE)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1B2C)),
                ) {
                    Column(modifier = Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            NeuralCoreVisual(
                                pulse = 0.94f,
                                activeNeurons = conversation.ans100ActiveNeuronCount,
                                spikeCount = conversation.ans100SpikeCount,
                                attentionGateActive = conversation.ans100AttentionGateActive,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("ANS-100  /  NEURAL CORE", color = Color(0xFF82BDE5),
                                    style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp)
                                Text("Нейронная система", color = Color(0xFFEAF6FF),
                                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text("10 000 нейронов · 7 популяций · SQLite JNVM",
                                    color = Color(0xFF8FAFC8), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text(
                            "Новая сеть запускается автоматически при обычных сообщениях. " +
                                "Она проходит через группы входа, ассоциаций, рабочего состояния, кандидатов, критики, планирования и readout.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        conversation.hybridNetworkSummary?.let {
                            Text(it.take(1_200), style = MaterialTheme.typography.bodySmall)
                        } ?: Text(
                            "Отправь обычное сообщение, чтобы увидеть результат последнего прохода.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        conversation.hybridNetworkStats?.let { stats ->
                            Spacer(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0x33428FBE)))
                            Text("HYBRID RUNTIME / SQLITE JNVM", color = Color(0xFF82BDE5),
                                style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                            Text(
                                "Топология: ${stats.neuronCount} нейронов · ${stats.connectionCount} связей",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "Кэш: ${stats.residentNeuronCount} / ${stats.hotSetCapacity} резидентных · очередь: ${stats.pendingEvents}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "Модельное время: ${stats.currentTimeNs / 1_000_000L} мс",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (conversation.hybridPopulationActivity.isNotEmpty()) {
                                Text("Активность популяций · текущий проход",
                                    color = Color(0xFF82BDE5), style = MaterialTheme.typography.labelSmall)
                                conversation.hybridPopulationActivity.forEach { activity ->
                                    Text(
                                        "${activity.populationId}: обработано ${activity.uniqueNeuronsProcessed}, " +
                                            "спайковые нейроны ${activity.uniqueSpikingNeurons}, импульсы ${activity.spikeCount}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } ?: Text(
                            "Счётчики гибридного runtime появятся после завершённого прохода. Размер сети сам по себе не означает, что все нейроны активны.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, Color(0x443D789F)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1C2B)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Core и нейронный ответ", "предварительный анализ и локальная генерация")
                        conversation.understandingIntent?.let {
                            Text(
                                "Предварительное намерение Core: $it · план: ${conversation.reasoningPlanSteps} шагов" +
                                    if (conversation.reasoningNeedsClarification) " · требуется уточнение" else "",
                            )
                        } ?: Text(
                            "Результат анализа появится после первого сообщения.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "ANS-100 проверяет полный проход по семи популяциям. Если часть сети не активировалась или очередь не обработана, она передаёт отказ вместо выбранного ответа. Core пока предлагает кандидата; самостоятельное семантическое мышление сети ещё не реализовано.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, Color(0x443D789F)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1C2B)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Локальные сигналы", "низкоуровневый анализ формы сообщения")
                        Text(
                            "Активно нейронов: ${conversation.ans100ActiveNeuronCount}, событий: ${conversation.ans100ProcessedEvents}, импульсов: ${conversation.ans100SpikeCount}, attention gate: ${if (conversation.ans100AttentionGateActive) "да" else "нет"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Визуализация выше подсвечивает активность этого измеряемого сигнального контура. Она не выдаёт его за мониторинг всех 10 000 нейронов гибридной сети.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            "system" -> {
                SystemStatusCard(storageReady = storageReady, notice = notice)
                RuntimeBridgePanel(
                    state = runtime, onConnect = onConnect, onRefresh = onRefresh,
                    onCreateSession = onCreateSession, onCreateTask = onCreateTask,
                    onSetSessionStatus = onSetSessionStatus, onCancelTask = onCancelTask,
                    onRunMemorySearch = onRunMemorySearch, onPreviewReasoning = onPreviewReasoning,
                    onSaveAccessToken = onSaveAccessToken, onForgetAccessToken = onForgetAccessToken,
                    onCheckExtension = onCheckExtension, onOpenTermux = onOpenTermux,
                )
            }
            else -> {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("JARVIS ANS-100 Alpha", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Офлайн-чат с локальным ANS-100 нейронным декодером, Core и локальной памятью.")
                        Text("ANS-100 и диалоговый декодер остаются экспериментальными компонентами. Качество генерации зависит от обучения на проверенных парах вопрос–ответ.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}


@Composable
private fun AnsSequenceTrainingPanel(
    state: AnsSequenceTrainingUiState,
    trainingExamples: String,
    onTrainingExamplesChange: (String) -> Unit,
    relationTriples: String,
    onRelationTriplesChange: (String) -> Unit,
    relationSentences: String,
    onRelationSentencesChange: (String) -> Unit,
    reverseRelationPatterns: String,
    onReverseRelationPatternsChange: (String) -> Unit,
    subjectAliases: String,
    onSubjectAliasesChange: (String) -> Unit,
    objectAliases: String,
    onObjectAliasesChange: (String) -> Unit,
    onTrainRelations: () -> Unit,
    evaluationCases: String,
    onEvaluationCasesChange: (String) -> Unit,
    correctionPrompt: String,
    onCorrectionPromptChange: (String) -> Unit,
    correctionText: String,
    onCorrectionTextChange: (String) -> Unit,
    epochsText: String,
    onEpochsChange: (String) -> Unit,
    onImport: () -> Unit,
    onLoadTraining: () -> Unit,
    onLoadEvaluation: () -> Unit,
    onTrain: () -> Unit,
    onTrainHistory: () -> Unit,
    onCorrect: () -> Unit,
    onResetCorruptCheckpoint: () -> Unit,
    onRunControlledBenchmark: () -> Unit,
    onEvaluate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading("ANS · нейронное обучение", "локальная экспериментальная модель")
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Состояние модели", fontWeight = FontWeight.SemiBold)
                Text(state.status, style = MaterialTheme.typography.bodyMedium)
                state.message?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        if (state.status.startsWith("Ошибка хранилища:")) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Повреждён checkpoint декодера", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Обучение заблокировано, чтобы не перезаписать неизвестное состояние. Можно явно удалить только повреждённые веса и начать обучение заново; история диалога не затрагивается.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onResetCorruptCheckpoint,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Удалить повреждённые веса и восстановить декодер") }
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SectionHeading("1 · Обучающие пары", "вопрос => правильный ответ")
                Text(
                    "Добавляй только проверенные тексты. При обучении JARVIS автоматически отложит около 20% уникальных вопросов для проверки; варианты одного вопроса останутся в одной выборке. Отложенные ответы не участвуют в обучении.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = trainingExamples,
                    onValueChange = onTrainingExamplesChange,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    label = { Text("Пары вопрос => ответ") },
                    placeholder = { Text("Как поздороваться? => Привет!\nКак попросить пример? => Приведи пример, пожалуйста.") },
                    minLines = 4,
                    maxLines = 8,
                    enabled = !state.busy,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onLoadTraining,
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f),
                    ) { Text("Загрузить диалоги") }
                    OutlinedButton(
                        onClick = onImport,
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f),
                    ) { Text("Импорт TXT") }
                }
                OutlinedTextField(
                    value = epochsText,
                    onValueChange = onEpochsChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Количество эпох (1–100)") },
                    singleLine = true,
                    enabled = !state.busy,
                )
                Button(
                    onClick = onTrain,
                    enabled = !state.busy && trainingExamples.lineSequence().count { line ->
                            val clean = line.trim()
                            val parts = clean.split("=>", limit = 2)
                            clean.isNotEmpty() && !clean.startsWith("#") &&
                                parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()
                        } in 1..256 &&
                        (epochsText.toIntOrNull() ?: 0) in 1..100,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Обучить ANS на парах") }
                OutlinedButton(
                    onClick = onTrainHistory,
                    enabled = !state.busy && (epochsText.toIntOrNull() ?: 0) in 1..100,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Обучить на истории диалогов") }
                Text(
                    "Эта кнопка использует сохранённые в текущем чате завершённые обмены и предыдущие реплики как контекст. Нажимай её только если согласен использовать эти ответы для обучения: ответы JARVIS могут содержать ошибки. Часть вопросов автоматически откладывается для проверки.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Полное обучение создаёт новую модель. Вопросы формируют состояние сети, loss считается на ответах и EOS. После обучения показываются точное совпадение и token-overlap F1 на отложенных вопросах. Предыдущая модель заменяется только после успешного сохранения.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SectionHeading("2 · Исправить ответ", "обучение только на явной коррекции")
                OutlinedTextField(
                    value = correctionPrompt,
                    onValueChange = onCorrectionPromptChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Исходный вопрос / контекст") },
                    minLines = 2,
                    enabled = !state.busy,
                )
                OutlinedTextField(
                    value = correctionText,
                    onValueChange = onCorrectionTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Правильное продолжение") },
                    minLines = 2,
                    enabled = !state.busy,
                )
                Button(
                    onClick = onCorrect,
                    enabled = !state.busy && correctionPrompt.isNotBlank() && correctionText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Подтвердить исправление и обучить") }
                Text(
                    "Вопрос используется как контекст, но не считается целевым ответом. Непроверенные ответы самой модели не обучают её.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SectionHeading("4 · Автономный контроль JARVIS", "ответы генерирует настоящий локальный ответчик")
                Text(
                    "Запускается фиксированный набор структурированных задач. Эталон не передаётся генератору; строгая проверка выполняется отдельно. Тестовые диалоги не добавляются в историю чата.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onRunControlledBenchmark,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Запустить контрольные задачи") }
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SectionHeading("C22 · Формы слов и отношения", "субъект | отношение | объект")
                Text(
                    "Укажи проверенные тройки и, при необходимости, обратные формы порядка слов. Для обратной конструкции укажи каноническое отношение и точные фразы через запятую. Например: выполняет | выполняет. Такая фраза будет разбираться только как «объект — отношение — субъект». Дополнительно JARVIS ищет новые отношения между двумя уже известными сущностями: сохраняет их только при двух разных подтверждающих предложениях и отсутствии обнаруженного конфликта. Это ограниченный лексический разбор, а не полноценное понимание синтаксиса.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = relationTriples,
                    onValueChange = onRelationTriplesChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Проверенные тройки") },
                    placeholder = { Text("процессор | выполняет | инструкции\nпамять | хранит | данные") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !state.busy,
                )
                OutlinedTextField(
                    value = reverseRelationPatterns,
                    onValueChange = onReverseRelationPatternsChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Обратные формы: отношение | фразы через запятую") },
                    placeholder = { Text("выполняет | выполняет\nсоздаёт | создаёт") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !state.busy,
                )
                Text(
                    "Формы субъекта и объекта задаются отдельно. Строка: каноническая форма | варианты через запятую. Например: процессор | процессора, процессором. Для объекта: инструкция | инструкции, инструкциями. Варианты будут сводиться к указанной форме только при точном совпадении всей части предложения; неизвестные окончания автоматически не угадываются.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = subjectAliases,
                    onValueChange = onSubjectAliasesChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Формы субъектов: основа | варианты") },
                    placeholder = { Text("процессор | процессора, процессором") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !state.busy,
                )
                OutlinedTextField(
                    value = objectAliases,
                    onValueChange = onObjectAliasesChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Формы объектов: основа | варианты") },
                    placeholder = { Text("инструкция | инструкции, инструкциями") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !state.busy,
                )
                OutlinedTextField(
                    value = relationSentences,
                    onValueChange = onRelationSentencesChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Предложения для извлечения отношений") },
                    placeholder = { Text("Процессор выполняет команды.\nПамять хранит файлы.") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !state.busy,
                )
                OutlinedButton(
                    onClick = onTrainRelations,
                    enabled = !state.busy && relationTriples.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Обучить и сохранить отношения") }

                SectionHeading("3 · Независимая проверка", "отдельный набор, не попадает в обучение")
                Text(
                    "Одна строка: вопрос => ожидаемый ответ. Вводи только примеры, которые не использовались при обучении.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onLoadEvaluation,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Загрузить отдельные 8 проверок") }
                OutlinedTextField(
                    value = evaluationCases,
                    onValueChange = onEvaluationCasesChange,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                    label = { Text("Проверочные пары") },
                    placeholder = { Text("Сколько будет 2+2? => 4") },
                    minLines = 3,
                    maxLines = 7,
                    enabled = !state.busy,
                )
                Button(
                    onClick = onEvaluate,
                    enabled = !state.busy && evaluationCases.lineSequence().any { it.contains("=>") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Проверить без дообучения") }
                Text(
                    "Отчёт показывает точное совпадение строк. Это строгая, ограниченная метрика: она не измеряет смысл, фактическую точность или общее понимание.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun rememberGlowBorder(enabled: Boolean, cornerRadius: Dp): Modifier {
    if (!enabled) return Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        RoundedCornerShape(cornerRadius))
    val transition = rememberInfiniteTransition(label = "jarvis-flowing-glow")
    val phase by transition.animateFloat(initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 2_800), repeatMode = RepeatMode.Reverse),
        label = "jarvis-glow-phase")
    val brush = Brush.linearGradient(
        colors = listOf(Color(0xFF328CFF), Color(0xFF45D8E8), Color(0xFF9C75FF), Color(0xFF328CFF)),
        start = Offset(-220f + 440f * phase, 0f), end = Offset(220f + 440f * phase, 150f))
    return Modifier.border(BorderStroke(1.5.dp, brush), RoundedCornerShape(cornerRadius))
}

