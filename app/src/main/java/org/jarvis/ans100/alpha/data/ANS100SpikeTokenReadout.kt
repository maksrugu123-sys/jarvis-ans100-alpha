package org.jarvis.ans100.alpha.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Sparse supervised association from real spiking-neuron activity to decoder tokens.
 * Temporal associations use committed spike timestamps; they remain inert until
 * an explicit user correction supplies a target answer.
 */
internal class ANS100SpikeTokenReadout {
    private val weights = LinkedHashMap<Int, LinkedHashMap<String, Double>>()
    private val temporalWeights = LinkedHashMap<String, LinkedHashMap<String, Double>>()
    /** Signed next-token transitions learned from complete, explicitly corrected answers. */
    private val sequenceTransitionWeights = LinkedHashMap<String, Double>()
    /** Context-sensitive transitions: two preceding tokens select the next token. */
    private val contextualTransitionWeights = LinkedHashMap<String, Double>()

    fun train(spikingNeuronIds: Set<Int>, targetTokens: List<String>): Int {
        require(spikingNeuronIds.all { it in 0 until MAX_NEURONS })
        val orderedSpikes = spikingNeuronIds.sorted()
        val spikes = if (orderedSpikes.size <= MAX_SPIKES_PER_EXAMPLE) orderedSpikes else {
            List(MAX_SPIKES_PER_EXAMPLE) { index ->
                orderedSpikes[index * orderedSpikes.size / MAX_SPIKES_PER_EXAMPLE]
            }
        }
        val targets = targetTokens.filter { it.isNotBlank() }.take(MAX_TARGET_TOKENS)
        if (spikes.isEmpty() || targets.isEmpty()) return 0
        val uniqueTargets = targets.groupingBy { it }.eachCount()
        spikes.forEach { neuronId ->
            val row = weights.getOrPut(neuronId) { LinkedHashMap() }
            uniqueTargets.forEach { (token, count) ->
                row[token] = ((row[token] ?: 0.0) + count * LEARNING_RATE)
                    .coerceIn(-MAX_WEIGHT, MAX_WEIGHT)
            }
        }
        trim()
        return spikes.size * uniqueTargets.size
    }

    /**
     * Contrastive feedback: reinforce tokens from the explicit correction and
     * suppress tokens from the answer the user rejected, for this same spike pattern.
     */
    fun trainCorrection(
        spikeEvents: List<AndroidNeuronSpikeEvent>,
        acceptedTokens: List<String>,
        rejectedTokens: List<String>,
    ): Int {
        val accepted = acceptedTokens.filter { it.isNotBlank() }.take(MAX_TARGET_TOKENS)
        // Keep the full rejected sequence for transition learning. Shared prefix
        // tokens are needed to identify exactly which next-token choice was wrong.
        val rejected = rejectedTokens.filter { it.isNotBlank() }.take(MAX_TARGET_TOKENS)
        val rejectedOnlyTokens = rejected.filter { it !in accepted.toSet() }
        if (spikeEvents.isEmpty() || (accepted.isEmpty() && rejected.isEmpty())) return 0
        // Every trusted correction is one consolidation cycle: old weak evidence
        // fades slightly, while the current pattern is reinforced immediately below.
        decayUnreinforcedAssociations()
        val positiveUpdates = train(spikeEvents, accepted)
        val acceptedTransitions = accepted.zipWithNext()
            .mapTo(HashSet()) { (previous, next) -> transitionKey(previous, next) }
        val sequenceUpdates = adjustSequenceTransitions(accepted, LEARNING_RATE) +
            adjustSequenceTransitions(
                rejected,
                -LEARNING_RATE * REJECTION_MULTIPLIER,
                excludedTransitions = acceptedTransitions,
            )
        val acceptedContexts = accepted.windowed(3)
            .mapTo(HashSet()) { (first, second, next) -> contextualTransitionKey(first, second, next) }
        val contextualUpdates = adjustContextualTransitions(accepted, LEARNING_RATE) +
            adjustContextualTransitions(
                rejected,
                -LEARNING_RATE * REJECTION_MULTIPLIER,
                excludedContexts = acceptedContexts,
            )
        if (rejected.isEmpty()) return positiveUpdates + sequenceUpdates + contextualUpdates
        val ordered = boundedOrderedEvents(spikeEvents)
        val negativeUpdates = adjustWeights(
            ordered.mapTo(LinkedHashSet()) { it.neuronId },
            temporalFeatures(ordered),
            rejectedOnlyTokens,
            -LEARNING_RATE * REJECTION_MULTIPLIER,
        )
        return positiveUpdates + negativeUpdates + sequenceUpdates + contextualUpdates
    }

