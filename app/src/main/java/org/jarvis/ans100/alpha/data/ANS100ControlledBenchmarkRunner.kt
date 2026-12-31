package org.jarvis.ans100.alpha.data

import java.security.MessageDigest
import java.util.UUID

/**
 * Executes a small trusted catalogue against the production JARVIS response engine.
 * The oracle is used only after generation; it is never included in the prompt.
 */
class ANS100ControlledBenchmarkRunner(
    cases: Collection<ANS100ControlledBenchmarkVerifier.BenchmarkCase>,
    private val verifier: ANS100ControlledBenchmarkVerifier,
    private val generate: (taskId: String, prompt: String) -> TaskScopedGeneration,
    private val recordVerifiedOutcome: (
        ANS100TransferOutcomeAttribution.RawTaskOutcome,
        ANS100TransferOutcomeAttribution.IndependentVerifier,
    ) -> Boolean,
) {
    data class CaseResult(
        val caseId: String,
        val expectedAnswer: String,
        val rawAnswer: String,
        val canonicalAnswer: String?,
        val passed: Boolean,
        val transferredExampleCount: Int,
        val attributionBound: Boolean,
        val feedbackRecorded: Boolean,
        val error: String? = null,
    )

    data class Report(
        val runId: String,
        val results: List<CaseResult>,
    ) {
        val passedCount: Int get() = results.count { it.passed }
        val totalCount: Int get() = results.size
        val feedbackCount: Int get() = results.count { it.feedbackRecorded }

        fun toDisplayText(): String = buildString {
            append("Контрольный запуск ").append(runId.take(8)).append(": ")
            append(passedCount).append('/').append(totalCount).append(" точных совпадений. ")
            append("Подтверждённая обратная связь по перенесённым примерам: ")
                .append(feedbackCount).append(".")
            results.forEach { item ->
                append("\n").append(item.caseId).append(": ")
                append(item.canonicalAnswer ?: "ответ не прошёл строгий формат")
                append(" / эталон ").append(item.expectedAnswer)
                append(if (item.passed) " — PASS" else " — FAIL")
                if (item.error != null) append(" (").append(item.error).append(')')
                if (item.transferredExampleCount > 0) {
                    append("; использовано перенесённых примеров: ").append(item.transferredExampleCount)
                    append(if (item.feedbackRecorded) "; обратная связь сохранена" else "; обратная связь не записана")
                }
            }
            append("\nВажно: тест измеряет только точное совпадение в ограниченной структурированной задаче; он не доказывает общее понимание.")
        }
    }

    private val benchmarkCases = cases.toList()

    init {
        require(benchmarkCases.isNotEmpty() && benchmarkCases.size <= ANS100ControlledBenchmarkVerifier.MAX_CASES)
        require(benchmarkCases.map { it.caseId }.distinct().size == benchmarkCases.size)
        require(benchmarkCases.all { item ->
            verifier.evidenceRefFor(item.caseId) == evidenceRef(item.caseId, item.structuredInput)
        }) {
            "Every runner input must exactly match the case registered in the independent verifier."
        }
    }

    private fun evidenceRef(caseId: String, input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "benchmark:$caseId:$digest"
    }

    fun runAll(runId: String = UUID.randomUUID().toString()): Report {
        require(runId.matches(Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,39}$")))
        val results = benchmarkCases.map { item ->
            val expected = requireNotNull(verifier.expectedAnswerFor(item.caseId))
            val taskId = "benchmark-$runId-${item.caseId}"
            try {
                val generated = generate(taskId, item.structuredInput)
                require(generated.taskId == taskId) { "Task correlation mismatch." }
                val canonical = ANS100BenchmarkCanonicalAnswerParser.parse(generated.answer)
                val passed = canonical == expected
                val reward = if (passed) 1.0 else -1.0
                val evidenceRef = requireNotNull(verifier.evidenceRefFor(item.caseId))
                val rawOutcome = ANS100TransferOutcomeAttribution.RawTaskOutcome(
                    taskId = taskId,
                    evidenceRef = evidenceRef,
                    reward = reward,
                    observedAnswer = canonical.orEmpty(),
                )
                val feedback = canonical != null &&
                    generated.attributionBound &&
                    generated.usedTransferRepresentationIds.isNotEmpty() &&
                    recordVerifiedOutcome(rawOutcome, verifier)
                CaseResult(
                    caseId = item.caseId,
                    expectedAnswer = expected,
                    rawAnswer = generated.answer.take(LocalConversationRepository.MAX_MESSAGE_CHARS),
                    canonicalAnswer = canonical,
                    passed = passed,
                    transferredExampleCount = generated.usedTransferRepresentationIds.size,
                    attributionBound = generated.attributionBound,
                    feedbackRecorded = feedback,
                )
            } catch (error: Exception) {
                CaseResult(
                    caseId = item.caseId,
                    expectedAnswer = expected,
                    rawAnswer = "",
                    canonicalAnswer = null,
                    passed = false,
                    transferredExampleCount = 0,
                    attributionBound = false,
                    feedbackRecorded = false,
                    error = (error.message ?: error.javaClass.simpleName).take(180),
                )
            }
        }
        return Report(runId, results)
    }

    companion object {
        /** Fixed in-app cases: no user-editable source can redefine the benchmark oracle. */
        fun defaultCases(): List<ANS100ControlledBenchmarkVerifier.BenchmarkCase> = listOf(
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "direct-positive",
                """Use only the supplied facts. Do not assume unstated relations.

Facts:
- atlas is connected to boreal.

Question: What is the evidence status of 'connected' from atlas to boreal? Answer exactly YES, NO, or UNKNOWN.""",
            ),
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "direct-negative",
                """Use only the supplied facts. Do not assume unstated relations.

Facts:
- atlas is explicitly not connected to boreal.

Question: What is the evidence status of 'connected' from atlas to boreal? Answer exactly YES, NO, or UNKNOWN.""",
            ),
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "unknown-relation",
                """Use only the supplied facts. Do not assume unstated relations.

Facts:
- No evidence.

Question: What is the evidence status of 'connected' from atlas to boreal? Answer exactly YES, NO, or UNKNOWN.""",
            ),
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "conflicting-evidence",
                """Use only the supplied facts. Do not assume unstated relations.

Facts:
- atlas is connected to boreal.
- atlas is explicitly not connected to boreal.

Question: Classify the evidence about the claim that atlas connects to boreal. Answer exactly YES, NO, CONFLICT, or UNKNOWN.""",
            ),
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "two-hop-path",
                """Use only the supplied facts. The listed directed graph is complete.

Facts:
- Directed link: atlas -> boreal.
- Directed link: boreal -> cygnus.

Question: Is there a directed path of at most two links from atlas to cygnus? Treat the listed graph as complete. Answer exactly YES or NO.""",
            ),
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "missing-path",
                """Use only the supplied facts. The listed directed graph is complete.

Facts:
- Directed link: atlas -> boreal.

Question: Is there a directed path of at most two links from atlas to cygnus? Treat the listed graph as complete. Answer exactly YES or NO.""",
            ),
        )
    }
}
