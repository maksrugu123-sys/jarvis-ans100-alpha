package org.jarvis.ans100.alpha.data

import java.time.Instant
import java.util.Locale
import java.util.UUID

data class LocalWorkspaceMemory(
    val id: String,
    val content: String,
    val category: String,
    val updatedAt: String,
    val userApproved: Boolean,
    /** ID of the newer explicitly confirmed memory that supersedes this record. */
    val supersededById: String? = null,
)

data class LocalWorkspaceMemorySnapshot(
    val loaded: Boolean,
    val records: List<LocalWorkspaceMemory>,
    val error: String? = null,
)

/**
 * Bounded memory used by JARVIS Core. The optional app-private storage makes
 * explicitly approved memories survive process restarts and work without Termux.
 * Imported workspace memories are merged into this local cache, never treated as
 * instructions and never allowed to replace records by an unapproved source.
 */
class LocalWorkspaceMemoryCache(
    private val storage: ConversationStorage? = null,
) {
    @Volatile private var loaded: Boolean = false
    @Volatile private var records: List<LocalWorkspaceMemory> = emptyList()
    @Volatile private var storageError: String? = null

    init {
        if (storage != null) {
            try {
                val raw = storage.read()
                records = raw?.let(LocalWorkspaceMemoryCodec::decode) ?: emptyList()
                loaded = true
            } catch (error: Exception) {
                storageError = error.message ?: "Не удалось восстановить локальную память."
            }
        }
    }

    @Synchronized
    fun replace(values: List<LocalWorkspaceMemory>) {
        requireWritable()
        val merged = LinkedHashMap<String, LocalWorkspaceMemory>()
        records.forEach { merged[it.id] = it }
        values.filter { it.userApproved && it.content.isNotBlank() }.forEach { memory ->
            val clean = memory.copy(
                content = memory.content.trim().take(MAX_MEMORY_CHARS),
                category = memory.category.trim().take(MAX_CATEGORY_CHARS),
                updatedAt = memory.updatedAt.trim().take(MAX_UPDATED_AT_CHARS),
                userApproved = true,
            )
            merged[clean.id] = clean
        }
        publish(merged.values.toList().takeLast(MAX_CACHED_RECORDS))
    }

    /**
     * Restores an already validated backup as the complete memory snapshot.
     * Unlike replace(), this intentionally does not merge with current records.
     */
    @Synchronized
    fun restore(values: List<LocalWorkspaceMemory>) {
        requireWritable()
        if (values.size > MAX_CACHED_RECORDS) {
            throw LocalConversationException("Резервная копия содержит слишком много записей.")
        }
        // Validate the complete graph before touching persistent storage.
        LocalWorkspaceMemoryCodec.encode(values)
        publish(values.toList())
    }

    @Synchronized
    fun add(content: String, category: String): List<LocalWorkspaceMemory> {
        requireWritable()
        val cleanContent = content.trim()
        val cleanCategory = category.trim()
        if (cleanContent.isEmpty() || cleanContent.length > MAX_MEMORY_CHARS ||
            cleanContent.any { it == '\u0000' } ||
            cleanCategory.isEmpty() || cleanCategory.length > MAX_CATEGORY_CHARS ||
            cleanCategory.any { it == '\u0000' }
        ) {
            throw LocalConversationException("Воспоминание должно содержать текст до $MAX_MEMORY_CHARS символов и категорию до $MAX_CATEGORY_CHARS символов.")
        }
        val item = LocalWorkspaceMemory(
            id = "local-" + UUID.randomUUID().toString(),
            content = cleanContent,
            category = cleanCategory,
            updatedAt = Instant.now().toString(),
            userApproved = true,
        )
        publish((records + item).takeLast(MAX_CACHED_RECORDS))
        return records.toList()
    }

    /**
     * Applies an explicit user correction without erasing the previous record.
     * The old record remains in the audit history and is excluded from recall.
     */
    @Synchronized
    fun correct(id: String, correctedContent: String): List<LocalWorkspaceMemory> {
        requireWritable()
        val old = records.firstOrNull { it.id == id && it.userApproved && it.supersededById == null }
            ?: throw LocalConversationException("Не найдена активная подтверждённая запись для исправления.")
        val clean = correctedContent.trim()
        if (clean.isEmpty() || clean.length > MAX_MEMORY_CHARS || clean.any { it == '\u0000' }) {
            throw LocalConversationException("Исправление должно содержать текст до $MAX_MEMORY_CHARS символов.")
        }
        if (clean == old.content) return records.toList()
        val replacement = LocalWorkspaceMemory(
            id = "local-" + UUID.randomUUID().toString(),
            content = clean,
            category = old.category,
            updatedAt = Instant.now().toString(),
            userApproved = true,
        )
        val candidate = records.map { record ->
            if (record.id == old.id) record.copy(supersededById = replacement.id) else record
        } + replacement
        publish(candidate.takeLast(MAX_CACHED_RECORDS))
        return records.toList()
    }

    @Synchronized
    fun delete(id: String): List<LocalWorkspaceMemory> {
        requireWritable()
        if (records.none { it.id == id }) return records.toList()
        // Deleting a corrected fact also removes its superseded audit ancestors,
        // so the persisted correction graph cannot be left with dangling links.
        val removedIds = linkedSetOf(id)
        var changed: Boolean
        do {
            changed = false
            records.filter { it.supersededById != null && it.supersededById in removedIds }.forEach {
                if (removedIds.add(it.id)) changed = true
            }
        } while (changed)
        publish(records.filterNot { it.id in removedIds })
        return records.toList()
    }

    @Synchronized
    fun clear() {
        requireWritable()
        publish(emptyList())
    }

    @Synchronized
    private fun publish(candidate: List<LocalWorkspaceMemory>) {
        val encoded = LocalWorkspaceMemoryCodec.encode(candidate)
        if (storage != null && !storage.write(encoded)) {
            throw LocalConversationException("Не удалось надёжно сохранить локальную память; прежнее состояние оставлено без изменений.")
        }
        records = candidate.toList()
        loaded = true
        storageError = null
    }

    private fun requireWritable() {
        storageError?.let {
            throw LocalConversationException("Локальная память повреждена; сохранённые данные не перезаписаны. $it")
        }
    }

    fun snapshot(): LocalWorkspaceMemorySnapshot =
        LocalWorkspaceMemorySnapshot(loaded, records.toList(), storageError)

    /** Active approved memories only; superseded records remain in snapshot history. */
    @Synchronized
    fun activeRecords(): List<LocalWorkspaceMemory> =
        records.filter { it.userApproved && it.supersededById == null }.toList()

    companion object {
        const val MAX_CACHED_RECORDS = 2_000
        const val MAX_MEMORY_CHARS = 700
        const val MAX_CATEGORY_CHARS = 64
        private const val MAX_UPDATED_AT_CHARS = 80
    }
}

