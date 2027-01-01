package org.jarvis.ans100.alpha.data

/** Versioned, bounded decision contract emitted by ANS-100 controllers. */
enum class ANS100TopologyVersion {
    LEGACY_DIALOGUE_READOUT_V1,
    HYBRID_SPARSE_POPULATIONS_V1,
}

enum class ANS100DecisionProducer {
    CORE_POLICY_V1,
    LEGACY_NEURAL_READOUT_ADVISORY,
    HYBRID_POPULATION_CONTROLLER_V1,
}

enum class ANS100DecisionStatus {
    SELECTED,
    NEEDS_CLARIFICATION,
    ABSTAINED,
}

enum class ANS100UncertaintyKind {
    NONE_RECORDED,
    MISSING_EVIDENCE,
    CONFLICTING_EVIDENCE,
    AMBIGUOUS_REQUEST,
    BUDGET_EXHAUSTED,
    UNCALIBRATED_MODEL_OUTPUT,
}

data class ANS100Candidate(
    val candidateId: String,
    val summary: String,
    val supportingEvidenceIds: List<String>,
    val conflictingEvidenceIds: List<String> = emptyList(),
    /** Advisory activation only; never a calibrated probability. */
    val activation: Double = 0.0,
) {
    init {
        require(candidateId.matches(Regex("^[a-zA-Z0-9][a-zA-Z0-9_.:-]{0,63}$")))
        require(summary.isNotBlank() && summary.length <= MAX_SUMMARY_CHARS)
        require(activation.isFinite() && activation in 0.0..1.0)
        require(supportingEvidenceIds.size <= MAX_EVIDENCE_REFS)
        require(conflictingEvidenceIds.size <= MAX_EVIDENCE_REFS)
        require((supportingEvidenceIds + conflictingEvidenceIds).distinct().size ==
            supportingEvidenceIds.size + conflictingEvidenceIds.size) {
            "candidate evidence references must be unique"
        }
        require((supportingEvidenceIds + conflictingEvidenceIds).all {
            it.isNotBlank() && it.length <= TypedEvidenceRecord.MAX_ID_CHARS
        })
    }

    companion object {
        const val MAX_SUMMARY_CHARS = 320
        const val MAX_EVIDENCE_REFS = 16
    }
}

