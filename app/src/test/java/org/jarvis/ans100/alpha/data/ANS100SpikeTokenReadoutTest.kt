package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100SpikeTokenReadoutTest {
    @Test
    fun distinctSpikePatternsLearnDistinctTokenPreferences() {
        val readout = ANS100SpikeTokenReadout()
        readout.train(setOf(12, 13), listOf("кошка", "кошка", "мурлычет"))
        readout.train(setOf(90, 91), listOf("собака", "собака", "лает"))

        val catBias = readout.logitBias(setOf(12, 13))
        val dogBias = readout.logitBias(setOf(90, 91))

        assertTrue(catBias.getValue("кошка") > (catBias["собака"] ?: 0.0))
        assertTrue(dogBias.getValue("собака") > (dogBias["кошка"] ?: 0.0))
    }

    @Test
    fun learnedAssociationsSurviveSnapshotRoundTrip() {
        val original = ANS100SpikeTokenReadout()
        original.train(setOf(7, 8, 9), listOf("ответ", "готов"))
        val restored = ANS100SpikeTokenReadout().also {
            it.restoreSnapshot(original.exportSnapshot())
        }

        assertEquals(original.logitBias(setOf(7, 8, 9)), restored.logitBias(setOf(7, 8, 9)))
    }

    @Test
    fun unknownSpikePatternDoesNotInventTokenBias() {
        val readout = ANS100SpikeTokenReadout()
        readout.train(setOf(1, 2), listOf("обученный"))
        assertTrue(readout.logitBias(setOf(200, 201)).isEmpty())
    }
}