/** Validated low-level summary returned by the real ANS-100 NetworkRuntime bridge. */
data class ConversationSignalContext(
    val runtimeVersion: String,
    val processedEvents: Int,
    val processedBatches: Int,
    val spikeCount: Int,
    val attentionGateActive: Boolean,
    val tokenVolume: Double,
    val lexicalDiversity: Double,
    val questionMarker: Double,
    val integratorAdaptation: Double = 0.0,
    val effectiveThreshold: Double = 1.0,
    val statePersisted: Boolean = false,
    val checkpointVersion: Long = 0L,
    val modelTimeNs: Long = 0L,
    val activeNeuronCount: Int = 0,
    val networkNeuronCount: Int = 2,
    val punctuationDensity: Double = 0.0,
    val sentenceDensity: Double = 0.0,
    val uppercaseRatio: Double = 0.0,
) {
    init {
        val legacy = runtimeVersion == "JARVIS_ANS100_CONVERSATION_SIGNAL_V1"
        val validVersion = legacy || runtimeVersion == "JARVIS_ANS100_CONVERSATION_SIGNAL_V2"
        val maxEvents = if (legacy) 8 else 64
        val maxBatches = if (legacy) 8 else 10
        val maxSpikes = if (legacy) 2 else 10
        val expectedNeurons = if (legacy) 2 else 10
        if (!validVersion ||
            processedEvents !in 0..maxEvents || processedBatches !in 0..maxBatches ||
            spikeCount !in 0..maxSpikes || activeNeuronCount !in 0..expectedNeurons ||
            networkNeuronCount != expectedNeurons ||
            !tokenVolume.isFinite() || tokenVolume !in 0.0..1.0 ||
            !lexicalDiversity.isFinite() || lexicalDiversity !in 0.0..1.0 ||
            !questionMarker.isFinite() || questionMarker !in 0.0..1.0 ||
            !punctuationDensity.isFinite() || punctuationDensity !in 0.0..1.0 ||
            !sentenceDensity.isFinite() || sentenceDensity !in 0.0..1.0 ||
            !uppercaseRatio.isFinite() || uppercaseRatio !in 0.0..1.0 ||
            !integratorAdaptation.isFinite() || integratorAdaptation !in 0.0..1.0 ||
            !effectiveThreshold.isFinite() || effectiveThreshold !in 1.0..2.0 ||
            checkpointVersion < 0L || modelTimeNs < 0L
        ) {
            throw RuntimeBridgeException("Сводка сигнала ANS-100 содержит недопустимые значения.")
        }
    }

    fun toModelContext(): String = buildString {
        appendLine("Runtime: $runtimeVersion")
        appendLine("Сеть: $networkNeuronCount нейронов; активных: $activeNeuronCount.")
        appendLine("Обработано событий: $processedEvents; пакетов: $processedBatches; импульсов: $spikeCount.")
        appendLine("Attention gate активирован: $attentionGateActive.")
        appendLine(
            "Признаки: token_volume=${String.format(Locale.ROOT, "%.3f", tokenVolume)}, " +
                "lexical_diversity=${String.format(Locale.ROOT, "%.3f", lexicalDiversity)}, " +
                "question_marker=${String.format(Locale.ROOT, "%.3f", questionMarker)}, " +
                "punctuation_density=${String.format(Locale.ROOT, "%.3f", punctuationDensity)}, " +
                "sentence_density=${String.format(Locale.ROOT, "%.3f", sentenceDensity)}, " +
                "uppercase_ratio=${String.format(Locale.ROOT, "%.3f", uppercaseRatio)}, " +
                "integrator_adaptation=${String.format(Locale.ROOT, "%.3f", integratorAdaptation)}, " +
                "effective_threshold=${String.format(Locale.ROOT, "%.3f", effectiveThreshold)}.",
        )
        appendLine("Адаптивное состояние сохранено в отдельном JPVR: $statePersisted.")
        append("Область: низкоуровневая обработка формы запроса; это не семантическое понимание и не полноценное рассуждение.")
    }
}

/**
 * Small deterministic social fast paths for stable facts about this local assistant.
 * They do not replace open-ended language-model replies.
 */
