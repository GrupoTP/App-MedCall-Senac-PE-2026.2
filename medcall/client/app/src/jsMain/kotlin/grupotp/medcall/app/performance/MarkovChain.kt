package grupotp.medcall.app.performance

import kotlin.math.abs

/**
 * Discrete-time Markov chain: [states] are the places the person can be in, and
 * `transitions[i][j]` is the chance of going from state `i` to state `j` in one step.
 * Every row adds up to 1.
 */
internal class MarkovChain(
    val name: String,
    val states: List<MarkovState>,
    val transitions: List<List<Double>>,
) {
    init {
        require(states.isNotEmpty()) { "A cadeia precisa de pelo menos um estado." }
        require(transitions.size == states.size) { "A matriz precisa de uma linha por estado." }
        transitions.forEachIndexed { row, values ->
            require(values.size == states.size) { "A linha de ${states[row].id} precisa de ${states.size} colunas." }
            require(values.all { it >= 0.0 }) { "A linha de ${states[row].id} tem probabilidade negativa." }
            require(abs(values.sum() - 1.0) < ROW_TOLERANCE) { "A linha de ${states[row].id} soma ${values.sum()}, não 1." }
        }
    }

    fun indexOf(stateId: String): Int = states.indexOfFirst { it.id == stateId }

    /**
     * Stationary distribution π, the share of the time spent in each state in the long run
     * (π = πP), found by power iteration from the uniform distribution.
     */
    fun stationary(maxIterations: Int = 10_000, tolerance: Double = 1e-12): List<Double> {
        val size = states.size
        var current = DoubleArray(size) { 1.0 / size }
        repeat(maxIterations) {
            val next = DoubleArray(size)
            for (from in 0 until size) {
                val weight = current[from]
                if (weight == 0.0) continue
                val row = transitions[from]
                for (to in 0 until size) next[to] += weight * row[to]
            }
            val change = (0 until size).sumOf { abs(next[it] - current[it]) }
            current = next
            if (change < tolerance) return current.toList()
        }
        return current.toList()
    }

    private companion object {
        const val ROW_TOLERANCE = 1e-9
    }
}

/** One state of a [MarkovChain]. [id] matches the screen the monitor reports. */
internal data class MarkovState(val id: String, val label: String)
