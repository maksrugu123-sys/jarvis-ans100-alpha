package org.jarvis.ans100.alpha.data

/**
 * Chooses the next synthetic training mix from independently verified results.
 * Every batch retains a baseline quota for all families; only additional slots
 * are directed to a measured weak family. Model self-ratings are never inputs.
 */
object ANS100WeaknessAdaptiveCurriculum {
    const val BASE_CASES_PER_FAMILY = 2
    const val EXTRA_CASES_FOR_WEAK_FAMILY = 4
    const val MIN_VERIFIED_BEFORE_TARGETING = 4
    const val MAX_RECORDED_PER_FAMILY = 100_000

    data class FamilyStats(val verified: Int = 0, val exactMatches: Int = 0) {
        init {
            require(verified in 0..MAX_RECORDED_PER_FAMILY)
            require(exactMatches in 0..verified)
        }
        val failures: Int get() = verified - exactMatches
        val accuracy: Double get() = if (verified == 0) 0.0 else exactMatches.toDouble() / verified
    }

    data class Snapshot(val stats: Map<ANS100ControlledBenchmarkCaseFactory.Family, FamilyStats>) {
        init { require(stats.keys.all { it in ANS100ControlledBenchmarkCaseFactory.Family.entries }) }
    }

    data class Plan(
        val casesPerFamily: Map<ANS100ControlledBenchmarkCaseFactory.Family, Int>,
        val targetedFamily: ANS100ControlledBenchmarkCaseFactory.Family?,
    )

    fun restore(
        verified: Map<ANS100ControlledBenchmarkCaseFactory.Family, Int>,
        exactMatches: Map<ANS100ControlledBenchmarkCaseFactory.Family, Int>,
    ): Snapshot {
        val stats = ANS100ControlledBenchmarkCaseFactory.Family.entries.associateWith { family ->
            val count = (verified[family] ?: 0).coerceIn(0, MAX_RECORDED_PER_FAMILY)
            FamilyStats(count, (exactMatches[family] ?: 0).coerceIn(0, count))
        }
        return Snapshot(stats)
    }

    fun plan(snapshot: Snapshot): Plan {
        val eligible = ANS100ControlledBenchmarkCaseFactory.Family.entries
            .filter { (snapshot.stats[it]?.verified ?: 0) >= MIN_VERIFIED_BEFORE_TARGETING }
        val weakest = eligible
            .takeIf { it.size >= 2 }
            ?.minWithOrNull(
                compareBy<ANS100ControlledBenchmarkCaseFactory.Family> { snapshot.stats[it]?.accuracy ?: 0.0 }
                    .thenBy { it.ordinal },
            )
            ?.takeIf { weakest ->
                val weakestAccuracy = snapshot.stats[weakest]?.accuracy ?: 0.0
                val strongestAccuracy = eligible.maxOf { snapshot.stats[it]?.accuracy ?: 0.0 }
                weakestAccuracy < strongestAccuracy
            }
        val quotas = ANS100ControlledBenchmarkCaseFactory.Family.entries.associateWith { family ->
            BASE_CASES_PER_FAMILY + if (family == weakest) EXTRA_CASES_FOR_WEAK_FAMILY else 0
        }
        return Plan(quotas, weakest)
    }

    fun recordVerified(
        snapshot: Snapshot,
        results: Map<String, ANS100ControlledBenchmarkRunner.FamilyResult>,
    ): Snapshot {
        val updated = snapshot.stats.toMutableMap()
        results.forEach { (name, result) ->
            val family = runCatching { ANS100ControlledBenchmarkCaseFactory.Family.valueOf(name) }.getOrNull()
                ?: return@forEach
            val previous = updated[family] ?: FamilyStats()
            val verified = (previous.verified.toLong() + result.verified).coerceAtMost(MAX_RECORDED_PER_FAMILY.toLong()).toInt()
            val matches = (previous.exactMatches.toLong() + result.exactMatches).coerceAtMost(verified.toLong()).toInt()
            updated[family] = FamilyStats(verified, matches)
        }
        return Snapshot(updated)
    }
}
