package grupotp.medcall.app.performance

/**
 * Performance analysis on top of a Markov chain.
 *
 * The chain says how much of the time a patient spends in each state in the long run (the
 * stationary distribution π). The monitor says how much memory and how much frame time each state
 * costs. Weighting each state's cost by π gives the expected cost of using the app:
 *
 *     E[RAM]   = Σ πᵢ · RAMᵢ
 *     E[frame] = Σ πᵢ · frameᵢ
 *     E[jank]  = Σ πᵢ · jankᵢ
 *
 * Only states that were measured enter the sums, and their π is renormalized to add up to 1.
 * [coverage] is the share of π those states hold: at 100 % every state of the chain was visited.
 */
internal data class MarkovPerformanceAnalysis(
    val chainName: String,
    val rows: List<Row>,
    val coverage: Double,
    val expectedHeapBytes: Double?,
    val expectedFrameMs: Double?,
    val expectedJankShare: Double?,
    /** State with the highest π-weighted memory: where cutting memory helps the most. */
    val heaviestByHeap: Row?,
    /** State with the highest π-weighted jank: where smoother drawing helps the most. */
    val heaviestByJank: Row?,
    /** Share of the observed steps that the chain gives zero chance to: a sign the model is off. */
    val unexpectedTransitionShare: Double?,
) {
    data class Row(
        val state: MarkovState,
        val stationary: Double,
        val metrics: StateMetrics?,
    )

    companion object {
        fun of(chain: MarkovChain, snapshot: PerformanceSnapshot): MarkovPerformanceAnalysis {
            val pi = chain.stationary()
            val rows = chain.states.mapIndexed { index, state ->
                Row(state, pi[index], snapshot.perState[state.id])
            }
            val coverage = rows.filter { (it.metrics?.visits ?: 0) > 0 }.sumOf { it.stationary }

            val observedSteps = snapshot.transitions.values.sum()
            val unexpectedSteps = snapshot.transitions.entries.sumOf { (step, count) ->
                val from = chain.indexOf(step.first)
                val to = chain.indexOf(step.second)
                if (from < 0 || to < 0 || chain.transitions[from][to] == 0.0) count else 0
            }

            return MarkovPerformanceAnalysis(
                chainName = chain.name,
                rows = rows,
                coverage = coverage,
                expectedHeapBytes = weighted(rows) { it.meanHeapBytes },
                expectedFrameMs = weighted(rows) { it.meanFrameMs },
                expectedJankShare = weighted(rows) { it.jankShare },
                heaviestByHeap = rows.maxWeighted { it.meanHeapBytes },
                heaviestByJank = rows.maxWeighted { it.jankShare },
                unexpectedTransitionShare = if (observedSteps == 0) null else unexpectedSteps.toDouble() / observedSteps,
            )
        }

        private fun weighted(rows: List<Row>, value: (StateMetrics) -> Double?): Double? {
            val measured = rows.mapNotNull { row -> row.metrics?.let(value)?.let { row.stationary to it } }
            val weight = measured.sumOf { it.first }
            if (weight == 0.0) return null
            return measured.sumOf { (pi, v) -> pi * v } / weight
        }

        private fun List<Row>.maxWeighted(value: (StateMetrics) -> Double?): Row? =
            filter { row -> row.metrics?.let(value) != null }
                .maxByOrNull { row -> row.stationary * value(row.metrics!!)!! }
    }
}
