package org.jarvis.ans100.alpha.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64
import java.util.Locale
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Small, trainable Elman RNN language-sequence experiment owned by ANS. Question/answer training uses a bounded subword tokenizer.
 *
 * The network predicts the next token from a recurrent hidden state. Subword pieces allow composition beyond complete words seen in the training corpus. It has no
 * pretrained weights, remote inference, prompt templates, or external LLM.
 * Training is supervised next-token learning over examples supplied by the
 * caller. This is a research prototype, not a general-purpose language model.
 *
 * The model is deliberately bounded for Android. Persistence and safe online
 * feedback are separate integration steps and are not implied by this class.
 */
class ANS100TrainableSequenceDecoder(
    private val hiddenSize: Int = DEFAULT_HIDDEN_SIZE,
    private val maxVocabularySize: Int = DEFAULT_MAX_VOCABULARY,
    private val seed: Int = DEFAULT_SEED,
) {
    data class TrainingReport(
        val exampleCount: Int,
        val trainingTokenCount: Int,
        val vocabularySize: Int,
        val epochsCompleted: Int,
        val finalMeanLoss: Double,
    )

    /** A supervised answer paired with the same recent-history text used at inference. */
    data class DialogueTrainingExample(
        val context: String,
        val prompt: String,
        val answer: String,
    )

    data class ResponseValidation(
        val accepted: Boolean,
        val conflictingTerms: Set<String> = emptySet(),
    ) {
        init {
            require(conflictingTerms.size <= MAX_RESPONSE_CONFLICT_TERMS)
            require(conflictingTerms.all { it.isNotBlank() && it.length <= MAX_RESPONSE_CONFLICT_TERM_CHARS })
        }
    }

    data class Generation(
        val text: String,
        val tokens: List<String>,
        val meanTokenConfidence: Double,
        val stoppedAtEndToken: Boolean,
        val unknownPromptTokenCount: Int = 0,
    )

    private var vocabulary: List<String> = emptyList()
    private var tokenToId: Map<String, Int> = emptyMap()
    private var inputWeights = emptyArray<DoubleArray>()
    private var recurrentWeights = Array(hiddenSize) { DoubleArray(hiddenSize) }
    private var outputWeights = emptyArray<DoubleArray>()
    private var hiddenBias = DoubleArray(hiddenSize)
    private var outputBias = DoubleArray(0)
    private var trained = false
    private var tokenizerMode = TOKENIZER_WORD_LEVEL

    init {
        require(hiddenSize in MIN_HIDDEN_SIZE..MAX_HIDDEN_SIZE)
        require(maxVocabularySize in MIN_VOCABULARY_SIZE..MAX_VOCABULARY_SIZE)
    }

    val isTrained: Boolean get() = trained
    val vocabularySize: Int get() = vocabulary.size

    /**
     * Old subword checkpoints only contained characters seen in the tiny
     * bootstrap corpus. Such a checkpoint rejects most ordinary Russian prompts.
     * New checkpoints include a fixed Russian/Latin/digit character fallback.
     */
    val requiresOpenVocabularyUpgrade: Boolean
        get() = tokenizerMode == TOKENIZER_SUBWORD && !SUPPORTED_ALPHABET.all { character ->
            character.toString() in tokenToId && "$WORD_START_MARKER$character" in tokenToId
        }

    /**
     * Reinitializes and trains from a bounded set of complete text examples.
     * At least two distinct token IDs are required to avoid a degenerate model.
     */
    fun train(
        examples: List<String>,
        epochs: Int = DEFAULT_EPOCHS,
        learningRate: Double = DEFAULT_LEARNING_RATE,
    ): TrainingReport {
        require(examples.isNotEmpty() && examples.size <= MAX_TRAINING_EXAMPLES)
        require(epochs in 1..MAX_EPOCHS)
        require(learningRate.isFinite() && learningRate in MIN_LEARNING_RATE..MAX_LEARNING_RATE)
        require(examples.all { it.isNotBlank() && it.length <= MAX_EXAMPLE_CHARS })

        tokenizerMode = TOKENIZER_WORD_LEVEL
        val tokenized = examples.map(::tokenize).filter { it.isNotEmpty() }
        require(tokenized.isNotEmpty()) { "training examples contain no usable tokens" }
        require(tokenized.all { tokens ->
            tokens.size <= MAX_TOKENS_PER_EXAMPLE && tokens.all { it.length <= MAX_TOKEN_CHARS }
        }) {
            "a training example exceeds the token or token-length limit"
        }

        val frequencies = tokenized.flatten().groupingBy { it }.eachCount()
        val selected = frequencies.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(maxVocabularySize - RESERVED_TOKENS.size)
            .map { it.key }
        vocabulary = RESERVED_TOKENS + selected
        tokenToId = vocabulary.withIndex().associate { it.value to it.index }
        require(vocabulary.size >= RESERVED_TOKENS.size + 2) {
            "training requires at least two distinct ordinary tokens"
        }

        initializeWeights()
        val sequences = tokenized.map { tokens ->
            intArrayOf(BOS_ID) + tokens.map { tokenToId[it] ?: UNK_ID }.toIntArray() + intArrayOf(EOS_ID)
        }

        var finalLoss = 0.0
        var completedTokens = 0
        repeat(epochs) {
            var epochLoss = 0.0
            var epochTargets = 0
            sequences.forEach { sequence ->
                val result = trainSequence(sequence, learningRate)
                epochLoss += result.first
                epochTargets += result.second
            }
            finalLoss = if (epochTargets == 0) 0.0 else epochLoss / epochTargets
            completedTokens = epochTargets
        }
        trained = true
        return TrainingReport(
            exampleCount = tokenized.size,
            trainingTokenCount = tokenized.sumOf { it.size },
            vocabularySize = vocabulary.size,
            epochsCompleted = epochs,
            finalMeanLoss = finalLoss,
        )
    }

    /**
     * Trains question/answer pairs. Prompt tokens are recurrent context only;
     * loss is applied to answer tokens and EOS, matching inference-time use.
     */
    fun trainPairs(
        examples: List<Pair<String, String>>,
        epochs: Int = DEFAULT_EPOCHS,
        learningRate: Double = DEFAULT_LEARNING_RATE,
    ): TrainingReport {
        require(examples.isNotEmpty() && examples.size <= MAX_TRAINING_EXAMPLES)
        require(epochs in 1..MAX_EPOCHS)
        require(learningRate.isFinite() && learningRate in MIN_LEARNING_RATE..MAX_LEARNING_RATE)
        require(examples.all { (prompt, answer) ->
            prompt.isNotBlank() && answer.isNotBlank() &&
                prompt.length <= MAX_EXAMPLE_CHARS && answer.length <= MAX_EXAMPLE_CHARS
        }) { "each training pair needs a non-empty prompt and answer within the size limit" }

        val rawPairs = examples.map { (prompt, answer) ->
            normalizeText(prompt) to normalizeText(answer)
        }
        val subwordVocabulary = buildSubwordVocabulary(rawPairs.flatMap { listOf(it.first, it.second) })
        require(subwordVocabulary.size >= RESERVED_TOKENS.size + 2) {
            "training requires at least two distinct ordinary tokens"
        }
        require(subwordVocabulary.size <= maxVocabularySize) {
            "subword vocabulary exceeds configured model vocabulary capacity"
        }
        val vocabularySet = subwordVocabulary.toHashSet()
        val tokenized = rawPairs.map { (prompt, answer) ->
            tokenizeSubwords(prompt, vocabularySet) to tokenizeSubwords(answer, vocabularySet)
        }
        require(tokenized.all { (prompt, answer) ->
            prompt.isNotEmpty() && answer.isNotEmpty() &&
                prompt.size + answer.size <= MAX_TOKENS_PER_EXAMPLE &&
                (prompt + answer).all { it.length <= MAX_TOKEN_CHARS }
        }) { "a prompt/answer pair exceeds the token or token-length limit" }

        tokenizerMode = TOKENIZER_SUBWORD
        vocabulary = subwordVocabulary
        tokenToId = vocabulary.withIndex().associate { it.value to it.index }

        initializeWeights()
        val sequences = tokenized.map { (prompt, answer) ->
            val promptIds = prompt.map { tokenToId[it] ?: UNK_ID }
            val answerIds = answer.map { tokenToId[it] ?: UNK_ID }
            Triple(intArrayOf(BOS_ID) + promptIds + answerIds + intArrayOf(EOS_ID), promptIds.size + 1, answerIds.size)
        }
        var finalLoss = 0.0
        repeat(epochs) {
            var epochLoss = 0.0
            var epochTargets = 0
            sequences.forEach { (sequence, firstTargetIndex, _) ->
                val result = trainSequence(sequence, learningRate, firstTargetIndex)
                epochLoss += result.first
                epochTargets += result.second
            }
            finalLoss = if (epochTargets == 0) 0.0 else epochLoss / epochTargets
        }
        trained = true
        return TrainingReport(
            exampleCount = tokenized.size,
            trainingTokenCount = tokenized.sumOf { it.second.size },
            vocabularySize = vocabulary.size,
            epochsCompleted = epochs,
            finalMeanLoss = finalLoss,
        )
    }

    /**
     * Trains on multi-turn examples using the exact context-before-prompt order
     * used by generateWithContext. Context is conditioning input; only answer
     * tokens contribute to the supervised loss.
     */
    fun trainDialoguePairs(
        examples: List<DialogueTrainingExample>,
        epochs: Int = DEFAULT_EPOCHS,
        learningRate: Double = DEFAULT_LEARNING_RATE,
    ): TrainingReport {
        require(examples.isNotEmpty() && examples.size <= MAX_TRAINING_EXAMPLES)
        require(examples.all { example ->
            example.prompt.isNotBlank() && example.answer.isNotBlank() &&
                example.context.length <= MAX_EXAMPLE_CHARS &&
                example.prompt.length <= MAX_EXAMPLE_CHARS &&
                example.answer.length <= MAX_EXAMPLE_CHARS
        }) { "each dialogue example needs a bounded context, prompt and answer" }
        val pairs = examples.map { example ->
            val combinedPrompt = listOf(example.context.trim(), example.prompt.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            combinedPrompt to example.answer
        }
        require(pairs.all { (prompt, _) -> prompt.length <= MAX_EXAMPLE_CHARS }) {
            "combined dialogue context and prompt exceed the model input limit"
        }
        return trainPairs(pairs, epochs, learningRate)
    }

    /**
     * Continues a prompt through the learned recurrent state and predicts tokens
     * autoregressively. Greedy decoding is deterministic and bounded.
     */
    fun generate(
        prompt: String,
        maxNewTokens: Int = DEFAULT_MAX_NEW_TOKENS,
        spikeLogitBias: Map<String, Double> = emptyMap(),
        sequenceTransitionBias: Map<String, Double> = emptyMap(),
        contextualTransitionBias: Map<String, Double> = emptyMap(),
        responseValidator: ((String) -> ResponseValidation)? = null,
    ): Generation {
        check(trained) { "decoder must be trained before generation" }
        require(prompt.isNotBlank() && prompt.length <= MAX_EXAMPLE_CHARS)
        require(maxNewTokens in 1..MAX_GENERATION_TOKENS)

        val promptTokens = tokenize(prompt).takeLast(MAX_TOKENS_PER_EXAMPLE)
        require(promptTokens.isNotEmpty()) { "prompt contains no usable tokens" }
        return generateFromTokens(
            promptTokens, maxNewTokens, spikeLogitBias, sequenceTransitionBias,
            contextualTransitionBias, responseValidator,
        )
    }

    /**
     * Reserves token capacity for the current user prompt before adding older
     * context. Long context is trimmed first, never allowed to evict the
     * beginning of a prompt that fits within the model's bounded input window.
     */
    fun generateWithContext(
        prompt: String,
        context: String,
        maxNewTokens: Int = DEFAULT_MAX_NEW_TOKENS,
        spikeLogitBias: Map<String, Double> = emptyMap(),
        sequenceTransitionBias: Map<String, Double> = emptyMap(),
        contextualTransitionBias: Map<String, Double> = emptyMap(),
        responseValidator: ((String) -> ResponseValidation)? = null,
    ): Generation {
        check(trained) { "decoder must be trained before generation" }
        require(prompt.isNotBlank() && prompt.length <= MAX_EXAMPLE_CHARS)
        require(context.length <= MAX_EXAMPLE_CHARS)
        require(maxNewTokens in 1..MAX_GENERATION_TOKENS)
        val promptTokens = tokenize(prompt).takeLast(MAX_TOKENS_PER_EXAMPLE)
        require(promptTokens.isNotEmpty()) { "prompt contains no usable tokens" }
        val remainingContextTokens = (MAX_TOKENS_PER_EXAMPLE - promptTokens.size).coerceAtLeast(0)
        val contextTokens = if (remainingContextTokens == 0 || context.isBlank()) {
            emptyList()
        } else {
            tokenize(context).takeLast(remainingContextTokens)
        }
        return generateFromTokens(
            contextTokens + promptTokens, maxNewTokens, spikeLogitBias, sequenceTransitionBias,
            contextualTransitionBias, responseValidator,
        )
    }

    private fun generateFromTokens(
        promptTokens: List<String>,
        maxNewTokens: Int,
        spikeLogitBias: Map<String, Double>,
        sequenceTransitionBias: Map<String, Double>,
        contextualTransitionBias: Map<String, Double>,
        responseValidator: ((String) -> ResponseValidation)?,
    ): Generation {
        var hidden = DoubleArray(hiddenSize)
        hidden = step(BOS_ID, hidden)
        promptTokens.forEach { token -> hidden = step(tokenToId[token] ?: UNK_ID, hidden) }
        val unknownPromptTokenCount = promptTokens.count { it == UNK_TOKEN || it !in tokenToId }
        val promptContextTokenIds = promptTokens.map { tokenToId[it] ?: UNK_ID }
        val decoded = beamDecode(
            hidden,
            maxNewTokens,
            DEFAULT_BEAM_WIDTH,
            spikeLogitBias,
            sequenceTransitionBias,
            contextualTransitionBias,
            promptContextTokenIds,
            responseValidator,
        )
        val generated = decoded.tokenIds.map { vocabulary[it] }
        return Generation(
            text = detokenize(generated),
            tokens = generated,
            meanTokenConfidence = decoded.meanConfidence,
            stoppedAtEndToken = decoded.ended,
            unknownPromptTokenCount = unknownPromptTokenCount,
        )
    }

    private data class DecodeBeam(
        val hidden: DoubleArray,
        val tokenIds: List<Int>,
        val logScore: Double,
        val confidenceLogSum: Double,
        val ended: Boolean,
    )

    private data class DecodedSequence(
        val tokenIds: List<Int>,
        val meanConfidence: Double,
        val ended: Boolean,
    )

    /**
     * Bounded beam search explores several next-token continuations instead of
     * committing greedily at every step. A small repeat penalty discourages
     * token loops; the fixed beam and length bound keep Android cost predictable.
     */
    private fun beamDecode(
        initialHidden: DoubleArray,
        maxNewTokens: Int,
        beamWidth: Int,
        spikeLogitBias: Map<String, Double>,
        sequenceTransitionBias: Map<String, Double>,
        contextualTransitionBias: Map<String, Double>,
        promptContextTokenIds: List<Int>,
        responseValidator: ((String) -> ResponseValidation)?,
        contradictionPenaltyTokenIds: Set<Int> = emptySet(),
    ): DecodedSequence {
        var beams = listOf(
            DecodeBeam(
                hidden = initialHidden,
                tokenIds = emptyList(),
                logScore = 0.0,
                confidenceLogSum = 0.0,
                ended = false,
            ),
        )
        for (stepIndex in 0 until maxNewTokens) {
            val candidates = ArrayList<DecodeBeam>(beamWidth * beamWidth)
            beams.forEach { beam ->
                if (beam.ended) {
                    candidates += beam
                } else {
                    val adjustedLogits = logits(beam.hidden)
                    spikeLogitBias.forEach { (token, bias) ->
                        val tokenId = tokenToId[token]
                        if (tokenId != null && tokenId !in RESERVED_TOKENS.indices && bias.isFinite()) {
                            adjustedLogits[tokenId] += bias.coerceIn(-MAX_SPIKE_LOGIT_BIAS, MAX_SPIKE_LOGIT_BIAS)
                        }
                    }
                    val historyTokenIds = promptContextTokenIds + beam.tokenIds
                    if (historyTokenIds.size >= 2 && contextualTransitionBias.isNotEmpty()) {
                        val firstContext = vocabulary[historyTokenIds[historyTokenIds.lastIndex - 1]]
                        val secondContext = vocabulary[historyTokenIds.last()]
                        for (tokenId in RESERVED_TOKENS.size until adjustedLogits.size) {
                            val transition = firstContext + SEQUENCE_TRANSITION_SEPARATOR +
                                secondContext + SEQUENCE_TRANSITION_SEPARATOR + vocabulary[tokenId]
                            val bias = contextualTransitionBias[transition]
                            if (bias != null && bias.isFinite()) {
                                adjustedLogits[tokenId] += bias.coerceIn(
                                    -MAX_CONTEXTUAL_TRANSITION_LOGIT_BIAS,
                                    MAX_CONTEXTUAL_TRANSITION_LOGIT_BIAS,
                                )
                            }
                        }
                    }
                    val previousToken = historyTokenIds.lastOrNull()?.let { vocabulary[it] }
                    if (previousToken != null && sequenceTransitionBias.isNotEmpty()) {
                        for (tokenId in RESERVED_TOKENS.size until adjustedLogits.size) {
                            val transition = previousToken + SEQUENCE_TRANSITION_SEPARATOR + vocabulary[tokenId]
                            val bias = sequenceTransitionBias[transition]
                            if (bias != null && bias.isFinite()) {
                                adjustedLogits[tokenId] += bias.coerceIn(
                                    -MAX_SEQUENCE_TRANSITION_LOGIT_BIAS,
                                    MAX_SEQUENCE_TRANSITION_LOGIT_BIAS,
                                )
                            }
                        }
                    }
                    contradictionPenaltyTokenIds.forEach { blockedId ->
                        if (blockedId in adjustedLogits.indices && blockedId !in RESERVED_TOKENS.indices) {
                            adjustedLogits[blockedId] -= MAX_CONTRADICTION_RETRY_LOGIT_PENALTY
                        }
                    }
                    beam.tokenIds.toSet().forEach { usedId ->
                        adjustedLogits[usedId] -= REPEATED_TOKEN_LOGIT_PENALTY
                    }
                    if (beam.tokenIds.size >= 2) {
                        val previousBigram = beam.tokenIds.takeLast(2)
                        if (beam.tokenIds.windowed(2).dropLast(1).any { it == previousBigram }) {
                            // The current suffix already repeats; discourage extending the loop.
                            for (tokenId in RESERVED_TOKENS.size until adjustedLogits.size) {
                                adjustedLogits[tokenId] -= REPEATED_BIGRAM_LOGIT_PENALTY
                            }
                        }
                    }
                    val probabilities = softmax(adjustedLogits)
                    val nextIds = probabilities.indices
                        .filter { it != BOS_ID && it != UNK_ID }
                        .filter { it != EOS_ID || beam.tokenIds.size >= MIN_GENERATION_TOKENS_BEFORE_EOS }
                        .sortedByDescending { probabilities[it] }
                        .take(beamWidth)
                        .toMutableList()
                    if (beam.tokenIds.size >= MIN_GENERATION_TOKENS_BEFORE_EOS && EOS_ID !in nextIds) {
                        nextIds.add(EOS_ID)
                    }
                    nextIds.forEach { nextId ->
                        val probability = probabilities[nextId].coerceAtLeast(MIN_TOKEN_PROBABILITY)
                        val isEnd = nextId == EOS_ID
                        candidates += DecodeBeam(
                            hidden = if (isEnd) beam.hidden else step(nextId, beam.hidden),
                            tokenIds = if (isEnd) beam.tokenIds else beam.tokenIds + nextId,
                            logScore = beam.logScore + kotlin.math.ln(probability),
                            confidenceLogSum = if (isEnd) beam.confidenceLogSum else
                                beam.confidenceLogSum + kotlin.math.ln(probability),
                            ended = isEnd,
                        )
                    }
                }
            }
            beams = candidates
                .sortedByDescending(::beamRankingScore)
                .take(beamWidth)
            if (beams.all { it.ended }) break
        }
        val ranked = beams.sortedByDescending(::beamRankingScore)
        val rejectedTerms = LinkedHashSet<String>()
        var best: DecodeBeam? = null
        ranked.forEach { candidate ->
            if (best != null) return@forEach
            val validation = responseValidator?.let { validator ->
                runCatching {
                    validator(detokenize(candidate.tokenIds.map { vocabulary[it] }))
                }.getOrElse { ResponseValidation(accepted = false) }
            } ?: ResponseValidation(accepted = true)
            if (validation.accepted) {
                best = candidate
            } else {
                validation.conflictingTerms.take(MAX_RESPONSE_CONFLICT_TERMS).forEach(rejectedTerms::add)
            }
        }
        if (best == null && contradictionPenaltyTokenIds.isEmpty() && rejectedTerms.isNotEmpty()) {
            val blockedIds = rejectedTerms.flatMap(::tokenize)
                .mapNotNull(tokenToId::get)
                .filter { it !in RESERVED_TOKENS.indices }
                .toSet()
            if (blockedIds.isNotEmpty()) {
                return beamDecode(
                    initialHidden, maxNewTokens, beamWidth, spikeLogitBias,
                    sequenceTransitionBias, contextualTransitionBias,
                    promptContextTokenIds, responseValidator, blockedIds,
                )
            }
        }
        val selected = best ?: DecodeBeam(initialHidden, emptyList(), 0.0, 0.0, false)
        val meanConfidence = if (selected.tokenIds.isEmpty()) 0.0 else
            exp(selected.confidenceLogSum / selected.tokenIds.size).coerceIn(0.0, 1.0)
        return DecodedSequence(selected.tokenIds, meanConfidence, selected.ended)
    }

    private fun beamRankingScore(beam: DecodeBeam): Double {
        val length = beam.tokenIds.size.coerceAtLeast(1).toDouble()
        return beam.logScore / length.pow(LENGTH_NORMALIZATION_ALPHA)
    }

    /**
     * Exports the learned vocabulary and every trainable parameter in a bounded,
     * versioned binary snapshot encoded as URL-safe Base64.
     */
    fun exportSnapshot(): String {
        check(trained) { "decoder must be trained before exporting a snapshot" }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(SNAPSHOT_MAGIC)
            output.writeInt(SNAPSHOT_VERSION)
            output.writeInt(hiddenSize)
            output.writeInt(tokenizerMode)
            output.writeInt(vocabulary.size)
            vocabulary.forEach(output::writeUTF)
            writeMatrix(output, inputWeights)
            writeMatrix(output, recurrentWeights)
            writeMatrix(output, outputWeights)
            writeVector(output, hiddenBias)
            writeVector(output, outputBias)
        }
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())
        require(encoded.length <= MAX_SNAPSHOT_CHARS) { "trained model snapshot exceeds storage limit" }
        return encoded
    }

    /**
     * Restores only a complete, compatible, finite snapshot. Parsing is done
     * into temporary arrays first, so a rejected snapshot never partially
     * mutates the active decoder.
     */
    fun restoreSnapshot(encoded: String) {
        require(encoded.isNotBlank() && encoded.length <= MAX_SNAPSHOT_CHARS)
        val bytes = try {
            Base64.getUrlDecoder().decode(encoded)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("model snapshot is not valid Base64", error)
        }
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == SNAPSHOT_MAGIC) { "unknown model snapshot format" }
            val snapshotVersion = input.readInt()
            require(snapshotVersion in LEGACY_WORD_LEVEL_SNAPSHOT_VERSION..SNAPSHOT_VERSION) {
                "unsupported model snapshot version"
            }
            require(input.readInt() == hiddenSize) { "snapshot hidden size is incompatible" }
            val restoredTokenizerMode = input.readInt()
            require(restoredTokenizerMode in TOKENIZER_WORD_LEVEL..TOKENIZER_SUBWORD)
            // Version 1 used the original word-level layout. Version 2 introduced
            // subword tokenization, so accepting v1 with subword mode would misread
            // an incompatible checkpoint rather than provide real compatibility.
            require(snapshotVersion != LEGACY_WORD_LEVEL_SNAPSHOT_VERSION ||
                restoredTokenizerMode == TOKENIZER_WORD_LEVEL
            ) { "version 1 snapshots must use the word-level tokenizer" }
            val vocabSize = input.readInt()
            require(vocabSize in (RESERVED_TOKENS.size + 2)..maxVocabularySize)
            val restoredVocabulary = List(vocabSize) { input.readUTF() }
            require(restoredVocabulary.take(RESERVED_TOKENS.size) == RESERVED_TOKENS)
            require(restoredVocabulary.distinct().size == restoredVocabulary.size)
            require(restoredVocabulary.all { it.isNotBlank() && it.length <= MAX_TOKEN_CHARS })
            val restoredInput = readMatrix(input, vocabSize, hiddenSize)
            val restoredRecurrent = readMatrix(input, hiddenSize, hiddenSize)
            val restoredOutput = readMatrix(input, hiddenSize, vocabSize)
            val restoredHiddenBias = readVector(input, hiddenSize)
            val restoredOutputBias = readVector(input, vocabSize)
            require(input.available() == 0) { "model snapshot contains trailing data" }

            // Publish the fully validated state atomically after all reads succeed.
            vocabulary = restoredVocabulary
            tokenToId = vocabulary.withIndex().associate { it.value to it.index }
            tokenizerMode = restoredTokenizerMode
            inputWeights = restoredInput
            recurrentWeights = restoredRecurrent
            outputWeights = restoredOutput
            hiddenBias = restoredHiddenBias
            outputBias = restoredOutputBias
            trained = true
        }
    }

    /**
     * Fine-tunes continuation targets conditioned on a prompt. Prompt tokens
     * provide recurrent context but are not treated as desired output labels.
     */
    fun fineTuneContinuation(
        prompt: String,
        continuation: String,
        epochs: Int = DEFAULT_FINE_TUNE_EPOCHS,
        learningRate: Double = DEFAULT_FINE_TUNE_LEARNING_RATE,
    ): TrainingReport {
        check(trained) { "decoder must be trained before fine-tuning" }
        require(prompt.isNotBlank() && continuation.isNotBlank())
        require(prompt.length <= MAX_EXAMPLE_CHARS && continuation.length <= MAX_EXAMPLE_CHARS)
        require(epochs in 1..MAX_EPOCHS)
        require(learningRate.isFinite() && learningRate in MIN_LEARNING_RATE..MAX_LEARNING_RATE)
        require(prompt.length + continuation.length + 1 <= MAX_EXAMPLE_CHARS)

        val promptTokens = tokenize(prompt)
        val continuationTokens = tokenize(continuation)
        require(promptTokens.isNotEmpty() && continuationTokens.isNotEmpty())
        require(promptTokens.size + continuationTokens.size <= MAX_TOKENS_PER_EXAMPLE)
        require((promptTokens + continuationTokens).all { it.length <= MAX_TOKEN_CHARS })
        // Prompt pieces may be unknown, exactly as during inference: they map to
        // UNK_ID and still provide bounded recurrent context. Targets must remain
        // representable so the model never learns an un-emittable correction.
        require(continuationTokens.all { it in tokenToId && it != UNK_TOKEN }) {
            "fine-tuning continuation contains pieces outside the trained vocabulary"
        }
        require(continuationTokens.any { it in tokenToId && it !in RESERVED_TOKENS }) {
            "fine-tuning continuation must contain a token from the trained vocabulary"
        }

        val sequence = intArrayOf(BOS_ID) +
            promptTokens.map { tokenToId[it] ?: UNK_ID }.toIntArray() +
            continuationTokens.map { tokenToId[it] ?: UNK_ID }.toIntArray() +
            intArrayOf(EOS_ID)
        val firstTargetIndex = promptTokens.size + 1
        var finalLoss = 0.0
        repeat(epochs) {
            val result = trainSequence(sequence, learningRate, firstTargetIndex)
            finalLoss = if (result.second == 0) 0.0 else result.first / result.second
        }
        return TrainingReport(
            exampleCount = 1,
            trainingTokenCount = continuationTokens.size,
            vocabularySize = vocabulary.size,
            epochsCompleted = epochs,
            finalMeanLoss = finalLoss,
        )
    }

    /** Continues training from current weights; unlike train(), it never resets them. */
    fun fineTune(
        examples: List<String>,
        epochs: Int = DEFAULT_FINE_TUNE_EPOCHS,
        learningRate: Double = DEFAULT_FINE_TUNE_LEARNING_RATE,
    ): TrainingReport {
        check(trained) { "decoder must be trained before fine-tuning" }
        require(examples.isNotEmpty() && examples.size <= MAX_TRAINING_EXAMPLES)
        require(epochs in 1..MAX_EPOCHS)
        require(learningRate.isFinite() && learningRate in MIN_LEARNING_RATE..MAX_LEARNING_RATE)
        require(examples.all { it.isNotBlank() && it.length <= MAX_EXAMPLE_CHARS })
        val tokenized = examples.map(::tokenize).filter { it.isNotEmpty() }
        require(tokenized.isNotEmpty() && tokenized.all { tokens ->
            tokens.size <= MAX_TOKENS_PER_EXAMPLE && tokens.all { it.length <= MAX_TOKEN_CHARS }
        })
        require(tokenized.flatten().any { it in tokenToId && it !in RESERVED_TOKENS }) {
            "fine-tuning examples must contain at least one token from the trained vocabulary"
        }
        val sequences = tokenized.map { tokens ->
            intArrayOf(BOS_ID) + tokens.map { tokenToId[it] ?: UNK_ID }.toIntArray() + intArrayOf(EOS_ID)
        }
        var finalLoss = 0.0
        repeat(epochs) {
            var epochLoss = 0.0
            var targetCount = 0
            sequences.forEach { sequence ->
                val result = trainSequence(sequence, learningRate)
                epochLoss += result.first
                targetCount += result.second
            }
            finalLoss = if (targetCount == 0) 0.0 else epochLoss / targetCount
        }
        return TrainingReport(
            exampleCount = tokenized.size,
            trainingTokenCount = tokenized.sumOf { it.size },
            vocabularySize = vocabulary.size,
            epochsCompleted = epochs,
            finalMeanLoss = finalLoss,
        )
    }

    private fun writeMatrix(output: DataOutputStream, matrix: Array<DoubleArray>) {
        matrix.forEach { row -> row.forEach(output::writeDouble) }
    }

    private fun writeVector(output: DataOutputStream, vector: DoubleArray) {
        vector.forEach(output::writeDouble)
    }

    private fun readMatrix(input: DataInputStream, rows: Int, columns: Int): Array<DoubleArray> =
        Array(rows) { DoubleArray(columns) { readFiniteWeight(input) } }

    private fun readVector(input: DataInputStream, size: Int): DoubleArray =
        DoubleArray(size) { readFiniteWeight(input) }

    private fun readFiniteWeight(input: DataInputStream): Double {
        val value = input.readDouble()
        require(value.isFinite() && value in -MAX_ABSOLUTE_WEIGHT..MAX_ABSOLUTE_WEIGHT) {
            "snapshot contains an invalid model weight"
        }
        return value
    }

    private fun trainSequence(
        sequence: IntArray,
        learningRate: Double,
        firstTargetIndex: Int = 1,
    ): Pair<Double, Int> {
        require(firstTargetIndex in 1 until sequence.size)
        val states = Array(sequence.size) { DoubleArray(hiddenSize) }
        val logits = Array(sequence.size - 1) { DoubleArray(vocabulary.size) }
        var loss = 0.0

        for (time in 0 until sequence.size - 1) {
            states[time + 1] = step(sequence[time], states[time])
            logits[time] = logits(states[time + 1])
            val probs = softmax(logits[time])
            val target = sequence[time + 1]
            if (time + 1 >= firstTargetIndex) loss -= lnSafe(probs[target])
        }

        val gradInput = Array(inputWeights.size) { DoubleArray(hiddenSize) }
        val gradRecurrent = Array(hiddenSize) { DoubleArray(hiddenSize) }
        val gradOutput = Array(hiddenSize) { DoubleArray(vocabulary.size) }
        val gradHiddenBias = DoubleArray(hiddenSize)
        val gradOutputBias = DoubleArray(vocabulary.size)
        var nextHiddenGradient = DoubleArray(hiddenSize)

        var supervisedTargets = 0
        for (time in sequence.size - 2 downTo 0) {
            val supervised = time + 1 >= firstTargetIndex
            val probs = if (supervised) softmax(logits[time]) else null
            if (probs != null) {
                probs[sequence[time + 1]] -= 1.0
                for (h in 0 until hiddenSize) {
                    for (v in vocabulary.indices) {
                        gradOutput[h][v] += states[time + 1][h] * probs[v]
                    }
                }
                for (v in vocabulary.indices) gradOutputBias[v] += probs[v]
                supervisedTargets++
            }

            val hiddenGradient = nextHiddenGradient.copyOf()
            if (probs != null) {
                for (h in 0 until hiddenSize) {
                    for (v in vocabulary.indices) hiddenGradient[h] += outputWeights[h][v] * probs[v]
                }
            }
            val rawGradient = DoubleArray(hiddenSize) { h ->
                hiddenGradient[h] * (1.0 - states[time + 1][h] * states[time + 1][h])
            }
            val inputId = sequence[time]
            for (h in 0 until hiddenSize) {
                gradInput[inputId][h] += rawGradient[h]
                gradHiddenBias[h] += rawGradient[h]
                for (previous in 0 until hiddenSize) {
                    gradRecurrent[previous][h] += states[time][previous] * rawGradient[h]
                }
            }
            nextHiddenGradient = DoubleArray(hiddenSize) { previous ->
                var sum = 0.0
                for (h in 0 until hiddenSize) sum += recurrentWeights[previous][h] * rawGradient[h]
                sum
            }
        }

        applyGradient(inputWeights, gradInput, learningRate)
        applyGradient(recurrentWeights, gradRecurrent, learningRate)
        applyGradient(outputWeights, gradOutput, learningRate)
        applyGradient(hiddenBias, gradHiddenBias, learningRate)
        applyGradient(outputBias, gradOutputBias, learningRate)
        return loss to supervisedTargets
    }

    private fun step(tokenId: Int, previous: DoubleArray): DoubleArray {
        val next = DoubleArray(hiddenSize)
        for (h in 0 until hiddenSize) {
            var sum = hiddenBias[h] + inputWeights[tokenId][h]
            for (p in 0 until hiddenSize) sum += previous[p] * recurrentWeights[p][h]
            next[h] = tanh(sum)
        }
        return next
    }

    private fun logits(hidden: DoubleArray): DoubleArray =
        DoubleArray(vocabulary.size) { v ->
            var sum = outputBias[v]
            for (h in 0 until hiddenSize) sum += hidden[h] * outputWeights[h][v]
            sum
        }

    private fun probabilities(hidden: DoubleArray): DoubleArray = softmax(logits(hidden))

    private fun softmax(values: DoubleArray): DoubleArray {
        val maximum = values.maxOrNull() ?: 0.0
        val result = DoubleArray(values.size) { index -> exp((values[index] - maximum).coerceAtLeast(-60.0)) }
        val total = result.sum().coerceAtLeast(1e-12)
        for (index in result.indices) result[index] /= total
        return result
    }

    private fun initializeWeights() {
        val random = Random(seed)
        fun weight(): Double = (random.nextDouble() - 0.5) * 0.16
        inputWeights = Array(vocabulary.size) { DoubleArray(hiddenSize) { weight() } }
        recurrentWeights = Array(hiddenSize) { DoubleArray(hiddenSize) { weight() } }
        outputWeights = Array(hiddenSize) { DoubleArray(vocabulary.size) { weight() } }
        hiddenBias = DoubleArray(hiddenSize)
        outputBias = DoubleArray(vocabulary.size)
        trained = false
    }

    private fun applyGradient(weights: Array<DoubleArray>, gradient: Array<DoubleArray>, rate: Double) {
        for (row in weights.indices) {
            for (column in weights[row].indices) {
                weights[row][column] -= rate * gradient[row][column].coerceIn(-GRADIENT_CLIP, GRADIENT_CLIP)
            }
        }
    }

    private fun applyGradient(weights: DoubleArray, gradient: DoubleArray, rate: Double) {
        for (index in weights.indices) {
            weights[index] -= rate * gradient[index].coerceIn(-GRADIENT_CLIP, GRADIENT_CLIP)
        }
    }

    private fun tokenize(value: String): List<String> {
        val normalized = normalizeText(value)
        return if (tokenizerMode == TOKENIZER_SUBWORD) {
            tokenizeSubwords(normalized, vocabulary.toHashSet())
        } else {
            TOKEN_PATTERN.findAll(normalized).map { it.value }
                .take(MAX_TOKENS_PER_EXAMPLE + 1).toList()
        }
    }

    internal fun tokenizeForSpikeReadout(value: String): List<String> =
        if (!trained || value.isBlank()) emptyList() else tokenize(value).filter { it in tokenToId && it !in RESERVED_TOKENS }

    private fun detokenize(tokens: List<String>): String {
        if (tokenizerMode == TOKENIZER_SUBWORD) {
            val result = StringBuilder()
            tokens.forEach { token ->
                when {
                    token.startsWith(WORD_START_MARKER) -> {
                        if (result.isNotEmpty()) result.append(' ')
                        result.append(token.removePrefix(WORD_START_MARKER))
                    }
                    token.length == 1 && token[0] in PUNCTUATION -> result.append(token)
                    else -> result.append(token)
                }
            }
            return result.toString()
        }
        val result = StringBuilder()
        tokens.forEach { token ->
            val punctuation = token.length == 1 && token[0] in PUNCTUATION
            if (result.isNotEmpty() && !punctuation) result.append(' ')
            result.append(token)
        }
        return result.toString()
    }

    private fun normalizeText(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е')

    /**
     * Builds a deterministic word-piece vocabulary. Every observed character is
     * retained as a fallback, while frequent 2-4 character pieces are preferred.
     * A leading marker lets decoding reconstruct word boundaries without spaces
     * being predicted as a separate class.
     */
    private fun buildSubwordVocabulary(texts: List<String>): List<String> {
        val words = texts.flatMap { text ->
            TOKEN_PATTERN.findAll(text).map { it.value }.filter { it.isNotEmpty() }.toList()
        }
        val frequencies = HashMap<String, Int>()
        val observedAlphabet = words.filterNot { it.length == 1 && it[0] in PUNCTUATION }
            .flatMap { it.toList() }.toSet()
        // Reserve character fallback for the full Russian and Latin alphabets,
        // not only letters that happened to occur in the bootstrap examples.
        val alphabet = SUPPORTED_ALPHABET.toSet() + observedAlphabet

        words.filterNot { it.length == 1 && it[0] in PUNCTUATION }.forEach { word ->
            for (start in word.indices) {
                for (length in 1..MAX_SUBWORD_CHARS.coerceAtMost(word.length - start)) {
                    val piece = word.substring(start, start + length)
                    frequencies[piece] = (frequencies[piece] ?: 0) + 1
                    if (start == 0) {
                        val marked = WORD_START_MARKER + piece
                        frequencies[marked] = (frequencies[marked] ?: 0) + 1
                    }
                }
            }
        }
        val mandatory = buildList {
            alphabet.forEach { character ->
                add(character.toString())
                add(WORD_START_MARKER + character)
            }
            PUNCTUATION.forEach { add(it.toString()) }
        }
        require(mandatory.distinct().size + RESERVED_TOKENS.size <= maxVocabularySize) {
            "configured vocabulary is too small for the corpus character set"
        }
        val remaining = frequencies.entries
            .asSequence()
            .filter { it.key !in mandatory && it.key !in RESERVED_TOKENS }
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenByDescending { it.key.length }
                    .thenBy { it.key },
            )
            .map { it.key }
            .distinct()
            .take(maxVocabularySize - RESERVED_TOKENS.size - mandatory.distinct().size)
            .toList()
        return RESERVED_TOKENS + mandatory.distinct() + remaining
    }

    private fun tokenizeSubwords(value: String, allowed: Set<String>): List<String> {
        val result = ArrayList<String>()
        TOKEN_PATTERN.findAll(normalizeText(value)).forEach { match ->
            val token = match.value
            if (token.length == 1 && token[0] in PUNCTUATION) {
                result += token
                return@forEach
            }
            var offset = 0
            var firstPiece = true
            while (offset < token.length) {
                val marker = if (firstPiece) WORD_START_MARKER else ""
                val maxLength = MAX_SUBWORD_CHARS.coerceAtMost(token.length - offset)
                val piece = (maxLength downTo 1).firstNotNullOfOrNull { length ->
                    val candidate = marker + token.substring(offset, offset + length)
                    candidate.takeIf { it in allowed }
                }
                if (piece == null) {
                    result += UNK_TOKEN
                    offset++
                } else {
                    result += piece
                    offset += piece.length - marker.length
                }
                firstPiece = false
            }
        }
        return result.take(MAX_TOKENS_PER_EXAMPLE + 1)
    }

    private fun lnSafe(value: Double): Double = kotlin.math.ln(value.coerceAtLeast(1e-12))

    companion object {
        private const val LEGACY_WORD_LEVEL_SNAPSHOT_VERSION = 1
        const val SNAPSHOT_VERSION = 2
        private const val TOKENIZER_WORD_LEVEL = 0
        private const val TOKENIZER_SUBWORD = 1
        private const val MAX_SUBWORD_CHARS = 4
        private const val WORD_START_MARKER = "▁"
        private const val UNK_TOKEN = "<unk>"
        private const val SUPPORTED_ALPHABET = "абвгдеёжзийклмнопрстуфхцчшщъыьэюяabcdefghijklmnopqrstuvwxyz0123456789"
        const val MAX_SNAPSHOT_CHARS = 12 * 1024 * 1024
        const val MAX_TOKEN_CHARS = 128
        const val DEFAULT_FINE_TUNE_EPOCHS = 2
        const val DEFAULT_FINE_TUNE_LEARNING_RATE = 0.005
        private const val SNAPSHOT_MAGIC = 0x414E5331
        private const val MAX_ABSOLUTE_WEIGHT = 1_000_000.0
        const val DEFAULT_HIDDEN_SIZE = 24
        const val DEFAULT_MAX_VOCABULARY = 256
        const val DEFAULT_SEED = 100
        const val DEFAULT_EPOCHS = 12
        const val DEFAULT_LEARNING_RATE = 0.04
        const val DEFAULT_MAX_NEW_TOKENS = 24
        const val DEFAULT_BEAM_WIDTH = 3
        const val MAX_RESPONSE_CONFLICT_TERMS = 8
        const val MAX_RESPONSE_CONFLICT_TERM_CHARS = 160
        private const val MAX_CONTRADICTION_RETRY_LOGIT_PENALTY = 2.5
        private const val MAX_SPIKE_LOGIT_BIAS = 2.0
        private const val MAX_SEQUENCE_TRANSITION_LOGIT_BIAS = 0.75
        private const val MAX_CONTEXTUAL_TRANSITION_LOGIT_BIAS = 0.5
        private const val SEQUENCE_TRANSITION_SEPARATOR = "\u001F"
        private const val REPEATED_TOKEN_LOGIT_PENALTY = 0.45
        private const val REPEATED_BIGRAM_LOGIT_PENALTY = 0.65
        private const val MIN_TOKEN_PROBABILITY = 1e-12
        private const val LENGTH_NORMALIZATION_ALPHA = 0.7
        private const val MIN_GENERATION_TOKENS_BEFORE_EOS = 3
        const val MAX_TRAINING_EXAMPLES = 256
        const val MAX_EXAMPLE_CHARS = 8_000
        const val MAX_TOKENS_PER_EXAMPLE = 64
        const val MAX_GENERATION_TOKENS = 48
        const val MAX_EPOCHS = 100
        const val MIN_HIDDEN_SIZE = 8
        const val MAX_HIDDEN_SIZE = 64
        const val MIN_VOCABULARY_SIZE = 8
        const val MAX_VOCABULARY_SIZE = 512
        const val MIN_LEARNING_RATE = 0.0001
        const val MAX_LEARNING_RATE = 0.2
        private const val GRADIENT_CLIP = 5.0
        private const val BOS_ID = 0
        private const val EOS_ID = 1
        private const val UNK_ID = 2
        private val RESERVED_TOKENS = listOf("<bos>", "<eos>", "<unk>")
        private val TOKEN_PATTERN = Regex("[\\p{L}\\p{N}]+|[.,!?;:]")
        private val PUNCTUATION = setOf('.', ',', '!', '?', ';', ':')
    }
}
