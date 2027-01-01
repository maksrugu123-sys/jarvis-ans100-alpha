package org.jarvis.ans100.alpha.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64
import java.util.Locale

/**
 * Learns explicit subject-relation-object facts supplied by trusted training data.
 * It never infers factual relations from co-occurrence.
 */
class ANS100ConceptRelationLearner {
    data class RelationExample(val subject: String, val relation: String, val objectValue: String)
    data class LearnedRelation(val subject: String, val relation: String, val objectValue: String, val support: Int)

    private val frequencies = LinkedHashMap<Triple<String, String, String>, Int>()

    val relationCount: Int get() = frequencies.size
    val isTrained: Boolean get() = frequencies.isNotEmpty()

    /** Replaces the relation table atomically after validating every supplied triple. */
    fun train(examples: List<RelationExample>): Int {
        require(examples.isNotEmpty() && examples.size <= MAX_EXAMPLES)
        val candidate = LinkedHashMap<Triple<String, String, String>, Int>()
        examples.forEach { example ->
            val subject = normalize(example.subject)
            val relation = normalize(example.relation)
            val objectValue = normalize(example.objectValue)
            require(subject.isNotBlank() && relation.isNotBlank() && objectValue.isNotBlank())
            require(subject.length <= MAX_TERM_CHARS && relation.length <= MAX_TERM_CHARS &&
                objectValue.length <= MAX_TERM_CHARS)
            val key = Triple(subject, relation, objectValue)
            candidate[key] = (candidate[key] ?: 0) + 1
        }
        require(candidate.size <= MAX_RELATIONS)
        frequencies.clear()
        frequencies.putAll(candidate)
        return frequencies.size
    }

    /** Exact normalized subject/relation lookup; returns only explicitly trained triples. */
    fun find(subject: String, relation: String? = null, limit: Int = DEFAULT_LIMIT): List<LearnedRelation> {
        require(limit in 1..MAX_LIMIT)
        val normalizedSubject = normalize(subject)
        require(normalizedSubject.isNotBlank() && normalizedSubject.length <= MAX_TERM_CHARS)
        val normalizedRelation = relation?.let(::normalize)
        if (normalizedRelation != null) {
            require(normalizedRelation.isNotBlank() && normalizedRelation.length <= MAX_TERM_CHARS)
        }
        return frequencies.entries.asSequence()
            .filter { (key, _) -> key.first == normalizedSubject &&
                (normalizedRelation == null || key.second == normalizedRelation) }
            .sortedWith(compareByDescending<Map.Entry<Triple<String, String, String>, Int>> { it.value }
                .thenBy { it.key.second }.thenBy { it.key.third })
            .take(limit)
            .map { (key, support) -> LearnedRelation(key.first, key.second, key.third, support) }
            .toList()
    }

    /** Exports bounded explicit relations for durable model storage. */
    fun exportSnapshot(): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(SNAPSHOT_MAGIC)
            output.writeInt(frequencies.size)
            frequencies.toSortedMap(compareBy<Triple<String, String, String>>({ it.first }, { it.second }, { it.third }))
                .forEach { (key, support) ->
                    output.writeUTF(key.first)
                    output.writeUTF(key.second)
                    output.writeUTF(key.third)
                    output.writeInt(support)
                }
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())
    }

    /** Validates the complete snapshot before replacing current state. */
    fun restoreSnapshot(encoded: String) {
        require(encoded.isNotBlank() && encoded.length <= MAX_SNAPSHOT_CHARS)
        val decoded = Base64.getUrlDecoder().decode(encoded)
        val candidate = LinkedHashMap<Triple<String, String, String>, Int>()
        DataInputStream(ByteArrayInputStream(decoded)).use { input ->
            require(input.readInt() == SNAPSHOT_MAGIC)
            val count = input.readInt()
            require(count in 0..MAX_RELATIONS)
            repeat(count) {
                val subject = input.readUTF()
                val relation = input.readUTF()
                val objectValue = input.readUTF()
                val support = input.readInt()
                require(subject.isNotBlank() && relation.isNotBlank() && objectValue.isNotBlank())
                require(subject.length <= MAX_TERM_CHARS && relation.length <= MAX_TERM_CHARS &&
                    objectValue.length <= MAX_TERM_CHARS && support in 1..MAX_EXAMPLES)
                require(candidate.put(Triple(subject, relation, objectValue), support) == null)
            }
            require(input.available() == 0)
        }
        frequencies.clear()
        frequencies.putAll(candidate)
    }

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е').replace(Regex("\\s+"), " ").trim()

    private companion object {
        const val SNAPSHOT_MAGIC = 0x414E4352
        const val MAX_EXAMPLES = 16_384
        const val MAX_RELATIONS = 8_192
        const val MAX_TERM_CHARS = 256
        const val MAX_SNAPSHOT_CHARS = 2 * 1024 * 1024
        const val DEFAULT_LIMIT = 8
        const val MAX_LIMIT = 32
    }
}
