package org.jarvis.ans100.alpha.data

import java.util.Locale

/**
 * Compares explicit semantic claims from approved memory with claims extracted
 * from the current request. It does not parse arbitrary prose or treat lexical
 * similarity as contradiction; callers must supply role-separated claims.
 */
class ANS100MemorySemanticComparator(
    private val maxClaimsPerSide: Int = MAX_CLAIMS_PER_SIDE,
) {
    enum class Source { APPROVED_MEMORY, CURRENT_USER_REQUEST, GENERATED_RESPONSE, VERIFIED_TOOL }
    enum class Polarity { AFFIRMED, DENIED }

    data class Claim(
        val subject: String,
        val predicate: String,
        val objectValue: String,
        val source: Source,
        val evidenceRef: String,
        val polarity: Polarity = Polarity.AFFIRMED,
    ) {
        init {
            require(subject.isNotBlank() && subject.length <= MAX_TERM_CHARS)
            require(predicate.isNotBlank() && predicate.length <= MAX_TERM_CHARS)
            require(objectValue.isNotBlank() && objectValue.length <= MAX_TERM_CHARS)
            require(evidenceRef.isNotBlank() && evidenceRef.length <= MAX_EVIDENCE_REF_CHARS)
        }
    }

    enum class ConflictKind { OPPOSITE_POLARITY, EXCLUSIVE_VALUE_MISMATCH }

    data class Conflict(
        val subject: String,
        val predicate: String,
        val memoryObject: String,
        val requestObject: String,
        val kind: ConflictKind,
        val memoryEvidenceRef: String,
        val requestEvidenceRef: String,
    )

    data class Result(
        val conflicts: List<Conflict>,
        val comparedMemoryClaims: Int,
        val comparedRequestClaims: Int,
        val skippedUntrustedClaims: Int,
    ) {
        val hasConflict: Boolean get() = conflicts.isNotEmpty()
    }

    fun compare(
        memoryClaims: List<Claim>,
        requestClaims: List<Claim>,
        exclusivePredicates: Set<String> = emptySet(),
    ): Result {
        require(memoryClaims.size <= maxClaimsPerSide)
        require(requestClaims.size <= maxClaimsPerSide)
        require(exclusivePredicates.size <= MAX_EXCLUSIVE_PREDICATES)

        val safeMemory = memoryClaims.filter { it.source == Source.APPROVED_MEMORY || it.source == Source.VERIFIED_TOOL }
        val safeRequest = requestClaims.filter { it.source == Source.CURRENT_USER_REQUEST || it.source == Source.GENERATED_RESPONSE }
        val skipped = memoryClaims.size - safeMemory.size + requestClaims.size - safeRequest.size
        val exclusive = exclusivePredicates.map(::normalize).toSet()
        val conflicts = LinkedHashMap<String, Conflict>()

        safeMemory.forEach { memory ->
            safeRequest.forEach requestLoop@ { request ->
                if (normalize(memory.subject) != normalize(request.subject) ||
                    normalize(memory.predicate) != normalize(request.predicate)
                ) return@requestLoop

                val sameObject = normalize(memory.objectValue) == normalize(request.objectValue)
                val kind = when {
                    sameObject && memory.polarity != request.polarity -> ConflictKind.OPPOSITE_POLARITY
                    !sameObject && memory.polarity == Polarity.AFFIRMED &&
                        request.polarity == Polarity.AFFIRMED &&
                        normalize(memory.predicate) in exclusive -> ConflictKind.EXCLUSIVE_VALUE_MISMATCH
                    else -> null
                } ?: return@requestLoop

                val conflict = Conflict(
                    subject = memory.subject,
                    predicate = memory.predicate,
                    memoryObject = memory.objectValue,
                    requestObject = request.objectValue,
                    kind = kind,
                    memoryEvidenceRef = memory.evidenceRef,
                    requestEvidenceRef = request.evidenceRef,
                )
                val key = listOf(
                    normalize(conflict.subject), normalize(conflict.predicate),
                    normalize(conflict.memoryObject), normalize(conflict.requestObject),
                    conflict.kind.name, conflict.memoryEvidenceRef, conflict.requestEvidenceRef,
                ).joinToString("|")
                conflicts.putIfAbsent(key, conflict)
            }
        }
        return Result(
            conflicts = conflicts.values.take(MAX_CONFLICTS),
            comparedMemoryClaims = safeMemory.size,
            comparedRequestClaims = safeRequest.size,
            skippedUntrustedClaims = skipped,
        )
    }

    private fun normalize(value: String): String = value.lowercase(Locale.ROOT)
        .replace('ё', 'е')
        .trim()
        .replace(Regex("\\s+"), " ")

    companion object {
        const val MAX_CLAIMS_PER_SIDE = 128
        const val MAX_TERM_CHARS = 160
        const val MAX_EVIDENCE_REF_CHARS = 320
        const val MAX_EXCLUSIVE_PREDICATES = 64
        const val MAX_CONFLICTS = 32
    }
}
