package org.jarvis.ans100.alpha.data

import java.security.MessageDigest
import java.util.Locale

/**
 * Independent verifier for a finite, explicitly declared benchmark catalogue.
 * It checks submitted answers against a separate deterministic reference audit.
 * This is not a verifier for arbitrary real-world tasks.
 */
class ANS100ControlledBenchmarkVerifier(
    cases: Collection<BenchmarkCase>,
    private val adapter: ANS100StructuredBenchmarkInputAdapter = ANS100StructuredBenchmarkInputAdapter(),
    private val evidenceVerifier: ANS100StructuredEvidenceVerifier = ANS100StructuredEvidenceVerifier(),
) : ANS100TransferOutcomeAttribution.IndependentVerifier {
    data class BenchmarkCase(val caseId: String, val structuredInput: String)
    private data class TrustedCase(val evidenceRef: String, val expectedAnswer: String)
    private val trustedCases: Map<String, TrustedCase>

    init {
        require(cases.isNotEmpty() && cases.size <= MAX_CASES)
        val built = LinkedHashMap<String, TrustedCase>()
        cases.forEach { item ->
            require(item.caseId.matches(CASE_ID_PATTERN) && item.caseId !in built)
            val parsed = adapter.createBatch("benchmark-${item.caseId}", item.structuredInput, 1L)
            val expected = evidenceVerifier.verify(parsed).answer
            val ref = "benchmark:${item.caseId}:${sha256(item.structuredInput)}"
            built[item.caseId] = TrustedCase(ref, expected)
        }
        trustedCases = built.toMap()
    }

    override fun verify(
        outcome: ANS100TransferOutcomeAttribution.RawTaskOutcome,
    ): ANS100TransferOutcomeAttribution.VerifiedTaskOutcome? {
        val parts = outcome.evidenceRef.split(':')
        if (parts.size != 3 || parts[0] != "benchmark") return null
        val trusted = trustedCases[parts[1]] ?: return null
        if (trusted.evidenceRef != outcome.evidenceRef) return null
        val observed = normalizeAnswer(outcome.observedAnswer)
        if (observed.isEmpty()) return null
        val reward = if (observed == trusted.expectedAnswer) 1.0 else -1.0
        if (outcome.reward != reward) return null
        return ANS100TransferOutcomeAttribution.VerifiedTaskOutcome(
            taskId = outcome.taskId,
            evidenceRef = trusted.evidenceRef,
            reward = reward,
            verifierId = VERIFIER_ID,
        )
    }

    fun evidenceRefFor(caseId: String): String? = trustedCases[caseId]?.evidenceRef
    fun expectedAnswerFor(caseId: String): String? = trustedCases[caseId]?.expectedAnswer

    private fun normalizeAnswer(value: String): String =
        value.trim().uppercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        const val MAX_CASES = 256
        const val VERIFIER_ID = "ans100-controlled-benchmark-v1"
        private val CASE_ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")
    }
}