    /** Updates ordered token pairs; a correction rewards order, not just word presence. */
    private fun adjustSequenceTransitions(
        tokens: List<String>,
        delta: Double,
        excludedTransitions: Set<String> = emptySet(),
    ): Int {
        if (tokens.size < 2) return 0
        var updates = 0
        tokens.zipWithNext().forEach { (previous, next) ->
            if (previous.isBlank() || next.isBlank()) return@forEach
            val key = transitionKey(previous, next)
            if (key in excludedTransitions) return@forEach
            sequenceTransitionWeights[key] =
                ((sequenceTransitionWeights[key] ?: 0.0) + delta).coerceIn(-MAX_WEIGHT, MAX_WEIGHT)
            updates++
        }
        trimSequenceTransitions()
        return updates
    }

    /** Learns three-token windows so a next token depends on its two-token context. */
    private fun adjustContextualTransitions(
        tokens: List<String>,
        delta: Double,
        excludedContexts: Set<String> = emptySet(),
    ): Int {
        if (tokens.size < 3) return 0
        var updates = 0
        tokens.windowed(3).forEach { (first, second, next) ->
            if (first.isBlank() || second.isBlank() || next.isBlank()) return@forEach
            val key = contextualTransitionKey(first, second, next)
            if (key.length > MAX_CONTEXTUAL_TRANSITION_CHARS || key in excludedContexts) return@forEach
            contextualTransitionWeights[key] =
                ((contextualTransitionWeights[key] ?: 0.0) + delta).coerceIn(-MAX_WEIGHT, MAX_WEIGHT)
            updates++
        }
        trimContextualTransitions()
        return updates
    }

    /** Snapshot of signed context-sensitive next-token preferences. */
    fun contextualTransitionBias(): Map<String, Double> =
        contextualTransitionWeights.toMap()

    private fun contextualTransitionKey(first: String, second: String, next: String): String =
        first + TRANSITION_SEPARATOR + second + TRANSITION_SEPARATOR + next

    private fun trimContextualTransitions() {
        while (contextualTransitionWeights.size > MAX_CONTEXTUAL_TRANSITIONS) {
            val weakest = contextualTransitionWeights.minByOrNull { abs(it.value) }?.key ?: break
            contextualTransitionWeights.remove(weakest)
        }
    }

    /** Bounded, feedback-driven forgetting. No wall-clock decay or self-reward:
     * this runs only when an explicit user correction is applied.
     */
    private fun decayUnreinforcedAssociations() {
        fun decay(rows: MutableMap<*, LinkedHashMap<String, Double>>) {
            rows.values.forEach { row ->
                row.entries.toList().forEach { (token, weight) ->
                    val next = weight * ASSOCIATION_DECAY
                    if (abs(next) < MIN_RETAINED_WEIGHT) row.remove(token)
                    else row[token] = next
                }
            }
            rows.entries.removeAll { it.value.isEmpty() }
        }
        decay(weights)
        decay(temporalWeights)
        sequenceTransitionWeights.entries.toList().forEach { (key, weight) ->
            val next = weight * ASSOCIATION_DECAY
            if (abs(next) < MIN_RETAINED_WEIGHT) sequenceTransitionWeights.remove(key)
            else sequenceTransitionWeights[key] = next
        }
        trimSequenceTransitions()
        contextualTransitionWeights.entries.toList().forEach { (key, weight) ->
            val next = weight * ASSOCIATION_DECAY
            if (abs(next) < MIN_RETAINED_WEIGHT) contextualTransitionWeights.remove(key)
            else contextualTransitionWeights[key] = next
        }
        trimContextualTransitions()
    }

