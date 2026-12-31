package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidNeuronRamBudgetPreferencesTest {
    @Test fun budgetMapsToBoundedHotSetCapacity() {
        assertEquals(512, AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(1))
        assertEquals(1_024, AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(2))
        assertEquals(1_536, AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(3))
        assertEquals(2_048, AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(4))
        assertEquals(2_560, AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(5))
        assertEquals(10_240, AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(20))
        assertEquals(1_048_576, AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(2_048))
    }

    @Test
    fun oneGiBBudgetMapsToMoreThanTheOldDeviceBoundedCache() {
        assertEquals(524_288, AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(1_024))
        assertEquals(
            AndroidNeuronRamBudgetPreferences.MAX_HOT_SET_CAPACITY,
            AndroidSparseNeuronNetwork.MAX_HOT_SET_CAPACITY,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroBudgetIsRejected() { AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(0) }

    @Test(expected = IllegalArgumentException::class)
    fun budgetAboveTwoGiBIsRejected() { AndroidNeuronRamBudgetPreferences.hotSetCapacityFor(2_049) }
}
