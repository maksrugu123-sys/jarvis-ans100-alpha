package org.jarvis.ans100.alpha.data

/** Deterministic bounded cursor; a seed is consumed only after its whole batch verifies. */
object ANS100ControlledBenchmarkCurriculum {
    const val FIRST_SEED = ANS100ControlledBenchmarkCaseFactory.DEFAULT_SEED + 1
    const val LAST_SEED = 9_999
    const val EXHAUSTED_SEED = LAST_SEED + 1

    data class Snapshot(val nextSeed: Int = FIRST_SEED, val completedBatches: Int = 0) {
        init {
            require(nextSeed in FIRST_SEED..EXHAUSTED_SEED)
            require(completedBatches in 0..(LAST_SEED - FIRST_SEED + 1))
        }
        val exhausted: Boolean get() = nextSeed == EXHAUSTED_SEED
    }

    fun restore(nextSeed: Int, completedBatches: Int): Snapshot =
        runCatching { Snapshot(nextSeed, completedBatches) }.getOrDefault(Snapshot())

    fun complete(
        snapshot: Snapshot,
        seed: Int,
        attempted: Int,
        independentlyVerified: Int,
    ): Snapshot? {
        if (snapshot.exhausted || seed != snapshot.nextSeed || attempted <= 0 ||
            independentlyVerified != attempted
        ) return null
        return Snapshot(seed + 1, snapshot.completedBatches + 1)
    }
}
