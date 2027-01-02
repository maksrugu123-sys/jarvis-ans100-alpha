package org.jarvis.ans100.alpha.data

import java.util.Locale
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64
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
                    if (pairCounts.size >= MAX_PAIR_ASSOCIATIONS) break
                    val key = ordered[leftIndex] to ordered[rightIndex]
                    pairCounts[key] = (pairCounts[key] ?: 0) + 1
                }
            }
        }

        val encodedSnapshot = encodeSnapshot(tokenized.size, conceptCounts, pairCounts)
        require(encodedSnapshot.length <= MAX_SNAPSHOT_CHARS) {
            "concept association snapshot exceeds storage limit"
        }
        documentCount = tokenized.size
        documentFrequency = conceptCounts
        pairFrequency = pairCounts
        return documentCount
    }

    /**
     * Adds supervised documents without discarding earlier associations.
     * Correction pairs are supplied as one document so prompt concepts can
     * become statistical hints for concepts in the corrected answer.
     */
    fun addDocuments(documents: List<String>): Int {
        require(documents.isNotEmpty() && documents.size <= MAX_DOCUMENTS)
        require(documents.all { it.isNotBlank() && it.length <= MAX_DOCUMENT_CHARS })
        val tokenized = documents.map { document ->
            TOKEN_PATTERN.findAll(normalize(document))
                .map { it.value }
                .filter { it.length >= MIN_CONCEPT_LENGTH }
                .distinct()
                .take(MAX_CONCEPTS_PER_DOCUMENT)
                .toSet()
        }.filter { it.isNotEmpty() }
        require(tokenized.isNotEmpty()) { "documents contain no usable concepts" }

        // A full association corpus must not block decoder fine-tuning.
        // Accept only the remaining document slots; return zero when full.
        val availableDocumentSlots = (MAX_DOCUMENTS - documentCount).coerceAtLeast(0)
        if (availableDocumentSlots == 0) return 0
        val acceptedDocuments = tokenized.take(availableDocumentSlots)

        val concepts = documentFrequency.toMutableMap()
        val pairs = pairFrequency.toMutableMap()
        acceptedDocuments.forEach { terms ->
            terms.forEach { term -> concepts[term] = (concepts[term] ?: 0) + 1 }
            val ordered = terms.sorted()
            for (leftIndex in ordered.indices) {
                for (rightIndex in leftIndex + 1 until ordered.size) {
                    if (pairs.size >= MAX_PAIR_ASSOCIATIONS) break
                    val key = ordered[leftIndex] to ordered[rightIndex]
                    pairs[key] = (pairs[key] ?: 0) + 1
                }
            }
        }
        val candidateDocumentCount = documentCount + acceptedDocuments.size
        val encodedSnapshot = encodeSnapshot(candidateDocumentCount, concepts, pairs)
        // Keep the last valid association checkpoint intact if this addition
        // would exceed the limit accepted by restoreSnapshot().
        if (encodedSnapshot.length > MAX_SNAPSHOT_CHARS) return 0
        documentCount = candidateDocumentCount
        documentFrequency = concepts
        pairFrequency = pairs
        return acceptedDocuments.size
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


    /** Exports only a snapshot that the restore path is guaranteed to accept. */
    fun exportSnapshot(): String =
        encodeSnapshot(documentCount, documentFrequency, pairFrequency).also {
            require(it.length <= MAX_SNAPSHOT_CHARS) {
                "concept association snapshot exceeds storage limit"
            }
        }

    private fun encodeSnapshot(
        documents: Int,
        concepts: Map<String, Int>,
        pairs: Map<Pair<String, String>, Int>,
    ): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(SNAPSHOT_MAGIC)
            output.writeInt(documents)
            output.writeInt(concepts.size)
            concepts.toSortedMap().forEach { (concept, count) ->
                output.writeUTF(concept)
                output.writeInt(count)
            }
            output.writeInt(pairs.size)
            pairs.toSortedMap(compareBy<Pair<String, String>>({ it.first }, { it.second }))
                .forEach { (pair, count) ->
                    output.writeUTF(pair.first)
                    output.writeUTF(pair.second)
                    output.writeInt(count)
                }
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())
    }

    /** Restores only complete, bounded statistics; invalid data never partially mutates this learner. */
    fun restoreSnapshot(encoded: String) {
        require(encoded.isNotBlank() && encoded.length <= MAX_SNAPSHOT_CHARS)
        val decoded = Base64.getUrlDecoder().decode(encoded)
        DataInputStream(ByteArrayInputStream(decoded)).use { input ->
            require(input.readInt() == SNAPSHOT_MAGIC)
            val restoredDocuments = input.readInt()
            require(restoredDocuments in 0..MAX_DOCUMENTS)
            val conceptCount = input.readInt()
            require(conceptCount in 0..MAX_DOCUMENTS * MAX_CONCEPTS_PER_DOCUMENT)
            val concepts = LinkedHashMap<String, Int>()
            repeat(conceptCount) {
                val concept = input.readUTF()
                val count = input.readInt()
                require(concept.isNotBlank() && concept.length <= MAX_CONCEPT_CHARS)
                require(count in 1..restoredDocuments)
                require(concepts.put(concept, count) == null)
            }
            val pairCount = input.readInt()
            require(pairCount in 0..MAX_PAIR_ASSOCIATIONS)
            val pairs = LinkedHashMap<Pair<String, String>, Int>()
            repeat(pairCount) {
                val left = input.readUTF()
                val right = input.readUTF()
                val count = input.readInt()
                require(left in concepts && right in concepts && left < right)
                require(count in 1..minOf(concepts.getValue(left), concepts.getValue(right)))
                require(pairs.put(left to right, count) == null)
            }
            require(input.available() == 0)
            documentCount = restoredDocuments
            documentFrequency = concepts
            pairFrequency = pairs
        }
    }

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е')

    private companion object {
        const val MAX_DOCUMENTS = 4_096
        const val MAX_PAIR_ASSOCIATIONS = 262_144
        const val MAX_CONCEPT_CHARS = 128
        const val MAX_SNAPSHOT_CHARS = 4 * 1024 * 1024
        const val SNAPSHOT_MAGIC = 0x414E4341
        const val MAX_DOCUMENT_CHARS = 8_000
        const val MAX_CONCEPTS_PER_DOCUMENT = 128
        const val MIN_CONCEPT_LENGTH = 2
        const val DEFAULT_RESULT_LIMIT = 8
        const val MAX_RESULT_LIMIT = 32
        val TOKEN_PATTERN = Regex("[\\p{L}\\p{N}]+")
    }
}
