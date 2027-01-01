package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class ANS100TrainableSequenceDecoderTest {
    @Test
    fun decoderLearnsNextTokenSequenceFromExamples() {
        val examples = List(8) { "кот ест рыбу." }
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 7)

        val initial = decoder.train(examples, epochs = 1, learningRate = 0.05)
        val trained = decoder.train(examples, epochs = 60, learningRate = 0.05)
        val generated = decoder.generate("кот", maxNewTokens = 5)

        assertTrue(decoder.isTrained)
        assertTrue(trained.epochsCompleted == 60)
        assertTrue(trained.finalMeanLoss < initial.finalMeanLoss)
        assertTrue(generated.text.startsWith("ест"))
        assertTrue(generated.text.contains("рыбу"))
        assertTrue(generated.tokens.isNotEmpty())
        assertTrue(generated.meanTokenConfidence in 0.0..1.0)
    }

    @Test
    fun promptAnswerTrainingSupervisesOnlyTheAnswerContinuation() {
        val pairs = List(8) { "кот" to "ест рыбу." }
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 7)

        val initial = decoder.trainPairs(pairs, epochs = 1, learningRate = 0.05)
        val trained = decoder.trainPairs(pairs, epochs = 80, learningRate = 0.05)
        val generated = decoder.generate("кот", maxNewTokens = 5)

        assertTrue(trained.epochsCompleted == 80)
        assertTrue(trained.trainingTokenCount >= 24)
        assertTrue(trained.finalMeanLoss < initial.finalMeanLoss)
        assertTrue(generated.text.startsWith("ест"))
        assertTrue(generated.text.contains("рыбу"))
    }

    @Test
    fun subwordModelComposesPromptFromKnownCharactersAndReportsUnknownPieces() {
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 7)
        decoder.trainPairs(
            listOf(
                "кот" to "ест рыбу.",
                "коты" to "едят корм.",
                "пёс" to "ест корм.",
                "котик" to "ест рыбу.",
            ),
            epochs = 40,
        )

        val knownPieces = decoder.generate("котом", maxNewTokens = 4)
        val familiar = decoder.generate("котик", maxNewTokens = 4)
        val unseenRussianAndLatin = decoder.generate("экспериментировать qwerty 2027", maxNewTokens = 4)

        assertEquals(0, knownPieces.unknownPromptTokenCount)
        assertEquals(0, familiar.unknownPromptTokenCount)
        assertEquals(0, unseenRussianAndLatin.unknownPromptTokenCount)
        assertFalse(decoder.requiresOpenVocabularyUpgrade)
    }

    @Test
    fun dialogueTrainingAcceptsContextBeforeCurrentPrompt() {
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 29)
        val report = decoder.trainDialoguePairs(
            List(8) {
                ANS100TrainableSequenceDecoder.DialogueTrainingExample(
                    context = "[dialogue context] user: привет ans: здравствуй",
                    prompt = "что ты ответил?",
                    answer = "я поздоровался.",
                )
            },
            epochs = 30,
        )

        val generated = decoder.generateWithContext(
            prompt = "что ты ответил?",
            context = "[dialogue context] user: привет ans: здравствуй",
            maxNewTokens = 8,
        )

        assertEquals(8, report.exampleCount)
        assertTrue(report.trainingTokenCount > 0)
        assertEquals(0, generated.unknownPromptTokenCount)
        assertTrue(generated.tokens.isNotEmpty())
    }

    @Test
    fun verifiedFineTuneAllowsUnknownPromptPiecesButRejectsUnknownTargets() {
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 17)
        decoder.trainPairs(
            listOf(
                "кот" to "да",
                "котик" to "нет",
                "пёс" to "да",
                "пёсик" to "нет",
            ),
            epochs = 5,
        )

        val report = decoder.fineTuneContinuation("кот 漢字", "да", epochs = 2)

        assertEquals(1, report.exampleCount)
        assertThrows(IllegalArgumentException::class.java) {
            decoder.fineTuneContinuation("кот", "漢字", epochs = 2)
        }
    }

    @Test
    fun versionOneWordLevelSnapshotRemainsReadable() {
        val original = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 7)
        original.train(List(8) { "кот ест рыбу." }, epochs = 5)
        val current = java.util.Base64.getUrlDecoder().decode(original.exportSnapshot())
        val legacy = java.nio.ByteBuffer.allocate(current.size - Int.SIZE_BYTES)
            .put(current, 0, 4)
            .putInt(1)
            .put(current, 8, 4)
            .put(current, 16, current.size - 16)
            .array()
        val encodedLegacy = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(legacy)

        val restored = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 99)
        restored.restoreSnapshot(encodedLegacy)

        assertTrue(restored.isTrained)
        assertEquals(original.generate("кот"), restored.generate("кот"))
    }

    @Test
    fun decoderCannotGenerateBeforeTraining() {
        val decoder = ANS100TrainableSequenceDecoder()
        assertFalse(decoder.isTrained)
        try {
            decoder.generate("привет")
            throw AssertionError("generation must require trained weights")
        } catch (_: IllegalStateException) {
            // Expected: untrained weights must never be presented as learned output.
        }
    }

    @Test
    fun snapshotRestoresVocabularyAndExactGenerationBehavior() {
        val examples = List(8) { "кот ест рыбу." }
        val original = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 7)
        original.train(examples, epochs = 50, learningRate = 0.05)
        val before = original.generate("кот", maxNewTokens = 5)
        val snapshot = original.exportSnapshot()

        val restored = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 99)
        restored.restoreSnapshot(snapshot)
        val after = restored.generate("кот", maxNewTokens = 5)

        assertTrue(restored.isTrained)
        assertTrue(restored.vocabularySize == original.vocabularySize)
        assertTrue(after == before)
    }

    @Test
    fun invalidSnapshotDoesNotReplaceExistingModel() {
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 7)
        decoder.train(List(8) { "кот ест рыбу." }, epochs = 20)
        val before = decoder.generate("кот", maxNewTokens = 4)
        try {
            decoder.restoreSnapshot("not-a-valid-snapshot")
            throw AssertionError("invalid snapshot must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
        assertTrue(decoder.generate("кот", maxNewTokens = 4) == before)
    }

    @Test
    fun fineTuningContinuesExistingWeights() {
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 7)
        decoder.train(List(8) { "кот ест рыбу." }, epochs = 30)
        val before = decoder.exportSnapshot()
        decoder.fineTune(List(4) { "кот ест рыбу." }, epochs = 5)
        assertTrue(decoder.exportSnapshot() != before)
    }


    @Test
    fun decoderDoesNotStopBeforeProducingAResponse() {
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 41)
        decoder.trainPairs(
            listOf(
                "кот" to "ест рыбу.",
                "пёс" to "ест корм.",
                "птица" to "ест зерно.",
            ),
            epochs = 40,
        )

        val generated = decoder.generate("кот", maxNewTokens = 8)

        assertTrue(generated.tokens.size >= 3)
        assertFalse(generated.tokens.any { it in setOf("<bos>", "<eos>", "<unk>") })
    }

    @Test
    fun beamGenerationIsDeterministicAndRespectsTokenLimit() {
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 19)
        decoder.trainPairs(
            listOf(
                "кот" to "ест рыбу.",
                "пёс" to "ест корм.",
                "птица" to "ест зерно.",
                "рыба" to "плывёт в воде.",
            ),
            epochs = 40,
        )

        val first = decoder.generate("кот", maxNewTokens = 4)
        val second = decoder.generate("кот", maxNewTokens = 4)

        assertEquals(first, second)
        assertTrue(first.tokens.size <= 4)
        assertTrue(first.meanTokenConfidence in 0.0..1.0)
        assertFalse(first.tokens.any { it in setOf("<bos>", "<eos>", "<unk>") })
    }

    @Test
    fun beamGenerationHandlesMaximumBoundWithoutUnboundedOutput() {
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 23)
        decoder.trainPairs(
            listOf("кот" to "ест рыбу.", "пёс" to "ест корм."),
            epochs = 30,
        )

        val generated = decoder.generate("кот", maxNewTokens = ANS100TrainableSequenceDecoder.MAX_GENERATION_TOKENS)

        assertTrue(generated.tokens.size <= ANS100TrainableSequenceDecoder.MAX_GENERATION_TOKENS)
        assertTrue(generated.text.length <= ANS100TrainableSequenceDecoder.MAX_GENERATION_TOKENS * ANS100TrainableSequenceDecoder.MAX_TOKEN_CHARS)
    }


    @Test
    fun longCurrentPromptIsNotEvictedByOlderContext() {
        val longPrompt = List(32) { "кот ест" }.joinToString(" ")
        val decoder = ANS100TrainableSequenceDecoder(hiddenSize = 16, seed = 31)
        decoder.train(List(8) { longPrompt }, epochs = 20)

        val withoutContext = decoder.generate(longPrompt, maxNewTokens = 4)
        val withOversizedContext = decoder.generateWithContext(
            prompt = longPrompt,
            context = List(40) { "старый контекст" }.joinToString(" "),
            maxNewTokens = 4,
        )

        assertEquals(withoutContext, withOversizedContext)
    }

    @Test
    fun trainingRejectsUnboundedOrEmptyExamples() {
        val decoder = ANS100TrainableSequenceDecoder()
        try {
            decoder.train(listOf("   "))
            throw AssertionError("blank examples must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
    @Test
    fun decoderRejectsPreviousSnapshotVersion() {
        val decoder = ANS100TrainableSequenceDecoder()
        decoder.train(listOf("проверка памяти процессора"), epochs = 1)
        val bytes = java.util.Base64.getUrlDecoder().decode(decoder.exportSnapshot())
        java.nio.ByteBuffer.wrap(bytes, 4, 4).putInt(1)
        val previousVersion = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        try {
            ANS100TrainableSequenceDecoder().restoreSnapshot(previousVersion)
            throw AssertionError("previous decoder snapshot version must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: only the current decoder snapshot version is supported.
        }
    }

}
