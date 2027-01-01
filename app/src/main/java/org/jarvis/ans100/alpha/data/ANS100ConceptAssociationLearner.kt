package org.jarvis.ans100.alpha.data

import java.util.Locale
import kotlin.math.ln

/**
 * Learns lightweight concept associations from supplied examples.
 *
 * Associations are based on document-level co-occurrence and positive pointwise
 * mutual information (PMI). They are statistical links, not definitions,
 * synonyms, causal facts, or proof that two concepts are interchangeable.
 */
class ANS100ConceptAssociationLearner {
    data class Association(
        val concept: String,
        val relatedConcept: String,
        val support: Int,
        val score: Double,
    )

    private var documentCount = 0
    private var documentFrequency: Map<String, Int> = emptyMap()
    private var pairFrequency: Map<Pair<String, String>, Int> = emptyMap()

    val isTrained: Boolean
        get() = documentCount > 0 && pairFrequency.isNotEmpty()

    val conceptCount: Int
        get() = documentFrequency.size

    val associationCount: Int
        get() = pairFrequency.size

    /**
     * Rebuilds the association table from a bounded corpus. Each document
     * contributes at most once to a concept or concept pair.
     */
    fun train(documents: List<String>): Int {
        require(documents.isNotEmpty() && documents.size <= MAX_DOCUMENTS)
        require(documents.all { it.isNotBlank() && it.length <= MAX_DOCUMENT_CHARS })

        val tokenized = documents.map { document ->
            TOKEN_PATTERN.findAll(normalize(document))
                .map { it.value }
                .filter { it.length >= MIN_CONCEPT_LENGTH }
                .toSet()
                .take(MAX_CONCEPTS_PER_DOCUMENT)
                .toSet()
        }.filter { it.isNotEmpty() }
        require(tokenized.isNotEmpty()) { "corpus contains no usable concepts" }

        val conceptCounts = HashMap<String, Int>()
        val pairCounts = HashMap<Pair<String, String>, Int>()
        tokenized.forEach { concepts ->
            concepts.forEach { concept ->
                conceptCounts[concept] = (conceptCounts[concept] ?: 0) + 1
            }
            val ordered = concepts.sorted()
            for (leftIndex in ordered.indices) {
                for (rightIndex in leftIndex + 1 until ordered.size) {
                    val key = ordered[leftIndex] to ordered[rightIndex]
                    pairCounts[key] = (pairCounts[key] ?: 0) + 1
                }
            }
        }

        documentCount = tokenized.size
        documentFrequency = conceptCounts
        pairFrequency = pairCounts
        return documentCount
    }

    /**
     * Returns concepts that co-occur more strongly than expected by chance.
     * Results are ordered by PMI score, then by support and lexical order.
     */
    fun relatedConcepts(concept: String, limit: Int = DEFAULT_RESULT_LIMIT): List<Association> {
        require(limit in 1..MAX_RESULT_LIMIT)
        val normalized = normalize(concept).trim()
        require(normalized.isNotEmpty() && !normalized.contains(' '))
        if (!isTrained || normalized !in documentFrequency) return emptyList()

        val sourceFrequency = documentFrequency.getValue(normalized)
        return pairFrequency.mapNotNull { (pair, support) ->
            val related = when (normalized) {
                pair.first -> pair.second
                pair.second -> pair.first
                else -> return@mapNotNull null
            }
            val relatedFrequency = documentFrequency[related] ?: return@mapNotNull null
            val pmi = ln(
                support.toDouble() * documentCount /
                    (sourceFrequency.toDouble() * relatedFrequency),
            )
            if (pmi <= 0.0) null else Association(normalized, related, support, pmi)
        }.sortedWith(
            compareByDescending<Association> { it.score }
                .thenByDescending { it.support }
                .thenBy { it.relatedConcept },
        ).take(limit)
    }

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е')

    private companion object {
        const val MAX_DOCUMENTS = 4_096
        const val MAX_DOCUMENT_CHARS = 8_000
        const val MAX_CONCEPTS_PER_DOCUMENT = 128
        const val MIN_CONCEPT_LENGTH = 2
        const val DEFAULT_RESULT_LIMIT = 8
        const val MAX_RESULT_LIMIT = 32
        val TOKEN_PATTERN = Regex("[\\p{L}\\p{N}]+")
    }
}
