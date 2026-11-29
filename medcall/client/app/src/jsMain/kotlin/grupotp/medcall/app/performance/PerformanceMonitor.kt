package grupotp.medcall.app.performance

/**
 * Measures memory and frame times while the app runs and files each measurement under the
 * Markov state (screen) the person was in.
 *
 * - Frames: every frame asks for the next one with `requestAnimationFrame` and keeps the time since
 *   the previous frame. A frame over [JANK_FRAME_MS] (1.5 times the 16.7 ms budget of a 60 Hz
 *   screen) counts as janky, the same idea as the "janky frames" of `adb shell dumpsys gfxinfo`.
 * - Memory: [sampleMemory] reads the JavaScript heap. The app calls it once a second.
 *
 * Measuring has a cost of its own (one callback per frame and one read per second), small next to
 * drawing the screens, and the same in every state, so it doesn't change the comparison.
 */
internal object PerformanceMonitor {
    /** A frame of a 60 Hz screen takes 16.7 ms. Over 1.5 times that, the frame was late. */
    const val FRAME_BUDGET_MS = 1000.0 / 60.0
    const val JANK_FRAME_MS = FRAME_BUDGET_MS * 1.5

    /** Gaps this long mean the app was in the background (frames stop), not a slow frame. */
    private const val PAUSE_GAP_MS = 1000.0

    /** Frame times kept for the "now" numbers of the modal: the last couple of seconds. */
    private const val RECENT_FRAMES = 120

    private val states = mutableMapOf<String, StateStats>()
    private val transitions = mutableMapOf<Pair<String, String>, Int>()
    private val recentFrames = ArrayDeque<Double>()
    private var currentState: String? = null
    private var stateSince = 0.0
    private var lastFrameAt: Double? = null
    private var running = false
    private var startedAt = 0.0
    private var lastHeapBytes: Double? = null

    /** Starts the frame loop. Calling it again does nothing. */
    fun start() {
        if (running) return
        running = true
        startedAt = RuntimeProbe.now()
        if (stateSince == 0.0) stateSince = startedAt
        scheduleFrame()
    }

    /** The person moved to [stateId]. Counts the transition and closes the time in the previous state. */
    fun enter(stateId: String) {
        val now = RuntimeProbe.now()
        val previous = currentState
        if (previous == stateId) return
        if (previous != null) {
            stats(previous).millis += now - stateSince
            val key = previous to stateId
            transitions[key] = (transitions[key] ?: 0) + 1
        }
        stats(stateId).visits += 1
        currentState = stateId
        stateSince = now
        // A new screen often allocates on its first frames; reading here gives each state a sample.
        sampleMemory()
    }

    /** Reads the JavaScript heap and files it under the current state. */
    fun sampleMemory() {
        val bytes = RuntimeProbe.usedHeapBytes() ?: return
        lastHeapBytes = bytes
        val state = currentState ?: return
        stats(state).addHeap(bytes)
    }

    /** Forgets everything measured so far, keeping the current state. */
    fun reset() {
        states.clear()
        transitions.clear()
        recentFrames.clear()
        lastFrameAt = null
        startedAt = RuntimeProbe.now()
        stateSince = startedAt
        currentState?.let { stats(it).visits = 1 }
        sampleMemory()
    }

    fun snapshot(): PerformanceSnapshot {
        val now = RuntimeProbe.now()
        val perState = states.mapValues { (id, stats) ->
            val openMillis = if (id == currentState) now - stateSince else 0.0
            stats.toMetrics(openMillis)
        }
        val recent = recentFrames.toList()
        return PerformanceSnapshot(
            runtime = RuntimeProbe.runtimeName,
            currentState = currentState,
            measuringForMillis = now - startedAt,
            heapBytes = lastHeapBytes,
            heapCapacityBytes = RuntimeProbe.heapCapacityBytes(),
            garbageCollections = RuntimeProbe.garbageCollections(),
            deviceMemoryGb = RuntimeProbe.deviceMemoryGb(),
            gpuName = RuntimeProbe.gpuName,
            recentFrameMs = if (recent.isEmpty()) null else recent.average(),
            recentJankShare = if (recent.isEmpty()) null else recent.count { it > JANK_FRAME_MS }.toDouble() / recent.size,
            perState = perState,
            transitions = transitions.toMap(),
        )
    }

    private fun scheduleFrame() {
        val scheduled = RuntimeProbe.requestFrame(::onFrame)
        if (!scheduled) running = false
    }

    private fun onFrame(at: Double) {
        val previous = lastFrameAt
        lastFrameAt = at
        if (previous != null) {
            val gap = at - previous
            if (gap in 0.0..PAUSE_GAP_MS) {
                recentFrames.addLast(gap)
                if (recentFrames.size > RECENT_FRAMES) recentFrames.removeFirst()
                currentState?.let { stats(it).addFrame(gap) }
            }
        }
        scheduleFrame()
    }

    private fun stats(stateId: String) = states.getOrPut(stateId) { StateStats() }

    private class StateStats {
        var visits = 0
        var millis = 0.0
        var frames = 0
        var frameMillis = 0.0
        var jankyFrames = 0
        var worstFrameMs = 0.0
        var heapSamples = 0
        var heapSum = 0.0
        var heapPeak = 0.0

        fun addFrame(ms: Double) {
            frames += 1
            frameMillis += ms
            if (ms > JANK_FRAME_MS) jankyFrames += 1
            if (ms > worstFrameMs) worstFrameMs = ms
        }

        fun addHeap(bytes: Double) {
            heapSamples += 1
            heapSum += bytes
            if (bytes > heapPeak) heapPeak = bytes
        }

        fun toMetrics(openMillis: Double) = StateMetrics(
            visits = visits,
            millis = millis + openMillis,
            frames = frames,
            meanFrameMs = if (frames == 0) null else frameMillis / frames,
            jankShare = if (frames == 0) null else jankyFrames.toDouble() / frames,
            worstFrameMs = if (frames == 0) null else worstFrameMs,
            meanHeapBytes = if (heapSamples == 0) null else heapSum / heapSamples,
            peakHeapBytes = if (heapSamples == 0) null else heapPeak,
        )
    }
}

/** Numbers measured in one Markov state. Null where nothing was measured yet. */
internal data class StateMetrics(
    val visits: Int,
    val millis: Double,
    val frames: Int,
    val meanFrameMs: Double?,
    val jankShare: Double?,
    val worstFrameMs: Double?,
    val meanHeapBytes: Double?,
    val peakHeapBytes: Double?,
)

internal data class PerformanceSnapshot(
    val runtime: String,
    val currentState: String?,
    val measuringForMillis: Double,
    val heapBytes: Double?,
    val heapCapacityBytes: Double?,
    val garbageCollections: Double?,
    val deviceMemoryGb: Double?,
    val gpuName: String?,
    val recentFrameMs: Double?,
    val recentJankShare: Double?,
    val perState: Map<String, StateMetrics>,
    val transitions: Map<Pair<String, String>, Int>,
)