    /** Snapshot of signed bigram preferences consumed by the recurrent decoder. */
    fun sequenceTransitionBias(): Map<String, Double> =
        sequenceTransitionWeights.toMap()

    private fun trimSequenceTransitions() {
        while (sequenceTransitionWeights.size > MAX_SEQUENCE_TRANSITIONS) {
            val weakest = sequenceTransitionWeights.minByOrNull { abs(it.value) }?.key ?: break
            sequenceTransitionWeights.remove(weakest)
        }
    }

    private fun transitionKey(previous: String, next: String): String =
        previous + TRANSITION_SEPARATOR + next

    private fun adjustWeights(
        neuronIds: Set<Int>,
        features: List<String>,
        tokens: List<String>,
        delta: Double,
    ): Int {
        val uniqueTokens = tokens.groupingBy { it }.eachCount()
        var updates = 0
        neuronIds.forEach { neuronId ->
            val row = weights.getOrPut(neuronId) { LinkedHashMap() }
            uniqueTokens.forEach { (token, count) ->
                row[token] = ((row[token] ?: 0.0) + delta * count).coerceIn(-MAX_WEIGHT, MAX_WEIGHT)
                updates++
            }
        }
        features.forEach { feature ->
            val row = temporalWeights.getOrPut(feature) { LinkedHashMap() }
            uniqueTokens.forEach { (token, count) ->
                row[token] = ((row[token] ?: 0.0) + delta * count).coerceIn(-MAX_WEIGHT, MAX_WEIGHT)
                updates++
            }
        }
        trim()
        return updates
    }

    /** Learns both active-neuron and ordered temporal features from one corrected turn. */
    fun train(spikeEvents: List<AndroidNeuronSpikeEvent>, targetTokens: List<String>): Int {
        if (spikeEvents.isEmpty()) return 0
        val ordered = boundedOrderedEvents(spikeEvents)
        val staticUpdates = train(ordered.mapTo(LinkedHashSet()) { it.neuronId }, targetTokens)
        val targets = targetTokens.filter { it.isNotBlank() }.take(MAX_TARGET_TOKENS)
        if (targets.isEmpty()) return staticUpdates
        val uniqueTargets = targets.groupingBy { it }.eachCount()
        val features = temporalFeatures(ordered)
        features.forEach { feature ->
            val row = temporalWeights.getOrPut(feature) { LinkedHashMap() }
            uniqueTargets.forEach { (token, count) ->
                row[token] = ((row[token] ?: 0.0) + count * LEARNING_RATE)
                    .coerceAtMost(MAX_WEIGHT)
            }
        }
        trim()
        return staticUpdates + features.size * uniqueTargets.size
    }

    fun logitBias(spikingNeuronIds: Set<Int>): Map<String, Double> {
        if (spikingNeuronIds.isEmpty()) return emptyMap()
        val totals = HashMap<String, Double>()
        var participating = 0
        spikingNeuronIds.asSequence().filter { it in 0 until MAX_NEURONS }.forEach { neuronId ->
            val row = weights[neuronId] ?: return@forEach
            participating++
            row.forEach { (token, weight) -> totals[token] = (totals[token] ?: 0.0) + weight }
        }
        if (participating == 0 || totals.isEmpty()) return emptyMap()
        val scale = 1.0 / sqrt(participating.toDouble())
        return totals.mapValues { (_, value) ->
            (value * scale).coerceIn(-MAX_LOGIT_BIAS, MAX_LOGIT_BIAS)
        }
    }

