package org.jarvis.ans100.alpha.data

/**
 * Compares pre/post results on a generated, oracle-checked validation split.
 * Small samples are deliberately marked inconclusive rather than called gains.
 */
object ANS100ValidationRegressionTracker {
    const val MIN_VERIFIED_PER_FAMILY = 4
    const val REGRESSION_THRESHOLD = 0.20

    data class Assessment(
        val family: ANS100ControlledBenchmarkCaseFactory.Family,
        val before: ANS100ControlledBenchmarkRunner.FamilyResult?,
        val after: ANS100ControlledBenchmarkRunner.FamilyResult?,
        val delta: Double?,
        val improved: Boolean,
        val regressed: Boolean,
        val conclusive: Boolean,
    )

    fun assess(
        before: Map<String, ANS100ControlledBenchmarkRunner.FamilyResult>,
        after: Map<String, ANS100ControlledBenchmarkRunner.FamilyResult>,
    ): Map<ANS100ControlledBenchmarkCaseFactory.Family, Assessment> =
        ANS100ControlledBenchmarkCaseFactory.Family.entries.associateWith { family ->
            val old = before[family.name]
            val new = after[family.name]
            val enough = old != null && new != null &&
                old.verified >= MIN_VERIFIED_PER_FAMILY &&
                new.verified >= MIN_VERIFIED_PER_FAMILY
            val delta = if (enough) {
                new!!.exactMatches.toDouble() / new.verified -
                    old!!.exactMatches.toDouble() / old.verified
            } else null
            Assessment(
                family = family,
                before = old,
                after = new,
                delta = delta,
                improved = delta != null && delta > 0.0,
                regressed = delta != null && delta <= -REGRESSION_THRESHOLD,
                conclusive = enough,
            )
        }

    fun isComplete(
        expectedCasesPerFamily: Int,
        results: Map<String, ANS100ControlledBenchmarkRunner.FamilyResult>,
    ): Boolean = ANS100ControlledBenchmarkCaseFactory.Family.entries.all { family ->
        results[family.name]?.verified == expectedCasesPerFamily
    }
}
