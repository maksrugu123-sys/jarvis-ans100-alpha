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

    @Test
    fun differentSpikeOrderProducesDifferentTemporalTokenPreferences() {
        val readout = ANS100SpikeTokenReadout()
        val forward = listOf(
            AndroidNeuronSpikeEvent(10, 1_000_000L, 1L),
            AndroidNeuronSpikeEvent(20, 2_000_000L, 1L),
            AndroidNeuronSpikeEvent(30, 3_000_000L, 1L),
        )
        val reverse = listOf(
            AndroidNeuronSpikeEvent(30, 1_000_000L, 2L),
            AndroidNeuronSpikeEvent(20, 2_000_000L, 2L),
            AndroidNeuronSpikeEvent(10, 3_000_000L, 2L),
        )
        readout.train(forward, listOf("вперёд", "вперёд"))
        readout.train(reverse, listOf("назад", "назад"))

        val forwardBias = readout.logitBias(forward)
        val reverseBias = readout.logitBias(reverse)

        assertTrue(forwardBias.getValue("вперёд") > forwardBias.getValue("назад"))
        assertTrue(reverseBias.getValue("назад") > reverseBias.getValue("вперёд"))
    }

    @Test
    fun temporalAssociationsSurviveSnapshotRoundTrip() {
        val original = ANS100SpikeTokenReadout()
        val events = listOf(
            AndroidNeuronSpikeEvent(101, 10_000_000L, 1L),
            AndroidNeuronSpikeEvent(202, 20_000_000L, 1L),
            AndroidNeuronSpikeEvent(303, 30_000_000L, 1L),
        )
        original.train(events, listOf("временная", "связь"))
        val restored = ANS100SpikeTokenReadout().also {
            it.restoreSnapshot(original.exportSnapshot())
        }

        assertEquals(original.logitBias(events), restored.logitBias(events))
    }

    @Test
    fun simultaneousSpikesAreEncodedAsUnorderedCoActivation() {
        val readout = ANS100SpikeTokenReadout()
        val firstOrder = listOf(
            AndroidNeuronSpikeEvent(7, 50L, 1L),
            AndroidNeuronSpikeEvent(8, 50L, 1L),
        )
        val reverseOrder = firstOrder.reversed()
        readout.train(firstOrder, listOf("одновременно"))
        assertEquals(readout.logitBias(firstOrder), readout.logitBias(reverseOrder))
    }

    @Test
    fun explicitCorrectionStrengthensAcceptedTokensAndSuppressesRejectedTokens() {
        val readout = ANS100SpikeTokenReadout()
        val events = listOf(
            AndroidNeuronSpikeEvent(401, 1_000_000L, 1L),
            AndroidNeuronSpikeEvent(402, 2_000_000L, 1L),
            AndroidNeuronSpikeEvent(403, 3_000_000L, 1L),
        )
        readout.train(events, listOf("ошибка", "ошибка"))
        val rejectedBefore = readout.logitBias(events).getValue("ошибка")

        readout.trainCorrection(
            events,
            acceptedTokens = listOf("верно", "верно"),
            rejectedTokens = listOf("ошибка", "ошибка"),
        )
        val after = readout.logitBias(events)

        assertTrue(after.getValue("верно") > 0.0)
        assertTrue(after.getValue("ошибка") < rejectedBefore)
    }

    @Test
    fun repeatedExplicitCorrectionsConsolidateTheSameSpikePattern() {
        val readout = ANS100SpikeTokenReadout()
        val events = listOf(AndroidNeuronSpikeEvent(601, 1_000_000L, 1L))

        repeat(5) {
            readout.trainCorrection(
                events,
                acceptedTokens = listOf("устойчиво"),
                rejectedTokens = emptyList(),
            )
        }

        assertTrue(readout.logitBias(events).getValue("устойчиво") > 0.9)
    }

    @Test
    fun unrelatedExplicitCorrectionsGraduallyFadeOldAssociations() {
        val readout = ANS100SpikeTokenReadout()
        val oldPattern = listOf(AndroidNeuronSpikeEvent(701, 1_000_000L, 1L))
        val newPattern = listOf(AndroidNeuronSpikeEvent(702, 1_000_000L, 1L))
        readout.train(oldPattern, listOf("старое"))
        val before = readout.logitBias(oldPattern).getValue("старое")

        repeat(100) {
            readout.trainCorrection(
                newPattern,
                acceptedTokens = listOf("новое"),
                rejectedTokens = emptyList(),
            )
        }

        val after = readout.logitBias(oldPattern).getValue("старое")
        assertTrue(after > 0.0)
        assertTrue(after < before)
    }

    @Test
    fun explicitCorrectionLearnsAcceptedAndRejectedTokenOrder() {
        val readout = ANS100SpikeTokenReadout()
        val events = listOf(AndroidNeuronSpikeEvent(801, 1_000_000L, 1L))

        readout.trainCorrection(
            events,
            acceptedTokens = listOf("я", "выбираю", "верный"),
            rejectedTokens = listOf("я", "выбираю", "ложный"),
        )

        val transitions = readout.sequenceTransitionBias()
        assertTrue(transitions.getValue("я\u001Fвыбираю") > 0.0)
        assertTrue(transitions.getValue("выбираю\u001Fверный") > 0.0)
        assertTrue(transitions.getValue("выбираю\u001Fложный") < 0.0)
    }

    @Test
    fun sequenceTransitionFeedbackSurvivesV4SnapshotRoundTrip() {
        val original = ANS100SpikeTokenReadout()
        val events = listOf(AndroidNeuronSpikeEvent(901, 2_000_000L, 1L))
        original.trainCorrection(
            events,
            acceptedTokens = listOf("сначала", "проверить", "ответ"),
            rejectedTokens = listOf("сначала", "угадать", "ответ"),
        )

        val restored = ANS100SpikeTokenReadout().also {
            it.restoreSnapshot(original.exportSnapshot())
        }

        assertEquals(original.sequenceTransitionBias(), restored.sequenceTransitionBias())
    }

    @Test
    fun contextualFeedbackDistinguishesTheSameNextTokenByTwoTokenContext() {
        val readout = ANS100SpikeTokenReadout()
        val events = listOf(AndroidNeuronSpikeEvent(1_001, 3_000_000L, 1L))

        readout.trainCorrection(
            events,
            acceptedTokens = listOf("я", "вижу", "звезду", "ночью", "я", "вижу", "книгу"),
            rejectedTokens = listOf("я", "вижу", "книгу", "ночью", "я", "вижу", "звезду"),
        )

        val contextual = readout.contextualTransitionBias()
        assertTrue(contextual.getValue("я\u001Fвижу\u001Fзвезду") > 0.0)
        assertTrue(contextual.getValue("я\u001Fвижу\u001Fкнигу") > 0.0)
        assertTrue(contextual.getValue("вижу\u001Fзвезду\u001Fночью") > 0.0)
        assertTrue(contextual.getValue("вижу\u001Fкнигу\u001Fночью") > 0.0)
    }

    @Test
    fun contextualTransitionsSurviveV5SnapshotRoundTrip() {
        val original = ANS100SpikeTokenReadout()
        val events = listOf(AndroidNeuronSpikeEvent(1_101, 4_000_000L, 1L))
        original.trainCorrection(
            events,
            acceptedTokens = listOf("контекст", "задаёт", "продолжение"),
            rejectedTokens = listOf("контекст", "меняет", "продолжение"),
        )

        val restored = ANS100SpikeTokenReadout().also {
            it.restoreSnapshot(original.exportSnapshot())
        }

        assertEquals(original.contextualTransitionBias(), restored.contextualTransitionBias())
    }

    @Test
    fun signedFeedbackWeightsSurviveSnapshotRoundTrip() {
        val original = ANS100SpikeTokenReadout()
        val events = listOf(
            AndroidNeuronSpikeEvent(501, 10_000_000L, 1L),
            AndroidNeuronSpikeEvent(502, 20_000_000L, 1L),
        )
        original.train(events, listOf("неверно"))
        original.trainCorrection(events, listOf("исправлено"), listOf("неверно"))
        val restored = ANS100SpikeTokenReadout().also {
            it.restoreSnapshot(original.exportSnapshot())
        }

        assertEquals(original.logitBias(events), restored.logitBias(events))
        assertTrue(restored.logitBias(events).getValue("неверно") < 0.0)
    }
}