data class ANS100Decision(
    val turnId: String,
    val topologyVersion: ANS100TopologyVersion,
    val status: ANS100DecisionStatus,
    val decisionProducer: ANS100DecisionProducer = ANS100DecisionProducer.CORE_POLICY_V1,
    val candidates: List<ANS100Candidate>,
    val selectedCandidateId: String? = null,
    /** Approved workspace records selected through observed ANS-100 evidence propagation. */
    val selectedMemoryIds: List<String> = emptyList(),
    val abstentionReason: String? = null,
    val uncertainty: Set<ANS100UncertaintyKind> = emptySet(),
    val missingEvidence: List<String> = emptyList(),
    val responseGoal: String,
    val responseConstraints: List<String> = emptyList(),
    val activePopulationIds: List<String> = emptyList(),
    val processedEventCount: Int = 0,
    val computeBudgetExhausted: Boolean = false,
    /** This V1 contract has no calibrated neural confidence. */
    val calibrationStatus: String = "UNCALIBRATED",
    val schema: String = SCHEMA_V1,
) {
    init {
        require(schema == SCHEMA_V1)
        require(turnId.isNotBlank() && turnId.length <= TypedEvidenceRecord.MAX_ID_CHARS)
        require(candidates.size <= MAX_CANDIDATES)
        require(candidates.map { it.candidateId }.distinct().size == candidates.size)
        require(selectedMemoryIds.size <= MAX_SELECTED_MEMORIES)
        require(selectedMemoryIds.distinct().size == selectedMemoryIds.size)
        require(selectedMemoryIds.all { it.isNotBlank() && it.length <= TypedEvidenceRecord.MAX_PROVENANCE_CHARS })
        require(responseGoal.isNotBlank() && responseGoal.length <= MAX_TEXT_CHARS)
        require(responseConstraints.size <= MAX_CONSTRAINTS)
        require(responseConstraints.all { it.isNotBlank() && it.length <= MAX_TEXT_CHARS })
        require(missingEvidence.size <= MAX_CONSTRAINTS)
        require(missingEvidence.all { it.isNotBlank() && it.length <= MAX_TEXT_CHARS })
        require(activePopulationIds.size <= MAX_POPULATIONS)
        require(activePopulationIds.distinct().size == activePopulationIds.size)
        require(activePopulationIds.all { it.matches(Regex("^[a-z0-9_]{1,40}$")) })
        require(processedEventCount >= 0)
        require(calibrationStatus == "UNCALIBRATED") {
            "calibration must not be claimed by this V1 contract"
        }
        when (status) {
            ANS100DecisionStatus.SELECTED -> {
                require(selectedCandidateId != null)
                require(candidates.any { it.candidateId == selectedCandidateId })
                require(abstentionReason == null)
            }
            ANS100DecisionStatus.NEEDS_CLARIFICATION -> {
                require(selectedCandidateId == null)
                require(!abstentionReason.isNullOrBlank())
            }
            ANS100DecisionStatus.ABSTAINED -> {
                require(selectedCandidateId == null)
                require(!abstentionReason.isNullOrBlank())
            }
        }
        if (computeBudgetExhausted) require(ANS100UncertaintyKind.BUDGET_EXHAUSTED in uncertainty)
        if (selectedMemoryIds.isNotEmpty()) {
            require(status == ANS100DecisionStatus.SELECTED &&
                selectedCandidateId == ANS100CandidateSlotContract.Slot.ANSWER.candidateId) {
                "memory selection is only valid for a selected answer route"
            }
        }
    }

    fun validateAgainst(evidence: TypedEvidenceBundle) {
        require(evidence.turnId == turnId) { "decision and evidence must belong to the same turn" }
        val validIds = evidence.records.map { it.recordId }.toSet()
        val approvedMemoryRecords = evidence.records.filter {
            it.feature == EvidenceFeature.APPROVED_MEMORY_REFERENCE &&
                it.source == EvidenceSourceKind.APPROVED_MEMORY &&
                it.status == EvidenceStatus.USER_APPROVED_REFERENCE &&
                it.value is EvidenceValue.Reference
        }
        val approvedMemoryIds = approvedMemoryRecords.mapNotNull {
            (it.value as? EvidenceValue.Reference)?.value
        }.toSet()
        require(selectedMemoryIds.all { it in approvedMemoryIds }) {
            "selected memories must reference approved evidence from this turn"
        }
        val selectedMemoryRecordIds = approvedMemoryRecords.filter {
            (it.value as? EvidenceValue.Reference)?.value in selectedMemoryIds
        }.map { it.recordId }.toSet()
        val answerCandidate = candidates.firstOrNull {
            it.candidateId == ANS100CandidateSlotContract.Slot.ANSWER.candidateId
        }
        require(selectedMemoryRecordIds.all { it in answerCandidate?.supportingEvidenceIds.orEmpty() }) {
            "selected memory references must be attached to the answer candidate evidence"
        }
        candidates.forEach { candidate ->
            require((candidate.supportingEvidenceIds + candidate.conflictingEvidenceIds).all { it in validIds }) {
                "candidate references unknown evidence"
            }
        }
    }

    fun toModelContext(): String = buildString {
        appendLine("ANS-100 DECISION $schema")
        appendLine("Статус: $status; producer: $decisionProducer; топология: $topologyVersion; калибровка: $calibrationStatus.")
        appendLine("Цель ответа: $responseGoal")
        if (selectedCandidateId != null) {
            val selected = candidates.first { it.candidateId == selectedCandidateId }
            appendLine("Выбранный кандидат: ${selected.candidateId} — ${selected.summary}")
        }
        if (selectedMemoryIds.isNotEmpty()) {
            appendLine("Одобренные записи памяти, отобранные по реально активированным связям ANS-100: ${selectedMemoryIds.joinToString(",")}")
        }
        candidates.forEach { candidate ->
            appendLine("Кандидат ${candidate.candidateId}: ${candidate.summary}; " +
                "поддержка=${candidate.supportingEvidenceIds.joinToString(",")}; " +
                "противоречия=${candidate.conflictingEvidenceIds.joinToString(",")}; " +
                "activation=${"%.3f".format(java.util.Locale.ROOT, candidate.activation)} (не вероятность).")
        }
        if (abstentionReason != null) appendLine("Причина уточнения/отказа: $abstentionReason")
        if (uncertainty.isNotEmpty()) appendLine("Неопределённость: ${uncertainty.joinToString(",")}")
        if (missingEvidence.isNotEmpty()) appendLine("Недостающие данные: ${missingEvidence.joinToString("; ")}")
        if (responseConstraints.isNotEmpty()) appendLine("Ограничения ответа: ${responseConstraints.joinToString("; ")}")
        if (activePopulationIds.isNotEmpty()) appendLine("Активные группы: ${activePopulationIds.joinToString(",")}")
        appendLine("Событий обработано: $processedEventCount; бюджет исчерпан: $computeBudgetExhausted.")
        append("Это структурированное решение-контракт, не доказательство истинности. " +
            "Не превращай эвристики или activation в факты/вероятности. " +
            "При нехватке оснований сохрани уточнение или отказ.")
    }

    companion object {
        const val SCHEMA_V1 = "ANS100_DECISION_V1"
        const val MAX_CANDIDATES = 8
        const val MAX_SELECTED_MEMORIES = 4
        const val MAX_CONSTRAINTS = 12
        const val MAX_TEXT_CHARS = 512
        const val MAX_POPULATIONS = 16
    }
}
