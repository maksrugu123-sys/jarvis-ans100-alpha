package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidNeuronRamBudgetPolicyTest {
    @Test
    fun deviceMeasurementsDoNotImposeAnArtificialBudgetCeiling() {
        val profile = AndroidNeuronRamBudgetPolicy.profileFromMeasurements(
            totalRamBytes = 8L * 1024L * 1024L * 1024L,
            availableRamBytes = 512L * 1024L * 1024L,
            appMemoryClassMb = 256,
        )
        assertEquals(2_048, profile.maximumBudgetMb)
    }

    @Test
    fun lowMemoryDeviceCanStillSelectOneGigabyteTarget() {
        val profile = AndroidNeuronRamBudgetPolicy.profileFromMeasurements(
            totalRamBytes = 2L * 1024L * 1024L * 1024L,
            availableRamBytes = 256L * 1024L * 1024L,
            appMemoryClassMb = 64,
        )
        assertEquals(2_048, profile.maximumBudgetMb)
    }

    @Test
    fun zeroMeasurementsDoNotBlockTargetSelection() {
        val profile = AndroidNeuronRamBudgetPolicy.profileFromMeasurements(0L, 0L, 16)
        assertEquals(2_048, profile.maximumBudgetMb)
    }
}
