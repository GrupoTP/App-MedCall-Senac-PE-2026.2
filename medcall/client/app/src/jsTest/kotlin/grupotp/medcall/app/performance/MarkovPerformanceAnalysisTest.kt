package grupotp.medcall.app.performance

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarkovPerformanceAnalysisTest {
    private val twoStates = MarkovChain(
        name = "two",
        states = listOf(MarkovState("A", "A"), MarkovState("B", "B")),
        // π = (2/3, 1/3): from A it stays 50 %, from B it always goes back to A.
        transitions = listOf(listOf(0.5, 0.5), listOf(1.0, 0.0)),
    )

    @Test
    fun stationaryDistributionSolvesPiEqualsPiP() {
        val pi = twoStates.stationary()
        assertClose(2.0 / 3.0, pi[0])
        assertClose(1.0 / 3.0, pi[1])
    }

    @Test
    fun appChainIsValidAndItsStationaryDistributionAddsUpToOne() {
        val chain = AppMarkovChain.chain
        val pi = chain.stationary()
        assertClose(1.0, pi.sum())
        assertTrue(pi.all { it > 0.0 }, "every screen is reachable in the long run")
        val next = chain.states.indices.map { to -> chain.states.indices.sumOf { from -> pi[from] * chain.transitions[from][to] } }
        next.forEachIndexed { index, value -> assertClose(pi[index], value) }
    }

    @Test
    fun rowsThatDoNotAddUpToOneAreRejected() {
        assertFailsWith<IllegalArgumentException> {
            MarkovChain("bad", listOf(MarkovState("A", "A")), listOf(listOf(0.7)))
        }
    }

    @Test
    fun expectedCostsWeightEachStateByItsStationaryShare() {
        val analysis = MarkovPerformanceAnalysis.of(
            twoStates,
            snapshot(
                "A" to metrics(heap = 30.0, frame = 10.0, jank = 0.0),
                "B" to metrics(heap = 60.0, frame = 40.0, jank = 0.3),
                transitions = mapOf(("A" to "B") to 3, ("B" to "B") to 1),
            ),
        )
        assertClose(2.0 / 3.0 * 30 + 1.0 / 3.0 * 60, analysis.expectedHeapBytes!!)
        assertClose(2.0 / 3.0 * 10 + 1.0 / 3.0 * 40, analysis.expectedFrameMs!!)
        assertClose(0.1, analysis.expectedJankShare!!)
        assertClose(1.0, analysis.coverage)
        assertEquals("B", analysis.heaviestByJank?.state?.id)
        // B → B has zero chance in the chain: one of the four observed steps.
        assertClose(0.25, analysis.unexpectedTransitionShare!!)
    }

    @Test
    fun onlyMeasuredStatesEnterTheSums() {
        val analysis = MarkovPerformanceAnalysis.of(twoStates, snapshot("B" to metrics(heap = 60.0, frame = 40.0, jank = 0.3)))
        assertClose(60.0, analysis.expectedHeapBytes!!)
        assertClose(1.0 / 3.0, analysis.coverage)
        assertNull(analysis.unexpectedTransitionShare)
    }

    private fun metrics(heap: Double, frame: Double, jank: Double) = StateMetrics(
        visits = 1,
        millis = 1000.0,
        frames = 60,
        meanFrameMs = frame,
        jankShare = jank,
        worstFrameMs = frame,
        meanHeapBytes = heap,
        peakHeapBytes = heap,
    )

    private fun snapshot(
        vararg perState: Pair<String, StateMetrics>,
        transitions: Map<Pair<String, String>, Int> = emptyMap(),
    ) = PerformanceSnapshot(
        runtime = "test",
        currentState = null,
        measuringForMillis = 0.0,
        heapBytes = null,
        heapCapacityBytes = null,
        garbageCollections = null,
        deviceMemoryGb = null,
        gpuName = null,
        recentFrameMs = null,
        recentJankShare = null,
        perState = perState.toMap(),
        transitions = transitions,
    )

    private fun assertClose(expected: Double, actual: Double) {
        assertTrue(abs(expected - actual) < 1e-9, "expected $expected, got $actual")
    }
}
