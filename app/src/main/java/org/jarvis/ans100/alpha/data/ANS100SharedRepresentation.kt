package org.jarvis.ans100.alpha.data

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlin.math.sqrt

/**
 * A versioned common lexical feature space shared by ANS task domains.
 *
 * V1 uses deterministic signed feature hashing (unigrams, adjacent-token
 * bigrams and character trigrams). It is a common input representation, not
 * a learned embedding and not evidence that two concepts are semantically
 * equivalent. Feedback provenance remains attached to every representation.
 */
data class ANS100SharedRepresentation(
    val id: String,
    val sourceDomain: ANS100AdaptiveLearningCycle.TaskDomain,
    val spaceId: String,
    val values: List<Double>,
    /** Original approved/corrected text carried for target-side contextual retrieval. */
    val content: String,
    /** Encoding integrity/coverage only; never a truth probability. */
    val quality: Double,
    val source: ANS100AdaptiveLearningCycle.EvidenceSource,
    val evidenceRef: String,
) {
    init {
        require(id.matches(ID_PATTERN))
        require(spaceId == ANS100SharedRepresentationEncoder.SPACE_ID)
        require(values.size == ANS100SharedRepresentationEncoder.DIMENSIONS)
        require(content.isNotBlank() && content.length <= ANS100SharedRepresentationEncoder.MAX_INPUT_CHARS)
        require(content.none { it == '\u0000' })
        require(values.all { it.isFinite() && it in -1.0..1.0 })
        require(quality.isFinite() && quality in 0.0..1.0)
        require(evidenceRef.isNotBlank() && evidenceRef.length <= MAX_EVIDENCE_REF_CHARS)
    }

    fun toTransferRepresentation() = ANS100CrossTaskRepresentationBridge.Representation(
        id = id,
        sourceDomain = sourceDomain,
        spaceId = spaceId,
        values = values.toList(),
        content = content,
        quality = quality,
        source = source,
        evidenceRef = evidenceRef,
    )

    companion object {
        const val MAX_EVIDENCE_REF_CHARS = 128
        private val ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")
    }
}

object ANS100SharedRepresentationEncoder {
    const val SPACE_ID = "ans100.lexical-hash.v1.64"
    const val DIMENSIONS = 64
    const val MAX_INPUT_CHARS = 4_000

    private val tokenPattern = Regex("[\\p{L}\\p{N}]+")
    private const val UNIGRAM_WEIGHT = 1.0
    private const val BIGRAM_WEIGHT = 0.7
    private const val TRIGRAM_WEIGHT = 0.35

    fun encode(
        text: String,
        sourceDomain: ANS100AdaptiveLearningCycle.TaskDomain,
        source: ANS100AdaptiveLearningCycle.EvidenceSource,
        evidenceRef: String,
    ): ANS100SharedRepresentation {
        require(text.isNotBlank() && text.length <= MAX_INPUT_CHARS)
        require(text.none { it == '\u0000' })
        require(evidenceRef.isNotBlank() &&
            evidenceRef.length <= ANS100SharedRepresentation.MAX_EVIDENCE_REF_CHARS)

        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
        val tokens = tokenPattern.findAll(normalized).map { it.value }.toList()
        require(tokens.isNotEmpty()) { "input contains no letters or digits" }

        val vector = DoubleArray(DIMENSIONS)
        tokens.forEach { addFeature(vector, "u:$it", UNIGRAM_WEIGHT) }
        tokens.zipWithNext().forEach { (left, right) ->
            addFeature(vector, "b:$left|$right", BIGRAM_WEIGHT)
        }
        tokens.forEach { token ->
            if (token.length >= 3) {
                token.windowed(3).forEach { trigram ->
                    addFeature(vector, "c:$trigram", TRIGRAM_WEIGHT)
                }
            }
        }

        val norm = sqrt(vector.sumOf { it * it })
        require(norm.isFinite() && norm > 0.0)
        val normalizedVector = vector.map { (it / norm).coerceIn(-1.0, 1.0) }
        val idMaterial = "$SPACE_ID|$sourceDomain|$evidenceRef|$normalized"
        val id = "shared-" + sha256(idMaterial).take(32)

        return ANS100SharedRepresentation(
            id = id,
            sourceDomain = sourceDomain,
            spaceId = SPACE_ID,
            values = normalizedVector,
            content = text.trim(),
            quality = 1.0,
            source = source,
            evidenceRef = evidenceRef,
        )
    }

    private fun addFeature(vector: DoubleArray, feature: String, weight: Double) {
        val hash = feature.hashCode()
        val index = (hash and Int.MAX_VALUE) % DIMENSIONS
        val signedWeight = if (hash < 0) -weight else weight
        vector[index] += signedWeight
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/** Domain adapters deliberately encode task text into one versioned space. */
fun ANS100TrainableLanguageModule.toSharedRepresentation(
    text: String,
    source: ANS100AdaptiveLearningCycle.EvidenceSource,
    evidenceRef: String,
): ANS100SharedRepresentation = ANS100SharedRepresentationEncoder.encode(
    text, ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE, source, evidenceRef,
)

fun ANS100NeuralAssociationDecoder.Candidate.toSharedRepresentation(
    source: ANS100AdaptiveLearningCycle.EvidenceSource,
    evidenceRef: String,
): ANS100SharedRepresentation = ANS100SharedRepresentationEncoder.encode(
    "$firstLabel $secondLabel",
    ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION,
    source,
    evidenceRef,
)

fun ANS100Decision.toSharedRepresentation(
    source: ANS100AdaptiveLearningCycle.EvidenceSource,
    evidenceRef: String,
): ANS100SharedRepresentation = ANS100SharedRepresentationEncoder.encode(
    buildString {
        append(responseGoal)
        candidates.forEach { append(' ').append(it.summary) }
    },
    ANS100AdaptiveLearningCycle.TaskDomain.DECISION,
    source,
    evidenceRef,
)