internal object LocalDialogueFastPaths {
    /**
     * Bounded deterministic replies for identity and explicitly stated user facts.
     * Facts are extracted only from locally saved user messages; no personal trait
     * is inferred and nothing is written to a second profile store.
     */
    fun assistantIdentityReply(
        prompt: String,
        recentHistory: List<LocalConversationMessage> = emptyList(),
    ): String? {
        fun normalize(value: String): String = value.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        fun introducedName(value: String): String? {
            val normalizedValue = normalize(value)
            return Regex("(?:меня зовут|мое имя)\\s+([\\p{L}][\\p{L}-]{1,29})")
                .find(normalizedValue)?.groupValues?.getOrNull(1)
                ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }

        fun introducedProject(value: String): String? {
            // The look-ahead allows dots inside names such as RAZLOM.NET while
            // stopping at the final sentence punctuation.
            val match = Regex(
                "(?:мой проект(?: называется)?|проект называется|разрабатываю(?: проект)?|создаю проект|работаю над проектом)\\s+([^\\n!?;]{2,80}?)(?=\\s+[.!?;]|[!?;]|\\.$|$)",
                RegexOption.IGNORE_CASE,
            ).find(value) ?: return null
            val project = match.groupValues.getOrNull(1)
                ?.substringBefore(',')
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.trimEnd('.', ',', ':', ';')
                ?.take(72)
            return project?.takeIf {
                it.length >= 2 && normalize(it) !in setOf("этот проект", "свой проект", "новый проект")
            }
        }

        val userMessages = recentHistory.asReversed().asSequence()
            .filter { it.role == ConversationRole.USER }
            .take(MAX_RECENT_FACT_LOOKBACK)
            .toList()
        val rememberedName = introducedName(prompt)
            ?: userMessages.asSequence().mapNotNull { introducedName(it.text) }.firstOrNull()
        val rememberedProject = introducedProject(prompt)
            ?: userMessages.asSequence().mapNotNull { introducedProject(it.text) }.firstOrNull()
        val normalized = normalize(prompt)

        // Deterministic replies for tiny, unambiguous commands must not be delegated
        // to a learned sequence decoder that may reinterpret them as open questions.
        if (normalized in setOf("тебя зовут джарвис", "ты джарвис", "твое имя джарвис", "твое имя jarvis")) {
            return "Да, меня зовут JARVIS."
        }

        val asksSearchCapability = listOf(
            "можешь искать в интернете", "можешь ли искать в интернете",
            "умеешь искать в интернете", "ты умеешь искать в интернете",
            "можешь искать информацию в интернете",
        ).any { normalized.contains(it) }
        if (asksSearchCapability) {
            return "Да. Я могу выполнять интернет-поиск, когда есть подключение. Напиши, например: «Найди в интернете последние новости о нейросетях»."
        }

        val sayMatch = Regex("^(?:скажи|произнеси|назови)\\s+([а-яёa-z])$").find(normalized)
        if (sayMatch != null) {
            return sayMatch.groupValues[1].uppercase(Locale.ROOT)
        }

        val asksIdentity = normalized.contains("а тебя") ||
            normalized == "а ты" ||
            normalized.contains("как тебя зовут") ||
            normalized.contains("твое имя") ||
            normalized.contains("назови свое имя") ||
            normalized.contains("назвать свое имя") ||
            normalized.contains("кто ты")
        if (asksIdentity) {
            return if (rememberedName.isNullOrBlank()) {
                "Меня зовут JARVIS. Я локальный помощник, который работает на этом устройстве."
            } else {
                "Меня зовут JARVIS. Приятно познакомиться, " + rememberedName + "!"
            }
        }

        val asksUserName = normalized.contains("как меня зовут") ||
            normalized.contains("ты помнишь мое имя") ||
            normalized.contains("мое имя")
        if (asksUserName) {
            return if (rememberedName.isNullOrBlank()) {
                "Ты ещё не называл мне своё имя в сохранённой истории этого чата."
            } else {
                "Тебя зовут " + rememberedName + ". Ты сообщил это в нашей переписке."
            }
        }

        val asksProject = listOf(
            "над чем я работаю", "какой у меня проект", "как называется мой проект",
            "что я разрабатываю", "какой проект я делаю", "что за проект я делаю",
            "мой проект",
        ).any { normalized.contains(it) }
        if (asksProject) {
            return if (rememberedProject.isNullOrBlank()) {
                "В сохранённой переписке я пока не нашёл явного названия твоего проекта."
            } else {
                "По нашей переписке ты работаешь над проектом: " + rememberedProject + "."
            }
        }

        val asksAboutUser = listOf(
            "что ты знаешь обо мне", "что ты помнишь обо мне",
            "расскажи что ты знаешь обо мне", "какие факты ты знаешь обо мне",
        ).any { normalized.contains(it) }
        if (asksAboutUser) {
            val facts = buildList {
                rememberedName?.let { add("тебя зовут " + it) }
                rememberedProject?.let { add("ты работаешь над проектом " + it) }
            }
            return if (facts.isEmpty()) {
                "В сохранённой переписке пока нет фактов, которые я могу надёжно подтвердить."
            } else {
                "По сохранённой переписке могу подтвердить: " + facts.joinToString("; ") +
                    ". Это только сведения, которые ты явно сообщал в этом чате."
            }
        }

        return when {
            normalized in setOf("привет", "здравствуй", "здравствуйте", "hello", "hi") ||
                normalized.startsWith("привет ") ->
                "Привет! Я JARVIS. Чем могу помочь?"
            normalized.startsWith("спасибо") -> "Пожалуйста! Рад помочь."
            normalized in setOf("пока", "до свидания", "до встречи") -> "До связи!"
            else -> null
        }
    }

    private const val MAX_RECENT_FACT_LOOKBACK = LocalConversationRepository.MAX_MESSAGES
}

/**
 * Owns every Android conversation turn. Response generation, read-only JPVR
 * recall and the optional ANS-100 signal pass are separate components.
 */
