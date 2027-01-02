package org.jarvis.ans100.alpha.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64
import kotlin.math.sqrt

/**
 * Sparse supervised association from real spiking-neuron IDs to decoder tokens.
 * It is deliberately inert until an explicit correction supplies paired targets.
 */
internal class ANS100SpikeTokenReadout {
    private val weights = LinkedHashMap<Int, LinkedHashMap<String, Double>>()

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
                    .coerceAtMost(MAX_WEIGHT)
            }
        }
        trim()
        return spikes.size * uniqueTargets.size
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
            (value * scale).coerceIn(0.0, MAX_LOGIT_BIAS)
        }
    }

    fun exportSnapshot(): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(SNAPSHOT_MAGIC)
            output.writeInt(weights.size)
            weights.toSortedMap().forEach { (neuronId, row) ->
                output.writeInt(neuronId)
                output.writeInt(row.size)
                row.toSortedMap().forEach { (token, weight) ->
                    output.writeUTF(token)
                    output.writeDouble(weight)
                }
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
        DataInputStream(ByteArrayInputStream(decoded)).use { input ->
            require(input.readInt() == SNAPSHOT_MAGIC)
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
                    require(token.isNotBlank() && weight.isFinite() && weight in 0.0..MAX_WEIGHT)
                    require(token !in row)
                    row[token] = weight
                }
                restored[neuronId] = row
            }
            require(input.available() == 0)
        }
        weights.clear()
        weights.putAll(restored)
    }

    private fun trim() {
        while (weights.size > MAX_STORED_NEURONS) {
            val leastUsed = weights.minByOrNull { (_, row) -> row.values.sum() }?.key ?: break
            weights.remove(leastUsed)
        }
        weights.values.forEach { row ->
            while (row.size > MAX_TOKENS_PER_NEURON) {
                val leastUsed = row.minByOrNull { it.value }?.key ?: break
                row.remove(leastUsed)
            }
        }
    }

    companion object {
        private const val SNAPSHOT_MAGIC = 0x53504B31
        private const val MAX_NEURONS = 25_000
        private const val MAX_SPIKES_PER_EXAMPLE = 256
        private const val MAX_TARGET_TOKENS = 64
        private const val MAX_STORED_NEURONS = 256
        private const val MAX_TOKENS_PER_NEURON = 32
        private const val MAX_SNAPSHOT_CHARS = 4 * 1024 * 1024
        private const val LEARNING_RATE = 0.25
        private const val MAX_WEIGHT = 32.0
        private const val MAX_LOGIT_BIAS = 2.0
    }
}
