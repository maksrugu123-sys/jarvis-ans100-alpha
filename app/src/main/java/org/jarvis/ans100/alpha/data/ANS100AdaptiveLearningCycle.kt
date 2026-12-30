package org.jarvis.ans100.alpha.data

/**
 * Bounded, domain-neutral coordinator for trusted learning experiences.
 *
 * This is an orchestration boundary, not a new neural network: concrete adapters
 * must connect each task domain to its own persisted learner. Unverified model
 * output and passive behavior are never accepted as teaching labels.
 */
class ANS100AdaptiveLearningCycle(
    learners: List<Learner>,
    private val maxRememberedExperienceIds: Int = DEFAULT_MAX_REMEMBERED_EXPERIENCES,
    initialRememberedExperienceIds: Collection<String> = emptyList(),
    private val onExperienceRemembered: (String) -> Unit = {},
) {
    enum class TaskDomain {
        LANGUAGE,
        CONCEPT_ASSOCIATION,
        DECISION,
        TOOL_USE,
        MEMORY_RETRIEVAL,
        OTHER,
    }

    enum class EvidenceSource {
        EXPLICIT_USER_CORRECTION,
        VERIFIED_EXTERNAL_OUTCOME,
        CONTROLLED_BENCHMARK,
        MODEL_GENERATED,
        IMPLICIT_BEHAVIOR,
    }

    data class Experience(
        val id: String,
        val domain: TaskDomain,
        val input: String,
        val expectedOutcome: String,
        val observedOutcome: String,
        val reward: Double,
        val source: EvidenceSource,
    )

    data class LearningResult(
        val applied: Boolean,
        val detail: String,
    )

    data class CycleResult(
        val accepted: Boolean,
        val duplicate: Boolean,
        val learnerInvoked: Boolean,
        val learningApplied: Boolean,
        val detail: String,
    )

    interface Learner {
        val domain: TaskDomain
        fun learn(experience: Experience): LearningResult
    }

    private val learnersByDomain: Map<TaskDomain, Learner>
    private val rememberedIds = LinkedHashSet<String>()

    init {
        require(maxRememberedExperienceIds in 1..MAX_REMEMBERED_EXPERIENCES)
        require(learners.size <= TaskDomain.values().size)
        require(learners.map { it.domain }.distinct().size == learners.size) {
            "only one learner adapter may own each task domain"
        }
        learnersByDomain = learners.associateBy { it.domain }
        require(initialRememberedExperienceIds.all { ID_PATTERN.matches(it) }) {
            "persisted experience IDs contain invalid values"
        }
        initialRememberedExperienceIds.toList().takeLast(maxRememberedExperienceIds)
            .forEach { rememberedIds += it }
    }

    @Synchronized
    fun observe(experience: Experience): CycleResult {
        validate(experience)
        if (!experience.source.isTrusted()) {
            return CycleResult(false, false, false, false, "Источник обратной связи не является доверенным.")
        }
        if (experience.id in rememberedIds) {
            return CycleResult(false, true, false, false, "Этот опыт уже обработан в текущем сеансе.")
        }
        val learner = learnersByDomain[experience.domain]
            ?: return CycleResult(false, false, false, false, "Для этой задачи пока нет подключённого обучающего адаптера.")

        // Remember only after the learner returns successfully. Exceptions leave
        // the ID retryable; adapters remain responsible for atomic persistence.
        val result = learner.learn(experience)
        remember(experience.id)
        return CycleResult(true, false, true, result.applied, result.detail)
    }

    @Synchronized
    fun rememberedExperienceCount(): Int = rememberedIds.size

    private fun remember(id: String) {
        rememberedIds += id
        try {
            onExperienceRemembered(id)
        } catch (error: Exception) {
            rememberedIds.remove(id)
            throw error
        }
        while (rememberedIds.size > maxRememberedExperienceIds) {
            val oldest = rememberedIds.first()
            rememberedIds.remove(oldest)
        }
    }

    private fun validate(experience: Experience) {
        require(ID_PATTERN.matches(experience.id))
        require(experience.input.isNotBlank() && experience.input.length <= MAX_TEXT_CHARS)
        require(experience.expectedOutcome.isNotBlank() && experience.expectedOutcome.length <= MAX_TEXT_CHARS)
        require(experience.observedOutcome.isNotBlank() && experience.observedOutcome.length <= MAX_TEXT_CHARS)
        require(experience.reward.isFinite() && experience.reward in -1.0..1.0 && experience.reward != 0.0)
    }

    private fun EvidenceSource.isTrusted(): Boolean =
        this == EvidenceSource.EXPLICIT_USER_CORRECTION ||
            this == EvidenceSource.VERIFIED_EXTERNAL_OUTCOME ||
            this == EvidenceSource.CONTROLLED_BENCHMARK

    companion object {
        const val DEFAULT_MAX_REMEMBERED_EXPERIENCES = 2_048
        const val MAX_REMEMBERED_EXPERIENCES = 16_384
        const val MAX_TEXT_CHARS = 4_000
        private val ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")
    }
}