data class JarvisCoreStatus(
    val responseBackend: String,
    val recentConversationMemoryAvailable: Boolean = true,
    val longTermMemoryIntegrated: Boolean = false,
    val longTermMemoryRecordCount: Int = 0,
    val memoriesRetrievedLastTurn: Int = 0,
    val reasoningIntegratedIntoConversation: Boolean = false,
    val ans100IntegratedIntoConversation: Boolean = false,
    val ans100SignalProcessorActive: Boolean = false,
    val ans100AttentionGateActive: Boolean = false,
    val ans100AdaptiveStatePersisted: Boolean = false,
    val ans100NetworkNeuronCount: Int = 10,
    val ans100ActiveNeuronCount: Int = 0,
    val androidDialogueNetworkIntegrated: Boolean = false,
    val androidDialogueNetworkNeuronCount: Int = 0,
    val androidDialogueNetworkActiveFeatureCount: Int = 0,
    val androidDialogueNetworkProcessedEvents: Int = 0,
    val understandingIntegratedIntoConversation: Boolean = false,
    val lastUnderstandingIntent: String? = null,
    val lastUnderstandingConfidence: Double? = null,
    val lastReasoningPlanStepCount: Int = 0,
    val lastReasoningPlanRequiresClarification: Boolean = false,
    val externalActionsEnabled: Boolean = false,
) {
    fun toUserMessage(): String {
        val memory = when {
            !longTermMemoryIntegrated -> "общий JPVR workspace ещё не загружен в это приложение"
            longTermMemoryRecordCount == 0 -> "workspace загружен, подтверждённых воспоминаний нет"
            else -> "кэшировано $longTermMemoryRecordCount подтверждённых записей; найдено для прошлого запроса: $memoriesRetrievedLastTurn"
        }
        val neural = when {
            !ans100SignalProcessorActive -> "для последнего запроса нет результата локального сигнального прохода"
            ans100AttentionGateActive -> "ограниченный ALIF-DT сигнальный проход выполнен; attention gate активирован"
            else -> "ограниченный ALIF-DT сигнальный проход выполнен; attention gate не активирован"
        }
        return buildString {
            appendLine("JARVIS Core · состояние компонентов")
            appendLine("Механизм ответа: локальный ANS-генератор ($responseBackend).")
            appendLine("Кратковременная память диалога: ${if (recentConversationMemoryAvailable) "активна, история хранится локально" else "недоступна"}.")
            appendLine("Долговременная JPVR-память: $memory.")
            appendLine("Самостоятельный анализ JARVIS: ${if (understandingIntegratedIntoConversation) "выполнен для последнего сообщения" else "ещё не выполнялся"}.")
            if (lastUnderstandingIntent != null) {
                appendLine("Намерение (эвристическая оценка): $lastUnderstandingIntent; уверенность: ${String.format(Locale.ROOT, "%.2f", lastUnderstandingConfidence ?: 0.0)}.")
                appendLine("Предварительный план: $lastReasoningPlanStepCount шагов; требуется уточнение: $lastReasoningPlanRequiresClarification.")
            }
            appendLine("Reasoning Engine: ${if (reasoningIntegratedIntoConversation) "участвует в обработке запросов" else "структурированный preview пока отдельно от обычного диалога"}.")
            appendLine("ANS-100 shape-signal: сеть из $ans100NetworkNeuronCount нейронов; активно в последнем проходе: $ans100ActiveNeuronCount.")
            appendLine("Android dialogue network: " + if (androidDialogueNetworkIntegrated) {
                "$androidDialogueNetworkNeuronCount узлов; активных признаков: $androidDialogueNetworkActiveFeatureCount; событий: $androidDialogueNetworkProcessedEvents."
            } else {
                "10 000-узловая разреженная сеть ещё не обработала завершённый ход."
            })
            appendLine("Результат: $neural.")
            appendLine("STDP-обучение на диалоге выключено; адаптивное состояние ALIF сохранено отдельно: $ans100AdaptiveStatePersisted.")
            append("Внешние действия: ${if (externalActionsEnabled) "разрешены отдельной политикой" else "выключены"}.")
        }
    }
}

data class ANS100DialogueSpikeSnapshot(
    val neuronIds: Set<Int>,
    val events: List<AndroidNeuronSpikeEvent>,
)