    /** Combines the original active-set readout with learned ordered-spike transitions. */
    fun logitBias(spikeEvents: List<AndroidNeuronSpikeEvent>): Map<String, Double> {
        if (spikeEvents.isEmpty()) return emptyMap()
        val combined = HashMap<String, Double>()
        logitBias(spikeEvents.mapTo(LinkedHashSet()) { it.neuronId }).forEach { (token, value) ->
            combined[token] = value
        }
        val features = temporalFeatures(boundedOrderedEvents(spikeEvents))
        if (features.isNotEmpty()) {
            val totals = HashMap<String, Double>()
            var participating = 0
            features.forEach { feature ->
                val row = temporalWeights[feature] ?: return@forEach
                participating++
                row.forEach { (token, weight) ->
                    totals[token] = (totals[token] ?: 0.0) + weight
                }
            }
            if (participating > 0) {
                val scale = 1.0 / sqrt(participating.toDouble())
                totals.forEach { (token, value) ->
                    combined[token] = ((combined[token] ?: 0.0) + value * scale)
                        .coerceIn(-MAX_LOGIT_BIAS, MAX_LOGIT_BIAS)
                }
            }
        }
        return combined
    }

    fun exportSnapshot(): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(SNAPSHOT_MAGIC_V5)
            output.writeInt(weights.size)
            weights.toSortedMap().forEach { (neuronId, row) ->
                output.writeInt(neuronId)
                output.writeInt(row.size)
                row.toSortedMap().forEach { (token, weight) ->
                    output.writeUTF(token)
                    output.writeDouble(weight)
                }
            }
            output.writeInt(temporalWeights.size)
            temporalWeights.toSortedMap().forEach { (feature, row) ->
                output.writeUTF(feature)
                output.writeInt(row.size)
                row.toSortedMap().forEach { (token, weight) ->
                    output.writeUTF(token)
                    output.writeDouble(weight)
                }
            }
            output.writeInt(sequenceTransitionWeights.size)
            sequenceTransitionWeights.toSortedMap().forEach { (transition, weight) ->
                output.writeUTF(transition)
                output.writeDouble(weight)
            }
            output.writeInt(contextualTransitionWeights.size)
            contextualTransitionWeights.toSortedMap().forEach { (transition, weight) ->
                output.writeUTF(transition)
                output.writeDouble(weight)
            }
        }
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())
        require(encoded.length <= MAX_SNAPSHOT_CHARS) { "spike-token readout snapshot exceeds storage limit" }
        return encoded
    }

    fun restoreSnapshot(snapshot: String) {
        require(snapshot.length <= MAX_SNAPSHOT_CHARS)
        val decoded = Base64.getUrlDecoder().decode(snapshot)
        val restored = LinkedHashMap<Int, LinkedHashMap<String, Double>>()
        val restoredTemporal = LinkedHashMap<String, LinkedHashMap<String, Double>>()
        DataInputStream(ByteArrayInputStream(decoded)).use { input ->
            val magic = input.readInt()
            require(magic == SNAPSHOT_MAGIC_V1 || magic == SNAPSHOT_MAGIC_V2 ||
                magic == SNAPSHOT_MAGIC_V3 || magic == SNAPSHOT_MAGIC_V4 || magic == SNAPSHOT_MAGIC_V5)
            val neuronCount = input.readInt()
            require(neuronCount in 0..MAX_STORED_NEURONS)
            repeat(neuronCount) {
                val neuronId = input.readInt()
                require(neuronId in 0 until MAX_NEURONS && neuronId !in restored)
                val tokenCount = input.readInt()
                require(tokenCount in 0..MAX_TOKENS_PER_NEURON)
                val row = LinkedHashMap<String, Double>()
                repeat(tokenCount) {
                    val token = input.readUTF()
                    val weight = input.readDouble()
                    require(token.isNotBlank() && weight.isFinite() && weight in (if (magic == SNAPSHOT_MAGIC_V3 || magic == SNAPSHOT_MAGIC_V4 || magic == SNAPSHOT_MAGIC_V5) -MAX_WEIGHT..MAX_WEIGHT else 0.0..MAX_WEIGHT))
                    require(token !in row)
                    row[token] = weight
                }
                restored[neuronId] = row
            }
            if (magic == SNAPSHOT_MAGIC_V2 || magic == SNAPSHOT_MAGIC_V3 ||
                magic == SNAPSHOT_MAGIC_V4 || magic == SNAPSHOT_MAGIC_V5) {
                val featureCount = input.readInt()
                require(featureCount in 0..MAX_STORED_TEMPORAL_FEATURES)
                repeat(featureCount) {
                    val feature = input.readUTF()
                    require(feature.isNotBlank() && feature.length <= MAX_FEATURE_CHARS && feature !in restoredTemporal)
                    val tokenCount = input.readInt()
                    require(tokenCount in 0..MAX_TOKENS_PER_FEATURE)
                    val row = LinkedHashMap<String, Double>()
                    repeat(tokenCount) {
                        val token = input.readUTF()
                        val weight = input.readDouble()
                        require(token.isNotBlank() && weight.isFinite() && weight in (if (magic == SNAPSHOT_MAGIC_V3 || magic == SNAPSHOT_MAGIC_V4 ||
                            magic == SNAPSHOT_MAGIC_V5) -MAX_WEIGHT..MAX_WEIGHT else 0.0..MAX_WEIGHT))
                        require(token !in row)
                        row[token] = weight
                    }
                    restoredTemporal[feature] = row
                }
            }
            val restoredTransitions = LinkedHashMap<String, Double>()
            if (magic == SNAPSHOT_MAGIC_V4 || magic == SNAPSHOT_MAGIC_V5) {
                val transitionCount = input.readInt()
                require(transitionCount in 0..MAX_SEQUENCE_TRANSITIONS)
                repeat(transitionCount) {
                    val transition = input.readUTF()
                    val weight = input.readDouble()
                    require(transition.length in 3..MAX_TRANSITION_CHARS &&
                        TRANSITION_SEPARATOR in transition && weight.isFinite() &&
                        weight in -MAX_WEIGHT..MAX_WEIGHT && transition !in restoredTransitions)
                    restoredTransitions[transition] = weight
                }
            }
            val restoredContextualTransitions = LinkedHashMap<String, Double>()
            if (magic == SNAPSHOT_MAGIC_V5) {
                val contextualCount = input.readInt()
                require(contextualCount in 0..MAX_CONTEXTUAL_TRANSITIONS)
                repeat(contextualCount) {
                    val transition = input.readUTF()
                    val weight = input.readDouble()
                    require(transition.length in 5..MAX_CONTEXTUAL_TRANSITION_CHARS &&
                        transition.count { it == TRANSITION_SEPARATOR[0] } == 2 &&
                        weight.isFinite() && weight in -MAX_WEIGHT..MAX_WEIGHT &&
                        transition !in restoredContextualTransitions)
                    restoredContextualTransitions[transition] = weight
                }
            }
            require(input.available() == 0)
            sequenceTransitionWeights.clear()
            sequenceTransitionWeights.putAll(restoredTransitions)
            contextualTransitionWeights.clear()
            contextualTransitionWeights.putAll(restoredContextualTransitions)
        }
        weights.clear()
        weights.putAll(restored)
        temporalWeights.clear()
        temporalWeights.putAll(restoredTemporal)
    }

    private fun boundedOrderedEvents(events: List<AndroidNeuronSpikeEvent>): List<AndroidNeuronSpikeEvent> {
        require(events.all {
            it.neuronId in 0 until MAX_NEURONS && it.timestampNs >= 0L && it.spikeSequence > 0L
        })
        val ordered = events.sortedWith(
            compareBy<AndroidNeuronSpikeEvent> { it.timestampNs }
                .thenBy { it.neuronId }
                .thenBy { it.spikeSequence },
        )
        return if (ordered.size <= MAX_SPIKES_PER_EXAMPLE) ordered else {
            List(MAX_SPIKES_PER_EXAMPLE) { index ->
                ordered[index * ordered.size / MAX_SPIKES_PER_EXAMPLE]
            }
        }
    }

    /**
     * Equal-time spikes form an unordered co-activation feature. Only spikes at
     * different timestamps form a directed transition, with a coarse delay bucket.
     */
    private fun temporalFeatures(events: List<AndroidNeuronSpikeEvent>): List<String> {
        if (events.size < 2) return emptyList()
        return events.zipWithNext().mapNotNull { (previous, current) ->
            if (previous.neuronId == current.neuronId) {
                null
            } else if (previous.timestampNs == current.timestampNs) {
                val first = minOf(previous.neuronId, current.neuronId)
                val second = maxOf(previous.neuronId, current.neuronId)
                "co:$first:$second"
            } else {
                val gapNs = current.timestampNs - previous.timestampNs
                val bucket = when {
                    gapNs <= 1_000_000L -> 0
                    gapNs <= 10_000_000L -> 1
                    gapNs <= 100_000_000L -> 2
                    else -> 3
                }
                "seq:${previous.neuronId}>${current.neuronId}:$bucket"
            }
        }.take(MAX_TEMPORAL_FEATURES_PER_EXAMPLE)
    }

    private fun trim() {
        while (weights.size > MAX_STORED_NEURONS) {
            val leastUsed = weights.minByOrNull { (_, row) -> row.values.sumOf { abs(it) } }?.key ?: break
            weights.remove(leastUsed)
        }
        weights.values.forEach { row ->
            while (row.size > MAX_TOKENS_PER_NEURON) {
                val leastUsed = row.minByOrNull { abs(it.value) }?.key ?: break
                row.remove(leastUsed)
            }
        }
        while (temporalWeights.size > MAX_STORED_TEMPORAL_FEATURES) {
            val leastUsed = temporalWeights.minByOrNull { (_, row) -> row.values.sumOf { abs(it) } }?.key ?: break
            temporalWeights.remove(leastUsed)
        }
        temporalWeights.values.forEach { row ->
            while (row.size > MAX_TOKENS_PER_FEATURE) {
                val leastUsed = row.minByOrNull { abs(it.value) }?.key ?: break
                row.remove(leastUsed)
            }
        }
    }

    companion object {
        private const val SNAPSHOT_MAGIC_V1 = 0x53504B31
        private const val SNAPSHOT_MAGIC_V2 = 0x53504B32
        private const val SNAPSHOT_MAGIC_V3 = 0x53504B33
        private const val SNAPSHOT_MAGIC_V4 = 0x53504B34
        private const val SNAPSHOT_MAGIC_V5 = 0x53504B35
        private const val MAX_NEURONS = 25_000
        private const val MAX_SPIKES_PER_EXAMPLE = 512
        private const val MAX_TARGET_TOKENS = 64
        private const val MAX_STORED_NEURONS = 256
        private const val MAX_TOKENS_PER_NEURON = 32
        private const val MAX_TEMPORAL_FEATURES_PER_EXAMPLE = 512
        private const val MAX_STORED_TEMPORAL_FEATURES = 512
        private const val MAX_TOKENS_PER_FEATURE = 32
        private const val MAX_FEATURE_CHARS = 64
        private const val MAX_SEQUENCE_TRANSITIONS = 2_048
        private const val MAX_CONTEXTUAL_TRANSITIONS = 2_048
        private const val MAX_CONTEXTUAL_TRANSITION_CHARS = 192
        private const val MAX_TRANSITION_CHARS = 128
        private const val TRANSITION_SEPARATOR = "\u001F"
        private const val MAX_SNAPSHOT_CHARS = 4 * 1024 * 1024
        private const val LEARNING_RATE = 0.25
        private const val REJECTION_MULTIPLIER = 1.5
        private const val ASSOCIATION_DECAY = 0.995
        private const val MIN_RETAINED_WEIGHT = 0.01
        private const val MAX_WEIGHT = 32.0
        private const val MAX_LOGIT_BIAS = 2.0
    }
}
