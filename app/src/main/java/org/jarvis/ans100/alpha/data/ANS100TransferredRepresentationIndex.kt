package org.jarvis.ans100.alpha.data

import kotlin.math.sqrt

/**
 * Target-side consumer for approved cross-task representation proposals.
 *
 * The index stores bounded vectors for later similarity retrieval. It does
 * not update neural weights or treat a nearest neighbour as a verified fact.
 * Callers must still validate retrieved evidence before using it as a label.
 */
class ANS100TransferredRepresentationIndex(
    private val targetDomain: ANS100AdaptiveLearningCycle.TaskDomain,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    initialCandidates: Collection<ANS100CrossTaskRepresentationBridge.TransferCandidate> = emptyList(),
    private val onChanged: (List<ANS100CrossTaskRepresentationBridge.TransferCandidate>) -> Unit = {},
) {
    data class Match(
        val candidate: ANS100CrossTaskRepresentationBridge.TransferCandidate,
        val cosineSimilarity: Double,
    )

    private val entries = LinkedHashMap<String, ANS100CrossTaskRepresentationBridge.TransferCandidate>()

    init {
        require(maxEntries in 1..MAX_ENTRIES)
        require(targetDomain != ANS100AdaptiveLearningCycle.TaskDomain.OTHER)
        initialCandidates.toList().takeLast(maxEntries).forEach { candidate ->
            validateCandidate(candidate)
            if (candidate.representationId !in entries) {
                entries[candidate.representationId] = candidate.copy(values = candidate.values.toList())
            }
        }
    }

    /** Accepts only a candidate already approved by ANS100CrossTaskRepresentationBridge. */
    @Synchronized
    fun accept(candidate: ANS100CrossTaskRepresentationBridge.TransferCandidate): Boolean {
        validateCandidate(candidate)
        val key = candidate.representationId
        if (key in entries) return false
        val previous = LinkedHashMap(entries)
        entries[key] = candidate.copy(values = candidate.values.toList())
        while (entries.size > maxEntries) entries.remove(entries.keys.first())
        try {
            onChanged(snapshot())
        } catch (error: Exception) {
            entries.clear()
            entries.putAll(previous)
            throw error
        }
        return true
    }

    /**
     * Retrieves the closest transferred features for a new task input.
     * Similarity is a lexical-feature score, not semantic confidence.
     */
    @Synchronized
    fun findNearest(
        query: List<Double>,
        limit: Int = DEFAULT_QUERY_LIMIT,
        minimumSimilarity: Double = 0.0,
    ): List<Match> {
        require(query.size == ANS100SharedRepresentationEncoder.DIMENSIONS)
        require(query.all { it.isFinite() && it in -1.0..1.0 })
        require(limit in 1..MAX_QUERY_LIMIT)
        require(minimumSimilarity.isFinite() && minimumSimilarity in -1.0..1.0)
        val queryNorm = sqrt(query.sumOf { it * it })
        if (queryNorm == 0.0) return emptyList()

        return entries.values.mapNotNull { candidate ->
            val candidateNorm = sqrt(candidate.values.sumOf { it * it })
            if (candidateNorm == 0.0) return@mapNotNull null
            val dot = query.indices.sumOf { index -> query[index] * candidate.values[index] }
            val similarity = (dot / (queryNorm * candidateNorm)).coerceIn(-1.0, 1.0)
            if (similarity < minimumSimilarity) null else Match(candidate, similarity)
        }.sortedWith(
            compareByDescending<Match> { it.cosineSimilarity }
                .thenBy { it.candidate.representationId },
        ).take(limit)
    }

    @Synchronized
    fun snapshot(): List<ANS100CrossTaskRepresentationBridge.TransferCandidate> =
        entries.values.map { it.copy(values = it.values.toList()) }

    @Synchronized
    fun size(): Int = entries.size

    private fun validateCandidate(candidate: ANS100CrossTaskRepresentationBridge.TransferCandidate) {
        require(candidate.representationId.matches(ID_PATTERN)) { "invalid representation ID" }
        require(candidate.targetDomain == targetDomain) { "transfer candidate targets another domain" }
        require(candidate.sourceDomain != candidate.targetDomain) { "same-domain values are not cross-task transfers" }
        require(
            candidate.source == ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION ||
                candidate.source == ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME,
        ) { "untrusted provenance cannot enter the target index" }
        require(candidate.spaceId == ANS100SharedRepresentationEncoder.SPACE_ID) {
            "unsupported shared representation space"
        }
        require(candidate.values.size == ANS100SharedRepresentationEncoder.DIMENSIONS)
        require(candidate.content.isNotBlank() &&
            candidate.content.length <= ANS100CrossTaskRepresentationBridge.MAX_CONTENT_CHARS &&
            candidate.content.none { it == '\u0000' })
        require(candidate.values.all { it.isFinite() && it in -1.0..1.0 })
        require(candidate.quality.isFinite() && candidate.quality in MIN_QUALITY..1.0)
        require(candidate.evidenceRef.isNotBlank() && candidate.evidenceRef.length <= 128)
    }

    companion object {
        private val ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")
        const val DEFAULT_MAX_ENTRIES = 256
        const val MAX_ENTRIES = 2_048
        const val DEFAULT_QUERY_LIMIT = 3
        const val MAX_QUERY_LIMIT = 16
        const val MIN_QUALITY = 0.75
    }
}
