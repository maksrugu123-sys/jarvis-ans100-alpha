package org.jarvis.ans100.alpha.data

/**
 * Validates whether a learned representation may be offered to another task
 * domain. It does not update a target learner: that requires a domain adapter
 * and target-side validation before any weights or memory are changed.
 */
class ANS100CrossTaskRepresentationBridge(
    private val maxRememberedTransfers: Int = DEFAULT_MAX_REMEMBERED_TRANSFERS,
) {
    data class Representation(
        val id: String,
        val sourceDomain: ANS100AdaptiveLearningCycle.TaskDomain,
        val spaceId: String,
        val values: List<Double>,
        val content: String,
        val quality: Double,
        val source: ANS100AdaptiveLearningCycle.EvidenceSource,
        val evidenceRef: String,
    )

    data class TransferCandidate(
        val representationId: String,
        val sourceDomain: ANS100AdaptiveLearningCycle.TaskDomain,
        val targetDomain: ANS100AdaptiveLearningCycle.TaskDomain,
        val spaceId: String,
        val values: List<Double>,
        val content: String,
        val quality: Double,
        val source: ANS100AdaptiveLearningCycle.EvidenceSource,
        val evidenceRef: String,
    )

    enum class Rejection {
        UNTRUSTED_PROVENANCE,
        SAME_DOMAIN,
        INCOMPATIBLE_REPRESENTATION_SPACE,
        INSUFFICIENT_QUALITY,
        DUPLICATE_TRANSFER,
    }

    data class Result(
        val candidate: TransferCandidate?,
        val rejection: Rejection?,
    ) {
        val accepted: Boolean get() = candidate != null
    }

    private val transferred = LinkedHashSet<String>()

    init {
        require(maxRememberedTransfers in 1..MAX_REMEMBERED_TRANSFERS)
    }

    @Synchronized
    fun propose(
        representation: Representation,
        targetDomain: ANS100AdaptiveLearningCycle.TaskDomain,
        targetSpaceId: String,
        minimumQuality: Double = DEFAULT_MINIMUM_QUALITY,
    ): Result {
        validate(representation)
        require(SPACE_ID_PATTERN.matches(targetSpaceId))
        require(minimumQuality.isFinite() && minimumQuality in 0.0..1.0)

        if (representation.source != ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION &&
            representation.source != ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME
        ) return Result(null, Rejection.UNTRUSTED_PROVENANCE)

        if (representation.sourceDomain == targetDomain) {
            return Result(null, Rejection.SAME_DOMAIN)
        }
        if (representation.spaceId != targetSpaceId) {
            return Result(null, Rejection.INCOMPATIBLE_REPRESENTATION_SPACE)
        }
        if (representation.quality < minimumQuality) {
            return Result(null, Rejection.INSUFFICIENT_QUALITY)
        }

        val transferId = representation.id + "->" + targetDomain.name
        if (transferId in transferred) return Result(null, Rejection.DUPLICATE_TRANSFER)
        transferred += transferId
        while (transferred.size > maxRememberedTransfers) {
            transferred.remove(transferred.first())
        }

        return Result(
            TransferCandidate(
                representationId = representation.id,
                sourceDomain = representation.sourceDomain,
                targetDomain = targetDomain,
                spaceId = representation.spaceId,
                values = representation.values.toList(),
                content = representation.content,
                quality = representation.quality,
                source = representation.source,
                evidenceRef = representation.evidenceRef,
            ),
            null,
        )
    }

    private fun validate(representation: Representation) {
        require(ID_PATTERN.matches(representation.id))
        require(SPACE_ID_PATTERN.matches(representation.spaceId))
        require(representation.values.size in 1..MAX_DIMENSIONS)
        require(representation.content.isNotBlank() && representation.content.length <= MAX_CONTENT_CHARS)
        require(representation.values.all { it.isFinite() && it in -1.0..1.0 })
        require(representation.quality.isFinite() && representation.quality in 0.0..1.0)
        require(representation.evidenceRef.isNotBlank() && representation.evidenceRef.length <= 128)
    }

    companion object {
        const val MAX_DIMENSIONS = 256
        const val MAX_CONTENT_CHARS = 4_000
        const val DEFAULT_MAX_REMEMBERED_TRANSFERS = 512
        const val MAX_REMEMBERED_TRANSFERS = 4_096
        const val DEFAULT_MINIMUM_QUALITY = 0.75
        private val ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")
        private val SPACE_ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,63}$")
    }
}
