package org.jarvis.ans100.alpha.data

/**
 * Ranks approved-memory candidates only from observed ANS-100 propagation.
 * The score is a structural association count, not semantic relevance,
 * truth, confidence, or probability.
 */
class ANS100MemoryEvidenceSelector {
    data class Signal(
        val record: TypedEvidenceRecord,
        val propagatedTargetNeuronIds: Set<Int>,
    )

    data class RankedMemory(
        val record: TypedEvidenceRecord,
        val propagationScore: Int,
    )

    data class Selection(
        val ranked: List<RankedMemory>,
        val selected: List<TypedEvidenceRecord>,
        val tiedAtTop: Boolean,
    )

    fun select(signals: List<Signal>, limit: Int = ANS100Decision.MAX_SELECTED_MEMORIES): Selection {
        require(limit in 1..ANS100Decision.MAX_SELECTED_MEMORIES)
        require(signals.size <= TypedEvidenceBundle.MAX_RECORDS_PER_TURN)
        require(signals.map { it.record.recordId }.distinct().size == signals.size)
        val references = signals.mapNotNull {
            (it.record.value as? EvidenceValue.Reference)?.value
        }
        require(references.distinct().size == references.size) {
            "approved memory references must be unique"
        }
        require(signals.all {
            it.record.feature == EvidenceFeature.APPROVED_MEMORY_REFERENCE &&
                it.record.source == EvidenceSourceKind.APPROVED_MEMORY &&
                it.record.status == EvidenceStatus.USER_APPROVED_REFERENCE &&
                it.record.value is EvidenceValue.Reference &&
                it.record.activation > 0.0 &&
                it.propagatedTargetNeuronIds.all { neuronId ->
                    neuronId in 0 until AndroidHybridTopologyV2.NEURON_COUNT
                }
        })

        val ranked = signals
            .map { RankedMemory(it.record, it.propagatedTargetNeuronIds.size) }
            .filter { it.propagationScore > 0 }
            .sortedWith(
                compareByDescending<RankedMemory> { it.propagationScore }
                    .thenBy { it.record.recordId },
            )
        val topScore = ranked.firstOrNull()?.propagationScore ?: 0
        val top = ranked.filter { it.propagationScore == topScore }
        val tied = topScore > 0 && top.size > 1
        // Preserve the C59 safety rule: an ambiguous strongest signal selects nothing.
        val selected = if (topScore > 0 && !tied) ranked.take(limit).map { it.record } else emptyList()
        return Selection(ranked = ranked, selected = selected, tiedAtTop = tied)
    }
}
