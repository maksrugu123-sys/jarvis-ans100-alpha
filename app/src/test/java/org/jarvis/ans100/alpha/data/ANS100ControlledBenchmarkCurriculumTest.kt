package org.jarvis.ans100.alpha.data

import org.junit.Assert.*
import org.junit.Test

class ANS100ControlledBenchmarkCurriculumTest {
    @Test fun firstDynamicSeedStartsAfterPreviouslyUsedDefaultSeed() {
        assertEquals(38, ANS100ControlledBenchmarkCurriculum.Snapshot().nextSeed)
    }

    @Test fun completeVerifiedBatchAdvancesExactlyOnce() {
        val next = ANS100ControlledBenchmarkCurriculum.complete(
            ANS100ControlledBenchmarkCurriculum.Snapshot(), 38, 32, 32,
        )
        assertNotNull(next)
        assertEquals(39, next?.nextSeed)
        assertEquals(1, next?.completedBatches)
    }

    @Test fun partialOrMismatchedBatchDoesNotAdvance() {
        val current = ANS100ControlledBenchmarkCurriculum.Snapshot()
        assertNull(ANS100ControlledBenchmarkCurriculum.complete(current, 38, 32, 31))
        assertNull(ANS100ControlledBenchmarkCurriculum.complete(current, 39, 32, 32))
        assertEquals(38, current.nextSeed)
    }

    @Test fun finalSeedTransitionsToExhaustedState() {
        val current = ANS100ControlledBenchmarkCurriculum.Snapshot(
            nextSeed = 9_999,
            completedBatches = 9_999 - ANS100ControlledBenchmarkCurriculum.FIRST_SEED,
        )
        val next = ANS100ControlledBenchmarkCurriculum.complete(current, 9_999, 32, 32)
        assertNotNull(next)
        assertTrue(requireNotNull(next).exhausted)
        assertNull(ANS100ControlledBenchmarkCurriculum.complete(requireNotNull(next), 10_000, 32, 32))
    }

    @Test fun malformedPersistedCursorFallsBackToSafeInitialState() {
        val restored = ANS100ControlledBenchmarkCurriculum.restore(-5, -1)
        assertEquals(ANS100ControlledBenchmarkCurriculum.FIRST_SEED, restored.nextSeed)
        assertEquals(0, restored.completedBatches)
    }
}