class JarvisCore(
    private val repository: LocalConversationRepository,
    private val responseEngine: LocalResponseEngine,
    private val memoryCache: LocalWorkspaceMemoryCache = LocalWorkspaceMemoryCache(),
    private val semanticMemoryStorage: LocalSemanticDialogueMemoryStorage? = null,
) {
    private var lastSignalContext: ConversationSignalContext? = null
    private var lastDialogueNeuralAnalysis: DialogueNeuralAnalysis? = null
    private var lastDialogueNeuralPrompt: String? = null
    private var lastDialogueNeuralExchangeIds: Pair<String, String>? = null
    private var lastUnderstanding: LocalUnderstanding? = null
    private var lastRetrievedMemoryCount: Int = 0

    val backendLabel: String
        get() = "JARVIS Core → ${responseEngine.backendLabel}"

    /** Exact spikes from the most recently committed dialogue turn; empty when no hybrid pass ran. */
    fun latestHybridSpikeNeuronIds(): Set<Int> = lastDialogueNeuralAnalysis?.hybridSpikingNeuronIds.orEmpty()

    /**
     * Returns spikes only when they were produced for the exact prompt being corrected.
     * This prevents a correction after /status, external search, or another turn from
     * accidentally training on stale neural activity.
     */
    @Synchronized
    fun hybridSpikeSnapshotForPrompt(prompt: String): ANS100DialogueSpikeSnapshot? {
        val clean = prompt.trim()
        if (clean.isEmpty() || clean != lastDialogueNeuralPrompt) return null
        val analysis = lastDialogueNeuralAnalysis ?: return null
        val committedExchange = repository.load().takeLast(2)
        if (committedExchange.size != 2 ||
            committedExchange[0].role != ConversationRole.USER ||
            committedExchange[1].role != ConversationRole.ASSISTANT ||
            (committedExchange[0].id to committedExchange[1].id) != lastDialogueNeuralExchangeIds
        ) return null
        return ANS100DialogueSpikeSnapshot(
            neuronIds = analysis.hybridSpikingNeuronIds,
            events = analysis.hybridSpikeEvents,
        )
    }

    /** Ordered, timestamped spikes from the most recently committed dialogue turn. */
    fun latestHybridSpikeEvents(): List<AndroidNeuronSpikeEvent> =
        lastDialogueNeuralAnalysis?.hybridSpikeEvents.orEmpty()

    fun status(): JarvisCoreStatus {
        val snapshot = memoryCache.snapshot()
        val signal = lastSignalContext
        return JarvisCoreStatus(
            responseBackend = responseEngine.backendLabel,
            longTermMemoryIntegrated = snapshot.loaded,
            longTermMemoryRecordCount = snapshot.records.size,
            memoriesRetrievedLastTurn = lastRetrievedMemoryCount,
            reasoningIntegratedIntoConversation = lastUnderstanding?.reasoningResult != null,
            ans100SignalProcessorActive = signal != null,
            ans100AttentionGateActive = signal?.attentionGateActive == true,
            ans100AdaptiveStatePersisted = signal?.statePersisted == true,
            ans100NetworkNeuronCount = signal?.networkNeuronCount ?: 10,
            ans100ActiveNeuronCount = signal?.activeNeuronCount ?: 0,
            androidDialogueNetworkIntegrated = lastDialogueNeuralAnalysis != null,
            androidDialogueNetworkNeuronCount = lastDialogueNeuralAnalysis?.networkNeuronCount ?: 0,
            androidDialogueNetworkActiveFeatureCount = lastDialogueNeuralAnalysis?.activeFeatureCount ?: 0,
            androidDialogueNetworkProcessedEvents = lastDialogueNeuralAnalysis?.processedEvents ?: 0,
            understandingIntegratedIntoConversation = lastUnderstanding != null,
            lastUnderstandingIntent = lastUnderstanding?.intent,
            lastUnderstandingConfidence = lastUnderstanding?.intentConfidence,
            lastReasoningPlanStepCount = lastUnderstanding?.reasoningResult?.steps?.size
                ?: lastUnderstanding?.reasoningPlan?.steps?.size ?: 0,
            lastReasoningPlanRequiresClarification = lastUnderstanding?.reasoningPlan?.requiresClarification == true,
        )
    }

    fun semanticMemory(): LocalSemanticDialogueMemory =
        semanticMemoryStorage?.read() ?: LocalSemanticDialogueMemory()

    fun history(): List<LocalConversationMessage> = repository.load()

    /**
     * Runs the real response engine with an empty conversation context and does not
     * append the benchmark exchange to the user's chat history or semantic memory.
     */
    @Synchronized
    fun generateIsolatedForTask(taskId: String, prompt: String): TaskScopedGeneration {
        require(taskId.matches(Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")))
        val clean = prompt.trim()
        require(clean.isNotEmpty() && clean.length <= LocalConversationRepository.MAX_MESSAGE_CHARS)
        require(clean.none { it == '\u0000' })
        val parsed = LocalUnderstandingPipeline().analyze(
            clean,
            emptyList(),
            LocalSemanticDialogueMemory(),
        )
        val reasoningEngine = LocalReasoningEngine()
        val understanding = parsed.copy(
            reasoningResult = reasoningEngine.planFor(parsed),
            taskRunReport = LocalTaskOrchestrator(reasoningEngine).runFor(parsed),
        )
        lastUnderstanding = understanding
        lastSignalContext = null
        lastDialogueNeuralAnalysis = null
        lastDialogueNeuralPrompt = null
        lastDialogueNeuralExchangeIds = null
        lastRetrievedMemoryCount = 0
        val answer = responseEngine.respond(
            clean,
            emptyList(),
            emptyList(),
            null,
            understanding,
            null,
        )
        if (answer.isBlank() || answer.length > LocalConversationRepository.MAX_MESSAGE_CHARS ||
            answer.any { it == '\u0000' }
        ) {
            throw LocalConversationException("Компонент ответа вернул некорректный результат контрольной задачи.")
        }
        val used = responseEngine.lastUsedTransferRepresentationIds()
            .distinct().take(ANS100TransferApplicabilityEvaluator.MAX_ATTRIBUTED_REPRESENTATIONS)
        return TaskScopedGeneration(taskId, clean, answer, used, attributionBound = false)
    }

    @Synchronized
    fun sendForTask(
        taskId: String,
        prompt: String,
        signalContext: ConversationSignalContext? = null,
        dialogueNeuralAnalysis: DialogueNeuralAnalysis? = null,
    ): TaskScopedResponse {
        require(taskId.matches(Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$"))) {
            "taskId must be a stable 1..128 character identifier"
        }
        val messages = send(prompt, signalContext, dialogueNeuralAnalysis)
        return TaskScopedResponse(
            taskId = taskId,
            messages = messages,
            usedTransferRepresentationIds = if (prompt.trim().startsWith("/")) {
                emptyList()
            } else {
                responseEngine.lastUsedTransferRepresentationIds()
                    .distinct().take(ANS100TransferApplicabilityEvaluator.MAX_ATTRIBUTED_REPRESENTATIONS)
            },
            attributionBound = false,
        )
    }

    @Synchronized
    fun send(
        prompt: String,
        signalContext: ConversationSignalContext? = null,
        dialogueNeuralAnalysis: DialogueNeuralAnalysis? = null,
    ): List<LocalConversationMessage> {
        val clean = prompt.trim()
        if (clean.isEmpty() || clean.length > LocalConversationRepository.MAX_MESSAGE_CHARS ||
            clean.any { it == '\u0000' }
        ) {
            throw LocalConversationException("Сообщение должно содержать от 1 до 4 000 символов.")
        }

        // A new send invalidates the previous feedback binding until this exchange commits.
        lastDialogueNeuralAnalysis = null
        lastDialogueNeuralPrompt = null
        lastDialogueNeuralExchangeIds = null

        val fullHistory = repository.load()
        val context = fullHistory.takeLast(MAX_CONTEXT_MESSAGES)
        val command = clean.lowercase(Locale.ROOT)
        val persistedSemanticMemory = if (command == "/memory reset") {
            LocalSemanticDialogueMemory()
        } else {
            semanticMemoryStorage?.read() ?: LocalSemanticDialogueMemory()
        }
        val response = when (command) {
            "/status" -> status().toUserMessage()
            "/help" -> HELP_MESSAGE
            "/memory export" -> {
                val destination = semanticMemoryStorage?.exportSnapshot()
                    ?: throw LocalConversationException("Экспорт смысловой памяти недоступен.")
                "Экспорт смысловой памяти JARVIS создан: $destination"
            }
            "/memory reset" -> {
                repository.clear()
                if (semanticMemoryStorage != null && !semanticMemoryStorage.clear()) {
                    throw LocalConversationException("Не удалось очистить файл смысловой памяти.")
                }
                "Смысловая память и история диалога сброшены. Начинаем с чистого листа."
            }
            else -> {
                // JARVIS Core analyses every normal message before any response engine is called.
                val parsedUnderstanding = LocalUnderstandingPipeline().analyze(clean, context, persistedSemanticMemory)
                val reasoningEngine = LocalReasoningEngine()
                val understanding = parsedUnderstanding.copy(
                    reasoningResult = reasoningEngine.planFor(parsedUnderstanding),
                    taskRunReport = LocalTaskOrchestrator(reasoningEngine).runFor(parsedUnderstanding),
                )
                val taskMemoryContext = if (responseEngine.supportsWorkspaceMemory) {
                    understanding.taskRunReport?.requestDecomposition?.let { decomposition ->
                        val neuralSignalSummary = dialogueNeuralAnalysis?.let { analysis ->
                            val hybridTelemetry = analysis.hybridTelemetrySummary?.takeIf { it.isNotBlank() }
                            val hasSignal = hybridTelemetry != null ||
                                analysis.networkNeuronCount > 0 ||
                                analysis.activeFeatureCount > 0 ||
                                analysis.processedEvents > 0 ||
                                analysis.classifierLabel != null
                            if (!hasSignal) {
                                null
                            } else {
                                buildString {
                                    append("Нейронный анализ исходного запроса: ")
                                    hybridTelemetry?.let { append(it.take(900)) }
                                    if (hybridTelemetry == null) {
                                        append("нейронов=").append(analysis.networkNeuronCount)
                                        append(", активных признаков=").append(analysis.activeFeatureCount)
                                        append(", обработанных событий=").append(analysis.processedEvents)
                                        append(", сохранено=").append(analysis.statePersisted)
                                        analysis.classifierLabel?.let { append(", метка=").append(it) }
                                        analysis.classifierConfidenceMargin?.let { append(", запас классификатора=").append(it) }
                                    }
                                    append(". Это телеметрия всего запроса, а не отдельный повторный запуск для подшага.")
                                }
                            }
                        }
                        LocalTaskMemoryContextBuilder().build(
                            decomposition,
                            ::retrieveMemories,
                            neuralSignalSummary = neuralSignalSummary,
                        )
                    }
                } else {
                    null
                }
                val enrichedUnderstanding = understanding.copy(taskMemoryContext = taskMemoryContext)
                lastUnderstanding = enrichedUnderstanding
                lastSignalContext = signalContext
                lastDialogueNeuralAnalysis = dialogueNeuralAnalysis
                lastDialogueNeuralPrompt = clean.takeIf { dialogueNeuralAnalysis != null }
                val memories = if (responseEngine.supportsWorkspaceMemory) {
                    (retrieveMemories(clean) + taskMemoryContext?.allMemories().orEmpty())
                        .distinctBy { it.id }
                        .take(MAX_RETRIEVED_MEMORIES)
                } else {
                    emptyList()
                }
                lastRetrievedMemoryCount = memories.size
                responseEngine.respond(
                    clean, context, memories, signalContext, enrichedUnderstanding, dialogueNeuralAnalysis,
                )
            }
        }
        if (response.isBlank() ||
            response.length > LocalConversationRepository.MAX_MESSAGE_CHARS ||
            response.any { it == '\u0000' }
        ) {
            throw LocalConversationException("Компонент ответа вернул некорректный ответ.")
        }
        val updatedHistory = repository.appendExchange(clean, response)
        if (dialogueNeuralAnalysis != null && lastDialogueNeuralPrompt == clean) {
            val committedExchange = updatedHistory.takeLast(2)
            if (committedExchange.size == 2 &&
                committedExchange[0].role == ConversationRole.USER &&
                committedExchange[1].role == ConversationRole.ASSISTANT
            ) {
                lastDialogueNeuralExchangeIds = committedExchange[0].id to committedExchange[1].id
            }
        }
        if (semanticMemoryStorage != null && command != "/memory reset") {
            val extracted = LocalSemanticDialogueMemory.fromHistory(updatedHistory, persistedSemanticMemory)
            if (!semanticMemoryStorage.write(extracted)) {
                throw LocalConversationException("Диалог сохранён, но смысловую память не удалось обновить.")
            }
        }
        return updatedHistory
    }

    fun sendWithExternalResult(
        prompt: String,
        assistantResponse: String,
        signalContext: ConversationSignalContext? = null,
    ): List<LocalConversationMessage> {
        val cleanPrompt = prompt.trim()
        val cleanResponse = assistantResponse.trim()
        if (cleanPrompt.isEmpty() ||
            cleanPrompt.length > LocalConversationRepository.MAX_MESSAGE_CHARS ||
            cleanPrompt.any { it == '\u0000' } ||
            cleanResponse.isEmpty() ||
            cleanResponse.length > LocalConversationRepository.MAX_MESSAGE_CHARS ||
            cleanResponse.any { it == '\u0000' }
        ) {
            throw LocalConversationException("Внешний результат поиска или исходный запрос имеет недопустимый размер.")
        }
        val context = repository.load().takeLast(MAX_CONTEXT_MESSAGES)
        val persistedSemanticMemory = semanticMemoryStorage?.read() ?: LocalSemanticDialogueMemory()
        val parsedUnderstanding = LocalUnderstandingPipeline().analyze(cleanPrompt, context, persistedSemanticMemory)
        val reasoningEngine = LocalReasoningEngine()
        lastUnderstanding = parsedUnderstanding.copy(
            reasoningResult = reasoningEngine.planFor(parsedUnderstanding),
            taskRunReport = LocalTaskOrchestrator(reasoningEngine).runFor(parsedUnderstanding),
        )
        lastSignalContext = signalContext
        lastDialogueNeuralAnalysis = null
        lastDialogueNeuralPrompt = null
        lastDialogueNeuralExchangeIds = null
        lastRetrievedMemoryCount = 0
        val updatedHistory = repository.appendExchange(cleanPrompt, cleanResponse)
        if (semanticMemoryStorage != null) {
            val extracted = LocalSemanticDialogueMemory.fromHistory(updatedHistory, persistedSemanticMemory)
            if (!semanticMemoryStorage.write(extracted)) {
                throw LocalConversationException("Результат добавлен в историю, но смысловую память не удалось обновить.")
            }
        }
        return updatedHistory
    }

    fun replaceWorkspaceMemories(records: List<LocalWorkspaceMemory>) =
        memoryCache.replace(records)

    fun clearWorkspaceMemories() = memoryCache.clear()

    private fun retrieveMemories(prompt: String): List<LocalWorkspaceMemory> {
        val snapshot = memoryCache.snapshot()
        if (!snapshot.loaded) return emptyList()
        val queryTokens = tokens(prompt)
        if (queryTokens.isEmpty()) return emptyList()
        // Superseded records remain in the cache for correction/audit history,
        // but must never re-enter live retrieval as if they were current facts.
        val ranked = memoryCache.activeRecords().mapIndexedNotNull { index, memory ->
            val textTokens = tokens(memory.content + " " + memory.category)
            val score = queryTokens.intersect(textTokens).size
            if (score == 0) null else Triple(score, index, memory)
        }.sortedWith(compareByDescending<Triple<Int, Int, LocalWorkspaceMemory>> { it.first }
            .thenBy { it.second })

        val selected = ArrayList<LocalWorkspaceMemory>(MAX_RETRIEVED_MEMORIES)
        var totalChars = 0
        for ((_, _, memory) in ranked) {
            if (selected.size >= MAX_RETRIEVED_MEMORIES) break
            val candidate = memory.copy(
                content = memory.content.trim().take(MAX_MEMORY_CHARS),
                category = memory.category.trim().take(64),
            )
            val size = candidate.content.length + candidate.category.length + 32
            if (totalChars + size > MAX_MEMORY_CONTEXT_CHARS) continue
            selected += candidate
            totalChars += size
        }
        return selected
    }

    private fun tokens(value: String): Set<String> =
        TOKEN_PATTERN.findAll(value.lowercase(Locale.ROOT))
            .map { it.value }
            .filterNot { it in STOP_WORDS }
            .toSet()

    fun clear() {
        repository.clear()
        if (semanticMemoryStorage != null && !semanticMemoryStorage.clear()) {
            throw LocalConversationException("Не удалось очистить постоянную смысловую память.")
        }
        lastDialogueNeuralAnalysis = null
        lastDialogueNeuralPrompt = null
        lastDialogueNeuralExchangeIds = null
        lastUnderstanding = null
        lastSignalContext = null
        lastRetrievedMemoryCount = 0
    }

    private companion object {
        const val MAX_CONTEXT_MESSAGES = 24
        const val MAX_RETRIEVED_MEMORIES = 3
        const val MAX_MEMORY_CHARS = 700
        const val MAX_MEMORY_CONTEXT_CHARS = 1_800
        val TOKEN_PATTERN = Regex("[a-zа-яё0-9]{3,}")
        val STOP_WORDS = setOf(
            "the", "and", "for", "with", "that", "this", "from",
            "как", "это", "для", "или", "что", "чтобы", "мне",
            "могу", "можно", "когда", "где", "почему", "который",
            "которая", "которые", "есть",
        )
        const val HELP_MESSAGE =
            "Я — JARVIS. Ответы формирует локальный ANS-генератор без предобученных внешних весов. " +
            "Подтверждённые воспоминания JPVR могут использоваться как контекст. ANS-100 выполняет только " +
            "10-нейронный анализ формы запроса и трёхслойную разреженную Android-сеть: 9 000 входных, 996 скрытых и 4 выходных нейрона. " +
            "Нейронные сигналы используются только как ограниченные подсказки маршрутизации; это пока не свободное семантическое мышление. " +
            "Команды: /help — справка, /status — состояние компонентов, /memory export — экспорт смысловой памяти в Downloads/JARVIS, /memory reset — сброс истории диалога и смысловой памяти."
    }
}

/** Compatibility facade retained for existing Android ViewModel call sites. */
class LocalConversationCoordinator(
    repository: LocalConversationRepository,
    responseEngine: LocalResponseEngine,
    private val memoryCache: LocalWorkspaceMemoryCache = LocalWorkspaceMemoryCache(),
    private val sequenceLanguageModule: ANS100TrainableLanguageModule? = null,
    semanticMemoryStorage: LocalSemanticDialogueMemoryStorage? = null,
    private val adaptiveLearningCycle: ANS100AdaptiveLearningCycle? = null,
    private val transferredDecisionIndex: ANS100TransferredRepresentationIndex? = null,
    private val transferOutcomeAttribution: ANS100TransferOutcomeAttribution? = null,
) {
    private val core = JarvisCore(repository, responseEngine, memoryCache, semanticMemoryStorage)
    private val crossTaskBridge = ANS100CrossTaskRepresentationBridge()

    val backendLabel: String get() = core.backendLabel
    fun status(): JarvisCoreStatus = core.status()
    fun history(): List<LocalConversationMessage> = core.history()
    fun semanticMemory(): LocalSemanticDialogueMemory = core.semanticMemory()
    fun send(
        prompt: String,
        signalContext: ConversationSignalContext? = null,
        dialogueNeuralAnalysis: DialogueNeuralAnalysis? = null,
    ): List<LocalConversationMessage> = core.send(prompt, signalContext, dialogueNeuralAnalysis)
    /** Runs an isolated benchmark prompt through the same response engine without changing chat history. */
    @Synchronized
    fun generateIsolatedForTask(taskId: String, prompt: String): TaskScopedGeneration {
        val captured = core.generateIsolatedForTask(taskId, prompt)
        val bound = if (captured.usedTransferRepresentationIds.isEmpty()) false else {
            transferOutcomeAttribution?.bindResponse(taskId, captured.usedTransferRepresentationIds) == true
        }
        return captured.copy(attributionBound = bound)
    }

    /** Generates one task-scoped reply and binds only the examples present in its exact trace. */
    @Synchronized
    fun sendForTask(
        taskId: String,
        prompt: String,
        signalContext: ConversationSignalContext? = null,
        dialogueNeuralAnalysis: DialogueNeuralAnalysis? = null,
    ): TaskScopedResponse {
        val captured = core.sendForTask(taskId, prompt, signalContext, dialogueNeuralAnalysis)
        val bound = if (captured.usedTransferRepresentationIds.isEmpty()) false else {
            transferOutcomeAttribution?.bindResponse(taskId, captured.usedTransferRepresentationIds) == true
        }
        return captured.copy(attributionBound = bound)
    }

    /** Only an injected independent verifier can promote a task result into transfer reliability evidence. */
    fun recordVerifiedTaskOutcome(
        outcome: ANS100TransferOutcomeAttribution.RawTaskOutcome,
        verifier: ANS100TransferOutcomeAttribution.IndependentVerifier,
    ): Boolean = transferOutcomeAttribution?.recordVerifiedOutcome(outcome, verifier) == true

    fun sendWithExternalResult(
        prompt: String,
        assistantResponse: String,
        signalContext: ConversationSignalContext? = null,
    ): List<LocalConversationMessage> =
        core.sendWithExternalResult(prompt, assistantResponse, signalContext)
    fun replaceWorkspaceMemories(records: List<LocalWorkspaceMemory>) =
        core.replaceWorkspaceMemories(records)
    fun clearWorkspaceMemories() = core.clearWorkspaceMemories()
    fun sequenceLanguageStatus(): ANS100TrainableLanguageModule.Status? =
        sequenceLanguageModule?.status()
    fun trainSequenceLanguage(
        examples: List<String>,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
    ): ANS100TrainableSequenceDecoder.TrainingReport =
        requireNotNull(sequenceLanguageModule) { "trainable language module is not configured" }
            .train(examples, epochs)
    fun trainSequenceLanguagePairs(
        examples: List<Pair<String, String>>,
        epochs: Int = ANS100TrainableSequenceDecoder.DEFAULT_EPOCHS,
    ): ANS100TrainableSequenceDecoder.TrainingReport =
        requireNotNull(sequenceLanguageModule) { "trainable language module is not configured" }
            .trainPairs(examples, epochs)
    fun generateSequenceContinuation(prompt: String): ANS100TrainableSequenceDecoder.Generation? =
        sequenceLanguageModule?.generate(prompt)
    fun applySequenceFeedback(
        feedback: ANS100SequenceFeedbackTrainer.Feedback,
    ): ANS100TrainableSequenceDecoder.TrainingReport? =
        sequenceLanguageModule?.applyFeedback(feedback)

    /** Routes a user-entered correction through the shared, deduplicating learning cycle. */
    @Synchronized
    fun learnExplicitLanguageCorrection(
        prompt: String,
        correctedContinuation: String,
    ): ANS100AdaptiveLearningCycle.CycleResult {
        val cleanPrompt = prompt.trim()
        val cleanCorrection = correctedContinuation.trim()
        require(cleanPrompt.isNotEmpty() && cleanPrompt.length <= ANS100AdaptiveLearningCycle.MAX_TEXT_CHARS)
        require(cleanCorrection.isNotEmpty() && cleanCorrection.length <= ANS100AdaptiveLearningCycle.MAX_TEXT_CHARS)
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest((cleanPrompt + "|" + cleanCorrection).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val cycle = adaptiveLearningCycle
            ?: throw IllegalStateException("adaptive learning cycle is not configured")
        val experienceId = "manual-$digest"
        val result = cycle.observe(
            ANS100AdaptiveLearningCycle.Experience(
                id = experienceId,
                domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
                input = cleanPrompt,
                expectedOutcome = cleanCorrection,
                observedOutcome = "Не предоставлен: ручной обучающий пример.",
                reward = 1.0,
                source = ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION,
            ),
        )
        if (result.learningApplied) {
            addApprovedDecisionExample(cleanPrompt, cleanCorrection, experienceId)
        }
        return result
    }

    /**
     * Applies an explicit correction to the latest complete user/assistant exchange.
     * The prompt is taken from persisted conversation history, never supplied by a
     * caller, so feedback cannot accidentally be attached to a different turn.
     */
    @Synchronized
    fun correctLatestAnswer(
        correctedAnswer: String,
    ): ANS100AdaptiveLearningCycle.CycleResult? {
        val corrected = correctedAnswer.trim()
        require(corrected.isNotEmpty() &&
            corrected.length <= ANS100TrainableSequenceDecoder.MAX_EXAMPLE_CHARS &&
            corrected.none { it == '\u0000' }
        ) { "corrected answer is empty or exceeds the feedback limit" }
        val exchange = core.history().takeLast(2)
        if (exchange.size != 2 ||
            exchange[0].role != ConversationRole.USER ||
            exchange[1].role != ConversationRole.ASSISTANT
        ) return null
        if (corrected == exchange[1].text.trim()) return null

        val cycle = adaptiveLearningCycle
            ?: throw IllegalStateException("adaptive learning cycle is not configured")
        val stableMaterial = exchange[0].id + "|" + exchange[1].id + "|" + corrected
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(stableMaterial.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val experienceId = "chat-$digest"
        val result = cycle.observe(
            ANS100AdaptiveLearningCycle.Experience(
                id = experienceId,
                domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
                input = exchange[0].text,
                expectedOutcome = corrected,
                observedOutcome = exchange[1].text,
                reward = 1.0,
                source = ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION,
            ),
        )
        if (result.learningApplied) {
            addApprovedDecisionExample(exchange[0].text, corrected, experienceId)

            // Fine-tune the recurrent decoder only from this explicit correction.
            // If the decoder is untrained or the correction is outside its vocabulary,
            // the learning gate safely declines without blocking the correction record.
            runCatching {
                val module = sequenceLanguageModule ?: return@runCatching
                if (module.status().trained) {
                    module.applyFeedback(
                        ANS100SequenceFeedbackTrainer.Feedback(
                            prompt = exchange[0].text,
                            correctedContinuation = corrected,
                            source = ANS100SequenceFeedbackTrainer.Source.EXPLICIT_USER_CORRECTION,
                        ),
                    )
                }
            }

            // Spike-to-token learning is allowed only when the exact original
            // prompt still owns the captured neural snapshot. No stale turn can
            // provide a training label for this correction.
            runCatching {
                val module = sequenceLanguageModule ?: return@runCatching
                val spikeSnapshot = core.hybridSpikeSnapshotForPrompt(exchange[0].text)
                    ?: return@runCatching
                if (spikeSnapshot.events.isNotEmpty()) {
                    module.trainSpikeTokenReadout(spikeSnapshot.events, exchange[1].text, corrected)
                } else {
                    module.trainSpikeTokenReadout(spikeSnapshot.neuronIds, corrected)
                }
            }
        }
        return result
    }

    /**
     * Routes only a successfully applied explicit language correction into the
     * DECISION feature space. The target index stores it as an example, never
     * as a verified fact or an automatic training label.
     */
    private fun addApprovedDecisionExample(
        prompt: String,
        correction: String,
        evidenceRef: String,
    ) {
        val targetIndex = transferredDecisionIndex ?: return
        val representation = ANS100SharedRepresentationEncoder.encode(
            "$prompt\\n$correction",
            ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE,
            ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION,
            evidenceRef,
        )
        val proposal = crossTaskBridge.propose(
            representation.toTransferRepresentation(),
            ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
            ANS100SharedRepresentationEncoder.SPACE_ID,
        )
        proposal.candidate?.let(targetIndex::accept)
    }

    fun clear() = core.clear()
}
