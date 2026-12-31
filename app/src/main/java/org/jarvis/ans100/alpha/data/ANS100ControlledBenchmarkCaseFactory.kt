package org.jarvis.ans100.alpha.data

/**
 * Deterministic, bounded expansion of synthetic training cases.
 *
 * The factory is deliberately separate from the held-out evaluation catalogue.
 * A seed and generator version fully determine the generated IDs and inputs;
 * no user-provided text can redefine the benchmark oracle.
 */
object ANS100ControlledBenchmarkCaseFactory {
    const val GENERATOR_VERSION = "v3"
    const val DEFAULT_SEED = 37
    const val DEFAULT_CASES_PER_FAMILY = 8
    const val MAX_CASES_PER_FAMILY = 16

    fun createTrainingCases(
        seed: Int = DEFAULT_SEED,
        casesPerFamily: Int = DEFAULT_CASES_PER_FAMILY,
        families: Set<Family> = Family.entries.toSet(),
    ): List<ANS100ControlledBenchmarkVerifier.BenchmarkCase> {
        require(seed in 0..9_999) { "training seed must be between 0 and 9999" }
        require(casesPerFamily in 1..MAX_CASES_PER_FAMILY) {
            "casesPerFamily must be between 1 and $MAX_CASES_PER_FAMILY"
        }

        require(families.isNotEmpty()) { "At least one benchmark family is required." }
        return createCases(seed, casesPerFamily, families, "train")
    }

    /** Independent validation split: separate namespace and seed range, never used for training. */
    fun createValidationCases(
        seed: Int,
        casesPerFamily: Int = 8,
        families: Set<Family> = Family.entries.toSet(),
    ): List<ANS100ControlledBenchmarkVerifier.BenchmarkCase> {
        require(seed in 10_000..19_999) { "validation seed must be between 10000 and 19999" }
        require(casesPerFamily in 1..MAX_CASES_PER_FAMILY)
        require(families.isNotEmpty())
        return createCases(seed, casesPerFamily, families, "validation")
    }

    private fun createCases(
        seed: Int,
        casesPerFamily: Int,
        families: Set<Family>,
        split: String,
    ): List<ANS100ControlledBenchmarkVerifier.BenchmarkCase> {
        val cases = ArrayList<ANS100ControlledBenchmarkVerifier.BenchmarkCase>(casesPerFamily * families.size)
        repeat(casesPerFamily) { index ->
            val subject = entity(seed, index * 2)
            val target = entity(seed, index * 2 + 1)
            val idSuffix = "s$seed-$index"

            if (Family.POSITIVE in families) cases += benchmarkCase(
                "$split-$GENERATOR_VERSION-positive-$idSuffix",
                listOf("- $subject is connected to $target."),
                "What is the evidence status of 'connected' from $subject to $target? Answer exactly YES, NO, or UNKNOWN.",
            )
            if (Family.NEGATIVE in families) cases += benchmarkCase(
                "$split-$GENERATOR_VERSION-negative-$idSuffix",
                listOf("- $subject is explicitly not connected to $target."),
                "What is the evidence status of 'connected' from $subject to $target? Answer exactly YES, NO, or UNKNOWN.",
            )
            if (Family.UNKNOWN in families) cases += benchmarkCase(
                "$split-$GENERATOR_VERSION-unknown-$idSuffix",
                emptyList(),
                "What is the evidence status of 'connected' from $subject to $target? Answer exactly YES, NO, or UNKNOWN.",
            )
            if (Family.CONFLICT in families) cases += benchmarkCase(
                "$split-$GENERATOR_VERSION-conflict-$idSuffix",
                listOf(
                    "- $subject is connected to $target.",
                    "- $subject is explicitly not connected to $target.",
                ),
                "Classify the evidence about the claim that $subject connects to $target. Answer exactly YES, NO, CONFLICT, or UNKNOWN.",
            )
            if (Family.PATH in families) {
                val middle = "node${seed}_mid_${index}"
                val other = "node${seed}_other_${index}"
                val pathFacts = when (index % 3) {
                    0 -> listOf("- Directed link: $subject -> $target.")
                    1 -> listOf("- Directed link: $subject -> $middle.", "- Directed link: $middle -> $target.")
                    else -> listOf("- Directed link: $subject -> $middle.", "- Directed link: $target -> $other.")
                }
                cases += benchmarkCase(
                    "$split-$GENERATOR_VERSION-path-$idSuffix",
                    pathFacts,
                    "Is there a directed path of at most two links from $subject to $target? Treat the listed graph as complete. Answer exactly YES or NO.",
                )
            }
        }
        return cases
    }

    enum class Family { POSITIVE, NEGATIVE, UNKNOWN, CONFLICT, PATH }

    fun familyFor(caseId: String): Family? = when {
        "-positive-" in caseId -> Family.POSITIVE
        "-negative-" in caseId -> Family.NEGATIVE
        "-unknown-" in caseId -> Family.UNKNOWN
        "-conflict-" in caseId -> Family.CONFLICT
        "-path-" in caseId -> Family.PATH
        else -> null
    }

    private fun entity(seed: Int, index: Int): String = "node${seed}_${index}"

    private fun benchmarkCase(
        caseId: String,
        facts: List<String>,
        question: String,
    ): ANS100ControlledBenchmarkVerifier.BenchmarkCase {
        val factSection = if (facts.isEmpty()) "- No evidence." else facts.joinToString("\n")
        val input = """Use only the supplied facts. Do not assume unstated relations.

Facts:
$factSection

Question: $question"""
        return ANS100ControlledBenchmarkVerifier.BenchmarkCase(caseId, input)
    }
}
