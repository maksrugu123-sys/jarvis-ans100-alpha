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
    trainingCases: Collection<ANS100ControlledBenchmarkVerifier.BenchmarkCase> = emptyList(),
    private val learnVerifiedOutcome: (
        taskId: String,
        prompt: String,
        expected: String,
        observed: String,
        reward: Double,
        evidenceRef: String,
    ) -> Boolean = { _, _, _, _, _, _ -> false },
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
        /** Only strict canonical outputs count as independently checkable validation observations. */
        val familyResults: Map<String, FamilyResult> get() = results.mapNotNull { item ->
            val family = ANS100ControlledBenchmarkCaseFactory.familyFor(item.caseId) ?: return@mapNotNull null
            if (item.error != null || item.canonicalAnswer == null) return@mapNotNull null
            family.name to item.passed
        }.groupBy({ it.first }, { it.second }).mapValues { (_, outcomes) ->
            FamilyResult(outcomes.size, outcomes.count { it })
        }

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

    data class FamilyResult(val verified: Int, val exactMatches: Int)

    data class TrainingReport(
        val attempted: Int,
        val independentlyVerified: Int,
        val languageUpdatesApplied: Int,
        val transferFeedbackRecorded: Int,
        val errors: List<String>,
        val familyResults: Map<String, FamilyResult> = emptyMap(),
    ) {
        fun toDisplayText(): String =
            "Обучающий этап: $independentlyVerified/$attempted эталонных проверок подтверждено; " +
                "обновлений языкового декодера: $languageUpdatesApplied; " +
                "обратных связей переноса: $transferFeedbackRecorded." +
                (if (familyResults.isEmpty()) "" else familyResults.entries.joinToString(
                    prefix = " Проверенные семейства: ",
                    separator = "; ",
                ) { (family, score) -> "$family ${score.exactMatches}/${score.verified}" }) +
                if (errors.isEmpty()) "" else " Ошибки: " + errors.joinToString("; ")
    }

    private val benchmarkCases = cases.toList()
    private val trustedTrainingCases = trainingCases.toList()

    init {
        require(benchmarkCases.isNotEmpty() && benchmarkCases.size + trustedTrainingCases.size <= ANS100ControlledBenchmarkVerifier.MAX_CASES)
        require((benchmarkCases + trustedTrainingCases).map { it.caseId }.distinct().size == benchmarkCases.size + trustedTrainingCases.size)
        require((benchmarkCases + trustedTrainingCases).all { item ->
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

    /**
     * Uses a separate trusted training split. The oracle verifies the observed
     * result first; only then may its expected label enter the language learner.
     */
    fun runTrainingBatch(runId: String): TrainingReport {
        require(runId.matches(Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,39}$")))
        var verified = 0
        var learned = 0
        var transferFeedback = 0
        val errors = ArrayList<String>()
        val familyResults = LinkedHashMap<String, FamilyResult>()
        trustedTrainingCases.forEach { item ->
            val taskId = "benchmark-train-$runId-${item.caseId}"
            try {
                val expected = requireNotNull(verifier.expectedAnswerFor(item.caseId))
                val ref = requireNotNull(verifier.evidenceRefFor(item.caseId))
                val generated = generate(taskId, item.structuredInput)
                require(generated.taskId == taskId) { "Task correlation mismatch." }
                val observed = ANS100BenchmarkCanonicalAnswerParser.parse(generated.answer)
                    ?: generated.answer.trim().take(LocalConversationRepository.MAX_MESSAGE_CHARS)
                val reward = if (observed == expected) 1.0 else -1.0
                val raw = ANS100TransferOutcomeAttribution.RawTaskOutcome(
                    taskId = taskId,
                    evidenceRef = ref,
                    reward = reward,
                    observedAnswer = observed,
                )
                if (verifier.verify(raw) == null) {
                    errors += "${item.caseId}: результат не подтверждён независимым эталоном"
                    return@forEach
                }
                verified++
                val family = ANS100ControlledBenchmarkCaseFactory.familyFor(item.caseId)
                if (family != null) {
                    val key = family.name
                    val previous = familyResults[key] ?: FamilyResult(0, 0)
                    familyResults[key] = FamilyResult(previous.verified + 1, previous.exactMatches + if (reward > 0.0) 1 else 0)
                }
                if (learnVerifiedOutcome(taskId, item.structuredInput, expected, observed, reward, ref)) learned++
                if (generated.attributionBound && generated.usedTransferRepresentationIds.isNotEmpty() &&
                    recordVerifiedOutcome(raw, verifier)
                ) transferFeedback++
            } catch (error: Exception) {
                errors += "${item.caseId}: ${(error.message ?: error.javaClass.simpleName).take(120)}"
            }
        }
        return TrainingReport(trustedTrainingCases.size, verified, learned, transferFeedback, errors, familyResults)
    }

    fun runAll(
        runId: String = UUID.randomUUID().toString(),
        recordTransferFeedback: Boolean = true,
    ): Report {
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
                    observedAnswer = canonical ?: generated.answer,
                )
                val feedback = canonical != null && recordTransferFeedback &&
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
        /** Separate supervised split; never included in the held-out evaluation report. */
        fun defaultTrainingCases(): List<ANS100ControlledBenchmarkVerifier.BenchmarkCase> = listOf(
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "train-positive-1",
                """Use only the supplied facts. Do not assume unstated relations.

Facts:
- delta is connected to ember.

Question: What is the evidence status of 'connected' from delta to ember? Answer exactly YES, NO, or UNKNOWN.""",
            ),
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "train-negative-1",
                """Use only the supplied facts. Do not assume unstated relations.

Facts:
- fjord is explicitly not connected to glade.

Question: What is the evidence status of 'connected' from fjord to glade? Answer exactly YES, NO, or UNKNOWN.""",
            ),
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "train-unknown-1",
                """Use only the supplied facts. Do not assume unstated relations.

Facts:
- No evidence.

Question: What is the evidence status of 'connected' from harbor to indigo? Answer exactly YES, NO, or UNKNOWN.""",
            ),
            ANS100ControlledBenchmarkVerifier.BenchmarkCase(
                "train-conflict-1",
                """Use only the supplied facts. Do not assume unstated relations.

Facts:
- juniper is connected to kestrel.
- juniper is explicitly not connected to kestrel.

Question: Classify the evidence about the claim that juniper connects to kestrel. Answer exactly YES, NO, CONFLICT, or UNKNOWN.""",
            ),
        )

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
